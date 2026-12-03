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

import java.util.ArrayDeque;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;

public final class AaapEmitterLights {
    private static final Map<ParticleEmitter, State> ACTIVE = new IdentityHashMap<>();
    private static final Map<EffectDefinition, Definition> DEFINITIONS = new WeakHashMap<>();
    private static final Set<ResourceLocation> SWINGS = new HashSet<>();
    private static ClientLevel world;
    private static long lastScan = Long.MIN_VALUE;

    private record Definition(ResourceLocation id, float frames) {}
    private record Anchor(Vec3 position, double time) {}

    private static final class State {
        final double born;
        Vec3 position;
        double positionTime;
        ResourceLocation explicit;
        ResourceLocation requested;
        ResourceLocation nativeId;
        float size = 1f;
        float frames;
        float term;
        float hitTerm;
        float hitFade;
        float alpha = 1f;
        boolean nativeClock;
        boolean named;
        boolean follow;
        boolean hit;
        boolean hasAlpha;
        final ArrayDeque<Anchor> path = new ArrayDeque<>(2);

        State(double born) {
            this.born = born;
        }
    }

    private AaapEmitterLights() {}

    public static synchronized void markSwingEffect(ResourceLocation id) {
        if (id != null) SWINGS.add(id);
    }

    static synchronized boolean track(ParticleEmitter emitter) {
        return state(emitter) != null;
    }

    public static synchronized void bindCreated(ParticleEmitter emitter, EffectDefinition definition, boolean named) {
        State state = state(emitter);
        if (state == null || definition == null) return;
        Definition info = DEFINITIONS.computeIfAbsent(definition, AaapEmitterLights::inspect);
        if (info.id() != null) state.nativeId = info.id();
        if (info.frames() > 0f) state.term = info.frames();
        state.named |= named;
    }

    public static synchronized void bindRouted(ParticleEmitter emitter, EffectDefinition definition, ClientLevel level) {
        if (level == null || level != Minecraft.getInstance().level || definition == null) return;
        State state = state(emitter);
        if (state == null) return;
        Definition info = DEFINITIONS.computeIfAbsent(definition, AaapEmitterLights::inspect);
        if (info.id() != null) state.requested = info.id();
        if (state.term <= 0f) state.term = info.frames();
    }

    public static synchronized void bindSwing(ParticleEmitter emitter, EffectDefinition definition, ResourceLocation id) {
        markSwingEffect(id);
        bindCreated(emitter, definition, false);
        State state = state(emitter);
        if (state == null) return;
        state.follow = true;
        state.explicit = id;
    }

    public static synchronized void bindHit(ParticleEmitter emitter, EffectDefinition definition, ResourceLocation id,
                                            float durationSeconds, float fadeSeconds) {
        bindCreated(emitter, definition, false);
        State state = state(emitter);
        if (state == null) return;
        state.hit = true;
        state.explicit = id;
        state.hitTerm = Float.isFinite(durationSeconds) && durationSeconds > 0f
                ? Mth.clamp(durationSeconds * 60f, 2f, 180f) : 0f;
        state.hitFade = Float.isFinite(fadeSeconds) && fadeSeconds > 0f
                ? Mth.clamp(fadeSeconds * 60f, 1f, 36f) : 0f;
    }

    public static synchronized void position(ParticleEmitter emitter, double x, double y, double z) {
        if (!Double.isFinite(x) || !Double.isFinite(y) || !Double.isFinite(z)) return;
        State state = state(emitter);
        if (state == null) return;
        Vec3 at = new Vec3(x, y, z);
        double now = now(world, Minecraft.getInstance().getFrameTime());
        if (state.follow && state.position != null) {
            double movement = state.position.distanceToSqr(at);
            if (movement > 4.0) {
                state.path.clear();
            } else if (movement >= 0.0324 && now - state.positionTime <= 1.3) {
                if (state.path.size() == 2) state.path.removeFirst();
                state.path.addLast(new Anchor(state.position, state.positionTime));
            }
        }
        state.position = at;
        state.positionTime = now;
    }

    public static synchronized void size(ParticleEmitter emitter, float x, float y, float z) {
        if (!Float.isFinite(x) || !Float.isFinite(y) || !Float.isFinite(z)) return;
        State state = state(emitter);
        if (state != null) state.size = Mth.clamp((float) Math.cbrt(Math.abs((double) x * y * z)), 0f, 8f);
    }

    public static synchronized void advance(ParticleEmitter emitter, float frames) {
        State state = ACTIVE.get(emitter);
        if (state == null || !Float.isFinite(frames) || frames <= 0f || Minecraft.getInstance().isPaused()) return;
        state.nativeClock = true;
        state.frames += frames * speed(emitter);
    }

    public static synchronized void stop(ParticleEmitter emitter) {
        ACTIVE.remove(emitter);
        AaapLightRegistry.remove(emitter);
    }

