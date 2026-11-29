package com.dsp2.genshinerc.mixin.mods.core.combat.epicfight;

import com.dsp2.genshinerc.common.core.combat.zhenmie.ZhenMieManager;
import com.dsp2.genshinerc.common.core.element.FrozenControl;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import yesman.epicfight.api.animation.types.EntityState;
import yesman.epicfight.api.utils.AttackResult;
import yesman.epicfight.api.utils.datastruct.TypeFlexibleHashMap;
import yesman.epicfight.world.capabilities.entitypatch.LivingEntityPatch;

@Mixin(value = LivingEntityPatch.class, remap = false)
public abstract class MixinEfKnockdownDamage {
    @Unique
    private EntityState genshinerc$controlledState;

    @Inject(method = "getEntityState", at = @At("RETURN"), cancellable = true)
    private void genshinerc$applyActionLock(CallbackInfoReturnable<EntityState> cir) {
        LivingEntityPatch<?> patch = (LivingEntityPatch<?>) (Object) this;
        LivingEntity entity = patch.getOriginal();
        if (entity == null || !FrozenControl.locked(entity)) return;

        if (genshinerc$controlledState == null) {
            var state = new EntityState(new TypeFlexibleHashMap<>(true));
            state.setState(EntityState.INACTION, true);
            state.setState(EntityState.MOVEMENT_LOCKED, true);
            state.setState(EntityState.CAN_BASIC_ATTACK, false);
            state.setState(EntityState.CAN_SKILL_EXECUTION, false);
            state.setState(EntityState.CAN_USE_ITEM, false);
            state.setState(EntityState.CAN_SWITCH_HAND_ITEM, false);
            state.setState(EntityState.HURT_LEVEL, 2);
            genshinerc$controlledState = state;
        }
        genshinerc$controlledState.setState(EntityState.HURT_LEVEL,
                entity.level().isClientSide() || ZhenMieManager.paralyzed(entity) ? 2 : 1);
        cir.setReturnValue(genshinerc$controlledState);
    }

    @Inject(method = "tryHurt(Lnet/minecraft/world/damagesource/DamageSource;F)Lyesman/epicfight/api/utils/AttackResult;",
            at = @At("HEAD"), cancellable = true)
    private void genshinerc$damageDuringKnockdown(DamageSource source, float amount,
                                                  CallbackInfoReturnable<AttackResult> cir) {
        LivingEntityPatch<?> patch = (LivingEntityPatch<?>) (Object) this;
        LivingEntity entity = patch.getOriginal();
        EntityState state = patch.getEntityState();
        if (entity != null && (ZhenMieManager.paralyzed(entity)
                || (state != null && state.getState(EntityState.KNOCKDOWN)))) {
            cir.setReturnValue(AttackResult.success(amount));
        }
    }
}
