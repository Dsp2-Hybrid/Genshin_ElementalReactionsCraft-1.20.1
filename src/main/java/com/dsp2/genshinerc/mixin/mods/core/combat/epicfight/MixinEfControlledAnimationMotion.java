package com.dsp2.genshinerc.mixin.mods.core.combat.epicfight;

import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import yesman.epicfight.api.animation.types.ActionAnimation;
import yesman.epicfight.api.animation.types.KnockdownAnimation;
import yesman.epicfight.api.animation.types.LongHitAnimation;
import yesman.epicfight.api.asset.AssetAccessor;
import yesman.epicfight.world.capabilities.entitypatch.LivingEntityPatch;

import java.util.Optional;

@Mixin(value = ActionAnimation.class, remap = false)
public abstract class MixinEfControlledAnimationMotion {
    @Redirect(method = {"begin(Lyesman/epicfight/world/capabilities/entitypatch/LivingEntityPatch;)V",
            "tick(Lyesman/epicfight/world/capabilities/entitypatch/LivingEntityPatch;)V"},
            at = @At(value = "INVOKE", target = "Ljava/util/Optional;orElse(Ljava/lang/Object;)Ljava/lang/Object;",
                    ordinal = 0))
    private Object genshinerc$preserveMomentum(Optional<?> property, Object fallback) {
        if ((Object) this instanceof LongHitAnimation) return Boolean.FALSE;
        return property.isPresent() ? property.get() : fallback;
    }

    @Redirect(method = "linkTick(Lyesman/epicfight/world/capabilities/entitypatch/LivingEntityPatch;Lyesman/epicfight/api/asset/AssetAccessor;)V",
            at = @At(value = "INVOKE", target = "Ljava/util/Optional;orElse(Ljava/lang/Object;)Ljava/lang/Object;",
                    ordinal = 0))
    private Object genshinerc$preserveMomentumDuringTransition(Optional<?> property, Object fallback) {
        if ((Object) this instanceof LongHitAnimation) return Boolean.FALSE;
        return property.isPresent() ? property.get() : fallback;
    }

    @Inject(method = "validateMovement", at = @At("HEAD"), cancellable = true)
    private void genshinerc$allowPhysicsDuringHitAnimation(LivingEntityPatch<?> patch, AssetAccessor<?> animation,
                                                          CallbackInfoReturnable<Boolean> cir) {
        if (!((Object) this instanceof LongHitAnimation)) return;
        LivingEntity entity = patch.getOriginal();
        if (entity == null) return;
        Vec3 velocity = entity.getDeltaMovement();
        if ((Object) this instanceof KnockdownAnimation || velocity.horizontalDistanceSqr() >= 0.0025
                || velocity.y > 0.02 || velocity.y < -0.15) {
            cir.setReturnValue(false);
        }
    }
}
