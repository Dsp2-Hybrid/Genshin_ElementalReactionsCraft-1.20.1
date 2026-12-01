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

@Mod.EventBusSubscriber(modid = "genshinerc", value = Dist.CLIENT)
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
            uniform sampler2D TerrainSampler;
            uniform mat4 InverseProjection;
            uniform vec2 TargetSize;
            uniform vec4 LightPosition;
            uniform vec4 LightPower;
            uniform float InnerRadius;
            out vec4 fragmentColor;

            vec3 reconstruct(ivec2 pixel, float depth) {
                vec2 ndc = (vec2(pixel) + 0.5) / TargetSize * 2.0 - 1.0;
                vec4 p = InverseProjection * vec4(ndc, depth * 2.0 - 1.0, 1.0);
                return p.xyz / p.w;
            }

            vec3 tangentAt(ivec2 pixel, ivec2 axis, float centerDepth, vec3 point) {
                ivec2 edge = ivec2(TargetSize) - ivec2(1);
                ivec2 low = clamp(pixel - axis, ivec2(0), edge);
                ivec2 high = clamp(pixel + axis, ivec2(0), edge);
                float lowDepth = texelFetch(TerrainSampler, low, 0).r;
                float highDepth = texelFetch(TerrainSampler, high, 0).r;
                bool lowOk = any(notEqual(low, pixel)) && lowDepth > 0.0 && lowDepth < 1.0;
                bool highOk = any(notEqual(high, pixel)) && highDepth > 0.0 && highDepth < 1.0;
                if (highOk && (!lowOk || abs(highDepth - centerDepth) <= abs(lowDepth - centerDepth))) {
                    return reconstruct(high, highDepth) - point;
                }
                if (lowOk) return point - reconstruct(low, lowDepth);
                return vec3(0.0);
            }

            void main() {
                ivec2 pixel = ivec2(gl_FragCoord.xy);
                float terrainDepth = texelFetch(TerrainSampler, pixel, 0).r;
                float visibleDepth = texelFetch(DepthSampler, pixel, 0).r;
                if (terrainDepth <= 0.0 || terrainDepth >= 1.0
                        || visibleDepth <= 0.0 || visibleDepth >= 1.0
                        || abs(terrainDepth - visibleDepth) > 0.00000012) discard;

                vec3 point = reconstruct(pixel, terrainDepth);
                vec3 ray = LightPosition.xyz - point;
                float distanceToLight = length(ray);
                float radius = LightPosition.w;
                if (distanceToLight >= radius) discard;

                float u = clamp((distanceToLight - InnerRadius) / (radius - InnerRadius), 0.0, 1.0);
                float q = u * u;
                float edge = 1.0 - q;
                float falloff = edge * edge * edge / (1.0 + 1.65 * q);

                vec3 dx = tangentAt(pixel, ivec2(1, 0), terrainDepth, point);
                vec3 dy = tangentAt(pixel, ivec2(0, 1), terrainDepth, point);
                vec3 n = cross(dx, dy);
                float n2 = dot(n, n);
                float facing = 0.68;
                if (n2 > 1e-18) {
                    n *= inversesqrt(n2);
                    if (dot(n, -point) < 0.0) n = -n;
                    float cosine = dot(n, ray) / max(distanceToLight, 0.04);
                    facing = mix(0.19, 1.0, smoothstep(-0.15, 0.92, cosine));
                }

                vec3 intensity = LightPower.rgb * (falloff * facing);
                float weight = dot(intensity, vec3(0.2126, 0.7152, 0.0722));
                fragmentColor = vec4(intensity, weight * LightPower.a);
            }
            """;

    private static final String COMPOSITE_SOURCE = """
            #version 150
            uniform sampler2D LightSampler;
            uniform sampler2D SceneSampler;
            uniform int ShaderPack;
            out vec4 fragmentColor;

            void main() {
                ivec2 pixel = ivec2(gl_FragCoord.xy);
                vec4 accumulated = texelFetch(LightSampler, pixel, 0);
                vec3 raw = max(accumulated.rgb, vec3(0.0));
                float amount = dot(raw, vec3(0.2126, 0.7152, 0.0722));
                if (amount <= 0.000002) discard;

                vec3 scene = texelFetch(SceneSampler, pixel, 0).rgb;
                vec3 material = clamp(scene, 0.0, 1.0);
                float materialValue = dot(material, vec3(0.2126, 0.7152, 0.0722));
                float ambient = clamp(accumulated.a / amount, 0.0, 1.0);
                vec3 warm = vec3(1.0, 0.72, 0.37);
                float peak = max(raw.r, max(raw.g, raw.b));
                vec3 tint = raw / peak;
                float chroma = 1.0 - min(tint.r, min(tint.g, tint.b));
                tint = mix(warm, tint, smoothstep(0.08, 0.25, chroma));

                float ceiling = mix(0.53, 0.135, ambient);
                if (ShaderPack == 0) ceiling *= 0.51;
                float mapped = ceiling * (1.0 - exp(-peak / ceiling));
                float diffuse = mix(0.32, 0.98, sqrt(materialValue)) * (1.0 - 0.44 * materialValue);
                vec3 reflectance = mix(vec3(0.78), vec3(1.0), sqrt(material));
                vec3 lifted = max(vec3(1.0) - material, vec3(0.0)) * tint * reflectance * (mapped * diffuse);
                fragmentColor = vec4(scene + lifted, 1.0);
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
    private static int terrainTexture;
    private static int terrainWidth;
    private static int terrainHeight;
    private static boolean terrainReady;
    private static int sceneTexture;
    private static int textureWidth;
    private static int textureHeight;
    private static LightProgram lightProgram;
    private static CompositeProgram compositeProgram;

    private record LightProgram(int id, int depthSampler, int terrainSampler, int inverseProjection, int targetSize,
                                int position, int power, int innerRadius) {}

    private record CompositeProgram(int id, int sampler, int sceneSampler, int shaderPack) {}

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
        terrainReady = false;
        ready = true;
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void captureTerrain(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_CUTOUT_BLOCKS
                || !ready || !isActive() || retry > 0 || !VFXConfig.get().aaaLightEnabled
                || VFXConfig.get().aaaLightMaxCount <= 0) return;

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
                VIEW.set(event.getPoseStack().last().pose());
                PROJECTION.set(event.getProjectionMatrix());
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

        if (!terrainReady || width != terrainWidth || height != terrainHeight) return;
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
                GL11.glBindTexture(GL11.GL_TEXTURE_2D, terrainTexture);
                GL20.glUniform1i(lightProgram.terrainSampler(), 1);
                GL13.glActiveTexture(GL13.GL_TEXTURE0);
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
                    GL20.glUniform1i(compositeProgram.shaderPack(), shaders ? 1 : 0);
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

    private static List<Sample> collect(ClientLevel level, int width, int height, boolean shaders) {
        int limit = Math.max(0, VFXConfig.get().aaaLightMaxCount);
        if (limit == 0) return List.of();

        var sources = new ArrayList<AaapLightRegistry.Light>();
        ReactionClientVisuals.collect(sources, level, camera, partial);
        sources.addAll(AaapLightRegistry.all());
        AaapEmitterLights.collect(level, camera, partial, sources);
        var result = new ArrayList<Sample>();

        for (var source : sources) {
            if (!Float.isFinite(source.radius()) || !Float.isFinite(source.intensity())
                    || !Float.isFinite(source.r()) || !Float.isFinite(source.g()) || !Float.isFinite(source.b())
                    || source.radius() < 0.05f || source.intensity() < 0.0005f) continue;

            double x = source.x() - camera.x;
            double y = source.y() - camera.y;
            double z = source.z() - camera.z;
            double distance = x * x + y * y + z * z;
            if (!Double.isFinite(distance) || distance > 62.0 * 62.0) continue;

            float ambient = ambientLight(level, source);
            float reach = Mth.lerp(ambient, 1.0f, shaders ? 0.74f : 0.81f);
            float radius = Math.min(9.5f, source.radius()) * reach;
            if (distance > (52.0 + radius) * (52.0 + radius)) continue;

            Vector3f view = VIEW.transformPosition((float) x, (float) y, (float) z, new Vector3f());
            int[] box = screenBounds(view, radius, width, height);
            if (box == null) continue;

            float inner = Float.isFinite(source.innerRadius())
                    ? Mth.clamp(source.innerRadius() * reach, 0f, radius * 0.65f) : 0f;
            float strength = 1.9f * (float) -Math.expm1(-source.intensity() / 1.9f);
            float power = strength * Mth.lerp(ambient, 0.77f, 0.115f);
            if (!shaders) power *= 0.56f;

            float r = Mth.clamp(source.r(), 0f, 1f);
            float g = Mth.clamp(source.g(), 0f, 1f);
            float b = Mth.clamp(source.b(), 0f, 1f);
            float peak = Math.max(r, Math.max(g, b));
            float chroma = peak - Math.min(r, Math.min(g, b));
            if (!shaders || peak < 0.025f || chroma < 0.085f) {
                r = 1.0f;
                g = 0.72f;
                b = 0.37f;
            } else {
                float normalization = 1f / peak;
                r *= normalization;
                g *= normalization;
                b *= normalization;
            }

            double priority = power * radius * radius / (4.0 + distance);
            result.add(new Sample(view, radius, inner, r * power, g * power, b * power, ambient, priority, box));
        }

        result.sort(Comparator.comparingDouble(Sample::priority).reversed());
        return result.subList(0, Math.min(result.size(), limit));
    }

    private static float ambientLight(ClientLevel level, AaapLightRegistry.Light source) {
        double x = source.x() - 0.5;
        double y = source.y() - 0.5;
        double z = source.z() - 0.5;
        int ix = Mth.floor(x), iy = Mth.floor(y), iz = Mth.floor(z);
        float fx = (float) (x - ix), fy = (float) (y - iy), fz = (float) (z - iz);
        int skyDarken = level.getSkyDarken();
        float mixed = 0f;
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();

        for (int i = 0; i < 8; i++) {
            int dx = i & 1, dy = (i >> 1) & 1, dz = (i >> 2) & 1;
            pos.set(ix + dx, iy + dy, iz + dz);
            float sky = Mth.clamp((level.getBrightness(LightLayer.SKY, pos) - skyDarken - 4f) / 11f, 0f, 1f);
            float block = level.getBrightness(LightLayer.BLOCK, pos) / 15f;
            float local = Math.max(sky, block * 0.76f);
            mixed += local * (dx != 0 ? fx : 1f - fx) * (dy != 0 ? fy : 1f - fy) * (dz != 0 ? fz : 1f - fz);
        }

        float t = Mth.clamp(mixed, 0f, 1f);
        return t * t * (3f - 2f * t);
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
                    GL20.glGetUniformLocation(id, "TerrainSampler"),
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
                    GL20.glGetUniformLocation(id, "SceneSampler"),
                    GL20.glGetUniformLocation(id, "ShaderPack"));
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
