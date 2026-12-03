package com.dsp2.genshinerc.mixin.client.render.vfx;

import com.dsp2.genshinerc.client.render.vfx.feature.light.AaapLightRenderer;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Camera;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.LightTexture;
import org.joml.Matrix4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = LevelRenderer.class, priority = 2000)
public abstract class MixinAaapCurLight {
    @Inject(method = "renderLevel", at = @At("HEAD"), require = 1)
    private void genshinerc$captureLight(PoseStack pose, float partialTick, long nanos, boolean outline,
                                         Camera camera, GameRenderer renderer, LightTexture lightmap,
                                         Matrix4f projection, CallbackInfo ci) {
        AaapLightRenderer.capture(pose, camera, projection, partialTick, lightmap);
    }
}
