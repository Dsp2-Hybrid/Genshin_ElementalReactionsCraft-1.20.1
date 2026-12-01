package com.dsp2.genshinerc.client.render.vfx.feature.light;

import com.dsp2.genshinerc.client.render.vfx.config.VFXConfig;
import com.guhao.vix.client.compat.oculus.OculusShaderCompat;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.logging.LogUtils;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL13;
import org.lwjgl.opengl.GL14;
import org.lwjgl.opengl.GL20;
import org.lwjgl.opengl.GL30;
import org.lwjgl.system.MemoryStack;

import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

public final class AaapLightRenderer {
    private static final String VERTEX_SOURCE = """
            #version 150
            void main() {
                vec2 corner = vec2(float((gl_VertexID << 1) & 2), float(gl_VertexID & 2));
                gl_Position = vec4(corner * 2.0 - 1.0, 0.0, 1.0);
            }
            """;

    private static final String LIGHT_SOURCE = """
            #version 150
            uniform sampler2D DepthSampler;
            uniform mat4 InverseProjection;
            uniform vec2 TargetSize;
            uniform vec4 LightPosition;
            uniform vec4 LightPower;
            uniform float InnerRadius;
            out vec4 fragmentColor;

            void main() {
                float depth = texelFetch(DepthSampler, ivec2(gl_FragCoord.xy), 0).r;
                if (depth >= 1.0 || depth <= 0.0) discard;

                vec2 ndc = gl_FragCoord.xy / TargetSize * 2.0 - 1.0;
                vec4 point = InverseProjection * vec4(ndc, depth * 2.0 - 1.0, 1.0);
                if (abs(point.w) < 0.000001) discard;

                float distanceToLight = length(point.xyz / point.w - LightPosition.xyz);
                float radius = LightPosition.w;
                if (distanceToLight >= radius) discard;

                float falloff = 1.0 - smoothstep(InnerRadius, radius, distanceToLight);
                vec3 light = LightPower.rgb * falloff;
                float weight = dot(light, vec3(0.2126, 0.7152, 0.0722));
                fragmentColor = vec4(light, weight * LightPower.a);
            }
            """;

    private static final String COMPOSITE_SOURCE = """
            #version 150
            uniform sampler2D LightSampler;
            uniform int ShaderPack;
            out vec4 fragmentColor;

            void main() {
                vec4 accumulated = texelFetch(LightSampler, ivec2(gl_FragCoord.xy), 0);
                vec3 light = max(accumulated.rgb, vec3(0.0));
                float luminance = dot(light, vec3(0.2126, 0.7152, 0.0722));
                if (luminance <= 0.00001) discard;

                vec3 result;
                if (ShaderPack != 0) {
                    float ambient = clamp(accumulated.a / luminance, 0.0, 1.0);
                    float headroom = mix(0.85, 0.50, ambient);
                    float compression = mix(1.20, 2.20, ambient);
                    float peak = max(max(light.r, light.g), light.b);
                    float mapped = headroom * (1.0 - exp(-peak * compression));
                    result = light * (mapped / peak);
                } else {
                    float peak = max(max(light.r, light.g), light.b);
                    result = light * min(0.74, 0.82 / peak);
                }
                fragmentColor = vec4(result, 0.0);
            }
            """;

    private static final Matrix4f VIEW = new Matrix4f();
    private static final Matrix4f PROJECTION = new Matrix4f();
    private static Vec3 camera = Vec3.ZERO;
    private static float partial;
    private static boolean ready;
    private static int retry;
    private static int vertexArray;
    private static int accumulationFbo;
    private static int compositeFbo;
    private static int accumulationTexture;
    private static int textureWidth;
    private static int textureHeight;
    private static LightProgram lightProgram;
    private static CompositeProgram compositeProgram;

    private record LightProgram(int id, int depthSampler, int inverseProjection, int targetSize,
                                int position, int power, int innerRadius) {}

    private record CompositeProgram(int id, int sampler, int shaderPack) {}

    private record Sample(Vector3f view, float radius, float innerRadius, float r, float g, float b,
                          float ambient, double priority, int[] bounds) {}

    private AaapLightRenderer() {}

    public static boolean isActive() {
        return !OculusShaderCompat.isShadowPass();
    }

