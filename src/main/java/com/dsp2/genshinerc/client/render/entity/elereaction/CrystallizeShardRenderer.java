package com.dsp2.genshinerc.client.render.entity.elereaction;

import com.dsp2.genshinerc.common.core.reaction.CrystallizeShardDrop;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.item.ItemEntity;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

public final class CrystallizeShardRenderer {
    private static final int SIDES = 6;
    private static final Vector3f LIGHT = new Vector3f(-0.36f, 0.78f, 0.52f).normalize();

    private CrystallizeShardRenderer() {}

    public static void render(ItemEntity item, float partialTick, PoseStack poses, MultiBufferSource buffers) {
        float opacity = CrystallizeShardDrop.opacity(item, partialTick);
        int alpha = Math.round(255f * opacity);
        if (alpha == 0) return;
        int rgb = CrystallizeShardDrop.color(item.getItem());
        float age = CrystallizeShardDrop.age(item, partialTick);
        float life = CrystallizeShardDrop.life(item, partialTick);
        float scale = CrystallizeShardDrop.scale(item, partialTick);
        float phase = CrystallizeShardDrop.shardPhase(item);
        float angle = age * 0.045f + phase;

        Vector3f[] shoulders = new Vector3f[SIDES];
        Vector3f[] waist = new Vector3f[SIDES];
        Vector3f top = new Vector3f(0.035f, 0.45f, -0.015f).rotateY(angle);
        Vector3f bottom = new Vector3f(-0.045f, -0.43f, 0.025f).rotateY(angle);

        List<Vector3f> silhouette = new ArrayList<>(2 + SIDES * 2);
        silhouette.add(top);
        silhouette.add(bottom);

        for (int i = 0; i < SIDES; i++) {
            double radians = i * Math.PI * 2 / SIDES;
            float x = (float) Math.cos(radians);
            float z = (float) Math.sin(radians);
            shoulders[i] = new Vector3f(x * 0.29f, 0.115f + (i % 2) * 0.025f, z * 0.29f).rotateY(angle);
            waist[i] = new Vector3f(x * 0.205f - 0.015f, -0.14f, z * 0.205f).rotateY(angle);
            silhouette.add(shoulders[i]);
            silhouette.add(waist[i]);
        }

        poses.pushPose();
        poses.translate(0.0, CrystallizeShardDrop.visualCenter(item, partialTick), 0.0);
        poses.scale(scale, scale, scale);

        VertexConsumer body = buffers.getBuffer(CrystallizeShardRenderTypes.BODY);
        Matrix4f model = poses.last().pose();
        for (int i = 0; i < SIDES; i++) {
            int next = (i + 1) % SIDES;
            face(body, model, top, shoulders[i], shoulders[next], rgb, age, i, life, alpha);
            face(body, model, shoulders[i], waist[i], waist[next], rgb, age, i, life, alpha);
            face(body, model, shoulders[i], waist[next], shoulders[next], rgb, age, i, life, alpha);
            face(body, model, waist[i], bottom, waist[next], rgb, age, i, life, alpha);
        }

        Quaternionf camera = new Quaternionf(Minecraft.getInstance().getEntityRenderDispatcher().cameraOrientation());
        Quaternionf inverse = new Quaternionf(camera).conjugate();
        List<Vector3f> projected = new ArrayList<>(silhouette.size());
        for (Vector3f point : silhouette) projected.add(new Vector3f(point).rotate(inverse));

        List<Vector3f> hull = convexHull(projected);
        if (hull.size() >= 3) {
            poses.mulPose(camera);
            edge(buffers.getBuffer(CrystallizeShardRenderTypes.EDGE), poses.last().pose(), hull, rgb, life, opacity);
        }

        poses.popPose();
    }

    private static void face(VertexConsumer buffer, Matrix4f matrix, Vector3f first, Vector3f second, Vector3f third,
                             int rgb, float age, int facet, float life, int alpha) {
        Vector3f normal = new Vector3f(second).sub(first).cross(new Vector3f(third).sub(first)).normalize();
        Vector3f center = new Vector3f(first).add(second).add(third);
        if (normal.dot(center) < 0f) {
            normal.negate();
            Vector3f swap = second;
            second = third;
            third = swap;
        }

        float lighting = (0.49f + 0.40f * Math.max(0f, normal.dot(LIGHT))) * (0.86f + life * 0.14f);
        float reflection = (0.04f + 0.13f * (float) Math.pow(
                Math.max(0f, Mth.cos(age * 0.055f + facet * 1.0472f)), 5.0)) * life;
        int shaded = tint(rgb, lighting, reflection);
        int highlight = tint(rgb, lighting + 0.12f, reflection + 0.04f);
        matrix.transformDirection(normal).normalize();
        CrystallizeShardRenderTypes.vertex(buffer, matrix, first, normal, highlight, alpha);
        CrystallizeShardRenderTypes.vertex(buffer, matrix, second, normal, shaded, alpha);
        CrystallizeShardRenderTypes.vertex(buffer, matrix, third, normal, shaded, alpha);
    }

