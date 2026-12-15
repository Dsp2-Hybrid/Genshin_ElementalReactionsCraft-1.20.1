package com.dsp2.genshinerc.mixin.mods.client.lumenfx;

import com.dsp2.genshinerc.client.render.vfx.lumenfx.post.gpu.GercNiagaraGpuOwners;
import com.kltyton.lumenfx.client.simulation.EffectInstance;
import com.kltyton.lumenfx.gpu.LumenCommandEncoder;
import com.kltyton.lumenfx.gpu.texture.LumenRenderTarget;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.List;
import java.util.function.Function;

@Mixin(
        value = EffectInstance.class,
        remap = false
)
public abstract class MixinGercNiagaraOwnerProducer {

    @Unique
    private GercNiagaraGpuOwners.Owner genshinerc$owner;

    @Unique
    private int genshinerc$spriteStart;

    @Unique
    private int genshinerc$ribbonStart;

    @Unique
    private int genshinerc$meshStart;

    @Unique
    private int genshinerc$lightStart;


    @Unique
    private static int genshinerc$size(List<?> list) {
        return list == null ? 0 : list.size();
    }

    @Unique
    private static void genshinerc$bindAdded(
            List<?> list,
            int first,
            GercNiagaraGpuOwners.Owner owner
    ) {
        if (list == null || owner == null) {
            return;
        }

        int end = list.size();

        if (first < 0 || first > end) {
            return;
        }

        for (int i = first; i < end; i++) {
            GercNiagaraGpuOwners.bind(
                    list.get(i),
                    owner
            );
        }
    }

    @Inject(
            method = "appendGpuRenderers(Lcom/kltyton/lumenfx/gpu/LumenCommandEncoder;Lcom/kltyton/lumenfx/client/render/niagara/gpu/NiagaraGpuPrograms;Ljava/util/function/Function;Lnet/minecraft/world/phys/Vec3;Lorg/joml/Quaternionf;DZZZFLcom/kltyton/lumenfx/client/render/niagara/gpu/NiagaraGpuView;Lcom/kltyton/lumenfx/gpu/texture/LumenRenderTarget;Ljava/util/List;Ljava/util/List;Lcom/kltyton/lumenfx/client/render/mesh/MeshView;Ljava/util/List;Ljava/util/List;Ljava/util/List;Ljava/util/List;Ljava/util/List;Lcom/kltyton/lumenfx/client/simulation/EffectInstance$GpuRenderPhase;ZLjava/util/List;)V",
            at = @At(
                    value = "INVOKE",
                    target = "Lcom/kltyton/lumenfx/client/simulation/EffectInstance;appendGpuEmitterDraw(Lcom/kltyton/lumenfx/gpu/LumenCommandEncoder;Lcom/kltyton/lumenfx/client/render/niagara/gpu/NiagaraGpuPrograms;ILcom/kltyton/lumenfx/effect/niagara/NiagaraDefinition$Emitter;Lcom/kltyton/lumenfx/client/simulation/EffectInstance$GpuEmitterRuntime;Lcom/kltyton/lumenfx/client/render/niagara/gpu/NiagaraGpuParticleView;[Lcom/kltyton/lumenfx/client/render/niagara/gpu/NiagaraGpuParticleView;Lnet/minecraft/world/phys/Vec3;Lnet/minecraft/world/phys/Vec3;Lcom/kltyton/lumenfx/api/client/EffectHandle$Input;Lcom/kltyton/lumenfx/api/client/EffectHandle$Pose;JDLcom/kltyton/lumenfx/client/simulation/EffectInstance$NiagaraGpuDrawView;Lcom/kltyton/lumenfx/client/simulation/EffectInstance$NiagaraGpuDrawQueues;Lcom/kltyton/lumenfx/client/simulation/EffectInstance$ViewRender;)V",
                    ordinal = 0,
                    shift = At.Shift.BEFORE,
                    remap = false
            ),
            require = 0,
            remap = false
    )
    private void genshinerc$beforeOriginalEmitter(
            LumenCommandEncoder encoder,
            @Coerce Object programs,
            Function<?, ?> shaderLookup,
            Vec3 camera,
            Quaternionf orientation,
            double depth,
            boolean highPrecision,
            boolean stereo,
            boolean postOpaque,
            float lodDistanceFactor,
            @Coerce Object view,
            LumenRenderTarget scene,
            List<?> sprites,
            List<?> ribbons,
            @Coerce Object meshView,
            List<?> meshes,
            List<?> lights,
            List<?> decals,
            List<?> volumes,
            List<?> shadows,
            @Coerce Object phase,
            boolean lowLatency,
            List<?> nanite,
            CallbackInfo ci
    ) {
        EffectInstance instance =
                (EffectInstance) (Object) this;

        genshinerc$owner =
                GercNiagaraGpuOwners.fromHandle(
                        instance.handle()
                );

        if (genshinerc$owner == null) {
            return;
        }

        genshinerc$spriteStart =
                genshinerc$size(sprites);

        genshinerc$ribbonStart =
                genshinerc$size(ribbons);

        genshinerc$meshStart =
                genshinerc$size(meshes);

        genshinerc$lightStart =
                genshinerc$size(lights);
    }

