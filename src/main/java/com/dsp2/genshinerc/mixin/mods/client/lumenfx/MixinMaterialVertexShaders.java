package com.dsp2.genshinerc.mixin.mods.client.lumenfx;

import com.dsp2.genshinerc.client.render.vfx.lumenfx.LumenFxShaderImports;
import com.kltyton.lumenfx.gpu.pipeline.LumenShaderType;
import net.minecraft.resources.ResourceLocation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Pseudo
@Mixin(
        targets = "com.kltyton.lumenfx.client.render.material.vertex.MaterialVertexShaders",
        remap = false
)
public abstract class MixinMaterialVertexShaders {
    @Inject(
            method = "require(Lnet/minecraft/resources/ResourceLocation;)Ljava/lang/String;",
            at = @At("RETURN"),
            cancellable = true,
            require = 1,
            remap = false
    )
    private void genshinerc$prepareVertexMaterialSource(
            ResourceLocation id,
            CallbackInfoReturnable<String> cir
    ) {
        String original = cir.getReturnValue();

        String prepared = LumenFxShaderImports.prepare(
                id,
                LumenShaderType.VERTEX,
                original
        );

        if (prepared != original) {
            cir.setReturnValue(prepared);
        }
    }

    @Inject(
            method = "get(Lnet/minecraft/resources/ResourceLocation;Lcom/kltyton/lumenfx/gpu/pipeline/LumenShaderType;)Ljava/lang/String;",
            at = @At("RETURN"),
            cancellable = true,
            require = 1,
            remap = false
    )
    private void genshinerc$prepareMaterialShaderSource(
            ResourceLocation id,
            LumenShaderType type,
            CallbackInfoReturnable<String> cir
    ) {
        String original = cir.getReturnValue();

        String prepared = LumenFxShaderImports.prepare(
                id,
                type,
                original
        );

        if (prepared != original) {
            cir.setReturnValue(prepared);
        }
    }
}
