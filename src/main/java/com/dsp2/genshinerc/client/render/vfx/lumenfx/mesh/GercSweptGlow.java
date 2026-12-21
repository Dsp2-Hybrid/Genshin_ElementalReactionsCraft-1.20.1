package com.dsp2.genshinerc.client.render.vfx.lumenfx.mesh;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.logging.LogUtils;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.lwjgl.opengl.GL;
import org.slf4j.Logger;

import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.EnumMap;
import java.util.Locale;
import java.util.Objects;

import static org.lwjgl.opengl.GL33C.*;

@SuppressWarnings({"deprecation", "removal"})
@Mod.EventBusSubscriber(
        modid = "genshinerc",
        value = Dist.CLIENT,
        bus = Mod.EventBusSubscriber.Bus.FORGE
)
public final class GercSweptGlow {

    private static final Logger LOGGER = LogUtils.getLogger();

    private static final long MAX_PIXELS = 16777216L;

    public enum Param {
        INTENSITY(0.85f, 0f, 6f),
        THRESHOLD(0.32f, 0f, 8f),
        KNEE(0.22f, 0.001f, 4f),
        RADIUS(1.2f, 0.1f, 5f),
        SATURATION(1.08f, 0f, 3f),
        PROTECTION(0.65f, 0f, 4f),
        LIMIT(5f, 0.1f, 32f),
        ITERATIONS(2f, 1f, 5f),
        HALO(0f, 0f, 1f), // optional energy split between a tight core and a broader halo
        VEIL(0f, 0f, 1f), // fraction of HALO reserved for a third, softer, colour-graded lobe
        RED(1f, 0f, 3f),
        GREEN(1f, 0f, 3f),
        BLUE(1f, 0f, 3f);

        private final float initial;
        private final float min;
        private final float max;

        Param(float initial, float min, float max) {
            this.initial = initial;
            this.min = min;
            this.max = max;
        }

        public String key() {
            return name().toLowerCase(Locale.ROOT);
        }

        public float minimum() {
            return min;
        }

        public float maximum() {
            return max;
        }
    }

    public static final class Profile {

        private final EnumMap<Param, Float> values;

        private Profile(EnumMap<Param, Float> values) {
            this.values = new EnumMap<>(values);
        }

        public float get(Param parameter) {
            return values.getOrDefault(
                    parameter,
                    parameter.initial
            );
        }

        public Profile with(Param parameter, float value) {
            Objects.requireNonNull(parameter);

            if (!Float.isFinite(value)) {
                throw new IllegalArgumentException(
                        "Non-finite mesh glow parameter"
                );
            }

            float clamped = Mth.clamp(
                    value,
                    parameter.min,
                    parameter.max
            );

            if (parameter == Param.ITERATIONS) {
                clamped = Math.round(clamped);
            }

            EnumMap<Param, Float> copy =
                    new EnumMap<>(values);

            if (clamped == parameter.initial) {
                copy.remove(parameter);
            } else {
                copy.put(parameter, clamped);
            }

            return new Profile(copy);
        }

        public Profile intensity(float value) {
            return with(Param.INTENSITY, value);
        }

        public Profile radius(float value) {
            return with(Param.RADIUS, value);
        }

        public Profile threshold(float value) {
            return with(Param.THRESHOLD, value);
        }

        public Profile tint(float red, float green, float blue) {
            return with(Param.RED, red)
                    .with(Param.GREEN, green)
                    .with(Param.BLUE, blue);
        }
    }

    private static final Profile DEFAULT =
            new Profile(new EnumMap<>(Param.class));

    private static Profile profile = DEFAULT;

    private static boolean enabled;

    private static boolean failed;

    private static int width;
    private static int height;

    private static int halfWidth;
    private static int halfHeight;

    private static int sourceTexture;
    private static int pingTexture;
    private static int pongTexture;

    private static int sourceFramebuffer;
    private static int pingFramebuffer;
    private static int pongFramebuffer;

    private static int extractProgram;
    private static int blurProgram;
    private static int compositeProgram;

