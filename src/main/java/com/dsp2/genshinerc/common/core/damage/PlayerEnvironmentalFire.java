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
    private static final int FIRE_FLAG = 0;
    private static final int FIRE_SECONDS = 8;
    private static final int LAVA_SECONDS = 15;
    private static final int FIRE_CONTACT = 1;
    private static final int LAVA_CONTACT = 2;
    private static final int SNOW_CONTACT = 4;

    private PlayerEnvironmentalFire() {}

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onPlayerTick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.player instanceof ServerPlayer player)
                || !canBurn(player)) return;

        int contact = contacts(player);
        if (player.isInWaterRainOrBubble() || (contact & SNOW_CONTACT) != 0) {
            if (player.getRemainingFireTicks() > 0) player.clearFire();
        } else if ((contact & LAVA_CONTACT) != 0 || player.isInLava()) {
            player.setSecondsOnFire(LAVA_SECONDS);
        } else if ((contact & FIRE_CONTACT) != 0) {
            player.setSecondsOnFire(FIRE_SECONDS);
        }
        syncFireFlag(player);
    }

    @SubscribeEvent(priority = EventPriority.LOWEST, receiveCanceled = true)
    public static void onFireAttack(LivingAttackEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || !canBurn(player)
                || player.isInWaterRainOrBubble() || !(event.getAmount() > 0f)) return;

        int seconds;
        if (event.getSource().is(DamageTypes.LAVA)) {
            seconds = LAVA_SECONDS;
        } else if (event.getSource().is(DamageTypes.IN_FIRE)) {
            seconds = FIRE_SECONDS;
        } else {
            return;
        }

        if ((contacts(player) & SNOW_CONTACT) != 0) return;
        player.setSecondsOnFire(seconds);
        syncFireFlag(player);
    }

    private static boolean canBurn(ServerPlayer player) {
        return player.isAlive() && !player.isSpectator() && !player.getAbilities().invulnerable && !player.fireImmune();
    }

    private static void syncFireFlag(ServerPlayer player) {
        ((EntityFireFlagAccessor) (Object) player).genshinerc$setFireFlag(
                FIRE_FLAG, player.getRemainingFireTicks() > 0);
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
