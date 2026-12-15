package com.dsp2.genshinerc.client.render.vfx.lumenfx.post.gpu;

import com.dsp2.genshinerc.client.render.vfx.lumenfx.post.GercNiagaraScenePolicy;
import com.kltyton.lumenfx.client.render.hdr.WorldHdrCapture;
import com.kltyton.lumenfx.gpu.gl.DirectGlTextureView;
import com.kltyton.lumenfx.gpu.texture.LumenRenderTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.logging.LogUtils;
import net.minecraft.client.Minecraft;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterClientCommandsEvent;
import net.minecraftforge.client.event.RenderGuiEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.lwjgl.opengl.GL;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL15;
import org.lwjgl.opengl.GL20;
import org.lwjgl.opengl.GL30;
import org.lwjgl.opengl.GL42;
import org.lwjgl.opengl.GL43;
import org.lwjgl.opengl.GL45;
import org.slf4j.Logger;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

@SuppressWarnings({"deprecation", "removal"})
@Mod.EventBusSubscriber(
        modid = "genshinerc",
        value = Dist.CLIENT,
        bus = Mod.EventBusSubscriber.Bus.FORGE
)
public final class GercNiagaraSceneDelta {

    private static final Logger LOGGER =
            LogUtils.getLogger();

    private static final ResourceLocation EXTRACT =
            new ResourceLocation(
                    "genshinerc",
                    "shaders/gerc_niagara_bloom/scene_delta_neutral.comp"
            );

    private static final ResourceLocation DISPLAY =
            new ResourceLocation(
                    "genshinerc",
                    "shaders/gerc_niagara_bloom/scene_delta_display.comp"
            );

    private static boolean enabled = true;
    private static boolean failed;

    private static int displayMode = 2;

    private static boolean firstExternalSetup = true;
    private static boolean firstDisplayPending = true;

    private static int width;
    private static int height;

    private static int deltaTexture;

    private static int extractProgram;
    private static int displayProgram;

    private static long serial;

    private static long baseSerial = Long.MIN_VALUE;
    private static long readySerial = Long.MIN_VALUE;
    private static long shownSerial = Long.MIN_VALUE;

    private static long baseFrame = Long.MIN_VALUE;
    private static long readyFrame = Long.MIN_VALUE;

    private static long begins;
    private static long extracts;
    private static long displays;

    private static long rejected;
    private static long failures;

    private static int baseTextureId;
    private static int finalTextureId;
    private static int outputTextureId;

    private static Object level;

    private static String last = "AUTO_ARMED";

    private static String lastReject = "NONE";

    private GercNiagaraSceneDelta() {
    }

