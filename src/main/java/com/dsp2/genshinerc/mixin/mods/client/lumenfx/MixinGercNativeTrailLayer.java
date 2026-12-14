package com.dsp2.genshinerc.mixin.mods.client.lumenfx;

import com.dsp2.genshinerc.client.render.vfx.lumenfx.GercVfxLayers;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Camera;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import yesman.epicfight.client.particle.AbstractTrailParticle;

@Mixin(
        value = AbstractTrailParticle.class,
        remap = false
)
public abstract class MixinGercNativeTrailLayer {

    @Inject(
            method = {
                    "render(Lcom/mojang/blaze3d/vertex/VertexConsumer;Lnet/minecraft/client/Camera;F)V",
                    "m_5744_(Lcom/mojang/blaze3d/vertex/VertexConsumer;Lnet/minecraft/client/Camera;F)V"
            },
            at = @At("HEAD"),
            cancellable = true,
            require = 1,
            remap = false
    )
    private void genshinerc$nativeTrailLayer(
            VertexConsumer consumer,
            Camera camera,
            float partialTick,
            CallbackInfo ci
    ) {
        if (!GercVfxLayers.nativeEnabled()) {
            GercVfxLayers.recordNativeSuppressed();
            ci.cancel();
        }
    }
}