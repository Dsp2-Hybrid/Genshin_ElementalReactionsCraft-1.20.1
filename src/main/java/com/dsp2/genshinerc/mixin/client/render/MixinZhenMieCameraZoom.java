package com.dsp2.genshinerc.mixin.client.render;

import com.dsp2.genshinerc.client.events.reaction.ZhenMieClientHooks;
import net.minecraft.client.Camera;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import yesman.epicfight.api.client.camera.EpicFightCameraAPI;
import yesman.epicfight.api.client.event.types.BuildCameraTransform;

@Mixin(value = EpicFightCameraAPI.class, remap = false)
public abstract class MixinZhenMieCameraZoom {
    @Shadow private boolean zoomingIn;
    @Shadow private int zoomTick;
    @Shadow private int zoomOutDelay;

    @Unique
    private boolean genshinerc$resetZoomIfControlled() {
        if (!ZhenMieClientHooks.suppressZoom()) return false;
        zoomingIn = false;
        zoomTick = 0;
        zoomOutDelay = 0;
        return true;
    }

    @Inject(method = "zoomIn()V", at = @At("HEAD"), cancellable = true)
    private void genshinerc$cancelControlZoom(CallbackInfo ci) {
        if (genshinerc$resetZoomIfControlled()) ci.cancel();
    }

    @Inject(method = "zoomOut(I)V", at = @At("HEAD"), cancellable = true)
    private void genshinerc$clearControlZoomDelay(int delay, CallbackInfo ci) {
        if (genshinerc$resetZoomIfControlled()) ci.cancel();
    }

    @Inject(method = "preClientTick()V", at = @At("HEAD"))
    private void genshinerc$clearControlZoomBeforeTick(CallbackInfo ci) {
        genshinerc$resetZoomIfControlled();
    }

    @Inject(method = "setupCamera", at = @At("HEAD"))
    private void genshinerc$clearControlZoomBeforeSetup(Camera camera, float partialTick,
                                                       CallbackInfoReturnable<BuildCameraTransform.Pre> cir) {
        genshinerc$resetZoomIfControlled();
    }

    @Inject(method = "zoomCount()I", at = @At("HEAD"), cancellable = true)
    private void genshinerc$hideControlZoom(CallbackInfoReturnable<Integer> cir) {
        if (genshinerc$resetZoomIfControlled()) cir.setReturnValue(0);
    }

    @Inject(method = "isZooming()Z", at = @At("HEAD"), cancellable = true)
    private void genshinerc$hideControlZooming(CallbackInfoReturnable<Boolean> cir) {
        if (genshinerc$resetZoomIfControlled()) cir.setReturnValue(false);
    }
}