    @SubscribeEvent
    public static void register(
            RegisterClientCommandsEvent event
    ) {
        event.getDispatcher().register(
                Commands.literal("gercdelta")
                        .executes(context -> report())
                        .then(
                                Commands.literal("status")
                                        .executes(context -> report())
                        )
                        .then(
                                Commands.literal("on")
                                        .executes(context -> setEnabled(true))
                        )
                        .then(
                                Commands.literal("off")
                                        .executes(context -> setEnabled(false))
                        )
                        .then(
                                Commands.literal("reload")
                                        .executes(context -> reload())
                        )
                        .then(
                                Commands.literal("mode")
                                        .then(
                                                Commands.literal("color")
                                                        .executes(context ->
                                                                setMode(0)
                                                        )
                                        )
                                        .then(
                                                Commands.literal("mask")
                                                        .executes(context ->
                                                                setMode(1)
                                                        )
                                        )
                                        .then(
                                                Commands.literal("glow")
                                                        .executes(context ->
                                                                setMode(2)
                                                        )
                                        )
                                        .then(
                                                Commands.literal("halo")
                                                        .executes(context ->
                                                                setMode(3)
                                                        )
                                        )
                                        .then(
                                                Commands.literal("core")
                                                        .executes(context ->
                                                                setMode(4)
                                                        )
                                        )
                        )
                        .then(
                                Commands.literal("reset")
                                        .executes(context ->
                                                resetVisual()
                                        )
                        )
                        .then(
                                Commands.literal("strength")
                                        .then(
                                                Commands.argument(
                                                                "value",
                                                                com.mojang.brigadier.arguments.FloatArgumentType.floatArg(
                                                                        0f,
                                                                        6f
                                                                )
                                                        )
                                                        .executes(context ->
                                                                change(
                                                                        "strength",
                                                                        com.mojang.brigadier.arguments.FloatArgumentType.getFloat(
                                                                                context,
                                                                                "value"
                                                                        )
                                                                )
                                                        )
                                        )
                        )
                        .then(
                                Commands.literal("warmth")
                                        .then(
                                                Commands.argument(
                                                                "value",
                                                                com.mojang.brigadier.arguments.FloatArgumentType.floatArg(
                                                                        0f,
                                                                        1f
                                                                )
                                                        )
                                                        .executes(context ->
                                                                change(
                                                                        "warmth",
                                                                        com.mojang.brigadier.arguments.FloatArgumentType.getFloat(
                                                                                context,
                                                                                "value"
                                                                        )
                                                                )
                                                        )
                                        )
                        )
                        .then(
                                Commands.literal("white")
                                        .then(
                                                Commands.argument(
                                                                "value",
                                                                com.mojang.brigadier.arguments.FloatArgumentType.floatArg(
                                                                        0f,
                                                                        1f
                                                                )
                                                        )
                                                        .executes(context ->
                                                                change(
                                                                        "white",
                                                                        com.mojang.brigadier.arguments.FloatArgumentType.getFloat(
                                                                                context,
                                                                                "value"
                                                                        )
                                                                )
                                                        )
                                        )
                        )
                        .then(
                                Commands.literal("spread")
                                        .then(
                                                Commands.argument(
                                                                "value",
                                                                com.mojang.brigadier.arguments.FloatArgumentType.floatArg(
                                                                        0.25f,
                                                                        3f
                                                                )
                                                        )
                                                        .executes(context ->
                                                                change(
                                                                        "spread",
                                                                        com.mojang.brigadier.arguments.FloatArgumentType.getFloat(
                                                                                context,
                                                                                "value"
                                                                        )
                                                                )
                                                        )
                                        )
                        )
                        .then(
                                Commands.literal("threshold")
                                        .then(
                                                Commands.argument(
                                                                "value",
                                                                com.mojang.brigadier.arguments.FloatArgumentType.floatArg(
                                                                        0.01f,
                                                                        5f
                                                                )
                                                        )
                                                        .executes(context ->
                                                                change(
                                                                        "threshold",
                                                                        com.mojang.brigadier.arguments.FloatArgumentType.getFloat(
                                                                                context,
                                                                                "value"
                                                                        )
                                                                )
                                                        )
                                        )
                        )
        );
    }

    private static int setEnabled(
            boolean value
    ) {
        release();

        enabled = value;
        firstExternalSetup = value;
        firstDisplayPending = value;
        failed = false;

        last = value ? "ARMED" : "OFF";

        return report();
    }

    private static int setMode(
            int value
    ) {
        displayMode = value;

        return report();
    }

    private static int reload() {
        release();

        failed = false;
        last = "RELOADED";

        return report();
    }

    public static String status() {
        return "enabled=" + enabled
                + " mode=" + modeName()
                + " glowFrames=" + glowFrames
                + " glowFallbacks=" + glowFallbacks
                + " strength=" + glowStrength
                + " warmth=" + warmth
                + " white=" + whiteCore
                + " spread=" + glowSpread
                + " threshold=" + glowThreshold
                + " state=" + last
                + " failed=" + failed
                + " begins=" + begins
                + " extracts=" + extracts
                + " displays=" + displays
                + " rejected=" + rejected
                + " failures=" + failures
                + " lastReject=" + lastReject
                + " size=" + width + "x" + height
                + " base=" + baseTextureId
                + " final=" + finalTextureId
                + " output=" + outputTextureId
                + " delta=" + deltaTexture
                + " frame=" + readyFrame;
    }

