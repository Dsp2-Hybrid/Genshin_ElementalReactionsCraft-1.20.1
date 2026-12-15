package com.dsp2.genshinerc.mixin.mods.client.lumenfx;

import com.kltyton.lumenfx.client.render.niagara.gpu.NiagaraGpuMeshFrame;
import com.kltyton.lumenfx.client.render.niagara.gpu.NiagaraGpuRibbonFrame;
import com.kltyton.lumenfx.client.render.niagara.gpu.NiagaraGpuSpriteFrame;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(
        targets = "com.kltyton.lumenfx.client.render.EffectGpuRenderer$Batch",
        remap = false
)
public interface AccessorGercNiagaraGpuBatch {

    @Accessor(
            value = "gpuSprite",
            remap = false
    )
    NiagaraGpuSpriteFrame genshinerc$getGpuSprite();

    @Accessor(
            value = "gpuRibbon",
            remap = false
    )
    NiagaraGpuRibbonFrame genshinerc$getGpuRibbon();

    @Accessor(
            value = "gpuMesh",
            remap = false
    )
    NiagaraGpuMeshFrame genshinerc$getGpuMesh();
}