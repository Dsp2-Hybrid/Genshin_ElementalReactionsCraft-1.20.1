package com.dsp2.genshinerc.mixin.core.reaction;

import com.dsp2.genshinerc.common.core.combat.zhenmie.ZhenMieHitMotion;
import com.dsp2.genshinerc.common.core.combat.zhenmie.ZhenMieMotionTrace;
import com.dsp2.genshinerc.common.core.element.FrozenControl;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(LivingEntity.class)
public abstract class MixinLivingActionLock {
    @Unique
    private Vec3 genshinerc$beforeKnockback;

    @Inject(method = "tick()V", at = @At("HEAD"))
    private void genshinerc$captureClientVelocityBeforeAnimation(CallbackInfo ci) {
        LivingEntity entity = (LivingEntity) (Object) this;
        ZhenMieMotionTrace.sample(entity, "LIVING_HEAD");
        ZhenMieHitMotion.captureClientMotion(entity);
    }

    @ModifyVariable(method = "travel(Lnet/minecraft/world/phys/Vec3;)V", at = @At("HEAD"), argsOnly = true)
    private Vec3 genshinerc$lockTravelInput(Vec3 input) {
        LivingEntity entity = (LivingEntity) (Object) this;
        boolean tracing = ZhenMieMotionTrace.sampling(entity);
        Vec3 before = tracing ? entity.getDeltaMovement() : null;

        ZhenMieHitMotion.beforeTravel(entity);
        boolean locked = ZhenMieHitMotion.controlled(entity) || FrozenControl.locked(entity);

        if (tracing) {
            ZhenMieMotionTrace.note(entity, "TRAVEL_IN", "input=%s locked=%s before=%s %s",
                    input, locked, before, ZhenMieMotionTrace.state(entity));
        }

        return locked ? Vec3.ZERO : input;
    }

    @Inject(method = "travel(Lnet/minecraft/world/phys/Vec3;)V", at = @At("RETURN"))
    private void genshinerc$traceTravelResult(Vec3 input, CallbackInfo ci) {
        ZhenMieMotionTrace.sample((LivingEntity) (Object) this, "TRAVEL_OUT");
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
        if (!ZhenMieHitMotion.usesPassivePhysics(entity)) return false;

        if (entity.level().isClientSide()) {
            return entity instanceof Player player && player.isLocalPlayer();
        }

        return entity instanceof Mob mob && mob.isNoAi() && !mob.isVehicle();
    }

    @Redirect(method = "hurt(Lnet/minecraft/world/damagesource/DamageSource;F)Z",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/LivingEntity;knockback(DDD)V"),
            require = 0)
    private void genshinerc$respectShieldBeforeDamage(LivingEntity entity, double strength, double x, double z,
                                                      DamageSource source, float amount) {
        if (ZhenMieHitMotion.wasShielded(entity, source)) {
            ZhenMieMotionTrace.note(entity, "VANILLA_KNOCKBACK_BLOCKED", "source=%s", source.getMsgId());
            return;
        }

        entity.knockback(strength, x, z);
    }

    @Inject(method = "knockback(DDD)V", at = @At("HEAD"))
    private void genshinerc$rememberVelocityBeforeKnockback(double strength, double x, double z, CallbackInfo ci) {
        LivingEntity entity = (LivingEntity) (Object) this;
        genshinerc$beforeKnockback = entity.level().isClientSide() ? null : entity.getDeltaMovement();
    }

    @Inject(method = "knockback(DDD)V", at = @At("RETURN"))
    private void genshinerc$captureNativeKnockback(double strength, double x, double z, CallbackInfo ci) {
        LivingEntity entity = (LivingEntity) (Object) this;
        Vec3 previous = genshinerc$beforeKnockback;
        genshinerc$beforeKnockback = null;
        if (previous == null) return;

        Vec3 velocity = entity.getDeltaMovement();
        ZhenMieMotionTrace.note(entity, "VANILLA_KNOCKBACK_RESULT", "strength=%.5f before=%s after=%s",
                strength, previous, velocity);

        if (velocity.distanceToSqr(previous) > 1.0e-10) {
            ZhenMieHitMotion.recordNativeMotion(entity, velocity);
        }
    }
}
