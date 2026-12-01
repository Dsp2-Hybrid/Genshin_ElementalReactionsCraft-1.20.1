package com.dsp2.genshinerc.client.render.entity.elereaction;

import com.dsp2.genshinerc.common.core.reaction.DendroCoreEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

@SuppressWarnings({"deprecation", "removal"})
public final class DendroCoreRenderer extends EntityRenderer<DendroCoreEntity> {
    private static final int SIDES = 10;
    private static final ResourceLocation ATLAS = new ResourceLocation("minecraft", "textures/atlas/blocks.png");
    private static final Vector3f LIGHT = new Vector3f(-0.43f, 0.83f, 0.37f).normalize();
    private static final List<Face> HULL = buildHull();

    private record Face(Vector3f a, Vector3f b, Vector3f c, int color) {}
    private record DrawFace(Face face, float depth) {}

    public DendroCoreRenderer(EntityRendererProvider.Context context) {
        super(context);
        shadowRadius = 0;
    }

    @Override
    public ResourceLocation getTextureLocation(DendroCoreEntity entity) {
        return ATLAS;
    }

    public static float ambientFraction(DendroCoreEntity core, float partial) {
        float remaining = core.remainingVisualTicks(partial);
        float t = Mth.clamp(remaining / (core.initialVisualTicks() * 0.30f), 0f, 1f);
        return t * t * (3f - 2f * t);
    }

    private static float opacity(float remaining) {
        if (remaining <= 0f) return 0f;
        float t = Mth.clamp(remaining / 120f, 0f, 1f);
        float base = Mth.lerp(t * t * (3f - 2f * t), 0.40f, 1f);
        if (remaining >= 80f) return base;
        double elapsed = (80f - remaining) / 20.0;
        double start = 0.65;
        double end = 2.0 * (start + 0.34 * 4.0);
        double cycles = start * elapsed + (end - start) * elapsed * elapsed / 8.0;
        return Mth.lerp((float) (0.5 + 0.5 * Math.cos(Math.PI * 2.0 * cycles)), 0.15f, base);
    }

    @Override
    public void render(DendroCoreEntity core, float yaw, float partial, PoseStack stack,
                       MultiBufferSource buffers, int packedLight) {
        float remaining = core.remainingVisualTicks(partial);
        float alpha = opacity(remaining);
        if (alpha <= 0f) return;
        float age = core.tickCount + partial;
        float pulse = 1f + 0.052f * Mth.sin(age * 0.24f);
        boolean missile = core.isHoming();

        stack.pushPose();
        try {
        stack.translate(0, core.visualHeight(partial), 0);
        if (missile && core.getDeltaMovement().lengthSqr() > 0.002) {
            var heading = core.getDeltaMovement().normalize();
            stack.mulPose(Axis.YP.rotation((float) Math.atan2(heading.x, heading.z)));
            stack.mulPose(Axis.XP.rotation((float) (Math.PI / 2.0 - Math.asin(heading.y))));
            stack.mulPose(Axis.YP.rotation(age * 0.31f));
            stack.scale(0.85f * pulse, 1.32f * pulse, 0.85f * pulse);
        } else {
            stack.mulPose(Axis.YP.rotation(age * 0.061f + core.getId() * 0.723f));
            stack.mulPose(Axis.ZP.rotation(0.13f + 0.075f * Mth.sin(age * 0.12f)));
            stack.scale(pulse, pulse, pulse);
        }

        Matrix4f model = stack.last().pose();
        if (alpha < 0.98f) {
            var inverseCamera = new org.joml.Quaternionf(entityRenderDispatcher.cameraOrientation()).conjugate();
            List<DrawFace> ordered = new ArrayList<>(HULL.size());
            for (Face face : HULL) {
                Vector3f center = new Vector3f(face.a()).add(face.b()).add(face.c()).mul(1f / 3f);
                model.transformPosition(center);
                center.rotate(inverseCamera);
                ordered.add(new DrawFace(face, center.z));
            }
            ordered.sort(Comparator.comparingDouble(DrawFace::depth));
            VertexConsumer buffer = buffers.getBuffer(CrystallizeShardRenderTypes.CORE_SOFT);
            for (DrawFace draw : ordered) draw(buffer, model, draw.face(), age, alpha, missile);
        } else {
            VertexConsumer buffer = buffers.getBuffer(CrystallizeShardRenderTypes.CORE_SOLID);
            for (Face face : HULL) draw(buffer, model, face, age, alpha, missile);
        }
        VertexConsumer glaze = buffers.getBuffer(CrystallizeShardRenderTypes.CORE_GLAZE);
        Matrix4f shell = new Matrix4f(model).scale(1.046f, 1.028f, 1.046f);
        Matrix4f ribs = new Matrix4f(model).scale(1.017f, 1.012f, 1.017f);
        for (Face face : HULL) {
            Vector3f normal = new Vector3f(face.b()).sub(face.a()).cross(new Vector3f(face.c()).sub(face.a())).normalize();
            float light = Math.max(0f, normal.dot(LIGHT));
            if (light > 0.12f) draw(glaze, shell, face, age, alpha * (0.14f + 0.20f * light), missile);
            if (light > 0.58f) draw(glaze, ribs, face, age, alpha * 0.20f, missile);
        }
        } finally {
            stack.popPose();
        }
        super.render(core, yaw, partial, stack, buffers, packedLight);
    }

