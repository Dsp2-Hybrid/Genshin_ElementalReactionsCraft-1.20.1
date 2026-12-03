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
import org.lwjgl.system.MemoryStack;

import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import org.lwjgl.opengl.GL31;

@Mod.EventBusSubscriber(modid = "genshinerc", value = Dist.CLIENT)
public final class AaapLightRenderer {
    private static final int MAX_BATCH_SIZE = 64;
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
    private static int terrainTexture;
    private static int terrainWidth;
    private static int terrainHeight;
    private static boolean terrainReady;
    private static int sceneTexture;
    private static int textureWidth;
    private static int textureHeight;
    private static LightProgram lightProgram;
    private static CompositeProgram compositeProgram;

    private record LightProgram(int id, int depthSampler, int terrainSampler, int hasTerrain,
                                int inverseProjection, int targetSize, int bounds, int position,
                                int power, int innerRadius) {}

    private record CompositeProgram(int id, int sampler, int sceneSampler) {}

    private record Sample(Vector3f view, float radius, float innerRadius, float r, float g, float b,
                          float ambient, int[] bounds) {}

    private static final String QUAD_VERTEX = """
            #version 150
            uniform vec4 LightBounds[64];
            flat out int lightIndex;

            void main() {
                lightIndex = gl_InstanceID;
                vec4 bounds = LightBounds[lightIndex];
                vec2 corner = vec2(float(gl_VertexID & 1), float((gl_VertexID >> 1) & 1));
                gl_Position = vec4(mix(bounds.xy, bounds.zw, corner), 0.0, 1.0);
            }
            """;

    private static final String SCREEN_VERTEX = """
            #version 150
            void main() {
                vec2 corner = vec2(float((gl_VertexID << 1) & 2), float(gl_VertexID & 2));
                gl_Position = vec4(corner * 2.0 - 1.0, 0.0, 1.0);
            }
            """;

    private static final String LIGHT_SOURCE = """
            #version 150
            uniform sampler2D DepthSampler;
            uniform sampler2D TerrainSampler;
            uniform int HasTerrain;
            uniform mat4 InverseProjection;
            uniform vec2 TargetSize;
            uniform vec4 LightPosition[64];
            uniform vec4 LightPower[64];
            uniform float InnerRadius[64];
            flat in int lightIndex;
            out vec4 fragmentColor;

            bool validDepth(float depth) {
                return depth > 0.0 && depth < 1.0;
            }

            vec3 reconstruct(ivec2 pixel, float depth) {
                vec2 ndc = (vec2(pixel) + 0.5) / TargetSize * 2.0 - 1.0;
                vec4 p = InverseProjection * vec4(ndc, depth * 2.0 - 1.0, 1.0);
                return p.xyz / p.w;
            }

            vec3 tangentAt(sampler2D depthTexture, ivec2 pixel, ivec2 axis, vec3 point) {
                ivec2 edge = ivec2(TargetSize) - ivec2(1);
                ivec2 low = clamp(pixel - axis, ivec2(0), edge);
                ivec2 high = clamp(pixel + axis, ivec2(0), edge);
                float lo = texelFetch(depthTexture, low, 0).r;
                float hi = texelFetch(depthTexture, high, 0).r;
                float reach = max(0.09, abs(point.z) * 0.028);
                vec3 a = vec3(0.0);
                vec3 b = vec3(0.0);

                if (any(notEqual(low, pixel)) && validDepth(lo)) {
                    a = point - reconstruct(low, lo);
                    a *= 1.0 - smoothstep(reach * 0.20, reach, length(a));
                }
                if (any(notEqual(high, pixel)) && validDepth(hi)) {
                    b = reconstruct(high, hi) - point;
                    b *= 1.0 - smoothstep(reach * 0.20, reach, length(b));
                }
                return a + b;
            }

            float smoother(float x) {
                return x * x * x * (x * (x * 6.0 - 15.0) + 10.0);
            }

            void main() {
                ivec2 pixel = ivec2(gl_FragCoord.xy);
                float depth = texelFetch(DepthSampler, pixel, 0).r;
                bool terrain = !validDepth(depth) && HasTerrain != 0;
                if (terrain) depth = texelFetch(TerrainSampler, pixel, 0).r;
                if (!validDepth(depth)) discard;

                vec4 source = LightPosition[lightIndex];
                vec4 power = LightPower[lightIndex];
                vec3 point = reconstruct(pixel, depth);
                vec3 ray = source.xyz - point;
                float distanceToLight = length(ray);
                if (distanceToLight >= source.w) discard;

                float inner = InnerRadius[lightIndex];
                float reach = clamp((distanceToLight - inner) / max(0.01, source.w - inner), 0.0, 1.0);
                float tail = 1.0 - smoother(clamp((reach - 0.16) / 0.84, 0.0, 1.0));
                float falloff = tail / (1.0 + 4.2 * reach * reach);

                vec3 dx = terrain ? tangentAt(TerrainSampler, pixel, ivec2(1, 0), point)
                                  : tangentAt(DepthSampler, pixel, ivec2(1, 0), point);
                vec3 dy = terrain ? tangentAt(TerrainSampler, pixel, ivec2(0, 1), point)
                                  : tangentAt(DepthSampler, pixel, ivec2(0, 1), point);
                vec3 normal = cross(dx, dy);
                float normalLength = length(normal);
                float facing = 0.86;
                if (normalLength > 1e-9) {
                    normal /= normalLength;
                    if (dot(normal, -point) < 0.0) normal = -normal;
                    float cosine = dot(normal, ray) / max(distanceToLight, 0.12);
                    float footprint = max(0.002, abs(point.z) * 0.0011);
                    float confidence = smoothstep(footprint * 0.2, footprint, min(length(dx), length(dy)));
                    float directional = mix(0.70, 1.07, smoothstep(-0.62, 0.88, cosine));
                    facing = mix(facing, directional, confidence);
                }

                vec3 energy = power.rgb * (falloff * facing);
                float weight = dot(energy, vec3(0.33333333));
                fragmentColor = vec4(energy, weight * power.a);
            }
            """;