    @Inject(
            method = "appendGpuRenderers(Lcom/kltyton/lumenfx/gpu/LumenCommandEncoder;Lcom/kltyton/lumenfx/client/render/niagara/gpu/NiagaraGpuPrograms;Ljava/util/function/Function;Lnet/minecraft/world/phys/Vec3;Lorg/joml/Quaternionf;DZZZFLcom/kltyton/lumenfx/client/render/niagara/gpu/NiagaraGpuView;Lcom/kltyton/lumenfx/gpu/texture/LumenRenderTarget;Ljava/util/List;Ljava/util/List;Lcom/kltyton/lumenfx/client/render/mesh/MeshView;Ljava/util/List;Ljava/util/List;Ljava/util/List;Ljava/util/List;Ljava/util/List;Lcom/kltyton/lumenfx/client/simulation/EffectInstance$GpuRenderPhase;ZLjava/util/List;)V",
            at = @At(
                    value = "INVOKE",
                    target = "Lcom/kltyton/lumenfx/client/simulation/EffectInstance;appendGpuEmitterDraw(Lcom/kltyton/lumenfx/gpu/LumenCommandEncoder;Lcom/kltyton/lumenfx/client/render/niagara/gpu/NiagaraGpuPrograms;ILcom/kltyton/lumenfx/effect/niagara/NiagaraDefinition$Emitter;Lcom/kltyton/lumenfx/client/simulation/EffectInstance$GpuEmitterRuntime;Lcom/kltyton/lumenfx/client/render/niagara/gpu/NiagaraGpuParticleView;[Lcom/kltyton/lumenfx/client/render/niagara/gpu/NiagaraGpuParticleView;Lnet/minecraft/world/phys/Vec3;Lnet/minecraft/world/phys/Vec3;Lcom/kltyton/lumenfx/api/client/EffectHandle$Input;Lcom/kltyton/lumenfx/api/client/EffectHandle$Pose;JDLcom/kltyton/lumenfx/client/simulation/EffectInstance$NiagaraGpuDrawView;Lcom/kltyton/lumenfx/client/simulation/EffectInstance$NiagaraGpuDrawQueues;Lcom/kltyton/lumenfx/client/simulation/EffectInstance$ViewRender;)V",
                    ordinal = 0,
                    shift = At.Shift.AFTER,
                    remap = false
            ),
            require = 0,
            remap = false
    )
    private void genshinerc$afterOriginalEmitter(
            LumenCommandEncoder encoder,
            @Coerce Object programs,
            Function<?, ?> shaderLookup,
            Vec3 camera,
            Quaternionf orientation,
            double depth,
            boolean highPrecision,
            boolean stereo,
            boolean postOpaque,
            float lodDistanceFactor,
            @Coerce Object view,
            LumenRenderTarget scene,
            List<?> sprites,
            List<?> ribbons,
            @Coerce Object meshView,
            List<?> meshes,
            List<?> lights,
            List<?> decals,
            List<?> volumes,
            List<?> shadows,
            @Coerce Object phase,
            boolean lowLatency,
            List<?> nanite,
            CallbackInfo ci
    ) {
        GercNiagaraGpuOwners.Owner owner =
                genshinerc$owner;

        genshinerc$owner = null;

        if (owner == null) {
            return;
        }

        genshinerc$bindAdded(
                sprites,
                genshinerc$spriteStart,
                owner
        );

        genshinerc$bindAdded(
                ribbons,
                genshinerc$ribbonStart,
                owner
        );

        genshinerc$bindAdded(
                meshes,
                genshinerc$meshStart,
                owner
        );

        com.dsp2.genshinerc.client.render.vfx.lumenfx.GercNiagaraNativeLights.observe(
                owner,
                lights,
                genshinerc$lightStart
        );
    }
}
