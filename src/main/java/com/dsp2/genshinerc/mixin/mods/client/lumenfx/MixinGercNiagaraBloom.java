package com.dsp2.genshinerc.mixin.mods.client.lumenfx;

import com.dsp2.genshinerc.client.render.vfx.lumenfx.post.GercNiagaraBloom;
import com.dsp2.genshinerc.client.render.vfx.lumenfx.post.GercNiagaraScenePolicy;
import com.dsp2.genshinerc.client.render.vfx.lumenfx.post.gpu.GercNiagaraGroupRouter;
import com.dsp2.genshinerc.client.render.vfx.lumenfx.post.gpu.GercNiagaraLayerAccess;
import com.kltyton.lumenfx.client.render.hdr.WorldHdrCapture;
import com.kltyton.lumenfx.effect.render.TranslucencyPass;
import com.kltyton.lumenfx.gpu.texture.LumenRenderTarget;
import com.kltyton.lumenfx.gpu.texture.LumenTextureTarget;
import org.joml.Vector4f;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(
        value = WorldHdrCapture.class,
        remap = false
)
public abstract class MixinGercNiagaraBloom
        implements GercNiagaraLayerAccess {

    @Shadow(remap = false)
    @Final
    private static Vector4f TRANSLUCENCY_CLEAR;

    @Shadow(remap = false)
    protected abstract LumenTextureTarget layer(
            TranslucencyPass stage
    );

    @Shadow(remap = false)
    protected abstract boolean layerReady(
            TranslucencyPass stage
    );

    @Override
    public TranslucencyPass genshinerc$stageOf(
            LumenRenderTarget target
    ) {
        if (target == null) {
            return null;
        }

        if (layerReady(TranslucencyPass.BEFORE_DOF)
                && layer(TranslucencyPass.BEFORE_DOF)
                == target) {
            return TranslucencyPass.BEFORE_DOF;
        }

        if (layerReady(TranslucencyPass.AFTER_DOF)
                && layer(TranslucencyPass.AFTER_DOF)
                == target) {
            return TranslucencyPass.AFTER_DOF;
        }

        return null;
    }

    @Override
    public boolean genshinerc$transmissionClear() {
        Vector4f clear = TRANSLUCENCY_CLEAR;

        return clear != null
                && Math.abs(clear.x()) < 0.000001f
                && Math.abs(clear.y()) < 0.000001f
                && Math.abs(clear.z()) < 0.000001f
                && Math.abs(clear.w() - 1f) < 0.000001f;
    }

    @Inject(
            method = "beginComposition()V",
            at = @At("RETURN"),
            require = 0,
            remap = false
    )
    private void genshinerc$captureBeforeNiagara(
            CallbackInfo ci
    ) {
        GercNiagaraBloom.cancelCapture();

        if (!GercNiagaraBloom.captureRequested()
                || GercNiagaraGroupRouter.processedCurrentFrame()) {
            return;
        }

        WorldHdrCapture capture =
                (WorldHdrCapture) (Object) this;

        if (!GercNiagaraScenePolicy.nativePostAllowed(
                capture
        )) {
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
        com.dsp2.genshinerc.client.render.vfx.lumenfx.post.gpu.GercNiagaraPixelProbe.beforeEncode(
                scene,
                ((WorldHdrCapture) (Object) this).renderFrameSequence()
        );

        if (GercNiagaraGroupRouter.processedCurrentFrame()) {
            GercNiagaraBloom.cancelCapture();
            return;
        }

        if (!GercNiagaraBloom.hasCapture()) {
            return;
        }

        WorldHdrCapture capture =
                (WorldHdrCapture) (Object) this;

        if (!GercNiagaraScenePolicy.nativePostAllowed(
                capture
        )) {
            GercNiagaraBloom.cancelCapture();
            return;
        }

        GercNiagaraBloom.composite(scene);
    }

    @Inject(
            method = "importExternalScene(Lcom/kltyton/lumenfx/client/compat/shaderpack/ShaderpackFrame;Z)V",
            at = @At("RETURN"),
            require = 0,
            remap = false
    )
    private void genshinerc$observeExternalImport(
            com.kltyton.lumenfx.client.compat.shaderpack.ShaderpackFrame frame,
            boolean importDepth,
            CallbackInfo ci
    ) {
        com.dsp2.genshinerc.client.render.vfx.lumenfx.post.GercShaderpackInspector.observe(
                frame,
                false
        );
    }

    @Inject(
            method = "exportExternalScene(Lcom/kltyton/lumenfx/client/compat/shaderpack/ShaderpackFrame;Lcom/kltyton/lumenfx/gpu/texture/LumenRenderTarget;Lcom/kltyton/lumenfx/gpu/texture/LumenRenderTarget;)V",
            at = @At("RETURN"),
            require = 0,
            remap = false
    )
    private void genshinerc$observeExternalExport(
            com.kltyton.lumenfx.client.compat.shaderpack.ShaderpackFrame frame,
            LumenRenderTarget scene,
            LumenRenderTarget depthSource,
            CallbackInfo ci
    ) {
        com.dsp2.genshinerc.client.render.vfx.lumenfx.post.GercShaderpackInspector.observe(
                frame,
                true
        );
    }

    @Inject(
            method = "encodeNativeScene(Lcom/kltyton/lumenfx/gpu/texture/LumenRenderTarget;Lcom/kltyton/lumenfx/gpu/texture/LumenRenderTarget;)V",
            at = @At("RETURN"),
            require = 0,
            remap = false
    )
    private void genshinerc$observeEncodedDestination(
            LumenRenderTarget scene,
            LumenRenderTarget destination,
            CallbackInfo ci
    ) {
        com.dsp2.genshinerc.client.render.vfx.lumenfx.post.gpu.GercNiagaraPixelProbe.afterEncode(
                scene,
                destination,
                ((WorldHdrCapture) (Object) this).renderFrameSequence()
        );
    }

    @Inject(
            method = "beginComposition()V",
            at = @At("RETURN"),
            require = 0,
            remap = false
    )
    private void genshinerc$deltaCaptureBase(
            CallbackInfo ci
    ) {
        WorldHdrCapture capture =
                (WorldHdrCapture) (Object) this;

        com.dsp2.genshinerc.client.render.vfx.lumenfx.post.gpu.GercNiagaraSceneDelta.begin(
                capture
        );
    }

    @Inject(
            method = "encodeNativeScene(Lcom/kltyton/lumenfx/gpu/texture/LumenRenderTarget;Lcom/kltyton/lumenfx/gpu/texture/LumenRenderTarget;)V",
            at = @At("HEAD"),
            require = 0,
            remap = false
    )
    private void genshinerc$deltaCaptureFinal(
            LumenRenderTarget scene,
            LumenRenderTarget destination,
            CallbackInfo ci
    ) {
        WorldHdrCapture capture =
                (WorldHdrCapture) (Object) this;

        com.dsp2.genshinerc.client.render.vfx.lumenfx.post.gpu.GercNiagaraSceneDelta.capture(
                capture,
                scene,
                destination
        );
    }
}
