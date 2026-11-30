package com.dsp2.genshinerc.client.render.vfx.feature.light;

import mod.chloeprime.aaaparticles.api.client.EffectRegistry;
import mod.chloeprime.aaaparticles.api.client.effekseer.ParticleEmitter;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

public final class AaapEmitterLights {
    private static final Map<ParticleEmitter, Vec3> POSITIONS = new WeakHashMap<>();
    private static final Map<ParticleEmitter, Track> TRACKS = new IdentityHashMap<>();
    private static ClientLevel world;
    private static long seenTick = Long.MIN_VALUE;

    private static final class Track {
        ResourceLocation id;
        Vec3 position;
        long seen;
        float alpha;
    }

    private AaapEmitterLights() {}

    public static void position(ParticleEmitter emitter, double x, double y, double z) {
        if (emitter.type == ParticleEmitter.Type.WORLD && Double.isFinite(x) && Double.isFinite(y) && Double.isFinite(z)) {
            POSITIONS.put(emitter, new Vec3(x, y, z));
        }
    }

    static void collect(ClientLevel level, Vec3 camera, float partial, List<AaapLightRegistry.Light> lights) {
        if (world != level) {
            TRACKS.clear();
            seenTick = Long.MIN_VALUE;
            world = level;
        }

        long now = level.getGameTime();
        if (seenTick != now) {
            seenTick = now;
            EffectRegistry.entries().forEach(entry -> entry.getValue().lazyGet().ifPresent(definition -> {
                ResourceLocation id = entry.getKey();
                definition.emitters(ParticleEmitter.Type.WORLD).forEach(emitter -> {
                    Vec3 position = POSITIONS.get(emitter);
                    if (position == null || !emitter.exists() || !emitter.isVisible()
                            || position.distanceToSqr(camera) > 40.0 * 40.0) return;
                    if (TRACKS.size() >= 160 && !TRACKS.containsKey(emitter)) return;
                    Track track = TRACKS.computeIfAbsent(emitter, ignored -> new Track());
                    track.id = id;
                    track.position = position;
                    track.seen = now;
                    track.alpha = com.dsp2.genshinerc.client.render.vfx.aura.elevfx.fadeout.ElementEmitterAlpha.get(emitter);
                });
            }));
            TRACKS.values().removeIf(track -> now - track.seen >= 6L);
        }

        int explicitCount = lights.size();
        for (var entry : TRACKS.entrySet()) {
            Track track = entry.getValue();
            Vec3 at = POSITIONS.getOrDefault(entry.getKey(), track.position);
            if (at.distanceToSqr(camera) > 42.0 * 42.0) continue;

            boolean covered = false;
            for (int i = 0; i < explicitCount; i++) {
                var explicit = lights.get(i);
                double dx = at.x - explicit.x(), dy = at.y - explicit.y(), dz = at.z - explicit.z();
                if (dx * dx + dy * dy + dz * dz < 0.70 && explicit.intensity() > 0.10f) {
                    covered = true;
                    break;
                }
            }
            if (covered) continue;

            boolean trail = AaapTransientLights.isTrailEffect(track.id);
            var spec = AaapTransientLights.color(track.id, trail);
            var scale = AaapLightExtraBoost.scale("aaa." + track.id, AaapLightExtraBoost.scale(trail ? "aaa.trail" : "aaa.emitter"));
            var emitter = entry.getKey();
            float fade = 1f, opacity = track.alpha;
            if (emitter.exists() && emitter.isVisible() && track.seen == now) {
                opacity = com.dsp2.genshinerc.client.render.vfx.aura.elevfx.fadeout.ElementEmitterAlpha.get(emitter);
                track.alpha = opacity;
            } else {
                float left = 1f - (now - track.seen + partial) / (trail ? 3.6f : 5.4f);
                left = Mth.clamp(left, 0f, 1f);
                fade = left * left * (3f - 2f * left);
            }
            if (!Float.isFinite(opacity)) opacity = 1f;
            float gain = fade * Mth.clamp(opacity, 0f, 1f);
            float intensity = spec.intensity() * (trail ? 0.76f : 0.70f) * gain
                    * scale.intensity() * AaapLightExtraBoost.worldIntensity();
            float radius = spec.radiusPerSize() * (trail ? 0.82f : 0.94f)
                    * scale.radius() * AaapLightExtraBoost.worldRadius();
            if (trail) {
                radius = Math.min(radius, 1.62f);
                intensity = Math.min(intensity, 0.72f * gain);
            }
            if (intensity > 0.004f) lights.add(new AaapLightRegistry.Light(at.x, at.y, at.z, radius, 0f,
                    spec.r(), spec.g(), spec.b(), intensity));
        }
    }
}