    private static int report() {
        String value = status();

        LOGGER.info(
                "[GERC-Delta] {}",
                value
        );

        var mc = Minecraft.getInstance();

        if (mc.player != null) {
            mc.player.displayClientMessage(
                    Component.literal(
                            "[GERC-Delta] " + value
                    ),
                    false
            );
        }

        return 1;
    }

    @SubscribeEvent
    public static void onRenderTick(
            TickEvent.RenderTickEvent event
    ) {
        if (event.phase != TickEvent.Phase.START) {
            return;
        }

        serial++;

        if (level != null
                && level != Minecraft.getInstance().level) {
            release();

            firstExternalSetup = true;
            firstDisplayPending = true;
            failed = false;

            last = "WORLD_CHANGED";
        }
    }

    public static void begin(
            WorldHdrCapture capture
    ) {
        if (!enabled
                || failed
                || capture == null
                || !RenderSystem.isOnRenderThread()) {
            return;
        }

        if (baseSerial == serial) {
            return;
        }

        try {
            if (!GL.getCapabilities().OpenGL45) {
                reject("NO_OPENGL45");

                return;
            }

            if (!GercNiagaraScenePolicy.independentExternalPost(
                    capture
            )) {
                reject("NOT_EXTERNAL_POST");

                return;
            }

            var mc = Minecraft.getInstance();

            if (mc.level == null
                    || mc.player == null) {
                return;
            }

            if (!GercNiagaraGroupRouter.enabled()) {
                reject("GROUPS_DISABLED");

                return;
            }

            prepareExternalDisplay();

            var target = capture.linearTarget();

            DirectGlTextureView source = verified(
                    target
            );

            if (source == null) {
                reject("BASE_FORMAT");

                return;
            }

            int w = source.getWidth(0);
            int h = source.getHeight(0);

            if (w < 2
                    || h < 2
                    || (long) w * h > 16777216L) {
                reject("BASE_SIZE");

                return;
            }

            ensureTexture(
                    w,
                    h
            );

            if (source.glHandle() == deltaTexture) {
                reject("BASE_ALIAS");

                return;
            }

            barrier();

            GL43.glCopyImageSubData(
                    source.glHandle(),
                    GL11.GL_TEXTURE_2D,
                    0,
                    0,
                    0,
                    0,
                    deltaTexture,
                    GL11.GL_TEXTURE_2D,
                    0,
                    0,
                    0,
                    0,
                    w,
                    h,
                    1
            );

            barrier();

            level = mc.level;

            baseTextureId = source.glHandle();

            baseFrame = capture.renderFrameSequence();
            baseSerial = serial;

            begins++;

            last = "BASE_CAPTURED";
        } catch (RuntimeException | LinkageError error) {
            fail(
                    "BASE",
                    error
            );
        }
    }

    public static void capture(
            WorldHdrCapture capture,
            LumenRenderTarget scene,
            LumenRenderTarget destination
    ) {
        if (!enabled
                || failed
                || capture == null
                || !RenderSystem.isOnRenderThread()) {
            return;
        }

        if (baseSerial != serial
                || readySerial == serial) {
            return;
        }

        try {
            if (baseFrame != capture.renderFrameSequence()) {
                reject("FRAME_MISMATCH");

                return;
            }

            if (!GercNiagaraScenePolicy.independentExternalPost(
                    capture
            )) {
                reject("OWNER_CHANGED");

                return;
            }

            if (!GercNiagaraGroupRouter.processedCurrentFrame()) {
                reject("NO_GERC_PROCESSING");

                return;
            }

            DirectGlTextureView input = verified(scene);

            if (input == null) {
                reject("FINAL_FORMAT");

                return;
            }

            if (input.getWidth(0) != width
                    || input.getHeight(0) != height) {
                reject("FINAL_SIZE");

                return;
            }

            if (input.glHandle() == deltaTexture) {
                reject("FINAL_ALIAS");

                return;
            }

            if (destination == null
                    || !(destination.getColorTextureView()
                    instanceof DirectGlTextureView output)
                    || output.isClosed()) {
                reject("OUTPUT_UNAVAILABLE");

                return;
            }

            int main = Minecraft.getInstance()
                    .getMainRenderTarget()
                    .getColorTextureId();

            if (main <= 0
                    || output.glHandle() != main) {
                reject("OUTPUT_NOT_MAIN");

                return;
            }

            ensurePrograms();

            finalTextureId = input.glHandle();
            outputTextureId = main;

            dispatch(
                    extractProgram,
                    finalTextureId,
                    GL30.GL_RGBA16F,
                    deltaTexture,
                    GL30.GL_RGBA16F,
                    -1
            );

            readyFrame = baseFrame;
            readySerial = serial;

            extracts++;

            last = "DELTA_READY";
        } catch (RuntimeException | LinkageError error) {
            fail(
                    "EXTRACT",
                    error
            );
        }
    }

