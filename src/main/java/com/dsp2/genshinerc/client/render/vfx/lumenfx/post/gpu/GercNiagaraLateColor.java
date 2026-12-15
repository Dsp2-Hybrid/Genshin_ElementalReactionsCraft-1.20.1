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
public final class GercNiagaraLateColor {

    private static final Logger LOGGER =
            LogUtils.getLogger();

    private static final ResourceLocation SHADER =
            new ResourceLocation(
                    "genshinerc",
                    "shaders/gerc_niagara_bloom/late_color.comp"
            );

    private static boolean enabled;

    private static boolean failed;

    private static int texture;

    private static int width;
    private static int height;

    private static int program;

    private static long capturedFrame =
            Long.MIN_VALUE;

    private static long displayedFrame =
            Long.MIN_VALUE;

    private static long captures;
    private static long composites;
    private static long rejected;
    private static long failures;

    private static long renderSerial;

    private static long capturedSerial =
            Long.MIN_VALUE;

    private static int lastMain;
    private static int lastFormat;

    private static Object level;

    private static String last =
            "ORIGINAL";

    private GercNiagaraLateColor() {
    }

    @SubscribeEvent
    public static void register(
            RegisterClientCommandsEvent event
    ) {
        event.getDispatcher().register(
                Commands.literal("gerccomp")
                        .executes(context -> report())
                        .then(
                                Commands.literal("status")
                                        .executes(context -> report())
                        )
                        .then(
                                Commands.literal("mode")
                                        .then(
                                                Commands.literal("original")
                                                        .executes(context ->
                                                                mode(false)
                                                        )
                                        )
                                        .then(
                                                Commands.literal("late")
                                                        .executes(context ->
                                                                mode(true)
                                                        )
                                        )
                        )
                        .then(
                                Commands.literal("reload")
                                        .executes(context -> reload())
                        )
        );
    }

    private static int mode(
            boolean value
    ) {
        release();

        enabled = value;
        failed = false;

        last = value
                ? "LATE_ARMED"
                : "ORIGINAL";

        return report();
    }

    private static int reload() {
        release();

        failed = false;
        last = "RELOADED";

        return report();
    }

    private static int report() {
        String text = status();

        LOGGER.info(
                "[GERC-Late] {}",
                text
        );

        var mc = Minecraft.getInstance();

        if (mc.player != null) {
            mc.player.displayClientMessage(
                    Component.literal(
                            "[GERC-Late] " + text
                    ),
                    false
            );
        }

        return 1;
    }

    public static String status() {
        return "mode=" + (enabled ? "LATE" : "ORIGINAL")
                + " state=" + last
                + " failed=" + failed
                + " captures=" + captures
                + " composites=" + composites
                + " rejected=" + rejected
                + " failures=" + failures
                + " size=" + width + "x" + height
                + " texture=" + texture
                + " main=" + lastMain
                + " format=0x" + Integer.toHexString(lastFormat)
                + " capturedFrame=" + capturedFrame
                + " displayedFrame=" + displayedFrame;
    }

    @SubscribeEvent
    public static void renderTick(
            TickEvent.RenderTickEvent event
    ) {
        if (event.phase == TickEvent.Phase.START) {
            renderSerial++;

            if (level != null
                    && Minecraft.getInstance().level != level) {
                release();

                enabled = false;
                failed = false;
                last = "WORLD_CHANGED";
            }
        }
    }