    public static void capture(PoseStack pose, Camera cam, Matrix4f projection) {
        capture(pose, cam, projection, Minecraft.getInstance().getFrameTime());
    }

    public static void capture(PoseStack pose, Camera cam, Matrix4f projection, float partialTick) {
        if (!isActive()) return;
        VIEW.set(pose.last().pose());
        PROJECTION.set(projection);
        camera = cam.getPosition();
        partial = partialTick;
        ready = true;
    }

    public static void invalidate() {
        AaapLightExtraBoost.reload();
        RenderSystem.recordRenderCall(() -> {
            retry = 0;
            releaseResources();
        });
    }

    public static void apply() {
        if (!ready || !isActive()) return;
        ready = false;
        AaapTransientLights.tick();

        Minecraft minecraft = Minecraft.getInstance();
        ClientLevel level = minecraft.level;
        if (level == null || !VFXConfig.get().aaaLightEnabled) return;
        if (retry > 0) {
            retry--;
            return;
        }

        RenderTarget main = minecraft.getMainRenderTarget();
        int width = main.width;
        int height = main.height;
        if (width <= 0 || height <= 0 || main.getDepthTextureId() <= 0 || main.getColorTextureId() <= 0) return;

        boolean shaders = OculusShaderCompat.isShaderPackActive();
        List<Sample> lights = collect(level, width, height, shaders);
        if (lights.isEmpty()) return;

        try (MemoryStack stack = MemoryStack.stackPush()) {
            var viewport = stack.mallocInt(4);
            var scissor = stack.mallocInt(4);
            var colorMask = stack.malloc(4);
            GL11.glGetIntegerv(GL11.GL_VIEWPORT, viewport);
            GL11.glGetIntegerv(GL11.GL_SCISSOR_BOX, scissor);
            GL11.glGetBooleanv(GL11.GL_COLOR_WRITEMASK, colorMask);

            int previousDraw = GL11.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING);
            int previousProgram = GL11.glGetInteger(GL20.GL_CURRENT_PROGRAM);
            int previousVao = GL11.glGetInteger(GL30.GL_VERTEX_ARRAY_BINDING);
            int previousUnit = GL11.glGetInteger(GL13.GL_ACTIVE_TEXTURE);
            int srcRgb = GL11.glGetInteger(GL14.GL_BLEND_SRC_RGB);
            int dstRgb = GL11.glGetInteger(GL14.GL_BLEND_DST_RGB);
            int srcAlpha = GL11.glGetInteger(GL14.GL_BLEND_SRC_ALPHA);
            int dstAlpha = GL11.glGetInteger(GL14.GL_BLEND_DST_ALPHA);
            int equationRgb = GL11.glGetInteger(GL20.GL_BLEND_EQUATION_RGB);
            int equationAlpha = GL11.glGetInteger(GL20.GL_BLEND_EQUATION_ALPHA);
            boolean depthTest = GL11.glIsEnabled(GL11.GL_DEPTH_TEST);
            boolean stencilTest = GL11.glIsEnabled(GL11.GL_STENCIL_TEST);
            boolean cull = GL11.glIsEnabled(GL11.GL_CULL_FACE);
            boolean scissorTest = GL11.glIsEnabled(GL11.GL_SCISSOR_TEST);
            boolean blend = GL11.glIsEnabled(GL11.GL_BLEND);

            GL13.glActiveTexture(GL13.GL_TEXTURE0);
            int previousTexture = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
            try {
                ensureResources(width, height);

                GL11.glViewport(0, 0, width, height);
                GL11.glDisable(GL11.GL_DEPTH_TEST);
                GL11.glDisable(GL11.GL_STENCIL_TEST);
                GL11.glDisable(GL11.GL_CULL_FACE);
                GL11.glDisable(GL11.GL_SCISSOR_TEST);
                GL11.glColorMask(true, true, true, true);
                GL30.glBindVertexArray(vertexArray);
                GL30.glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, accumulationFbo);
                GL30.glClearBufferfv(GL11.GL_COLOR, 0, stack.floats(0f, 0f, 0f, 0f));

                GL11.glEnable(GL11.GL_BLEND);
                GL20.glBlendEquationSeparate(GL14.GL_FUNC_ADD, GL14.GL_FUNC_ADD);
                GL14.glBlendFuncSeparate(GL11.GL_ONE, GL11.GL_ONE, GL11.GL_ONE, GL11.GL_ONE);

                GL20.glUseProgram(lightProgram.id());
                GL11.glBindTexture(GL11.GL_TEXTURE_2D, main.getDepthTextureId());
                GL20.glUniform1i(lightProgram.depthSampler(), 0);
                GL20.glUniform2f(lightProgram.targetSize(), width, height);
                GL20.glUniformMatrix4fv(lightProgram.inverseProjection(), false,
                        new Matrix4f(PROJECTION).invert().get(stack.mallocFloat(16)));

                GL11.glEnable(GL11.GL_SCISSOR_TEST);
                for (Sample light : lights) {
                    int[] box = light.bounds();
                    GL11.glScissor(box[0], box[1], box[2], box[3]);
                    GL20.glUniform4f(lightProgram.position(), light.view().x, light.view().y, light.view().z, light.radius());
                    GL20.glUniform4f(lightProgram.power(), light.r(), light.g(), light.b(), light.ambient());
                    GL20.glUniform1f(lightProgram.innerRadius(), light.innerRadius());
                    GL11.glDrawArrays(GL11.GL_TRIANGLES, 0, 3);
                }

                GL11.glDisable(GL11.GL_SCISSOR_TEST);
                GL30.glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, compositeFbo);
                GL30.glFramebufferTexture2D(GL30.GL_DRAW_FRAMEBUFFER, GL30.GL_COLOR_ATTACHMENT0,
                        GL11.GL_TEXTURE_2D, main.getColorTextureId(), 0);
                try {
                    requireCompleteFramebuffer();
                    GL11.glColorMask(true, true, true, false);
                    GL14.glBlendFuncSeparate(GL11.GL_ONE, GL11.GL_ONE_MINUS_SRC_COLOR, GL11.GL_ZERO, GL11.GL_ONE);
                    GL20.glUseProgram(compositeProgram.id());
                    GL11.glBindTexture(GL11.GL_TEXTURE_2D, accumulationTexture);
                    GL20.glUniform1i(compositeProgram.sampler(), 0);
                    GL20.glUniform1i(compositeProgram.shaderPack(), shaders ? 1 : 0);
                    GL11.glDrawArrays(GL11.GL_TRIANGLES, 0, 3);
                } finally {
                    GL30.glFramebufferTexture2D(GL30.GL_DRAW_FRAMEBUFFER, GL30.GL_COLOR_ATTACHMENT0,
                            GL11.GL_TEXTURE_2D, 0, 0);
                }
            } finally {
                GL11.glBindTexture(GL11.GL_TEXTURE_2D, previousTexture);
                GL13.glActiveTexture(previousUnit);
                GL20.glUseProgram(previousProgram);
                GL30.glBindVertexArray(previousVao);
                GL30.glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, previousDraw);
                GL11.glViewport(viewport.get(0), viewport.get(1), viewport.get(2), viewport.get(3));
                GL11.glScissor(scissor.get(0), scissor.get(1), scissor.get(2), scissor.get(3));
                GL11.glColorMask(colorMask.get(0) != 0, colorMask.get(1) != 0,
                        colorMask.get(2) != 0, colorMask.get(3) != 0);
                GL20.glBlendEquationSeparate(equationRgb, equationAlpha);
                GL14.glBlendFuncSeparate(srcRgb, dstRgb, srcAlpha, dstAlpha);
                restoreCapability(GL11.GL_DEPTH_TEST, depthTest);
                restoreCapability(GL11.GL_STENCIL_TEST, stencilTest);
                restoreCapability(GL11.GL_CULL_FACE, cull);
                restoreCapability(GL11.GL_SCISSOR_TEST, scissorTest);
                restoreCapability(GL11.GL_BLEND, blend);
            }
        } catch (RuntimeException ex) {
            LogUtils.getLogger().warn("Dynamic light pass failed", ex);
            releaseResources();
            retry = 200;
        }
    }

    private static List<Sample> collect(ClientLevel level, int width, int height, boolean shaders) {
        int limit = Math.max(0, VFXConfig.get().aaaLightMaxCount);
        if (limit == 0) return List.of();

        var sources = new ArrayList<>(AaapLightRegistry.all());
        ReactionClientVisuals.collect(sources, level, camera, partial);
        AaapEmitterLights.collect(level, camera, partial, sources);
        var result = new ArrayList<Sample>();

        for (var source : sources) {
            if (!Float.isFinite(source.radius()) || !Float.isFinite(source.intensity())
                    || !Float.isFinite(source.r()) || !Float.isFinite(source.g()) || !Float.isFinite(source.b())
                    || source.radius() < 0.05f || source.intensity() < 0.004f) continue;

            double x = source.x() - camera.x;
            double y = source.y() - camera.y;
            double z = source.z() - camera.z;
            double distance = x * x + y * y + z * z;
            float radius = Math.min(9.5f, source.radius());
            if (!Double.isFinite(distance) || distance > (52.0 + radius) * (52.0 + radius)) continue;

            Vector3f view = VIEW.transformPosition((float) x, (float) y, (float) z, new Vector3f());
            int[] box = screenBounds(view, radius, width, height);
            if (box == null) continue;

            float inner = Float.isFinite(source.innerRadius())
                    ? Mth.clamp(source.innerRadius(), 0f, radius * 0.95f) : 0f;
            float ambient = ambientLight(level, source);
            float strength = Math.min(2.9f, source.intensity());
            float gain = shaders ? Mth.lerp(ambient, 1.12f, 0.40f) : Mth.lerp(ambient, 0.96f, 0.62f);
            float power = strength * gain;
            double priority = strength * radius * radius / (4.0 + distance);
            result.add(new Sample(view, radius, inner,
                    Mth.clamp(source.r(), 0f, 1f) * power,
                    Mth.clamp(source.g(), 0f, 1f) * power,
                    Mth.clamp(source.b(), 0f, 1f) * power,
                    ambient, priority, box));
        }

        result.sort(Comparator.comparingDouble(Sample::priority).reversed());
        return result.subList(0, Math.min(result.size(), limit));
    }

    private static float ambientLight(ClientLevel level, AaapLightRegistry.Light source) {
        BlockPos pos = BlockPos.containing(source.x(), source.y(), source.z());
        float sky = Math.max(0, level.getBrightness(LightLayer.SKY, pos) - level.getSkyDarken()) / 15f;
        float block = level.getBrightness(LightLayer.BLOCK, pos) / 15f;
        float ambient = Mth.clamp(Math.max(sky, block * 0.78f), 0f, 1f);
        return ambient * ambient * (3f - 2f * ambient);
    }

    private static int[] screenBounds(Vector3f view, float radius, int width, int height) {
        float depth = -view.z;
        if (depth + radius <= 0.04f) return null;
        if (depth <= radius + 0.12f) return new int[]{0, 0, width, height};

        float margin = depth - radius;
        float cx = PROJECTION.m00() * view.x / depth - PROJECTION.m20();
        float cy = PROJECTION.m11() * view.y / depth - PROJECTION.m21();
        float rx = Math.abs(PROJECTION.m00()) * radius / margin * (1f + Math.abs(view.x) / depth);
        float ry = Math.abs(PROJECTION.m11()) * radius / margin * (1f + Math.abs(view.y) / depth);

        int left = Math.max(0, (int) Math.floor((cx - rx + 1f) * width * 0.5f) - 2);
        int right = Math.min(width, (int) Math.ceil((cx + rx + 1f) * width * 0.5f) + 2);
        int bottom = Math.max(0, (int) Math.floor((cy - ry + 1f) * height * 0.5f) - 2);
        int top = Math.min(height, (int) Math.ceil((cy + ry + 1f) * height * 0.5f) + 2);
        return right > left && top > bottom ? new int[]{left, bottom, right - left, top - bottom} : null;
    }

    private static void ensureResources(int width, int height) {
        if (lightProgram == null) {
            int id = createProgram(LIGHT_SOURCE);
            lightProgram = new LightProgram(id,
                    GL20.glGetUniformLocation(id, "DepthSampler"),
                    GL20.glGetUniformLocation(id, "InverseProjection"),
                    GL20.glGetUniformLocation(id, "TargetSize"),
                    GL20.glGetUniformLocation(id, "LightPosition"),
                    GL20.glGetUniformLocation(id, "LightPower"),
                    GL20.glGetUniformLocation(id, "InnerRadius"));
        }
        if (compositeProgram == null) {
            int id = createProgram(COMPOSITE_SOURCE);
            compositeProgram = new CompositeProgram(id,
                    GL20.glGetUniformLocation(id, "LightSampler"),
                    GL20.glGetUniformLocation(id, "ShaderPack"));
        }
        if (vertexArray == 0) vertexArray = GL30.glGenVertexArrays();
        if (accumulationFbo == 0) accumulationFbo = GL30.glGenFramebuffers();
        if (compositeFbo == 0) compositeFbo = GL30.glGenFramebuffers();
        if (accumulationTexture == 0) accumulationTexture = GL11.glGenTextures();
        if (textureWidth == width && textureHeight == height) return;

        GL11.glBindTexture(GL11.GL_TEXTURE_2D, accumulationTexture);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_NEAREST);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_NEAREST);
        GL11.glTexImage2D(GL11.GL_TEXTURE_2D, 0, GL30.GL_RGBA16F, width, height, 0,
                GL11.GL_RGBA, GL11.GL_FLOAT, (ByteBuffer) null);

        GL30.glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, accumulationFbo);
        GL30.glFramebufferTexture2D(GL30.GL_DRAW_FRAMEBUFFER, GL30.GL_COLOR_ATTACHMENT0,
                GL11.GL_TEXTURE_2D, accumulationTexture, 0);
        requireCompleteFramebuffer();
        textureWidth = width;
        textureHeight = height;
    }

    private static void requireCompleteFramebuffer() {
        int status = GL30.glCheckFramebufferStatus(GL30.GL_DRAW_FRAMEBUFFER);
        if (status != GL30.GL_FRAMEBUFFER_COMPLETE) {
            throw new IllegalStateException("Dynamic light framebuffer status: 0x" + Integer.toHexString(status));
        }
    }

    private static int createProgram(String fragmentSource) {
        int vertex = 0;
        int fragment = 0;
        int program = 0;
        boolean linked = false;
        try {
            vertex = compileShader(GL20.GL_VERTEX_SHADER, VERTEX_SOURCE);
            fragment = compileShader(GL20.GL_FRAGMENT_SHADER, fragmentSource);
            program = GL20.glCreateProgram();
            GL20.glAttachShader(program, vertex);
            GL20.glAttachShader(program, fragment);
            GL30.glBindFragDataLocation(program, 0, "fragmentColor");
            GL20.glLinkProgram(program);
            if (GL20.glGetProgrami(program, GL20.GL_LINK_STATUS) == GL11.GL_FALSE) {
                throw new IllegalStateException(GL20.glGetProgramInfoLog(program));
            }
            GL20.glDetachShader(program, vertex);
            GL20.glDetachShader(program, fragment);
            linked = true;
            return program;
        } finally {
            if (!linked && program != 0) GL20.glDeleteProgram(program);
            if (vertex != 0) GL20.glDeleteShader(vertex);
            if (fragment != 0) GL20.glDeleteShader(fragment);
        }
    }

    private static int compileShader(int type, String source) {
        int id = GL20.glCreateShader(type);
        GL20.glShaderSource(id, source);
        GL20.glCompileShader(id);
        if (GL20.glGetShaderi(id, GL20.GL_COMPILE_STATUS) == GL11.GL_FALSE) {
            String log = GL20.glGetShaderInfoLog(id);
            GL20.glDeleteShader(id);
            throw new IllegalStateException(log);
        }
        return id;
    }

    private static void releaseResources() {
        if (lightProgram != null) GL20.glDeleteProgram(lightProgram.id());
        if (compositeProgram != null) GL20.glDeleteProgram(compositeProgram.id());
        if (vertexArray != 0) GL30.glDeleteVertexArrays(vertexArray);
        if (accumulationFbo != 0) GL30.glDeleteFramebuffers(accumulationFbo);
        if (compositeFbo != 0) GL30.glDeleteFramebuffers(compositeFbo);
        if (accumulationTexture != 0) GL11.glDeleteTextures(accumulationTexture);
        lightProgram = null;
        compositeProgram = null;
        vertexArray = 0;
        accumulationFbo = 0;
        compositeFbo = 0;
        accumulationTexture = 0;
        textureWidth = 0;
        textureHeight = 0;
    }

    private static void restoreCapability(int capability, boolean enabled) {
        if (enabled) GL11.glEnable(capability);
        else GL11.glDisable(capability);
    }
}
