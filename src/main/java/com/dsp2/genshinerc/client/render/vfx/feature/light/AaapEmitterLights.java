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

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.concurrent.ConcurrentHashMap;

public final class AaapEmitterLights {
    private static final double RELEASE_TICKS = 3.2;
    private static final Map<ParticleEmitter, State> ACTIVE = new IdentityHashMap<>();
    private static final Map<EffectDefinition, Definition> DEFINITIONS = new WeakHashMap<>();
    private static final List<Tail> TAILS = new ArrayList<>();
    private static final Set<ResourceLocation> SWINGS = ConcurrentHashMap.newKeySet();
    private static ClientLevel world;
    private static long lastScan = Long.MIN_VALUE;
    private static boolean needsScan;

    private record Definition(ResourceLocation id, float term) {}
    private record Tail(AaapLightRegistry.Light light, double start) {}

    private static final class State {
        final double birth;
        Vec3 position;
        ResourceLocation nativeId;
        ResourceLocation requestedId;
        ResourceLocation explicitId;
        float size = 1f;
        float term;
        float hitFallback;
        float hitFade;
        float nativeFrames;
        double nativeClock = Double.NEGATIVE_INFINITY;
        boolean named;
        boolean hit;
        boolean attachedSwing;
        boolean sampled;
        boolean managed;
        AaapLightRegistry.Light lastLight;

        State(double birth) {
            this.birth = birth;
        }
    }

    private AaapEmitterLights() {}

    public static void markSwingEffect(ResourceLocation id) {
        if (id != null) SWINGS.add(id);
    }

    public static synchronized void bindCreated(ParticleEmitter emitter, EffectDefinition definition, boolean named) {
        State state = state(emitter);
        if (state == null) return;
        Definition known = DEFINITIONS.computeIfAbsent(definition, AaapEmitterLights::resolveDefinition);
        if (known.id() != null) state.nativeId = known.id();
        if (known.term() > 0f) state.term = known.term();
        state.named |= named;
    }

    public static synchronized void bindRouted(ParticleEmitter emitter, EffectDefinition definition, ClientLevel level) {
        if (level == null || level != Minecraft.getInstance().level) return;
        State state = state(emitter);
        if (state == null) return;

        Definition known = DEFINITIONS.computeIfAbsent(definition, AaapEmitterLights::resolveDefinition);
        if (known.id() != null) state.requestedId = known.id();
        if (state.term <= 0f) state.term = known.term();
    }

    public static synchronized void bindSwing(ParticleEmitter emitter, EffectDefinition definition, ResourceLocation id) {
        if (id == null) return;
        markSwingEffect(id);
        bindCreated(emitter, definition, false);
        State state = state(emitter);
        if (state == null) return;
        state.explicitId = id;
        state.attachedSwing = true;
    }

    public static synchronized void bindHit(ParticleEmitter emitter, EffectDefinition definition, ResourceLocation id,
                                            float durationSeconds, float fadeSeconds) {
        bindCreated(emitter, definition, false);
        State state = state(emitter);
        if (state == null) return;
        state.explicitId = id;
        state.hit = true;
        state.hitFallback = Float.isFinite(durationSeconds) && durationSeconds > 0f
                ? Mth.clamp(durationSeconds * 60f, 3f, 180f) : 21f;
        state.hitFade = Float.isFinite(fadeSeconds) && fadeSeconds > 0f
                ? Mth.clamp(fadeSeconds * 60f, 2f, 24f) : 9f;
    }

    public static synchronized void position(ParticleEmitter emitter, double x, double y, double z) {
        if (!Double.isFinite(x) || !Double.isFinite(y) || !Double.isFinite(z)) return;
        State state = state(emitter);
        if (state != null) state.position = new Vec3(x, y, z);
    }

    public static synchronized void size(ParticleEmitter emitter, float x, float y, float z) {
        if (!Float.isFinite(x) || !Float.isFinite(y) || !Float.isFinite(z)) return;
        State state = state(emitter);
        if (state != null) state.size = Mth.clamp((float) Math.cbrt(Math.abs((double) x * y * z)), 0f, 8f);
    }

    public static synchronized void advance(ParticleEmitter emitter, float frames) {
        State state = ACTIVE.get(emitter);
        if (state == null || world == null || !(frames > 0f) || !Float.isFinite(frames)
                || Minecraft.getInstance().isPaused()) return;

        float speed = emitter.getSpeed();
        if (!Float.isFinite(speed) || speed < 0f) speed = 1f;
        double now = clock(world, Minecraft.getInstance().getFrameTime());
        float wallAge = (float) Math.max(0.0, (now - state.birth) * 3.0) * speed;
        if (now - state.nativeClock > 1.5) state.nativeFrames = wallAge;
        else state.nativeFrames += frames * speed;
        state.nativeClock = now;
    }

    public static synchronized void stop(ParticleEmitter emitter) {
        State state = ACTIVE.remove(emitter);
        if (state != null && world != null && world == Minecraft.getInstance().level) {
            release(emitter, state, clock(world, Minecraft.getInstance().getFrameTime()));
        }
        AaapLightRegistry.remove(emitter);
    }

