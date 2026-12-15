package com.dsp2.genshinerc.client.render.vfx.lumenfx.post.gpu;

import com.dsp2.genshinerc.client.render.vfx.lumenfx.post.GercNiagaraScenePolicy;
import com.kltyton.lumenfx.effect.render.TranslucencyPass;
import com.kltyton.lumenfx.gpu.gl.DirectGlTextureView;
import com.kltyton.lumenfx.gpu.texture.LumenRenderTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.logging.LogUtils;
import net.minecraft.client.Minecraft;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterClientCommandsEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.lwjgl.opengl.GL;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;
import org.lwjgl.opengl.GL15;
import org.lwjgl.opengl.GL21;
import org.lwjgl.opengl.GL30;
import org.lwjgl.opengl.GL42;
import org.lwjgl.opengl.GL45;
import org.lwjgl.system.MemoryUtil;
import org.slf4j.Logger;

import java.nio.FloatBuffer;
import java.util.Locale;

@Mod.EventBusSubscriber(
        modid = "genshinerc",
        value = Dist.CLIENT,
        bus = Mod.EventBusSubscriber.Bus.FORGE
)
public final class GercNiagaraPixelProbe {

    private static final Logger LOGGER =
            LogUtils.getLogger();

    private static final int MAX_PIXELS =
            16777216;

    private static final long TIMEOUT =
            15000000000L;

    private static int state;
    private static long sequence;
    private static long frame;
    private static long started;

    private static int anchorX;
    private static int anchorY;
    private static int anchorWidth;
    private static int anchorHeight;

    private static int layerId;
    private static int targetId;

    private static Object level;

    private static String last =
            "IDLE";

    private static FloatBuffer buffer;

    private GercNiagaraPixelProbe() {
    }

    @SubscribeEvent
    public static void register(
            RegisterClientCommandsEvent event
    ) {
        event.getDispatcher().register(
                Commands.literal("gercpixel")
                        .executes(context -> arm())
                        .then(
                                Commands.literal("status")
                                        .executes(context -> {
                                            message(
                                                    "state=" + state
                                                            + " result=" + last
                                            );

                                            return 1;
                                        })
                        )
                        .then(
                                Commands.literal("cancel")
                                        .executes(context -> {
                                            finish("CANCELLED");

                                            return 1;
                                        })
                        )
        );
    }

    private static int arm() {
        Minecraft mc = Minecraft.getInstance();

        if (mc.level == null || mc.player == null) {
            message("NO_WORLD");

            return 0;
        }

        if (!RenderSystem.isOnRenderThread()
                || !GL.getCapabilities().OpenGL45) {
            message("OPENGL_45_REQUIRED");

            return 0;
        }

        if (state != 0) {
            message("PROBE_ALREADY_ACTIVE");

            return 0;
        }

        sequence++;
        frame = Long.MIN_VALUE;
        started = System.nanoTime();

        anchorX = -1;
        anchorY = -1;
        anchorWidth = 0;
        anchorHeight = 0;

        layerId = 0;
        targetId = 0;

        level = mc.level;
        state = 1;
        last = "ARMED";

        LOGGER.info(
                "[GERC-Pixel] BEGIN id={} scene={} groups={} external={}",
                sequence,
                GercNiagaraScenePolicy.status(),
                GercNiagaraGroupRouter.status(),
                GercNiagaraScenePolicy.particleLayerStatus()
        );

        message("ARMED #" + sequence);

        return 1;
    }

    @SubscribeEvent
    public static void tick(
            TickEvent.ClientTickEvent event
    ) {
        if (event.phase != TickEvent.Phase.END
                || state == 0) {
            return;
        }

        Minecraft mc = Minecraft.getInstance();

        if (mc.level == null
                || mc.level != level
                || mc.player == null) {
            finish("WORLD_CHANGED");

            return;
        }

        if (System.nanoTime() - started > TIMEOUT) {
            finish("TIMEOUT_STAGE_" + state);
        }
    }

