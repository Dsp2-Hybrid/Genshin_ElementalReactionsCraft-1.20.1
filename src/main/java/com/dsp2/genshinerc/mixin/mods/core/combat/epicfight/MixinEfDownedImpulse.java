package com.dsp2.genshinerc.mixin.mods.core.combat.epicfight;

import com.dsp2.genshinerc.common.core.combat.zhenmie.ZhenMieImpactAPI;
import com.dsp2.genshinerc.common.core.combat.zhenmie.ZhenMieManager;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import yesman.epicfight.world.capabilities.entitypatch.HurtableEntityPatch;

@Mixin(value = HurtableEntityPatch.class, remap = false)
public abstract class MixinEfDownedImpulse {
    @Inject(method = "shouldCancelKnockback", at = @At("HEAD"), cancellable = true)
    private void genshinerc$allowExternalImpulse(CallbackInfoReturnable<Boolean> cir) {
        Object entity = ((HurtableEntityPatch<?>) (Object) this).getOriginal();
        if (entity instanceof LivingEntity living
                && (ZhenMieManager.staggered(living) || ZhenMieImpactAPI.dispatchingLaunch(living))) {
            cir.setReturnValue(false);
        }
    }
}
