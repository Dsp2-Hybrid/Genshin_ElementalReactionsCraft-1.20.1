package com.dsp2.genshinerc.mixin.mods.core.combat.epicfight;

import com.dsp2.genshinerc.common.core.combat.epicfight.ZhenMieCombatEvents;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import yesman.epicfight.api.animation.AnimationManager.AnimationAccessor;
import yesman.epicfight.api.animation.types.StaticAnimation;
import yesman.epicfight.skill.SkillContainer;
import yesman.epicfight.skill.guard.GuardSkill;
import yesman.epicfight.skill.guard.ParryingSkill;
import yesman.epicfight.world.capabilities.entitypatch.player.PlayerPatch;
import yesman.epicfight.world.capabilities.item.CapabilityItem;
import yesman.epicfight.world.entity.eventlistener.TakeDamageEvent;

@Mixin(value = ParryingSkill.class, remap = false)
public abstract class MixinParryingSkill {
    @Inject(method = "guard", at = @At("HEAD"), cancellable = true)
    private void genshinerc$canParry(SkillContainer container, CapabilityItem item, TakeDamageEvent.Attack event,
                                     float knockback, float impact, boolean advanced, CallbackInfo ci) {
        if (!ZhenMieCombatEvents.allowsGuard(event.getPlayerPatch().getOriginal(), event.getDamageSource())) ci.cancel();
    }

    @WrapOperation(method = "guard", at = @At(value = "INVOKE",
            target = "Lyesman/epicfight/skill/guard/ParryingSkill;getGuardMotion(Lyesman/epicfight/skill/SkillContainer;Lyesman/epicfight/world/capabilities/entitypatch/player/PlayerPatch;Lyesman/epicfight/world/capabilities/item/CapabilityItem;Lyesman/epicfight/skill/guard/GuardSkill$BlockType;)Lyesman/epicfight/api/animation/AnimationManager$AnimationAccessor;"))
    private AnimationAccessor<? extends StaticAnimation> genshinerc$guardMotion(
            ParryingSkill skill, SkillContainer container, PlayerPatch<?> patch, CapabilityItem weapon,
            GuardSkill.BlockType blockType, Operation<AnimationAccessor<? extends StaticAnimation>> original,
            SkillContainer guardContainer, CapabilityItem guardWeapon, TakeDamageEvent.Attack event,
            float knockback, float impact, boolean advanced) {
        if (blockType == GuardSkill.BlockType.GUARD_BREAK) ZhenMieCombatEvents.markGuardBreak(event);
        return original.call(skill, container, patch, weapon, blockType);
    }
}