    public static void beforeBloom(
            LumenRenderTarget layer,
            LumenRenderTarget original,
            long frameSequence,
            TranslucencyPass stage
    ) {
        if (state != 1) {
            return;
        }

        if (!RenderSystem.isOnRenderThread()) {
            return;
        }

        if (stage != TranslucencyPass.AFTER_DOF) {
            return;
        }

        if (Minecraft.getInstance().level != level) {
            finish("WORLD_CHANGED");

            return;
        }

        try {
            frame = frameSequence;

            layerId = handle(layer);
            targetId = handle(original);

            LOGGER.info(
                    "[GERC-Pixel] TARGET id={} frame={} stage={} layer={} original={} scene={}",
                    sequence,
                    frame,
                    stage,
                    layerId,
                    targetId,
                    GercNiagaraScenePolicy.status()
            );

            if (layerId <= 0
                    || targetId <= 0
                    || layerId == targetId) {
                finish("INVALID_TARGETS");

                return;
            }

            sample(
                    "P1_RAW",
                    layer,
                    true
            );

            sample(
                    "P0_TARGET_BEFORE",
                    original,
                    false
            );

            state = 2;
        } catch (RuntimeException | LinkageError error) {
            fail("P1_RAW", error);
        }
    }

    public static void afterBloom(
            LumenRenderTarget layer,
            long frameSequence
    ) {
        GercNiagaraLateColor.capture(
                layer,
                frameSequence
        );

        if (state != 2
                || frameSequence != frame) {
            return;
        }

        try {
            if (handle(layer) != layerId) {
                finish("LAYER_CHANGED");

                return;
            }

            sample(
                    "P2_BLOOM",
                    layer,
                    false
            );

            state = 3;
        } catch (RuntimeException | LinkageError error) {
            fail("P2_BLOOM", error);
        }
    }

    public static void afterTransmission(
            LumenRenderTarget target,
            long frameSequence
    ) {
        if (state != 3
                || frameSequence != frame) {
            return;
        }

        try {
            if (handle(target) != targetId) {
                finish("TARGET_CHANGED");

                return;
            }

            sample(
                    "P3_TRANSMISSION",
                    target,
                    false
            );

            state = 4;
        } catch (RuntimeException | LinkageError error) {
            fail("P3_TRANSMISSION", error);
        }
    }

    public static void beforeEncode(
            LumenRenderTarget scene,
            long frameSequence
    ) {
        if (state != 4) {
            return;
        }

        if (frameSequence != frame) {
            if (frameSequence > frame) {
                finish("ENCODE_FRAME_MISMATCH");
            }

            return;
        }

        try {
            sample(
                    "P4_ENCODE_INPUT",
                    scene,
                    false
            );

            Minecraft mc = Minecraft.getInstance();

            var main = mc.getMainRenderTarget();

            LOGGER.info(
                    "[GERC-Pixel] MAIN id={} frame={} framebuffer={} color={} depth={} width={} height={} boundDraw={} boundRead={}",
                    sequence,
                    frame,
                    main.frameBufferId,
                    main.getColorTextureId(),
                    main.getDepthTextureId(),
                    main.width,
                    main.height,
                    GL11.glGetInteger(
                            GL30.GL_DRAW_FRAMEBUFFER_BINDING
                    ),
                    GL11.glGetInteger(
                            GL30.GL_READ_FRAMEBUFFER_BINDING
                    )
            );

            state = 5;

            LOGGER.info(
                    "[GERC-Pixel] P4_READY id={} frame={} anchor=({}, {})",
                    sequence,
                    frame,
                    anchorX,
                    anchorY
            );
        } catch (RuntimeException | LinkageError error) {
            fail("P4_ENCODE_INPUT", error);
        }
    }

    private static int handle(
            LumenRenderTarget target
    ) {
        if (target == null) {
            return 0;
        }

        if (!(target.getColorTextureView()
                instanceof DirectGlTextureView view)) {
            return 0;
        }

        if (view.isClosed()) {
            return 0;
        }

        return view.glHandle();
    }

