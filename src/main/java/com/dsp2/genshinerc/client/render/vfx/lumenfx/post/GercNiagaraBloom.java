package com.dsp2.genshinerc.client.render.vfx.lumenfx.post;

import com.dsp2.genshinerc.client.render.vfx.lumenfx.GercNiagaraRuntime;
import com.kltyton.lumenfx.gpu.gl.DirectGlTextureView;
import com.kltyton.lumenfx.gpu.texture.LumenRenderTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.logging.LogUtils;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import org.lwjgl.opengl.GL;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;
import org.lwjgl.opengl.GL13;
import org.lwjgl.opengl.GL20;
import org.lwjgl.opengl.GL30;
import org.lwjgl.opengl.GL33;
import org.lwjgl.opengl.GL42;
import org.lwjgl.opengl.GL43;
import org.slf4j.Logger;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;

@SuppressWarnings({"deprecation", "removal"})
public final class GercNiagaraBloom {

    private static final Logger LOGGER = LogUtils.getLogger();

    private static final int LEVELS = 4;

    private static final int[] BLOOM = new int[LEVELS];
    private static final int[] TEMP = new int[LEVELS];

    private static final int[] WIDTHS = new int[LEVELS];
    private static final int[] HEIGHTS = new int[LEVELS];

    private static int width;
    private static int height;

    private static int beforeTexture;

    private static int extractProgram;
    private static int downsampleProgram;
    private static int blurProgram;
    private static int compositeProgram;
    private static int sampler;

    private static boolean enabled;
    private static boolean failed;
    private static boolean captured;

    private static long lastActiveTime;

    private static long beginCalls;
    private static long captures;
    private static long composites;
    private static long dispatches;
    private static long unsupported;
    private static long rebuilds;
    private static long failures;

    private static String lastState = "IDLE";

    private static int debugMode;

    private static float intensity = 1.20F;
    private static float threshold = 0.48F;
    private static float knee = 0.55F;
    private static float radius = 1.15F;
    private static float scatter = 0.85F;
    private static float saturation = 1.10F;
    private static float highlightLimit = 6.0F;
    private static float anamorphic;

    private static float red = 1.0F;
    private static float green = 1.0F;
    private static float blue = 1.0F;

    public static long completedComposites() {
        return composites;
    }

    public static long successfulCaptures() {
        return captures;
    }

    public static boolean failed() {
        return failed;
    }

    public static String lastResult() {
        return lastState;
    }

    public static boolean debugActive() {
        return debugMode != 0;
    }

    private static int layerCompositeProgram;

    private static int layerModeLocation = -1;

    private static long layerComposites;

    private static boolean layerFailed;

    public static long completedLayerComposites() {
        return layerComposites;
    }

    public static boolean layerFailed() {
        return layerFailed;
    }

    public static void resetLayerFailure() {
        layerFailed = false;
    }

    public static boolean prepareLayerComposite(
            LumenRenderTarget layer,
            LumenRenderTarget destination
    ) {
        if (layerFailed
                || layer == null
                || destination == null
                || layer == destination
                || !RenderSystem.isOnRenderThread()
                || !GL.getCapabilities().OpenGL43) {
            return false;
        }

        try (State ignored = new State()) {
            DirectGlTextureView source =
                    resolve(layer);

            DirectGlTextureView output =
                    resolve(destination);

            if (source == null
                    || output == null
                    || source.glHandle() == output.glHandle()
                    || source.isSrgbAlias()
                    || output.isSrgbAlias()
                    || source.baseMipLevel() != 0
                    || output.baseMipLevel() != 0) {
                return false;
            }

            int w = source.getWidth(0);
            int h = source.getHeight(0);

            if (w != output.getWidth(0)
                    || h != output.getHeight(0)
                    || w != layer.width
                    || h != layer.height
                    || w != destination.width
                    || h != destination.height) {
                return false;
            }

            if (!validScene(source.glHandle(), w, h)
                    || !validScene(output.glHandle(), w, h)) {
                return false;
            }

            if (layerCompositeProgram == 0) {
                int next = program(
                        "layer_composite.comp"
                );

                int location =
                        GL20.glGetUniformLocation(
                                next,
                                "CompositeMode"
                        );

                if (location < 0) {
                    GL20.glDeleteProgram(next);

                    throw new IllegalStateException(
                            "Missing CompositeMode uniform"
                    );
                }

                layerCompositeProgram = next;
                layerModeLocation = location;
            }

            return true;
        } catch (IOException | RuntimeException | LinkageError error) {
            layerFailed = true;

            LOGGER.error(
                    "[GERC-Niagara-Layer] Cannot prepare transmission composite",
                    error
            );

            return false;
        }
    }

    public static void compositeTransmissionLayer(
            LumenRenderTarget layer,
            LumenRenderTarget destination
    ) {
        if (layerCompositeProgram == 0
                || layerModeLocation < 0
                || !RenderSystem.isOnRenderThread()) {
            throw new IllegalStateException(
                    "Niagara transmission composite not prepared"
            );
        }

        try (State ignored = new State()) {
            DirectGlTextureView source =
                    resolve(layer);

            DirectGlTextureView output =
                    resolve(destination);

            if (source == null
                    || output == null
                    || source.glHandle() == output.glHandle()) {
                throw new IllegalStateException(
                        "Invalid Niagara transmission attachments"
                );
            }

            int w = source.getWidth(0);
            int h = source.getHeight(0);

            if (w != output.getWidth(0)
                    || h != output.getHeight(0)) {
                throw new IllegalStateException(
                        "Niagara transmission dimensions changed"
                );
            }

            GL42.glMemoryBarrier(
                    GL42.GL_FRAMEBUFFER_BARRIER_BIT
                            | GL42.GL_TEXTURE_FETCH_BARRIER_BIT
                            | GL42.GL_SHADER_IMAGE_ACCESS_BARRIER_BIT
                            | GL42.GL_TEXTURE_UPDATE_BARRIER_BIT
            );

            GL20.glUseProgram(
                    layerCompositeProgram
            );

            GL13.glActiveTexture(
                    GL13.GL_TEXTURE0
            );

            GL11.glBindTexture(
                    GL11.GL_TEXTURE_2D,
                    source.glHandle()
            );

            GL33.glBindSampler(
                    0,
                    0
            );

            GL20.glUniform1i(
                    layerModeLocation,
                    1
            );

            GL42.glBindImageTexture(
                    0,
                    output.glHandle(),
                    0,
                    false,
                    0,
                    org.lwjgl.opengl.GL15.GL_READ_WRITE,
                    GL30.GL_RGBA16F
            );

            dispatch(w, h);

            GL42.glMemoryBarrier(
                    GL42.GL_SHADER_IMAGE_ACCESS_BARRIER_BIT
                            | GL42.GL_TEXTURE_FETCH_BARRIER_BIT
                            | GL42.GL_FRAMEBUFFER_BARRIER_BIT
                            | GL42.GL_TEXTURE_UPDATE_BARRIER_BIT
            );

            layerComposites++;
        }
    }

