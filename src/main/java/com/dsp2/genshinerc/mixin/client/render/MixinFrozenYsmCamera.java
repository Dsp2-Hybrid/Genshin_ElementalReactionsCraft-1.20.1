package com.dsp2.genshinerc.mixin.client.render;

import com.dsp2.genshinerc.client.events.reaction.FrozenCamera;
import com.dsp2.genshinerc.client.render.entity.elereaction.overlay.FrozenLocalYsmFacing;
import net.minecraft.client.Camera;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Camera.class)
public abstract class MixinFrozenYsmCamera implements FrozenCamera.RotationAccess {
    @Shadow(aliases = "m_90572_", remap = false)
    protected abstract void setRotation(float yaw, float pitch);

    @Override
    public void genshinerc$setFrozenRotation(float yaw, float pitch) {
        setRotation(yaw, pitch);
    }

    @Inject(method = "/^(?:getYRot|m_90590_)$/", at = @At("HEAD"), cancellable = true, remap = false)
    private void genshinerc$frozenModelCameraYaw(CallbackInfoReturnable<Float> callback) {
        Float yaw = FrozenLocalYsmFacing.cameraYaw((Camera) (Object) this);
        if (yaw != null) {
            callback.setReturnValue(yaw);
        }
    }

    @Inject(method = "/^(?:getXRot|m_90589_)$/", at = @At("HEAD"), cancellable = true, remap = false)
    private void genshinerc$frozenModelCameraPitch(CallbackInfoReturnable<Float> callback) {
        Float pitch = FrozenLocalYsmFacing.cameraPitch((Camera) (Object) this);
        if (pitch != null) {
            callback.setReturnValue(pitch);
        }
    }
}
