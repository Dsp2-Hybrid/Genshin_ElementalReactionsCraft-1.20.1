package com.dsp2.genshinerc.client.render.vfx.feature.light;

import com.dsp2.genshinerc.client.render.vfx.config.VFXConfig;
import com.dsp2.genshinerc.mixin.client.render.vfx.VanillaLightTextureAccess;
import com.guhao.vix.client.compat.oculus.OculusShaderCompat;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.logging.LogUtils;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL13;
import org.lwjgl.opengl.GL14;
import org.lwjgl.opengl.GL20;
import org.lwjgl.opengl.GL30;
import org.lwjgl.opengl.GL31;
import org.lwjgl.opengl.GL33;
import org.lwjgl.system.MemoryStack;

import java.io.IOException;
import java.lang.reflect.Method;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

@SuppressWarnings({"deprecation", "removal"})
@Mod.EventBusSubscriber(modid = "genshinerc", value = Dist.CLIENT)
public final class AaapLightRenderer {
    private static final int BATCH = 64;
    private static final Matrix4f VIEW = new Matrix4f();
    private static final Matrix4f PROJECTION = new Matrix4f();
    private static final AaapLightExtraBoost.Scale VANILLA_DEFAULT = new AaapLightExtraBoost.Scale(0f, 1f);
    private static Vec3 camera = Vec3.ZERO;
    private static float partial;
    private static int lightmap;
    private static boolean captured;
    private static boolean shaderPack;
    private static boolean packDepthReady;
    private static int retry;
    private static int vao;
    private static int accumulationFbo;
    private static int sceneFbo;
    private static int accumulationTex;
    private static int sceneTex;
    private static int packDepthTex;
    private static int packWidth;
    private static int packHeight;
    private static int bufferWidth;
    private static int bufferHeight;
    private static LightProgram light;
    private static CompositeProgram composite;

    private record LightProgram(int id, int depth, int size, int projection, int inverseProjection,
                                int bounds, int position, int power, int core, int mode) {}
    private record CompositeProgram(int id, int accumulation, int scene, int lightmap, int mode) {}
    private record Sample(Vector3f at, float radius, float inner, float r, float g, float b,
                          float ambient, float score, int[] bounds) {}

    private AaapLightRenderer() {}

    public static boolean isActive() {
        try {
            if (OculusShaderCompat.isShadowPass()) return false;
        } catch (RuntimeException | LinkageError ignored) {
        }
        return !Iris.test(Iris.SHADOW);
    }

    private static boolean useShaderPack() {
        try {
            if (OculusShaderCompat.isShaderPackActive()) return true;
        } catch (RuntimeException | LinkageError ignored) {
        }
        return Iris.test(Iris.PACK);
    }

    private static final class Iris {
        private static final Object API = find();
        private static final Method SHADOW = method("isRenderingShadowPass");
        private static final Method PACK = method("isShaderPackInUse");

        private static Object find() {
            for (String type : new String[]{"net.irisshaders.iris.api.v0.IrisApi", "net.coderbot.iris.api.v0.IrisApi"}) {
                try {
                    return Class.forName(type).getMethod("getInstance").invoke(null);
                } catch (ReflectiveOperationException | RuntimeException | LinkageError ignored) {
                }
            }
            return null;
        }

        private static Method method(String name) {
            if (API == null) return null;
            try {
                return API.getClass().getMethod(name);
            } catch (ReflectiveOperationException | RuntimeException | LinkageError ignored) {
                return null;
            }
        }

        private static boolean test(Method method) {
            if (method == null) return false;
            try {
                return Boolean.TRUE.equals(method.invoke(API));
            } catch (ReflectiveOperationException | RuntimeException | LinkageError ignored) {
                return false;
            }
        }
    }

    public static void capture(PoseStack pose, Camera cam, Matrix4f projection) {
        capture(pose, cam, projection, Minecraft.getInstance().getFrameTime(), null);
    }

