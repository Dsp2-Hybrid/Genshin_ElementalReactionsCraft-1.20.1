package com.dsp2.genshinerc.client.render.vfx.feature.light;

import com.dsp2.genshinerc.client.render.vfx.aura.elevfx.fadeout.ElementEmitterAlpha;
import mod.chloeprime.aaaparticles.api.client.EffectRegistry;
import mod.chloeprime.aaaparticles.api.client.effekseer.ParticleEmitter;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;

public final class AaapEmitterLights {
    private static final Map<ParticleEmitter, EmitterState> EMITTERS = new WeakHashMap<>();
    private static final Set<ResourceLocation> SWING_EFFECTS = new HashSet<>();
    private static boolean discoveryNeeded;
    private static long lastDiscovery = Long.MIN_VALUE;

    private static final class EmitterState {
        Vec3 position;
        ResourceLocation id;
    }

    private AaapEmitterLights() {}

    public static void markSwingEffect(ResourceLocation id) {
        if (id != null) SWING_EFFECTS.add(id);
    }

    public static void position(ParticleEmitter emitter, double x, double y, double z) {
        if (emitter.type != ParticleEmitter.Type.WORLD
                || !Double.isFinite(x) || !Double.isFinite(y) || !Double.isFinite(z)) return;

        EmitterState state = EMITTERS.get(emitter);
        if (state == null) {
            state = new EmitterState();
            EMITTERS.put(emitter, state);
            discoveryNeeded = true;
        }
        state.position = new Vec3(x, y, z);
    }

    public static void clear() {
        EMITTERS.clear();
        discoveryNeeded = false;
        lastDiscovery = Long.MIN_VALUE;
    }

    private static void discoverEffects(long tick) {
        if (!discoveryNeeded && lastDiscovery == tick) return;
        discoveryNeeded = false;
        lastDiscovery = tick;

        if (EMITTERS.isEmpty()) return;

        EffectRegistry.entries().forEach(entry -> entry.getValue().lazyGet().ifPresent(definition ->
                definition.emitters(ParticleEmitter.Type.WORLD).forEach(emitter -> {
                    EmitterState state = EMITTERS.get(emitter);
                    if (state != null) state.id = entry.getKey();
                })));
    }

    static void collect(ClientLevel level, Vec3 camera, float partial, List<AaapLightRegistry.Light> lights) {
        discoverEffects(level.getGameTime());
        int explicitCount = lights.size();

        for (var entry : EMITTERS.entrySet()) {
            ParticleEmitter emitter = entry.getKey();
            EmitterState state = entry.getValue();
            Vec3 at = state.position;
            if (emitter == null || state.id == null || at == null
                    || at.distanceToSqr(camera) > 42.0 * 42.0
                    || !emitter.exists() || !emitter.isVisible()) continue;

            float alpha = ElementEmitterAlpha.get(emitter);
            float opacity = Float.isFinite(alpha) ? Mth.clamp(alpha, 0f, 1f) : 1f;
            if (opacity <= 0.004f) continue;

            boolean trail = SWING_EFFECTS.contains(state.id) || AaapTransientLights.isTrailEffect(state.id);
            if (!trail && coveredByExplicitLight(at, lights, explicitCount)) continue;

            var spec = AaapTransientLights.color(state.id, trail);
            var scale = AaapLightExtraBoost.scale("aaa." + state.id,
                    AaapLightExtraBoost.scale(trail ? "aaa.trail" : "aaa.emitter"));
            float intensity = spec.intensity() * (trail ? 0.76f : 0.70f)
                    * scale.intensity() * AaapLightExtraBoost.worldIntensity();
            float radius = spec.radiusPerSize() * (trail ? 0.82f : 0.94f)
                    * scale.radius() * AaapLightExtraBoost.worldRadius();

            if (trail) {
                radius = Math.min(radius, 1.62f);
                intensity = Math.min(intensity, 0.72f);
            }

            intensity *= opacity;
            if (intensity > 0.004f) {
                lights.add(new AaapLightRegistry.Light(at.x, at.y, at.z, radius, 0f,
                        spec.r(), spec.g(), spec.b(), intensity));
            }
        }
    }

    private static boolean coveredByExplicitLight(Vec3 at, List<AaapLightRegistry.Light> lights, int count) {
        for (int i = 0; i < count; i++) {
            var light = lights.get(i);
            double dx = at.x - light.x();
            double dy = at.y - light.y();
            double dz = at.z - light.z();
            if (dx * dx + dy * dy + dz * dz < 0.70 && light.intensity() > 0.10f) return true;
        }
        return false;
    }
}
