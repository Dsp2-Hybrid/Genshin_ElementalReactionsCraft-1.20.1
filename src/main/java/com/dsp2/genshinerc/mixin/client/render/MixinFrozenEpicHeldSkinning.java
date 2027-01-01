package com.dsp2.genshinerc.mixin.client.render;

import com.dsp2.genshinerc.client.render.entity.elereaction.overlay.FrozenEpicMesh;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import yesman.epicfight.api.client.model.Mesh.DrawingFunction;
import yesman.epicfight.api.client.model.SkinnedMesh;
import yesman.epicfight.api.model.Armature;
import yesman.epicfight.api.utils.math.OpenMatrix4f;

@Mixin(value = SkinnedMesh.class, remap = false)
public abstract class MixinFrozenEpicHeldSkinning {
    @Inject(method = "draw(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;Lnet/minecraft/client/renderer/RenderType;Lyesman/epicfight/api/client/model/Mesh$DrawingFunction;IFFFFILyesman/epicfight/api/model/Armature;[Lyesman/epicfight/api/utils/math/OpenMatrix4f;)V",
            at = @At("HEAD"), cancellable = true, require = 0, remap = false)
    private void genshinerc$captureSkinnedItem(PoseStack pose, MultiBufferSource buffers, RenderType type,
                                              DrawingFunction draw, int light, float red, float green, float blue,
                                              float alpha, int overlay, Armature armature, OpenMatrix4f[] poses,
                                              CallbackInfo callback) {
        if (FrozenEpicMesh.prepareHeldDraw((SkinnedMesh) (Object) this, pose, buffers, type, draw,
                light, red, green, blue, alpha, overlay, armature, poses)) callback.cancel();
    }
}