    private static void releaseLayerComposite() {
        if (layerCompositeProgram != 0) {
            GL20.glDeleteProgram(
                    layerCompositeProgram
            );

            layerCompositeProgram = 0;
        }

        layerModeLocation = -1;
        layerFailed = false;
    }

    private static int waterReflectionProgram;

    private static long waterReflectionPasses;

    private static long isolatedCaptures;

    public static long waterReflectionPasses() {
        return waterReflectionPasses;
    }

    public static long isolatedCaptures() {
        return isolatedCaptures;
    }

    private static void releaseWaterReflection() {
        if (waterReflectionProgram != 0) {
            GL20.glDeleteProgram(waterReflectionProgram);
            waterReflectionProgram = 0;
        }

        com.dsp2.genshinerc.client.render.vfx.lumenfx.water.GercNiagaraWaterReflection.clearView();
    }

    public static boolean reflectWaterLayer(
            LumenRenderTarget layer,
            LumenRenderTarget destination,
            com.dsp2.genshinerc.client.render.vfx.lumenfx.water.GercNiagaraWaterReflection.Frame frame
    ) throws IOException {
        if (frame == null
                || layer == null
                || destination == null
                || layer == destination
                || !RenderSystem.isOnRenderThread()
                || !GL.getCapabilities().OpenGL43) {
            return false;
        }

        Minecraft mc = Minecraft.getInstance();

        if (mc.level == null) {
            return false;
        }

        var main = mc.getMainRenderTarget();

        int depth = main.getDepthTextureId();

        if (depth <= 0 || !GL11.glIsTexture(depth)) {
            return false;
        }

        try (State ignored = new State()) {
            DirectGlTextureView source = resolve(layer);
            DirectGlTextureView output = resolve(destination);

            if (source == null
                    || output == null
                    || source.glHandle() == output.glHandle()
                    || source.glHandle() == depth
                    || output.glHandle() == depth
                    || source.isSrgbAlias()
                    || output.isSrgbAlias()) {
                return false;
            }

            int w = source.getWidth(0);
            int h = source.getHeight(0);

            if (w < 2 || h < 2
                    || w != output.getWidth(0)
                    || h != output.getHeight(0)
                    || w != main.width
                    || h != main.height
                    || w != main.viewWidth
                    || h != main.viewHeight) {
                return false;
            }

            if (source.glTexture().getFormat().glInternalFormat()
                    != GL30.GL_RGBA16F
                    || output.glTexture().getFormat().glInternalFormat()
                    != GL30.GL_RGBA16F) {
                return false;
            }

            float minX = Float.POSITIVE_INFINITY;
            float minY = Float.POSITIVE_INFINITY;
            float maxX = Float.NEGATIVE_INFINITY;
            float maxY = Float.NEGATIVE_INFINITY;

            int front = 0;
            boolean clipped = false;

            for (int i = 0; i < 4; i++) {
                float x = frame.gridX()
                        + ((i & 1) == 0 ? 0f : 11f);

                float z = frame.gridZ()
                        + ((i & 2) == 0 ? 0f : 11f);

                var clip = new org.joml.Vector4f(
                        x,
                        frame.waterY(),
                        z,
                        1f
                );

                frame.projection().transform(clip);

                if (!Float.isFinite(clip.w)
                        || clip.w <= 0.025f) {
                    clipped = true;
                    continue;
                }

                float nx = clip.x / clip.w;
                float ny = clip.y / clip.w;

                if (!Float.isFinite(nx)
                        || !Float.isFinite(ny)) {
                    return false;
                }

                front++;

                minX = Math.min(minX, nx);
                minY = Math.min(minY, ny);
                maxX = Math.max(maxX, nx);
                maxY = Math.max(maxY, ny);
            }

            if (front == 0) {
                return false;
            }

            int x0 = 0;
            int y0 = 0;
            int x1 = w;
            int y1 = h;

            if (!clipped) {
                if (maxX < -1f || minX > 1f
                        || maxY < -1f || minY > 1f) {
                    return false;
                }

                x0 = Mth.clamp(
                        (int) Math.floor(
                                (Math.max(-1f, minX) + 1f) * w * 0.5f
                        ) - 2, 0, w
                );

                y0 = Mth.clamp(
                        (int) Math.floor(
                                (Math.max(-1f, minY) + 1f) * h * 0.5f
                        ) - 2, 0, h
                );

                x1 = Mth.clamp(
                        (int) Math.ceil(
                                (Math.min(1f, maxX) + 1f) * w * 0.5f
                        ) + 2, 0, w
                );

                y1 = Mth.clamp(
                        (int) Math.ceil(
                                (Math.min(1f, maxY) + 1f) * h * 0.5f
                        ) + 2, 0, h
                );
            }

            int dw = x1 - x0;
            int dh = y1 - y0;

            if (dw <= 0 || dh <= 0) {
                return false;
            }

            if (waterReflectionProgram == 0) {
                waterReflectionProgram =
                        program("water_layer_reflection.comp");
            }

            int p = waterReflectionProgram;

            GL42.glMemoryBarrier(
                    GL42.GL_FRAMEBUFFER_BARRIER_BIT
                            | GL42.GL_TEXTURE_FETCH_BARRIER_BIT
                            | GL42.GL_SHADER_IMAGE_ACCESS_BARRIER_BIT
                            | GL42.GL_TEXTURE_UPDATE_BARRIER_BIT
            );

            GL20.glUseProgram(p);

            GL13.glActiveTexture(GL13.GL_TEXTURE0);
            GL11.glBindTexture(GL11.GL_TEXTURE_2D, source.glHandle());
            GL33.glBindSampler(0, 0);

            GL13.glActiveTexture(GL13.GL_TEXTURE1);
            GL11.glBindTexture(GL11.GL_TEXTURE_2D, depth);
            GL33.glBindSampler(1, 0);

            GL42.glBindImageTexture(
                    0,
                    output.glHandle(),
                    0,
                    false,
                    0,
                    org.lwjgl.opengl.GL15.GL_READ_WRITE,
                    GL30.GL_RGBA16F
            );

            try (var stack = org.lwjgl.system.MemoryStack.stackPush()) {
                GL20.glUniformMatrix4fv(
                        GL20.glGetUniformLocation(p, "ViewProjection"),
                        false,
                        frame.projection().get(stack.mallocFloat(16))
                );

                GL20.glUniformMatrix4fv(
                        GL20.glGetUniformLocation(p, "InverseViewProjection"),
                        false,
                        frame.inverse().get(stack.mallocFloat(16))
                );

                GL20.glUniform1iv(
                        GL20.glGetUniformLocation(p, "WaterRows[0]"),
                        stack.ints(frame.rows())
                );
            }

            GL20.glUniform3f(
                    GL20.glGetUniformLocation(p, "EffectCenter"),
                    (float) (frame.center().x - frame.eye().x),
                    (float) (frame.center().y - frame.eye().y),
                    (float) (frame.center().z - frame.eye().z)
            );

            GL20.glUniform2f(
                    GL20.glGetUniformLocation(p, "GridOrigin"),
                    frame.gridX(),
                    frame.gridZ()
            );

            uniform(p, "WaterY", frame.waterY());
            uniform(p, "Strength", frame.strength());
            uniform(p, "WaveAmplitude", frame.wave());
            uniform(p, "Roughness", frame.roughness());
            uniform(p, "Time", frame.time());
            uniform(p, "DepthTolerance", frame.tolerance());

            GL20.glUniform2i(
                    GL20.glGetUniformLocation(p, "DispatchOrigin"),
                    x0,
                    y0
            );

            GL20.glUniform2i(
                    GL20.glGetUniformLocation(p, "DispatchSize"),
                    dw,
                    dh
            );

            GL20.glUniform1i(
                    GL20.glGetUniformLocation(p, "DebugMode"),
                    frame.debug()
            );

            dispatch(dw, dh);

            GL42.glMemoryBarrier(
                    GL42.GL_SHADER_IMAGE_ACCESS_BARRIER_BIT
                            | GL42.GL_TEXTURE_FETCH_BARRIER_BIT
                            | GL42.GL_FRAMEBUFFER_BARRIER_BIT
                            | GL42.GL_TEXTURE_UPDATE_BARRIER_BIT
            );

            waterReflectionPasses++;

            return true;
        }
    }

