package com.dsp2.genshinerc.mixin.mods.core.combat.epicfight;

import com.dsp2.genshinerc.common.core.combat.epicfight.ZhenMieCombatEvents;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import yesman.epicfight.skill.guard.ImpactGuardSkill;
import yesman.epicfight.world.capabilities.entitypatch.player.PlayerPatch;
import yesman.epicfight.world.entity.eventlistener.TakeDamageEvent;

@Mixin(value = ImpactGuardSkill.class, remap = false)
public abstract class MixinImpactGuardSkill {
    @WrapOperation(method = "dealEvent", at = @At(value = "INVOKE",
            target = "Lyesman/epicfight/world/capabilities/entitypatch/player/PlayerPatch;countHurtTime(F)V"))
    private void genshinerc$guardHurtTime(PlayerPatch<?> receiver, float damage, Operation<Void> original,
                                         PlayerPatch<?> patch, TakeDamageEvent.Attack event, boolean advanced) {
        if (ZhenMieCombatEvents.shouldCountGuardHurtTime(patch.getOriginal(), event)) {
            original.call(receiver, damage);
        }
    }

    @Inject(method = "dealEvent", at = @At("RETURN"))
    private void genshinerc$onGuard(PlayerPatch<?> patch, TakeDamageEvent.Attack event, boolean advanced,
                                    CallbackInfo ci) {
        ZhenMieCombatEvents.onGuard(patch.getOriginal(), event);
    }
}