    @SubscribeEvent(
            priority = EventPriority.HIGH
    )
    public static void beforeGui(
            RenderGuiEvent.Pre event
    ) {
        if (!enabled
                || failed
                || readySerial != serial
                || shownSerial == serial
                || !RenderSystem.isOnRenderThread()) {
            return;
        }

        try {
            var mc = Minecraft.getInstance();

            if (mc.level == null
                    || mc.level != level
                    || mc.player == null) {
                reject("INVALID_LEVEL");

                return;
            }

            if (WorldHdrCapture.INSTANCE.renderFrameSequence()
                    != readyFrame) {
                reject("DISPLAY_FRAME_MISMATCH");

                return;
            }

            int main = mc.getMainRenderTarget()
                    .getColorTextureId();

            if (main <= 0
                    || main == deltaTexture
                    || main != outputTextureId
                    || !GL11.glIsTexture(main)) {
                reject("MAIN_CHANGED");

                return;
            }

            int format = GL45.glGetTextureLevelParameteri(
                    main,
                    0,
                    GL11.GL_TEXTURE_INTERNAL_FORMAT
            );

            if (format != GL11.GL_RGBA8) {
                reject("MAIN_FORMAT_" + format);

                return;
            }

            int w = GL45.glGetTextureLevelParameteri(
                    main,
                    0,
                    GL11.GL_TEXTURE_WIDTH
            );

            int h = GL45.glGetTextureLevelParameteri(
                    main,
                    0,
                    GL11.GL_TEXTURE_HEIGHT
            );

            if (w != width || h != height) {
                reject("DISPLAY_SIZE");

                return;
            }

            boolean restored = false;

            if (displayMode >= 2) {
                restored = drawRestored(
                        main
                );

                if (!restored) {
                    glowFallbacks++;
                }
            }

            if (!restored) {
                dispatch(
                        displayProgram,
                        deltaTexture,
                        GL30.GL_RGBA16F,
                        main,
                        GL11.GL_RGBA8,
                        displayMode == 1 ? 1 : 0
                );
            }
            shownSerial = serial;

            displays++;

            if (firstDisplayPending) {
                firstDisplayPending = false;

                LOGGER.info(
                        "[GERC-Startup] First external composite frame={} mode={} restored={} size={}x{} trails={} runtime={}",
                        readyFrame,
                        modeName(),
                        restored,
                        width,
                        height,
                        com.dsp2.genshinerc.client.render.vfx.lumenfx.GercNiagaraTrails.statistics(),
                        com.dsp2.genshinerc.client.render.vfx.lumenfx.GercNiagaraRuntime.statistics()
                );
            }

            last = displayMode >= 2 && !restored
                    ? "V5_FALLBACK_COLOR"
                    : modeName() + "_DISPLAYED";
        } catch (RuntimeException | LinkageError error) {
            fail(
                    "DISPLAY",
                    error
            );
        }
    }