    private static final String COMPOSITE_SOURCE = """
            #version 150
            uniform sampler2D LightSampler;
            uniform sampler2D SceneSampler;
            out vec4 fragmentColor;

            vec3 toLinear(vec3 color) {
                return mix(color / 12.92, pow((color + 0.055) / 1.055, vec3(2.4)), step(vec3(0.04045), color));
            }

            vec3 toDisplay(vec3 color) {
                color = max(color, vec3(0.0));
                return mix(color * 12.92, 1.055 * pow(color, vec3(1.0 / 2.4)) - 0.055, step(vec3(0.0031308), color));
            }

            void main() {
                ivec2 pixel = ivec2(gl_FragCoord.xy);
                vec4 accumulated = texelFetch(LightSampler, pixel, 0);
                vec3 energy = max(accumulated.rgb, vec3(0.0));
                float peak = max(energy.r, max(energy.g, energy.b));
                if (peak <= 0.000001) discard;

                vec3 scene = texelFetch(SceneSampler, pixel, 0).rgb;
                vec3 displayBase = clamp(scene, 0.0, 1.0);
                vec3 material = toLinear(displayBase);
                float luminance = dot(material, vec3(0.2126, 0.7152, 0.0722));
                float day = clamp(accumulated.a / max(dot(energy, vec3(0.33333333)), 0.000001), 0.0, 1.0);
                float shadows = 1.0 - smoothstep(0.012, 0.30, luminance);
                float highlights = smoothstep(0.16, 0.82, luminance);

                float ceiling = mix(0.36, 0.145, day) * mix(1.0, 0.56, highlights);
                float rate = mix(1.65, 0.94, day) * (1.0 + shadows * mix(0.65, 0.25, day));
                float exposure = ceiling * (1.0 - exp(-min(30.0, peak * rate)));
                vec3 hue = energy / peak;
                vec3 reflectance = 0.34 + 0.66 * sqrt(material);
                float surface = 0.48 + 0.52 * sqrt(luminance);
                vec3 illumination = hue * exposure * mix(reflectance, vec3(surface), 0.66);
                vec3 lit = material + (vec3(1.0) - material) * illumination;
                vec3 delta = max(toDisplay(lit) - displayBase, vec3(0.0));
                fragmentColor = vec4(scene + delta, 1.0);
            }
            """;