    private static int vao;
    private static int sampler;

    private static int attachedDepth;

    private static long frames;
    private static long rebuilds;
    private static long skipped;

    private static String state = "DISABLED";
    private static String lastPass = "NONE";
    private static int lastBands;
    private static boolean screenComposite;
    private static float lastIntensity, lastThreshold;

    private GercSweptGlow() {
    }

    public static Profile builder() {
        return DEFAULT;
    }

    public static Profile current() {
        return profile;
    }

    public static void use(Profile value) {
        profile = Objects.requireNonNull(value);
        enabled = true;
    }

    public static void set(Param parameter, float value) {
        use(profile.with(parameter, value));
    }

    public static void reset() {
        profile = DEFAULT;
        enabled = true;
        reload();
    }

    public static void setEnabled(boolean value) {
        enabled = value;

        if (!value) {
            state = "DISABLED";
        } else if (!failed) {
            state = "READY";
        }
    }

    public static boolean enabled() {
        return enabled;
    }

    private static void skip(String reason) {
        skipped++;
        lastPass = state = reason;
    }

    public static void render(Runnable emissionDraw) {
        if (!enabled
                || failed
                || emissionDraw == null
                || profile.get(Param.INTENSITY) <= 0f) {
            return;
        }

        if (!RenderSystem.isOnRenderThread()) {
            return;
        }

        Minecraft minecraft = Minecraft.getInstance();

        if (minecraft.level == null
                || minecraft.player == null) {
            return;
        }

        if (!GL.getCapabilities().OpenGL33) {
            skip("UNSUPPORTED_GL");
            return;
        }

        RenderTarget main = minecraft.getMainRenderTarget();

        if (main == null
                || main.width <= 0
                || main.height <= 0
                || main.frameBufferId <= 0) {
            skip("NO_MAIN_TARGET");
            return;
        }

        int currentFramebuffer =
                glGetInteger(GL_DRAW_FRAMEBUFFER_BINDING);

        if (currentFramebuffer != main.frameBufferId) {
            skip("EXTERNAL_TARGET");
            return;
        }

        // On normalized main targets distribute glow into remaining channel headroom instead of
        // clipping sunlit sand to white. HDR float targets retain the scene-linear additive path.
        screenComposite = profile.get(Param.VEIL)>0f && profile.get(Param.HALO)>0f
                && glGetFramebufferAttachmentParameteri(GL_DRAW_FRAMEBUFFER, GL_COLOR_ATTACHMENT0,
                    GL_FRAMEBUFFER_ATTACHMENT_COMPONENT_TYPE)==GL_UNSIGNED_NORMALIZED;
        int depth = main.getDepthTextureId();

        if (depth <= 0 || !glIsTexture(depth)) {
            skip("NO_DEPTH_TEXTURE");
            return;
        }

        int attachmentType =
                glGetFramebufferAttachmentParameteri(
                        GL_DRAW_FRAMEBUFFER,
                        GL_DEPTH_ATTACHMENT,
                        GL_FRAMEBUFFER_ATTACHMENT_OBJECT_TYPE
                );

        if (attachmentType != GL_TEXTURE) {
            skip("EXTERNAL_DEPTH");
            return;
        }

        int actualDepth =
                glGetFramebufferAttachmentParameteri(
                        GL_DRAW_FRAMEBUFFER,
                        GL_DEPTH_ATTACHMENT,
                        GL_FRAMEBUFFER_ATTACHMENT_OBJECT_NAME
                );

        if (actualDepth != depth) {
            skip("DEPTH_CHANGED");
            return;
        }

        if (glGetInteger(GL_SAMPLES) > 1) {
            skip("MULTISAMPLE");
            return;
        }

        long pixels = (long) main.width * main.height;

        if (pixels > MAX_PIXELS) {
            skip("PIXEL_BUDGET");
            return;
        }

        int[] viewport = new int[4];

        glGetIntegerv(GL_VIEWPORT, viewport);

        if (viewport[0] != 0
                || viewport[1] != 0
                || viewport[2] != main.width
                || viewport[3] != main.height) {
            skip("VIEWPORT_MISMATCH");
            return;
        }

        int previousRead =
                glGetInteger(GL_READ_FRAMEBUFFER_BINDING);

        boolean scissor = glIsEnabled(GL_SCISSOR_TEST);

        try {
            if (scissor) {
                glDisable(GL_SCISSOR_TEST);
            }

            ensurePrograms();

            ensureTargets(
                    main.width,
                    main.height,
                    depth
            );

            glBindFramebuffer(
                    GL_DRAW_FRAMEBUFFER,
                    sourceFramebuffer
            );

            glViewport(0, 0, width, height);

            glClearBufferfv(
                    GL_COLOR,
                    0,
                    new float[]{0f, 0f, 0f, 0f}
            );

            emissionDraw.run();

            if (glGetInteger(GL_DRAW_FRAMEBUFFER_BINDING)
                    != sourceFramebuffer) {
                skip("DRAW_TARGET_CHANGED");
                return;
            }

            lastBands = 0;
            lastIntensity = profile.get(Param.INTENSITY);
            lastThreshold = profile.get(Param.THRESHOLD);
            postProcess(currentFramebuffer);

            lastPass = state = "ACTIVE";

            frames++;

        } catch (IOException | RuntimeException | LinkageError error) {
            failed = true;

            lastPass = state = "FAILED";

            LOGGER.error(
                    "[GERC-MeshGlow] Render failed",
                    error
            );

        } finally {
            glBindFramebuffer(
                    GL_DRAW_FRAMEBUFFER,
                    currentFramebuffer
            );

            glBindFramebuffer(
                    GL_READ_FRAMEBUFFER,
                    previousRead
            );

            glViewport(
                    viewport[0],
                    viewport[1],
                    viewport[2],
                    viewport[3]
            );

            if (scissor) {
                glEnable(GL_SCISSOR_TEST);
            }
        }
    }

