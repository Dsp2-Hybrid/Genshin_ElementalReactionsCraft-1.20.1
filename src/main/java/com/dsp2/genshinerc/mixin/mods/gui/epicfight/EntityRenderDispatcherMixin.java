package com.dsp2.genshinerc.mixin.mods.gui.epicfight;

import com.dsp2.genshinerc.client.render.entity.elereaction.overlay.FrozenLocalYsmFacing;
import com.dsp2.genshinerc.patch.core.gui.render.GuiRenderHelper;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(EntityRenderDispatcher.class)
public class EntityRenderDispatcherMixin {
    @Inject(method = "render", at = @At("HEAD"), cancellable = true)
    private void onRender(Entity entity, double x, double y, double z, float yaw, float tickDelta,
                          PoseStack poseStack, MultiBufferSource buffer, int packedLight, CallbackInfo ci) {
        if (isGuiRender()) {
            EntityRenderer<Entity> vanilla = GuiRenderHelper.getVanillaRenderer(entity);
            if (vanilla != null) {
                vanilla.render(entity, yaw, tickDelta, poseStack, buffer, packedLight);
                ci.cancel();
            }
        }
    }

    @Redirect(method = "render", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/entity/EntityRenderer;render(Lnet/minecraft/world/entity/Entity;FFLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V"))
    private void genshinerc$captureModel(EntityRenderer<Entity> renderer, Entity entity, float yaw, float partial,
                                         PoseStack pose, MultiBufferSource buffer, int light) {
        FrozenLocalYsmFacing.render(renderer, entity, yaw, partial, pose, buffer, light);
    }

    private static boolean isGuiRender() {
        for (StackTraceElement frame : Thread.currentThread().getStackTrace()) {
            if (frame.getClassName().startsWith("net.minecraft.client.gui")) {
                return true;
            }
        }
        return false;
    }
}
