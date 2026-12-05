package com.dsp2.genshinerc.client.render.entity.elereaction.overlay.shield;

import com.dsp2.genshinerc.client.render.entity.elereaction.CrystallizeShardRenderTypes;
import com.dsp2.genshinerc.client.render.hud.bar.ClientCombatBars;
import com.dsp2.genshinerc.client.render.hud.bar.config.BarConfig;
import com.dsp2.genshinerc.client.render.hud.bar.shield.ShieldShellProfile;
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
    private static final List<Tile> TILES = createTiles();

    private record Tile(Vector3f a, Vector3f b, Vector3f c, Vector3f ia, Vector3f ib, Vector3f ic,
                        Vector3f normal, Vector3f center, float tone) {}
    private record Shell(Vec3 offset, float radius, int rgb, float fade, float strength, float hit,
                         ShieldShellProfile profile) {}
    private record Color(int rgb, float alpha) {}

    private ElementShieldSphereRenderer() {}

    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void render(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;

        Vec3 camera = event.getCamera().getPosition();
        long now = Util.getMillis();
        float partial = event.getPartialTick();
        BarConfig cfg = BarConfig.get();
        List<Shell> shells = new ArrayList<>();

        for (Entity entity : mc.level.entitiesForRendering()) {
            if (!(entity instanceof LivingEntity living) || living.isInvisible()
                    || (living == mc.getCameraEntity() && mc.options.getCameraType().isFirstPerson())) continue;

            var shield = ClientCombatBars.shield(entity.getId());
            if (shield == null || (!living.isAlive() && shield.amount() > 0f)) continue;

            float fade = shield.shellFade(now);
            float hit = shield.hitFlash(now);
            if (shield.amount() > 0f) fade = Math.max(fade, hit * 0.85f);

            float radius = EleShieldSurface.shellRadius(living);
            if (fade <= 0.008f || !(radius > 0f)) continue;

            Vec3 offset = new Vec3(
                    Mth.lerp(partial, living.xo, living.getX()) - camera.x,
                    Mth.lerp(partial, living.yo, living.getY()) - camera.y + living.getBbHeight() * 0.52,
                    Mth.lerp(partial, living.zo, living.getZ()) - camera.z);
            if (offset.lengthSqr() > (72.0 + radius) * (72.0 + radius)) continue;
            shells.add(new Shell(offset, radius, shield.color(cfg, living.getMaxHealth(), 0),
                    fade, shield.shellStrength(), hit, ShieldShellProfile.of(shield)));
        }

        if (shells.isEmpty()) return;
        shells.sort(Comparator.comparingDouble((Shell shell) -> shell.offset().lengthSqr()).reversed());
        PoseStack poses = event.getPoseStack();
        var type = CrystallizeShardRenderTypes.SHIELD;
        VertexConsumer out = BUFFER.getBuffer(type);
        try {
            for (Shell shell : shells) {
                poses.pushPose();
                try {
                    Vec3 offset = shell.offset();
                    poses.translate(offset.x, offset.y, offset.z);
                    poses.scale(shell.radius(), shell.radius(), shell.radius());
                    draw(out, poses.last().pose(), shell, now);
                } finally {
                    poses.popPose();
                }
            }
        } finally {
            BUFFER.endBatch(type);
        }
    }

    private static void draw(VertexConsumer out, Matrix4f model, Shell shell, long now) {
        Vec3 offset = shell.offset();
        float range = shell.radius();
        Vector3f eye = new Vector3f((float) (-offset.x / range), (float) (-offset.y / range),
                (float) (-offset.z / range));
        float hit = Mth.clamp(shell.hit(), 0f, 1f);
        float strength = Mth.clamp(shell.strength(), 0f, 1f);
        float fade = Mth.clamp(shell.fade(), 0f, 1f);
        float phase = (now % 2600L) * ((float) (2.0 * Math.PI) / 2600f);
        Vector3f normal = new Vector3f();
        Vector3f scratch = new Vector3f();
        boolean inside = eye.lengthSquared() < 1f;
        ShieldShellProfile profile = shell.profile();
        int rgb = profile == ShieldShellProfile.HYDRO ? mix(shell.rgb(), 0xFFFFFF, 0.12f) : shell.rgb();

        for (Tile tile : TILES) {
            float signed = tile.normal().dot(scratch.set(eye).sub(tile.center()));
            if ((!inside && signed <= 0f) || (inside && signed >= 0f)) continue;
            boolean reverse = signed < 0f;
            model.transformDirection(normal.set(tile.normal()).mul(reverse ? -1f : 1f)).normalize();

            float glint = 0.5f + 0.5f * Mth.cos(phase + tile.center().y * 4f + tile.tone() * 3f);
            glint *= glint;
            float flash = hit * (0.55f + 0.45f * hit);
            float fillWhite = Math.min(0.94f, 0.035f + 0.12f * tile.tone() + 0.81f * flash);
            float edgeWhite = Math.min(0.96f, 0.20f + 0.16f * glint + 0.65f * flash);
            Color fill = new Color(mix(rgb, 0xFFFFFF, fillWhite),
                    fade * (0.83f + 0.14f * strength + 0.05f * tile.tone() + 0.66f * flash));
            Color edge = new Color(mix(rgb, 0xFFFFFF, edgeWhite),
                    fade * (0.77f + 0.13f * strength + 0.10f * glint + 0.42f * flash));

            tri(out, model, normal, eye, scratch, tile.ia(), tile.ib(), tile.ic(), fill, reverse, false, profile);
            seam(out, model, normal, eye, scratch, tile.a(), tile.b(), tile.ia(), tile.ib(), edge, reverse, profile);
            seam(out, model, normal, eye, scratch, tile.b(), tile.c(), tile.ib(), tile.ic(), edge, reverse, profile);
            seam(out, model, normal, eye, scratch, tile.c(), tile.a(), tile.ic(), tile.ia(), edge, reverse, profile);
        }
    }

    private static void seam(VertexConsumer out, Matrix4f model, Vector3f normal, Vector3f eye, Vector3f scratch,
                             Vector3f a, Vector3f b, Vector3f ia, Vector3f ib, Color color, boolean reverse,
                             ShieldShellProfile profile) {
        tri(out, model, normal, eye, scratch, a, b, ib, color, reverse, true, profile);
        tri(out, model, normal, eye, scratch, a, ib, ia, color, reverse, true, profile);
    }

    private static void tri(VertexConsumer out, Matrix4f model, Vector3f normal, Vector3f eye, Vector3f scratch,
                            Vector3f a, Vector3f b, Vector3f c, Color color, boolean reverse, boolean seam,
                            ShieldShellProfile profile) {
        vertex(out, model, normal, eye, scratch, a, color, seam, profile);
        vertex(out, model, normal, eye, scratch, reverse ? c : b, color, seam, profile);
        vertex(out, model, normal, eye, scratch, reverse ? b : c, color, seam, profile);
    }

    private static void vertex(VertexConsumer out, Matrix4f model, Vector3f normal, Vector3f eye, Vector3f scratch,
                               Vector3f p, Color color, boolean seam, ShieldShellProfile profile) {
        scratch.set(eye).sub(p);
        float denominator = (float) Math.sqrt(scratch.lengthSquared() * p.lengthSquared());
        float facing = Mth.clamp(Math.abs(p.dot(scratch)) / Math.max(denominator, 0.0001f), 0f, 1f);
        float rim = 1f - facing;
        rim = rim * rim * (3f - 2f * rim);
        float opacity = profile.shellOpacity(seam, rim);
        int alpha = Math.round(255f * Mth.clamp(color.alpha() * opacity, 0f, 1f));
        CrystallizeShardRenderTypes.vertex(out, model, p, normal, color.rgb(), alpha);
    }

    private static int mix(int a, int b, float amount) {
        int r = Math.round(Mth.lerp(amount, (a >>> 16) & 255, (b >>> 16) & 255));
        int g = Math.round(Mth.lerp(amount, (a >>> 8) & 255, (b >>> 8) & 255));
        int bl = Math.round(Mth.lerp(amount, a & 255, b & 255));
        return r << 16 | g << 8 | bl;
    }

    private static List<Tile> createTiles() {
        float t = (1f + (float) Math.sqrt(5.0)) * 0.5f;
        Vector3f[] points = {
                new Vector3f(-1, t, 0), new Vector3f(1, t, 0), new Vector3f(-1, -t, 0),
                new Vector3f(1, -t, 0), new Vector3f(0, -1, t), new Vector3f(0, 1, t),
                new Vector3f(0, -1, -t), new Vector3f(0, 1, -t), new Vector3f(t, 0, -1),
                new Vector3f(t, 0, 1), new Vector3f(-t, 0, -1), new Vector3f(-t, 0, 1)
        };
        for (Vector3f point : points) point.normalize();
        int[] faces = {
                0,11,5, 0,5,1, 0,1,7, 0,7,10, 0,10,11, 1,5,9, 5,11,4, 11,10,2,
                10,7,6, 7,1,8, 3,9,4, 3,4,2, 3,2,6, 3,6,8, 3,8,9, 4,9,5,
                2,4,11, 6,2,10, 8,6,7, 9,8,1
        };
        List<Tile> tiles = new ArrayList<>(320);
        for (int i = 0; i < faces.length; i += 3) {
            subdivide(tiles, points[faces[i]], points[faces[i + 1]], points[faces[i + 2]], 2);
        }
        return List.copyOf(tiles);
    }

    private static void subdivide(List<Tile> tiles, Vector3f a, Vector3f b, Vector3f c, int levels) {
        if (levels > 0) {
            Vector3f ab = new Vector3f(a).add(b).normalize();
            Vector3f bc = new Vector3f(b).add(c).normalize();
            Vector3f ca = new Vector3f(c).add(a).normalize();
            subdivide(tiles, a, ab, ca, levels - 1);
            subdivide(tiles, b, bc, ab, levels - 1);
            subdivide(tiles, c, ca, bc, levels - 1);
            subdivide(tiles, ab, bc, ca, levels - 1);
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
        float tone = ((tiles.size() * 73 + 19) & 255) / 255f;
        float inset = 0.075f;
        tiles.add(new Tile(a, b, c, new Vector3f(a).lerp(center, inset), new Vector3f(b).lerp(center, inset),
                new Vector3f(c).lerp(center, inset), normal, center, tone));
    }
}
