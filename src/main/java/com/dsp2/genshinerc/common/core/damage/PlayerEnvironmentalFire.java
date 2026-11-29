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

        if (!player.isAlive() || player.isSpectator() || player.fireImmune()) {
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
        if ((contact & LAVA_CONTACT) != 0 || player.isInLava()) {
            ignite(player, LAVA_SECONDS, now);
        } else if ((contact & FIRE_CONTACT) != 0) {
            ignite(player, FIRE_SECONDS, now);
        }

        if (player.getPersistentData().contains(BURN_UNTIL)) {
            long remaining = player.getPersistentData().getLong(BURN_UNTIL) - now;
            if (remaining <= 0) {
                clearOwnedFire(player);
            } else {
                if (player.getRemainingFireTicks() < remaining) {
                    player.setRemainingFireTicks((int) Math.min(300L, remaining));
                }
                fireFlag(player, true);
            }
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST, receiveCanceled = true)
    public static void onFireAttack(LivingAttackEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || !player.isAlive() || player.isSpectator()
                || player.fireImmune() || player.isInWaterRainOrBubble()) return;
        int seconds;
        if (event.getSource().is(DamageTypes.LAVA)) seconds = LAVA_SECONDS;
        else if (event.getSource().is(DamageTypes.IN_FIRE)) seconds = FIRE_SECONDS;
        else return;
        ignite(player, seconds, player.level().getGameTime());
    }

    private static void ignite(ServerPlayer player, int seconds, long now) {
        var data = player.getPersistentData();
        long current = data.getLong(BURN_UNTIL);
        if (current - now >= seconds * 20L - 1L) return;
        player.setSecondsOnFire(seconds);
        int duration = player.getAbilities().invulnerable ? seconds * 20
                : Math.max(0, player.getRemainingFireTicks());
        if (duration <= 0) return;
        data.putLong(BURN_UNTIL, Math.max(current, now + Math.min(duration, seconds * 20)));
        fireFlag(player, true);
    }

    private static void clearOwnedFire(ServerPlayer player) {
        if (!player.getPersistentData().contains(BURN_UNTIL)) return;
        player.getPersistentData().remove(BURN_UNTIL);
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
