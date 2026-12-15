package com.dsp2.genshinerc.client.render.vfx.lumenfx.post.gpu;

import com.dsp2.genshinerc.client.render.vfx.lumenfx.post.GercEffectPostProfiles;
import com.dsp2.genshinerc.client.render.vfx.lumenfx.post.GercNiagaraBloom;
import com.dsp2.genshinerc.client.render.vfx.lumenfx.post.GercNiagaraDrawPlan;
import com.dsp2.genshinerc.client.render.vfx.lumenfx.post.GercNiagaraDrawProfile;
import com.dsp2.genshinerc.client.render.vfx.lumenfx.post.GercNiagaraPostScope;
import com.kltyton.lumenfx.client.render.hdr.WorldHdrCapture;
import com.kltyton.lumenfx.client.render.niagara.gpu.NiagaraGpuMeshFrame;
import com.kltyton.lumenfx.client.render.niagara.gpu.NiagaraGpuRibbonFrame;
import com.kltyton.lumenfx.client.render.niagara.gpu.NiagaraGpuSpriteFrame;
import com.kltyton.lumenfx.effect.MaterialDefinition;
import com.kltyton.lumenfx.gpu.gl.DirectGlTextureView;
import com.kltyton.lumenfx.gpu.texture.LumenRenderTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.logging.LogUtils;
import org.lwjgl.opengl.GL;
import org.slf4j.Logger;

import java.util.List;

public final class GercNiagaraGroupRouter {

    @FunctionalInterface
    public interface ColorDraw {
        void draw(
                LumenRenderTarget target,
                com.kltyton.lumenfx.gpu.texture.LumenGpuTextureView depth,
                List<?> batches
        );
    }

    private static final Logger LOGGER =
            LogUtils.getLogger();

    private static boolean enabled = true;
    private static boolean routing;
    private static boolean failed;

    private static long frame = Long.MIN_VALUE;
    private static long processedFrame = Long.MIN_VALUE;

    private static int frameBudget;
    private static int usedRuns;

    private static long inspected;
    private static long routed;
    private static long processed;
    private static long unknown;
    private static long unsupported;
    private static long budgetRejected;
    private static long failures;

    private static String lastState = "IDLE";

    private GercNiagaraGroupRouter() {
    }

    public static void setEnabled(boolean value) {
        enabled = value;
        failed = false;

        lastState = value
                ? "ENABLED"
                : "DISABLED";
    }

    public static boolean enabled() {
        return enabled;
    }

    public static boolean routing() {
        return routing;
    }

    public static boolean processedCurrentFrame() {
        return processedFrame != Long.MIN_VALUE
                && processedFrame
                == WorldHdrCapture.INSTANCE.renderFrameSequence();
    }

    private static int budget(
            int width,
            int height
    ) {
        long pixels = (long) width * height;

        if (pixels <= 1920L * 1080L) {
            return 6;
        }

        if (pixels <= 2560L * 1440L) {
            return 4;
        }

        if (pixels <= 3840L * 2160L) {
            return 2;
        }

        return 1;
    }

    private static void beginFrame(
            long sequence,
            int width,
            int height
    ) {
        if (frame == sequence) {
            return;
        }

        frame = sequence;
        usedRuns = 0;
        frameBudget = budget(width, height);
    }