    private GercNiagaraBloom() {
    }

    private static boolean capturedBloom;
    private static int capturedScene;
    private static long styleOnlyFrames;

    public static boolean captureRequested() {
        if (failed) {
            return false;
        }

        boolean bloom =
                enabled
                        && GercNiagaraExecutionScope.bloomAllowed();

        boolean style =
                GercNiagaraExecutionScope.styleAllowed()
                        && GercNiagaraStyle.requiresCapture();

        return bloom || style;
    }

    public static boolean hasCapture() {
        return captured;
    }

    public static long styleOnlyFrames() {
        return styleOnlyFrames;
    }

    public static void cancelCapture() {
        captured = false;
        capturedBloom = false;
        capturedScene = 0;
    }

    public static void begin(LumenRenderTarget target) {
        cancelCapture();

        beginCalls++;

        if (!captureRequested()) {
            return;
        }
        if (!RenderSystem.isOnRenderThread()) {
            return;
        }

        Minecraft minecraft = Minecraft.getInstance();

        if (minecraft.level == null) {
            return;
        }

        long now = System.nanoTime();

        boolean isolated =
                com.dsp2.genshinerc.client.render.vfx.lumenfx.post.gpu.GercNiagaraGroupRouter.routing()
                        && GercNiagaraPostScope.active();

        if (GercNiagaraRuntime.count() > 0) {
            lastActiveTime = now;
        }

        if (!isolated
                && (lastActiveTime == 0L
                || now - lastActiveTime > 1_000_000_000L)) {
            lastState = "NO_ACTIVE_EFFECT";
            return;
        }

        if (!GL.getCapabilities().OpenGL43) {
            lastState = "OPENGL_43_UNAVAILABLE";
            return;
        }

        try (State ignored = new State()) {
            DirectGlTextureView view = resolve(target);

            if (view == null) {
                return;
            }

            int w = view.getWidth(0);
            int h = view.getHeight(0);

            int input = view.glHandle();

            if (!validScene(input, w, h)) {
                return;
            }

            boolean runBloom =
                    enabled
                            && GercNiagaraExecutionScope.bloomAllowed();

            if (runBloom) {
                ensurePrograms();
            }

            ensureTextures(w, h, runBloom);
            GL43.glCopyImageSubData(
                    input,
                    GL11.GL_TEXTURE_2D,
                    0,
                    0, 0, 0,
                    beforeTexture,
                    GL11.GL_TEXTURE_2D,
                    0,
                    0, 0, 0,
                    w, h, 1
            );

            GL42.glMemoryBarrier(
                    GL42.GL_TEXTURE_FETCH_BARRIER_BIT
                            | GL42.GL_TEXTURE_UPDATE_BARRIER_BIT
            );

            capturedScene = input;
            capturedBloom = runBloom;
            captured = true;
            captures++;

            if (isolated) {
                isolatedCaptures++;
            }


            lastState = runBloom
                    ? "CAPTURED"
                    : "STYLE_CAPTURED";
        } catch (IOException | RuntimeException | LinkageError error) {
            cancelCapture();
            fail("capture", error);
        }
    }

