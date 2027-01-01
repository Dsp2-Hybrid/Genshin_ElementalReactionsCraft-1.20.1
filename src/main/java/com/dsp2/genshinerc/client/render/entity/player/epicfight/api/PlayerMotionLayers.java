package com.dsp2.genshinerc.client.render.entity.player.epicfight.api;

import com.google.gson.JsonArray;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import yesman.epicfight.api.model.Armature;
import yesman.epicfight.api.utils.math.OpenMatrix4f;
import yesman.epicfight.api.utils.math.Vec3f;
import yesman.epicfight.world.capabilities.EpicFightCapabilities;
import yesman.epicfight.world.capabilities.entitypatch.LivingEntityPatch;

import java.util.ArrayList;
import java.util.List;

@SuppressWarnings({"deprecation", "removal"})
/** Additive local-space tracks, evaluated after EF's own pose blending and before skinning. */
final class PlayerMotionLayers {
    private enum Channel { position, rotation, scale }
    private final List<List<Track>> tracks = new ArrayList<>();
    static final class Blend {
        float lastTick = -100, weight;
    }

    PlayerMotionLayers(Armature target, JsonArray data) {
        for (int i = 0; i < target.getJointNumber(); i++) tracks.add(new ArrayList<>());
        if (data == null) return;
        for (var element : data) {
            var row = element.getAsJsonObject();
            String name = row.get("joint").getAsString();
            if (!target.hasJoint(name)) throw new IllegalArgumentException("Unknown motion joint " + name);
            var channel = Channel.valueOf(row.get("channel").getAsString());
            var keys = row.getAsJsonArray("keys");
            if (keys.size() < 2) throw new IllegalArgumentException("Missing loop endpoints: " + name);
            float[][] frames = new float[keys.size()][4];
            for (int i = 0; i < frames.length; i++) {
                var key = keys.get(i).getAsJsonArray();
                if (key.size() != 4) throw new IllegalArgumentException("Expected time and xyz: " + name);
                for (int k = 0; k < 4; k++) {
                    float v = key.get(k).getAsFloat();
                    if (!Float.isFinite(v)) throw new IllegalArgumentException("Non-finite key: " + name);
                    if (k == 0) {
                        if (i == 0 ? v != 0 : v <= frames[i - 1][0]) {
                            throw new IllegalArgumentException("Invalid motion time: " + name);
                        }
                    } else if (switch (channel) {
                        case scale -> v <= 0 || v > 4;
                        case rotation -> Math.abs(v) > 360;
                        case position -> Math.abs(v) > 4;
                    }) throw new IllegalArgumentException("Invalid motion value: " + name);
                    frames[i][k] = v;
                }
            }
            for (int k = 1; k <= 3; k++) {
                if (Math.abs(frames[0][k] - frames[frames.length - 1][k]) > 1e-4f) {
                    throw new IllegalArgumentException("Discontinuous motion loop: " + name);
                }
            }
            tracks.get(target.searchJointByName(name).getId()).add(new Track(channel, row.get("idle").getAsBoolean(), frames));
        }
    }

    float idleWeight(LivingEntity entity, float partial, Blend blend) {
        var patch = EpicFightCapabilities.getEntityPatch(entity, LivingEntityPatch.class);
        boolean busy = !entity.onGround() || entity.isPassenger() || entity.isUsingItem() || entity.swinging
                || entity.isCrouching() || (patch != null && patch.getEntityState().inaction());
        float goal = busy ? 0 : Mth.clamp(1 - entity.walkAnimation.speed(partial) * 4, 0, 1);
        float tick = entity.tickCount + partial;
        float delta = tick - blend.lastTick;
        if (delta < -1 || delta > 10) blend.weight = goal;
        else blend.weight = Mth.approach(blend.weight, goal, Math.max(0, delta) * .25f);
        if (delta > 0 || delta < -1) blend.lastTick = tick;
        return blend.weight;
    }

    void apply(int id, OpenMatrix4f local, double seconds, float weight) {
        var jointTracks = tracks.get(id);
        for (int i = 0; i < jointTracks.size(); i++) {
            var track = jointTracks.get(i);
            track.apply(local, seconds, track.idle ? weight : 1);
        }
    }

    private record Track(Channel channel, boolean idle, float[][] frames) {
        void apply(OpenMatrix4f local, double seconds, float weight) {
            if (weight == 0) return;
            float time = (float)(seconds % frames[frames.length - 1][0]);
            int lo = 0, hi = frames.length - 1;
            while (hi - lo > 1) {
                int mid = (lo + hi) >>> 1;
                if (frames[mid][0] < time) lo = mid;
                else hi = mid;
            }
            float[] a = frames[lo], b = frames[hi];
            float t = (time - a[0]) / (b[0] - a[0]);
            t = t * t * (3 - 2 * t);
            float x = Mth.lerp(t, a[1], b[1]), y = Mth.lerp(t, a[2], b[2]), z = Mth.lerp(t, a[3], b[3]);
            switch (channel) {
                case position -> local.translate(x * weight, y * weight, z * weight);
                case rotation -> local.rotateDeg(z * weight, Vec3f.Z_AXIS).rotateDeg(y * weight, Vec3f.Y_AXIS)
                        .rotateDeg(x * weight, Vec3f.X_AXIS);
                case scale -> local.scale(Mth.lerp(weight, 1, x), Mth.lerp(weight, 1, y), Mth.lerp(weight, 1, z));
            }
        }
    }
}
