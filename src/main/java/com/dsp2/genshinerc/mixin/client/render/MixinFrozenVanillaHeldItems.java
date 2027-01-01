package com.dsp2.genshinerc.mixin.client.render;

import com.dsp2.genshinerc.client.render.entity.elereaction.overlay.FrozenMeshCapture;
import com.dsp2.genshinerc.client.render.entity.player.epicfight.api.PlayerMeshRenderer;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.client.model.ArmedModel;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.world.entity.HumanoidArm;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.ItemInHandRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.layers.ItemInHandLayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(ItemInHandLayer.class)
public abstract class MixinFrozenVanillaHeldItems {
    @WrapOperation(method = "renderArmWithItem", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/model/ArmedModel;translateToHand(Lnet/minecraft/world/entity/HumanoidArm;Lcom/mojang/blaze3d/vertex/PoseStack;)V"))
    private void genshinerc$grip(ArmedModel model, HumanoidArm arm, PoseStack pose, Operation<Void> original,
                                 @Local(argsOnly = true) LivingEntity entity) {
        if (model instanceof PlayerModel<?> player && PlayerMeshRenderer.translateToHand(entity, player, arm, pose)) return;
        original.call(model, arm, pose);
    }

    @WrapOperation(method = "renderArmWithItem", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/ItemInHandRenderer;renderItem(Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/world/item/ItemDisplayContext;ZLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V"))
    private void genshinerc$drawFrozenItem(ItemInHandRenderer renderer, LivingEntity entity, ItemStack stack,
                                           ItemDisplayContext context, boolean leftHand, PoseStack pose,
                                           MultiBufferSource buffers, int light, Operation<Void> original) {
        var slot = leftHand ? FrozenMeshCapture.HeldSlot.VANILLA_LEFT : FrozenMeshCapture.HeldSlot.VANILLA_RIGHT;
        FrozenMeshCapture.drawHeld(entity, slot, stack, pose, buffers,
                output -> original.call(renderer, entity, stack, context, leftHand, pose, output, light));
    }
}