    public static void composite(LumenRenderTarget target) {
        if (!captured || failed) {
            cancelCapture();
            return;
        }

        boolean runBloom =
                capturedBloom
                        && enabled
                        && GercNiagaraExecutionScope.bloomAllowed();

        boolean runStyle =
                GercNiagaraExecutionScope.styleAllowed()
                        && GercNiagaraStyle.requiresCapture();
        int expectedScene = capturedScene;

        cancelCapture();

        if (!runBloom && !runStyle) {
            lastState = "POST_DISABLED";
            return;
        }
        if (!RenderSystem.isOnRenderThread()) {
            return;
        }

        try (State ignored = new State()) {
            DirectGlTextureView view = resolve(target);

            if (view == null) {
                return;
            }

            int scene = view.glHandle();

            if (scene != expectedScene) {
                lastState = "SCENE_CHANGED";
                return;
            }
            if (view.getWidth(0) != width
                    || view.getHeight(0) != height) {
                lastState = "SIZE_CHANGED";
                return;
            }

            if (!validScene(scene, width, height)) {
                return;
            }

            if (scene == beforeTexture) {
                lastState = "INVALID_ALIAS";
                return;
            }

            GL42.glMemoryBarrier(
                    GL42.GL_FRAMEBUFFER_BARRIER_BIT
                            | GL42.GL_TEXTURE_FETCH_BARRIER_BIT
            );

            GercNiagaraDrawProfile orderedDraw =
                    GercNiagaraPostScope.current();

            if (orderedDraw != null && orderedDraw.chain() != null) {
                boolean submitted =
                        com.dsp2.genshinerc.client.render.vfx.lumenfx.post.pipeline.runtime.GercNiagaraPostRuntime.execute(
                                orderedDraw,
                                beforeTexture,
                                scene,
                                width,
                                height,
                                runStyle,
                                runBloom,
                                () -> genshinerc$executeBloomPass(scene)
                        );

                if (submitted) {
                    lastState = "ORDERED_PIPELINE";

                    if (!runBloom || !orderedDraw.bloomEnabled()) {
                        styleOnlyFrames++;
                    }
                } else {
                    lastState = "ORDERED_PIPELINE_SKIPPED";
                }

                return;
            }
            long styleBefore =
                    GercNiagaraStyle.completedFrames();

            if (runStyle) {
                GercNiagaraStyle.process(
                        beforeTexture,
                        scene,
                        width,
                        height
                );
            }

            boolean styleSubmitted =
                    GercNiagaraStyle.completedFrames()
                            != styleBefore;

            if (!runBloom) {
                if (styleSubmitted) {
                    styleOnlyFrames++;

                    lastState =
                            GercNiagaraExecutionScope.styleOnly()
                                    ? "EXTERNAL_STYLE_ONLY"
                                    : "STYLE_ONLY";
                } else {
                    lastState = "STYLE_NOT_SUBMITTED";
                }

                return;
            }

            genshinerc$executeBloomPass(scene);
        } catch (RuntimeException | LinkageError error) {
            fail("composite", error);
        }
    }

    private static void genshinerc$executeBloomPass(int scene) {
            GL20.glUseProgram(extractProgram);

            bindTexture(0, beforeTexture);
            bindTexture(1, scene);

            uniform(extractProgram, "Threshold", threshold);
            uniform(extractProgram, "SoftKnee", knee);
            uniform(extractProgram, "HighlightLimit", highlightLimit);
            uniform(extractProgram, "Saturation", saturation);

            bindOutput(BLOOM[0]);

            dispatch(WIDTHS[0], HEIGHTS[0]);

            for (int i = 1; i < LEVELS; i++) {
                GL20.glUseProgram(downsampleProgram);

                bindTexture(0, BLOOM[i - 1]);

                bindOutput(BLOOM[i]);

                dispatch(WIDTHS[i], HEIGHTS[i]);
            }

            GL20.glUseProgram(blurProgram);

            int direction = GL20.glGetUniformLocation(
                    blurProgram,
                    "Direction"
            );

            for (int i = 0; i < LEVELS; i++) {
                uniform(
                        blurProgram,
                        "Radius",
                        radius * (1.0F + i * 0.08F)
                );

                GL20.glUniform2f(direction, 1.0F, 0.0F);

                bindTexture(0, BLOOM[i]);
                bindOutput(TEMP[i]);

                dispatch(WIDTHS[i], HEIGHTS[i]);

                GL20.glUniform2f(direction, 0.0F, 1.0F);

                bindTexture(0, TEMP[i]);
                bindOutput(BLOOM[i]);

                dispatch(WIDTHS[i], HEIGHTS[i]);
            }

            GL20.glUseProgram(compositeProgram);

            for (int i = 0; i < LEVELS; i++) {
                bindTexture(i, BLOOM[i]);
            }

            uniform(compositeProgram, "Intensity", intensity);
            uniform(compositeProgram, "Scatter", scatter);
            uniform(compositeProgram, "Anamorphic", anamorphic);

            GL20.glUniform3f(
                    GL20.glGetUniformLocation(
                            compositeProgram,
                            "Tint"
                    ),
                    red,
                    green,
                    blue
            );

            GL20.glUniform1i(
                    GL20.glGetUniformLocation(
                            compositeProgram,
                            "DebugMode"
                    ),
                    debugMode
            );

            GL42.glBindImageTexture(
                    0,
                    scene,
                    0,
                    false,
                    0,
                    org.lwjgl.opengl.GL15.GL_READ_WRITE,
                    GL30.GL_RGBA16F
            );

            dispatch(width, height);

            GL42.glMemoryBarrier(
                    GL42.GL_SHADER_IMAGE_ACCESS_BARRIER_BIT
                            | GL42.GL_TEXTURE_FETCH_BARRIER_BIT
                            | GL42.GL_FRAMEBUFFER_BARRIER_BIT
                            | GL42.GL_TEXTURE_UPDATE_BARRIER_BIT
            );

            composites++;
            lastState = "COMPOSITED";
    }
    private static DirectGlTextureView resolve(
            LumenRenderTarget target
    ) {
        if (target == null) {
            lastState = "NULL_TARGET";
            return null;
        }

        Object color = target.getColorTextureView();

        if (!(color instanceof DirectGlTextureView view)) {
            lastState = "NOT_DIRECT_GL";
            return null;
        }

        if (view.isClosed()
                || view.glHandle() <= 0
                || view.glFboMipLevel() != 0
                || view.glTexture().glTarget()
                != GL11.GL_TEXTURE_2D) {
            lastState = "UNSUPPORTED_VIEW";
            return null;
        }

        return view;
    }

