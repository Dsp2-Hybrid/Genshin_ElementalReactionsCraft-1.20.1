package com.dsp2.genshinerc.common.core.reaction;

import com.dsp2.genshinerc.common.core.combat.shield.ShieldKind;
import com.dsp2.genshinerc.common.core.combat.shield.ShieldManager;
import com.dsp2.genshinerc.common.core.element.ElementType;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3f;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.AABB;
import net.minecraftforge.common.util.FakePlayer;

import java.util.ArrayList;
import java.util.Comparator;

public final class CrystallizeShardDrop {
    public static final String ELEMENT_KEY = "GenshinERC_CrystalDropElement";
    public static final String AMOUNT_KEY = "GenshinERC_CrystalDropAmount";
    public static final String TICKS_KEY = "GenshinERC_CrystalDropTicks";
    public static final String COLOR_KEY = "GenshinERC_CrystalDropColor";
    public static final String LIFETIME_KEY = "GenshinERC_CrystalDropLifetime";
    public static final String BORN_TICK_KEY = "GenshinERC_CrystalDropBornTick";

    private static final String LEGACY_ELEMENT = "GenshinERC_CrystallizeElement";
    private static final String LEGACY_AMOUNT = "GenshinERC_CrystallizeAmount";
    private static final String LEGACY_TICKS = "GenshinERC_CrystallizeTicks";
    private static final String LEGACY_COLOR = "GenshinERC_CrystallizeColor";
    private static final String RETIRE_TICK_KEY = "GenshinERC_CrystalDropRetireTick";
    private static final int LIFETIME = 300;
    private static final int BLINK_TICKS = 80;
    private static final int EXCESS_GRACE_TICKS = 40;
    private static final int ACTIVE_LIMIT = 3;
    private static final double GROUP_RADIUS = 48.0;

    private CrystallizeShardDrop() {}

    public static void spawnAt(ServerLevel level, Vec3 position, ElementType element, float amount, int ticks) {
        if (element == null || !Float.isFinite(amount) || amount <= 0f || ticks <= 0) return;

        ItemStack stack = new ItemStack(Items.AMETHYST_SHARD);
        CompoundTag tag = stack.getOrCreateTag();
        tag.putString(ELEMENT_KEY, element.name());
        tag.putFloat(AMOUNT_KEY, amount);
        tag.putInt(TICKS_KEY, ticks);
        tag.putInt(COLOR_KEY, color(element));
        tag.putInt(LIFETIME_KEY, LIFETIME);
        tag.putLong(BORN_TICK_KEY, level.getGameTime());

        ItemEntity shard = new ItemEntity(level, position.x, position.y + 0.35, position.z, stack);
        shard.setPickUpDelay(10);
        shard.setInvulnerable(true);
        shard.setDeltaMovement(
                (level.random.nextDouble() - 0.5) * 0.10,
                0.12 + level.random.nextDouble() * 0.06,
                (level.random.nextDouble() - 0.5) * 0.10);

        if (!level.addFreshEntity(shard)) return;
        retireExcess(level, shard);

        Vec3 at = shard.position().add(0, 0.4, 0);
        ReactionParticles.spawnCrystallizeAura(level, shard.position(), element);
        level.sendParticles(dust(color(element), 1.35f), at.x, at.y, at.z, 36, 0.34, 0.37, 0.34, 0.075);
        level.sendParticles(ParticleTypes.END_ROD, at.x, at.y, at.z, 8, 0.21, 0.28, 0.21, 0.035);
        level.playSound(null, BlockPos.containing(at), SoundEvents.AMETHYST_BLOCK_RESONATE,
                SoundSource.PLAYERS, 0.60f, 1.04f + level.random.nextFloat() * 0.24f);
    }

    public static boolean isShard(ItemStack stack) {
        if (!stack.is(Items.AMETHYST_SHARD)) return false;
        CompoundTag tag = stack.getTag();
        return tag != null && (tag.contains(ELEMENT_KEY) || tag.contains(LEGACY_ELEMENT));
    }