    private static void postProcess(int destination) {
        int oldProgram = glGetInteger(GL_CURRENT_PROGRAM);

        int oldVao = glGetInteger(GL_VERTEX_ARRAY_BINDING);

        int oldActive = glGetInteger(GL_ACTIVE_TEXTURE);

        boolean oldDepth = glIsEnabled(GL_DEPTH_TEST);

        boolean oldCull = glIsEnabled(GL_CULL_FACE);

        boolean oldBlend = glIsEnabled(GL_BLEND);

        boolean oldDepthWrite =
                glGetBoolean(GL_DEPTH_WRITEMASK);

        int sourceRgb = glGetInteger(GL_BLEND_SRC_RGB);

        int destinationRgb = glGetInteger(GL_BLEND_DST_RGB);

        int sourceAlpha = glGetInteger(GL_BLEND_SRC_ALPHA);

        int destinationAlpha = glGetInteger(GL_BLEND_DST_ALPHA);

        int equationRgb = glGetInteger(GL_BLEND_EQUATION_RGB);

        int equationAlpha =
                glGetInteger(GL_BLEND_EQUATION_ALPHA);

        glActiveTexture(GL_TEXTURE0);

        int oldTexture = glGetInteger(GL_TEXTURE_BINDING_2D);

        int oldSampler = glGetInteger(GL_SAMPLER_BINDING);

        try {
            glDisable(GL_DEPTH_TEST);

            glDisable(GL_CULL_FACE);

            glDisable(GL_BLEND);

            glDepthMask(false);

            glBindVertexArray(vao);

            glBindSampler(0, sampler);

            glViewport(
                    0,
                    0,
                    halfWidth,
                    halfHeight
            );

            glBindFramebuffer(
                    GL_DRAW_FRAMEBUFFER,
                    pingFramebuffer
            );

            glUseProgram(extractProgram);

            bindSource(
                    extractProgram,
                    sourceTexture
            );

            uniform2(
                    extractProgram,
                    "Texel",
                    1f / width,
                    1f / height
            );

            uniform1(
                    extractProgram,
                    "Threshold",
                    profile.get(Param.THRESHOLD)
            );

            uniform1(
                    extractProgram,
                    "Knee",
                    profile.get(Param.KNEE)
            );

            uniform1(
                    extractProgram,
                    "Limit",
                    profile.get(Param.LIMIT)
            );

            draw();

            glUseProgram(blurProgram);

            int passes = Math.round(
                    profile.get(Param.ITERATIONS)
            );

            float halo = profile.get(Param.HALO);
            float resolution = halo > 0 ? Math.min(2.25f,Math.max(.80f,height/830f)) : 1f;
            float veil = halo > 0 ? profile.get(Param.VEIL) : 0;
            if (halo > 0) passes = Math.max(passes, veil > 0 ? 3 : 2);
            for (int index = 0; index < passes; index++) {
                float radius = profile.get(Param.RADIUS) * resolution
                        * (veil > 0 && index >= 2 ? 4.92f : halo > 0 && index > 0 ? 2.65f : 1f + index * .55f);

                uniform1(
                        blurProgram,
                        "Radius",
                        radius
                );

                glBindFramebuffer(
                        GL_DRAW_FRAMEBUFFER,
                        pongFramebuffer
                );

                bindSource(
                        blurProgram,
                        pingTexture
                );

                uniform2(
                        blurProgram,
                        "Direction",
                        1f / halfWidth,
                        0f
                );

                draw();

                glBindFramebuffer(
                        GL_DRAW_FRAMEBUFFER,
                        pingFramebuffer
                );

                bindSource(
                        blurProgram,
                        pongTexture
                );

                uniform2(
                        blurProgram,
                        "Direction",
                        0f,
                        1f / halfHeight
                );

                draw();
                float share = index==0 && halo>0 ? 1f-halo : index==1 && veil>0 ? halo*(1f-veil) : 0f;
                if (share>0f) {
                    // One HDR capture; composite each spatial scale before reusing the same two targets.
                    compositeBand(destination, share, index);
                    glDisable(GL_BLEND);
                    glViewport(0, 0, halfWidth, halfHeight);
                    glUseProgram(blurProgram);
                }
            }

            compositeBand(destination, veil>0 ? halo*veil : halo>0 ? halo : 1f, veil>0 ? 2 : halo>0 ? 1 : 0);
        } finally {
            glBindSampler(0, oldSampler);

            glBindTexture(
                    GL_TEXTURE_2D,
                    oldTexture
            );

            glActiveTexture(oldActive);

            glBindVertexArray(oldVao);

            glUseProgram(oldProgram);

            glBlendEquationSeparate(
                    equationRgb,
                    equationAlpha
            );

            glBlendFuncSeparate(
                    sourceRgb,
                    destinationRgb,
                    sourceAlpha,
                    destinationAlpha
            );

            glDepthMask(oldDepthWrite);

            restore(GL_BLEND, oldBlend);
            restore(GL_DEPTH_TEST, oldDepth);
            restore(GL_CULL_FACE, oldCull);
        }
    }

