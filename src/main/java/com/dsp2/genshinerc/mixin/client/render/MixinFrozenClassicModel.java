package com.dsp2.genshinerc.mixin.client.render;

import com.dsp2.genshinerc.client.render.entity.elereaction.overlay.FrozenMeshCapture;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(LivingEntityRenderer.class)
public abstract class MixinFrozenClassicModel {
    @SuppressWarnings({"unchecked", "rawtypes"})
    @Redirect(method = "render(Lnet/minecraft/world/entity/LivingEntity;FFLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V",
            at = @At(value = "INVOKE",
                    target = "Lnet/minecraft/client/model/EntityModel;renderToBuffer(Lcom/mojang/blaze3d/vertex/PoseStack;Lcom/mojang/blaze3d/vertex/VertexConsumer;IIFFFF)V"))
    private void genshinerc$recordClassicBody(EntityModel<?> model, PoseStack pose, VertexConsumer consumer,
                                             int light, int overlay, float red, float green, float blue,
                                             float alpha, LivingEntity entity) {
        if (FrozenMeshCapture.isActive(entity)) {
            LivingEntityRenderer renderer = (LivingEntityRenderer)(Object)this;
            consumer = FrozenMeshCapture.classic(entity, renderer.getTextureLocation(entity), consumer);
        }
        model.renderToBuffer(pose, consumer, light, overlay, red, green, blue, alpha);
    }
}
