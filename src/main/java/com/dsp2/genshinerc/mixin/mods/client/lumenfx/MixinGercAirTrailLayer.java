package com.dsp2.genshinerc.mixin.mods.client.lumenfx;

import com.dsp2.genshinerc.client.render.vfx.manager.layer.GercVfxLayers;
import com.hm.efn.client.particle.AirTrailParticle;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Camera;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = AirTrailParticle.class)
public abstract class MixinGercAirTrailLayer {

    @Inject(
            method = "render(Lcom/mojang/blaze3d/vertex/VertexConsumer;Lnet/minecraft/client/Camera;F)V",
            at = @At("HEAD"),
            cancellable = true,
            require = 1
    )
    private void genshinerc$airTrailLayer(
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
