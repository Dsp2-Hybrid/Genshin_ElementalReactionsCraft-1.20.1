package com.dsp2.genshinerc.mixin.mods.core.combat.epicfight;

import com.dsp2.genshinerc.common.core.combat.zhenmie.ZhenMieHitMotion;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import yesman.epicfight.api.animation.types.ActionAnimation;
import yesman.epicfight.api.asset.AssetAccessor;
import yesman.epicfight.world.capabilities.entitypatch.LivingEntityPatch;

import java.util.Optional;

@Mixin(value = ActionAnimation.class, remap = false)
public abstract class MixinEfControlledAnimationMotion {
    @Redirect(method = {
            "begin(Lyesman/epicfight/world/capabilities/entitypatch/LivingEntityPatch;)V",
            "tick(Lyesman/epicfight/world/capabilities/entitypatch/LivingEntityPatch;)V"
    }, at = @At(value = "INVOKE", target = "Ljava/util/Optional;orElse(Ljava/lang/Object;)Ljava/lang/Object;",
            ordinal = 0))
    private Object genshinerc$keepHitVelocity(Optional<?> property, Object fallback, LivingEntityPatch<?> patch) {
        return ZhenMieHitMotion.controlled(patch.getOriginal())
                ? Boolean.FALSE
                : property.isPresent() ? property.get() : fallback;
    }

    @Redirect(method = "linkTick(Lyesman/epicfight/world/capabilities/entitypatch/LivingEntityPatch;Lyesman/epicfight/api/asset/AssetAccessor;)V",
            at = @At(value = "INVOKE", target = "Ljava/util/Optional;orElse(Ljava/lang/Object;)Ljava/lang/Object;",
                    ordinal = 0))
    private Object genshinerc$keepHitVelocityDuringLink(Optional<?> property, Object fallback,
                                                        LivingEntityPatch<?> patch, AssetAccessor<?> animation) {
        return ZhenMieHitMotion.controlled(patch.getOriginal())
                ? Boolean.FALSE
                : property.isPresent() ? property.get() : fallback;
    }

    @Redirect(method = "begin(Lyesman/epicfight/world/capabilities/entitypatch/LivingEntityPatch;)V",
            at = @At(value = "INVOKE",
                    target = "Lyesman/epicfight/world/capabilities/entitypatch/LivingEntityPatch;beginAction(Lyesman/epicfight/api/animation/types/ActionAnimation;)V"),
            require = 0)
    private void genshinerc$keepCameraFacing(LivingEntityPatch<?> patch, ActionAnimation animation) {
        if (!ZhenMieHitMotion.controlled(patch.getOriginal())) patch.beginAction(animation);
    }

    @Inject(method = "validateMovement", at = @At("HEAD"), cancellable = true)
    private void genshinerc$skipRootMotion(LivingEntityPatch<?> patch, AssetAccessor<?> animation,
                                          CallbackInfoReturnable<Boolean> cir) {
        if (ZhenMieHitMotion.controlled(patch.getOriginal())) cir.setReturnValue(false);
    }
}
