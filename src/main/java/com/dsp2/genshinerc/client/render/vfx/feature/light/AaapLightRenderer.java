package com.dsp2.genshinerc.client.render.vfx.feature.light;

import com.dsp2.genshinerc.client.render.vfx.config.VFXConfig;
import com.guhao.vix.client.compat.oculus.OculusShaderCompat;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.logging.LogUtils;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.EffectInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL14;
import org.lwjgl.opengl.GL30;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

public final class AaapLightRenderer {
    private static final String SHADER = "genshinerc:aaa_particle/light/element_light";
    private static final Matrix4f VIEW = new Matrix4f();
    private static final Matrix4f PROJECTION = new Matrix4f();
    private static Vec3 camera = Vec3.ZERO;
    private static float partial;
    private static boolean ready;
    private static int retry;
    private static int lightFbo = -1;
    private static EffectInstance shader;
    private static TextureTarget scene;

    private record Sample(AaapLightRegistry.Light light, Vector3f view, float radius,
                          float power, float ambient, double distance, int[] box) {}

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
        retry = 0;
        EffectInstance previous = shader;
        shader = null;
        if (previous != null) RenderSystem.recordRenderCall(previous::close);
    }

    public static void apply() {
        if (!ready || !isActive()) return;
        ready = false;
        AaapTransientLights.tick();
        if (retry > 0) {
            retry--;
            return;
        }

        var cfg = VFXConfig.get();
        var minecraft = Minecraft.getInstance();
        if (!cfg.aaaLightEnabled || minecraft.level == null) return;
        RenderTarget main = minecraft.getMainRenderTarget();
        if (main.getDepthTextureId() <= 0 || main.getColorTextureId() <= 0) return;

        int width = main.width, height = main.height;
        boolean shaders = OculusShaderCompat.isShaderPackActive();
        List<Sample> lights = collect(width, height, shaders);
        if (lights.isEmpty()) return;

        int[] viewport = new int[4];
        GL11.glGetIntegerv(GL11.GL_VIEWPORT, viewport);
        int previousRead = GL11.glGetInteger(GL30.GL_READ_FRAMEBUFFER_BINDING);
        int previousDraw = GL11.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING);

        try {
            if (scene == null) {
                scene = new TextureTarget(width, height, false, Minecraft.ON_OSX);
                scene.setFilterMode(GL11.GL_NEAREST);
            } else if (scene.width != width || scene.height != height) {
                scene.resize(width, height, Minecraft.ON_OSX);
            }

            if (shader == null) shader = new EffectInstance(minecraft.getResourceManager(), SHADER);
            GlStateManager._glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, main.frameBufferId);
            GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, scene.frameBufferId);
            RenderSystem.disableScissor();
            GlStateManager._glBlitFrameBuffer(0, 0, width, height, 0, 0, width, height,
                    GL11.GL_COLOR_BUFFER_BIT, GL11.GL_NEAREST);

            if (lightFbo < 0) lightFbo = GlStateManager.glGenFramebuffers();
            GlStateManager._glBindFramebuffer(GL30.GL_FRAMEBUFFER, lightFbo);
            GlStateManager._glFramebufferTexture2D(GL30.GL_FRAMEBUFFER, GL30.GL_COLOR_ATTACHMENT0,
                    GL11.GL_TEXTURE_2D, main.getColorTextureId(), 0);
            if (GlStateManager.glCheckFramebufferStatus(GL30.GL_FRAMEBUFFER) != GL30.GL_FRAMEBUFFER_COMPLETE) {
                throw new IllegalStateException("Dynamic light framebuffer incomplete");
            }

            RenderSystem.viewport(0, 0, width, height);
            RenderSystem.disableDepthTest();
            RenderSystem.depthMask(false);
            RenderSystem.disableCull();
            RenderSystem.colorMask(true, true, true, false);
            shader.setSampler("DepthSampler", main::getDepthTextureId);
            shader.setSampler("ColorSampler", scene::getColorTextureId);
            shader.safeGetUniform("ProjMat").set(new Matrix4f().setOrtho(0f, width, 0f, height, 0.1f, 1000f));
            shader.safeGetUniform("OutSize").set((float) width, (float) height);
            shader.safeGetUniform("IProjMat").set(new Matrix4f(PROJECTION).invert());

            for (Sample light : lights) {
                int[] box = light.box();
                RenderSystem.enableScissor(box[0], box[1], box[2], box[3]);
                float strength = light.power();
                if (shaders) {
                    float overlap = 0f;
                    for (Sample nearby : lights) {
                        if (nearby == light) continue;
                        float reach = Math.max(light.radius(), nearby.radius());
                        float distance = light.view().distance(nearby.view());
                        if (distance >= reach) continue;
                        float t = 1f - distance / reach;
                        overlap += t * t * Math.min(1f, nearby.power() * 0.65f);
                    }
                    strength /= (float) Math.sqrt(1f + overlap * Mth.lerp(light.ambient(), 0.35f, 1.10f));
                } else {
                    strength *= 0.60f;
                }
                var source = light.light();
                float peak = Math.max(source.r(), Math.max(source.g(), source.b()));
                float tint = shaders ? 0f : 0.17f;
                shader.safeGetUniform("LightPos").set(light.view().x, light.view().y, light.view().z, light.radius());
                shader.safeGetUniform("LightColor").set(
                        Mth.lerp(tint, source.r(), peak) * strength,
                        Mth.lerp(tint, source.g(), peak * 0.68f) * strength,
                        Mth.lerp(tint, source.b(), peak * 0.41f) * strength, light.ambient());
                shader.apply();
                RenderSystem.enableBlend();
                RenderSystem.blendEquation(GL14.GL_FUNC_ADD);
                RenderSystem.blendFunc(GL11.GL_ONE, GL11.GL_ONE_MINUS_SRC_COLOR);
                draw(width, height);
            }
        } catch (IOException | RuntimeException ex) {
            LogUtils.getLogger().warn("Dynamic light pass failed", ex);
            retry = 200;
            if (shader != null) shader.close();
            shader = null;
        } finally {
            if (shader != null) shader.clear();
            RenderSystem.disableScissor();
            RenderSystem.colorMask(true, true, true, true);
            RenderSystem.depthMask(true);
            RenderSystem.enableDepthTest();
            RenderSystem.enableCull();
            RenderSystem.defaultBlendFunc();
            RenderSystem.disableBlend();
            GlStateManager._glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, previousRead);
            GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, previousDraw);
            RenderSystem.viewport(viewport[0], viewport[1], viewport[2], viewport[3]);
        }
    }

    private static List<Sample> collect(int width, int height, boolean shaders) {
        var level = Minecraft.getInstance().level;
        var sources = new ArrayList<>(AaapLightRegistry.all());
        ReactionClientVisuals.collect(sources, level, camera, partial);
        AaapEmitterLights.collect(level, camera, partial, sources);
        var result = new ArrayList<Sample>();

        for (var source : sources) {
            if (!Float.isFinite(source.radius()) || !Float.isFinite(source.intensity())
                    || source.intensity() < 0.004f || source.radius() < 0.05f) continue;
            double x = source.x() - camera.x, y = source.y() - camera.y, z = source.z() - camera.z;
            double distance = x * x + y * y + z * z;
            float radius = Math.min(shaders ? 13f : 8f, source.radius() * (shaders ? 1f : 0.82f));
            if (!Double.isFinite(distance) || distance > (52.0 + radius) * (52.0 + radius)) continue;

            Vector3f view = VIEW.transformPosition((float) x, (float) y, (float) z, new Vector3f());
            int[] box = screenBounds(view, radius, width, height);
            if (box == null) continue;
            BlockPos pos = BlockPos.containing(source.x(), source.y(), source.z());
            float sky = Math.max(0, level.getBrightness(LightLayer.SKY, pos) - level.getSkyDarken()) / 15f;
            float block = level.getBrightness(LightLayer.BLOCK, pos) / 15f;
            float ambient = Mth.clamp(Math.max(sky, 0.78f * block), 0f, 1f);
            float t = ambient * ambient * (3f - 2f * ambient);
            float power = source.intensity() * Mth.lerp(t, 1.47f, 0.74f);
            result.add(new Sample(source, view, radius, power, ambient, distance, box));
        }

        result.sort(Comparator.<Sample>comparingDouble(light ->
                light.power() * light.radius() * light.radius() / (4.0 + light.distance())).reversed());
        return result.subList(0, Math.min(result.size(), Math.max(0, VFXConfig.get().aaaLightMaxCount)));
    }

    private static int[] screenBounds(Vector3f view, float radius, int width, int height) {
        float depth = -view.z;
        if (depth + radius <= 0.04f) return null;
        if (depth <= radius + 0.12f) return new int[]{0, 0, width, height};
        float margin = depth - radius;
        float cx = PROJECTION.m00() * view.x / depth - PROJECTION.m20();
        float cy = PROJECTION.m11() * view.y / depth - PROJECTION.m21();
        float rx = Math.abs(PROJECTION.m00()) * radius / margin
                * (1f + Math.abs(view.x) / depth);
        float ry = Math.abs(PROJECTION.m11()) * radius / margin
                * (1f + Math.abs(view.y) / depth);
        int left = Math.max(0, (int) Math.floor((cx - rx + 1f) * width * 0.5f) - 2);
        int right = Math.min(width, (int) Math.ceil((cx + rx + 1f) * width * 0.5f) + 2);
        int bottom = Math.max(0, (int) Math.floor((cy - ry + 1f) * height * 0.5f) - 2);
        int top = Math.min(height, (int) Math.ceil((cy + ry + 1f) * height * 0.5f) + 2);
        return right > left && top > bottom ? new int[]{left, bottom, right - left, top - bottom} : null;
    }

    private static void draw(int width, int height) {
        var buffer = Tesselator.getInstance().getBuilder();
        buffer.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION);
        buffer.vertex(0, 0, 0).endVertex();
        buffer.vertex(width, 0, 0).endVertex();
        buffer.vertex(width, height, 0).endVertex();
        buffer.vertex(0, height, 0).endVertex();
        BufferUploader.draw(buffer.end());
    }
}
