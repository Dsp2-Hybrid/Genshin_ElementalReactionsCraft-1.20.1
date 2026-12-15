package com.dsp2.genshinerc.client.render.vfx.lumenfx.post.gpu;

import com.dsp2.genshinerc.client.render.vfx.lumenfx.post.GercEffectPostProfiles;
import com.dsp2.genshinerc.client.render.vfx.lumenfx.post.GercNiagaraBloom;
import com.dsp2.genshinerc.client.render.vfx.lumenfx.post.GercNiagaraDrawProfile;
import com.dsp2.genshinerc.client.render.vfx.lumenfx.post.GercNiagaraPostScope;
import com.dsp2.genshinerc.client.render.vfx.lumenfx.post.GercNiagaraStyle;
import com.kltyton.lumenfx.client.render.hdr.WorldHdrCapture;
import com.kltyton.lumenfx.client.render.niagara.gpu.NiagaraGpuMeshFrame;
import com.kltyton.lumenfx.client.render.niagara.gpu.NiagaraGpuRibbonFrame;
import com.kltyton.lumenfx.client.render.niagara.gpu.NiagaraGpuSpriteFrame;
import com.kltyton.lumenfx.effect.MaterialDefinition;
import com.kltyton.lumenfx.effect.render.TranslucencyPass;
import com.kltyton.lumenfx.gpu.LumenCommandEncoder;
import com.kltyton.lumenfx.gpu.texture.LumenGpuTextureView;
import com.kltyton.lumenfx.gpu.texture.LumenRenderTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.logging.LogUtils;
import org.joml.Vector4f;
import org.lwjgl.opengl.GL42;
import org.slf4j.Logger;

import java.util.List;

public final class GercNiagaraTransmissionRenderer {

    private static final Logger LOGGER =
            LogUtils.getLogger();

    private static final Vector4f CLEAR =
            new Vector4f(
                    0f,
                    0f,
                    0f,
                    1f
            );

    private static boolean enabled = true;

    private static boolean failed;

    private static long submitted;

    private static long completed;

    private static long rejected;

    private static long failures;

    private static long beforeDof;

    private static long afterDof;

    private static String state = "IDLE";

    private GercNiagaraTransmissionRenderer() {
    }

    public static boolean enabled() {
        return enabled;
    }

    public static void setEnabled(boolean value) {
        enabled = value;
        failed = false;

        state = value
                ? "ENABLED"
                : "DISABLED";
    }

    public static TranslucencyPass stage(
            WorldHdrCapture capture,
            LumenRenderTarget target
    ) {
        if (!enabled
                || failed
                || !RenderSystem.isOnRenderThread()
                || target == null
                || capture == null) {
            return null;
        }

        if (!((Object) capture
                instanceof GercNiagaraLayerAccess access)) {
            state = "NO_LAYER_ACCESS";
            return null;
        }

        if (!access.genshinerc$transmissionClear()) {
            state = "CLEAR_SEMANTICS_MISMATCH";
            return null;
        }

        TranslucencyPass stage =
                access.genshinerc$stageOf(target);

        if (stage == null) {
            state = "UNRECOGNIZED_TARGET";
        }

        return stage;
    }

    private static MaterialDefinition material(
            Object batch
    ) {
        Object frame =
                GercNiagaraBatchRuns.frame(batch);

        if (frame instanceof NiagaraGpuSpriteFrame sprite) {
            return sprite.material();
        }

        if (frame instanceof NiagaraGpuRibbonFrame ribbon) {
            return ribbon.material();
        }

        if (frame instanceof NiagaraGpuMeshFrame mesh) {
            return mesh.material();
        }

        return null;
    }