    private static void sample(
            String name,
            LumenRenderTarget target,
            boolean anchor
    ) {
        if (target == null
                || !(target.getColorTextureView()
                instanceof DirectGlTextureView view)
                || view.isClosed()) {
            throw new IllegalStateException(
                    "INVALID_TEXTURE_VIEW"
            );
        }

        int texture = view.glHandle();

        if (texture <= 0
                || !GL11.glIsTexture(texture)) {
            throw new IllegalStateException(
                    "INVALID_TEXTURE_HANDLE"
            );
        }

        if (view.glTexture().glTarget()
                != GL11.GL_TEXTURE_2D
                || view.baseMipLevel() != 0
                || view.glFboMipLevel() != 0) {
            throw new IllegalStateException(
                    "UNSUPPORTED_TEXTURE_TARGET"
            );
        }

        sampleTexture(
                name,
                texture,
                anchor
        );
    }

    private static void sampleTexture(
            String name,
            int texture,
            boolean anchor
    ) {
        if (texture <= 0
                || !GL11.glIsTexture(texture)) {
            throw new IllegalStateException(
                    "INVALID_RAW_TEXTURE"
            );
        }

        int width = GL45.glGetTextureLevelParameteri(
                texture,
                0,
                GL11.GL_TEXTURE_WIDTH
        );

        int height = GL45.glGetTextureLevelParameteri(
                texture,
                0,
                GL11.GL_TEXTURE_HEIGHT
        );

        int format = GL45.glGetTextureLevelParameteri(
                texture,
                0,
                GL11.GL_TEXTURE_INTERNAL_FORMAT
        );

        long pixels = (long) width * height;

        if (width <= 0
                || height <= 0
                || pixels > MAX_PIXELS) {
            throw new IllegalStateException(
                    "UNSUPPORTED_TEXTURE_SIZE_"
                            + width + "x" + height
            );
        }

        int floats = Math.toIntExact(pixels * 4L);

        ensureBuffer(floats);

        buffer.clear();
        buffer.limit(floats);

        int oldPackBuffer = GL11.glGetInteger(
                GL21.GL_PIXEL_PACK_BUFFER_BINDING
        );

        int oldAlignment = GL11.glGetInteger(
                GL11.GL_PACK_ALIGNMENT
        );

        int oldRowLength = GL11.glGetInteger(
                GL11.GL_PACK_ROW_LENGTH
        );

        int oldSkipRows = GL11.glGetInteger(
                GL11.GL_PACK_SKIP_ROWS
        );

        int oldSkipPixels = GL11.glGetInteger(
                GL11.GL_PACK_SKIP_PIXELS
        );

        int oldImageHeight = GL11.glGetInteger(
                GL12.GL_PACK_IMAGE_HEIGHT
        );

        int oldSkipImages = GL11.glGetInteger(
                GL12.GL_PACK_SKIP_IMAGES
        );

        int oldSwapBytes = GL11.glGetInteger(
                GL11.GL_PACK_SWAP_BYTES
        );

        try {
            GL15.glBindBuffer(
                    GL21.GL_PIXEL_PACK_BUFFER,
                    0
            );

            GL11.glPixelStorei(
                    GL11.GL_PACK_ALIGNMENT,
                    4
            );

            GL11.glPixelStorei(
                    GL11.GL_PACK_ROW_LENGTH,
                    0
            );

            GL11.glPixelStorei(
                    GL11.GL_PACK_SKIP_ROWS,
                    0
            );

            GL11.glPixelStorei(
                    GL11.GL_PACK_SKIP_PIXELS,
                    0
            );

            GL11.glPixelStorei(
                    GL12.GL_PACK_IMAGE_HEIGHT,
                    0
            );

            GL11.glPixelStorei(
                    GL12.GL_PACK_SKIP_IMAGES,
                    0
            );

            GL11.glPixelStorei(
                    GL11.GL_PACK_SWAP_BYTES,
                    GL11.GL_FALSE
            );

            GL42.glMemoryBarrier(
                    GL42.GL_TEXTURE_UPDATE_BARRIER_BIT
                            | GL42.GL_FRAMEBUFFER_BARRIER_BIT
                            | GL42.GL_SHADER_IMAGE_ACCESS_BARRIER_BIT
                            | GL42.GL_TEXTURE_FETCH_BARRIER_BIT
            );

            GL45.glGetTextureImage(
                    texture,
                    0,
                    GL11.GL_RGBA,
                    GL11.GL_FLOAT,
                    buffer
            );
        } finally {
            GL11.glPixelStorei(
                    GL11.GL_PACK_ALIGNMENT,
                    oldAlignment
            );

            GL11.glPixelStorei(
                    GL11.GL_PACK_ROW_LENGTH,
                    oldRowLength
            );

            GL11.glPixelStorei(
                    GL11.GL_PACK_SKIP_ROWS,
                    oldSkipRows
            );

            GL11.glPixelStorei(
                    GL11.GL_PACK_SKIP_PIXELS,
                    oldSkipPixels
            );

            GL11.glPixelStorei(
                    GL12.GL_PACK_IMAGE_HEIGHT,
                    oldImageHeight
            );

            GL11.glPixelStorei(
                    GL12.GL_PACK_SKIP_IMAGES,
                    oldSkipImages
            );

            GL11.glPixelStorei(
                    GL11.GL_PACK_SWAP_BYTES,
                    oldSwapBytes
            );

            GL15.glBindBuffer(
                    GL21.GL_PIXEL_PACK_BUFFER,
                    oldPackBuffer
            );
        }

        int peakIndex = -1;

        float peak = -Float.MAX_VALUE;

        float maxR = -Float.MAX_VALUE;
        float maxG = -Float.MAX_VALUE;
        float maxB = -Float.MAX_VALUE;

        float minAlpha = Float.MAX_VALUE;
        float maxAlpha = -Float.MAX_VALUE;

        long nonzero = 0;
        long aboveThreshold = 0;
        long aboveOne = 0;
        long aboveFour = 0;
        long nonFinite = 0;
        long negative = 0;
        long coverage = 0;

        double energy = 0.0;

        for (int i = 0; i < floats; i += 4) {
            float r = buffer.get(i);
            float g = buffer.get(i + 1);
            float b = buffer.get(i + 2);
            float a = buffer.get(i + 3);

            if (!Float.isFinite(r)
                    || !Float.isFinite(g)
                    || !Float.isFinite(b)
                    || !Float.isFinite(a)) {
                nonFinite++;
                continue;
            }

            float value = Math.max(
                    r,
                    Math.max(g, b)
            );

            if (value > peak) {
                peak = value;
                peakIndex = i / 4;
            }

            maxR = Math.max(maxR, r);
            maxG = Math.max(maxG, g);
            maxB = Math.max(maxB, b);

            minAlpha = Math.min(minAlpha, a);
            maxAlpha = Math.max(maxAlpha, a);

            if (r < -0.0001f
                    || g < -0.0001f
                    || b < -0.0001f) {
                negative++;
            }

            if (a < 0.999f) {
                coverage++;
            }

            if (value > 0.0001f) {
                nonzero++;
            }

            if (value > 0.48f) {
                aboveThreshold++;
            }

            if (value > 1f) {
                aboveOne++;
            }

            if (value > 4f) {
                aboveFour++;
            }

            energy += Math.max(r, 0f)
                    + Math.max(g, 0f)
                    + Math.max(b, 0f);
        }

        if (peakIndex < 0) {
            throw new IllegalStateException(
                    "NO_FINITE_PIXELS"
            );
        }

        int peakX = peakIndex % width;
        int peakY = peakIndex / width;

        if (anchor) {
            anchorX = peakX;
            anchorY = peakY;
            anchorWidth = width;
            anchorHeight = height;
        }

        int x = Math.min(
                width - 1,
                Math.max(
                        0,
                        (int) (
                                (anchorX + 0.5)
                                        * width
                                        / Math.max(anchorWidth, 1)
                        )
                )
        );

        int y = Math.min(
                height - 1,
                Math.max(
                        0,
                        (int) (
                                (anchorY + 0.5)
                                        * height
                                        / Math.max(anchorHeight, 1)
                        )
                )
        );

        String detail = String.format(
                Locale.ROOT,
                "id=%d frame=%d stage=%s tex=%d format=0x%04X size=%dx%d peak=%.7f maxRGB=(%.7f,%.7f,%.7f) alpha=(%.7f,%.7f) peakXY=(%d,%d) peakRGBA=%s anchorXY=(%d,%d) anchorRGBA=%s flippedRGBA=%s nonzero=%d above048=%d above1=%d above4=%d coverage=%d negative=%d nonfinite=%d energy=%.7f drawFbo=%d readFbo=%d",
                sequence,
                frame,
                name,
                texture,
                format,
                width,
                height,
                peak,
                maxR,
                maxG,
                maxB,
                minAlpha,
                maxAlpha,
                peakX,
                peakY,
                rgba(
                        width,
                        peakX,
                        peakY
                ),
                x,
                y,
                rgba(
                        width,
                        x,
                        y
                ),
                rgba(
                        width,
                        x,
                        height - y - 1
                ),
                nonzero,
                aboveThreshold,
                aboveOne,
                aboveFour,
                coverage,
                negative,
                nonFinite,
                energy,
                GL11.glGetInteger(
                        GL30.GL_DRAW_FRAMEBUFFER_BINDING
                ),
                GL11.glGetInteger(
                        GL30.GL_READ_FRAMEBUFFER_BINDING
                )
        );

        LOGGER.info(
                "[GERC-Pixel] {}",
                detail
        );
    }