    private AaapLightRenderer() {}

    public static boolean isActive() {
        return !OculusShaderCompat.isShadowPass() && !IrisStatus.test(IrisStatus.SHADOW);
    }

    private static boolean shaderPackActive() {
        return OculusShaderCompat.isShaderPackActive() || IrisStatus.test(IrisStatus.PACK);
    }

    private static final class IrisStatus {
        private static final String[] TYPES = {
                "net.irisshaders.iris.api.v0.IrisApi", "net.coderbot.iris.api.v0.IrisApi"
        };
        private static final Object INSTANCE = findApi();
        private static final java.lang.reflect.Method PACK = findMethod("isShaderPackInUse");
        private static final java.lang.reflect.Method SHADOW = findMethod("isRenderingShadowPass");

        private static Object findApi() {
            for (String type : TYPES) {
                try {
                    return Class.forName(type).getMethod("getInstance").invoke(null);
                } catch (ReflectiveOperationException | RuntimeException | LinkageError ignored) {
                }
            }
            return null;
        }

        private static java.lang.reflect.Method findMethod(String name) {
            if (INSTANCE == null) return null;
            for (String type : TYPES) {
                try {
                    Class<?> api = Class.forName(type);
                    if (api.isInstance(INSTANCE)) return api.getMethod(name);
                } catch (ReflectiveOperationException | RuntimeException | LinkageError ignored) {
                }
            }
            return null;
        }

        private static boolean test(java.lang.reflect.Method method) {
            if (method == null) return false;
            try {
                return Boolean.TRUE.equals(method.invoke(INSTANCE));
            } catch (ReflectiveOperationException | RuntimeException | LinkageError ignored) {
                return false;
            }
        }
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
        terrainReady = false;
        ready = true;
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void captureTerrain(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_CUTOUT_BLOCKS
                || !ready || !isActive() || !shaderPackActive()
                || retry > 0 || !VFXConfig.get().aaaLightEnabled || VFXConfig.get().aaaLightMaxCount <= 0) return;
        RenderTarget main = Minecraft.getInstance().getMainRenderTarget();
        int width = main.width;
        int height = main.height;
        if (width <= 0 || height <= 0) return;

