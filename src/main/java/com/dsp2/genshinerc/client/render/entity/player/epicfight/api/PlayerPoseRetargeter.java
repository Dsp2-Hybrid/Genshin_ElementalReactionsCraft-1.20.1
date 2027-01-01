package com.dsp2.genshinerc.client.render.entity.player.epicfight.api;

import com.google.gson.JsonObject;
import net.minecraft.world.entity.LivingEntity;
import yesman.epicfight.api.animation.Joint;
import yesman.epicfight.api.asset.JsonAssetLoader;
import yesman.epicfight.api.model.Armature;
import yesman.epicfight.api.utils.math.OpenMatrix4f;
import yesman.epicfight.api.utils.math.Vec3f;
import yesman.epicfight.main.EpicFightSharedConstants;

import java.util.Arrays;
import java.util.List;

/** Render-only target rig. Source matrices are EF's final blended model-space pose, never skin matrices. */
final class PlayerPoseRetargeter {
    private final Armature target;
    private final int[] parents;
    private final int[] order;
    private final int[] sourceIds;
    private final OpenMatrix4f[] corrections;
    private final Swing[] swings;
    private final PlayerMotionLayers layers;
    private final boolean[] translationOnly;
    private final OpenMatrix4f inverse = new OpenMatrix4f();
    private final OpenMatrix4f attachmentParent = new OpenMatrix4f();
    private Armature boundSource;

    private record Swing(Vec3f axis, float degrees, float speed, float phase) {}

    PlayerPoseRetargeter(JsonAssetLoader loader, List<String> names) {
        target = loader.loadArmature(Armature::new);
        int count = target.getJointNumber();
        if (count < names.size() || count > EpicFightSharedConstants.MAX_JOINTS) {
            throw new IllegalArgumentException("Invalid target joint count: " + count);
        }
        parents = new int[count];
        Arrays.fill(parents, -1);
        order = new int[count];
        sourceIds = new int[count];
        corrections = OpenMatrix4f.allocateMatrixArray(count);
        swings = new Swing[count];
        var joints = target.rootJoint.getAllJoints();
        if (joints.size() != count) throw new IllegalArgumentException("Duplicate target joint");
        for (int i = 0; i < count; i++) {
            Joint joint = joints.get(i);
            int id = joint.getId();
            if (id < 0 || id >= count || target.searchJointById(id) != joint) {
                throw new IllegalArgumentException("Invalid target joint ID: " + id);
            }
            order[i] = id;
            sourceIds[id] = names.indexOf(joint.getName());
            checkBind(joint);
            for (Joint child : joint.getSubJoints()) parents[child.getId()] = id;
        }
        for (String name : names) {
            if (!target.hasJoint(name)) throw new IllegalArgumentException("Missing target joint: " + name);
        }
        translationOnly = new boolean[count];
        var attachments = loader.getRootJson().getAsJsonArray("gerc_translation_only");
        if (attachments != null) for (var entry : attachments) {
            var joint = target.searchJointByName(entry.getAsString());
            if (joint == null || sourceIds[joint.getId()] >= 0 || parents[joint.getId()] != target.rootJoint.getId()) {
                throw new IllegalArgumentException("Expected a direct attachment to Root: " + entry);
            }
            translationOnly[joint.getId()] = true;
        }
        layers = new PlayerMotionLayers(target, loader.getRootJson().getAsJsonArray("gerc_layers"));
        JsonObject secondary = loader.getRootJson().getAsJsonObject("gerc_secondary");
        if (secondary == null) return;
        for (var entry : secondary.entrySet()) {
            Joint joint = target.searchJointByName(entry.getKey());
            var values = entry.getValue().getAsJsonArray();
            if (joint == null || sourceIds[joint.getId()] >= 0 || values.size() != 6) {
                throw new IllegalArgumentException("Invalid secondary joint: " + entry.getKey());
            }
            float[] v = new float[6];
            for (int i = 0; i < v.length; i++) {
                v[i] = values.get(i).getAsFloat();
                if (!Float.isFinite(v[i])) throw new IllegalArgumentException("Non-finite swing");
            }
            Vec3f axis = new Vec3f(v[0], v[1], v[2]);
            if (Math.abs(axis.lengthSqr() - 1) > 0.001f) throw new IllegalArgumentException("Expected unit axis");
            swings[joint.getId()] = new Swing(axis, v[3], v[4], v[5]);
        }
    }

    private static void checkBind(Joint joint) {
        OpenMatrix4f m = joint.getLocalTransform();
        float det = m.determinant();
        if (!Float.isFinite(det) || Math.abs(det) < 1e-7f || !Float.isFinite(m.m30 + m.m31 + m.m32)) {
            throw new IllegalArgumentException("Invalid bind matrix: " + joint.getName());
        }
    }

    int jointCount() {
        return order.length;
    }

    private void bind(Armature source) {
        boundSource = null;
        for (int id : order) {
            if (sourceIds[id] < 0) continue;
            Joint joint = source.searchJointById(sourceIds[id]);
            int parent = parents[id];
            if (parent < 0 ? joint != source.rootJoint : sourceIds[parent] < 0 ||
                    !source.searchJointById(sourceIds[parent]).getSubJoints().contains(joint)) {
                throw new IllegalArgumentException("Incompatible parent for " + joint.getName());
            }
            checkBind(joint);
            OpenMatrix4f.invert(joint.getLocalTransform(), inverse);
            OpenMatrix4f bind = target.searchJointById(id).getLocalTransform();
            OpenMatrix4f.mul(bind, inverse, corrections[id]);
            assert OpenMatrix4f.mul(corrections[id], joint.getLocalTransform(), null)
                    .toTranslationVector().distance(bind.toTranslationVector()) < 1e-4f : joint.getName();
        }
        boundSource = source;
    }

    Armature apply(Armature source, OpenMatrix4f[] pose, LivingEntity entity, float partial) {
        float seconds = (entity.tickCount + partial) / 20f;
        float idle = layers.idleWeight(entity, partial);
        if (boundSource != source) bind(source);
        OpenMatrix4f[] out = target.getPoseMatrices();
        for (int id : order) {
            int parent = parents[id];
            int src = sourceIds[id];
            OpenMatrix4f local = out[id];
            if (src < 0) {
                local.load(target.searchJointById(id).getLocalTransform());
                Swing swing = swings[id];
                if (swing != null) {
                    float angle = swing.degrees() * (float)Math.sin(seconds * swing.speed() + swing.phase());
                    local.rotateDeg(angle, swing.axis());
                }
            } else if (parent < 0) {
                OpenMatrix4f.mul(corrections[id], pose[src], local);
            } else {
                // Tlocal = Tbind * inverse(Sbind) * inverse(Sparent) * Sposed.
                OpenMatrix4f sourceParent = pose[sourceIds[parent]];
                if (Math.abs(sourceParent.determinant()) < 1e-7f) {
                    local.load(target.searchJointById(id).getLocalTransform());
                } else {
                    OpenMatrix4f.invert(sourceParent, inverse);
                    OpenMatrix4f.mul(inverse, pose[src], local).mulFront(corrections[id]);
                }
            }
            layers.apply(id, local, seconds, idle);
            if (translationOnly[id]) {
                // Keep the root bind axes and inherit only its displacement, never a roll or squash.
                attachmentParent.load(target.rootJoint.getLocalTransform());
                attachmentParent.m30 = out[parent].m30;
                attachmentParent.m31 = out[parent].m31;
                attachmentParent.m32 = out[parent].m32;
                local.mulFront(attachmentParent);
            } else if (parent >= 0) local.mulFront(out[parent]);
        }
        return target;
    }
}