    private static String rgba(
            int width,
            int x,
            int y
    ) {
        int i = (y * width + x) * 4;

        return String.format(
                Locale.ROOT,
                "(%.7f,%.7f,%.7f,%.7f)",
                buffer.get(i),
                buffer.get(i + 1),
                buffer.get(i + 2),
                buffer.get(i + 3)
        );
    }

    private static void ensureBuffer(
            int count
    ) {
        if (buffer != null
                && buffer.capacity() >= count) {
            return;
        }

        release();

        buffer = MemoryUtil.memAllocFloat(count);
    }

    private static void release() {
        if (buffer != null) {
            MemoryUtil.memFree(buffer);
            buffer = null;
        }
    }

    private static void fail(
            String where,
            Throwable error
    ) {
        LOGGER.error(
                "[GERC-Pixel] FAILURE id={} where={}",
                sequence,
                where,
                error
        );

        finish("FAILED_" + where);
    }

    private static void finish(
            String result
    ) {
        int previous = state;

        state = 0;
        last = result;

        release();

        level = null;

        LOGGER.info(
                "[GERC-Pixel] END id={} result={} previousStage={} frame={}",
                sequence,
                result,
                previous,
                frame
        );

        if (previous != 0) {
            message(
                    "#" + sequence + " " + result
            );
        }
    }

