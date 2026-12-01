package com.dsp2.genshinerc.mixin.client.render;

import com.dsp2.genshinerc.client.render.entity.elereaction.overlay.FrozenMeshCapture;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.model.geom.ModelPart;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ModelPart.class)
public abstract class MixinFrozenModelPart {
    @Inject(method = "translateAndRotate", at = @At("HEAD"), cancellable = true)
    private void genshinerc$frozenPart(PoseStack pose, CallbackInfo ci) {
        if (FrozenMeshCapture.applyModelPart((ModelPart)(Object)this, pose)) ci.cancel();
    }
}