    private static DirectGlTextureView verified(
            LumenRenderTarget target
    ) {
        if (target == null
                || !(target.getColorTextureView()
                instanceof DirectGlTextureView view)) {
            return null;
        }

        if (view.isClosed()
                || view.glHandle() <= 0
                || view.isSrgbAlias()
                || view.baseMipLevel() != 0
                || view.glFboMipLevel() != 0
                || view.glTexture().glTarget()
                != GL11.GL_TEXTURE_2D
                || view.glTexture().getFormat().glInternalFormat()
                != GL30.GL_RGBA16F) {
            return null;
        }

        return view;
    }

    private static void ensureTexture(
            int w,
            int h
    ) {
        if (deltaTexture != 0
                && width == w
                && height == h) {
            return;
        }

        deleteTexture();

        int created = GL45.glCreateTextures(
                GL11.GL_TEXTURE_2D
        );

        if (created <= 0) {
            throw new IllegalStateException(
                    "Cannot create HDR delta texture"
            );
        }

        try {
            GL45.glTextureStorage2D(
                    created,
                    1,
                    GL30.GL_RGBA16F,
                    w,
                    h
            );

            GL45.glTextureParameteri(
                    created,
                    GL11.GL_TEXTURE_MIN_FILTER,
                    GL11.GL_NEAREST
            );

            GL45.glTextureParameteri(
                    created,
                    GL11.GL_TEXTURE_MAG_FILTER,
                    GL11.GL_NEAREST
            );

            deltaTexture = created;

            width = w;
            height = h;
        } catch (RuntimeException | LinkageError error) {
            GL11.glDeleteTextures(created);

            throw error;
        }

        LOGGER.info(
                "[GERC-Delta] Allocated {}x{} texture={}",
                width,
                height,
                deltaTexture
        );
    }

    private static void dispatch(
            int program,
            int input,
            int inputFormat,
            int target,
            int targetFormat,
            int mode
    ) {
        int oldProgram = GL11.glGetInteger(
                GL20.GL_CURRENT_PROGRAM
        );

        Binding first = Binding.capture(0);
        Binding second = Binding.capture(1);

        try {
            barrier();

            GL20.glUseProgram(program);

            GL42.glBindImageTexture(
                    0,
                    input,
                    0,
                    false,
                    0,
                    GL15.GL_READ_ONLY,
                    inputFormat
            );

            GL42.glBindImageTexture(
                    1,
                    target,
                    0,
                    false,
                    0,
                    GL15.GL_READ_WRITE,
                    targetFormat
            );

            if (mode >= 0) {
                int location =
                        GL20.glGetUniformLocation(
                                program,
                                "DisplayMode"
                        );

                if (location >= 0) {
                    GL20.glUniform1i(
                            location,
                            mode
                    );
                }
            }

            GL43.glDispatchCompute(
                    (width + 7) / 8,
                    (height + 7) / 8,
                    1
            );

            barrier();
        } finally {
            first.restore(0);
            second.restore(1);

            GL20.glUseProgram(oldProgram);
        }
    }

    private static void barrier() {
        GL42.glMemoryBarrier(
                GL42.GL_TEXTURE_UPDATE_BARRIER_BIT
                        | GL42.GL_FRAMEBUFFER_BARRIER_BIT
                        | GL42.GL_SHADER_IMAGE_ACCESS_BARRIER_BIT
                        | GL42.GL_TEXTURE_FETCH_BARRIER_BIT
        );
    }

    private static void ensurePrograms() {
        if (extractProgram == 0) {
            extractProgram = compile(EXTRACT);
        }

        if (displayProgram == 0) {
            displayProgram = compile(DISPLAY);
        }
    }

