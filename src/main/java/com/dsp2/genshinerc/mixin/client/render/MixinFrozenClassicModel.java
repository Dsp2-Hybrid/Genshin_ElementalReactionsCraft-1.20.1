package com.dsp2.genshinerc.mixin.client.render;

import com.dsp2.genshinerc.client.render.entity.elereaction.overlay.FrozenMeshCapture;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

@SuppressWarnings("all")
@Mixin(value = LivingEntityRenderer.class, remap = false)
public abstract class MixinFrozenClassicModel {
    @SuppressWarnings("unchecked")
    @ModifyVariable(
            method = {
                    "render(Lnet/minecraft/world/entity/LivingEntity;FFLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V",
                    "m_7392_(Lnet/minecraft/world/entity/LivingEntity;FFLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V"
            },
            at = @At(value = "STORE", ordinal = 0),
            ordinal = 0,
            require = 0,
            remap = false
    )
    private VertexConsumer genshinerc$captureClassicBodyBuffer(VertexConsumer consumer, LivingEntity entity) {
        if (consumer == null || !FrozenMeshCapture.hasCoating(entity)) {
            return consumer;
        }

        LivingEntityRenderer<LivingEntity, ?> renderer = (LivingEntityRenderer<LivingEntity, ?>)(Object)this;
        return FrozenMeshCapture.classic(entity, renderer.getTextureLocation(entity), consumer);
    }
}
