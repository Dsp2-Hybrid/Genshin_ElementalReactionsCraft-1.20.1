package com.dsp2.genshinerc.mixin.client.render;

import com.dsp2.genshinerc.client.render.entity.elereaction.CrystallizeShardRenderer;
import com.dsp2.genshinerc.common.core.reaction.CrystallizeShardDrop;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.ItemEntityRenderer;
import net.minecraft.world.entity.item.ItemEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ItemEntityRenderer.class)
public abstract class MixinCrystallizeItemEntityRenderer {
    @Inject(method = "render(Lnet/minecraft/world/entity/item/ItemEntity;FFLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V",
            at = @At("HEAD"), cancellable = true)
    private void genshinerc$renderShard(ItemEntity item, float yaw, float partialTick, PoseStack poses,
                                      MultiBufferSource buffers, int light, CallbackInfo callback) {
        if (!CrystallizeShardDrop.isShard(item.getItem())) return;
        CrystallizeShardRenderer.render(item, partialTick, poses, buffers);
        callback.cancel();
    }
}
