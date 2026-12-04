package com.dsp2.genshinerc.mixin.client.render;

import com.dsp2.genshinerc.client.render.entity.elereaction.overlay.FrozenLocalYsmFacing;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Camera;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.LightTexture;
import org.joml.Matrix4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(GameRenderer.class)
public abstract class MixinFrozenYsmWorld {
    @Redirect(
            method = "*(FJLcom/mojang/blaze3d/vertex/PoseStack;)V",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/client/renderer/LevelRenderer;*(Lcom/mojang/blaze3d/vertex/PoseStack;FJZLnet/minecraft/client/Camera;Lnet/minecraft/client/renderer/GameRenderer;Lnet/minecraft/client/renderer/LightTexture;Lorg/joml/Matrix4f;)V",
                    remap = false
            ),
            require = 1,
            allow = 1,
            remap = false
    )
    private void genshinerc$renderWorldWithFrozenFacing(
            LevelRenderer levelRenderer, PoseStack pose, float partialTick, long finishTime,
            boolean renderBlockOutline, Camera camera, GameRenderer gameRenderer,
            LightTexture lightTexture, Matrix4f projection
    ) {
        FrozenLocalYsmFacing.withWorldFacing(camera, partialTick, () -> levelRenderer.renderLevel(
                pose, partialTick, finishTime, renderBlockOutline, camera, gameRenderer, lightTexture, projection
        ));
    }
}