    private static void compositeBand(int destination, float weight, int band) {
        lastBands++;
        glBindFramebuffer(
                GL_DRAW_FRAMEBUFFER,
                destination
        );

        glViewport(
                0,
                0,
                width,
                height
        );

        glUseProgram(compositeProgram);

        bindSource(
                compositeProgram,
                pingTexture
        );

        uniform1(
                compositeProgram,
                "Intensity",
                profile.get(Param.INTENSITY) * weight * (screenComposite && band>0 ? 1.43f : 1f)
        );

        uniform1(
                compositeProgram,
                "Saturation",
                profile.get(Param.SATURATION)
        );

        uniform1(
                compositeProgram,
                "Protection",
                profile.get(Param.PROTECTION)
        );

        uniform1(compositeProgram, "WideBand", band);

        int tint = glGetUniformLocation(
                compositeProgram,
                "Tint"
        );

        glUniform3f(
                tint,
                profile.get(Param.RED),
                profile.get(Param.GREEN),
                profile.get(Param.BLUE)
        );

        glEnable(GL_BLEND);

        glBlendEquationSeparate(
                GL_FUNC_ADD,
                GL_FUNC_ADD
        );

        glBlendFuncSeparate(
                screenComposite && band>0 ? GL_ONE_MINUS_DST_COLOR : GL_ONE,
                GL_ONE,
                GL_ZERO,
                GL_ONE
        );

        draw();
    }

