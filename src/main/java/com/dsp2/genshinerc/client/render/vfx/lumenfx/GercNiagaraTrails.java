package com.dsp2.genshinerc.client.render.vfx.lumenfx;

import com.mojang.logging.LogUtils;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import org.slf4j.Logger;
import yesman.epicfight.api.client.animation.property.TrailInfo;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

public final class GercNiagaraTrails {

    private static final Logger LOGGER = LogUtils.getLogger();

    private static final Map<Object, Track> TRACKS =
            new IdentityHashMap<>();

    private static final int MAX_TRACKS = 32;

    private static final double MAX_DISTANCE_SQR =
            48.0D * 48.0D;

    private static final double MAX_SEGMENT_LENGTH_SQR =
            16.0D * 16.0D;

    private static final double MAX_OWNER_DISTANCE_SQR =
            24.0D * 24.0D;

    private static long clock;
    private static long receivedCurves;
    private static long createdTrails;
    private static long rejectedCurves;
    private static long failedTrails;

    private static long lastErrorTick = -1000L;

    private static String lastParticle = "NONE";

    private GercNiagaraTrails() {
    }

    private static final class Track {

        private final Object key;
        private final LivingEntity owner;
        private final InteractionHand hand;
        private final GercNiagaraRegistry.WeaponProfile profile;
        private final GercNiagaraRuntime.Instance instance;
        private GercNiagaraRuntime.Instance stars;
        private Vec3 orbitNormal;
        private double phase;
        private Vec3 lastTip;

        private Vec3[] starts = new Vec3[0];
        private Vec3[] ends = new Vec3[0];

        private long lastSampleTick;
        private int updateInterval;
        private double firstCorrection;

        private Track(
                Object key,
                LivingEntity owner,
                InteractionHand hand,
                GercNiagaraRegistry.WeaponProfile profile,
                GercNiagaraRuntime.Instance instance
        ) {
            this.key = key;
            this.owner = owner;
            this.hand = hand;
            this.profile = profile;
            this.instance = instance;
        }

        private void accept(
                List<Vec3> startPositions,
                List<Vec3> endPositions,
                int interval,
                float correction
        ) {
            starts = startPositions.toArray(Vec3[]::new);
            ends = endPositions.toArray(Vec3[]::new);

            lastSampleTick = clock;
            updateInterval = Math.max(1, interval);

            firstCorrection = Mth.clamp(
                    correction,
                    0.0F,
                    Math.max(0, starts.length - 1)
            );

            apply(0.0F);
        }

        private void apply(float partialTick) {
            if (starts.length == 0 || starts.length != ends.length) {
                return;
            }

            double progress = Mth.clamp(
                    partialTick,
                    0.0F,
                    1.0F
            );

            double maxIndex = starts.length - 1.0D;

            double index = firstCorrection
                    + (maxIndex - firstCorrection) * progress;

            int left = Math.min(
                    starts.length - 1,
                    (int) Math.floor(index)
            );

            int right = Math.min(
                    starts.length - 1,
                    left + 1
            );

            double fraction = index - left;

            Vec3 base = starts[left].lerp(
                    starts[right],
                    fraction
            );

            Vec3 tip = ends[left].lerp(
                    ends[right],
                    fraction
            );

            Vec3 adjustedBase = base.lerp(
                    tip,
                    profile.baseFraction()
            );

            Vec3 adjustedTip = base.lerp(
                    tip,
                    profile.tipFraction()
            );

            if (profile.trail() == GercNiagaraRegistry.ASTRAL_ACCENTS) {
                instance.setPosition(adjustedBase.lerp(adjustedTip, .81D));
                return;
            }
            if (profile.trail() == GercNiagaraRegistry.ASTRAL_NATIVE) {
                Vec3 blade=adjustedTip.subtract(adjustedBase);
                double len=blade.length();
                if (len < .001) return;
                Vec3 axis=blade.scale(1.0/len);
                Vec3 velocity=lastTip==null ? ends[right].subtract(ends[left]) : adjustedTip.subtract(lastTip);
                Vec3 candidate=axis.cross(velocity);
                if (candidate.lengthSqr()>.000001) {
                    candidate=candidate.normalize();
                    if (orbitNormal!=null && candidate.dot(orbitNormal)<0) candidate=candidate.scale(-1);
                    orbitNormal=orbitNormal==null ? candidate : orbitNormal.lerp(candidate,.4).normalize();
                }
                if (orbitNormal==null) orbitNormal=axis.cross(Math.abs(axis.y)<.9 ? new Vec3(0,1,0) : new Vec3(1,0,0)).normalize();
                Vec3 tangent=axis.cross(orbitNormal).normalize();
                Vec3 normal=tangent.cross(axis).normalize();
                if (lastTip!=null) phase+=Math.min(.85,velocity.length()/len*3.1);
                lastTip=adjustedTip;
                double radius=Math.min(.28,len*.135);
                Vec3 drift=normal.scale(radius*Math.cos(phase)).add(tangent.scale(radius*.68*Math.sin(phase)));
                if (stars != null && stars.alive()) {
                    stars.setPosition(adjustedBase.lerp(adjustedTip,.82+.105*Math.sin(phase)).add(drift));
                }
                instance.setBladeSegment(adjustedBase,adjustedTip);
                return;
            }
            instance.setBladeSegment(
                    adjustedBase,
                    adjustedTip
            );
        }