    private static int compile(
            ResourceLocation location
    ) {
        String source;

        try {
            var resource = Minecraft.getInstance()
                    .getResourceManager()
                    .getResourceOrThrow(location);

            try (var stream = resource.open()) {
                source = new String(
                        stream.readAllBytes(),
                        StandardCharsets.UTF_8
                );
            }
        } catch (IOException error) {
            throw new IllegalStateException(
                    "Cannot load " + location,
                    error
            );
        }

        int shader = GL20.glCreateShader(
                GL43.GL_COMPUTE_SHADER
        );

        int program = 0;

        try {
            GL20.glShaderSource(
                    shader,
                    source
            );

            GL20.glCompileShader(shader);

            if (GL20.glGetShaderi(
                    shader,
                    GL20.GL_COMPILE_STATUS
            ) == GL11.GL_FALSE) {
                throw new IllegalStateException(
                        location + ": "
                                + GL20.glGetShaderInfoLog(shader)
                );
            }

            program = GL20.glCreateProgram();

            GL20.glAttachShader(
                    program,
                    shader
            );

            GL20.glLinkProgram(program);

            if (GL20.glGetProgrami(
                    program,
                    GL20.GL_LINK_STATUS
            ) == GL11.GL_FALSE) {
                throw new IllegalStateException(
                        location + ": "
                                + GL20.glGetProgramInfoLog(program)
                );
            }

            int result = program;
            program = 0;

            LOGGER.info(
                    "[GERC-Delta] Program ready {} id={}",
                    location,
                    result
            );

            return result;
        } finally {
            if (program != 0) {
                GL20.glDeleteProgram(program);
            }

            GL20.glDeleteShader(shader);
        }
    }

    private static void reject(
            String reason
    ) {
        rejected++;

        lastReject = reason;
        last = reason;
    }

    private static void fail(
            String stage,
            Throwable error
    ) {
        failed = true;

        failures++;

        last = "FAILED_" + stage;

        LOGGER.error(
                "[GERC-Delta] Failure at {}",
                stage,
                error
        );
    }

    private static void deleteTexture() {
        if (deltaTexture != 0) {
            GL11.glDeleteTextures(deltaTexture);

            deltaTexture = 0;
        }

        width = 0;
        height = 0;

        baseSerial = Long.MIN_VALUE;
        readySerial = Long.MIN_VALUE;
        shownSerial = Long.MIN_VALUE;

        baseFrame = Long.MIN_VALUE;
        readyFrame = Long.MIN_VALUE;
    }

    private static void release() {
        deleteTexture();

        if (glowExtractProgram != 0) {
            GL20.glDeleteProgram(glowExtractProgram);
            glowExtractProgram = 0;
        }

        if (glowDisplayProgram != 0) {
            GL20.glDeleteProgram(glowDisplayProgram);
            glowDisplayProgram = 0;
        }

        glowFailed = false;

        if (extractProgram != 0) {
            GL20.glDeleteProgram(extractProgram);

            extractProgram = 0;
        }

        if (displayProgram != 0) {
            GL20.glDeleteProgram(displayProgram);

            displayProgram = 0;
        }

        level = null;
    }

    private record Binding(
            int texture,
            int level,
            boolean layered,
            int layer,
            int access,
            int format
    ) {

        private static Binding capture(
                int index
        ) {
            return new Binding(
                    GL30.glGetIntegeri(
                            GL42.GL_IMAGE_BINDING_NAME,
                            index
                    ),
                    GL30.glGetIntegeri(
                            GL42.GL_IMAGE_BINDING_LEVEL,
                            index
                    ),
                    GL30.glGetIntegeri(
                            GL42.GL_IMAGE_BINDING_LAYERED,
                            index
                    ) != 0,
                    GL30.glGetIntegeri(
                            GL42.GL_IMAGE_BINDING_LAYER,
                            index
                    ),
                    GL30.glGetIntegeri(
                            GL42.GL_IMAGE_BINDING_ACCESS,
                            index
                    ),
                    GL30.glGetIntegeri(
                            GL42.GL_IMAGE_BINDING_FORMAT,
                            index
                    )
            );
        }

        private void restore(
                int index
        ) {
            GL42.glBindImageTexture(
                    index,
                    texture,
                    level,
                    layered,
                    layer,
                    access,
                    format
            );
        }
    }

    private static final ResourceLocation GLOW_EXTRACT =
            new ResourceLocation(
                    "genshinerc",
                    "shaders/gerc_niagara_bloom/scene_delta_glow_extract.comp"
            );

    private static final ResourceLocation GLOW_DISPLAY =
            new ResourceLocation(
                    "genshinerc",
                    "shaders/gerc_niagara_bloom/scene_delta_glow_display.comp"
            );

