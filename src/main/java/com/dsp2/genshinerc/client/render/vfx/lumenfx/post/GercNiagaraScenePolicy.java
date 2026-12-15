package com.dsp2.genshinerc.client.render.vfx.lumenfx.post;

import com.kltyton.lumenfx.client.compat.iris.IrisBridge;
import com.kltyton.lumenfx.client.render.hdr.HdrPostProcessCoordinator;
import com.kltyton.lumenfx.client.render.hdr.WorldHdrCapture;
import com.mojang.blaze3d.systems.RenderSystem;

public final class GercNiagaraScenePolicy {

    public enum Owner {
        NATIVE_HDR,
        EXTERNAL_POST,
        EXTERNAL_SCENE,
        SHADOW_PASS,
        NOT_COMPOSING,
        UNAVAILABLE
    }

    public record Decision(
            Owner owner,
            boolean composing,
            boolean externalScene,
            boolean externalPost,
            boolean shadow,
            long frame
    ) {
        public boolean nativePostAllowed() {
            return owner == Owner.NATIVE_HDR;
        }

        public boolean external() {
            return owner == Owner.EXTERNAL_POST
                    || owner == Owner.EXTERNAL_SCENE;
        }
    }

    private static final Decision UNAVAILABLE =
            new Decision(
                    Owner.UNAVAILABLE,
                    false,
                    false,
                    false,
                    false,
                    -1L
            );

    private static Decision last = UNAVAILABLE;

    private static long failures;

    private GercNiagaraScenePolicy() {
    }

    public static Decision resolve(
            WorldHdrCapture capture
    ) {
        if (capture == null
                || !RenderSystem.isOnRenderThread()) {
            return UNAVAILABLE;
        }

        try {
            long frame =
                    capture.renderFrameSequence();

            boolean composing =
                    capture.composing();

            boolean scene =
                    capture.externalSceneOwner();

            boolean shadow =
                    GercShaderpackDetection.shadowPass();

            if (shadow) {
                return remember(
                        new Decision(
                                Owner.SHADOW_PASS,
                                composing,
                                scene,
                                true,
                                true,
                                frame
                        )
                );
            }

            if (!composing) {
                return remember(
                        new Decision(
                                Owner.NOT_COMPOSING,
                                false,
                                scene,
                                scene,
                                false,
                                frame
                        )
                );
            }

            if (last.frame() == frame
                    && last.composing()
                    && !last.shadow()
                    && last.externalScene() == scene
                    && last.owner() != Owner.UNAVAILABLE) {
                return last;
            }

            HdrPostProcessCoordinator.State state =
                    HdrPostProcessCoordinator.resolve(
                            composing,
                            scene
                    );

            GercShaderpackDetection.Detection detection =
                    GercShaderpackDetection.inspect();

            boolean externalPost =
                    state.externalPostOwner()
                            || detection.shaderpack();

            Owner owner;

            if (scene) {
                owner = Owner.EXTERNAL_SCENE;
            } else if (externalPost) {
                owner = Owner.EXTERNAL_POST;
            } else {
                owner = Owner.NATIVE_HDR;
            }

            return remember(
                    new Decision(
                            owner,
                            composing,
                            scene,
                            externalPost,
                            false,
                            frame
                    )
            );
        } catch (RuntimeException | LinkageError error) {
            failures++;
            last = UNAVAILABLE;

            return UNAVAILABLE;
        }
    }

    private static Decision remember(
            Decision decision
    ) {
        last = decision;

        return decision;
    }

    public static boolean nativePostAllowed(
            WorldHdrCapture capture
    ) {
        return resolve(capture).nativePostAllowed();
    }

    public static void reset() {
        last = UNAVAILABLE;
    }

    public static String status() {
        Decision decision = last;

        return "owner=" + decision.owner()
                + " frame=" + decision.frame()
                + " composing=" + decision.composing()
                + " externalScene=" + decision.externalScene()
                + " externalPost=" + decision.externalPost()
                + " shadow=" + decision.shadow()
                + " failures=" + failures
                + " detection={"
                + GercShaderpackDetection.status()
                + "}";
    }

    public enum Execution {
        NONE,
        STYLE_ONLY,
        STYLE_AND_BLOOM
    }

    private static volatile boolean externalStyleEnabled = true;

