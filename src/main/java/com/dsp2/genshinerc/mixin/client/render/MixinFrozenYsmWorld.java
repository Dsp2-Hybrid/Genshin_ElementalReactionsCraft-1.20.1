package com.dsp2.genshinerc.mixin.client.render;

import com.dsp2.genshinerc.client.render.entity.elereaction.overlay.FrozenLocalYsmFacing;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Camera;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import com.dsp2.genshinerc.client.render.entity.player.epicfight.api.EpicFightPlayerModelRegistry;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import org.spongepowered.asm.mixin.Unique;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.LightTexture;
import org.joml.Matrix4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(GameRenderer.class)
public abstract class MixinFrozenYsmWorld {
    @Unique private boolean genshinerc$closeView;

    @ModifyExpressionValue(method = "renderItemInHand", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/CameraType;isFirstPerson()Z"))
    private boolean genshinerc$showCloseHands(boolean firstPerson) {
        return firstPerson || genshinerc$closeView;
    }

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
        var mc = Minecraft.getInstance();
        var player = mc.player;
        // Camera.setup resets detached each frame; never change the player's perspective option.
        genshinerc$closeView = player != null && camera == mc.gameRenderer.getMainCamera()
                && camera.getEntity() == player && mc.options.getCameraType() == CameraType.THIRD_PERSON_BACK
                && !player.isSleeping() && EpicFightPlayerModelRegistry.active(player)
                && (!camera.isDetached() || camera.getPosition().distanceToSqr(player.getEyePosition(partialTick))
                    <= player.getBbWidth() * player.getBbWidth() * .25);
        if (genshinerc$closeView) ((FrozenCameraAccessor) camera).genshinerc$setDetached(false);
        FrozenLocalYsmFacing.withWorldFacing(camera, partialTick, () -> levelRenderer.renderLevel(
                pose, partialTick, finishTime, renderBlockOutline, camera, gameRenderer, lightTexture, projection
        ));
    }
}
