package com.dsp2.genshinerc.client.render.entity.elereaction.overlay.shield;

import com.dsp2.genshinerc.client.render.entity.elereaction.CrystallizeShardRenderTypes;
import com.dsp2.genshinerc.client.render.hud.bar.ClientCombatBars;
import com.dsp2.genshinerc.client.render.hud.bar.config.BarConfig;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

@Mod.EventBusSubscriber(modid = "genshinerc", value = Dist.CLIENT)
public final class ElementShieldSphereRenderer {
    private static final MultiBufferSource.BufferSource BUFFER =
            MultiBufferSource.immediate(new BufferBuilder(65536));
    private static final List<Tile> TILES = mesh();

    private record Tile(Vector3f a, Vector3f b, Vector3f c, Vector3f ia, Vector3f ib, Vector3f ic,
                        Vector3f normal, Vector3f center, float tone) {}
    private record Shell(double x, double y, double z, float radius, int rgb, float fade,
                         float strength, float hit, double distance) {}

    private ElementShieldSphereRenderer() {}

    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void render(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;

        Vec3 camera = event.getCamera().getPosition();
        PoseStack pose = event.getPoseStack();
        long now = Util.getMillis();
        float partial = event.getPartialTick();
        BarConfig cfg = BarConfig.get();
        List<Shell> shells = new ArrayList<>();
        for (Entity entity : mc.level.entitiesForRendering()) {
            if (!(entity instanceof LivingEntity living) || living.isInvisible()
                    || (living == mc.getCameraEntity() && mc.options.getCameraType().isFirstPerson())) continue;
            var shield = ClientCombatBars.shield(living.getId());
            if (shield == null || (!living.isAlive() && shield.amount() > 0f)) continue;
            float fade = shield.shellFade(now);
            if (fade <= 0.008f) continue;
            double x = Mth.lerp(partial, living.xo, living.getX()) - camera.x;
            double y = Mth.lerp(partial, living.yo, living.getY()) - camera.y + living.getBbHeight() * 0.52;
            double z = Mth.lerp(partial, living.zo, living.getZ()) - camera.z;
            float radius = EleShieldSurface.shellRadius(living);
            double distance = x * x + y * y + z * z;
            if (distance > (72.0 + radius) * (72.0 + radius)) continue;
            shells.add(new Shell(x, y, z, radius, shield.color(cfg, living.getMaxHealth(), 0),
                    fade, shield.shellStrength(), shield.hitFlash(now), distance));
        }
        if (shells.isEmpty()) return;
        shells.sort(Comparator.comparingDouble(Shell::distance).reversed());

        var type = CrystallizeShardRenderTypes.SHIELD;
        VertexConsumer out = BUFFER.getBuffer(type);
        try {
            for (Shell shell : shells) {
                pose.pushPose();
                try {
                    pose.translate(shell.x(), shell.y(), shell.z());
                    pose.scale(shell.radius(), shell.radius(), shell.radius());
                    draw(out, pose.last().pose(), shell, now);
                } finally {
                    pose.popPose();
                }
            }
        } finally {
            BUFFER.endBatch(type);
        }
    }

    private static void draw(VertexConsumer out, Matrix4f model, Shell shell, long now) {
        float inv = 1f / shell.radius();
        Vector3f eye = new Vector3f((float) -shell.x() * inv, (float) -shell.y() * inv, (float) -shell.z() * inv);
        float hit = Mth.clamp(shell.hit(), 0f, 1f);
        float strength = Mth.clamp(shell.strength(), 0f, 1f);
        float phase = (now % 2400L) * (Mth.TWO_PI / 2400f);
        Vector3f view = new Vector3f();
        Vector3f normal = new Vector3f();
        for (Tile tile : TILES) {
            view.set(eye).sub(tile.center());
            float signed = tile.normal().dot(view);
            boolean reverse = shell.distance() < shell.radius() * shell.radius();
            if ((!reverse && signed <= 0f) || (reverse && signed >= 0f)) continue;
            float facing = Math.abs(signed) / Math.max(0.001f, view.length());
            float rim = Mth.clamp(1f - facing, 0f, 1f);
            rim *= rim;
            float glint = 0.5f + 0.5f * Mth.cos(phase + tile.center().y * 5f + tile.tone() * 4f);
            glint *= glint;
            int fill = mix(shell.rgb(), 0xFFFFFF, 0.06f + tile.tone() * 0.22f + hit * 0.42f);
            int edge = mix(shell.rgb(), 0xFFFFFF, 0.42f + glint * 0.24f + hit * 0.27f);
            int fillAlpha = alpha(shell.fade() * (0.13f + 0.09f * tile.tone()
                    + 0.06f * strength + 0.24f * rim + 0.29f * hit));
            int edgeAlpha = alpha(shell.fade() * (0.28f + 0.09f * strength
                    + 0.14f * glint + 0.29f * rim + 0.23f * hit));
            model.transformDirection(normal.set(tile.normal()).mul(reverse ? -1f : 1f)).normalize();
            tri(out, model, normal, tile.ia(), tile.ib(), tile.ic(), fill, fillAlpha, reverse);
            seam(out, model, normal, tile.a(), tile.b(), tile.ia(), tile.ib(), edge, edgeAlpha, reverse);
            seam(out, model, normal, tile.b(), tile.c(), tile.ib(), tile.ic(), edge, edgeAlpha, reverse);
            seam(out, model, normal, tile.c(), tile.a(), tile.ic(), tile.ia(), edge, edgeAlpha, reverse);
        }
    }

