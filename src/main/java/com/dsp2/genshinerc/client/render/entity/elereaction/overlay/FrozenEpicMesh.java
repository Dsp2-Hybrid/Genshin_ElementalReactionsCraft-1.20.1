package com.dsp2.genshinerc.client.render.entity.elereaction.overlay;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.world.entity.LivingEntity;
import yesman.epicfight.api.client.model.Mesh.DrawingFunction;
import yesman.epicfight.api.client.model.SkinnedMesh;
import yesman.epicfight.api.model.Armature;
import yesman.epicfight.api.utils.math.OpenMatrix4f;
import yesman.epicfight.client.renderer.shader.compute.ComputeShaderSetup;

import java.util.BitSet;
import java.util.Map;
import java.util.WeakHashMap;

public final class FrozenEpicMesh {
    private static final Map<SkinnedMesh, int[]> MESH_JOINTS = new WeakHashMap<>();
    private static final int[] INVALID = {};

    private FrozenEpicMesh() {}

    private static final Object HELD_LAYER_POSE = new Object();

    public static void draw(SkinnedMesh mesh, LivingEntity entity, PoseStack pose, MultiBufferSource buffers,
                            RenderType type, int light, float red, float green, float blue, float alpha,
                            int overlay, Armature armature, OpenMatrix4f[] matrices) {
        drawThrough(mesh, entity, pose, type, light, alpha, armature, matrices,
                () -> mesh.draw(pose, buffers, type, light, red, green, blue, alpha, overlay, armature, matrices));
    }

    public static void drawThrough(SkinnedMesh mesh, LivingEntity entity, PoseStack pose, RenderType type,
                                   int light, float alpha, Armature armature, OpenMatrix4f[] matrices, Runnable base) {
        if (matrices != null && FrozenMeshCapture.isActive(entity)) {
            Object key = armature == null ? mesh : armature;
            OpenMatrix4f[] frozen = FrozenMeshCapture.freezePose(entity, key, matrices, FrozenEpicMesh::copy);
            if (frozen.length == matrices.length) {
                OpenMatrix4f[] live = matrices.clone();
                System.arraycopy(copy(frozen), 0, matrices, 0, matrices.length);
                FrozenMeshCapture.restoreAfterRender(() -> System.arraycopy(live, 0, matrices, 0, matrices.length));
            }
        }

        boolean pushed = FrozenLocalYsmFacing.pushFrozenRoot(entity, mesh, pose);
        try {
            base.run();
            if (alpha <= 0f || !FrozenMeshCapture.hasCoating(entity) || type.isOutline()) return;

            OpenMatrix4f[] bound = bind(mesh, armature, matrices);
            if (bound == null) return;
            VertexConsumer coating = FrozenMeshCapture.epic(entity, type);
            if (coating != null) {
                mesh.drawPosed(pose, coating, DrawingFunction.NEW_ENTITY, light, 1f, 1f, 1f, alpha,
                        OverlayTexture.NO_OVERLAY, null, bound);
            }
        } finally {
            if (pushed) pose.popPose();
        }
    }

    @FunctionalInterface
    public interface HeldDraw {
        void draw(OpenMatrix4f[] poses, MultiBufferSource buffers);
    }

    public static void drawHeld(LivingEntity entity, Armature armature, net.minecraft.world.InteractionHand hand,
                                net.minecraft.world.item.ItemStack stack, OpenMatrix4f[] poses,
                                PoseStack pose, MultiBufferSource buffers, HeldDraw draw) {
        if (!FrozenMeshCapture.isActive(entity)) {
            draw.draw(poses, buffers);
            return;
        }

        OpenMatrix4f[] armaturePoses = armature == null ? null : armature.getPoseMatrices();
        OpenMatrix4f[] held = poses;
        if (poses != null) {
            Object key = poses == armaturePoses ? armature : HELD_LAYER_POSE;
            OpenMatrix4f[] snapshot = FrozenMeshCapture.freezePose(entity, key, poses, FrozenEpicMesh::copy);
            if (snapshot.length == poses.length) held = copy(snapshot);
        }

        OpenMatrix4f[] restore = null;
        if (armaturePoses != null) {
            OpenMatrix4f[] snapshot = FrozenMeshCapture.freezePose(entity, armature, armaturePoses, FrozenEpicMesh::copy);
            if (snapshot.length == armaturePoses.length) {
                restore = armaturePoses.clone();
                System.arraycopy(copy(snapshot), 0, armaturePoses, 0, armaturePoses.length);
            }
        }

        OpenMatrix4f[] frozen = held;
        var slot = hand == net.minecraft.world.InteractionHand.MAIN_HAND
                ? FrozenMeshCapture.HeldSlot.EPIC_MAIN : FrozenMeshCapture.HeldSlot.EPIC_OFF;
        try {
            FrozenMeshCapture.drawHeld(entity, slot, stack, pose, buffers, output -> draw.draw(frozen, output));
        } finally {
            if (restore != null) System.arraycopy(restore, 0, armaturePoses, 0, armaturePoses.length);
        }
    }

    public static boolean drawHeldOnCpu(SkinnedMesh mesh, PoseStack pose, MultiBufferSource buffers, RenderType type,
                                        DrawingFunction draw, int light, float red, float green, float blue,
                                        float alpha, int overlay, Armature armature, OpenMatrix4f[] matrices) {
        if (!FrozenMeshCapture.isHeldBuffer(buffers) || type.isOutline()) return false;
        OpenMatrix4f[] bound = bind(mesh, armature, matrices);
        if (bound == null) return false;

        RenderType triangles = yesman.epicfight.client.renderer.EpicFightRenderTypes.getTriangulated(type);
        mesh.drawPosed(pose, buffers.getBuffer(triangles), draw, light, red, green, blue, alpha, overlay, null, bound);
        return true;
    }

    private static OpenMatrix4f[] copy(OpenMatrix4f[] source) {
        OpenMatrix4f[] result = new OpenMatrix4f[source.length];
        for (int i = 0; i < source.length; i++) {
            if (source[i] != null) result[i] = new OpenMatrix4f(source[i]);
        }
        return result;
    }

    private static OpenMatrix4f[] bind(SkinnedMesh mesh, Armature armature, OpenMatrix4f[] matrices) {
        if (matrices == null || matrices.length == 0) return null;
        int last = mesh.getMaxJointCount();
        if (last < 0 || last >= matrices.length || last >= ComputeShaderSetup.TOTAL_POSES.length) return null;
        int[] used = MESH_JOINTS.computeIfAbsent(mesh, FrozenEpicMesh::usedJoints);
        if (used.length == 0) return null;

        OpenMatrix4f[] bound = new OpenMatrix4f[last + 1];
        OpenMatrix4f identity = new OpenMatrix4f();
        for (int id = 0; id < bound.length; id++) bound[id] = identity;
        for (int id : used) {
            if (matrices[id] == null) return null;
            if (armature == null) {
                bound[id] = matrices[id];
                continue;
            }
            var joint = armature.searchJointById(id);
            if (joint == null || joint.getToOrigin() == null) return null;
            OpenMatrix4f matrix = new OpenMatrix4f(matrices[id]);
            matrix.mulBack(joint.getToOrigin());
            bound[id] = matrix;
        }
        return bound;
    }

    private static int[] usedJoints(SkinnedMesh mesh) {
        BitSet used = new BitSet();
        int last = mesh.getMaxJointCount();
        for (int[] influences : mesh.affectingJointIndices()) {
            for (int id : influences) {
                if (id < 0 || id > last) return INVALID;
                used.set(id);
            }
        }
        return used.stream().toArray();
    }
}
