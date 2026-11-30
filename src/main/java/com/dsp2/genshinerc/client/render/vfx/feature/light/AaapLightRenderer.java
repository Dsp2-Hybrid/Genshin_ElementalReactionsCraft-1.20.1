package com.dsp2.genshinerc.client.render.vfx.feature.light;

import com.dsp2.genshinerc.client.render.vfx.config.VFXConfig;
import com.guhao.vix.client.compat.oculus.OculusShaderCompat;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.*;
import com.mojang.logging.LogUtils;
import net.minecraft.client.Camera;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.level.LightLayer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.EffectInstance;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL14;
import org.lwjgl.opengl.GL30;
import org.slf4j.Logger;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

public final class AaapLightRenderer {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final String SHADER = "genshinerc:aaa_particle/light/element_light";
    private static final int RETRY_COOLDOWN_FRAMES = 300;
    private static final int MAX_LOGGED_FAILURES = 3;

    private static final Matrix4f VIEW = new Matrix4f();
    private static final Matrix4f PROJ = new Matrix4f();
    private static float partialTick;
    private static Vec3 camera = Vec3.ZERO;
    private static boolean captured;
    private static int failures;
    private static int cooldownFrames;
    private static EffectInstance shader;
    private static TextureTarget snapshot;
    private static int lightFbo = -1;

    private record ViewLight(float x, float y, float z, float radius, float r, float g, float b,
                             float ambient, int[] box, float importance) {}

    private AaapLightRenderer() {}

    public static boolean isActive() {
        return !OculusShaderCompat.isShadowPass();
    }

    public static void capture(PoseStack pose, Camera cam, Matrix4f projection) {
        capture(pose, cam, projection, Minecraft.getInstance().getFrameTime());
    }

    public static void capture(PoseStack pose, Camera cam, Matrix4f projection, float framePartialTick) {
        if (!isActive()) return;
        VIEW.set(pose.last().pose());
        PROJ.set(projection);
        camera = cam.getPosition();
        partialTick = framePartialTick;
        captured = true;
    }
    public static void invalidate() {
        AaapLightExtraBoost.reload();
        EffectInstance old = shader;
        shader = null;
        failures = 0;
        cooldownFrames = 0;
        if (old != null) RenderSystem.recordRenderCall(old::close);
    }

    public static void apply() {
        if (!captured || !isActive()) return;
        captured = false;
        AaapTransientLights.tick();
        if (cooldownFrames > 0) {
            cooldownFrames--;
            return;
        }
        VFXConfig cfg = VFXConfig.get();
        if (!cfg.aaaLightEnabled) return;

        Minecraft mc = Minecraft.getInstance();
        RenderTarget main = mc.getMainRenderTarget();
        int w = main.width, h = main.height;
        
        int[] vp = new int[4];
        GL11.glGetIntegerv(GL11.GL_VIEWPORT, vp);
        boolean touchedGl = false;
        Throwable error = null;
        try {
            List<ViewLight> lights = collect(w, h);
            if (lights.isEmpty() || main.getDepthTextureId() <= 0) return;

            touchedGl = true;
            ensureSnapshot(w, h);
            if (shader == null) shader = new EffectInstance(mc.getResourceManager(), SHADER);
            GlStateManager._glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, main.frameBufferId);
            GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, snapshot.frameBufferId);
            GlStateManager._glBlitFrameBuffer(0, 0, w, h, 0, 0, w, h, GL11.GL_COLOR_BUFFER_BIT, GL11.GL_NEAREST);

            if (!bindLightTarget(main)) throw new IllegalStateException("light FBO incomplete");

            RenderSystem.viewport(0, 0, w, h);
            RenderSystem.disableDepthTest();
            RenderSystem.depthMask(false);
            RenderSystem.disableCull();
            RenderSystem.colorMask(true, true, true, false);
            shader.setSampler("DepthSampler", main::getDepthTextureId);
            shader.setSampler("ColorSampler", snapshot::getColorTextureId);
            shader.safeGetUniform("ProjMat").set(new Matrix4f().setOrtho(0f, w, 0f, h, 0.1f, 1000f));
            shader.safeGetUniform("OutSize").set((float) w, (float) h);
            shader.safeGetUniform("IProjMat").set(new Matrix4f(PROJ).invert());