    private static void restore(int capability, boolean value) {
        if (value) {
            glEnable(capability);
        } else {
            glDisable(capability);
        }
    }

    private static void draw() {
        glDrawArrays(
                GL_TRIANGLES,
                0,
                3
        );
    }

    private static void uniform1(
            int program,
            String name,
            float value
    ) {
        int location = glGetUniformLocation(
                program,
                name
        );

        if (location >= 0) {
            glUniform1f(location, value);
        }
    }

    private static void uniform2(
            int program,
            String name,
            float x,
            float y
    ) {
        int location = glGetUniformLocation(
                program,
                name
        );

        if (location >= 0) {
            glUniform2f(location, x, y);
        }
    }

    private static void bindSource(
            int program,
            int texture
    ) {
        glActiveTexture(GL_TEXTURE0);

        glBindTexture(
                GL_TEXTURE_2D,
                texture
        );

        glUniform1i(
                glGetUniformLocation(program, "Source"),
                0
        );
    }

    private static void ensurePrograms() throws IOException {
        if (extractProgram != 0
                && blurProgram != 0
                && compositeProgram != 0
                && vao != 0
                && sampler != 0) {
            return;
        }

        releasePrograms();

        try {
            String vertex = read("fullscreen.vsh");

            extractProgram = link(
                    vertex,
                    read("extract.fsh")
            );

            blurProgram = link(
                    vertex,
                    read("blur.fsh")
            );

            compositeProgram = link(
                    vertex,
                    read("composite.fsh")
            );

            vao = glGenVertexArrays();

            sampler = glGenSamplers();

            glSamplerParameteri(
                    sampler,
                    GL_TEXTURE_MIN_FILTER,
                    GL_LINEAR
            );

            glSamplerParameteri(
                    sampler,
                    GL_TEXTURE_MAG_FILTER,
                    GL_LINEAR
            );

            glSamplerParameteri(
                    sampler,
                    GL_TEXTURE_WRAP_S,
                    GL_CLAMP_TO_EDGE
            );

            glSamplerParameteri(
                    sampler,
                    GL_TEXTURE_WRAP_T,
                    GL_CLAMP_TO_EDGE
            );

            LOGGER.info(
                    "[GERC-MeshGlow] Programs initialized"
            );

        } catch (IOException | RuntimeException | LinkageError error) {
            releasePrograms();

            throw error;
        }
    }

    private static String read(String filename)
            throws IOException {

        ResourceLocation id = new ResourceLocation(
                "genshinerc",
                "shaders/gerc_mesh_glow/" + filename
        );

        try (InputStream stream = Minecraft.getInstance()
                .getResourceManager()
                .open(id)) {

            return new String(
                    stream.readAllBytes(),
                    StandardCharsets.UTF_8
            );
        }
    }

    private static int compile(
            int type,
            String source
    ) {
        int shader = glCreateShader(type);

        glShaderSource(shader, source);

        glCompileShader(shader);

        if (glGetShaderi(
                shader,
                GL_COMPILE_STATUS
        ) == GL_FALSE) {
            String log = glGetShaderInfoLog(shader);

            glDeleteShader(shader);

            throw new IllegalStateException(log);
        }

        return shader;
    }

