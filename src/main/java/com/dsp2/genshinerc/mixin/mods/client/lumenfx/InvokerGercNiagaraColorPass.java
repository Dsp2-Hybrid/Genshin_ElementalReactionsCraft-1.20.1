package com.dsp2.genshinerc.mixin.mods.client.lumenfx;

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
import org.spongepowered.asm.mixin.gen.Invoker;

import java.util.List;

@Pseudo
@Mixin(
        targets = "com.kltyton.lumenfx.client.render.EffectGpuRenderer",
        remap = false
)
public interface InvokerGercNiagaraColorPass {

    @Invoker(
            value = "lambda$drawGroup$48",
            remap = false
    )
    void genshinerc$invokeOriginalColor(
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
            String label
    );
}