    public static synchronized void clear() {
        for (ParticleEmitter emitter : ACTIVE.keySet()) AaapLightRegistry.remove(emitter);
        ACTIVE.clear();
        DEFINITIONS.clear();
        world = null;
        lastScan = Long.MIN_VALUE;
    }

    private static State state(ParticleEmitter emitter) {
        if (emitter == null || emitter.type != ParticleEmitter.Type.WORLD
                || emitter == ParticleEmitter.dummy(emitter.type)) return null;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return null;
        useLevel(mc.level);
        return ACTIVE.computeIfAbsent(emitter, unused -> new State(now(mc.level, mc.getFrameTime())));
    }

    private static void useLevel(ClientLevel level) {
        if (world == level) return;
        clear();
        world = level;
    }

    private static double now(ClientLevel level, float partial) {
        return level.getGameTime() + Mth.clamp(partial, 0f, 1f);
    }

    private static float speed(ParticleEmitter emitter) {
        float speed = emitter.getSpeed();
        return Float.isFinite(speed) && speed >= 0f ? speed : 1f;
    }

    private static Definition inspect(EffectDefinition definition) {
        ResourceLocation id = null;
        float frames = 0f;
        try {
            Object value = definition.getClass().getMethod("getId").invoke(definition);
            if (value instanceof ResourceLocation key) id = key;
        } catch (ReflectiveOperationException | RuntimeException | LinkageError ignored) {
        }
        try {
            Object effect = definition.getClass().getMethod("getEffect").invoke(definition);
            if (effect != null) {
                Object term;
                try {
                    term = effect.getClass().getMethod("maxTerm").invoke(effect);
                } catch (NoSuchMethodException unavailable) {
                    Object impl = effect.getClass().getMethod("getImpl").invoke(effect);
                    term = impl == null ? null : impl.getClass().getMethod("GetTermMax").invoke(impl);
                }
                if (term instanceof Number number) {
                    float value = number.floatValue();
                    if (Float.isFinite(value) && value >= 1f && value <= 18000f) frames = value;
                }
            }
        } catch (ReflectiveOperationException | RuntimeException | LinkageError ignored) {
        }
        return new Definition(id, frames);
    }

    private static void discover(long tick) {
        if (lastScan == tick || ACTIVE.values().stream().noneMatch(state -> state.nativeId == null)) return;
        lastScan = tick;
        EffectRegistry.entries().forEach(entry -> entry.getValue().lazyGet().ifPresent(definition -> {
            Definition info = DEFINITIONS.computeIfAbsent(definition, AaapEmitterLights::inspect);
            definition.emitters(ParticleEmitter.Type.WORLD).forEach(emitter -> {
                State state = ACTIVE.get(emitter);
                if (state == null || state.nativeId != null) return;
                state.nativeId = entry.getKey();
                if (state.term <= 0f) state.term = info.frames();
            });
        }));
    }

    private static boolean authoredColor(ResourceLocation id) {
        return id != null && (AaapTransientLights.spec(id) != null
                || AaapLightExtraBoost.color("aaa." + id, -1) >= 0 || AaapTransientLights.isHydro(id));
    }

    private static ResourceLocation colorId(State state) {
        if (authoredColor(state.explicit)) return state.explicit;
        if (authoredColor(state.requested)) return state.requested;
        if (authoredColor(state.nativeId)) return state.nativeId;
        if (state.explicit != null) return state.explicit;
        return state.requested != null ? state.requested : state.nativeId;
    }

    private static boolean trailId(ResourceLocation id) {
        return id != null && (SWINGS.contains(id) || AaapTransientLights.isTrailEffect(id));
    }

    private static boolean trail(State state) {
        return state.follow || trailId(state.explicit) || trailId(state.requested) || trailId(state.nativeId);
    }

    private static boolean hitId(ResourceLocation id) {
        if (id == null) return false;
        String path = id.getPath();
        return path.startsWith("hit_") || path.endsWith("_hit") || path.contains("/hit_")
                || path.contains("/hit/") || path.startsWith("impact_") || path.endsWith("_impact");
    }

    private static boolean hit(State state, boolean trail) {
        return state.hit || !trail && (hitId(state.explicit) || hitId(state.requested) || hitId(state.nativeId));
    }

    static synchronized boolean ownsNearby(ResourceLocation id, Vec3 point) {
        if (id == null) return false;
        for (var entry : ACTIVE.entrySet()) {
            State state = entry.getValue();
            if (state.position == null || state.position.distanceToSqr(point) > 0.64) continue;
            if (!(id.equals(state.explicit) || id.equals(state.requested) || id.equals(state.nativeId))) continue;
            if (entry.getKey().exists()) return true;
        }
        return false;
    }

