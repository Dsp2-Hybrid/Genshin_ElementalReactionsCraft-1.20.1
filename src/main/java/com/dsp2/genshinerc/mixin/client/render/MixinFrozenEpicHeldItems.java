package com.dsp2.genshinerc.mixin.client.render;

import com.dsp2.genshinerc.client.render.entity.elereaction.overlay.FrozenEpicMesh;
import com.dsp2.genshinerc.client.render.entity.player.epicfight.api.EpicFightPlayerModelRegistry;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import yesman.epicfight.api.utils.math.OpenMatrix4f;
import yesman.epicfight.client.renderer.patched.item.RenderItemBase;
import yesman.epicfight.client.renderer.patched.layer.PatchedItemInHandLayer;
import yesman.epicfight.world.capabilities.entitypatch.LivingEntityPatch;

@Mixin(value = PatchedItemInHandLayer.class, remap = false)
public abstract class MixinFrozenEpicHeldItems {
    @WrapOperation(
            method = "renderLayer(Lyesman/epicfight/world/capabilities/entitypatch/LivingEntityPatch;Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/client/renderer/entity/layers/RenderLayer;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I[Lyesman/epicfight/api/utils/math/OpenMatrix4f;FFFF)V",
            at = @At(value = "INVOKE", remap = false,
                    target = "Lyesman/epicfight/client/renderer/patched/item/RenderItemBase;renderItemInHand(Lnet/minecraft/world/item/ItemStack;Lyesman/epicfight/world/capabilities/entitypatch/LivingEntityPatch;Lnet/minecraft/world/InteractionHand;[Lyesman/epicfight/api/utils/math/OpenMatrix4f;Lnet/minecraft/client/renderer/MultiBufferSource;Lcom/mojang/blaze3d/vertex/PoseStack;IF)V"),
            require = 0, remap = false)
    private void genshinerc$drawFrozenItem(RenderItemBase renderer, ItemStack stack, LivingEntityPatch<?> patch,
                                           InteractionHand hand, OpenMatrix4f[] poses, MultiBufferSource buffers,
                                           PoseStack pose, int light, float partial, Operation<Void> original) {
        FrozenEpicMesh.drawHeld(patch.getOriginal(), patch.getArmature(), hand, stack, poses, pose, buffers,
                (frozen, output) -> {
                    var rig = patch.getArmature();
                    var live = rig.getPoseMatrices();
                    if (frozen == live || frozen == null || frozen.length != live.length
                            || !EpicFightPlayerModelRegistry.active(patch.getOriginal())
                            || !rig.hasJoint("Tool_R") || !rig.hasJoint("Tool_L")) {
                        original.call(renderer, stack, patch, hand, frozen, output, pose, light, partial);
                        return;
                    }
                    // EFN skins blade and sheath from the patch itself, ignoring the layer argument.
                    int right = rig.searchJointByName("Tool_R").getId();
                    int left = rig.searchJointByName("Tool_L").getId();
                    var oldRight = live[right];
                    var oldLeft = live[left];
                    try {
                        live[right] = frozen[right];
                        live[left] = frozen[left];
                        original.call(renderer, stack, patch, hand, frozen, output, pose, light, partial);
                    } finally {
                        live[right] = oldRight;
                        live[left] = oldLeft;
                    }
                });
    }
}
