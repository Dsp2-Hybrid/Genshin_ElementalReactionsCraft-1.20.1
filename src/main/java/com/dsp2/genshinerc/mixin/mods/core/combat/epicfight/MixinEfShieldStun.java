package com.dsp2.genshinerc.mixin.mods.core.combat.epicfight;

import com.dsp2.genshinerc.common.core.combat.shield.ShieldManager;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import yesman.epicfight.world.capabilities.entitypatch.LivingEntityPatch;
import yesman.epicfight.world.damagesource.StunType;

@Mixin(value = LivingEntityPatch.class, remap = false)
public abstract class MixinEfShieldStun {
    @Inject(
        method = "applyStun(Lyesman/epicfight/world/damagesource/StunType;F)Z",
        at = @At("HEAD"),
        cancellable = true,
        remap = false
    )
    private void genshinerc$shieldStun(
            StunType type,
            float time,
            CallbackInfoReturnable<Boolean> cir) {
        LivingEntityPatch<?> patch = (LivingEntityPatch<?>) (Object) this;
        LivingEntity entity = patch.getOriginal();
        if (type != StunType.KNOCKDOWN && ShieldManager.protectsFromImpact(entity)) {
            cir.setReturnValue(false);
        }
    }
}