    public static void capture(
            LumenRenderTarget source,
            long frame
    ) {
        if (!enabled
                || failed
                || source == null) {
            return;
        }

        if (!RenderSystem.isOnRenderThread()) {
            return;
        }

        if (capturedFrame == frame
                && capturedSerial == renderSerial) {
            return;
        }

        try {
            if (!GL.getCapabilities().OpenGL45) {
                reject("NO_OPENGL45");

                return;
            }

            WorldHdrCapture capture =
                    WorldHdrCapture.INSTANCE;

            if (!GercNiagaraScenePolicy.independentExternalPost(
                    capture
            )) {
                reject("NOT_EXTERNAL_POST");

                return;
            }

            if (source == capture.linearTarget()) {
                reject("WORLD_TARGET");

                return;
            }

            if (!(source.getColorTextureView()
                    instanceof DirectGlTextureView view)
                    || view.isClosed()) {
                reject("INVALID_SOURCE");

                return;
            }

            if (view.baseMipLevel() != 0
                    || view.glFboMipLevel() != 0
                    || view.isSrgbAlias()
                    || view.glTexture().glTarget()
                    != GL11.GL_TEXTURE_2D
                    || view.glTexture()
                    .getFormat()
                    .glInternalFormat()
                    != GL30.GL_RGBA16F) {
                reject("SOURCE_FORMAT");

                return;
            }

            int input = view.glHandle();

            int w = view.getWidth(0);
            int h = view.getHeight(0);

            if (input <= 0
                    || w < 2
                    || h < 2
                    || (long) w * h > 16777216L) {
                reject("SOURCE_DIMENSIONS");

                return;
            }

            ensureTexture(w, h);

            if (texture == input) {
                reject("SOURCE_ALIAS");

                return;
            }

            GL42.glMemoryBarrier(
                    GL42.GL_TEXTURE_UPDATE_BARRIER_BIT
                            | GL42.GL_FRAMEBUFFER_BARRIER_BIT
                            | GL42.GL_SHADER_IMAGE_ACCESS_BARRIER_BIT
                            | GL42.GL_TEXTURE_FETCH_BARRIER_BIT
            );

            GL43.glCopyImageSubData(
                    input,
                    GL11.GL_TEXTURE_2D,
                    0,
                    0,
                    0,
                    0,
                    texture,
                    GL11.GL_TEXTURE_2D,
                    0,
                    0,
                    0,
                    0,
                    w,
                    h,
                    1
            );

            GL42.glMemoryBarrier(
                    GL42.GL_TEXTURE_UPDATE_BARRIER_BIT
                            | GL42.GL_SHADER_IMAGE_ACCESS_BARRIER_BIT
                            | GL42.GL_TEXTURE_FETCH_BARRIER_BIT
            );

            level = Minecraft.getInstance().level;

            capturedFrame = frame;
            capturedSerial = renderSerial;

            captures++;
            last = "CAPTURED";
        } catch (RuntimeException | LinkageError error) {
            fail(
                    "CAPTURE",
                    error
            );
        }
    }

    private static void ensureTexture(
            int w,
            int h
    ) {
        if (texture != 0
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
                    "Cannot create late color texture"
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

            texture = created;
            width = w;
            height = h;
        } catch (RuntimeException | LinkageError error) {
            GL11.glDeleteTextures(created);

            throw error;
        }

        LOGGER.info(
                "[GERC-Late] Allocated {}x{} texture={}",
                width,
                height,
                texture
        );
    }

    @SubscribeEvent(
            priority = EventPriority.HIGHEST
    )
    public static void beforeGui(
            RenderGuiEvent.Pre event
    ) {
        boolean probe =
                GercNiagaraPixelProbe.guiSampleRequested();

        if (!probe && (!enabled || failed)) {
            return;
        }

        if (!RenderSystem.isOnRenderThread()) {
            return;
        }

        var mc = Minecraft.getInstance();

        if (mc.level == null
                || mc.player == null) {
            return;
        }

        int main =
                mc.getMainRenderTarget()
                        .getColorTextureId();

        if (probe) {
            GercNiagaraPixelProbe.beforeGui(
                    main
            );
        }

        boolean written = false;

        try {
            if (enabled && !failed) {
                written = composite(main);
            }
        } catch (RuntimeException | LinkageError error) {
            fail(
                    "LATE_COMPOSITE",
                    error
            );
        } finally {
            if (probe) {
                GercNiagaraPixelProbe.afterGui(
                        main,
                        written
                );
            }
        }
    }

