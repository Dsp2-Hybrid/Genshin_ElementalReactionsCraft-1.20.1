package com.dsp2.genshinerc.mixin.mods.core.combat.epicfight;

import com.dsp2.genshinerc.common.core.element.FrozenControl;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import yesman.epicfight.api.animation.ServerAnimator;
import yesman.epicfight.api.animation.types.AttackAnimation;
import yesman.epicfight.api.animation.types.DynamicAnimation;
import yesman.epicfight.api.animation.types.StaticAnimation;
import yesman.epicfight.api.asset.AssetAccessor;
import yesman.epicfight.world.capabilities.entitypatch.LivingEntityPatch;

@Mixin(value = ServerAnimator.class, remap = false)
public abstract class MixinServerAnimatorControl {
    @Shadow
    protected AssetAccessor<? extends DynamicAnimation> nextAnimation;

    @Unique
    private LivingEntityPatch<?> genshinerc$ownerPatch;

    @Inject(method = "<init>", at = @At("RETURN"))
    private void genshinerc$captureOwner(LivingEntityPatch<?> patch, CallbackInfo ci) {
        genshinerc$ownerPatch = patch;
    }

    @Unique
    private boolean genshinerc$blocked(AssetAccessor<? extends DynamicAnimation> animation) {
        return genshinerc$ownerPatch != null && genshinerc$ownerPatch.getOriginal() != null
                && animation != null && FrozenControl.locked(genshinerc$ownerPatch.getOriginal())
                && animation.get() instanceof AttackAnimation;
    }

    @Inject(method = "playAnimation", at = @At("HEAD"), cancellable = true)
    private void genshinerc$preventAttack(AssetAccessor<? extends StaticAnimation> animation,
                                          float transitionTime, CallbackInfo ci) {
        if (genshinerc$blocked(animation)) ci.cancel();
    }

    @Inject(method = {"playAnimationInstantly", "reserveAnimation"}, at = @At("HEAD"), cancellable = true)
    private void genshinerc$preventQueuedAttack(AssetAccessor<? extends StaticAnimation> animation, CallbackInfo ci) {
        if (genshinerc$blocked(animation)) ci.cancel();
    }

    @Inject(method = "tick", at = @At("HEAD"))
    private void genshinerc$discardQueuedAttack(CallbackInfo ci) {
        if (genshinerc$blocked(nextAnimation)) nextAnimation = null;
    }
}
