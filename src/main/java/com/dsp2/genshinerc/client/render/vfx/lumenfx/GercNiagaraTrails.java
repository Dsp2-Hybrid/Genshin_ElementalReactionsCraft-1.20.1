package com.dsp2.genshinerc.client.render.vfx.lumenfx;

import com.dsp2.genshinerc.client.render.vfx.lumenfx.post.GercShaderpackDetection;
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
        private long vesperRevision = -1;
        private boolean vesperPack;
        private List<GercBladePath.Point> curveKeys = List.of();
        private final GercNiagaraLights bladeLight;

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
            // The orbit's textures are masks, not a light palette. Retain the single cool blade light.
            bladeLight = profile.trail() == GercNiagaraRegistry.VESPER_ORBIT
                    ? new GercNiagaraLights(GercNiagaraRegistry.VESPER.light()) : null;
        }

        private void accept(
                List<Vec3> startPositions,
                List<Vec3> endPositions,
                int interval,
                float correction
        ) {
            starts = startPositions.toArray(Vec3[]::new);
            ends = endPositions.toArray(Vec3[]::new);

            var keys = new ArrayList<GercBladePath.Point>(starts.length);
            for (int i=0; i<starts.length; i++) {
                keys.add(new GercBladePath.Point(starts[i],ends[i].subtract(starts[i]),0));
            }
            curveKeys = keys;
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

            if (left != right && !GercBladePath.continuous(starts[left], ends[left], starts[right], ends[right])) {
                // A collapsed startup key is not the end of an attack. Reject a real jump instead.
                if (starts[left].distanceToSqr(ends[left]) < 1.e-8
                        || starts[right].distanceToSqr(ends[right]) < 1.e-8) return;
                stop();
                return;
            }
            var sample = left==right ? curveKeys.get(left) : GercBladePath.sample(curveKeys,left,fraction);
            Vec3 base=sample.root();
            Vec3 tip=sample.at(1.);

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
            boolean vesper = profile.trail() == GercNiagaraRegistry.VESPER_ORBIT;
            if (vesper || profile.trail() == GercNiagaraRegistry.ASTRAL_NATIVE) {
                if (vesper) {
                    boolean pack = GercShaderpackDetection.last().shaderpack();
                    if (vesperRevision != GercVesperMaterial.revision() || pack != vesperPack) configureVesper(pack);
                }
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
                if (vesper) {
                    // The accents system has GPU sparks/dust/streaks and a CPU helix, no wide ribbon.
                    // Keep the orbit clear of the crest while leaving the light on the blade itself.
                    double radius=Math.min(.32,len*(.16+.037*Math.sin(phase*.69)));
                    Vec3 drift=normal.scale(radius*Math.cos(phase)).add(tangent.scale(radius*.55*Math.sin(phase)));
                    instance.setPosition(adjustedBase.lerp(adjustedTip,.80+.115*Math.sin(phase*.83)).add(drift));
                    bladeLight.update(adjustedBase.lerp(adjustedTip,.62));
                    return;
                }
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

        private void configureVesper(boolean pack) {
            GercSlashTrails.configureVesperPost(pack);
            for (var layer : GercVesperMaterial.ACCENT_LAYERS) {
                var settings = GercVesperMaterial.get(layer);
                float gain = settings.gain(pack);
                instance.setRendererVector(layer.variable, gain, gain==0f ? 0f : settings.opacity(), settings.speed(), 1f);
            }
            vesperPack = pack;
            vesperRevision = GercVesperMaterial.revision();
        }

        private void stop() {
            if (bladeLight != null) bladeLight.close();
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
                // Register ownership before any secondary spawn or parameter binding may fail.
                // The catch path then releases both handles through finish(particle).
                TRACKS.put(particle, track);
                if (profile.trail() == GercNiagaraRegistry.ASTRAL_NATIVE) {
                    boolean pack = GercShaderpackDetection.inspect().shaderpack();
                    GercSlashTrails.configureAstralPost(pack);
                    if (GercSlashTrails.ready(GercNiagaraRegistry.ASTRAL_ACCENTS)) {
                        track.stars = GercNiagaraRuntime.spawn(GercNiagaraRegistry.ASTRAL_ACCENTS,
                                level,origin,GercNiagaraRuntime.Channel.COMBAT);
                    }
                    instance.setMaterialParameters(pack ? 1.15f : .91f,0f,0f,track.stars==null ? -80f : -81f);
                }

                if (profile.trail() == GercNiagaraRegistry.VESPER_ORBIT) {
                    track.configureVesper(GercShaderpackDetection.inspect().shaderpack());
                }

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

                // Sampling intervals > 1 tick must not traverse the entire curve then freeze.
                float progress = Math.min(1f, (Math.max(0L, elapsed-1L)+partialTick)/track.updateInterval);

                track.apply(progress);
            } catch (RuntimeException | LinkageError error) {
                failedTrails++;

                if (track.bladeLight != null) track.bladeLight.close();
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

    static void clearVesperOrbit() {
        for (var track : new ArrayList<>(TRACKS.values())) {
            if (track.profile.trail()==GercNiagaraRegistry.VESPER_ORBIT) finish(track.key);
        }
    }

    static int activeVesper() {
        int result = 0;
        for (var track : TRACKS.values()) {
            if (track.profile.trail() == GercNiagaraRegistry.VESPER_ORBIT && track.instance.alive()) result++;
        }
        return result;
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