    public static void initializeExisting(ItemEntity shard) {
        if (shard.level().isClientSide()) return;
        if (shard.isCurrentlyGlowing()) shard.setGlowingTag(false);

        ItemStack stack = shard.getItem();
        CompoundTag current = stack.getTag();
        if (current == null || (current.contains(BORN_TICK_KEY)
                && current.getInt(LIFETIME_KEY) == LIFETIME)) return;

        ItemStack updated = stack.copy();
        CompoundTag tag = updated.getOrCreateTag();
        if (!tag.contains(BORN_TICK_KEY)) tag.putLong(BORN_TICK_KEY, birthTick(shard));
        tag.putInt(LIFETIME_KEY, LIFETIME);
        shard.setItem(updated);
    }

    private static void retireExcess(ServerLevel level, ItemEntity added) {
        long now = level.getGameTime();
        var nearby = new ArrayList<>(level.getEntitiesOfClass(ItemEntity.class,
                added.getBoundingBox().inflate(GROUP_RADIUS),
                shard -> isShard(shard.getItem()) && !shard.isRemoved() && !expired(shard)
                        && shard.distanceToSqr(added) <= GROUP_RADIUS * GROUP_RADIUS));
        if (nearby.size() <= ACTIVE_LIMIT) return;

        nearby.sort(Comparator.comparingLong(CrystallizeShardDrop::birthTick)
                .thenComparingInt(ItemEntity::getId).reversed());

        for (int i = ACTIVE_LIMIT; i < nearby.size(); i++) {
            ItemEntity shard = nearby.get(i);
            initializeExisting(shard);
            ItemStack replacement = shard.getItem().copy();
            CompoundTag tag = replacement.getOrCreateTag();
            long deadline = now + EXCESS_GRACE_TICKS;
            if (tag.contains(RETIRE_TICK_KEY) && tag.getLong(RETIRE_TICK_KEY) <= deadline) continue;
            tag.putLong(RETIRE_TICK_KEY, deadline);
            shard.setItem(replacement);
        }
    }

    private static long birthTick(ItemEntity shard) {
        long now = shard.level().getGameTime();
        CompoundTag tag = shard.getItem().getTag();
        return tag != null && tag.contains(BORN_TICK_KEY)
                ? Math.min(now, tag.getLong(BORN_TICK_KEY))
                : now - Math.max(0, shard.getAge());
    }

    private static long deadline(ItemEntity shard) {
        long deadline = birthTick(shard) + LIFETIME;
        CompoundTag tag = shard.getItem().getTag();
        return tag != null && tag.contains(RETIRE_TICK_KEY)
                ? Math.min(deadline, tag.getLong(RETIRE_TICK_KEY)) : deadline;
    }

    public static boolean expired(ItemEntity shard) {
        return shard.level().getGameTime() >= deadline(shard);
    }

    public static float remaining(ItemEntity shard, float partialTick) {
        return Math.max(0f, (float) (deadline(shard) - shard.level().getGameTime()) - partialTick);
    }

    public static float ambientFraction(ItemEntity shard) {
        return fadeFraction(shard, 0f, 0.30f);
    }

    public static float lightFraction(ItemEntity shard, float partialTick) {
        return fadeFraction(shard, partialTick, 0.25f);
    }

    private static float fadeFraction(ItemEntity shard, float partialTick, float threshold) {
        double now = shard.level().getGameTime() + partialTick;
        float natural = smooth((float) ((birthTick(shard) + LIFETIME - now) / (LIFETIME * threshold)));
        long retire = retirement(shard);
        return retire == Long.MAX_VALUE ? natural
                : Math.min(natural, smooth((float) ((retire - now) / EXCESS_GRACE_TICKS)));
    }

    private static long retirement(ItemEntity shard) {
        CompoundTag tag = shard.getItem().getTag();
        return tag != null && tag.contains(RETIRE_TICK_KEY) ? tag.getLong(RETIRE_TICK_KEY) : Long.MAX_VALUE;
    }

    public static float opacity(ItemEntity shard, float partialTick) {
        double now = shard.level().getGameTime() + partialTick;
        float base = blink((float) (birthTick(shard) + LIFETIME - now), BLINK_TICKS);
        long retire = retirement(shard);
        return retire == Long.MAX_VALUE ? base
                : Math.min(base, blink((float) (retire - now), EXCESS_GRACE_TICKS));
    }

    private static float blink(float ticks, int window) {
        if (ticks >= window) return 1f;
        if (ticks <= 0f) return 0f;
        float progress = 1f - ticks / window;
        double elapsed = (window - ticks) / 20.0;
        double cycles = 0.65 * elapsed + 0.17 * elapsed * elapsed;
        float wave = (float) (0.5 + 0.5 * Math.cos(cycles * Math.PI * 2.0));
        return smooth(ticks / 12f) * (1f - 0.25f * smooth(progress))
                * Mth.lerp(smooth(progress * 4f), 1f, wave);
    }