    public static synchronized void clear() {
        ACTIVE.clear();
        DEFINITIONS.clear();
        TAILS.clear();
        world = null;
        lastScan = Long.MIN_VALUE;
        needsScan = false;
    }

    private static State state(ParticleEmitter emitter) {
        if (emitter == null || emitter.type != ParticleEmitter.Type.WORLD
                || emitter == ParticleEmitter.dummy(emitter.type)) return null;
        var minecraft = Minecraft.getInstance();
        ClientLevel level = minecraft.level;
        if (level == null) return null;
        useLevel(level);
        return ACTIVE.computeIfAbsent(emitter, ignored -> {
            needsScan = true;
            return new State(clock(level, minecraft.getFrameTime()));
        });
    }

    private static void useLevel(ClientLevel level) {
        if (world == level) return;
        clear();
        world = level;
    }

    private static double clock(ClientLevel level, float partial) {
        return level.getGameTime() + Mth.clamp(partial, 0f, 1f);
    }

    private static Definition resolveDefinition(EffectDefinition definition) {
        ResourceLocation id = null;
        float term = 0f;
        try {
            Object result = definition.getClass().getMethod("getId").invoke(definition);
            if (result instanceof ResourceLocation key) id = key;
        } catch (ReflectiveOperationException | RuntimeException | LinkageError ignored) {
        }
        try {
            Object effect = definition.getClass().getMethod("getEffect").invoke(definition);
            if (effect != null) {
                Object result;
                try {
                    result = effect.getClass().getMethod("maxTerm").invoke(effect);
                } catch (NoSuchMethodException unavailable) {
                    Object nativeEffect = effect.getClass().getMethod("getImpl").invoke(effect);
                    result = nativeEffect == null ? null : nativeEffect.getClass().getMethod("GetTermMax").invoke(nativeEffect);
                }
                if (result instanceof Number number) {
                    float value = number.floatValue();
                    if (Float.isFinite(value) && value >= 1f && value <= 18000f) term = value;
                }
            }
        } catch (ReflectiveOperationException | RuntimeException | LinkageError ignored) {
        }
        return new Definition(id, term);
    }

    private static void discover(long tick) {
        if (ACTIVE.isEmpty() || lastScan == tick && !needsScan) return;
        lastScan = tick;
        needsScan = false;
        boolean unresolved = ACTIVE.values().stream().anyMatch(state -> state.nativeId == null);
        if (!unresolved) return;

        EffectRegistry.entries().forEach(entry -> entry.getValue().lazyGet().ifPresent(definition -> {
            var known = DEFINITIONS.computeIfAbsent(definition, AaapEmitterLights::resolveDefinition);
            definition.emitters(ParticleEmitter.Type.WORLD).forEach(emitter -> {
                State state = ACTIVE.get(emitter);
                if (state == null || state.nativeId != null) return;
                state.nativeId = entry.getKey();
                if (state.term <= 0f) state.term = known.term();
            });
        }));
    }

    private static boolean hasColor(ResourceLocation id) {
        return id != null && (AaapTransientLights.spec(id) != null
                || AaapLightExtraBoost.color("aaa." + id, -1) >= 0);
    }

    private static ResourceLocation colorId(State state) {
        if (state.explicitId != null) {
            if (hasColor(state.explicitId) || !hasColor(state.nativeId)) return state.explicitId;
            return state.nativeId;
        }
        if (hasColor(state.requestedId)) return state.requestedId;
        if (hasColor(state.nativeId)) return state.nativeId;
        return state.requestedId != null ? state.requestedId : state.nativeId;
    }

    private static boolean trailId(ResourceLocation id) {
        return id != null && (SWINGS.contains(id) || AaapTransientLights.isTrailEffect(id));
    }

    private static boolean hitId(ResourceLocation id) {
        if (id == null) return false;
        String path = id.getPath();
        return path.startsWith("hit_") || path.endsWith("_hit") || path.contains("/hit_")
                || path.contains("/hit/") || path.startsWith("impact_") || path.endsWith("_impact");
    }

    private static boolean trail(State state) {
        return state.attachedSwing || trailId(state.explicitId) || trailId(state.requestedId) || trailId(state.nativeId);
    }

    private static boolean hit(State state, boolean trail) {
        return state.hit || !trail && (hitId(state.explicitId) || hitId(state.requestedId) || hitId(state.nativeId));
    }

    static synchronized AaapLightRegistry.Light useRegisteredColor(ParticleEmitter emitter, AaapLightRegistry.Light light) {
        State state = ACTIVE.get(emitter);
        if (state == null) return light;
        ResourceLocation id = colorId(state);
        if (!hasColor(id) && !AaapTransientLights.isHydro(id)) return light;

        var spec = AaapTransientLights.color(id, trail(state));
        return new AaapLightRegistry.Light(light.x(), light.y(), light.z(), light.radius(), light.innerRadius(),
                spec.r(), spec.g(), spec.b(), light.intensity());
    }