    private static volatile String lastLayerDecision = "UNOBSERVED";

    public static boolean externalStyleEnabled() {
        return externalStyleEnabled;
    }

    public static void setExternalStyleEnabled(
            boolean value
    ) {
        externalStyleEnabled = value;
    }

    public static String lastLayerDecision() {
        return lastLayerDecision;
    }

    public static Execution execution(
            WorldHdrCapture capture,
            com.kltyton.lumenfx.gpu.texture.LumenRenderTarget target,
            boolean independentTransmission
    ) {
        Decision decision = resolve(capture);

        if (target == null
                || !decision.composing()
                || decision.shadow()) {
            lastLayerDecision = "INACTIVE";

            return Execution.NONE;
        }

        if (decision.nativePostAllowed()) {
            lastLayerDecision = "NATIVE";

            return Execution.STYLE_AND_BLOOM;
        }

        if (!externalStyleEnabled) {
            lastLayerDecision = "EXTERNAL_STYLE_DISABLED";

            return Execution.NONE;
        }

        if (!independentTransmission) {
            lastLayerDecision = "EXTERNAL_WORLD_PROTECTED";

            return Execution.NONE;
        }

        if (decision.owner() != Owner.EXTERNAL_SCENE
                || !decision.externalScene()) {
            lastLayerDecision = "NO_EXTERNAL_SCENE";

            return Execution.NONE;
        }

        try {
            var frame = capture.shaderpackFrame();

            if (frame == null || !frame.available()) {
                lastLayerDecision = "NO_HOST_FRAME";

                return Execution.NONE;
            }

            if (frame.sceneColorGlTextureId() <= 0
                    || frame.sceneColorWidth() <= 0
                    || frame.sceneColorHeight() <= 0
                    || frame.viewportWidth() <= 0
                    || frame.viewportHeight() <= 0) {
                lastLayerDecision = "INVALID_HOST_FRAME";

                return Execution.NONE;
            }

            if (target == capture.linearTarget()) {
                lastLayerDecision = "HOST_SCENE_PROTECTED";

                return Execution.NONE;
            }

            if (!((Object) capture instanceof
                    com.dsp2.genshinerc.client.render.vfx.lumenfx.post.gpu.GercNiagaraLayerAccess access)) {
                lastLayerDecision = "LAYER_INTERFACE_MISSING";

                return Execution.NONE;
            }

            if (!access.genshinerc$transmissionClear()
                    || access.genshinerc$stageOf(target) == null) {
                lastLayerDecision = "UNVERIFIED_TRANSMISSION";

                return Execution.NONE;
            }

            var view = target.getColorTextureView();

            if (!(view instanceof
                    com.kltyton.lumenfx.gpu.gl.DirectGlTextureView gl)) {
                lastLayerDecision = "NON_DIRECT_GL";

                return Execution.NONE;
            }

            if (gl.isClosed()
                    || gl.glHandle() <= 0
                    || gl.glHandle() == frame.sceneColorGlTextureId()
                    || gl.isSrgbAlias()
                    || gl.baseMipLevel() != 0
                    || gl.glFboMipLevel() != 0
                    || gl.glTexture().glTarget()
                    != org.lwjgl.opengl.GL11.GL_TEXTURE_2D
                    || gl.glTexture().getFormat().glInternalFormat()
                    != org.lwjgl.opengl.GL30.GL_RGBA16F) {
                lastLayerDecision = "UNSUPPORTED_HOST_LAYER";

                return Execution.NONE;
            }

            if (gl.getWidth(0) != target.width
                    || gl.getHeight(0) != target.height
                    || target.width != frame.viewportWidth()
                    || target.height != frame.viewportHeight()) {
                lastLayerDecision = "HOST_LAYER_SIZE_MISMATCH";

                return Execution.NONE;
            }

            if (GercShaderpackDetection.shadowPass()) {
                lastLayerDecision = "SHADOW_PASS";

                return Execution.NONE;
            }

            lastLayerDecision = "EXTERNAL_STYLE_ONLY";

            return Execution.STYLE_ONLY;
        } catch (RuntimeException | LinkageError error) {
            lastLayerDecision = "EXTERNAL_CHECK_FAILED";

            return Execution.NONE;
        }
    }
}