    private static int link(
            String vertex,
            String fragment
    ) {
        int vs = 0;
        int fs = 0;
        int program = 0;

        try {
            vs = compile(
                    GL_VERTEX_SHADER,
                    vertex
            );

            fs = compile(
                    GL_FRAGMENT_SHADER,
                    fragment
            );

            program = glCreateProgram();

            glAttachShader(program, vs);

            glAttachShader(program, fs);

            glLinkProgram(program);

            if (glGetProgrami(
                    program,
                    GL_LINK_STATUS
            ) == GL_FALSE) {
                throw new IllegalStateException(
                        glGetProgramInfoLog(program)
                );
            }

            return program;

        } catch (RuntimeException | LinkageError error) {
            if (program != 0) {
                glDeleteProgram(program);
            }

            throw error;

        } finally {
            if (vs != 0) {
                glDeleteShader(vs);
            }

            if (fs != 0) {
                glDeleteShader(fs);
            }
        }
    }

    private static void ensureTargets(
            int nextWidth,
            int nextHeight,
            int depth
    ) {
        if (sourceFramebuffer != 0
                && width == nextWidth
                && height == nextHeight
                && attachedDepth == depth) {
            glBindFramebuffer(
                    GL_DRAW_FRAMEBUFFER,
                    sourceFramebuffer
            );

            glFramebufferTexture2D(
                    GL_DRAW_FRAMEBUFFER,
                    GL_DEPTH_ATTACHMENT,
                    GL_TEXTURE_2D,
                    depth,
                    0
            );

            checkFramebuffer();

            return;
        }

        releaseTargets();

        int oldTexture =
                glGetInteger(GL_TEXTURE_BINDING_2D);

        int oldUnpack =
                glGetInteger(GL_PIXEL_UNPACK_BUFFER_BINDING);

        try {
            glBindBuffer(
                    GL_PIXEL_UNPACK_BUFFER,
                    0
            );

            width = nextWidth;
            height = nextHeight;

            halfWidth = Math.max(
                    1,
                    (width + 1) / 2
            );

            halfHeight = Math.max(
                    1,
                    (height + 1) / 2
            );

            sourceTexture = texture(width, height);

            pingTexture = texture(
                    halfWidth,
                    halfHeight
            );

            pongTexture = texture(
                    halfWidth,
                    halfHeight
            );

            sourceFramebuffer = framebuffer(
                    sourceTexture,
                    depth
            );

            pingFramebuffer = framebuffer(
                    pingTexture,
                    0
            );

            pongFramebuffer = framebuffer(
                    pongTexture,
                    0
            );

            attachedDepth = depth;

            rebuilds++;

            LOGGER.info(
                    "[GERC-MeshGlow] Targets {}x{} depth={} rebuilds={}",
                    width,
                    height,
                    depth,
                    rebuilds
            );

        } catch (RuntimeException | LinkageError error) {
            releaseTargets();

            throw error;

        } finally {
            glBindTexture(
                    GL_TEXTURE_2D,
                    oldTexture
            );

            glBindBuffer(
                    GL_PIXEL_UNPACK_BUFFER,
                    oldUnpack
            );
        }
    }

    private static int texture(int w, int h) {
        int texture = glGenTextures();

        try {
            glBindTexture(
                    GL_TEXTURE_2D,
                    texture
            );

            glTexImage2D(
                    GL_TEXTURE_2D,
                    0,
                    GL_RGBA16F,
                    w,
                    h,
                    0,
                    GL_RGBA,
                    GL_HALF_FLOAT,
                    (ByteBuffer) null
            );

            glTexParameteri(
                    GL_TEXTURE_2D,
                    GL_TEXTURE_MIN_FILTER,
                    GL_LINEAR
            );

            glTexParameteri(
                    GL_TEXTURE_2D,
                    GL_TEXTURE_MAG_FILTER,
                    GL_LINEAR
            );

            glTexParameteri(
                    GL_TEXTURE_2D,
                    GL_TEXTURE_WRAP_S,
                    GL_CLAMP_TO_EDGE
            );

            glTexParameteri(
                    GL_TEXTURE_2D,
                    GL_TEXTURE_WRAP_T,
                    GL_CLAMP_TO_EDGE
            );

            return texture;

        } catch (RuntimeException | LinkageError error) {
            glDeleteTextures(texture);

            throw error;
        }
    }

