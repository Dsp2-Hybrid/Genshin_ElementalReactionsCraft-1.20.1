package com.dsp2.genshinerc.mixin.core.damage;

import com.dsp2.genshinerc.server.render.damageindicator.DamageServerEventHandler;

import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(LivingEntity.class)
public abstract class MixinLivingEntityArmor {
    @Shadow
    protected abstract void hurtArmor(DamageSource source, float amount);

    @Inject(method = "getDamageAfterArmorAbsorb", at = @At("HEAD"), cancellable = true)
    private void genshinerc$skipVanillaArmor(DamageSource source, float amount, CallbackInfoReturnable<Float> cir) {
        if (com.dsp2.genshinerc.common.core.damage.EnvironmentDamageHandler.bypassesProtection(source)) {
            cir.setReturnValue(amount);
            return;
        }
        if (!source.is(DamageTypeTags.BYPASSES_ARMOR)) {
            this.hurtArmor(source, amount);
        }
        cir.setReturnValue(amount);
    }

    @Inject(method = "getDamageAfterMagicAbsorb", at = @At("HEAD"), cancellable = true)
    private void genshinerc$skipTrueDamageMitigation(DamageSource source, float amount, CallbackInfoReturnable<Float> cir) {
        if (com.dsp2.genshinerc.common.core.damage.EnvironmentDamageHandler.bypassesProtection(source)) {
            var entity = (LivingEntity) (Object) this;
            if (!entity.level().isClientSide()) {
                com.dsp2.genshinerc.common.core.damage.EnvironmentDamageHandler.skipAbsorption(entity, source);
            }
            cir.setReturnValue(amount);
        }
    }

    @Inject(method = "hurt", at = @At("HEAD"))
    private void genshinerc$beginHit(DamageSource source, float amount, CallbackInfoReturnable<Boolean> cir) {
        com.dsp2.genshinerc.common.core.damage.EnvironmentDamageHandler.begin((LivingEntity) (Object) this, source);
        DamageServerEventHandler.begin((LivingEntity) (Object) this, source);
    }

    @Inject(method = "hurt", at = @At("RETURN"))
    private void genshinerc$endHit(DamageSource source, float amount, CallbackInfoReturnable<Boolean> cir) {
        com.dsp2.genshinerc.common.core.damage.EnvironmentDamageHandler.end((LivingEntity) (Object) this, source);
        DamageServerEventHandler.end((LivingEntity) (Object) this, source, cir.getReturnValue());
    }
}
