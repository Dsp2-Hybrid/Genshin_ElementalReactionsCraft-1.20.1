package com.dsp2.genshinerc.client.render.vfx.feature.light;

import com.dsp2.genshinerc.client.render.vfx.aura.elevfx.fadeout.ElementEmitterAlpha;
import mod.chloeprime.aaaparticles.api.client.EffectDefinition;
import mod.chloeprime.aaaparticles.api.client.EffectRegistry;
import mod.chloeprime.aaaparticles.api.client.effekseer.ParticleEmitter;
import net.minecraft.client.Minecraft;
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
    private static final Map<ParticleEmitter, State> ACTIVE = new WeakHashMap<>();
    private static final Map<EffectDefinition, Float> TERMS = new WeakHashMap<>();
    private static final Set<ResourceLocation> SWINGS = java.util.concurrent.ConcurrentHashMap.newKeySet();
    private static long lastScan = Long.MIN_VALUE;
    private static boolean needsScan;

    private static final List<Tail> TAILS = new java.util.ArrayList<>();
    private static final double RELEASE_TICKS = 3.2;

    private record Tail(AaapLightRegistry.Light light, double start) {}
    private static final class State {
        Vec3 position;
        ResourceLocation id;
        float size = 1f;
        float term;
        float hitFallback;
        float hitFade;
        double birth;
        float nativeFrames;
        boolean hasNativeFrames;
        boolean hit;
        int moved;
        boolean attachedSwing;
        AaapLightRegistry.Light lastLight;
    }

    private AaapEmitterLights() {}

    public static void markSwingEffect(ResourceLocation id) {
        if (id != null) SWINGS.add(id);
    }

    public static void bindSwing(ParticleEmitter emitter, EffectDefinition definition, ResourceLocation id) {
        if (id == null) return;
        markSwingEffect(id);
        State state = state(emitter);
        if (state == null) return;
        state.id = id;
        state.term = TERMS.computeIfAbsent(definition, AaapEmitterLights::authoredTerm);
        state.attachedSwing = true;
    }

    static AaapLightRegistry.Light useRegisteredColor(ParticleEmitter emitter, AaapLightRegistry.Light light) {
        State state = ACTIVE.get(emitter);
        ResourceLocation id = state == null ? null : state.id;
        if (id == null) return light;

        int rgb = AaapLightExtraBoost.color("aaa." + id, -1);
        if (rgb < 0 && AaapTransientLights.spec(id) != null) {
            var registered = AaapTransientLights.spec(id);
            rgb = AaapTransientLights.rgb(registered.r(), registered.g(), registered.b());
        }
        if (rgb < 0 && AaapTransientLights.isHydro(id)) {
            rgb = AaapLightExtraBoost.color("ambient.hydro", 0x359FFF);
        }
        if (rgb < 0) return light;
        return new AaapLightRegistry.Light(light.x(), light.y(), light.z(), light.radius(), light.innerRadius(),
                AaapTransientLights.channel(rgb, 16), AaapTransientLights.channel(rgb, 8),
                AaapTransientLights.channel(rgb, 0), light.intensity());
    }

    public static void position(ParticleEmitter emitter, double x, double y, double z) {
        if (!Double.isFinite(x) || !Double.isFinite(y) || !Double.isFinite(z)) return;
        State state = state(emitter);
        if (state == null) return;
        Vec3 next = new Vec3(x, y, z);
        if (state.position != null && state.position.distanceToSqr(next) > 0.000004 && state.moved < 3) state.moved++;
        state.position = next;
    }

    public static void size(ParticleEmitter emitter, float x, float y, float z) {
        if (!Float.isFinite(x) || !Float.isFinite(y) || !Float.isFinite(z)) return;
        State state = state(emitter);
        if (state == null) return;
        state.size = Mth.clamp((float) Math.cbrt(Math.abs((double) x * y * z)), 0f, 8f);
    }

    public static void advance(ParticleEmitter emitter, float frames) {
    }

    public static void stop(ParticleEmitter emitter) {
        State state = ACTIVE.remove(emitter);
        var level = Minecraft.getInstance().level;
        if (level != null && state != null && state.lastLight != null && !ElementEmitterAlpha.has(emitter)) {
            TAILS.add(new Tail(state.lastLight, clock(level, Minecraft.getInstance().getFrameTime())));
        }
        AaapLightRegistry.remove(emitter);
    }

    private static double clock(ClientLevel level, float partial) {
        return level.getGameTime() + Mth.clamp(partial, 0f, 1f);
    }

    public static void bindHit(ParticleEmitter emitter, EffectDefinition definition, ResourceLocation id,
                               float durationSeconds, float fadeSeconds) {
        State state = state(emitter);
        if (state == null) return;
        state.id = id;
        state.term = TERMS.computeIfAbsent(definition, AaapEmitterLights::authoredTerm);
        state.hit = true;
        state.hitFallback = Float.isFinite(durationSeconds) && durationSeconds > 0
                ? Mth.clamp(durationSeconds * 60f, 3f, 180f) : 21f;
        state.hitFade = Float.isFinite(fadeSeconds) && fadeSeconds > 0
                ? Mth.clamp(fadeSeconds * 60f, 2f, 24f) : 9f;
    }

    private static State state(ParticleEmitter emitter) {
        var mc = Minecraft.getInstance();
        if (emitter.type != ParticleEmitter.Type.WORLD || mc.level == null) return null;
        return ACTIVE.computeIfAbsent(emitter, ignored -> {
            State state = new State();
            state.birth = mc.level.getGameTime() + Mth.clamp(mc.getFrameTime(), 0f, 1f);
            needsScan = true;
            return state;
        });
    }

    public static void clear() {
        TAILS.clear();
        ACTIVE.clear();
        TERMS.clear();
        lastScan = Long.MIN_VALUE;
        needsScan = false;
    }

    private static void discover(long tick) {
        if (lastScan == tick && !needsScan) return;
        lastScan = tick;
        needsScan = false;

        if (ACTIVE.isEmpty()) return;
        EffectRegistry.entries().forEach(entry -> entry.getValue().lazyGet().ifPresent(definition ->
                definition.emitters(ParticleEmitter.Type.WORLD).forEach(emitter -> {
                    State state = ACTIVE.get(emitter);
                    if (state == null || state.id != null) return;
                    state.id = entry.getKey();
                    state.term = TERMS.computeIfAbsent(definition, AaapEmitterLights::authoredTerm);
                })));
    }

    private static float authoredTerm(EffectDefinition definition) {
        try {
            Object effect = definition.getClass().getMethod("getEffect").invoke(definition);
            if (effect == null) return 0f;
            Object max;
            try {
                max = effect.getClass().getMethod("maxTerm").invoke(effect);
            } catch (NoSuchMethodException ignored) {
                Object impl = effect.getClass().getMethod("getImpl").invoke(effect);
                if (impl == null) return 0f;
                max = impl.getClass().getMethod("GetTermMax").invoke(impl);
            }
            if (max instanceof Number number) {
                float frames = number.floatValue();
                if (frames >= 1f && frames <= 18000f) return frames;
            }
        } catch (ReflectiveOperationException | LinkageError | RuntimeException ignored) {
            return 0f;
        }
        return 0f;
    }

    static void collect(ClientLevel level, Vec3 camera, float partial, List<AaapLightRegistry.Light> lights) {
        discover(level.getGameTime());
        double now = clock(level, partial);

        for (var iterator = ACTIVE.entrySet().iterator(); iterator.hasNext();) {
            var entry = iterator.next();
            ParticleEmitter emitter = entry.getKey();
            State state = entry.getValue();
            if (!emitter.exists()) {
                if (now - state.birth <= 2.0) continue;
                if (state.lastLight != null && !ElementEmitterAlpha.has(emitter)) {
                    TAILS.add(new Tail(state.lastLight, now));
                }
                iterator.remove();
                continue;
            }

            Vec3 at = state.position;
            if (at == null || state.size <= 0f || at.distanceToSqr(camera) > 42.0 * 42.0
                    || !emitter.isVisible() || AaapLightRegistry.contains(emitter)) {
                state.lastLight = null;
                continue;
            }

            float alpha = ElementEmitterAlpha.get(emitter);
            float opacity = Float.isFinite(alpha) ? Mth.clamp(alpha, 0f, 1f) : 1f;
            if (opacity <= 0f) continue;

            boolean managedOpacity = ElementEmitterAlpha.has(emitter);
            boolean trail = !state.hit && (state.attachedSwing
                    || state.id != null && SWINGS.contains(state.id)
                    || AaapTransientLights.isTrailEffect(state.id));
            float age = state.hasNativeFrames ? state.nativeFrames : (float) Math.max(0.0, (now - state.birth) * 3.0);
            float term = state.term;
            if (state.hit && term <= 0f) term = state.hitFallback;
            if (trail && !state.attachedSwing && state.moved == 0) term = term > 0f ? Math.min(term, 15f) : 12f;
            if (trail && state.moved >= 3 && term <= 0f) term = 0f;
            if (!managedOpacity && term > 0f) {
                float tail = state.hit ? Math.min(state.hitFade, term * 0.68f)
                        : Math.min(trail ? 7f : 15f, term * 0.50f);
                opacity *= smooth((term - age) / Math.max(0.5f, tail));
            }
            if (opacity <= 0.001f) {
                state.lastLight = null;
                continue;
            }

            var spec = AaapTransientLights.color(state.id, trail);
            var tuning = AaapLightExtraBoost.scale("aaa." + state.id,
                    AaapLightExtraBoost.scale(state.hit ? "aaa.instant" : trail ? "aaa.trail" : "aaa.emitter"));
            float size = state.size;
            float strength = spec.intensity() * (state.hit ? 1.32f : trail ? 0.52f : 0.72f)
                    * (float) Math.sqrt(size) * tuning.intensity() * AaapLightExtraBoost.worldIntensity()
                    * AaapLightExtraBoost.getIntensityMultiplier(trail);
            float radius = spec.radiusPerSize() * (state.hit ? 1.05f : trail ? 0.86f : 0.94f)
                    * (float) Math.pow(size, 0.78) * tuning.radius() * AaapLightExtraBoost.worldRadius()
                    * AaapLightExtraBoost.getRadiusMultiplier(trail);
            if (trail) {
                strength = Math.min(strength, 0.52f + 0.18f * size);
                radius = Math.min(radius, 2.05f + 0.46f * size);
            }

            if (strength > 0f && radius > 0f) {
                state.lastLight = new AaapLightRegistry.Light(at.x, at.y, at.z, radius, 0f,
                        spec.r(), spec.g(), spec.b(), strength * opacity);
                lights.add(state.lastLight);
            }
        }

        for (var iterator = TAILS.iterator(); iterator.hasNext();) {
            Tail tail = iterator.next();
            double elapsed = now - tail.start();
            if (elapsed < 0.0 || elapsed >= RELEASE_TICKS) {
                iterator.remove();
                continue;
            }
            float fade = smooth(1f - (float) (elapsed / RELEASE_TICKS));
            var old = tail.light();
            lights.add(new AaapLightRegistry.Light(old.x(), old.y(), old.z(), old.radius(), old.innerRadius(),
                    old.r(), old.g(), old.b(), old.intensity() * fade));
        }
    }

    private static float smooth(float value) {
        float t = Mth.clamp(value, 0f, 1f);
        return t * t * (3f - 2f * t);
    }
}