    public static boolean supported(
            List<?> batches,
            TranslucencyPass stage
    ) {
        if (!enabled
                || failed
                || stage == null
                || batches == null
                || batches.isEmpty()) {
            return false;
        }

        if (stage != TranslucencyPass.BEFORE_DOF
                && stage != TranslucencyPass.AFTER_DOF) {
            state = "UNSUPPORTED_STAGE";
            return false;
        }

        for (Object batch : batches) {
            MaterialDefinition material =
                    material(batch);

            if (material == null) {
                state = "UNKNOWN_MATERIAL";
                rejected++;
                return false;
            }

            if (material.translucencyPass() != stage) {
                state = "STAGE_MISMATCH";
                rejected++;
                return false;
            }

            MaterialDefinition.Blend blend =
                    material.blend();

            if (blend != MaterialDefinition.Blend.ALPHA
                    && blend != MaterialDefinition.Blend.PREMULTIPLIED
                    && blend != MaterialDefinition.Blend.ADD
                    && blend != MaterialDefinition.Blend.ADDITIVE) {
                state = "BLEND_" + blend.name();
                rejected++;
                return false;
            }

            if (!"ADD".equals(
                    material.blendOp().name()
            )) {
                state = "NON_ADDITIVE_OPERATION";
                rejected++;
                return false;
            }

            if (material.sceneColor()) {
                state = "READS_SCENE_COLOR";
                rejected++;
                return false;
            }

            if (material.depth().write()) {
                state = "WRITES_DEPTH";
                rejected++;
                return false;
            }

            if ("UNITY_GAMMA".equals(
                    material.renderSettings()
                            .blendColorSpace()
                            .name()
            )) {
                state = "GAMMA_MATERIAL";
                rejected++;
                return false;
            }
        }

        state = "SUPPORTED_" + stage.name();

        return true;
    }

    public static GercNiagaraLayerTarget prepare(
            LumenRenderTarget original,
            LumenGpuTextureView readOnlyDepth
    ) {
        if (!enabled
                || failed
                || GercNiagaraBloom.layerFailed()
                || GercNiagaraBloom.failed()) {
            return null;
        }

        GercNiagaraLayerTarget layer = null;

        try {
            layer = GercNiagaraLayerPool.acquire(
                    original,
                    readOnlyDepth
            );

            if (layer == null) {
                state = "POOL_UNAVAILABLE";
                rejected++;
                return null;
            }

            if (!GercNiagaraBloom.prepareLayerComposite(
                    layer,
                    original
            )) {
                GercNiagaraLayerPool.finish(layer);

                state = "COMPOSITOR_UNAVAILABLE";
                rejected++;

                return null;
            }

            if (layer.getDepthTextureView() == null) {
                GercNiagaraLayerPool.finish(layer);

                state = "DEPTH_UNAVAILABLE";
                rejected++;

                return null;
            }

            return layer;
        } catch (RuntimeException | LinkageError error) {
            if (layer != null) {
                GercNiagaraLayerPool.finish(layer);
            }

            fail("PREPARE", error);

            return null;
        }
    }

    private static void clear(
            LumenCommandEncoder encoder,
            GercNiagaraLayerTarget layer
    ) {
        GL42.glMemoryBarrier(
                GL42.GL_SHADER_IMAGE_ACCESS_BARRIER_BIT
                        | GL42.GL_FRAMEBUFFER_BARRIER_BIT
                        | GL42.GL_TEXTURE_UPDATE_BARRIER_BIT
        );

        encoder.clearColorTexture(
                layer.getColorTexture(),
                CLEAR
        );

        GL42.glMemoryBarrier(
                GL42.GL_FRAMEBUFFER_BARRIER_BIT
                        | GL42.GL_TEXTURE_FETCH_BARRIER_BIT
                        | GL42.GL_TEXTURE_UPDATE_BARRIER_BIT
        );
    }