    private static int glowExtractProgram;
    private static int glowDisplayProgram;

    private static boolean glowFailed;

    private static long glowFrames;
    private static long glowFallbacks;

    private static float glowStrength = 1.0f;
    private static float warmth = 0.0f;
    private static float whiteCore = 0.0f;
    private static float glowSpread = 1.0f;
    private static float glowThreshold = 0.18f;

    private static String modeName() {
        return switch (displayMode) {
            case 1 -> "MASK";
            case 2 -> "GLOW";
            case 3 -> "HALO";
            case 4 -> "CORE";
            default -> "COLOR";
        };
    }

    private static int change(
            String key,
            float value
    ) {
        if (!Float.isFinite(value)) {
            return 0;
        }

        switch (key) {
            case "strength" -> glowStrength = value;
            case "warmth" -> warmth = value;
            case "white" -> whiteCore = value;
            case "spread" -> glowSpread = value;
            case "threshold" -> glowThreshold = value;
            default -> {
                return 0;
            }
        }

        return report();
    }

    private static int resetVisual() {
        glowStrength = 1.0f;
        warmth = 0.0f;
        whiteCore = 0.0f;
        glowSpread = 1.0f;
        glowThreshold = 0.18f;

        return report();
    }

    private static boolean drawRestored(
            int main
    ) {
        if (glowFailed) {
            return false;
        }

        try {
            if (glowExtractProgram == 0) {
                glowExtractProgram =
                        compile(GLOW_EXTRACT);
            }

            if (glowDisplayProgram == 0) {
                glowDisplayProgram =
                        compile(GLOW_DISPLAY);
            }

            boolean result =
                    com.dsp2.genshinerc.client.render.vfx.lumenfx.post.GercNiagaraBloom.compositeExternalDelta(
                            deltaTexture,
                            main,
                            width,
                            height,
                            glowExtractProgram,
                            glowDisplayProgram,
                            displayMode,
                            glowStrength,
                            warmth,
                            whiteCore,
                            glowSpread,
                            glowThreshold
                    );

            if (result) {
                glowFrames++;
            }

            return result;
        } catch (IOException | RuntimeException | LinkageError error) {
            glowFailed = true;

            LOGGER.error(
                    "[GERC-Delta] V5 glow failed, falling back to V4 color",
                    error
            );

            return false;
        }
    }

    public static void synchronizeCombatDisplay() {
        boolean changed = false;

        if (!enabled) {
            enabled = true;
            changed = true;
        }

        if (failed || glowFailed) {
            failed = false;
            glowFailed = false;
            changed = true;
        }

        if (changed) {
            firstExternalSetup = true;
            firstDisplayPending = true;
            last = "COMBAT_REARMED";
        }

        LOGGER.info(
                "[GERC-Startup] Combat display sync enabled={} mode={} changed={} groups={} trails={}",
                enabled,
                modeName(),
                changed,
                GercNiagaraGroupRouter.enabled(),
                com.dsp2.genshinerc.client.render.vfx.lumenfx.GercNiagaraTrails.statistics()
        );
    }

    private static void prepareExternalDisplay() {
        if (!firstExternalSetup) {
            return;
        }

        firstExternalSetup = false;

        boolean bloomBefore =
                com.dsp2.genshinerc.client.render.vfx.lumenfx.post.GercNiagaraBloom.enabled();

        if (!bloomBefore) {
            com.dsp2.genshinerc.client.render.vfx.lumenfx.post.GercNiagaraBloom.setEnabled(
                    true
            );
        }

        LOGGER.info(
                "[GERC-Startup] External display initialized mode={} bloomBefore={} bloomNow={} groups={} active={}",
                modeName(),
                bloomBefore,
                com.dsp2.genshinerc.client.render.vfx.lumenfx.post.GercNiagaraBloom.enabled(),
                GercNiagaraGroupRouter.enabled(),
                com.dsp2.genshinerc.client.render.vfx.lumenfx.GercNiagaraRuntime.count()
        );
    }
}