    private static float smooth(float factor) {
        float t = Mth.clamp(factor, 0f, 1f);
        return t * t * (3f - 2f * t);
    }
    public static void collect(ItemEntity shard, Player player) {
        if (!(player instanceof ServerPlayer collector) || collector instanceof FakePlayer
                || !(shard.level() instanceof ServerLevel level) || collector.level() != level
                || shard.isRemoved() || !collector.isAlive() || collector.isSpectator()) return;

        ItemStack stack = shard.getItem();
        if (!isShard(stack)) return;
        if (expired(shard)) {
            shard.discard();
            return;
        }

        CompoundTag tag = stack.getTag();
        if (tag == null) return;

        boolean modern = tag.contains(ELEMENT_KEY);
        ElementType element = element(tag);
        float amount = tag.getFloat(modern ? AMOUNT_KEY : LEGACY_AMOUNT);
        int ticks = tag.getInt(modern ? TICKS_KEY : LEGACY_TICKS);
        Vec3 pickupAt = shard.position();
        shard.discard();

        if (element == null || !Float.isFinite(amount) || amount <= 0f || ticks <= 0) return;
        ShieldManager.add(collector, ShieldKind.ELEMENTAL, element, amount, ticks);
        ReactionSoundEvents.playCrystallizePickup(level, pickupAt);
        int rgb = color(stack);
        level.sendParticles(dust(rgb, 0.68f), pickupAt.x, pickupAt.y + 0.40, pickupAt.z,
                12, 0.18, 0.20, 0.18, 0.034);
        level.sendParticles(ParticleTypes.END_ROD, pickupAt.x, pickupAt.y + 0.40, pickupAt.z,
                4, 0.12, 0.14, 0.12, 0.02);
    }

    private static @Nullable ElementType element(CompoundTag tag) {
        try {
            return ElementType.valueOf(tag.getString(tag.contains(ELEMENT_KEY) ? ELEMENT_KEY : LEGACY_ELEMENT));
        } catch (IllegalArgumentException ignored) {
            return null;
        }
    }

    public static int color(ItemStack stack) {
        CompoundTag tag = stack.getTag();
        if (tag == null) return 0xFFFFFF;
        if (tag.contains(COLOR_KEY)) return tag.getInt(COLOR_KEY) & 0xFFFFFF;
        if (tag.contains(LEGACY_COLOR)) return tag.getInt(LEGACY_COLOR) & 0xFFFFFF;
        ElementType element = element(tag);
        return element == null ? 0xFFFFFF : color(element);
    }

    public static float age(ItemEntity shard, float partialTick) {
        return Math.max(0f, (float) (shard.level().getGameTime() - birthTick(shard))) + partialTick;
    }

    public static float life(ItemEntity shard, float partialTick) {
        return 1f - Mth.clamp(age(shard, partialTick) / LIFETIME, 0f, 1f);
    }

    public static float scale(ItemEntity shard, float partialTick) {
        return 0.82f + 0.18f * life(shard, partialTick);
    }

    public static float visualCenter(ItemEntity shard, float partialTick) {
        return 0.48f + Mth.sin(age(shard, partialTick) * 0.12f + shardPhase(shard)) * 0.065f;
    }

    public static float shardPhase(ItemEntity shard) {
        return (shard.getUUID().hashCode() & 1023) * ((float) (Math.PI * 2.0) / 1024f);
    }

    public static DustParticleOptions dust(int rgb, float size) {
        return new DustParticleOptions(new Vector3f(
                ((rgb >> 16) & 255) / 255f,
                ((rgb >> 8) & 255) / 255f,
                (rgb & 255) / 255f), size);
    }

    private static int color(ElementType element) {
        return switch (element) {
            case PYRO, BURNING -> 0xFF6936;
            case HYDRO -> 0x27C8FF;
            case ELECTRO -> 0xCC66FF;
            case CRYO, FROZEN -> 0xB4FFFE;
            case DENDRO, QUICKEN -> 0x66FF55;
            case ANEMO -> 0x66E0C8;
            case GEO -> 0xE8B84A;
        };
    }
}
