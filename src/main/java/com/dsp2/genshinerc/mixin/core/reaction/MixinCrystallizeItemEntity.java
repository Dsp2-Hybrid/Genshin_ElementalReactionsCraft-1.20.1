package com.dsp2.genshinerc.mixin.core.reaction;

import com.dsp2.genshinerc.common.core.reaction.CrystallizeShardDrop;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(ItemEntity.class)
public abstract class MixinCrystallizeItemEntity {
    @Shadow private int pickupDelay;

    @Unique private boolean genshinerc$buoyant;

    @Inject(method = "playerTouch", at = @At("HEAD"), cancellable = true)
    private void genshinerc$collect(Player player, CallbackInfo callback) {
        ItemEntity shard = (ItemEntity) (Object) this;
        if (!CrystallizeShardDrop.isShard(shard.getItem())) return;

        callback.cancel();
        if (pickupDelay <= 0) CrystallizeShardDrop.collect(shard, player);
    }

    @Inject(method = "hasPickUpDelay", at = @At("HEAD"), cancellable = true)
    private void genshinerc$preventMobPickup(CallbackInfoReturnable<Boolean> callback) {
        ItemEntity shard = (ItemEntity) (Object) this;
        if (CrystallizeShardDrop.isShard(shard.getItem())) callback.setReturnValue(true);
    }

    @Inject(method = "isMergable", at = @At("HEAD"), cancellable = true)
    private void genshinerc$preventMerge(CallbackInfoReturnable<Boolean> callback) {
        ItemEntity shard = (ItemEntity) (Object) this;
        if (CrystallizeShardDrop.isShard(shard.getItem())) callback.setReturnValue(false);
    }

    @Inject(method = "fireImmune", at = @At("HEAD"), cancellable = true)
    private void genshinerc$fireImmune(CallbackInfoReturnable<Boolean> callback) {
        ItemEntity shard = (ItemEntity) (Object) this;
        if (CrystallizeShardDrop.isShard(shard.getItem())) callback.setReturnValue(true);
    }

    @Inject(method = "hurt", at = @At("HEAD"), cancellable = true)
    private void genshinerc$ignoreFireDamage(DamageSource source, float damage, CallbackInfoReturnable<Boolean> callback) {
        ItemEntity shard = (ItemEntity) (Object) this;
        if (source.is(DamageTypeTags.IS_FIRE) && CrystallizeShardDrop.isShard(shard.getItem())) {
            callback.setReturnValue(false);
        }
    }

    @Inject(method = "tick", at = @At("HEAD"), cancellable = true)
    private void genshinerc$floatShard(CallbackInfo callback) {
        ItemEntity shard = (ItemEntity) (Object) this;
        if (shard.level().isClientSide()) return;

        if (!CrystallizeShardDrop.isShard(shard.getItem())) {
            genshinerc$leaveFluid(shard);
            return;
        }

        CrystallizeShardDrop.initializeExisting(shard);
        if (CrystallizeShardDrop.expired(shard)) {
            shard.discard();
            callback.cancel();
            return;
        }
        double surface = genshinerc$fluidSurface(shard);
        if (!Double.isFinite(surface)) {
            genshinerc$restoreGravity(shard);
            return;
        }

        genshinerc$buoyant = true;

        if (!shard.isNoGravity()) {
            shard.setNoGravity(true);
            shard.hasImpulse = true;
        }

        shard.fallDistance = 0.0F;

        Vec3 velocity = shard.getDeltaMovement();
        double error = surface + 0.025 - shard.getY();
        double rise = Mth.clamp(velocity.y * 0.44 + error * 0.34, -0.10, 0.24);
        shard.setDeltaMovement(velocity.x * 0.78, rise, velocity.z * 0.78);
        shard.hasImpulse = true;
    }

    @Unique
    private void genshinerc$leaveFluid(ItemEntity shard) {
        if (!genshinerc$buoyant) {
            return;
        }

        genshinerc$buoyant = false;

        if (shard.isNoGravity()) {
            shard.setNoGravity(false);
            shard.hasImpulse = true;
        }
    }

    @Unique
    private void genshinerc$restoreGravity(ItemEntity shard) {
        boolean wasBuoyant = genshinerc$buoyant;

        genshinerc$buoyant = false;

        if (shard.isNoGravity()) {
            shard.setNoGravity(false);
            shard.hasImpulse = true;
        }

        if (wasBuoyant) {
            Vec3 velocity = shard.getDeltaMovement();

            if (velocity.y > 0.0D) {
                shard.setDeltaMovement(
                        velocity.x,
                        0.0D,
                        velocity.z
                );
            }

            shard.fallDistance = 0.0F;
            shard.hasImpulse = true;
        }
    }

    @Unique
    private static double genshinerc$fluidSurface(ItemEntity shard) {
        Level level = shard.level();
        AABB box = shard.getBoundingBox().deflate(1.0e-4);
        BlockPos low = BlockPos.containing(box.minX, box.minY - 0.24, box.minZ);
        BlockPos high = BlockPos.containing(box.maxX, box.maxY, box.maxZ);
        double highest = Double.NEGATIVE_INFINITY;

        for (BlockPos pos : BlockPos.betweenClosed(low, high)) {
            var fluid = level.getFluidState(pos);
            if (!fluid.is(FluidTags.WATER) && !fluid.is(FluidTags.LAVA)) continue;
            double top = pos.getY() + fluid.getHeight(level, pos);
            if (top >= box.minY - 0.15 && pos.getY() < box.maxY) highest = Math.max(highest, top);
        }
        return highest;
    }
}
