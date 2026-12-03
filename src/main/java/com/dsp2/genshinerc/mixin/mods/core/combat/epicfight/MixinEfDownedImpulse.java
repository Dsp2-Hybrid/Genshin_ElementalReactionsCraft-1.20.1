package com.dsp2.genshinerc.mixin.mods.core.combat.epicfight;

import com.dsp2.genshinerc.common.core.combat.shield.ShieldManager;
import com.dsp2.genshinerc.common.core.combat.zhenmie.ZhenMieHitMotion;
import com.dsp2.genshinerc.common.core.combat.zhenmie.ZhenMieImpactAPI;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import yesman.epicfight.world.capabilities.entitypatch.HurtableEntityPatch;

@Mixin(value = HurtableEntityPatch.class, remap = false)
public abstract class MixinEfDownedImpulse {
    @Inject(method = "shouldCancelKnockback()Z", at = @At("HEAD"), cancellable = true)
    private void genshinerc$resolveIncomingKnockback(CallbackInfoReturnable<Boolean> cir) {
        Object original = ((HurtableEntityPatch<?>) (Object) this).getOriginal();
        if (!(original instanceof LivingEntity entity) || entity.level().isClientSide()) return;

        if (ShieldManager.protectsFromImpact(entity) || ZhenMieImpactAPI.isImmune(entity)) {
            cir.setReturnValue(true);
        } else if (ZhenMieHitMotion.controlled(entity) || ZhenMieImpactAPI.dispatchingLaunch(entity)) {
            cir.setReturnValue(!ZhenMieHitMotion.canPush(entity));
        }
    }

    @Inject(method = "knockBackEntity(Lnet/minecraft/world/phys/Vec3;F)V", at = @At("HEAD"), cancellable = true)
    private void genshinerc$protectAgainstNativeEpicFightKnockback(Vec3 sourcePosition, float power, CallbackInfo ci) {
        Object original = ((HurtableEntityPatch<?>) (Object) this).getOriginal();
        if (!(original instanceof LivingEntity entity) || entity.level().isClientSide()) return;

        if (ShieldManager.protectsFromImpact(entity) || ZhenMieImpactAPI.isImmune(entity)
                || (ZhenMieHitMotion.controlled(entity) && !ZhenMieHitMotion.canPush(entity))) {
            ci.cancel();
        }
    }

    @Inject(method = "knockBackEntity(Lnet/minecraft/world/phys/Vec3;F)V", at = @At("RETURN"))
    private void genshinerc$captureNativeEpicFightKnockback(Vec3 sourcePosition, float power, CallbackInfo ci) {
        Object original = ((HurtableEntityPatch<?>) (Object) this).getOriginal();
        if (power > 0f && original instanceof LivingEntity entity) {
            ZhenMieHitMotion.recordNativeMotion(entity, entity.getDeltaMovement());
        }
    }
}
