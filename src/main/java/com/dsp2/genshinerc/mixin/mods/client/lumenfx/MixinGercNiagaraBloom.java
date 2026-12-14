package com.dsp2.genshinerc.mixin.mods.client.lumenfx;

import com.dsp2.genshinerc.client.render.vfx.lumenfx.post.GercNiagaraBloom;
import com.kltyton.lumenfx.client.render.hdr.WorldHdrCapture;
import com.kltyton.lumenfx.gpu.texture.LumenRenderTarget;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(
        value = WorldHdrCapture.class,
        remap = false
)
public abstract class MixinGercNiagaraBloom {

    @Inject(
            method = "beginComposition()V",
            at = @At("RETURN"),
            require = 0,
            remap = false
    )
    private void genshinerc$captureBeforeNiagara(
            CallbackInfo ci
    ) {
        if (!GercNiagaraBloom.enabled()) {
            return;
        }

        WorldHdrCapture capture =
                (WorldHdrCapture) (Object) this;

        if (!capture.composing()
                || capture.externalSceneOwner()) {
            return;
        }

        GercNiagaraBloom.begin(
                capture.linearTarget()
        );
    }

    @Inject(
            method = "encodeNativeScene(Lcom/kltyton/lumenfx/gpu/texture/LumenRenderTarget;)V",
            at = @At("HEAD"),
            require = 0,
            remap = false
    )
    private void genshinerc$compositeNiagaraBloom(
            LumenRenderTarget scene,
            CallbackInfo ci
    ) {
        if (!GercNiagaraBloom.enabled()) {
            return;
        }

        WorldHdrCapture capture =
                (WorldHdrCapture) (Object) this;

        if (!capture.composing()
                || capture.externalSceneOwner()) {
            return;
        }

        GercNiagaraBloom.composite(scene);
    }
}