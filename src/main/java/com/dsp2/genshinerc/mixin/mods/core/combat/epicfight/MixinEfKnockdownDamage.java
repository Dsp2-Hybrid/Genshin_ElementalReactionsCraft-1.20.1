package com.dsp2.genshinerc.mixin.mods.core.combat.epicfight;

import net.minecraft.world.damagesource.DamageSource;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import yesman.epicfight.api.animation.types.EntityState;
import yesman.epicfight.api.utils.AttackResult;
import yesman.epicfight.world.capabilities.entitypatch.LivingEntityPatch;

@Mixin(value = LivingEntityPatch.class, remap = false)
public abstract class MixinEfKnockdownDamage {
    @Inject(
        method = "tryHurt(Lnet/minecraft/world/damagesource/DamageSource;F)Lyesman/epicfight/api/utils/AttackResult;",
        at = @At("HEAD"),
        cancellable = true,
        remap = false
    )
    private void genshinerc$damageDuringKnockdown(
            DamageSource source,
            float amount,
            CallbackInfoReturnable<AttackResult> cir) {
        LivingEntityPatch<?> patch = (LivingEntityPatch<?>) (Object) this;
        if (patch.getEntityState().getState(EntityState.KNOCKDOWN)) {
            cir.setReturnValue(AttackResult.success(amount));
        }
    }
}