    static synchronized void collect(ClientLevel level, Vec3 camera, float partial, List<AaapLightRegistry.Light> lights) {
        useLevel(level);
        discover(level.getGameTime());
        double now = clock(level, partial);

        for (var iterator = ACTIVE.entrySet().iterator(); iterator.hasNext();) {
            var entry = iterator.next();
            ParticleEmitter emitter = entry.getKey();
            State state = entry.getValue();
            if (!emitter.exists()) {
                release(emitter, state, now);
                AaapLightRegistry.remove(emitter);
                iterator.remove();
                continue;
            }

            if (state.position == null) continue;
            state.managed |= ElementEmitterAlpha.has(emitter);
            state.sampled = true;
            state.lastLight = null;

            if (!emitter.isVisible() || AaapLightRegistry.contains(emitter)) continue;
            float alpha = ElementEmitterAlpha.get(emitter);
            float opacity = Float.isFinite(alpha) ? Mth.clamp(alpha, 0f, 1f) : 1f;
            if (!state.managed) opacity *= life(emitter, state, now);
            state.lastLight = makeLight(state, opacity);
            if (state.lastLight != null) lights.add(state.lastLight);
        }

        for (var iterator = TAILS.iterator(); iterator.hasNext();) {
            var tail = iterator.next();
            double elapsed = Math.max(0.0, now - tail.start());
            if (elapsed >= RELEASE_TICKS) {
                iterator.remove();
                continue;
            }
            float fade = smooth(1f - (float) (elapsed / RELEASE_TICKS));
            var old = tail.light();
            lights.add(new AaapLightRegistry.Light(old.x(), old.y(), old.z(), old.radius(), old.innerRadius(),
                    old.r(), old.g(), old.b(), old.intensity() * fade));
        }
    }

    private static void release(ParticleEmitter emitter, State state, double now) {
        if (state.managed || ElementEmitterAlpha.has(emitter)) return;
        var light = state.lastLight;
        if (light == null && !state.sampled && !AaapLightRegistry.contains(emitter)
                && (trail(state) || hit(state, false) || hasColor(colorId(state)))) {
            light = makeLight(state, 0.76f);
        }
        if (light != null) TAILS.add(new Tail(light, now));
    }

    private static float life(ParticleEmitter emitter, State state, double now) {
        boolean trail = trail(state);
        boolean hit = hit(state, trail);
        if (!hit && (state.attachedSwing || state.named)) return 1f;
        float term = state.term;
        if (term <= 0f && hit) term = state.hitFallback > 0f ? state.hitFallback : 21f;
        if (term <= 0f) return 1f;

        float speed = emitter.getSpeed();
        if (!Float.isFinite(speed) || speed < 0f) speed = 1f;
        float age = now - state.nativeClock <= 1.5 ? state.nativeFrames
                : (float) Math.max(0.0, (now - state.birth) * 3.0) * speed;
        float requestedFade = state.hitFade > 0f ? state.hitFade : 9f;
        float tail = hit ? Math.min(requestedFade, term * 0.68f)
                : Math.min(trail ? 7f : 15f, term * 0.50f);
        float fade = smooth((term - age) / Math.max(0.5f, tail));
        return trail || hit ? 0.04f + 0.96f * fade : fade;
    }

    private static AaapLightRegistry.Light makeLight(State state, float opacity) {
        Vec3 at = state.position;
        if (at == null || !(state.size > 0f) || !(opacity > 0f)) return null;
        boolean trail = trail(state);
        boolean hit = hit(state, trail);
        ResourceLocation id = colorId(state);
        var spec = AaapTransientLights.color(id, trail && !hit);

        String kind = hit ? "aaa.instant" : trail ? "aaa.trail" : "aaa.emitter";
        var tuning = AaapLightExtraBoost.scale(kind);
        if (id != null) tuning = AaapLightExtraBoost.scale("aaa." + id, tuning);

        float size = state.size;
        float intensity = spec.intensity() * (hit ? 1.28f : trail ? 0.70f : 0.85f)
                * (float) Math.sqrt(size) * opacity * tuning.intensity()
                * AaapLightExtraBoost.worldIntensity() * AaapLightExtraBoost.getIntensityMultiplier(trail && !hit);
        float radius = spec.radiusPerSize() * (hit ? 1.08f : trail ? 1.06f : 1.04f)
                * (float) Math.pow(size, 0.72) * tuning.radius()
                * AaapLightExtraBoost.worldRadius() * AaapLightExtraBoost.getRadiusMultiplier(trail && !hit);
        if (!(intensity > 0f) || !(radius > 0f)) return null;

        return new AaapLightRegistry.Light(at.x, at.y, at.z, radius, 0f, spec.r(), spec.g(), spec.b(), intensity);
    }

    private static float smooth(float value) {
        float t = Mth.clamp(value, 0f, 1f);
        return t * t * (3f - 2f * t);
    }
}
