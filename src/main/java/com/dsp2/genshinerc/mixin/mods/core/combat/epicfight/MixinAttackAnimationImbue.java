package com.dsp2.genshinerc.mixin.mods.core.combat.epicfight;

import com.dsp2.genshinerc.common.core.combat.epicfight.EfElementalHit;
import com.dsp2.genshinerc.common.core.combat.zhenmie.ZhenMieAttackAPI;
import com.dsp2.genshinerc.common.core.element.FrozenControl;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import yesman.epicfight.api.animation.types.AttackAnimation;
import yesman.epicfight.api.animation.types.DynamicAnimation;
import yesman.epicfight.api.asset.AssetAccessor;
import yesman.epicfight.world.capabilities.entitypatch.LivingEntityPatch;
import yesman.epicfight.world.damagesource.EpicFightDamageSource;

@Mixin(value = AttackAnimation.class, remap = false)
public abstract class MixinAttackAnimationImbue {
    @Inject(method = "begin(Lyesman/epicfight/world/capabilities/entitypatch/LivingEntityPatch;)V", at = @At("HEAD"))
    private void genshinerc$beginAttachmentCast(LivingEntityPatch<?> patch, CallbackInfo ci) {
        EfElementalHit.beginCast(patch.getOriginal(), (AttackAnimation) (Object) this);
    }

    @Inject(method = "attackTick", at = @At("HEAD"), cancellable = true)
    private void genshinerc$lockAttackTick(LivingEntityPatch<?> patch,
                                          AssetAccessor<? extends DynamicAnimation> animation, CallbackInfo ci) {
        if (FrozenControl.locked(patch.getOriginal())) ci.cancel();
    }

    @Inject(method = "getEpicFightDamageSource(Lnet/minecraft/world/damagesource/DamageSource;Lyesman/epicfight/world/capabilities/entitypatch/LivingEntityPatch;Lnet/minecraft/world/entity/Entity;Lyesman/epicfight/api/animation/types/AttackAnimation$Phase;)Lyesman/epicfight/world/damagesource/EpicFightDamageSource;",
            at = @At("RETURN"))
    private void genshinerc$bindPhase(DamageSource original, LivingEntityPatch<?> patch, Entity target,
                                     AttackAnimation.Phase phase, CallbackInfoReturnable<EpicFightDamageSource> cir) {
        if (patch.isLogicalClient() || cir.getReturnValue() == null) return;
        AttackAnimation animation = (AttackAnimation) (Object) this;
        if (phase == null) {
            var player = patch.getAnimator().getPlayerFor(animation.getAccessor());
            phase = animation.getPhaseByTime(player.getElapsedTime());
        }
        EpicFightDamageSource source = cir.getReturnValue();
        ZhenMieAttackAPI.capture(patch.getOriginal(), source, animation, phase);
        EfElementalHit.convert(patch.getOriginal(), source, animation, phase);
    }
}