    private static int framebuffer(
            int texture,
            int depth
    ) {
        int framebuffer = glGenFramebuffers();

        try {
            glBindFramebuffer(
                    GL_DRAW_FRAMEBUFFER,
                    framebuffer
            );

            glFramebufferTexture2D(
                    GL_DRAW_FRAMEBUFFER,
                    GL_COLOR_ATTACHMENT0,
                    GL_TEXTURE_2D,
                    texture,
                    0
            );

            if (depth != 0) {
                glFramebufferTexture2D(
                        GL_DRAW_FRAMEBUFFER,
                        GL_DEPTH_ATTACHMENT,
                        GL_TEXTURE_2D,
                        depth,
                        0
                );
            }

            glDrawBuffer(GL_COLOR_ATTACHMENT0);

            checkFramebuffer();

            return framebuffer;

        } catch (RuntimeException | LinkageError error) {
            glDeleteFramebuffers(framebuffer);

            throw error;
        }
    }

    private static void checkFramebuffer() {
        int value = glCheckFramebufferStatus(
                GL_DRAW_FRAMEBUFFER
        );

        if (value != GL_FRAMEBUFFER_COMPLETE) {
            throw new IllegalStateException(
                    "Incomplete mesh glow framebuffer: 0x"
                            + Integer.toHexString(value)
            );
        }
    }

    private static void releaseTargets() {
        if (sourceFramebuffer != 0) {
            glDeleteFramebuffers(sourceFramebuffer);
        }

        if (pingFramebuffer != 0) {
            glDeleteFramebuffers(pingFramebuffer);
        }

        if (pongFramebuffer != 0) {
            glDeleteFramebuffers(pongFramebuffer);
        }

        if (sourceTexture != 0) {
            glDeleteTextures(sourceTexture);
        }

        if (pingTexture != 0) {
            glDeleteTextures(pingTexture);
        }

        if (pongTexture != 0) {
            glDeleteTextures(pongTexture);
        }

        sourceFramebuffer = 0;
        pingFramebuffer = 0;
        pongFramebuffer = 0;

        sourceTexture = 0;
        pingTexture = 0;
        pongTexture = 0;

        width = 0;
        height = 0;

        halfWidth = 0;
        halfHeight = 0;

        attachedDepth = 0;
    }

    private static void releasePrograms() {
        if (extractProgram != 0) {
            glDeleteProgram(extractProgram);
        }

        if (blurProgram != 0) {
            glDeleteProgram(blurProgram);
        }

        if (compositeProgram != 0) {
            glDeleteProgram(compositeProgram);
        }

        if (vao != 0) {
            glDeleteVertexArrays(vao);
        }

        if (sampler != 0) {
            glDeleteSamplers(sampler);
        }

        extractProgram = 0;
        blurProgram = 0;
        compositeProgram = 0;

        vao = 0;
        sampler = 0;
    }

    public static void reload() {
        if (!RenderSystem.isOnRenderThread()) {
            RenderSystem.recordRenderCall(
                    GercSweptGlow::reload
            );

            return;
        }

        releaseTargets();

        releasePrograms();

        failed = false;

        state = enabled
                ? "READY"
                : "DISABLED";
    }

    @SubscribeEvent
    public static void logout(
            ClientPlayerNetworkEvent.LoggingOut event
    ) {
        reload();
    }

    public static String status() {
        return "enabled=" + enabled
                + " state=" + state + " lastPass=" + lastPass
                + " screen=" + screenComposite + " lastBands=" + lastBands + " lastGain=" + lastIntensity + " lastThreshold=" + lastThreshold
                + " failed=" + failed
                + " size=" + width + "x" + height
                + " frames=" + frames
                + " rebuilds=" + rebuilds
                + " skipped=" + skipped
                + " intensity=" + profile.get(Param.INTENSITY)
                + " threshold=" + profile.get(Param.THRESHOLD)
                + " radius=" + profile.get(Param.RADIUS)
                + " iterations=" + profile.get(Param.ITERATIONS);
    }
}
