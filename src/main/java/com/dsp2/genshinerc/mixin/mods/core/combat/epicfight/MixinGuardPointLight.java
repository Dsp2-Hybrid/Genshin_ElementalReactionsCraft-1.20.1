package com.dsp2.genshinerc.mixin.mods.core.combat.epicfight;

import com.dsp2.genshinerc.common.core.combat.epicfight.GuardLightEvents;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import yesman.epicfight.skill.SkillContainer;
import yesman.epicfight.skill.guard.GuardSkill;
import yesman.epicfight.skill.guard.ImpactGuardSkill;
import yesman.epicfight.skill.guard.ParryingSkill;
import yesman.epicfight.world.capabilities.entitypatch.player.PlayerPatch;
import yesman.epicfight.world.capabilities.item.CapabilityItem;
import yesman.epicfight.world.entity.eventlistener.TakeDamageEvent;

@Mixin(value = {GuardSkill.class, ImpactGuardSkill.class, ParryingSkill.class}, remap = false)
public abstract class MixinGuardPointLight {
    @Inject(method = "guard", at = @At("HEAD"), require = 0)
    private void genshinerc$beginGuardLight(SkillContainer container, CapabilityItem weapon, TakeDamageEvent.Attack event,
                                           float knockback, float impact, boolean advanced, CallbackInfo ci) {
        GuardLightEvents.begin(event.getPlayerPatch().getOriginal());
    }

    @Inject(method = "getGuardMotion", at = @At("HEAD"), require = 0)
    private void genshinerc$guardBreakLight(SkillContainer container, PlayerPatch<?> patch, CapabilityItem weapon,
                                          GuardSkill.BlockType type, CallbackInfoReturnable<?> cir) {
        if (type == GuardSkill.BlockType.GUARD_BREAK) GuardLightEvents.breakMotion(patch.getOriginal());
    }

    @Inject(method = "dealEvent", at = @At("RETURN"), require = 0)
    private void genshinerc$guardLight(PlayerPatch<?> patch, TakeDamageEvent.Attack event, boolean advanced, CallbackInfo ci) {
        GuardLightEvents.emit(patch.getOriginal(), event);
    }
}