    private static boolean validScene(
            int texture,
            int w,
            int h
    ) {
        if (texture <= 0 || w < 2 || h < 2) {
            lastState = "INVALID_SIZE";
            return false;
        }

        GL13.glActiveTexture(GL13.GL_TEXTURE0);

        GL11.glBindTexture(
                GL11.GL_TEXTURE_2D,
                texture
        );

        int format = GL11.glGetTexLevelParameteri(
                GL11.GL_TEXTURE_2D,
                0,
                GL11.GL_TEXTURE_INTERNAL_FORMAT
        );

        int actualWidth = GL11.glGetTexLevelParameteri(
                GL11.GL_TEXTURE_2D,
                0,
                GL11.GL_TEXTURE_WIDTH
        );

        int actualHeight = GL11.glGetTexLevelParameteri(
                GL11.GL_TEXTURE_2D,
                0,
                GL11.GL_TEXTURE_HEIGHT
        );

        if (actualWidth != w || actualHeight != h) {
            lastState = "TEXTURE_SIZE_MISMATCH";
            return false;
        }

        if (format != GL30.GL_RGBA16F) {
            unsupported++;

            lastState = "FORMAT_0x"
                    + Integer.toHexString(format);

            return false;
        }

        return true;
    }

    private static void ensurePrograms() throws IOException {
        if (extractProgram == 0) {
            extractProgram = program("extract.comp");
        }

        if (downsampleProgram == 0) {
            downsampleProgram = program("downsample.comp");
        }

        if (blurProgram == 0) {
            blurProgram = program("blur.comp");
        }

        if (compositeProgram == 0) {
            compositeProgram = program("composite.comp");
        }

        if (sampler == 0) {
            sampler = GL33.glGenSamplers();

            GL33.glSamplerParameteri(
                    sampler,
                    GL11.GL_TEXTURE_MIN_FILTER,
                    GL11.GL_LINEAR
            );

            GL33.glSamplerParameteri(
                    sampler,
                    GL11.GL_TEXTURE_MAG_FILTER,
                    GL11.GL_LINEAR
            );

            GL33.glSamplerParameteri(
                    sampler,
                    GL11.GL_TEXTURE_WRAP_S,
                    GL12.GL_CLAMP_TO_EDGE
            );

            GL33.glSamplerParameteri(
                    sampler,
                    GL11.GL_TEXTURE_WRAP_T,
                    GL12.GL_CLAMP_TO_EDGE
            );
        }
    }

    private static int program(String filename)
            throws IOException {
        ResourceLocation id = new ResourceLocation(
                "genshinerc",
                "shaders/gerc_niagara_bloom/" + filename
        );

        String source;

        try (InputStream stream =
                     Minecraft.getInstance()
                             .getResourceManager()
                             .getResourceOrThrow(id)
                             .open()) {
            source = new String(
                    stream.readAllBytes(),
                    StandardCharsets.UTF_8
            );
        }

        int shader = GL20.glCreateShader(
                GL43.GL_COMPUTE_SHADER
        );

        int program = 0;

        try {
            GL20.glShaderSource(shader, source);
            GL20.glCompileShader(shader);

            if (GL20.glGetShaderi(
                    shader,
                    GL20.GL_COMPILE_STATUS
            ) == GL11.GL_FALSE) {
                throw new IllegalStateException(
                        filename + ": "
                                + GL20.glGetShaderInfoLog(shader)
                );
            }

            program = GL20.glCreateProgram();

            GL20.glAttachShader(program, shader);

            GL20.glLinkProgram(program);

            if (GL20.glGetProgrami(
                    program,
                    GL20.GL_LINK_STATUS
            ) == GL11.GL_FALSE) {
                throw new IllegalStateException(
                        filename + ": "
                                + GL20.glGetProgramInfoLog(program)
                );
            }

            return program;
        } catch (RuntimeException error) {
            if (program != 0) {
                GL20.glDeleteProgram(program);
            }

            throw error;
        } finally {
            GL20.glDeleteShader(shader);
        }
    }