    private static List<Face> buildHull() {
        float[] heights = {-0.31f, -0.22f, -0.05f, 0.12f, 0.25f, 0.36f};
        float[] radii = {0.032f, 0.157f, 0.23f, 0.224f, 0.143f, 0.024f};
        var faces = new ArrayList<Face>();
        Vector3f[][] ring = new Vector3f[heights.length][SIDES];
        for (int row = 0; row < heights.length; row++) {
            for (int i = 0; i < SIDES; i++) {
                double a = Math.PI * 2 * i / SIDES + 0.16 * row;
                float rib = (i & 1) == 0 ? 1.07f : 0.95f;
                ring[row][i] = new Vector3f((float) Math.cos(a) * radii[row] * rib + heights[row] * 0.17f,
                        heights[row], (float) Math.sin(a) * radii[row] * rib);
            }
        }
        for (int i = 0; i < SIDES; i++) {
            int next = (i + 1) % SIDES;
            face(faces, new Vector3f(-0.059f, -0.33f, 0), ring[0][i], ring[0][next], 0x4B7135);
            for (int row = 0; row < heights.length - 1; row++) {
                int color = (i & 1) == 0 ? 0x74AD38 : 0x428031;
                if (row >= 3) color = (i & 1) == 0 ? 0xA5D545 : 0x639E36;
                face(faces, ring[row][i], ring[row + 1][i], ring[row + 1][next], color);
                face(faces, ring[row][i], ring[row + 1][next], ring[row][next], color);
            }
            face(faces, ring[5][i], new Vector3f(0.067f, 0.39f, 0.0f), ring[5][next], 0xCCEA66);
            if (i % 2 == 0) {
                Vector3f left = new Vector3f(ring[2][i]).mul(1.018f, 1f, 1.018f);
                Vector3f lower = new Vector3f(ring[1][i]).lerp(ring[1][next], 0.25f).mul(1.02f, 1f, 1.02f);
                Vector3f tip = new Vector3f(ring[4][i]).mul(1.035f, 1f, 1.035f);
                Vector3f right = new Vector3f(ring[3][i]).lerp(ring[3][next], 0.28f).mul(1.02f, 1f, 1.02f);
                face(faces, left, lower, tip, 0xB3DC52);
                face(faces, tip, lower, right, 0x8DC848);
            }
        }
        return List.copyOf(faces);
    }

    private static void face(List<Face> faces, Vector3f a, Vector3f b, Vector3f c, int color) {
        Vector3f normal = new Vector3f(b).sub(a).cross(new Vector3f(c).sub(a));
        Vector3f center = new Vector3f(a).add(b).add(c).mul(1f / 3f);
        center.x -= center.y * 0.17f;
        faces.add(normal.dot(center) < 0f ? new Face(a, c, b, color) : new Face(a, b, c, color));
    }

    private static void draw(VertexConsumer out, Matrix4f model, Face face, float age, float opacity,
                             boolean missile) {
        Vector3f normal = new Vector3f(face.b()).sub(face.a()).cross(new Vector3f(face.c()).sub(face.a())).normalize();
        float shade = 0.44f + 0.56f * Math.max(0f, normal.dot(LIGHT));
        float shine = 0.18f + 0.14f * Mth.sin(age * 0.12f + normal.y * 3f) + (missile ? 0.14f : 0f);
        int color = ReactionFragments.mix(0x162D24, face.color(), shade);
        int ridge = ReactionFragments.mix(color, 0xC2E46E, shine);
        int alpha = Math.round(opacity * 255f);
        model.transformDirection(normal).normalize();
        CrystallizeShardRenderTypes.vertex(out, model, face.a(), normal, ridge, alpha);
        CrystallizeShardRenderTypes.vertex(out, model, face.b(), normal, color, alpha);
        CrystallizeShardRenderTypes.vertex(out, model, face.c(), normal, color, alpha);
    }
}