    private static MaterialDefinition material(
            Object frame
    ) {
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

    private static boolean supported(
            Object batch
    ) {
        Object frame =
                GercNiagaraBatchRuns.frame(batch);

        MaterialDefinition material =
                material(frame);

        if (material == null) {
            return false;
        }

        MaterialDefinition.Blend blend =
                material.blend();

        if (blend != MaterialDefinition.Blend.ADD
                && blend != MaterialDefinition.Blend.ADDITIVE) {
            return false;
        }

        if (!"ADD".equals(material.blendOp().name())) {
            return false;
        }

        if (material.sceneColor()) {
            return false;
        }

        return !"UNITY_GAMMA".equals(
                material.renderSettings()
                        .blendColorSpace()
                        .name()
        );
    }

    private static boolean forceTransmission;

    private static long transmissionRuns;

    public static void setForceTransmission(boolean value) {
        forceTransmission = value;
    }

    public static boolean forceTransmission() {
        return forceTransmission;
    }

    public static boolean route(
            com.kltyton.lumenfx.gpu.LumenCommandEncoder encoder,
            LumenRenderTarget target,
            com.kltyton.lumenfx.gpu.texture.LumenGpuTextureView readOnlyDepth,
            List<?> batches,
            boolean modulation,
            boolean opaqueSurfaces,
            ColorDraw draw
    ) {
        if (!enabled
                || failed
                || routing
                || modulation
                || opaqueSurfaces
                || encoder == null
                || target == null
                || batches == null
                || batches.isEmpty()
                || draw == null
                || GercNiagaraPostScope.active()) {
            return false;
        }

        if (!RenderSystem.isOnRenderThread()) {
            return false;
        }

        GercNiagaraDrawPlan.Snapshot plan =
                GercNiagaraDrawPlan.current();

        if (plan.empty()) {
            return false;
        }

        if (!plan.mixed() && !forceTransmission) {
            return false;
        }

        WorldHdrCapture capture =
                WorldHdrCapture.INSTANCE;

        if (!com.dsp2.genshinerc.client.render.vfx.lumenfx.post.GercNiagaraScenePolicy.nativePostAllowed(
                capture
        )) {
            lastState = "EXTERNAL_OR_INACTIVE";
            return false;
        }

        if (GercNiagaraBloom.debugActive()) {
            lastState = "DEBUG_SHARED";
            return false;
        }

        if (!GL.getCapabilities().OpenGL43) {
            lastState = "NO_COMPUTE";
            return false;
        }

        if (!(target.getColorTextureView()
                instanceof DirectGlTextureView view)) {
            return false;
        }

        if (view.isClosed()
                || view.glHandle() <= 0) {
            return false;
        }

        int width = view.getWidth(0);
        int height = view.getHeight(0);

        if (width < 2 || height < 2) {
            return false;
        }

        boolean linear =
                target == capture.linearTarget();

        com.kltyton.lumenfx.effect.render.TranslucencyPass stage =
                linear
                        ? null
                        : GercNiagaraTransmissionRenderer.stage(
                                capture,
                                target
                        );

        if (!linear && stage == null) {
            lastState = "UNKNOWN_TARGET";
            return false;
        }

        if (linear && !plan.mixed()) {
            return false;
        }

        beginFrame(
                capture.renderFrameSequence(),
                width,
                height
        );

        inspected++;

        int remaining = frameBudget - usedRuns;

        if (remaining <= 0) {
            budgetRejected++;
            lastState = "FRAME_BUDGET";
            return false;
        }

        GercNiagaraBatchRuns.Result result =
                GercNiagaraBatchRuns.create(
                        batches,
                        plan,
                        remaining
                );

        if (!result.completeOwnership()) {
            unknown += result.unknownCount();

            lastState = "INCOMPLETE_OWNERSHIP";

            return false;
        }

        if (result.budgetExceeded()) {
            budgetRejected++;

            lastState = "RUN_BUDGET";

            return false;
        }

        if (!result.routingCandidate()) {
            return false;
        }

        if (linear) {
            for (Object batch : batches) {
                if (!supported(batch)) {
                    unsupported++;

                    lastState = "UNSUPPORTED_LINEAR";

                    return false;
                }
            }
        } else {
            if (!GercNiagaraTransmissionRenderer.supported(
                    batches,
                    stage
            )) {
                unsupported++;

                lastState = "UNSUPPORTED_LAYER";

                return false;
            }
        }

        GercEffectPostProfiles.Profile originalBloom =
                GercNiagaraBloom.enabled()
                        ? GercEffectPostProfiles.current()
                        : null;

        GercNiagaraLayerTarget temporary = null;

        if (!linear) {
            temporary =
                    GercNiagaraTransmissionRenderer.prepare(
                            target,
                            readOnlyDepth
                    );

            if (temporary == null) {
                lastState = "LAYER_UNAVAILABLE";
                return false;
            }
        }

        routing = true;

        int completedRuns = 0;
        int attemptedRuns = 0;

        try {
            GercNiagaraBloom.cancelCapture();

            routed++;

            for (GercNiagaraBatchRuns.Run run : result.runs()) {
                List<?> section = run.slice(batches);

                GercNiagaraDrawProfile profile =
                        run.profile();

                if (profile == null
                        || !profile.requiresProcessing()
                        || failed) {
                    draw.draw(
                            target,
                            readOnlyDepth,
                            section
                    );

                    continue;
                }

                attemptedRuns++;
                usedRuns++;

                boolean success;

                if (linear) {
                    success = drawLinearSection(
                            target,
                            readOnlyDepth,
                            section,
                            profile,
                            originalBloom,
                            draw
                    );
                } else {
                    success = GercNiagaraTransmissionRenderer.renderSection(
                            encoder,
                            target,
                            readOnlyDepth,
                            temporary,
                            stage,
                            section,
                            profile,
                            originalBloom,
                            frame,
                            draw
                    );

                    if (success) {
                        transmissionRuns++;
                    }
                }

                if (success) {
                    completedRuns++;
                    processed++;
                    processedFrame = frame;
                }
            }

            if (!failed) {
                if (completedRuns == attemptedRuns
                        && completedRuns > 0) {
                    lastState = linear
                            ? "LINEAR_RENDERED"
                            : "TRANSMISSION_RENDERED";
                } else if (completedRuns > 0) {
                    lastState = "GROUP_PARTIAL";
                } else {
                    lastState = "GROUP_UNPROCESSED";
                }
            }

            return true;
        } finally {
            GercNiagaraBloom.cancelCapture();

            if (temporary != null) {
                GercNiagaraLayerPool.finish(
                        temporary
                );
            }

            routing = false;
        }
    }

    private static boolean drawLinearSection(
            LumenRenderTarget target,
            com.kltyton.lumenfx.gpu.texture.LumenGpuTextureView readOnlyDepth,
            List<?> section,
            GercNiagaraDrawProfile profile,
            GercEffectPostProfiles.Profile originalBloom,
            ColorDraw draw
    ) {
        GercNiagaraPostScope scope;

        try {
            scope = GercNiagaraPostScope.open(
                    profile,
                    originalBloom
            );
        } catch (RuntimeException | LinkageError error) {
            fail("scope", error);

            draw.draw(
                    target,
                    readOnlyDepth,
                    section
            );

            return false;
        }

        try (scope) {
            boolean captured;

            try {
                GercNiagaraBloom.begin(target);

                captured =
                        GercNiagaraBloom.hasCapture();
            } catch (RuntimeException | LinkageError error) {
                fail("capture", error);

                captured = false;
            }

            draw.draw(
                    target,
                    readOnlyDepth,
                    section
            );

            if (!captured) {
                lastState = "CAPTURE_UNAVAILABLE";
                return false;
            }

            long styleBefore =
                    com.dsp2.genshinerc.client.render.vfx.lumenfx.post.GercNiagaraStyle.completedFrames();

            long bloomBefore =
                    GercNiagaraBloom.completedComposites();

            try {
                GercNiagaraBloom.composite(target);
            } catch (RuntimeException | LinkageError error) {
                fail("composite", error);
            }

            boolean styleApplied =
                    profile.styleEnabled()
                            && com.dsp2.genshinerc.client.render.vfx.lumenfx.post.GercNiagaraStyle.completedFrames()
                            != styleBefore;

            boolean bloomApplied =
                    profile.bloomEnabled()
                            && GercNiagaraBloom.completedComposites()
                            != bloomBefore;

            if (!styleApplied && !bloomApplied) {
                return false;
            }

            GercNiagaraRenderReceipts.completed(
                    section,
                    profile,
                    frame,
                    styleApplied,
                    bloomApplied
            );

            return true;
        } finally {
            GercNiagaraBloom.cancelCapture();
        }
    }

    private static void fail(
            String operation,
            Throwable error
    ) {
        failed = true;
        failures++;

        lastState = "FAILED_" + operation;

        LOGGER.error(
                "[GERC-Niagara-Groups] {} failed",
                operation,
                error
        );
    }

    public static void reset() {
        failed = false;
        routing = false;

        frame = Long.MIN_VALUE;
        processedFrame = Long.MIN_VALUE;

        usedRuns = 0;
        frameBudget = 0;

        GercNiagaraBloom.cancelCapture();

        lastState = "RESET";
    }

    public static String status() {
        return "enabled=" + enabled
                + " state=" + lastState
                + " failed=" + failed
                + " forceLayer=" + forceTransmission
                + " inspected=" + inspected
                + " routed=" + routed
                + " processed=" + processed
                + " transmission=" + transmissionRuns
                + " unknown=" + unknown
                + " unsupported=" + unsupported
                + " budgetRejected=" + budgetRejected
                + " failures=" + failures
                + " runs=" + usedRuns
                + "/" + frameBudget
                + " receipts={"
                + GercNiagaraRenderReceipts.status()
                + "}";
    }
}
