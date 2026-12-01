package com.dsp2.genshinerc.common.core.damage;

import com.dsp2.genshinerc.GenshinERC;
import com.dsp2.genshinerc.mixin.core.reaction.EntityFireFlagAccessor;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingAttackEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid = GenshinERC.MODID)
public final class PlayerEnvironmentalFire {
    private static final String BURN_UNTIL = "GenshinERC_EnvironmentalFireUntil";
    private static final String NEXT_BURN = "GenshinERC_EnvironmentalFireNext";
    private record Pulse(ServerPlayer player, net.minecraft.world.damagesource.DamageSource source) {}
    private static final ThreadLocal<Pulse> PULSE = new ThreadLocal<>();
    private static final int ON_FIRE = 0;
    private static final int FIRE_CONTACT = 1;
    private static final int LAVA_CONTACT = 2;
    private static final int SNOW_CONTACT = 4;
    private static final int FIRE_SECONDS = 8;
    private static final int LAVA_SECONDS = 15;

    private PlayerEnvironmentalFire() {}

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onPlayerTick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.player instanceof ServerPlayer player)) return;
        if (!player.isAlive() || player.isSpectator() || player.fireImmune()
                || player.getAbilities().invulnerable) {
            clearOwnedFire(player);
            return;
        }
        int contact = contacts(player);
        if (player.isInWaterRainOrBubble() || (contact & SNOW_CONTACT) != 0) {
            clearOwnedFire(player);
            if (player.getRemainingFireTicks() > 0) player.clearFire();
            fireFlag(player, false);
            return;
        }
        long now = player.level().getGameTime();
        boolean lava = (contact & LAVA_CONTACT) != 0 || player.isInLava();
        boolean fire = (contact & FIRE_CONTACT) != 0;
        if (lava) ignite(player, LAVA_SECONDS, now);
        else if (fire) ignite(player, FIRE_SECONDS, now);
        var data = player.getPersistentData();
        long remaining = data.getLong(BURN_UNTIL) - now;
        if (remaining <= 0L) {
            clearOwnedFire(player);
            return;
        }
        if (player.getRemainingFireTicks() < remaining) player.setRemainingFireTicks((int) Math.min(300L, remaining));
        fireFlag(player, true);
        if (lava || fire) {
            data.putLong(NEXT_BURN, now + 20L);
            return;
        }
        if (!data.contains(NEXT_BURN)) data.putLong(NEXT_BURN, now + 1L);
        if (now < data.getLong(NEXT_BURN)) return;
        data.putLong(NEXT_BURN, now + 20L);
        if (player.hasEffect(net.minecraft.world.effect.MobEffects.FIRE_RESISTANCE)) return;
        var source = player.damageSources().onFire();
        int invulnerability = player.invulnerableTime;
        Pulse previous = PULSE.get();
        PULSE.set(new Pulse(player, source));
        try {
            player.invulnerableTime = Math.min(invulnerability, 10);
            player.hurt(source, 1f);
        } finally {
            player.invulnerableTime = Math.max(invulnerability, player.invulnerableTime);
            if (previous == null) PULSE.remove();
            else PULSE.set(previous);
        }
    }

    public static boolean owns(net.minecraft.world.damagesource.DamageSource source,
                               net.minecraft.world.entity.LivingEntity target) {
        Pulse pulse = PULSE.get();
        return pulse != null && pulse.player() == target && pulse.source() == source;
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST, receiveCanceled = true)
    public static void onFireAttack(LivingAttackEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || !player.isAlive() || player.isSpectator()
                || player.fireImmune() || player.getAbilities().invulnerable || player.isInWaterRainOrBubble()) return;
        long now = player.level().getGameTime();
        if (event.getSource().is(DamageTypes.ON_FIRE)) {
            if (player.getPersistentData().getLong(BURN_UNTIL) > now && !owns(event.getSource(), player)) {
                event.setCanceled(true);
            }
            return;
        }
        if (event.getSource().is(DamageTypes.LAVA)) ignite(player, LAVA_SECONDS, now);
        else if (event.getSource().is(DamageTypes.IN_FIRE)) ignite(player, FIRE_SECONDS, now);
    }

    public static void spendReactionFire(net.minecraft.world.entity.LivingEntity entity, int reactions) {
        if (entity.level().isClientSide() || reactions <= 0) return;
        long now = entity.level().getGameTime();
        var n = entity.getPersistentData();
        long owned = Math.max(0L, Math.min(300L, n.getLong(BURN_UNTIL) - now));
        int before = Math.max(entity.getRemainingFireTicks(), (int) owned);
        if (before <= 0) return;
        int left = (int) Math.max(0L, before - 60L * reactions);
        if (left == 0) {
            entity.clearFire();
        } else {
            entity.setRemainingFireTicks(left);
        }
        if (entity instanceof ServerPlayer player) {
            if (owned > 0) {
                if (left > 0) {
                    n.putLong(BURN_UNTIL, now + left);
                } else {
                    clearOwnedFire(player);
                }
            }
            fireFlag(player, left > 0);
        }
    }

    private static void ignite(ServerPlayer player, int seconds, long now) {
        var data = player.getPersistentData();
        long old = data.getLong(BURN_UNTIL);
        int duration = seconds * 20;
        if (old <= now) data.putLong(NEXT_BURN, now + 20L);
        data.putLong(BURN_UNTIL, Math.max(old, now + duration));
        if (player.getRemainingFireTicks() < duration) player.setRemainingFireTicks(duration);
        fireFlag(player, true);
    }

    private static void clearOwnedFire(ServerPlayer player) {
        var data = player.getPersistentData();
        if (!data.contains(BURN_UNTIL)) return;
        data.remove(BURN_UNTIL);
        data.remove(NEXT_BURN);
        fireFlag(player, player.getRemainingFireTicks() > 0 && !player.isSpectator() && !player.fireImmune());
    }

    private static void fireFlag(ServerPlayer player, boolean enabled) {
        ((EntityFireFlagAccessor) (Object) player).genshinerc$setFireFlag(ON_FIRE, enabled);
    }

    private static int contacts(ServerPlayer player) {
        var level = player.serverLevel();
        AABB body = player.getBoundingBox().deflate(1.0e-5);
        BlockPos low = BlockPos.containing(body.minX, body.minY, body.minZ);
        BlockPos high = BlockPos.containing(body.maxX, body.maxY, body.maxZ);
        int mask = 0;
        for (BlockPos pos : BlockPos.betweenClosed(low, high)) {
            if (!level.isLoaded(pos)) continue;
            var state = level.getBlockState(pos);
            if (state.is(BlockTags.FIRE)) mask |= FIRE_CONTACT;
            if (state.is(Blocks.POWDER_SNOW)) mask |= SNOW_CONTACT;
            var fluid = state.getFluidState();
            if (fluid.is(FluidTags.LAVA) && body.minY < pos.getY() + fluid.getHeight(level, pos)) {
                mask |= LAVA_CONTACT;
            }
        }
        return mask;
    }
}