    static synchronized void collect(ClientLevel level, Vec3 camera, float partial,
                                     List<AaapLightRegistry.Light> lights) {
        useLevel(level);
        discover(level.getGameTime());
        double now = now(level, partial);

        for (var iterator = ACTIVE.entrySet().iterator(); iterator.hasNext();) {
            var entry = iterator.next();
            ParticleEmitter emitter = entry.getKey();
            State state = entry.getValue();
            if (!emitter.exists()) {
                AaapLightRegistry.remove(emitter);
                iterator.remove();
                continue;
            }

            while (!state.path.isEmpty() && now - state.path.peekFirst().time() >= 1.30) {
                state.path.removeFirst();
            }
            if (!emitter.isVisible()) {
                state.path.clear();
                continue;
            }

            if (ElementEmitterAlpha.has(emitter)) {
                state.hasAlpha = true;
                float alpha = ElementEmitterAlpha.get(emitter);
                if (Float.isFinite(alpha)) state.alpha = Mth.clamp(alpha, 0f, 1f);
            }

            AaapLightRegistry.Light specified = AaapLightRegistry.get(emitter);
            Vec3 at = state.position;
            if (at == null && specified != null) at = new Vec3(specified.x(), specified.y(), specified.z());
            if (at == null || at.distanceToSqr(camera) > 96 * 96 || state.size <= 0f) continue;

            boolean trail = trail(state);
            boolean hit = hit(state, trail);
            float fade = state.alpha * lifespan(emitter, state, now, trail, hit);
            if (!(fade > 0.0001f)) continue;

            var light = sample(state, at, specified, trail, hit, fade);
            if (light == null) continue;
            lights.add(light);

            if (!state.follow || hit) continue;
            for (Anchor anchor : state.path) {
                if (anchor.position().distanceToSqr(at) < 0.09) continue;
                float amount = smooth(1f - (float) Math.max(0.0, now - anchor.time()) / 1.30f);
                Vec3 point = anchor.position();
                if (amount > 0.001f) {
                    lights.add(new AaapLightRegistry.Light(point.x, point.y, point.z,
                            light.radius() * 0.78f, 0f, light.r(), light.g(), light.b(),
                            light.intensity() * 0.16f * amount));
                }
            }
        }
    }

    private static float lifespan(ParticleEmitter emitter, State state, double now, boolean trail, boolean hit) {
        if (state.hasAlpha || state.follow && !hit) return 1f;
        float term = state.term;
        if (hit && state.hitTerm > 0f) term = term > 0f ? Math.min(term, state.hitTerm) : state.hitTerm;
        if (term <= 0f && hit) term = 21f;
        if (term <= 0f && trail && !state.named) term = 14f;
        if (term <= 0f) return 1f;

        float age = state.nativeClock ? state.frames : (float) Math.max(0.0, now - state.born) * 3f * speed(emitter);
        float requested = state.hitFade > 0f ? state.hitFade : hit ? 9f : trail ? 7f : 17f;
        float window = Math.max(0.75f, Math.min(requested, term * (hit || trail ? 0.65f : 0.25f)));
        return smooth((term - age) / window);
    }

    private static AaapLightRegistry.Light sample(State state, Vec3 position, AaapLightRegistry.Light specified,
                                                   boolean trail, boolean hit, float fade) {
        ResourceLocation id = colorId(state);
        var spec = AaapTransientLights.color(id, trail && !hit);
        if (specified != null) {
            boolean useSpec = authoredColor(id);
            return new AaapLightRegistry.Light(position.x, position.y, position.z, specified.radius(),
                    specified.innerRadius(), useSpec ? spec.r() : specified.r(), useSpec ? spec.g() : specified.g(),
                    useSpec ? spec.b() : specified.b(), specified.intensity() * fade);
        }

        String key = hit ? "aaa.instant" : trail ? "aaa.trail" : "aaa.emitter";
        var tuning = AaapLightExtraBoost.scale(key);
        if (id != null) tuning = AaapLightExtraBoost.scale("aaa." + id, tuning);
        if (AaapTransientLights.isHydro(id)) {
            var hydro = AaapLightExtraBoost.scale("ambient.hydro");
            tuning = new AaapLightExtraBoost.Scale(tuning.intensity() * hydro.intensity(), tuning.radius() * hydro.radius());
        }

        float intensity = spec.intensity() * (hit ? 1.13f : trail ? 0.84f : 0.80f)
                * (float) Math.sqrt(state.size) * fade * tuning.intensity()
                * AaapLightExtraBoost.worldIntensity() * AaapLightExtraBoost.getIntensityMultiplier(trail && !hit);
        float radius = spec.radiusPerSize() * (hit ? 1f : trail ? 1.09f : 0.98f)
                * (float) Math.pow(state.size, 0.68) * tuning.radius()
                * AaapLightExtraBoost.worldRadius() * AaapLightExtraBoost.getRadiusMultiplier(trail && !hit);
        if (!(intensity > 0f) || !(radius > 0f)) return null;
        return new AaapLightRegistry.Light(position.x, position.y, position.z, radius, 0f,
                spec.r(), spec.g(), spec.b(), intensity);
    }

    private static float smooth(float value) {
        float t = Mth.clamp(value, 0f, 1f);
        return t * t * (3f - 2f * t);
    }
}