        try (MemoryStack stack = MemoryStack.stackPush()) {
            var viewport = stack.mallocInt(4);
            GL11.glGetIntegerv(GL11.GL_VIEWPORT, viewport);
            if (viewport.get(0) != 0 || viewport.get(1) != 0 || viewport.get(2) != width || viewport.get(3) != height
                    || GL11.glGetInteger(GL11.GL_DEPTH_BITS) == 0
                    || GL11.glGetInteger(GL13.GL_SAMPLE_BUFFERS) != 0) return;

            int draw = GL11.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING);
            int read = GL11.glGetInteger(GL30.GL_READ_FRAMEBUFFER_BINDING);
            int boundTexture = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
            try {
                if (terrainTexture == 0) terrainTexture = GL11.glGenTextures();
                GL11.glBindTexture(GL11.GL_TEXTURE_2D, terrainTexture);
                if (terrainWidth != width || terrainHeight != height) {
                    allocateTexture(GL30.GL_DEPTH_COMPONENT32F, GL11.GL_DEPTH_COMPONENT, width, height);
                    terrainWidth = width;
                    terrainHeight = height;
                }

                GL30.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, draw);
                if (GL30.glCheckFramebufferStatus(GL30.GL_READ_FRAMEBUFFER) != GL30.GL_FRAMEBUFFER_COMPLETE) return;
                GL11.glCopyTexSubImage2D(GL11.GL_TEXTURE_2D, 0, 0, 0, 0, 0, width, height);
                terrainReady = true;
            } finally {
                GL30.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, read);
                GL11.glBindTexture(GL11.GL_TEXTURE_2D, boundTexture);
            }
        }
    }

    private static void allocateTexture(int internalFormat, int format, int width, int height) {
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_NEAREST);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_NEAREST);
        GL11.glTexImage2D(GL11.GL_TEXTURE_2D, 0, internalFormat, width, height, 0, format, GL11.GL_FLOAT, (ByteBuffer) null);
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

        boolean terrain = terrainReady && width == terrainWidth && height == terrainHeight;
        int batchSize = Mth.clamp(VFXConfig.get().aaaLightMaxCount, 0, MAX_BATCH_SIZE);
        if (batchSize == 0) return;
        List<Sample> lights = collect(level, width, height);
        if (lights.isEmpty()) return;

        try (MemoryStack stack = MemoryStack.stackPush()) {
            var viewport = stack.mallocInt(4);
            var scissor = stack.mallocInt(4);
            var colorMask = stack.malloc(4);
            GL11.glGetIntegerv(GL11.GL_VIEWPORT, viewport);
            GL11.glGetIntegerv(GL11.GL_SCISSOR_BOX, scissor);
            GL11.glGetBooleanv(GL11.GL_COLOR_WRITEMASK, colorMask);

            int previousDraw = GL11.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING);
            int previousRead = GL11.glGetInteger(GL30.GL_READ_FRAMEBUFFER_BINDING);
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

            GL13.glActiveTexture(GL13.GL_TEXTURE1);
            int previousTexture1 = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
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
                GL13.glActiveTexture(GL13.GL_TEXTURE1);
                GL11.glBindTexture(GL11.GL_TEXTURE_2D, terrain ? terrainTexture : main.getDepthTextureId());
                GL20.glUniform1i(lightProgram.terrainSampler(), 1);
                GL20.glUniform1i(lightProgram.hasTerrain(), terrain ? 1 : 0);
                GL13.glActiveTexture(GL13.GL_TEXTURE0);
                GL20.glUniform2f(lightProgram.targetSize(), width, height);
                GL20.glUniformMatrix4fv(lightProgram.inverseProjection(), false,
                        new Matrix4f(PROJECTION).invert().get(stack.mallocFloat(16)));

                drawLights(stack, lights, width, height, batchSize);

                GL11.glDisable(GL11.GL_SCISSOR_TEST);
                GL30.glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, compositeFbo);
                GL30.glFramebufferTexture2D(GL30.GL_DRAW_FRAMEBUFFER, GL30.GL_COLOR_ATTACHMENT0,
                        GL11.GL_TEXTURE_2D, main.getColorTextureId(), 0);
                try {
                    requireCompleteFramebuffer();
                    GL30.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, compositeFbo);
                    GL11.glReadBuffer(GL30.GL_COLOR_ATTACHMENT0);
                    GL13.glActiveTexture(GL13.GL_TEXTURE1);
                    GL11.glBindTexture(GL11.GL_TEXTURE_2D, sceneTexture);
                    GL11.glCopyTexSubImage2D(GL11.GL_TEXTURE_2D, 0, 0, 0, 0, 0, width, height);
                    GL30.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, previousRead);

                    GL11.glColorMask(true, true, true, false);
                    GL11.glDisable(GL11.GL_BLEND);
                    GL20.glUseProgram(compositeProgram.id());
                    GL13.glActiveTexture(GL13.GL_TEXTURE0);
                    GL11.glBindTexture(GL11.GL_TEXTURE_2D, accumulationTexture);
                    GL20.glUniform1i(compositeProgram.sampler(), 0);
                    GL20.glUniform1i(compositeProgram.sceneSampler(), 1);
                    GL11.glDrawArrays(GL11.GL_TRIANGLES, 0, 3);
                } finally {
                    GL30.glFramebufferTexture2D(GL30.GL_DRAW_FRAMEBUFFER, GL30.GL_COLOR_ATTACHMENT0,
                            GL11.GL_TEXTURE_2D, 0, 0);
                }
            } finally {
                GL13.glActiveTexture(GL13.GL_TEXTURE0);
                GL11.glBindTexture(GL11.GL_TEXTURE_2D, previousTexture);
                GL13.glActiveTexture(GL13.GL_TEXTURE1);
                GL11.glBindTexture(GL11.GL_TEXTURE_2D, previousTexture1);
                GL13.glActiveTexture(previousUnit);
                GL30.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, previousRead);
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

    private static void drawLights(MemoryStack stack, List<Sample> lights, int width, int height, int batchSize) {
        var bounds = stack.mallocFloat(batchSize * 4);
        var positions = stack.mallocFloat(batchSize * 4);
        var powers = stack.mallocFloat(batchSize * 4);
        var inner = stack.mallocFloat(batchSize);
        float ndcX = 2f / width;
        float ndcY = 2f / height;

        for (int start = 0; start < lights.size(); start += batchSize) {
            int count = Math.min(batchSize, lights.size() - start);
            bounds.clear();
            positions.clear();
            powers.clear();
            inner.clear();
            for (int i = 0; i < count; i++) {
                Sample light = lights.get(start + i);
                int[] box = light.bounds();
                bounds.put(box[0] * ndcX - 1f).put(box[1] * ndcY - 1f)
                        .put((box[0] + box[2]) * ndcX - 1f).put((box[1] + box[3]) * ndcY - 1f);
                positions.put(light.view().x).put(light.view().y).put(light.view().z).put(light.radius());
                powers.put(light.r()).put(light.g()).put(light.b()).put(light.ambient());
                inner.put(light.innerRadius());
            }
            GL20.glUniform4fv(lightProgram.bounds(), bounds.flip());
            GL20.glUniform4fv(lightProgram.position(), positions.flip());
            GL20.glUniform4fv(lightProgram.power(), powers.flip());
            GL20.glUniform1fv(lightProgram.innerRadius(), inner.flip());
            GL31.glDrawArraysInstanced(GL11.GL_TRIANGLE_STRIP, 0, 4, count);
        }
    }

    private static List<Sample> collect(ClientLevel level, int width, int height) {
        var sources = new ArrayList<AaapLightRegistry.Light>();
        ReactionClientVisuals.collect(sources, level, camera, partial);
        AaapEmitterLights.collect(level, camera, partial, sources);
        sources.addAll(AaapLightRegistry.all());

        var result = new ArrayList<Sample>(sources.size());
        for (var source : sources) {
            if (!Float.isFinite(source.intensity()) || !(source.intensity() > 0f)
                    || !Float.isFinite(source.radius()) || !(source.radius() >= 0.05f)
                    || !Float.isFinite(source.r()) || !Float.isFinite(source.g()) || !Float.isFinite(source.b())) continue;

            double x = source.x() - camera.x;
            double y = source.y() - camera.y;
            double z = source.z() - camera.z;
            if (!Double.isFinite(x) || !Double.isFinite(y) || !Double.isFinite(z)) continue;

            float radius = Math.min(24f, source.radius());
            float inner = Float.isFinite(source.innerRadius())
                    ? Mth.clamp(source.innerRadius(), 0f, radius * 0.35f) : 0f;
            Vector3f view = VIEW.transformPosition((float) x, (float) y, (float) z, new Vector3f());
            int[] box = screenBounds(view, radius, width, height);
            if (box == null) continue;

            float r = linearColor(source.r());
            float g = linearColor(source.g());
            float b = linearColor(source.b());
            float peak = Math.max(r, Math.max(g, b));
            if (!(peak > 0f)) continue;

            float ambient = ambientLight(level, source);
            float gain = 2.6f * Mth.lerp(ambient, 1.20f, 0.62f);
            float power = 9f * (float) -Math.expm1(-source.intensity() * gain / 9f) / peak;
            result.add(new Sample(view, radius, inner, r * power, g * power, b * power, ambient, box));
        }
        return result;
    }

    private static float linearColor(float value) {
        float channel = Mth.clamp(value, 0f, 1f);
        return channel <= 0.04045f ? channel / 12.92f
                : (float) Math.pow((channel + 0.055f) / 1.055f, 2.4);
    }

    private static float ambientLight(ClientLevel level, AaapLightRegistry.Light source) {
        double x = source.x() - 0.5;
        double y = source.y() - 0.5;
        double z = source.z() - 0.5;
        int ix = Mth.floor(x), iy = Mth.floor(y), iz = Mth.floor(z);
        float fx = (float) (x - ix), fy = (float) (y - iy), fz = (float) (z - iz);
        float daylight = 1f - Mth.clamp(level.getSkyDarken() / 11f, 0f, 1f);
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        float ambient = 0f;

        for (int i = 0; i < 8; i++) {
            int dx = i & 1, dy = i >> 1 & 1, dz = i >> 2 & 1;
            pos.set(ix + dx, iy + dy, iz + dz);
            float sky = level.getBrightness(LightLayer.SKY, pos) / 15f;
            sky = sky * sky * daylight;
            float block = level.getBrightness(LightLayer.BLOCK, pos) / 15f;
            float lit = 1f - (1f - sky) * (1f - 0.78f * block * block);
            ambient += lit * (dx == 0 ? 1f - fx : fx) * (dy == 0 ? 1f - fy : fy) * (dz == 0 ? 1f - fz : fz);
        }
        return Mth.clamp(ambient, 0f, 1f);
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
            int id = createProgram(QUAD_VERTEX, LIGHT_SOURCE);
            lightProgram = new LightProgram(id,
                    GL20.glGetUniformLocation(id, "DepthSampler"),
                    GL20.glGetUniformLocation(id, "TerrainSampler"),
                    GL20.glGetUniformLocation(id, "HasTerrain"),
                    GL20.glGetUniformLocation(id, "InverseProjection"),
                    GL20.glGetUniformLocation(id, "TargetSize"),
                    GL20.glGetUniformLocation(id, "LightBounds[0]"),
                    GL20.glGetUniformLocation(id, "LightPosition[0]"),
                    GL20.glGetUniformLocation(id, "LightPower[0]"),
                    GL20.glGetUniformLocation(id, "InnerRadius[0]"));
        }
        if (compositeProgram == null) {
            int id = createProgram(SCREEN_VERTEX, COMPOSITE_SOURCE);
            compositeProgram = new CompositeProgram(id,
                    GL20.glGetUniformLocation(id, "LightSampler"),
                    GL20.glGetUniformLocation(id, "SceneSampler"));
        }
        if (vertexArray == 0) vertexArray = GL30.glGenVertexArrays();
        if (accumulationFbo == 0) accumulationFbo = GL30.glGenFramebuffers();
        if (compositeFbo == 0) compositeFbo = GL30.glGenFramebuffers();
        if (accumulationTexture == 0) accumulationTexture = GL11.glGenTextures();
        if (sceneTexture == 0) sceneTexture = GL11.glGenTextures();
        if (textureWidth == width && textureHeight == height) return;

        GL11.glBindTexture(GL11.GL_TEXTURE_2D, sceneTexture);
        allocateTexture(GL30.GL_RGBA16F, GL11.GL_RGBA, width, height);
        GL11.glBindTexture(GL11.GL_TEXTURE_2D, accumulationTexture);
        allocateTexture(GL30.GL_RGBA16F, GL11.GL_RGBA, width, height);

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

    private static int createProgram(String vertexSource, String fragmentSource) {
        int vertex = 0;
        int fragment = 0;
        int program = 0;
        boolean linked = false;
        try {
            vertex = compileShader(GL20.GL_VERTEX_SHADER, vertexSource);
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
        if (terrainTexture != 0) GL11.glDeleteTextures(terrainTexture);
        if (sceneTexture != 0) GL11.glDeleteTextures(sceneTexture);
        terrainTexture = 0;
        sceneTexture = 0;
        terrainWidth = 0;
        terrainHeight = 0;
        terrainReady = false;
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
