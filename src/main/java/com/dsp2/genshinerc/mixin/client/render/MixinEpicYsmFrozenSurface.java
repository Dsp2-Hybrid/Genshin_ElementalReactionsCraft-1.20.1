package com.dsp2.genshinerc.mixin.client.render;

import com.dsp2.genshinerc.client.render.entity.elereaction.overlay.FrozenEpicMesh;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;
import yesman.epicfight.api.client.model.SkinnedMesh;
import yesman.epicfight.api.model.Armature;
import yesman.epicfight.api.utils.math.OpenMatrix4f;
import yesman.epicfight.client.mesh.HumanoidMesh;


@SuppressWarnings("all")
@Pseudo
@Mixin(targets = "com.argorice.epicysm.client.render.EpicYsmPlayerRenderer", remap = false)
public abstract class MixinEpicYsmFrozenSurface {
    @Redirect(
            method = "render(Lnet/minecraft/client/player/AbstractClientPlayer;Lyesman/epicfight/client/world/capabilites/entitypatch/player/AbstractClientPlayerPatch;Lnet/minecraft/client/renderer/entity/LivingEntityRenderer;Lnet/minecraft/client/renderer/MultiBufferSource;Lcom/mojang/blaze3d/vertex/PoseStack;IF)V",
            at = @At(value = "INVOKE", ordinal = 0, target = "Lyesman/epicfight/client/mesh/HumanoidMesh;draw(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;Lnet/minecraft/client/renderer/RenderType;IFFFFILyesman/epicfight/api/model/Armature;[Lyesman/epicfight/api/utils/math/OpenMatrix4f;)V"),
            require = 0, remap = false)
    private void genshinerc$drawHumanoid(HumanoidMesh mesh, PoseStack pose, MultiBufferSource buffers,
                                        RenderType type, int light, float red, float green, float blue,
                                        float alpha, int overlay, Armature armature, OpenMatrix4f[] matrices,
                                        AbstractClientPlayer entity) {
        FrozenEpicMesh.draw(mesh, entity, pose, buffers, type, light, red, green, blue, alpha, overlay,
                armature, matrices);
    }

    @Redirect(
            method = "render(Lnet/minecraft/client/player/AbstractClientPlayer;Lyesman/epicfight/client/world/capabilites/entitypatch/player/AbstractClientPlayerPatch;Lnet/minecraft/client/renderer/entity/LivingEntityRenderer;Lnet/minecraft/client/renderer/MultiBufferSource;Lcom/mojang/blaze3d/vertex/PoseStack;IF)V",
            at = @At(value = "INVOKE", ordinal = 0, target = "Lyesman/epicfight/api/client/model/SkinnedMesh;draw(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;Lnet/minecraft/client/renderer/RenderType;IFFFFILyesman/epicfight/api/model/Armature;[Lyesman/epicfight/api/utils/math/OpenMatrix4f;)V"),
            require = 0, remap = false)
    private void genshinerc$drawSkinned(SkinnedMesh mesh, PoseStack pose, MultiBufferSource buffers,
                                       RenderType type, int light, float red, float green, float blue,
                                       float alpha, int overlay, Armature armature, OpenMatrix4f[] matrices,
                                       AbstractClientPlayer entity) {
        FrozenEpicMesh.draw(mesh, entity, pose, buffers, type, light, red, green, blue, alpha, overlay,
                armature, matrices);
    }

    @WrapOperation(
            method = "render(Lnet/minecraft/client/player/AbstractClientPlayer;Lyesman/epicfight/client/world/capabilites/entitypatch/player/AbstractClientPlayerPatch;Lnet/minecraft/client/renderer/entity/LivingEntityRenderer;Lnet/minecraft/client/renderer/MultiBufferSource;Lcom/mojang/blaze3d/vertex/PoseStack;IF)V",
            at = @At(value = "INVOKE", target = "Lcom/argorice/epicysm/client/render/MeshDraw;draw(Lyesman/epicfight/api/client/model/SkinnedMesh;ZLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;Lnet/minecraft/client/renderer/RenderType;IFFFFILyesman/epicfight/api/model/Armature;[Lyesman/epicfight/api/utils/math/OpenMatrix4f;)V", remap = false),
            require = 0, remap = false)
    private void genshinerc$drawConverted(SkinnedMesh mesh, boolean kept, PoseStack pose, MultiBufferSource buffers,
                                          RenderType type, int light, float red, float green, float blue,
                                          float alpha, int overlay, Armature armature, OpenMatrix4f[] matrices,
                                          Operation<Void> original, AbstractClientPlayer entity) {
        FrozenEpicMesh.drawThrough(mesh, entity, pose, type, light, alpha, armature, matrices,
                () -> original.call(mesh, kept, pose, buffers, type, light, red, green, blue, alpha, overlay, armature, matrices));
    }
}
