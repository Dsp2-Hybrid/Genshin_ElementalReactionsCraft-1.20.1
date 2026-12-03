package com.dsp2.genshinerc.mixin.client.render.vfx;

import com.dsp2.genshinerc.client.render.vfx.feature.light.AaapEmitterLights;
import mod.chloeprime.aaaparticles.api.client.EffectDefinition;
import mod.chloeprime.aaaparticles.api.client.effekseer.ParticleEmitter;
import net.minecraft.resources.ResourceLocation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = EffectDefinition.class, remap = false)
public abstract class MixinAaaLightEffectDefinition {
    @Inject(
            method = "play(Lmod/chloeprime/aaaparticles/api/client/effekseer/ParticleEmitter$Type;)Lmod/chloeprime/aaaparticles/api/client/effekseer/ParticleEmitter;",
            at = @At("RETURN"),
            require = 0
    )
    private void genshinerc$trackAnonymous(ParticleEmitter.Type type,
                                            CallbackInfoReturnable<ParticleEmitter> result) {
        AaapEmitterLights.bindCreated(result.getReturnValue(), (EffectDefinition) (Object) this, false);
    }

    @Inject(
            method = "play(Lmod/chloeprime/aaaparticles/api/client/effekseer/ParticleEmitter$Type;Lnet/minecraft/resources/ResourceLocation;)Lmod/chloeprime/aaaparticles/api/client/effekseer/ParticleEmitter;",
            at = @At("RETURN"),
            require = 0
    )
    private void genshinerc$trackNamed(ParticleEmitter.Type type, ResourceLocation name,
                                        CallbackInfoReturnable<ParticleEmitter> result) {
        AaapEmitterLights.bindCreated(result.getReturnValue(), (EffectDefinition) (Object) this, true);
    }
}
