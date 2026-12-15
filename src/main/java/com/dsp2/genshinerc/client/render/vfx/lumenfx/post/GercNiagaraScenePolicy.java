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
                    IrisBridge.isRenderingShadowPass();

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

            boolean externalPost =
                    state.externalPostOwner();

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
                + " failures=" + failures;
    }
}