        private boolean valid() {
            Minecraft minecraft = Minecraft.getInstance();

            if (!instance.alive()) {
                return false;
            }

            if (minecraft.level != instance.level()
                    || minecraft.player == null) {
                return false;
            }

            if (owner.isRemoved()
                    || !owner.isAlive()
                    || owner.level() != minecraft.level) {
                return false;
            }

            if (owner.distanceToSqr(minecraft.player) > MAX_DISTANCE_SQR) {
                return false;
            }

            if (GercNiagaraRegistry.trailMode()
                    == GercNiagaraRegistry.TrailMode.OFF) {
                return false;
            }

            return clock - lastSampleTick <= updateInterval + 1L;
        }

        private void stop() {
            if (stars != null) stars.stop(GercNiagaraRuntime.EndReason.ATTACK_FINISHED);
            instance.stop(
                    GercNiagaraRuntime.EndReason.ATTACK_FINISHED
            );
        }
    }

    public static void acceptCurve(
            Object particle,
            LivingEntity owner,
            TrailInfo trailInfo,
            List<Vec3> starts,
            List<Vec3> ends,
            float startCorrection,
            boolean firstCurve
    ) {
        if (GercNiagaraRegistry.trailMode()
                == GercNiagaraRegistry.TrailMode.OFF) {
            return;
        }

        if (particle == null
                || owner == null
                || trailInfo == null
                || starts == null
                || ends == null
                || starts.isEmpty()
                || starts.size() != ends.size()) {
            return;
        }

        Minecraft minecraft = Minecraft.getInstance();

        if (minecraft.level == null
                || minecraft.player == null
                || minecraft.level != owner.level()
                || minecraft.isPaused()) {
            return;
        }

        if (!owner.isAlive()
                || owner.isRemoved()
                || owner.distanceToSqr(minecraft.player) > MAX_DISTANCE_SQR) {
            return;
        }

        receivedCurves++;
        lastParticle = particle.getClass().getName();

        int count = starts.size();

        boolean valid = count <= 512;

        if (valid) {
            for (int i = 0; i < count; i++) {
                Vec3 start = starts.get(i);
                Vec3 end = ends.get(i);

                if (!finite(start)
                        || !finite(end)
                        || start.distanceToSqr(end) > MAX_SEGMENT_LENGTH_SQR
                        || start.distanceToSqr(owner.position()) > MAX_OWNER_DISTANCE_SQR
                        || end.distanceToSqr(owner.position()) > MAX_OWNER_DISTANCE_SQR) {
                    valid = false;
                    break;
                }
            }
        }

        if (!valid) {
            rejectedCurves++;
            finish(particle);
            return;
        }

        InteractionHand hand = trailInfo.hand();

        if (hand == null) {
            hand = InteractionHand.MAIN_HAND;
        }

        ItemStack stack = owner.getItemInHand(hand);

        GercNiagaraRegistry.WeaponProfile profile =
                GercNiagaraRegistry.resolveWeapon(stack);

        if (profile == null) {
            finish(particle);
            return;
        }

        Track track = TRACKS.get(particle);

        if (track != null
                && (!track.instance.alive()
                || (firstCurve && GercSweptMesh.mode() == GercSweptMesh.Mode.SHEET)
                || track.owner != owner
                || track.hand != hand
                || !track.profile.equals(profile))) {
            finish(particle);
            track = null;
        }

        try {
            if (track == null) {
                if (TRACKS.size() >= MAX_TRACKS) {
                    rejectedCurves++;
                    return;
                }

                ClientLevel level = minecraft.level;

                int initialIndex = firstCurve
                        ? Mth.clamp(
                                (int) startCorrection,
                                0,
                                count - 1
                        )
                        : 0;

                Vec3 origin = starts.get(initialIndex).lerp(
                        ends.get(initialIndex),
                        0.5D
                );

                GercNiagaraRuntime.Instance instance =
                        GercNiagaraRuntime.spawn(
                                profile.trail(),
                                level,
                                origin,
                                GercNiagaraRuntime.Channel.COMBAT
                        );

                if (instance == null) {
                    rejectedCurves++;
                    return;
                }

                track = new Track(
                        particle,
                        owner,
                        hand,
                        profile,
                        instance
                );
                if (profile.trail() == GercNiagaraRegistry.ASTRAL_NATIVE) {
                    boolean pack = com.dsp2.genshinerc.client.render.vfx.lumenfx.post.GercShaderpackDetection.inspect().shaderpack();
                    GercSlashTrails.configureAstralPost(pack);
                    if (GercSlashTrails.ready(GercNiagaraRegistry.ASTRAL_ACCENTS)) {
                        track.stars = GercNiagaraRuntime.spawn(GercNiagaraRegistry.ASTRAL_ACCENTS,
                                level,origin,GercNiagaraRuntime.Channel.COMBAT);
                    }
                    instance.setMaterialParameters(pack ? 1.15f : .91f,0f,0f,track.stars==null ? -80f : -81f);
                }

                TRACKS.put(particle, track);

                createdTrails++;
            }

            track.accept(
                    starts,
                    ends,
                    trailInfo.updateInterval(),
                    firstCurve ? startCorrection : 0.0F
            );
        } catch (RuntimeException | LinkageError error) {
            failedTrails++;

            finish(particle);

            reportFailure(error);
        }
    }

