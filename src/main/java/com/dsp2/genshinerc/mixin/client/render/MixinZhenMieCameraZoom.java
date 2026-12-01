package com.dsp2.genshinerc.mixin.client.render;

import com.dsp2.genshinerc.client.events.reaction.ZhenMieClientHooks;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import yesman.epicfight.api.client.camera.EpicFightCameraAPI;

@Mixin(value = EpicFightCameraAPI.class, remap = false)
public abstract class MixinZhenMieCameraZoom {
    @Shadow private boolean zoomingIn;
    @Shadow private int zoomTick;
    @Shadow private int zoomOutDelay;

    @Inject(method = "zoomIn()V", at = @At("HEAD"), cancellable = true)
    private void genshinerc$cancelControlZoom(CallbackInfo ci) {
        if (!ZhenMieClientHooks.suppressZoom()) return;
        zoomingIn = false;
        zoomTick = 0;
        zoomOutDelay = 0;
        ci.cancel();
    }

    @Inject(method = "zoomOut(I)V", at = @At("HEAD"))
    private void genshinerc$resetControlZoom(int delay, CallbackInfo ci) {
        if (!ZhenMieClientHooks.suppressZoom()) return;
        zoomingIn = false;
        zoomTick = 0;
        zoomOutDelay = 0;
    }

    @Inject(method = "zoomCount()I", at = @At("HEAD"), cancellable = true)
    private void genshinerc$hideControlZoom(CallbackInfoReturnable<Integer> cir) {
        if (ZhenMieClientHooks.suppressZoom()) cir.setReturnValue(0);
    }
}
