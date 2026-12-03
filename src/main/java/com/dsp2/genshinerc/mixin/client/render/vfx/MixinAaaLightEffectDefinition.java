package com.dsp2.genshinerc.mixin.client.render.vfx;

import com.dsp2.genshinerc.client.render.vfx.feature.light.AaapEmitterLights;
import mod.chloeprime.aaaparticles.api.client.EffectDefinition;
import mod.chloeprime.aaaparticles.api.client.effekseer.ParticleEmitter;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.concurrent.CompletableFuture;

@Mixin(value = EffectDefinition.class, remap = false)
public abstract class MixinAaaLightEffectDefinition {
    @Inject(method = "play(Lmod/chloeprime/aaaparticles/api/client/effekseer/ParticleEmitter$Type;)Lmod/chloeprime/aaaparticles/api/client/effekseer/ParticleEmitter;",
            at = @At("RETURN"), require = 0)
    private void genshinerc$trackAnonymous(ParticleEmitter.Type type, CallbackInfoReturnable<ParticleEmitter> result) {
        AaapEmitterLights.bindCreated(result.getReturnValue(), (EffectDefinition) (Object) this, false);
    }

    @Inject(method = "play(Lmod/chloeprime/aaaparticles/api/client/effekseer/ParticleEmitter$Type;Lnet/minecraft/resources/ResourceLocation;)Lmod/chloeprime/aaaparticles/api/client/effekseer/ParticleEmitter;",
            at = @At("RETURN"), require = 0)
    private void genshinerc$trackNamed(ParticleEmitter.Type type, ResourceLocation name,
                                       CallbackInfoReturnable<ParticleEmitter> result) {
        AaapEmitterLights.bindCreated(result.getReturnValue(), (EffectDefinition) (Object) this, true);
    }

    @Inject(method = "playRouted(Lmod/chloeprime/aaaparticles/api/client/metadata/EffectRouting$QualityOptions;Lmod/chloeprime/aaaparticles/api/client/effekseer/ParticleEmitter$Type;)Ljava/util/concurrent/CompletableFuture;",
            at = @At("RETURN"), require = 0)
    private void genshinerc$trackRoutedAnonymous(CallbackInfoReturnable<CompletableFuture<ParticleEmitter>> result) {
        genshinerc$bindRoute(result.getReturnValue());
    }

    @Inject(method = "playRouted(Lmod/chloeprime/aaaparticles/api/client/metadata/EffectRouting$QualityOptions;Lmod/chloeprime/aaaparticles/api/client/effekseer/ParticleEmitter$Type;Lnet/minecraft/resources/ResourceLocation;)Ljava/util/concurrent/CompletableFuture;",
            at = @At("RETURN"), require = 0)
    private void genshinerc$trackRoutedNamed(CallbackInfoReturnable<CompletableFuture<ParticleEmitter>> result) {
        genshinerc$bindRoute(result.getReturnValue());
    }

    @Unique
    private void genshinerc$bindRoute(CompletableFuture<ParticleEmitter> future) {
        var level = Minecraft.getInstance().level;
        var definition = (EffectDefinition) (Object) this;
        if (level != null && future != null) {
            future.thenAccept(emitter -> AaapEmitterLights.bindRouted(emitter, definition, level));
        }
    }
}
