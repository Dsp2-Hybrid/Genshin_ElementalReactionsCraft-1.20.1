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

import java.util.Collections;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;

public final class AaapEmitterLights {
    private static final Map<ParticleEmitter, State> ACTIVE = new IdentityHashMap<>();
    private static final Set<ParticleEmitter> RETIRED = Collections.newSetFromMap(new WeakHashMap<>());
    private static final Map<EffectDefinition, Definition> DEFINITIONS = new WeakHashMap<>();
    private static final Set<ResourceLocation> SWINGS = new HashSet<>();

    private static ClientLevel world;
    private static long lastScan = Long.MIN_VALUE;
    private static long lastPrune = Long.MIN_VALUE;
    private static long frame;
    private static boolean frameOpen;

    private record Definition(ResourceLocation id, float term) {}

    private static final class State {
        final double born;
        Vec3 position;
        Vec3 drawnPosition;
        long positionFrame = Long.MIN_VALUE;
        long drawFrame = Long.MIN_VALUE;
        ResourceLocation nativeId;
        ResourceLocation requestedId;
        ResourceLocation explicitId;
        float size = 1f;
        float drawnSize = 1f;
        float term;
        float hitTerm;
        float hitFade;
        float frames;
        float alpha = 1f;
        boolean nativeClock;
        boolean named;
        boolean follow;
        boolean hit;
        boolean hasAlpha;

        State(double born) {
            this.born = born;
        }
    }

    private AaapEmitterLights() {}

    static synchronized void beginFrame(ClientLevel level) {
        useLevel(level);
        frame++;
        frameOpen = level != null;
        if (level == null) return;

        long tick = level.getGameTime();
        if (lastPrune != Long.MIN_VALUE && tick - lastPrune < 20L) return;
        lastPrune = tick;
        for (var iterator = ACTIVE.entrySet().iterator(); iterator.hasNext();) {
            var entry = iterator.next();
            ParticleEmitter emitter = entry.getKey();
            if (emitter.exists()) continue;
            AaapLightRegistry.remove(emitter);
            iterator.remove();
        }
    }