    public static void render(float partialTick) {
        if (TRACKS.isEmpty()) {
            return;
        }

        Minecraft minecraft = Minecraft.getInstance();

        if (minecraft.isPaused() || minecraft.level == null) {
            return;
        }

        for (Track track : TRACKS.values()) {
            if (!track.instance.alive()) {
                continue;
            }

            try {
                long elapsed = clock - track.lastSampleTick;

                float progress = elapsed <= 1L
                        ? partialTick
                        : 1.0F;

                track.apply(progress);
            } catch (RuntimeException | LinkageError error) {
                failedTrails++;

                if (track.stars != null) track.stars.stop(GercNiagaraRuntime.EndReason.UPDATE_FAILED);
                track.instance.stop(
                        GercNiagaraRuntime.EndReason.UPDATE_FAILED
                );

                reportFailure(error);
            }
        }
    }

    public static void tick() {
        if (Minecraft.getInstance().isPaused()) {
            return;
        }

        clock++;

        if (TRACKS.isEmpty()) {
            return;
        }

        for (Track track : new ArrayList<>(TRACKS.values())) {
            if (!track.valid()) {
                finish(track.key);
            }
        }
    }

    public static void finish(Object particle) {
        Track track = TRACKS.remove(particle);

        if (track != null) {
            track.stop();
        }
    }

    public static void clear() {
        for (Track track : new ArrayList<>(TRACKS.values())) {
            track.stop();
        }

        TRACKS.clear();
    }

    public static int activeCount() {
        return TRACKS.size();
    }

    public static String statistics() {
        return "tracks=" + TRACKS.size()
                + " curves=" + receivedCurves
                + " spawned=" + createdTrails
                + " rejected=" + rejectedCurves
                + " failures=" + failedTrails;
    }

    public static String lastParticle() {
        return lastParticle;
    }

    private static void reportFailure(Throwable error) {
        if (clock - lastErrorTick < 100L) {
            return;
        }

        lastErrorTick = clock;

        LOGGER.error(
                "[GERC-Niagara] Epic Fight trail integration failed",
                error
        );
    }

    private static boolean finite(Vec3 value) {
        return value != null
                && Double.isFinite(value.x)
                && Double.isFinite(value.y)
                && Double.isFinite(value.z);
    }
}