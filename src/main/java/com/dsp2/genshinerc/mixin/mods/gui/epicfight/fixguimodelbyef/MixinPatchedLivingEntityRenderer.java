package com.dsp2.genshinerc.mixin.mods.gui.epicfight.fixguimodelbyef;

import com.dsp2.genshinerc.client.render.entity.elereaction.overlay.FrozenEpicMesh;
import com.dsp2.genshinerc.patch.core.gui.render.GuiRenderContext;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import yesman.epicfight.api.client.model.Mesh.DrawingFunction;
import yesman.epicfight.api.client.model.SkinnedMesh;
import yesman.epicfight.api.model.Armature;
import yesman.epicfight.api.utils.math.OpenMatrix4f;
import yesman.epicfight.client.renderer.patched.entity.PatchedEntityRenderer;
import yesman.epicfight.client.renderer.patched.entity.PatchedLivingEntityRenderer;
import yesman.epicfight.world.capabilities.entitypatch.LivingEntityPatch;

@Mixin(value = PatchedLivingEntityRenderer.class, remap = false)
public abstract class MixinPatchedLivingEntityRenderer {
    @Shadow(remap = false)
    protected abstract void prepareModel(SkinnedMesh mesh, LivingEntity entity, LivingEntityPatch<?> patch,
                                         LivingEntityRenderer<?, ?> renderer);

    @Shadow(remap = false)
    protected abstract void renderLayer(LivingEntityRenderer<?, ?> renderer, LivingEntityPatch<?> patch,
                                        LivingEntity entity, OpenMatrix4f[] poses, MultiBufferSource buffer,
                                        PoseStack pose, int light, float partial);

    @SuppressWarnings({"rawtypes", "unchecked"})
    @Inject(method = "render", at = @At("HEAD"), cancellable = true)
    private void genshinerc$renderInGui(LivingEntity entity, LivingEntityPatch<?> patch,
                                        LivingEntityRenderer<?, ?> renderer, MultiBufferSource buffer,
                                        PoseStack pose, int light, float partial, CallbackInfo ci) {
        if (!GuiRenderContext.isInGui()) return;

        PatchedEntityRenderer base = (PatchedEntityRenderer)(Object)this;
        Armature armature = patch.getArmature();
        pose.pushPose();
        try {
            base.mulPoseStack(pose, armature, entity, patch, partial);
            base.setArmaturePose(patch, armature, partial);
            SkinnedMesh mesh = (SkinnedMesh)base.getMeshProvider(patch).get();
            prepareModel(mesh, entity, patch, renderer);

            ResourceLocation texture = ((LivingEntityRenderer)renderer).getTextureLocation(entity);
            RenderSystem.enableDepthTest();
            RenderSystem.setShader(GameRenderer::getPositionTexColorNormalShader);
            RenderSystem.setShaderTexture(0, texture);
            BufferBuilder builder = Tesselator.getInstance().getBuilder();
            builder.begin(VertexFormat.Mode.TRIANGLES, DefaultVertexFormat.POSITION_TEX_COLOR_NORMAL);
            mesh.drawPosed(pose, builder, DrawingFunction.POSITION_TEX_COLOR_NORMAL,
                    -1, 0.9411f, 0.9411f, 0.9411f, 1f, OverlayTexture.NO_OVERLAY,
                    armature, armature.getPoseMatrices());
            BufferUploader.drawWithShader(builder.end());

            if (!entity.isSpectator()) {
                renderLayer(renderer, patch, entity, armature.getPoseMatrices(), buffer, pose, light, partial);
            }
        } finally {
            pose.popPose();
        }
        ci.cancel();
    }

    @Redirect(
            method = "render(Lnet/minecraft/world/entity/LivingEntity;Lyesman/epicfight/world/capabilities/entitypatch/LivingEntityPatch;Lnet/minecraft/client/renderer/entity/LivingEntityRenderer;Lnet/minecraft/client/renderer/MultiBufferSource;Lcom/mojang/blaze3d/vertex/PoseStack;IF)V",
            at = @At(value = "INVOKE", ordinal = 0, target = "Lyesman/epicfight/api/client/model/SkinnedMesh;draw(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;Lnet/minecraft/client/renderer/RenderType;IFFFFILyesman/epicfight/api/model/Armature;[Lyesman/epicfight/api/utils/math/OpenMatrix4f;)V"),
            remap = false)
    private void genshinerc$drawFrozenBody(SkinnedMesh mesh, PoseStack pose, MultiBufferSource buffers,
                                          RenderType type, int light, float red, float green, float blue,
                                          float alpha, int overlay, Armature armature, OpenMatrix4f[] matrices,
                                          LivingEntity entity) {
        FrozenEpicMesh.draw(mesh, entity, pose, buffers, type, light, red, green, blue, alpha, overlay,
                armature, matrices);
    }
}