    private static void message(
            String text
    ) {
        Minecraft mc = Minecraft.getInstance();

        if (mc.player != null) {
            mc.player.displayClientMessage(
                    Component.literal(
                            "[GERC-Pixel] " + text
                    ),
                    false
            );
        }
    }

    public static void afterEncode(
            LumenRenderTarget scene,
            LumenRenderTarget destination,
            long frameSequence
    ) {
        if (state != 5
                || frameSequence != frame) {
            return;
        }

        try {
            int destinationId = handle(
                    destination
            );

            var mc = Minecraft.getInstance();

            var main = mc.getMainRenderTarget();

            int mainId = main.getColorTextureId();

            var metrics =
                    com.kltyton.lumenfx.client.render.hdr.HdrPostProcessCoordinator.metrics();

            LOGGER.info(
                    "[GERC-Pixel] ENCODE_BOUNDARY id={} frame={} input={} destination={} main={} same={} destinationClass={} nativeMode={} externalMode={} encodePasses={}",
                    sequence,
                    frame,
                    handle(scene),
                    destinationId,
                    mainId,
                    destinationId == mainId,
                    destination == null
                            ? "NULL"
                            : destination.getClass().getName(),
                    metrics.lastNativeEncodeMode(),
                    metrics.lastExternalTransferMode(),
                    metrics.gpuEncodePasses()
            );

            logState(
                    "AFTER_ENCODE"
            );

            if (destinationId > 0) {
                sample(
                        "P5_ENCODE_DESTINATION",
                        destination,
                        false
                );
            } else {
                LOGGER.warn(
                        "[GERC-Pixel] P5_UNAVAILABLE id={}",
                        sequence
                );
            }

            if (mainId > 0) {
                if (mainId != destinationId) {
                    sampleTexture(
                            "P6_MC_MAIN",
                            mainId,
                            false
                    );
                } else {
                    LOGGER.info(
                            "[GERC-Pixel] P6_MC_MAIN id={} alias=P5 texture={}",
                            sequence,
                            mainId
                    );
                }
            }

            state = 6;
        } catch (RuntimeException | LinkageError error) {
            fail(
                    "P5_P6_OUTPUT",
                    error
            );
        }
    }

