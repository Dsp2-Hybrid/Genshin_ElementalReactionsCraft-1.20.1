package com.dsp2.genshinerc.mixin.client.render;

import com.dsp2.genshinerc.client.render.entity.elereaction.overlay.FrozenMeshCapture;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Pseudo
@Mixin(targets = {
        "software.bernie.geckolib.renderer.GeoEntityRenderer",
        "software.bernie.geckolib.renderer.GeoReplacedEntityRenderer",
        "software.bernie.geckolib.renderer.DynamicGeoEntityRenderer"
}, remap = false)
public abstract class MixinGeoFrozenSurface {
    @Inject(method = {
            "renderRecursively(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/world/entity/Entity;Lsoftware/bernie/geckolib/cache/object/GeoBone;Lnet/minecraft/client/renderer/RenderType;Lnet/minecraft/client/renderer/MultiBufferSource;Lcom/mojang/blaze3d/vertex/VertexConsumer;ZFIIFFFF)V",
            "renderRecursively(Lcom/mojang/blaze3d/vertex/PoseStack;Lsoftware/bernie/geckolib/core/animatable/GeoAnimatable;Lsoftware/bernie/geckolib/cache/object/GeoBone;Lnet/minecraft/client/renderer/RenderType;Lnet/minecraft/client/renderer/MultiBufferSource;Lcom/mojang/blaze3d/vertex/VertexConsumer;ZFIIFFFF)V"
    }, at = @At("HEAD"), require = 0, remap = false)
    private void genshinerc$enterBone(PoseStack pose, @Coerce Object animatable, @Coerce Object bone, RenderType type,
                                      MultiBufferSource buffers, VertexConsumer consumer, boolean rerender,
                                      float partial, int light, int overlay, float red, float green, float blue,
                                      float alpha, CallbackInfo ci) {
        FrozenMeshCapture.enterGeo(this, animatable, bone, rerender, type);
    }

    @Inject(method = {
            "renderRecursively(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/world/entity/Entity;Lsoftware/bernie/geckolib/cache/object/GeoBone;Lnet/minecraft/client/renderer/RenderType;Lnet/minecraft/client/renderer/MultiBufferSource;Lcom/mojang/blaze3d/vertex/VertexConsumer;ZFIIFFFF)V",
            "renderRecursively(Lcom/mojang/blaze3d/vertex/PoseStack;Lsoftware/bernie/geckolib/core/animatable/GeoAnimatable;Lsoftware/bernie/geckolib/cache/object/GeoBone;Lnet/minecraft/client/renderer/RenderType;Lnet/minecraft/client/renderer/MultiBufferSource;Lcom/mojang/blaze3d/vertex/VertexConsumer;ZFIIFFFF)V"
    }, at = @At("RETURN"), require = 0, remap = false)
    private void genshinerc$leaveBone(CallbackInfo ci) {
        FrozenMeshCapture.leaveGeo(this);
    }

    @ModifyArg(method = "renderRecursively", index = 2, at = @At(value = "INVOKE",
            target = "renderCubesOfBone(Lcom/mojang/blaze3d/vertex/PoseStack;Lsoftware/bernie/geckolib/cache/object/GeoBone;Lcom/mojang/blaze3d/vertex/VertexConsumer;IIFFFF)V"),
            require = 0, remap = false)
    private VertexConsumer genshinerc$recordCubes(VertexConsumer consumer) {
        return FrozenMeshCapture.geo(this, consumer);
    }
}