    private static boolean composite(
            int main
    ) {
        if (texture <= 0
                || level == null
                || level != Minecraft.getInstance().level) {
            reject("NO_CAPTURE");

            return false;
        }

        if (capturedSerial != renderSerial) {
            reject("STALE_RENDER_SERIAL");

            return false;
        }

        long frame = WorldHdrCapture.INSTANCE
                .renderFrameSequence();

        if (capturedFrame != frame) {
            reject("STALE_FRAME");

            return false;
        }

        if (displayedFrame == frame) {
            return false;
        }

        if (main <= 0
                || main == texture
                || !GL11.glIsTexture(main)) {
            reject("INVALID_MAIN");

            return false;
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

        lastFormat = GL45.glGetTextureLevelParameteri(
                main,
                0,
                GL11.GL_TEXTURE_INTERNAL_FORMAT
        );

        lastMain = main;

        if (w != width || h != height) {
            reject("MAIN_DIMENSIONS");

            return false;
        }

        if (lastFormat != GL11.GL_RGBA8) {
            reject("MAIN_NOT_RGBA8");

            return false;
        }

        ensureProgram();

        int oldProgram = GL11.glGetInteger(
                GL20.GL_CURRENT_PROGRAM
        );

        ImageBinding image0 = ImageBinding.capture(0);
        ImageBinding image1 = ImageBinding.capture(1);

        try {
            GL42.glMemoryBarrier(
                    GL42.GL_FRAMEBUFFER_BARRIER_BIT
                            | GL42.GL_SHADER_IMAGE_ACCESS_BARRIER_BIT
                            | GL42.GL_TEXTURE_FETCH_BARRIER_BIT
                            | GL42.GL_TEXTURE_UPDATE_BARRIER_BIT
            );

            GL20.glUseProgram(program);

            GL42.glBindImageTexture(
                    0,
                    texture,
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

            GL43.glDispatchCompute(
                    (width + 7) / 8,
                    (height + 7) / 8,
                    1
            );

            GL42.glMemoryBarrier(
                    GL42.GL_SHADER_IMAGE_ACCESS_BARRIER_BIT
                            | GL42.GL_TEXTURE_FETCH_BARRIER_BIT
                            | GL42.GL_FRAMEBUFFER_BARRIER_BIT
                            | GL42.GL_TEXTURE_UPDATE_BARRIER_BIT
            );
        } finally {
            image0.restore(0);
            image1.restore(1);

            GL20.glUseProgram(oldProgram);
        }

        displayedFrame = frame;
        composites++;
        last = "LATE_COMPOSITED";

        return true;
    }

    private static void ensureProgram() {
        if (program != 0) {
            return;
        }

        String source;

        try {
            var resource = Minecraft.getInstance()
                    .getResourceManager()
                    .getResourceOrThrow(SHADER);

            try (var stream = resource.open()) {
                source = new String(
                        stream.readAllBytes(),
                        StandardCharsets.UTF_8
                );
            }
        } catch (IOException error) {
            throw new IllegalStateException(
                    "Cannot load " + SHADER,
                    error
            );
        }

        int shader = GL20.glCreateShader(
                GL43.GL_COMPUTE_SHADER
        );

        int linked = 0;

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
                        GL20.glGetShaderInfoLog(shader)
                );
            }

            linked = GL20.glCreateProgram();

            GL20.glAttachShader(
                    linked,
                    shader
            );

            GL20.glLinkProgram(linked);

            if (GL20.glGetProgrami(
                    linked,
                    GL20.GL_LINK_STATUS
            ) == GL11.GL_FALSE) {
                throw new IllegalStateException(
                        GL20.glGetProgramInfoLog(linked)
                );
            }

            program = linked;
            linked = 0;

            LOGGER.info(
                    "[GERC-Late] Compute program ready id={}",
                    program
            );
        } finally {
            if (linked != 0) {
                GL20.glDeleteProgram(linked);
            }

            GL20.glDeleteShader(shader);
        }
    }

    private static void reject(
            String reason
    ) {
        rejected++;
        last = reason;
    }

    private static void fail(
            String where,
            Throwable error
    ) {
        failed = true;
        failures++;

        last = "FAILED_" + where;

        LOGGER.error(
                "[GERC-Late] Failure at {}",
                where,
                error
        );
    }

    private static void deleteTexture() {
        if (texture != 0) {
            GL11.glDeleteTextures(texture);
            texture = 0;
        }

        width = 0;
        height = 0;

        capturedFrame = Long.MIN_VALUE;
        capturedSerial = Long.MIN_VALUE;
        displayedFrame = Long.MIN_VALUE;
    }

    private static void release() {
        deleteTexture();

        if (program != 0) {
            GL20.glDeleteProgram(program);
            program = 0;
        }

        level = null;
    }

    private record ImageBinding(
            int texture,
            int level,
            boolean layered,
            int layer,
            int access,
            int format
    ) {

        private static ImageBinding capture(
                int index
        ) {
            return new ImageBinding(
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
}
