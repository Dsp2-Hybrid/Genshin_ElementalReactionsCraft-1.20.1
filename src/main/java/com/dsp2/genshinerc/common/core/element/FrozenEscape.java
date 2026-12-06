package com.dsp2.genshinerc.common.core.element;

import com.dsp2.genshinerc.common.core.damage.DamageKind;
import com.dsp2.genshinerc.common.core.damage.DamageMapper;
import com.dsp2.genshinerc.common.core.reaction.Reaction;
import com.dsp2.genshinerc.common.core.reaction.ReactionDamage;
import com.dsp2.genshinerc.common.core.reaction.ReactionParticles;
import com.dsp2.genshinerc.common.core.reaction.ReactionSoundEvents;
import com.dsp2.genshinerc.common.network.GenshinercNetwork;
import com.dsp2.genshinerc.common.network.packet.reaction.FrozenEscapePacket;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingDamageEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.network.PacketDistributor;

@Mod.EventBusSubscriber(modid = "genshinerc")
public final class FrozenEscape {
    static final String KEY = "GenshinERC_FrozenEscape";
    private static final int WINDOW = 15;
    private static final int MIN_INTERVAL = 2;
    private static final float[] LOW = {0.05f, 0.15f, 0.35f, 0.55f};
    private static final float[] HIGH = {0.15f, 0.40f, 0.75f, 1.00f};

    private FrozenEscape() {}

    public static void press(ServerPlayer player) {
        if (FrozenControl.active(player) && !ElementAuraManager.escapeArmed(player)) return;
        if (!FrozenControl.active(player) || player.isSpectator()) {
            reset(player, false);
            return;
        }

        CompoundTag persistent = player.getPersistentData();
        CompoundTag data = persistent.getCompound(KEY);
        long now = player.level().getGameTime();
        int count = Mth.clamp(data.getInt("count"), 0, 4);
        long elapsed = count == 0 ? Long.MAX_VALUE : now - data.getLong("last");
        if (elapsed >= 0 && elapsed < MIN_INTERVAL) return;
        count = elapsed >= 0 && elapsed <= WINDOW ? Math.min(4, count + 1) : 1;
        float chance = chance(player, count);

        if (player.getRandom().nextFloat() < chance) {
            thaw(player, true);
            sync(player, 0, 0L, chance, true);
            return;
        }

        data.putInt("count", count);
        data.putLong("last", now);
        persistent.put(KEY, data);
        sync(player, count, now + WINDOW + 1L, chance, false);
    }

    private static float chance(ServerPlayer player, int count) {
        float gauge = ElementAuraManager.amount(player, ElementType.FROZEN);
        float toughness = Mth.clamp(gauge / 3.6f, 0f, 1f);
        float weight = 1f - (float) Math.sqrt(toughness);
        return Mth.lerp(weight, LOW[count - 1], HIGH[count - 1]);
    }

    public static boolean thaw(LivingEntity entity, boolean effects) {
        if (!(entity instanceof ServerPlayer player) || !FrozenControl.active(player)) return false;
        ElementAuraManager.remove(player, ElementType.FROZEN, true);
        ElementAuraManager.save(player);
        if (effects) {
            ReactionSoundEvents.playShatter(player);
            ReactionParticles.spawnShatter(player);
        }
        return true;
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void damage(LivingDamageEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || event.getAmount() <= 0f || !FrozenControl.active(player)) return;
        if (ReactionDamage.reactionOf(event.getSource()) == Reaction.SUPERCONDUCT
                || DamageMapper.classify(event.getSource()) == DamageKind.PYRO) thaw(player, true);
    }

    @SubscribeEvent
    public static void tick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.player instanceof ServerPlayer player)) return;
        CompoundTag data = player.getPersistentData().getCompound(KEY);
        int count = data.getInt("count");
        if (count <= 0) return;
        long elapsed = player.level().getGameTime() - data.getLong("last");
        if (!FrozenControl.active(player) || elapsed < 0 || elapsed > WINDOW) reset(player, true);
    }

    @SubscribeEvent
    public static void login(PlayerEvent.PlayerLoggedInEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        CompoundTag data = player.getPersistentData().getCompound(KEY);
        int count = Mth.clamp(data.getInt("count"), 0, 4);
        long last = data.getLong("last");
        long now = player.level().getGameTime();
        long expiry = last + WINDOW + 1L;
        if (FrozenControl.active(player) && count > 0 && last <= now && now < expiry) {
            sync(player, count, expiry, chance(player, count), false);
        } else {
            reset(player, true);
        }
    }

    @SubscribeEvent
    public static void clonePlayer(PlayerEvent.Clone event) {
        if (event.isWasDeath()) return;
        var old = event.getOriginal().getPersistentData().get(KEY);
        if (old != null) event.getEntity().getPersistentData().put(KEY, old.copy());
    }

    static void reset(ServerPlayer player, boolean notify) {
        boolean present = player.getPersistentData().contains(KEY);
        player.getPersistentData().remove(KEY);
        if (notify && present) sync(player, 0, 0L, 0f, false);
    }

    private static void sync(ServerPlayer player, int count, long expires, float chance, boolean escaped) {
        GenshinercNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(() -> player),
                new FrozenEscapePacket.State(count, expires, chance, escaped));
    }
}