    public static boolean renderSection(
            LumenCommandEncoder encoder,
            LumenRenderTarget original,
            LumenGpuTextureView originalReadOnlyDepth,
            GercNiagaraLayerTarget layer,
            TranslucencyPass stage,
            List<?> section,
            GercNiagaraDrawProfile profile,
            GercEffectPostProfiles.Profile originalBloom,
            long frameSequence,
            GercNiagaraGroupRouter.ColorDraw draw
    ) {
        if (failed
                || profile == null
                || !profile.requiresProcessing()) {
            draw.draw(
                    original,
                    originalReadOnlyDepth,
                    section
            );

            return false;
        }

        GercNiagaraPostScope scope;

        try {
            scope = GercNiagaraPostScope.open(
                    profile,
                    originalBloom
            );
        } catch (RuntimeException | LinkageError error) {
            fail("SCOPE", error);

            draw.draw(
                    original,
                    originalReadOnlyDepth,
                    section
            );

            return false;
        }

        try (scope) {
            try {
                clear(
                        encoder,
                        layer
                );

                GercNiagaraBloom.begin(
                        layer
                );
            } catch (RuntimeException | LinkageError error) {
                fail("CAPTURE", error);

                draw.draw(
                        original,
                        originalReadOnlyDepth,
                        section
                );

                return false;
            }

            if (!GercNiagaraBloom.hasCapture()) {
                state = "CAPTURE_REJECTED";

                draw.draw(
                        original,
                        originalReadOnlyDepth,
                        section
                );

                return false;
            }

            long styleBefore =
                    GercNiagaraStyle.completedFrames();

            long bloomBefore =
                    GercNiagaraBloom.completedComposites();

            submitted++;

            draw.draw(
                    layer,
                    originalReadOnlyDepth,
                    section
            );

            GercNiagaraPixelProbe.beforeBloom(
                    layer,
                    original,
                    frameSequence,
                    stage
            );

            try (var spatial =
                         com.dsp2.genshinerc.client.render.vfx.lumenfx.post.GercNiagaraSpatialContext.transmission()) {
                GercNiagaraBloom.composite(
                        layer
                );
            } catch (RuntimeException | LinkageError error) {
                fail("POST", error);
            }


            GercNiagaraPixelProbe.afterBloom(
                    layer,
                    frameSequence
            );
            boolean styleApplied =
                    profile.styleEnabled()
                            && GercNiagaraStyle.completedFrames()
                            != styleBefore;

            boolean bloomApplied =
                    profile.bloomEnabled()
                            && GercNiagaraBloom.completedComposites()
                            != bloomBefore;

            try {
                GercNiagaraBloom.compositeTransmissionLayer(
                        layer,
                        original
                );
            } catch (RuntimeException | LinkageError error) {
                fail("TRANSMISSION", error);

                throw new IllegalStateException(
                        "Niagara layer was drawn but could not be composed",
                        error
                );
            }


            GercNiagaraPixelProbe.afterTransmission(
                    original,
                    frameSequence
            );
            completed++;

            if (com.dsp2.genshinerc.client.render.vfx.lumenfx.water.GercNiagaraWaterReflection.enabled()) {
                com.dsp2.genshinerc.client.render.vfx.lumenfx.water.GercNiagaraWaterReflection.submit(
                        layer,
                        original,
                        section
                );
            }


            if (stage == TranslucencyPass.BEFORE_DOF) {
                beforeDof++;
            } else if (stage == TranslucencyPass.AFTER_DOF) {
                afterDof++;
            }

            if (styleApplied || bloomApplied) {
                GercNiagaraRenderReceipts.completed(
                        section,
                        profile,
                        frameSequence,
                        styleApplied,
                        bloomApplied
                );

                state = "COMPOSITED_" + stage.name();

                return true;
            }

            state = "PASSTHROUGH_" + stage.name();

            return false;
        } finally {
            GercNiagaraBloom.cancelCapture();
        }
    }

    private static void fail(
            String operation,
            Throwable error
    ) {
        failures++;
        failed = true;

        state = "FAILED_" + operation;

        LOGGER.error(
                "[GERC-Niagara-Transmission] {} failed",
                operation,
                error
        );
    }

    public static void reset() {
        failed = false;
        state = "RESET";

        GercNiagaraBloom.resetLayerFailure();
    }

    public static String status() {
        return "enabled=" + enabled
                + " state=" + state
                + " submitted=" + submitted
                + " completed=" + completed
                + " beforeDof=" + beforeDof
                + " afterDof=" + afterDof
                + " rejected=" + rejected
                + " failures=" + failures;
    }
}
