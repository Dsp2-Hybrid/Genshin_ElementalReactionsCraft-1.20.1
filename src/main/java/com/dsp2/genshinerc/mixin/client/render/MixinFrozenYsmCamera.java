package com.dsp2.genshinerc.mixin.client.render;

import com.dsp2.genshinerc.client.render.entity.elereaction.overlay.FrozenLocalYsmFacing;
import net.minecraft.client.Camera;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Camera.class)
public abstract class MixinFrozenYsmCamera {
    @Inject(method = "getYRot()F", at = @At("HEAD"), cancellable = true)
    private void genshinerc$frozenModelCameraYaw(CallbackInfoReturnable<Float> callback) {
        Float yaw = FrozenLocalYsmFacing.cameraYaw((Camera)(Object)this);
        if (yaw != null) callback.setReturnValue(yaw);
    }

    @Inject(method = "getXRot()F", at = @At("HEAD"), cancellable = true)
    private void genshinerc$frozenModelCameraPitch(CallbackInfoReturnable<Float> callback) {
        Float pitch = FrozenLocalYsmFacing.cameraPitch((Camera)(Object)this);
        if (pitch != null) callback.setReturnValue(pitch);
    }
}
