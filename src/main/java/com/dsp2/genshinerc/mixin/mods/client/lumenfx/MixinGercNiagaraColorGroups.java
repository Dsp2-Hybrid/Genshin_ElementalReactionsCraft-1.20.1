package com.dsp2.genshinerc.mixin.mods.client.lumenfx;

import com.dsp2.genshinerc.client.render.vfx.lumenfx.post.gpu.GercNiagaraGroupRouter;
import com.kltyton.lumenfx.client.render.scene.surface.OpaqueParticleSurfaces;
import com.kltyton.lumenfx.gpu.LumenCommandEncoder;
import com.kltyton.lumenfx.gpu.LumenScissorState;
import com.kltyton.lumenfx.gpu.buffer.LumenGpuBuffer;
import com.kltyton.lumenfx.gpu.buffer.LumenGpuBufferSlice;
import com.kltyton.lumenfx.gpu.pipeline.LumenIndexType;
import com.kltyton.lumenfx.gpu.texture.LumenGpuSampler;
import com.kltyton.lumenfx.gpu.texture.LumenGpuTextureView;
import com.kltyton.lumenfx.gpu.texture.LumenRenderTarget;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.List;

@Pseudo
@Mixin(
        targets = "com.kltyton.lumenfx.client.render.EffectGpuRenderer",
        remap = false
)
public abstract class MixinGercNiagaraColorGroups {

    @Inject(
            method = "lambda$drawGroup$48("
                    + "Lcom/kltyton/lumenfx/client/render/scene/surface/OpaqueParticleSurfaces$Frame;"
                    + "Lcom/kltyton/lumenfx/gpu/LumenCommandEncoder;"
                    + "Lcom/kltyton/lumenfx/gpu/texture/LumenRenderTarget;"
                    + "Lcom/kltyton/lumenfx/gpu/LumenScissorState;"
                    + "Ljava/util/List;"
                    + "Lcom/kltyton/lumenfx/gpu/buffer/LumenGpuBufferSlice;"
                    + "Lcom/kltyton/lumenfx/gpu/buffer/LumenGpuBufferSlice;"
                    + "I"
                    + "Lcom/kltyton/lumenfx/gpu/buffer/LumenGpuBufferSlice;"
                    + "Lcom/kltyton/lumenfx/gpu/texture/LumenGpuSampler;"
                    + "Lnet/minecraft/client/Minecraft;"
                    + "Lcom/kltyton/lumenfx/gpu/buffer/LumenGpuBuffer;"
                    + "Lcom/kltyton/lumenfx/gpu/pipeline/LumenIndexType;"
                    + "Z"
                    + "Lcom/kltyton/lumenfx/gpu/texture/LumenGpuTextureView;"
                    + "Ljava/lang/String;"
                    + ")V",
            at = @At("HEAD"),
            cancellable = true,
            require = 0,
            remap = false
    )
    private void genshinerc$routeColorGroups(
            OpaqueParticleSurfaces.Frame particleSurfaces,
            LumenCommandEncoder encoder,
            LumenRenderTarget target,
            LumenScissorState scissor,
            List<?> batches,
            LumenGpuBufferSlice vertices,
            LumenGpuBufferSlice uniforms,
            int block,
            LumenGpuBufferSlice transform,
            LumenGpuSampler sampler,
            Minecraft minecraft,
            LumenGpuBuffer indices,
            LumenIndexType indexType,
            boolean modulation,
            LumenGpuTextureView readOnlyDepth,
            String label,
            CallbackInfo ci
    ) {
        if (GercNiagaraGroupRouter.routing()
                || !GercNiagaraGroupRouter.enabled()
                || particleSurfaces != null
                || modulation) {
            return;
        }

        if (!((Object) this
                instanceof InvokerGercNiagaraColorPass invoker)) {
            return;
        }

        boolean handled = GercNiagaraGroupRouter.route(
                encoder,
                target,
                readOnlyDepth,
                batches,
                false,
                false,
                (destination, depth, section) ->
                        invoker.genshinerc$invokeOriginalColor(
                                null,
                                encoder,
                                destination,
                                scissor,
                                section,
                                vertices,
                                uniforms,
                                block,
                                transform,
                                sampler,
                                minecraft,
                                indices,
                                indexType,
                                false,
                                depth,
                                label
                        )
        );

        if (handled) {
            ci.cancel();
        }
    }
}
