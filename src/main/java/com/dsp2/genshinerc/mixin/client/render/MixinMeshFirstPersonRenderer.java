package com.dsp2.genshinerc.mixin.client.render;

import com.dsp2.genshinerc.client.render.entity.player.epicfight.api.PlayerMeshRenderer;
import com.dsp2.genshinerc.client.render.entity.player.epicfight.api.EpicFightPlayerModelRegistry;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.MultiBufferSource;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.client.renderer.RenderType;
import yesman.epicfight.api.animation.LivingMotions;
import yesman.epicfight.api.model.Armature;
import yesman.epicfight.api.utils.math.OpenMatrix4f;
import yesman.epicfight.client.mesh.HumanoidMesh;
import yesman.epicfight.client.renderer.FirstPersonRenderer;
import yesman.epicfight.client.world.capabilites.entitypatch.player.LocalPlayerPatch;

@Mixin(value = FirstPersonRenderer.class, remap = false)
public abstract class MixinMeshFirstPersonRenderer {
    @WrapOperation(method = "render(Lnet/minecraft/client/player/LocalPlayer;Lyesman/epicfight/client/world/capabilites/entitypatch/player/LocalPlayerPatch;Lnet/minecraft/client/renderer/entity/LivingEntityRenderer;Lnet/minecraft/client/renderer/MultiBufferSource;Lcom/mojang/blaze3d/vertex/PoseStack;IF)V",
            at = @At(value = "INVOKE", target = "Lyesman/epicfight/client/mesh/HumanoidMesh;draw(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;Lnet/minecraft/client/renderer/RenderType;IFFFFILyesman/epicfight/api/model/Armature;[Lyesman/epicfight/api/utils/math/OpenMatrix4f;)V"), remap = false)
    private void genshinerc$arms(HumanoidMesh mesh, PoseStack pose, MultiBufferSource buffers, RenderType type,
            int light, float r, float g, float b, float alpha, int overlay, Armature source, OpenMatrix4f[] poses,
            Operation<Void> original, @Local(argsOnly = true) LocalPlayer player, @Local(argsOnly = true) float partial,
            @Local(argsOnly = true) LocalPlayerPatch patch) {
        var body = EpicFightPlayerModelRegistry.resolveArms(player, source, poses, partial);
        if (body != null && body.armature() != source && patch.getPovSettings() == null
                && (patch.currentCompositeMotion == patch.getCurrentLivingMotion()
                    || patch.currentCompositeMotion == LivingMotions.NONE || patch.currentCompositeMotion == LivingMotions.IDLE)
                && !player.isVisuallySwimming() && !player.isFallFlying()
                && !patch.getEntityState().inaction() && !player.isUsingItem() && !player.swinging) {
            PlayerMeshRenderer.liftRestingArms(body, pose, player, partial);
        }
        if (!PlayerMeshRenderer.drawArms(body, !mesh.leftArm.isHidden(), !mesh.rightArm.isHidden(), pose, buffers, light)) {
            original.call(mesh, pose, buffers, type, light, r, g, b, alpha, overlay, source, poses);
            return;
        }
        // Both EF POV branches allocate this array locally before drawing their held-item layers.
        var layers = body.layerPoses(source, poses);
        if (!mesh.rightArm.isHidden()) PlayerMeshRenderer.alignEpicGrip(body, patch, layers, InteractionHand.MAIN_HAND);
        if (!mesh.leftArm.isHidden()) PlayerMeshRenderer.alignEpicGrip(body, patch, layers, InteractionHand.OFF_HAND);
        System.arraycopy(layers, 0, poses, 0, poses.length);
    }
}