    public static boolean guiSampleRequested() {
        return state == 6;
    }

    public static void beforeGui(
            int mainTexture
    ) {
        if (state != 6) {
            return;
        }

        try {
            if (Minecraft.getInstance().level != level) {
                finish(
                        "GUI_WORLD_CHANGED"
                );

                return;
            }

            long current =
                    com.kltyton.lumenfx.client.render.hdr.WorldHdrCapture.INSTANCE.renderFrameSequence();

            LOGGER.info(
                    "[GERC-Pixel] GUI_BOUNDARY id={} sampledFrame={} currentFrame={} sameFrame={} main={} late={}",
                    sequence,
                    frame,
                    current,
                    current == frame,
                    mainTexture,
                    GercNiagaraLateColor.status()
            );

            if (current != frame) {
                finish("GUI_FRAME_MISMATCH");

                return;
            }

            logState(
                    "GUI_PRE"
            );

            sampleTexture(
                    "P7_GUI_PRE",
                    mainTexture,
                    false
            );

            state = 7;
        } catch (RuntimeException | LinkageError error) {
            fail(
                    "P7_GUI_PRE",
                    error
            );
        }
    }

    public static void afterGui(
            int mainTexture,
            boolean written
    ) {
        if (state != 7) {
            return;
        }

        try {
            if (written) {
                sampleTexture(
                        "P8_LATE_OUTPUT",
                        mainTexture,
                        false
                );
            }

            LOGGER.info(
                    "[GERC-Pixel] LATE_BOUNDARY id={} written={} status={}",
                    sequence,
                    written,
                    GercNiagaraLateColor.status()
            );

            finish(
                    written
                            ? "COMPLETE_LATE"
                            : "COMPLETE_ORIGINAL"
            );
        } catch (RuntimeException | LinkageError error) {
            fail(
                    "P8_LATE_OUTPUT",
                    error
            );
        }
    }

    private static void logState(
            String stage
    ) {
        try (var stack =
                     org.lwjgl.system.MemoryStack.stackPush()) {
            var mask = stack.malloc(4);

            GL11.glGetBooleanv(
                    GL11.GL_COLOR_WRITEMASK,
                    mask
            );

            LOGGER.info(
                    "[GERC-Pixel] GL_STATE id={} stage={} draw={} read={} srgb={} blend={} depth={} mask={},{},{},{}",
                    sequence,
                    stage,
                    GL11.glGetInteger(
                            GL30.GL_DRAW_FRAMEBUFFER_BINDING
                    ),
                    GL11.glGetInteger(
                            GL30.GL_READ_FRAMEBUFFER_BINDING
                    ),
                    GL11.glIsEnabled(
                            GL30.GL_FRAMEBUFFER_SRGB
                    ),
                    GL11.glIsEnabled(
                            GL11.GL_BLEND
                    ),
                    GL11.glIsEnabled(
                            GL11.GL_DEPTH_TEST
                    ),
                    mask.get(0),
                    mask.get(1),
                    mask.get(2),
                    mask.get(3)
            );
        }
    }
}
