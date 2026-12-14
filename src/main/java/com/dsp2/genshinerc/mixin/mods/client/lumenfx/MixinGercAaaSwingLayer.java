package com.dsp2.genshinerc.mixin.mods.client.lumenfx;

import com.dsp2.genshinerc.client.render.vfx.lumenfx.GercVfxLayers;
import com.dsp2.genshinerc.client.render.vfx.trail.aaap.weapons.WeaponSwingFxHandler;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(
        value = WeaponSwingFxHandler.class,
        remap = false
)
public abstract class MixinGercAaaSwingLayer {

    @Unique
    private static boolean genshinerc$layerSuspended;

    @Shadow
    private static void useLevel(ClientLevel level) {
        throw new AssertionError();
    }

    @Inject(
            method = "onRenderLevel",
            at = @At("HEAD"),
            cancellable = true,
            require = 1,
            remap = false
    )
    private static void genshinerc$aaaSwingLayer(
            RenderLevelStageEvent event,
            CallbackInfo ci
    ) {
        if (event.getStage()
                != RenderLevelStageEvent.Stage.AFTER_PARTICLES) {
            return;
        }

        if (!GercVfxLayers.aaaEnabled()) {
            if (!genshinerc$layerSuspended) {
                useLevel(null);

                com.dsp2.genshinerc.client.render.vfx.manager.handler
                        .WeaponSwingFxHandler.clear();

                genshinerc$layerSuspended = true;
            }

            GercVfxLayers.recordAaaSuppressed();

            ci.cancel();
            return;
        }

        if (genshinerc$layerSuspended) {
            com.dsp2.genshinerc.client.render.vfx.manager.handler
                    .WeaponSwingFxHandler.clear();

            genshinerc$layerSuspended = false;
        }
    }

    @Inject(
            method = "playAlternate",
            at = @At("HEAD"),
            cancellable = true,
            require = 1,
            remap = false
    )
    private static void genshinerc$aaaAlternateLayer(
            CallbackInfo ci
    ) {
        if (!GercVfxLayers.aaaEnabled()) {
            GercVfxLayers.recordAlternateSuppressed();

            ci.cancel();
        }
    }
}