    private static void edge(VertexConsumer buffer, Matrix4f matrix, List<Vector3f> hull,
                             int rgb, float life, float opacity) {
        int glow = tint(rgb, 1.08f, 0.03f);
        int innerAlpha = Math.round((170f + 65f * life) * opacity);
        int middleAlpha = Math.round((40f + 57f * life) * opacity);

        float centerX = 0f;
        float centerY = 0f;
        float depth = Float.POSITIVE_INFINITY;
        for (Vector3f point : hull) {
            centerX += point.x;
            centerY += point.y;
            depth = Math.min(depth, point.z);
        }
        centerX /= hull.size();
        centerY /= hull.size();
        depth -= 0.006f;
        float middleWidth = 0.019f + life * 0.007f;
        float outerWidth = 0.049f + life * 0.016f;

        for (int i = 0; i < hull.size(); i++) {
            Vector3f a = hull.get(i);
            Vector3f b = hull.get((i + 1) % hull.size());
            Vector3f innerA = expanded(a, centerX, centerY, depth, 0.002f);
            Vector3f innerB = expanded(b, centerX, centerY, depth, 0.002f);
            Vector3f middleA = expanded(a, centerX, centerY, depth, middleWidth);
            Vector3f middleB = expanded(b, centerX, centerY, depth, middleWidth);
            Vector3f outerA = expanded(a, centerX, centerY, depth, outerWidth);
            Vector3f outerB = expanded(b, centerX, centerY, depth, outerWidth);

            strip(buffer, matrix, innerA, innerB, middleA, middleB, glow, innerAlpha, middleAlpha);
            strip(buffer, matrix, middleA, middleB, outerA, outerB, glow, middleAlpha, 0);
        }
    }

    private static Vector3f expanded(Vector3f point, float centerX, float centerY, float depth, float width) {
        float x = point.x - centerX;
        float y = point.y - centerY;
        float length = (float) Math.sqrt(x * x + y * y);
        float factor = length > 1.0e-5f ? width / length : 0f;
        return new Vector3f(point.x + x * factor, point.y + y * factor, depth);
    }

    private static void strip(VertexConsumer buffer, Matrix4f matrix, Vector3f a, Vector3f b, Vector3f c, Vector3f d,
                              int color, int nearAlpha, int farAlpha) {
        Vector3f normal = matrix.transformDirection(new Vector3f(0f, 0f, -1f)).normalize();
        CrystallizeShardRenderTypes.vertex(buffer, matrix, a, normal, color, nearAlpha);
        CrystallizeShardRenderTypes.vertex(buffer, matrix, b, normal, color, nearAlpha);
        CrystallizeShardRenderTypes.vertex(buffer, matrix, c, normal, color, farAlpha);
        CrystallizeShardRenderTypes.vertex(buffer, matrix, b, normal, color, nearAlpha);
        CrystallizeShardRenderTypes.vertex(buffer, matrix, d, normal, color, farAlpha);
        CrystallizeShardRenderTypes.vertex(buffer, matrix, c, normal, color, farAlpha);
    }

    private static List<Vector3f> convexHull(List<Vector3f> points) {
        points.sort(Comparator.comparingDouble((Vector3f point) -> point.x).thenComparingDouble(point -> point.y));
        List<Vector3f> hull = new ArrayList<>();

        for (Vector3f point : points) appendHull(hull, point, 0);
        int lower = hull.size() - 1;
        for (int i = points.size() - 2; i >= 0; i--) appendHull(hull, points.get(i), lower);
        if (!hull.isEmpty()) hull.remove(hull.size() - 1);
        return hull;
    }

    private static void appendHull(List<Vector3f> hull, Vector3f point, int floor) {
        while (hull.size() >= floor + 2) {
            int last = hull.size() - 1;
            Vector3f first = hull.get(last - 1);
            Vector3f second = hull.get(last);
            float cross = (second.x - first.x) * (point.y - first.y)
                    - (second.y - first.y) * (point.x - first.x);
            if (cross > 1.0e-6f) break;
            hull.remove(last);
        }
        hull.add(point);
    }

    private static int tint(int rgb, float light, float reflection) {
        int r = channel((rgb >> 16) & 255, light, reflection);
        int g = channel((rgb >> 8) & 255, light, reflection);
        int b = channel(rgb & 255, light, reflection);
        return (r << 16) | (g << 8) | b;
    }

    private static int channel(int value, float light, float reflection) {
        return Mth.clamp(Math.round(value * light + (255 - value) * reflection), 0, 255);
    }

}