    private static void seam(VertexConsumer out, Matrix4f model, Vector3f normal,
                             Vector3f a, Vector3f b, Vector3f ia, Vector3f ib,
                             int color, int alpha, boolean reverse) {
        tri(out, model, normal, a, b, ib, color, alpha, reverse);
        tri(out, model, normal, a, ib, ia, color, alpha, reverse);
    }

    private static void tri(VertexConsumer out, Matrix4f model, Vector3f normal,
                            Vector3f a, Vector3f b, Vector3f c, int color, int alpha, boolean reverse) {
        CrystallizeShardRenderTypes.vertex(out, model, a, normal, color, alpha);
        CrystallizeShardRenderTypes.vertex(out, model, reverse ? c : b, normal, color, alpha);
        CrystallizeShardRenderTypes.vertex(out, model, reverse ? b : c, normal, color, alpha);
    }

    private static int alpha(float a) {
        return Math.round(255f * Mth.clamp(a, 0f, 0.97f));
    }

    private static int mix(int a, int b, float t) {
        int r = Math.round(Mth.lerp(t, (a >>> 16) & 255, (b >>> 16) & 255));
        int g = Math.round(Mth.lerp(t, (a >>> 8) & 255, (b >>> 8) & 255));
        int bl = Math.round(Mth.lerp(t, a & 255, b & 255));
        return r << 16 | g << 8 | bl;
    }

    private static List<Tile> mesh() {
        float t = (1f + (float) Math.sqrt(5.0)) * 0.5f;
        Vector3f[] v = {
                new Vector3f(-1, t, 0), new Vector3f(1, t, 0), new Vector3f(-1, -t, 0),
                new Vector3f(1, -t, 0), new Vector3f(0, -1, t), new Vector3f(0, 1, t),
                new Vector3f(0, -1, -t), new Vector3f(0, 1, -t), new Vector3f(t, 0, -1),
                new Vector3f(t, 0, 1), new Vector3f(-t, 0, -1), new Vector3f(-t, 0, 1)
        };
        for (Vector3f p : v) p.normalize();
        int[] faces = {
                0,11,5, 0,5,1, 0,1,7, 0,7,10, 0,10,11, 1,5,9, 5,11,4, 11,10,2,
                10,7,6, 7,1,8, 3,9,4, 3,4,2, 3,2,6, 3,6,8, 3,8,9, 4,9,5,
                2,4,11, 6,2,10, 8,6,7, 9,8,1
        };
        List<Tile> out = new ArrayList<>(320);
        for (int i = 0; i < faces.length; i += 3) {
            subdivide(out, v[faces[i]], v[faces[i + 1]], v[faces[i + 2]], 2);
        }
        return List.copyOf(out);
    }

    private static void subdivide(List<Tile> out, Vector3f a, Vector3f b, Vector3f c, int levels) {
        if (levels > 0) {
            Vector3f ab = new Vector3f(a).add(b).normalize();
            Vector3f bc = new Vector3f(b).add(c).normalize();
            Vector3f ca = new Vector3f(c).add(a).normalize();
            subdivide(out, a, ab, ca, levels - 1);
            subdivide(out, b, bc, ab, levels - 1);
            subdivide(out, c, ca, bc, levels - 1);
            subdivide(out, ab, bc, ca, levels - 1);
            return;
        }
        Vector3f center = new Vector3f(a).add(b).add(c).mul(1f / 3f);
        Vector3f normal = new Vector3f(b).sub(a).cross(new Vector3f(c).sub(a)).normalize();
        if (normal.dot(center) < 0f) {
            Vector3f swap = b;
            b = c;
            c = swap;
            normal.negate();
        }
        float tone = ((out.size() * 73 + 19) & 255) / 255f;
        float inset = 0.11f;
        out.add(new Tile(a, b, c, new Vector3f(a).lerp(center, inset), new Vector3f(b).lerp(center, inset),
                new Vector3f(c).lerp(center, inset), normal, center, tone));
    }
}