            for (ViewLight light : lights) {
                int[] box = light.box();
                RenderSystem.enableScissor(box[0], box[1], box[2], box[3]);
                shader.safeGetUniform("LightPos").set(light.x(), light.y(), light.z(), light.radius());
                shader.safeGetUniform("LightColor").set(light.r(), light.g(), light.b(), light.ambient());
                shader.apply();
                RenderSystem.enableBlend();
                RenderSystem.blendEquation(GL14.GL_FUNC_ADD);
                RenderSystem.blendFunc(GL11.GL_ONE, GL11.GL_ONE_MINUS_SRC_COLOR);
                drawQuad(w, h);
            }
            failures = 0;
        } catch (IOException | RuntimeException ex) {
            error = ex;
        } finally {
            if (touchedGl) {
                if (shader != null) shader.clear();
                RenderSystem.disableScissor();
                RenderSystem.colorMask(true, true, true, true);
                RenderSystem.depthMask(true);
                RenderSystem.enableDepthTest();
                RenderSystem.enableCull();
                RenderSystem.defaultBlendFunc();
                RenderSystem.disableBlend();
                main.bindWrite(false);
                RenderSystem.viewport(vp[0], vp[1], vp[2], vp[3]);
            }
        }
        if (error != null) onFailure(error);
    }

    private static void onFailure(Throwable ex) {
        failures++;
        cooldownFrames = RETRY_COOLDOWN_FRAMES;
        EffectInstance old = shader;
        shader = null;
        if (old != null) RenderSystem.recordRenderCall(old::close);
        if (failures <= MAX_LOGGED_FAILURES) {
            LOGGER.error("[genshinerc] aura light pass failed (failure #{}), retrying in {} frames",
                    failures, RETRY_COOLDOWN_FRAMES, ex);
        }
    }

    private static boolean bindLightTarget(RenderTarget main) {
        if (lightFbo < 0) lightFbo = GlStateManager.glGenFramebuffers();
        GlStateManager._glBindFramebuffer(GL30.GL_FRAMEBUFFER, lightFbo);
        GlStateManager._glFramebufferTexture2D(GL30.GL_FRAMEBUFFER, GL30.GL_COLOR_ATTACHMENT0, GL11.GL_TEXTURE_2D, main.getColorTextureId(), 0);
        return GlStateManager.glCheckFramebufferStatus(GL30.GL_FRAMEBUFFER) == GL30.GL_FRAMEBUFFER_COMPLETE;
    }

    private static void ensureSnapshot(int w, int h) {
        if (snapshot == null) {
            snapshot = new TextureTarget(w, h, false, Minecraft.ON_OSX);
            snapshot.setFilterMode(GL11.GL_NEAREST);
        } else if (snapshot.width != w || snapshot.height != h) {
            snapshot.resize(w, h, Minecraft.ON_OSX);
        }
    }

    private record Candidate(AaapLightRegistry.Light source, float radius, float ambient, float power,
                             double distanceSquared, float x, float y, float z, int[] box) {}

    private static List<ViewLight> collect(int width, int height) {
        var level = Minecraft.getInstance().level;
        if (level == null) return List.of();

        VFXConfig config = VFXConfig.get();
        boolean shaders = OculusShaderCompat.isShaderPackActive();
        var sources = new ArrayList<>(AaapLightRegistry.all());
        ReactionClientVisuals.collect(sources, level, camera, partialTick);
        var candidates = new ArrayList<Candidate>();
        Vector3f view = new Vector3f();

        for (var source : sources) {
            if (!(source.intensity() > 0.0005f) || !(source.radius() > 0.01f)
                    || !Double.isFinite(source.x()) || !Double.isFinite(source.y()) || !Double.isFinite(source.z())
                    || !Float.isFinite(source.intensity()) || !Float.isFinite(source.radius())) continue;

            float radius = shaders ? Math.min(12f, source.radius()) : Math.min(6.5f, source.radius() * 0.68f);
            double dx = source.x() - camera.x;
            double dy = source.y() - camera.y;
            double dz = source.z() - camera.z;
            double distanceSquared = dx * dx + dy * dy + dz * dz;
            double reach = 64.0 + radius;
            if (distanceSquared > reach * reach) continue;

            VIEW.transformPosition((float) dx, (float) dy, (float) dz, view);
            int[] box = screenBox(view, radius, width, height);
            if (box == null) continue;

            BlockPos pos = BlockPos.containing(source.x(), source.y(), source.z());
            float ambient = 0f;
            for (BlockPos sample : new BlockPos[]{pos, pos.above(), pos.north(), pos.south(), pos.east(), pos.west()}) {
                float sky = Math.max(0, level.getBrightness(LightLayer.SKY, sample) - level.getSkyDarken()) / 15f;
                float block = level.getBrightness(LightLayer.BLOCK, sample) / 15f;
                ambient += Math.max(sky, block * 0.85f);
            }
            ambient = Mth.clamp(ambient / 6f, 0f, 1f);
            float day = ambient * ambient * (3f - 2f * ambient);
            float power = source.intensity() * Mth.lerp(day, 1.15f, 0.48f);
            power = power / (1f + 0.60f * power);
            candidates.add(new Candidate(source, radius, ambient, power, distanceSquared, view.x, view.y, view.z, box));
        }

        var lights = new ArrayList<ViewLight>(candidates.size());
        for (Candidate light : candidates) {
            float overlap = 0f;
            var source = light.source();
            for (Candidate other : candidates) {
                if (other == light) continue;
                var neighbor = other.source();
                double dx = source.x() - neighbor.x();
                double dy = source.y() - neighbor.y();
                double dz = source.z() - neighbor.z();
                double distance = Math.sqrt(dx * dx + dy * dy + dz * dz);
                double reach = Math.max(light.radius(), other.radius()) * 0.95;
                if (distance >= reach) continue;
                double t = 1.0 - distance / reach;
                overlap += other.power() * t * t;
            }

            float crowd = (float) Math.sqrt(1f + 1.30f * overlap);
            float radius = light.radius() / (1f + 0.17f * Math.min(2.5f, overlap));
            float power = light.power() * (shaders ? 1f : 0.60f) / crowd;
            float peak = Mth.clamp(Math.max(source.r(), Math.max(source.g(), source.b())), 0f, 1f);
            float red = shaders ? source.r() : Mth.lerp(0.24f, source.r(), peak);
            float green = shaders ? source.g() : Mth.lerp(0.24f, source.g(), peak * 0.70f);
            float blue = shaders ? source.b() : Mth.lerp(0.24f, source.b(), peak * 0.43f);
            float importance = power * radius * radius / (float) Math.max(1.0, light.distanceSquared());
            lights.add(new ViewLight(light.x(), light.y(), light.z(), radius,
                    red * power, green * power, blue * power, light.ambient(), light.box(), importance));
        }

        lights.sort(Comparator.comparingDouble(ViewLight::importance).reversed());
        return lights.subList(0, Math.min(lights.size(), Math.max(0, config.aaaLightMaxCount)));
    }

    private static int[] screenBox(Vector3f p, float r, int w, int h) {
        if (-p.z + r <= 0.05f) return null;
        float near = -p.z - r;
        if (near <= 0.1f) return new int[]{0, 0, w, h};
        float cx = PROJ.m00() * p.x / -p.z;
        float cy = PROJ.m11() * p.y / -p.z;
        float ex = Math.abs(PROJ.m00()) * r / near;
        float ey = Math.abs(PROJ.m11()) * r / near;
        int x0 = Math.max(0, (int) Math.floor((cx - ex) * 0.5f * w + 0.5f * w) - 2);
        int x1 = Math.min(w, (int) Math.ceil((cx + ex) * 0.5f * w + 0.5f * w) + 2);
        int y0 = Math.max(0, (int) Math.floor((cy - ey) * 0.5f * h + 0.5f * h) - 2);
        int y1 = Math.min(h, (int) Math.ceil((cy + ey) * 0.5f * h + 0.5f * h) + 2);
        if (x1 <= x0 || y1 <= y0) return null;
        return new int[]{x0, y0, x1 - x0, y1 - y0};
    }

    private static void drawQuad(int w, int h) {
        BufferBuilder b = Tesselator.getInstance().getBuilder();
        b.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION);
        b.vertex(0.0, 0.0, 500.0).endVertex();
        b.vertex(w, 0.0, 500.0).endVertex();
        b.vertex(w, h, 500.0).endVertex();
        b.vertex(0.0, h, 500.0).endVertex();
        BufferUploader.draw(b.end());
    }
}