    private static void ensureTextures(
            int w,
            int h,
            boolean bloomRequired
    ) {
        boolean rebuild = width != w
                || height != h
                || beforeTexture == 0;

        if (rebuild) {
            releaseTextures();

            beforeTexture = createTexture(w, h);
            width = w;
            height = h;

            rebuilds++;
        }

        if (!bloomRequired) {
            if (rebuild) {
                LOGGER.info(
                        "[GERC-HDR] Allocated {}x{} capture target",
                        width,
                        height
                );
            }

            return;
        }

        boolean complete = true;

        for (int i = 0; i < LEVELS; i++) {
            if (BLOOM[i] == 0 || TEMP[i] == 0) {
                complete = false;
                break;
            }
        }

        if (complete) {
            return;
        }

        releaseBloomPyramid();

        int currentWidth = w;
        int currentHeight = h;

        try {
            for (int i = 0; i < LEVELS; i++) {
                currentWidth = Math.max(
                        1,
                        (currentWidth + 1) / 2
                );

                currentHeight = Math.max(
                        1,
                        (currentHeight + 1) / 2
                );

                WIDTHS[i] = currentWidth;
                HEIGHTS[i] = currentHeight;

                BLOOM[i] = createTexture(
                        currentWidth,
                        currentHeight
                );

                TEMP[i] = createTexture(
                        currentWidth,
                        currentHeight
                );
            }
        } catch (RuntimeException | LinkageError error) {
            releaseBloomPyramid();
            throw error;
        }

        LOGGER.info(
                "[GERC-Bloom] Allocated {}x{} HDR pyramid, levels={}",
                width,
                height,
                LEVELS
        );
    }

    private static void releaseBloomPyramid() {
        for (int i = 0; i < LEVELS; i++) {
            if (BLOOM[i] != 0) {
                GL11.glDeleteTextures(BLOOM[i]);
                BLOOM[i] = 0;
            }

            if (TEMP[i] != 0) {
                GL11.glDeleteTextures(TEMP[i]);
                TEMP[i] = 0;
            }

            WIDTHS[i] = 0;
            HEIGHTS[i] = 0;
        }
    }
    private static int createTexture(int w, int h) {
        int texture = GL11.glGenTextures();

        GL13.glActiveTexture(GL13.GL_TEXTURE0);

        GL11.glBindTexture(
                GL11.GL_TEXTURE_2D,
                texture
        );

        GL42.glTexStorage2D(
                GL11.GL_TEXTURE_2D,
                1,
                GL30.GL_RGBA16F,
                w,
                h
        );

        GL11.glTexParameteri(
                GL11.GL_TEXTURE_2D,
                GL11.GL_TEXTURE_MIN_FILTER,
                GL11.GL_LINEAR
        );

        GL11.glTexParameteri(
                GL11.GL_TEXTURE_2D,
                GL11.GL_TEXTURE_MAG_FILTER,
                GL11.GL_LINEAR
        );

        GL11.glTexParameteri(
                GL11.GL_TEXTURE_2D,
                GL11.GL_TEXTURE_WRAP_S,
                GL12.GL_CLAMP_TO_EDGE
        );

        GL11.glTexParameteri(
                GL11.GL_TEXTURE_2D,
                GL11.GL_TEXTURE_WRAP_T,
                GL12.GL_CLAMP_TO_EDGE
        );

        return texture;
    }

    private static void bindTexture(int unit, int texture) {
        GL13.glActiveTexture(
                GL13.GL_TEXTURE0 + unit
        );

        GL11.glBindTexture(
                GL11.GL_TEXTURE_2D,
                texture
        );

        GL33.glBindSampler(unit, sampler);
    }

    private static void bindOutput(int texture) {
        GL42.glBindImageTexture(
                0,
                texture,
                0,
                false,
                0,
                org.lwjgl.opengl.GL15.GL_WRITE_ONLY,
                GL30.GL_RGBA16F
        );
    }

    private static void uniform(
            int program,
            String name,
            float value
    ) {
        GL20.glUniform1f(
                GL20.glGetUniformLocation(program, name),
                value
        );
    }

    private static void dispatch(int w, int h) {
        GL43.glDispatchCompute(
                (w + 7) / 8,
                (h + 7) / 8,
                1
        );

        GL42.glMemoryBarrier(
                GL42.GL_SHADER_IMAGE_ACCESS_BARRIER_BIT
                        | GL42.GL_TEXTURE_FETCH_BARRIER_BIT
        );

        dispatches++;
    }

    private static void releaseTextures() {
        if (beforeTexture != 0) {
            GL11.glDeleteTextures(beforeTexture);
            beforeTexture = 0;
        }

        releaseBloomPyramid();

        width = 0;
        height = 0;
    }
    public static void release() {
        if (!RenderSystem.isOnRenderThread()) {
            RenderSystem.recordRenderCall(
                    GercNiagaraBloom::release
            );

            return;
        }

        GercNiagaraStyle.release();

        releaseLayerComposite();

        releaseWaterReflection();

        com.dsp2.genshinerc.client.render.vfx.lumenfx.post.gpu.GercNiagaraTailProfiles.clear();


        com.dsp2.genshinerc.client.render.vfx.lumenfx.post.gpu.GercNiagaraLayerPool.release();

        com.dsp2.genshinerc.client.render.vfx.lumenfx.post.gpu.GercNiagaraRenderReceipts.clear();

        GercNiagaraScenePolicy.reset();


        releaseTextures();

        if (extractProgram != 0) {
            GL20.glDeleteProgram(extractProgram);
            extractProgram = 0;
        }

        if (downsampleProgram != 0) {
            GL20.glDeleteProgram(downsampleProgram);
            downsampleProgram = 0;
        }

        if (blurProgram != 0) {
            GL20.glDeleteProgram(blurProgram);
            blurProgram = 0;
        }

        if (compositeProgram != 0) {
            GL20.glDeleteProgram(compositeProgram);
            compositeProgram = 0;
        }

        if (sampler != 0) {
            GL33.glDeleteSamplers(sampler);
            sampler = 0;
        }

        cancelCapture();
        failed = false;
        lastActiveTime = 0L;
        lastState = "RELEASED";
    }

    private static void fail(
            String operation,
            Throwable error
    ) {
        failed = true;
        captured = false;
        failures++;

        lastState = "FAILED_" + operation;

        LOGGER.error(
                "[GERC-Bloom] {} failed",
                operation,
                error
        );
    }

    public static void setEnabled(boolean value) {
        enabled = value;
        cancelCapture();
        failed = false;

        if (!value) {
            debugMode = 0;
            lastState = "DISABLED";
        } else {
            lastState = "ENABLED";
        }
    }

    public static boolean enabled() {
        return enabled;
    }

    public static void debug(int mode) {
        debugMode = Mth.clamp(mode, 0, 3);
    }