    public static void capture(PoseStack pose, Camera cam, Matrix4f projection, float partialTick) {
        capture(pose, cam, projection, partialTick, null);
    }

    public static void capture(PoseStack pose, Camera cam, Matrix4f projection, float partialTick, LightTexture nativeLightmap) {
        if (!isActive()) return;
        VIEW.set(pose.last().pose());
        PROJECTION.set(projection);
        camera = cam.getPosition();
        partial = Mth.clamp(partialTick, 0f, 1f);
        shaderPack = useShaderPack();
        lightmap = nativeLightmap instanceof VanillaLightTextureAccess access ? access.genshinerc$getLightmap().getId() : 0;
        packDepthReady = false;
        captured = true;
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void captureTerrain(RenderLevelStageEvent event) {
        var stage = event.getStage();
        if (!captured || !shaderPack || !isActive() || retry > 0 || !VFXConfig.get().aaaLightEnabled
                || VFXConfig.get().aaaLightMaxCount <= 0) return;
        if (stage != RenderLevelStageEvent.Stage.AFTER_CUTOUT_BLOCKS
                && stage != RenderLevelStageEvent.Stage.AFTER_ENTITIES) return;

        try (MemoryStack stack = MemoryStack.stackPush()) {
            var viewport = stack.mallocInt(4);
            GL11.glGetIntegerv(GL11.GL_VIEWPORT, viewport);
            int x = viewport.get(0), y = viewport.get(1);
            int width = viewport.get(2), height = viewport.get(3);
            if (x != 0 || y != 0 || width < 16 || height < 16 || GL11.glGetInteger(GL11.GL_DEPTH_BITS) == 0
                    || GL11.glGetInteger(GL13.GL_SAMPLE_BUFFERS) != 0) return;

            int draw = GL11.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING);
            int read = GL11.glGetInteger(GL30.GL_READ_FRAMEBUFFER_BINDING);
            int texture = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
            try {
                GL30.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, draw);
                if (GL30.glCheckFramebufferStatus(GL30.GL_READ_FRAMEBUFFER) != GL30.GL_FRAMEBUFFER_COMPLETE) return;
                if (packDepthTex == 0) packDepthTex = GL11.glGenTextures();
                GL11.glBindTexture(GL11.GL_TEXTURE_2D, packDepthTex);
                if (packWidth != width || packHeight != height) {
                    texture(GL30.GL_DEPTH_COMPONENT32F, GL11.GL_DEPTH_COMPONENT, width, height);
                    packWidth = width;
                    packHeight = height;
                }
                GL11.glCopyTexSubImage2D(GL11.GL_TEXTURE_2D, 0, 0, 0, x, y, width, height);
                packDepthReady = true;
            } finally {
                GL30.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, read);
                GL11.glBindTexture(GL11.GL_TEXTURE_2D, texture);
            }
        }
    }

    public static void invalidate() {
        AaapLightExtraBoost.reload();
        RenderSystem.recordRenderCall(() -> {
            retry = 0;
            release();
        });
    }

    public static void apply() {
        if (!captured || !isActive()) return;
        captured = false;
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        if (level == null || !VFXConfig.get().aaaLightEnabled) return;
        if (retry > 0) {
            retry--;
            return;
        }

        var main = mc.getMainRenderTarget();
        int width = main.width, height = main.height;
        int depth = shaderPack && packDepthReady ? packDepthTex : main.getDepthTextureId();
        int limit = Mth.clamp(VFXConfig.get().aaaLightMaxCount, 0, 128);
        if (limit == 0 || width <= 0 || height <= 0 || depth <= 0 || main.getColorTextureId() <= 0) return;

        int mode = shaderPack ? 1 : lightmap != 0
                && AaapLightExtraBoost.scale("classic.vanilla", VANILLA_DEFAULT).intensity() > 0f ? 2 : 0;
        List<Sample> samples = collect(level, width, height, limit);
        if (samples.isEmpty()) return;

        try (MemoryStack stack = MemoryStack.stackPush()) {
            GlState saved = new GlState(stack);
            try {
                ensureResources(width, height);
                GL11.glViewport(0, 0, width, height);
                GL11.glDisable(GL11.GL_DEPTH_TEST);
                GL11.glDisable(GL11.GL_STENCIL_TEST);
                GL11.glDisable(GL11.GL_SCISSOR_TEST);
                GL11.glDisable(GL11.GL_CULL_FACE);
                GL11.glDisable(GL30.GL_FRAMEBUFFER_SRGB);
                GL11.glColorMask(true, true, true, true);
                GL30.glBindVertexArray(vao);

                GL30.glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, accumulationFbo);
                GL30.glClearBufferfv(GL11.GL_COLOR, 0, stack.floats(0f, 0f, 0f, 0f));
                GL11.glEnable(GL11.GL_BLEND);
                int equation = mode == 2 ? GL14.GL_MAX : GL14.GL_FUNC_ADD;
                GL20.glBlendEquationSeparate(equation, equation);
                GL14.glBlendFuncSeparate(GL11.GL_ONE, GL11.GL_ONE, GL11.GL_ONE, GL11.GL_ONE);

                GL20.glUseProgram(light.id());
                bind(0, depth);
                GL20.glUniform1i(light.depth(), 0);
                GL20.glUniform1i(light.mode(), mode);
                GL20.glUniform2f(light.size(), width, height);
                GL20.glUniformMatrix4fv(light.projection(), false, PROJECTION.get(stack.mallocFloat(16)));
                GL20.glUniformMatrix4fv(light.inverseProjection(), false,
                        new Matrix4f(PROJECTION).invert().get(stack.mallocFloat(16)));
                drawLights(stack, samples, width, height);

                GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER, sceneFbo);
                attach(main.getColorTextureId());
                try {
                    checkFramebuffer();
                    GL11.glReadBuffer(GL30.GL_COLOR_ATTACHMENT0);
                    bind(1, sceneTex);
                    GL11.glCopyTexSubImage2D(GL11.GL_TEXTURE_2D, 0, 0, 0, 0, 0, width, height);

                    GL11.glDisable(GL11.GL_BLEND);
                    GL11.glColorMask(true, true, true, false);
                    GL20.glUseProgram(composite.id());
                    bind(0, accumulationTex);
                    bind(2, mode == 2 ? lightmap : 0);
                    GL20.glUniform1i(composite.accumulation(), 0);
                    GL20.glUniform1i(composite.scene(), 1);
                    GL20.glUniform1i(composite.lightmap(), 2);
                    GL20.glUniform1i(composite.mode(), mode);
                    GL11.glDrawArrays(GL11.GL_TRIANGLES, 0, 3);
                } finally {
                    attach(0);
                }
            } finally {
                saved.restore();
            }
        } catch (IOException | RuntimeException ex) {
            LogUtils.getLogger().warn("GenshinERC point light render pass failed", ex);
            release();
            retry = 200;
        }
    }

    private static void bind(int unit, int texture) {
        GL13.glActiveTexture(GL13.GL_TEXTURE0 + unit);
        GL33.glBindSampler(unit, 0);
        GL11.glBindTexture(GL11.GL_TEXTURE_2D, texture);
    }

    private static void drawLights(MemoryStack stack, List<Sample> lights, int width, int height) {
        var bounds = stack.mallocFloat(BATCH * 4);
        var positions = stack.mallocFloat(BATCH * 4);
        var powers = stack.mallocFloat(BATCH * 4);
        var cores = stack.mallocFloat(BATCH);
        float pixelX = 2f / width, pixelY = 2f / height;
        for (int start = 0; start < lights.size(); start += BATCH) {
            int count = Math.min(BATCH, lights.size() - start);
            bounds.clear();
            positions.clear();
            powers.clear();
            cores.clear();
            for (int i = 0; i < count; i++) {
                var sample = lights.get(start + i);
                int[] box = sample.bounds();
                bounds.put(box[0] * pixelX - 1f).put(box[1] * pixelY - 1f)
                        .put(box[2] * pixelX - 1f).put(box[3] * pixelY - 1f);
                positions.put(sample.at().x).put(sample.at().y).put(sample.at().z).put(sample.radius());
                powers.put(sample.r()).put(sample.g()).put(sample.b()).put(sample.ambient());
                cores.put(sample.inner());
            }
            GL20.glUniform4fv(light.bounds(), bounds.flip());
            GL20.glUniform4fv(light.position(), positions.flip());
            GL20.glUniform4fv(light.power(), powers.flip());
            GL20.glUniform1fv(light.core(), cores.flip());
            GL31.glDrawArraysInstanced(GL11.GL_TRIANGLE_STRIP, 0, 4, count);
        }
    }

    private static List<Sample> collect(ClientLevel level, int width, int height, int limit) {
        var sources = new ArrayList<AaapLightRegistry.Light>();
        ReactionClientVisuals.collect(sources, level, camera, partial);
        AaapEmitterLights.collect(level, camera, partial, sources);
        AaapTransientLights.collect(level, partial, sources);
        sources.addAll(AaapLightRegistry.all());

        float sky = level.dimensionType().hasSkyLight()
                ? 0.055f + 0.945f * smooth(Mth.cos(level.getTimeOfDay(partial) * 6.2831855f) * 1.25f + 0.34f) : 0f;
        sky *= (1f - 0.37f * level.getRainLevel(partial)) * (1f - 0.20f * level.getThunderLevel(partial));
        var pos = new BlockPos.MutableBlockPos();
        var result = new ArrayList<Sample>(sources.size());

        for (var source : sources) {
            if (!Float.isFinite(source.intensity()) || source.intensity() <= 0.0001f
                    || !Float.isFinite(source.radius()) || source.radius() < 0.05f
                    || !Float.isFinite(source.r()) || !Float.isFinite(source.g()) || !Float.isFinite(source.b())) continue;

            double x = source.x() - camera.x, y = source.y() - camera.y, z = source.z() - camera.z;
            double distance = x * x + y * y + z * z;
            if (!Double.isFinite(distance) || distance > 112 * 112) continue;

            float radius = Math.min(24f, source.radius());
            var view = VIEW.transformPosition((float) x, (float) y, (float) z, new Vector3f());
            int[] box = screenBounds(view, radius, width, height);
            if (box == null) continue;

            float r = linear(source.r()), g = linear(source.g()), b = linear(source.b());
            float peak = Math.max(r, Math.max(g, b));
            if (peak <= 0.000001f) continue;
            float ambient = environment(level, source, sky, pos);
            float basePower = Math.min(8f, source.intensity()) * Mth.lerp(ambient, 1.12f, 0.55f);
            float power = basePower / peak;
            float inner = Float.isFinite(source.innerRadius()) ? Mth.clamp(source.innerRadius(), 0f, radius * 0.40f) : 0f;
            float score = basePower * radius * (float) (0.48 + 4.8 / Math.sqrt(4.0 + distance));
            result.add(new Sample(view, radius, inner, r * power, g * power, b * power, ambient, score, box));
        }
        if (result.size() <= limit) return result;
        result.sort(Comparator.comparingDouble(Sample::score).reversed()
                .thenComparingDouble(sample -> sample.at().x).thenComparingDouble(sample -> sample.at().y)
                .thenComparingDouble(sample -> sample.at().z));
        return result.subList(0, limit);
    }

    private static float environment(ClientLevel level, AaapLightRegistry.Light source, float daylight,
                                     BlockPos.MutableBlockPos pos) {
        double x = source.x() - 0.5, y = source.y() - 0.5, z = source.z() - 0.5;
        int ix = Mth.floor(x), iy = Mth.floor(y), iz = Mth.floor(z);
        float fx = (float) (x - ix), fy = (float) (y - iy), fz = (float) (z - iz);
        float result = 0f;
        for (int i = 0; i < 8; i++) {
            int dx = i & 1, dy = i >> 1 & 1, dz = i >> 2 & 1;
            pos.set(ix + dx, iy + dy, iz + dz);
            float sky = level.getBrightness(LightLayer.SKY, pos) / 15f;
            float block = level.getBrightness(LightLayer.BLOCK, pos) / 15f;
            float existing = 1f - (1f - sky * sky * daylight) * (1f - 0.65f * block * block);
            result += existing * (dx == 0 ? 1f - fx : fx) * (dy == 0 ? 1f - fy : fy) * (dz == 0 ? 1f - fz : fz);
        }
        return Mth.clamp(result, 0f, 1f);
    }

    private static float smooth(float x) {
        float u = Mth.clamp(x, 0f, 1f);
        return u * u * (3f - 2f * u);
    }

    private static float linear(float value) {
        float x = Mth.clamp(value, 0f, 1f);
        return x <= 0.04045f ? x / 12.92f : (float) Math.pow((x + 0.055f) / 1.055f, 2.4);
    }

    private static int[] screenBounds(Vector3f view, float radius, int width, int height) {
        float depth = -view.z;
        if (depth + radius <= 0.025f) return null;
        if (depth <= radius + 0.10f) return new int[]{0, 0, width, height};

        float near = depth - radius;
        float cx = PROJECTION.m00() * view.x / depth - PROJECTION.m20();
        float cy = PROJECTION.m11() * view.y / depth - PROJECTION.m21();
        float rx = Math.abs(PROJECTION.m00()) * radius / near * (1f + Math.abs(view.x) / depth);
        float ry = Math.abs(PROJECTION.m11()) * radius / near * (1f + Math.abs(view.y) / depth);
        int left = Math.max(0, (int) Math.floor((cx - rx + 1f) * width * 0.5f) - 2);
        int right = Math.min(width, (int) Math.ceil((cx + rx + 1f) * width * 0.5f) + 2);
        int bottom = Math.max(0, (int) Math.floor((cy - ry + 1f) * height * 0.5f) - 2);
        int top = Math.min(height, (int) Math.ceil((cy + ry + 1f) * height * 0.5f) + 2);
        return right > left && top > bottom ? new int[]{left, bottom, right, top} : null;
    }

    private static void ensureResources(int width, int height) throws IOException {
        if (light == null) {
            int id = program("bounds.vsh", "irradiance.fsh");
            light = new LightProgram(id, uniform(id, "DepthSampler"), uniform(id, "TargetSize"),
                    uniform(id, "Projection"), uniform(id, "InverseProjection"), uniform(id, "LightBounds[0]"),
                    uniform(id, "LightPosition[0]"), uniform(id, "LightPower[0]"), uniform(id, "InnerRadius[0]"),
                    uniform(id, "Mode"));
        }
        if (composite == null) {
            int id = program("screen.vsh", "composite.fsh");
            composite = new CompositeProgram(id, uniform(id, "LightSampler"), uniform(id, "SceneSampler"),
                    uniform(id, "VanillaLightmap"), uniform(id, "Mode"));
        }
        if (vao == 0) vao = GL30.glGenVertexArrays();
        if (accumulationFbo == 0) accumulationFbo = GL30.glGenFramebuffers();
        if (sceneFbo == 0) sceneFbo = GL30.glGenFramebuffers();
        if (accumulationTex == 0) accumulationTex = GL11.glGenTextures();
        if (sceneTex == 0) sceneTex = GL11.glGenTextures();
        if (width == bufferWidth && height == bufferHeight) return;

        bind(0, sceneTex);
        texture(GL30.GL_RGBA16F, GL11.GL_RGBA, width, height);
        bind(0, accumulationTex);
        texture(GL30.GL_RGBA16F, GL11.GL_RGBA, width, height);
        GL30.glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, accumulationFbo);
        attach(accumulationTex);
        checkFramebuffer();
        bufferWidth = width;
        bufferHeight = height;
    }

    private static void texture(int internal, int format, int width, int height) {
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_NEAREST);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_NEAREST);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_S, GL13.GL_CLAMP_TO_EDGE);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_T, GL13.GL_CLAMP_TO_EDGE);
        GL11.glTexImage2D(GL11.GL_TEXTURE_2D, 0, internal, width, height, 0, format, GL11.GL_FLOAT, (ByteBuffer) null);
    }

    private static void attach(int texture) {
        GL30.glFramebufferTexture2D(GL30.GL_DRAW_FRAMEBUFFER, GL30.GL_COLOR_ATTACHMENT0, GL11.GL_TEXTURE_2D, texture, 0);
    }

    private static void checkFramebuffer() {
        int status = GL30.glCheckFramebufferStatus(GL30.GL_DRAW_FRAMEBUFFER);
        if (status != GL30.GL_FRAMEBUFFER_COMPLETE) throw new IllegalStateException("Framebuffer status: " + status);
    }

    private static int uniform(int id, String name) {
        return GL20.glGetUniformLocation(id, name);
    }

    private static int program(String vertexFile, String fragmentFile) throws IOException {
        String vertexSource = source(vertexFile);
        String fragmentSource = source(fragmentFile);
        int vertex = 0, fragment = 0, program = 0;
        boolean linked = false;
        try {
            vertex = compile(GL20.GL_VERTEX_SHADER, vertexSource);
            fragment = compile(GL20.GL_FRAGMENT_SHADER, fragmentSource);
            program = GL20.glCreateProgram();
            GL20.glAttachShader(program, vertex);
            GL20.glAttachShader(program, fragment);
            GL30.glBindFragDataLocation(program, 0, "fragmentColor");
            GL20.glLinkProgram(program);
            if (GL20.glGetProgrami(program, GL20.GL_LINK_STATUS) == GL11.GL_FALSE) {
                throw new IllegalStateException(GL20.glGetProgramInfoLog(program));
            }
            linked = true;
            return program;
        } finally {
            if (vertex != 0) GL20.glDeleteShader(vertex);
            if (fragment != 0) GL20.glDeleteShader(fragment);
            if (!linked && program != 0) GL20.glDeleteProgram(program);
        }
    }

    private static String source(String name) throws IOException {
        var path = new ResourceLocation("genshinerc", "shaders/gerc_point_light/" + name);
        try (var stream = Minecraft.getInstance().getResourceManager().getResourceOrThrow(path).open()) {
            return new String(stream.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    private static int compile(int type, String source) {
        int id = GL20.glCreateShader(type);
        GL20.glShaderSource(id, source);
        GL20.glCompileShader(id);
        if (GL20.glGetShaderi(id, GL20.GL_COMPILE_STATUS) == GL11.GL_FALSE) {
            String message = GL20.glGetShaderInfoLog(id);
            GL20.glDeleteShader(id);
            throw new IllegalStateException(message);
        }
        return id;
    }

    private static void release() {
        if (light != null) GL20.glDeleteProgram(light.id());
        if (composite != null) GL20.glDeleteProgram(composite.id());
        if (vao != 0) GL30.glDeleteVertexArrays(vao);
        if (accumulationFbo != 0) GL30.glDeleteFramebuffers(accumulationFbo);
        if (sceneFbo != 0) GL30.glDeleteFramebuffers(sceneFbo);
        if (accumulationTex != 0) GL11.glDeleteTextures(accumulationTex);
        if (sceneTex != 0) GL11.glDeleteTextures(sceneTex);
        if (packDepthTex != 0) GL11.glDeleteTextures(packDepthTex);
        light = null;
        composite = null;
        vao = accumulationFbo = sceneFbo = accumulationTex = sceneTex = packDepthTex = 0;
        bufferWidth = bufferHeight = packWidth = packHeight = 0;
        packDepthReady = false;
    }

    private static final class GlState {
        private static final int[] CAPS = {
                GL11.GL_DEPTH_TEST, GL11.GL_STENCIL_TEST, GL11.GL_SCISSOR_TEST,
                GL11.GL_CULL_FACE, GL11.GL_BLEND, GL30.GL_FRAMEBUFFER_SRGB
        };

        private final boolean[] capabilities = new boolean[CAPS.length];
        private final int[] viewport = new int[4];
        private final boolean[] mask = new boolean[4];
        private final int[] textures = new int[3];
        private final int[] samplers = new int[3];
        private final int draw = GL11.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING);
        private final int read = GL11.glGetInteger(GL30.GL_READ_FRAMEBUFFER_BINDING);
        private final int program = GL11.glGetInteger(GL20.GL_CURRENT_PROGRAM);
        private final int vao = GL11.glGetInteger(GL30.GL_VERTEX_ARRAY_BINDING);
        private final int unit = GL11.glGetInteger(GL13.GL_ACTIVE_TEXTURE);
        private final int srcRgb = GL11.glGetInteger(GL14.GL_BLEND_SRC_RGB);
        private final int dstRgb = GL11.glGetInteger(GL14.GL_BLEND_DST_RGB);
        private final int srcAlpha = GL11.glGetInteger(GL14.GL_BLEND_SRC_ALPHA);
        private final int dstAlpha = GL11.glGetInteger(GL14.GL_BLEND_DST_ALPHA);
        private final int eqRgb = GL11.glGetInteger(GL20.GL_BLEND_EQUATION_RGB);
        private final int eqAlpha = GL11.glGetInteger(GL20.GL_BLEND_EQUATION_ALPHA);

        GlState(MemoryStack stack) {
            for (int i = 0; i < CAPS.length; i++) capabilities[i] = GL11.glIsEnabled(CAPS[i]);
            var rect = stack.mallocInt(4);
            var flags = stack.malloc(4);
            GL11.glGetIntegerv(GL11.GL_VIEWPORT, rect);
            GL11.glGetBooleanv(GL11.GL_COLOR_WRITEMASK, flags);
            for (int i = 0; i < 4; i++) {
                viewport[i] = rect.get(i);
                mask[i] = flags.get(i) != 0;
            }
            for (int i = 0; i < textures.length; i++) {
                GL13.glActiveTexture(GL13.GL_TEXTURE0 + i);
                textures[i] = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
                samplers[i] = GL11.glGetInteger(GL33.GL_SAMPLER_BINDING);
            }
            GL13.glActiveTexture(unit);
        }

        void restore() {
            for (int i = 0; i < textures.length; i++) {
                GL13.glActiveTexture(GL13.GL_TEXTURE0 + i);
                GL11.glBindTexture(GL11.GL_TEXTURE_2D, textures[i]);
                GL33.glBindSampler(i, samplers[i]);
            }
            GL13.glActiveTexture(unit);
            GL30.glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, draw);
            GL30.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, read);
            GL20.glUseProgram(program);
            GL30.glBindVertexArray(vao);
            GL11.glViewport(viewport[0], viewport[1], viewport[2], viewport[3]);
            GL11.glColorMask(mask[0], mask[1], mask[2], mask[3]);
            GL20.glBlendEquationSeparate(eqRgb, eqAlpha);
            GL14.glBlendFuncSeparate(srcRgb, dstRgb, srcAlpha, dstAlpha);
            for (int i = 0; i < CAPS.length; i++) {
                if (capabilities[i]) GL11.glEnable(CAPS[i]);
                else GL11.glDisable(CAPS[i]);
            }
        }
    }
}
