package com.dsp2.genshinerc.mixin.core.reaction;

import com.dsp2.genshinerc.common.core.combat.zhenmie.ZhenMieHitMotion;
import com.dsp2.genshinerc.common.core.element.FrozenControl;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(LivingEntity.class)
public abstract class MixinLivingActionLock {
    @ModifyVariable(method = "travel(Lnet/minecraft/world/phys/Vec3;)V", at = @At("HEAD"), argsOnly = true)
    private Vec3 genshinerc$lockTravelInput(Vec3 input) {
        LivingEntity entity = (LivingEntity) (Object) this;
        ZhenMieHitMotion.beforeTravel(entity);
        return ZhenMieHitMotion.controlled(entity) || FrozenControl.locked(entity) ? Vec3.ZERO : input;
    }

    @Redirect(method = "travel(Lnet/minecraft/world/phys/Vec3;)V",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/LivingEntity;isEffectiveAi()Z"),
            require = 0)
    private boolean genshinerc$allowPassiveTravelWithoutAi(LivingEntity entity) {
        return entity.isEffectiveAi() || genshinerc$runPassiveTravel(entity);
    }

    @Redirect(method = "travel(Lnet/minecraft/world/phys/Vec3;)V",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/LivingEntity;isControlledByLocalInstance()Z"),
            require = 0)
    private boolean genshinerc$allowPassiveTravelOnServer(LivingEntity entity) {
        return entity.isControlledByLocalInstance() || genshinerc$runPassiveTravel(entity);
    }

    @Unique
    private boolean genshinerc$runPassiveTravel(LivingEntity entity) {
        return !entity.level().isClientSide() && entity instanceof Mob mob
                && mob.isNoAi() && !mob.isVehicle() && ZhenMieHitMotion.usesPassivePhysics(entity);
    }

    @Redirect(method = "hurt(Lnet/minecraft/world/damagesource/DamageSource;F)Z",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/LivingEntity;knockback(DDD)V"),
            require = 0)
    private void genshinerc$respectShieldBeforeDamage(LivingEntity entity, double strength, double x, double z,
                                                      DamageSource source, float amount) {
        if (!ZhenMieHitMotion.wasShielded(entity, source)) {
            entity.knockback(strength, x, z);
        }
    }

    @Redirect(method = "knockback(DDD)V", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/entity/LivingEntity;setDeltaMovement(DDD)V"), require = 0)
    private void genshinerc$captureVanillaKnockback(LivingEntity entity, double x, double y, double z) {
        entity.setDeltaMovement(x, y, z);
        ZhenMieHitMotion.recordNativeMotion(entity, entity.getDeltaMovement());
    }

    @Redirect(method = "knockback(DDD)V", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/entity/LivingEntity;setDeltaMovement(Lnet/minecraft/world/phys/Vec3;)V"),
            require = 0)
    private void genshinerc$captureVanillaKnockbackVector(LivingEntity entity, Vec3 velocity) {
        entity.setDeltaMovement(velocity);
        ZhenMieHitMotion.recordNativeMotion(entity, entity.getDeltaMovement());
    }
}