    public static void set(String key, float value) {
        if (!Float.isFinite(value)) {
            return;
        }

        switch (key) {
            case "intensity" ->
                    intensity = Mth.clamp(value, 0.0F, 8.0F);

            case "threshold" ->
                    threshold = Mth.clamp(value, 0.0F, 5.0F);

            case "knee" ->
                    knee = Mth.clamp(value, 0.01F, 1.0F);

            case "radius" ->
                    radius = Mth.clamp(value, 0.2F, 4.0F);

            case "scatter" ->
                    scatter = Mth.clamp(value, 0.0F, 4.0F);

            case "saturation" ->
                    saturation = Mth.clamp(value, 0.0F, 3.0F);

            case "limit" ->
                    highlightLimit = Mth.clamp(value, 0.1F, 64.0F);

            case "anamorphic" ->
                    anamorphic = Mth.clamp(value, 0.0F, 4.0F);

            case "red" ->
                    red = Mth.clamp(value, 0.0F, 4.0F);

            case "green" ->
                    green = Mth.clamp(value, 0.0F, 4.0F);

            case "blue" ->
                    blue = Mth.clamp(value, 0.0F, 4.0F);
        }
    }

    public static void reset() {
        intensity = 1.20F;
        threshold = 0.48F;
        knee = 0.55F;
        radius = 1.15F;
        scatter = 0.85F;
        saturation = 1.10F;
        highlightLimit = 6.0F;
        anamorphic = 0.0F;

        red = 1.0F;
        green = 1.0F;
        blue = 1.0F;

        debugMode = 0;
    }

    public static String status() {
        return "enabled=" + enabled
                + " state=" + lastState
                + " size=" + width + "x" + height
                + " begins=" + beginCalls
                + " captures=" + captures
                + " isolated=" + isolatedCaptures
                + " composites=" + composites
                + " dispatches=" + dispatches
                + " rebuilds=" + rebuilds
                + " unsupported=" + unsupported
                + " failures=" + failures
                + " waterReflection=" + waterReflectionPasses;
    }

    public static String parameters() {
        return "intensity=" + intensity
                + " threshold=" + threshold
                + " knee=" + knee
                + " radius=" + radius
                + " scatter=" + scatter
                + " saturation=" + saturation
                + " limit=" + highlightLimit
                + " anamorphic=" + anamorphic
                + " tint=" + red + "," + green + "," + blue
                + " debug=" + debugMode;
    }

    private static final class State implements AutoCloseable {

        private final int program;
        private final int activeTexture;

        private final int[] textures = new int[4];
        private final int[] samplers = new int[4];

        private final int image;
        private final int level;
        private final boolean layered;
        private final int layer;
        private final int access;
        private final int format;

        private State() {
            program = GL11.glGetInteger(
                    GL20.GL_CURRENT_PROGRAM
            );

            activeTexture = GL11.glGetInteger(
                    GL13.GL_ACTIVE_TEXTURE
            );

            for (int i = 0; i < 4; i++) {
                GL13.glActiveTexture(
                        GL13.GL_TEXTURE0 + i
                );

                textures[i] = GL11.glGetInteger(
                        GL11.GL_TEXTURE_BINDING_2D
                );

                samplers[i] = GL30.glGetIntegeri(
                        GL33.GL_SAMPLER_BINDING,
                        i
                );
            }

            image = GL30.glGetIntegeri(
                    GL42.GL_IMAGE_BINDING_NAME,
                    0
            );

            level = GL30.glGetIntegeri(
                    GL42.GL_IMAGE_BINDING_LEVEL,
                    0
            );

            layered = GL30.glGetIntegeri(
                    GL42.GL_IMAGE_BINDING_LAYERED,
                    0
            ) != 0;

            layer = GL30.glGetIntegeri(
                    GL42.GL_IMAGE_BINDING_LAYER,
                    0
            );

            access = GL30.glGetIntegeri(
                    GL42.GL_IMAGE_BINDING_ACCESS,
                    0
            );

            format = GL30.glGetIntegeri(
                    GL42.GL_IMAGE_BINDING_FORMAT,
                    0
            );

            GL13.glActiveTexture(activeTexture);
        }

        @Override
        public void close() {
            GL42.glBindImageTexture(
                    0,
                    image,
                    image == 0 ? 0 : level,
                    image != 0 && layered,
                    image == 0 ? 0 : layer,
                    image == 0
                            ? org.lwjgl.opengl.GL15.GL_READ_ONLY
                            : access,
                    image == 0
                            ? GL30.GL_RGBA16F
                            : format
            );

            for (int i = 0; i < 4; i++) {
                GL13.glActiveTexture(
                        GL13.GL_TEXTURE0 + i
                );

                GL11.glBindTexture(
                        GL11.GL_TEXTURE_2D,
                        textures[i]
                );

                GL33.glBindSampler(
                        i,
                        samplers[i]
                );
            }

            GL13.glActiveTexture(activeTexture);

            GL20.glUseProgram(program);
        }
    }