    static synchronized void endFrame() {
        frameOpen = false;
    }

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
        if (info.term() > 0f) state.term = info.term();
        state.named |= named;
    }

    public static synchronized void bindRouted(ParticleEmitter emitter, EffectDefinition definition, ClientLevel level) {
        if (level == null || level != Minecraft.getInstance().level || definition == null) return;
        State state = state(emitter);
        if (state == null) return;

        Definition info = DEFINITIONS.computeIfAbsent(definition, AaapEmitterLights::inspect);
        if (info.id() != null) state.requestedId = info.id();
        if (state.term <= 0f) state.term = info.term();
    }

    public static synchronized void bindSwing(ParticleEmitter emitter, EffectDefinition definition, ResourceLocation id) {
        markSwingEffect(id);
        bindCreated(emitter, definition, false);
        State state = state(emitter);
        if (state == null) return;
        state.follow = true;
        state.explicitId = id;
    }

    public static synchronized void bindHit(ParticleEmitter emitter, EffectDefinition definition, ResourceLocation id,
                                            float durationSeconds, float fadeSeconds) {
        bindCreated(emitter, definition, false);
        State state = state(emitter);
        if (state == null) return;

        state.hit = true;
        state.explicitId = id;
        state.hitTerm = Float.isFinite(durationSeconds) && durationSeconds > 0f
                ? Mth.clamp(durationSeconds * 60f, 2f, 180f) : 0f;
        state.hitFade = Float.isFinite(fadeSeconds) && fadeSeconds > 0f
                ? Mth.clamp(fadeSeconds * 60f, 1f, 36f) : 0f;
    }

    public static synchronized void position(ParticleEmitter emitter, double x, double y, double z) {
        if (!Double.isFinite(x) || !Double.isFinite(y) || !Double.isFinite(z)) return;
        State state = state(emitter);
        if (state == null) return;

        state.position = new Vec3(x, y, z);
        state.positionFrame = frameOpen ? frame : Long.MIN_VALUE;
    }

    public static synchronized void size(ParticleEmitter emitter, float x, float y, float z) {
        if (!Float.isFinite(x) || !Float.isFinite(y) || !Float.isFinite(z)) return;
        State state = state(emitter);
        if (state != null) {
            state.size = Mth.clamp((float) Math.cbrt(Math.abs((double) x * y * z)), 0f, 8f);
        }
    }

    public static synchronized void advance(ParticleEmitter emitter, float frames) {
        State state = ACTIVE.get(emitter);
        if (state == null || !Float.isFinite(frames) || frames <= 0f || Minecraft.getInstance().isPaused()) return;

        state.nativeClock = true;
        state.frames += frames * speed(emitter);
    }

    public static synchronized void readyToDraw(ParticleEmitter emitter) {
        if (!frameOpen || !Minecraft.getInstance().isSameThread() || world != Minecraft.getInstance().level) return;

        State state = ACTIVE.get(emitter);
        if (state == null || state.position == null || !emitter.isVisible() || !emitter.exists()) return;
        if (state.follow && state.positionFrame != frame && !Minecraft.getInstance().isPaused()) return;

        state.drawnPosition = state.position;
        state.drawnSize = state.size;
        state.drawFrame = frame;
    }

    public static synchronized void stop(ParticleEmitter emitter) {
        if (emitter == null || emitter.type != ParticleEmitter.Type.WORLD
                || emitter == ParticleEmitter.dummy(emitter.type)) return;
        RETIRED.add(emitter);
        ACTIVE.remove(emitter);
        AaapLightRegistry.remove(emitter);
    }

    public static synchronized void clear() {
        for (ParticleEmitter emitter : ACTIVE.keySet()) AaapLightRegistry.remove(emitter);
        ACTIVE.clear();
        RETIRED.clear();
        DEFINITIONS.clear();
        world = null;
        frameOpen = false;
        lastScan = Long.MIN_VALUE;
        lastPrune = Long.MIN_VALUE;
    }

    private static State state(ParticleEmitter emitter) {
        if (emitter == null || emitter.type != ParticleEmitter.Type.WORLD
                || emitter == ParticleEmitter.dummy(emitter.type)) return null;

        Minecraft minecraft = Minecraft.getInstance();
        ClientLevel level = minecraft.level;
        if (level == null) return null;
        useLevel(level);
        if (RETIRED.contains(emitter)) return null;

        return ACTIVE.computeIfAbsent(emitter, unused -> new State(now(level, minecraft.getFrameTime())));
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
        float value = emitter.getSpeed();
        return Float.isFinite(value) && value >= 0f ? value : 1f;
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
            Object effect = definition.getEffect();
            if (effect != null) {
                Object value;
                try {
                    value = effect.getClass().getMethod("maxTerm").invoke(effect);
                } catch (NoSuchMethodException unavailable) {
                    Object nativeEffect = effect.getClass().getMethod("getImpl").invoke(effect);
                    value = nativeEffect == null ? null
                            : nativeEffect.getClass().getMethod("GetTermMax").invoke(nativeEffect);
                }

                if (value instanceof Number number) {
                    float term = number.floatValue();
                    if (Float.isFinite(term) && term >= 1f && term <= 18000f) frames = term;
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
                if (state.term <= 0f) state.term = info.term();
            });
        }));
    }

    private static boolean authoredColor(ResourceLocation id) {
        return id != null && (AaapTransientLights.spec(id) != null
                || AaapLightExtraBoost.color("aaa." + id, -1) >= 0 || AaapTransientLights.isHydro(id));
    }

    private static ResourceLocation colorId(State state) {
        if (authoredColor(state.explicitId)) return state.explicitId;
        if (authoredColor(state.requestedId)) return state.requestedId;
        if (authoredColor(state.nativeId)) return state.nativeId;
        if (state.explicitId != null) return state.explicitId;
        return state.requestedId != null ? state.requestedId : state.nativeId;
    }

    private static boolean trailId(ResourceLocation id) {
        return id != null && (SWINGS.contains(id) || AaapTransientLights.isTrailEffect(id));
    }

    private static boolean isTrail(State state) {
        return state.follow || trailId(state.explicitId) || trailId(state.requestedId) || trailId(state.nativeId);
    }

    private static boolean hitId(ResourceLocation id) {
        if (id == null) return false;
        String path = id.getPath();
        return path.startsWith("hit_") || path.endsWith("_hit") || path.contains("/hit_")
                || path.contains("/hit/") || path.startsWith("impact_") || path.endsWith("_impact");
    }

    static synchronized boolean ownsNearby(ResourceLocation id, Vec3 point) {
        if (id == null) return false;
        if (trailId(id)) return true;

        for (var entry : ACTIVE.entrySet()) {
            State state = entry.getValue();
            Vec3 at = state.position;
            if (at == null || at.distanceToSqr(point) > 0.64) continue;
            if (!(id.equals(state.explicitId) || id.equals(state.requestedId) || id.equals(state.nativeId))) continue;
            ParticleEmitter emitter = entry.getKey();
            if (emitter.exists() && emitter.isVisible()) return true;
        }
        return false;
    }

    static synchronized void collect(ClientLevel level, Vec3 camera, float partial,
                                     List<AaapLightRegistry.Light> lights) {
        if (world != level) return;
        discover(level.getGameTime());
        double time = now(level, partial);

        for (var iterator = ACTIVE.entrySet().iterator(); iterator.hasNext();) {
            var entry = iterator.next();
            ParticleEmitter emitter = entry.getKey();
            State state = entry.getValue();
            if (!emitter.exists()) {
                AaapLightRegistry.remove(emitter);
                iterator.remove();
                continue;
            }
            if (!emitter.isVisible()) continue;

            boolean trail = isTrail(state);
            boolean hit = state.hit || !trail && (hitId(state.explicitId)
                    || hitId(state.requestedId) || hitId(state.nativeId));
            if (trail && state.drawFrame != frame) continue;

            if (ElementEmitterAlpha.has(emitter)) {
                float alpha = ElementEmitterAlpha.get(emitter);
                if (Float.isFinite(alpha)) {
                    state.hasAlpha = true;
                    state.alpha = Mth.clamp(alpha, 0f, 1f);
                }
            }

            AaapLightRegistry.Light specified = AaapLightRegistry.get(emitter);
            Vec3 at = state.drawFrame == frame ? state.drawnPosition : state.position;
            if (!trail && at == null && specified != null) {
                at = new Vec3(specified.x(), specified.y(), specified.z());
            }
            float size = state.drawFrame == frame ? state.drawnSize : state.size;
            if (at == null || at.distanceToSqr(camera) > 96 * 96 || size <= 0f) continue;

            float fade = state.alpha * lifespan(emitter, state, time, trail, hit);
            if (fade <= 0.0001f) continue;

            AaapLightRegistry.Light light = sample(state, at, specified, size, trail, hit, fade);
            if (light != null) lights.add(light);
        }
    }

    private static float lifespan(ParticleEmitter emitter, State state, double time, boolean trail, boolean hit) {
        if (state.named && state.hasAlpha && !hit && !trail) return 1f;

        float term = state.term;
        if (hit && state.hitTerm > 0f) term = term > 0f ? Math.min(term, state.hitTerm) : state.hitTerm;
        if (term <= 0f && hit) term = 21f;
        if (term <= 0f && trail && !state.follow && !state.named) term = 14f;
        if (term <= 0f) return 1f;

        float age = state.nativeClock ? state.frames
                : (float) Math.max(0.0, time - state.born) * 3f * speed(emitter);
        float preferred = state.hitFade > 0f ? state.hitFade : hit ? 9f : trail ? 7f : 17f;
        float window = Math.max(0.75f, Math.min(preferred, term * (hit || trail ? 0.55f : 0.25f)));
        float value = Mth.clamp((term - age) / window, 0f, 1f);
        return value * value * (3f - 2f * value);
    }

    private static AaapLightRegistry.Light sample(State state, Vec3 position, AaapLightRegistry.Light specified,
                                                   float size, boolean trail, boolean hit, float fade) {
        ResourceLocation id = colorId(state);
        var spec = AaapTransientLights.color(id, trail && !hit);
        if (specified != null) {
            boolean recolor = authoredColor(id);
            return new AaapLightRegistry.Light(position.x, position.y, position.z, specified.radius(),
                    specified.innerRadius(), recolor ? spec.r() : specified.r(), recolor ? spec.g() : specified.g(),
                    recolor ? spec.b() : specified.b(), specified.intensity() * fade);
        }

        var tuning = AaapLightExtraBoost.scale(hit ? "aaa.instant" : trail ? "aaa.trail" : "aaa.emitter");
        if (id != null) tuning = AaapLightExtraBoost.scale("aaa." + id, tuning);
        if (AaapTransientLights.isHydro(id)) {
            var hydro = AaapLightExtraBoost.scale("ambient.hydro");
            tuning = new AaapLightExtraBoost.Scale(tuning.intensity() * hydro.intensity(), tuning.radius() * hydro.radius());
        }

        float intensity = spec.intensity() * (hit ? 1.13f : trail ? 0.84f : 0.80f)
                * (float) Math.sqrt(size) * fade * tuning.intensity()
                * AaapLightExtraBoost.worldIntensity() * AaapLightExtraBoost.getIntensityMultiplier(trail && !hit);
        float radius = spec.radiusPerSize() * (hit ? 1f : trail ? 1.09f : 0.98f)
                * (float) Math.pow(size, 0.68) * tuning.radius()
                * AaapLightExtraBoost.worldRadius() * AaapLightExtraBoost.getRadiusMultiplier(trail && !hit);
        if (!(intensity > 0f) || !(radius > 0f)) return null;

        return new AaapLightRegistry.Light(position.x, position.y, position.z, radius, 0f,
                spec.r(), spec.g(), spec.b(), intensity);
    }
}