    public static boolean compositeExternalDelta(
            int delta,
            int main,
            int w,
            int h,
            int extract,
            int display,
            int mode,
            float glowStrength,
            float warmHighlight,
            float whiteHighlight,
            float spread,
            float deltaThreshold
    ) throws IOException {
        if (!RenderSystem.isOnRenderThread()
                || captured
                || failed
                || delta <= 0
                || main <= 0
                || delta == main
                || w < 2
                || h < 2
                || extract <= 0
                || display <= 0) {
            return false;
        }

        if (!GL11.glIsTexture(delta)
                || !GL11.glIsTexture(main)) {
            return false;
        }

        boolean runGlow =
                enabled
                        && mode != 4
                        && glowStrength > 0.0001f
                        && intensity > 0.0001f;

        try (State ignored = new State()) {
            ensurePrograms();

            if (runGlow) {
                if (width != w
                        || height != h
                        || beforeTexture == 0) {
                    return false;
                }

                for (int i = 0; i < LEVELS; i++) {
                    if (BLOOM[i] <= 0
                            || TEMP[i] <= 0
                            || BLOOM[i] == delta
                            || BLOOM[i] == main
                            || TEMP[i] == delta
                            || TEMP[i] == main) {
                        return false;
                    }
                }

                GL42.glMemoryBarrier(
                        GL42.GL_TEXTURE_FETCH_BARRIER_BIT
                                | GL42.GL_SHADER_IMAGE_ACCESS_BARRIER_BIT
                                | GL42.GL_FRAMEBUFFER_BARRIER_BIT
                                | GL42.GL_TEXTURE_UPDATE_BARRIER_BIT
                );

                GL20.glUseProgram(extract);

                bindTexture(
                        0,
                        delta
                );

                uniform(
                        extract,
                        "Threshold",
                        deltaThreshold
                );

                uniform(
                        extract,
                        "SoftKnee",
                        knee
                );

                uniform(
                        extract,
                        "HighlightLimit",
                        highlightLimit
                );

                uniform(
                        extract,
                        "Warmth",
                        warmHighlight
                );

                bindOutput(
                        BLOOM[0]
                );

                dispatch(
                        WIDTHS[0],
                        HEIGHTS[0]
                );

                for (int i = 1; i < LEVELS; i++) {
                    GL20.glUseProgram(
                            downsampleProgram
                    );

                    bindTexture(
                            0,
                            BLOOM[i - 1]
                    );

                    bindOutput(
                            BLOOM[i]
                    );

                    dispatch(
                            WIDTHS[i],
                            HEIGHTS[i]
                    );
                }

                GL20.glUseProgram(
                        blurProgram
                );

                int direction =
                        GL20.glGetUniformLocation(
                                blurProgram,
                                "Direction"
                        );

                for (int i = 0; i < LEVELS; i++) {
                    uniform(
                            blurProgram,
                            "Radius",
                            radius
                                    * spread
                                    * (1.0f + i * 0.08f)
                    );

                    GL20.glUniform2f(
                            direction,
                            1.0f,
                            0.0f
                    );

                    bindTexture(
                            0,
                            BLOOM[i]
                    );

                    bindOutput(
                            TEMP[i]
                    );

                    dispatch(
                            WIDTHS[i],
                            HEIGHTS[i]
                    );

                    GL20.glUniform2f(
                            direction,
                            0.0f,
                            1.0f
                    );

                    bindTexture(
                            0,
                            TEMP[i]
                    );

                    bindOutput(
                            BLOOM[i]
                    );

                    dispatch(
                            WIDTHS[i],
                            HEIGHTS[i]
                    );
                }
            }

            GL20.glUseProgram(
                    display
            );

            if (runGlow) {
                for (int i = 0; i < LEVELS; i++) {
                    bindTexture(
                            i,
                            BLOOM[i]
                    );
                }
            } else {
                for (int i = 0; i < LEVELS; i++) {
                    bindTexture(
                            i,
                            delta
                    );
                }
            }

            uniform(
                    display,
                    "GlowStrength",
                    runGlow
                            ? glowStrength * intensity
                            : 0.0f
            );

            uniform(
                    display,
                    "Warmth",
                    warmHighlight
            );

            uniform(
                    display,
                    "WhiteCore",
                    whiteHighlight
            );

            uniform(
                    display,
                    "Scatter",
                    scatter
            );

            GL20.glUniform1i(
                    GL20.glGetUniformLocation(
                            display,
                            "DisplayMode"
                    ),
                    mode
            );

            GL20.glUniform3f(
                    GL20.glGetUniformLocation(
                            display,
                            "BloomTint"
                    ),
                    red,
                    green,
                    blue
            );

            int oldImage =
                    GL30.glGetIntegeri(
                            GL42.GL_IMAGE_BINDING_NAME,
                            1
                    );

            int oldLevel =
                    GL30.glGetIntegeri(
                            GL42.GL_IMAGE_BINDING_LEVEL,
                            1
                    );

            boolean oldLayered =
                    GL30.glGetIntegeri(
                            GL42.GL_IMAGE_BINDING_LAYERED,
                            1
                    ) != 0;

            int oldLayer =
                    GL30.glGetIntegeri(
                            GL42.GL_IMAGE_BINDING_LAYER,
                            1
                    );

            int oldAccess =
                    GL30.glGetIntegeri(
                            GL42.GL_IMAGE_BINDING_ACCESS,
                            1
                    );

            int oldFormat =
                    GL30.glGetIntegeri(
                            GL42.GL_IMAGE_BINDING_FORMAT,
                            1
                    );

            try {
                GL42.glBindImageTexture(
                        0,
                        delta,
                        0,
                        false,
                        0,
                        org.lwjgl.opengl.GL15.GL_READ_ONLY,
                        GL30.GL_RGBA16F
                );

                GL42.glBindImageTexture(
                        1,
                        main,
                        0,
                        false,
                        0,
                        org.lwjgl.opengl.GL15.GL_READ_WRITE,
                        GL11.GL_RGBA8
                );

                dispatch(
                        w,
                        h
                );

                GL42.glMemoryBarrier(
                        GL42.GL_FRAMEBUFFER_BARRIER_BIT
                                | GL42.GL_SHADER_IMAGE_ACCESS_BARRIER_BIT
                                | GL42.GL_TEXTURE_FETCH_BARRIER_BIT
                                | GL42.GL_TEXTURE_UPDATE_BARRIER_BIT
                );
            } finally {
                GL42.glBindImageTexture(
                        1,
                        oldImage,
                        oldImage == 0 ? 0 : oldLevel,
                        oldImage != 0 && oldLayered,
                        oldImage == 0 ? 0 : oldLayer,
                        oldImage == 0
                                ? org.lwjgl.opengl.GL15.GL_READ_ONLY
                                : oldAccess,
                        oldImage == 0
                                ? GL30.GL_RGBA16F
                                : oldFormat
                );
            }

            return true;
        }
    }
}
