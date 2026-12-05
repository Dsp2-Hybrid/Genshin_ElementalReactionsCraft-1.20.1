package com.dsp2.genshinerc.client.render.vfx.feature.light;

import com.dsp2.genshinerc.client.render.vfx.aura.manage.fadeout.ElementAaapEmitterAlpha;
import com.dsp2.genshinerc.client.render.vfx.trail.aaap.weapons.SwingFxProfiles;
import mod.chloeprime.aaaparticles.api.client.EffectDefinition;
import mod.chloeprime.aaaparticles.api.client.EffectRegistry;
import mod.chloeprime.aaaparticles.api.client.effekseer.ParticleEmitter;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

import java.lang.ref.WeakReference;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.concurrent.ConcurrentHashMap;

public final class AaapEmitterLights {
    private static final float WEAPON_TRAIL_INTENSITY = 3.5f;
    private static final float WEAPON_TRAIL_RADIUS = 1.5f;
    private static final float HIT_REFERENCE_INTENSITY = 10.5f;
    private static final float HIT_REFERENCE_RADIUS = 3.80f;
    private static final float SHARED_SWING_ASSET_HIT_INTENSITY = 1.80f;
    private static final float SHARED_SWING_ASSET_HIT_RADIUS = 1.30f;
    private static final float MAX_HIT_RADIUS = 12f;
    private static final float MAX_HIT_INTENSITY = 48f;
    private static final AaapLightExtraBoost.Scale HIT_SCALE = new AaapLightExtraBoost.Scale(1f, 1f);

    private static final Map<ParticleEmitter, State> ACTIVE = new WeakHashMap<>();
    private static final Map<Object, WeakReference<ParticleEmitter>> SWING_OWNERS = new WeakHashMap<>();
    private static final Map<EffectDefinition, Definition> DEFINITIONS = new WeakHashMap<>();
    private static final Set<ResourceLocation> SWINGS = ConcurrentHashMap.newKeySet<>();
    private static ClientLevel world;
    private static long lastScan = Long.MIN_VALUE;
    private static boolean needsScan;

    private record Definition(ResourceLocation id, float term) {}

    private static final class State {
        final double birth;
        Vec3 position;
        ResourceLocation nativeId;
        ResourceLocation requestedId;
        ResourceLocation explicitId;
        float size = 1f;
        float term;
        float hitTerm;
        float hitFade;
        float frames;
        float alpha = 1f;
        boolean nativeClock;
        boolean named;
        boolean managedAlpha;
        boolean hit;
        boolean swing;
        boolean stopped;

        State(double birth) {
            this.birth = birth;
        }
    }

    private AaapEmitterLights() {}

    static synchronized void beginFrame(ClientLevel level) {
        useLevel(level);
    }

    static void endFrame() {}

    public static void markSwingEffect(ResourceLocation id) {
        if (id != null) SWINGS.add(id);
    }

    static synchronized boolean track(ParticleEmitter emitter) {
        State state = state(emitter);
        return state != null && !state.swing && !state.stopped;
    }

    public static synchronized void bindCreated(ParticleEmitter emitter, EffectDefinition definition, boolean named) {
        State state = state(emitter);
        if (state == null || definition == null || state.stopped) return;

        Definition info = DEFINITIONS.computeIfAbsent(definition, AaapEmitterLights::inspect);
        if (info.id() != null) state.nativeId = info.id();
        if (info.term() > 0f) state.term = info.term();
        state.named |= named;
    }

    public static synchronized void bindRouted(ParticleEmitter emitter, EffectDefinition definition, ClientLevel level) {
        if (level == null || level != Minecraft.getInstance().level || definition == null) return;
        State state = state(emitter);
        if (state == null || state.stopped) return;

        Definition info = DEFINITIONS.computeIfAbsent(definition, AaapEmitterLights::inspect);
        if (info.id() != null) state.requestedId = info.id();
        if (state.term <= 0f) state.term = info.term();
    }

    public static synchronized void bindSwing(ParticleEmitter emitter, EffectDefinition definition, ResourceLocation id) {
        bindCreated(emitter, definition, false);
        State state = state(emitter);
        if (state == null || state.stopped) return;

        state.swing = true;
        state.hit = false;
        state.explicitId = id;
        AaapLightRegistry.remove(emitter);
    }

    public static synchronized void bindHit(ParticleEmitter emitter, EffectDefinition definition, ResourceLocation id,
                                            float durationSeconds, float fadeSeconds) {
        bindCreated(emitter, definition, false);
        State state = state(emitter);
        if (state == null || state.stopped) return;

        state.hit = true;
        state.swing = false;
        state.explicitId = id;
        state.hitTerm = Float.isFinite(durationSeconds) && durationSeconds > 0f
                ? Mth.clamp(durationSeconds * 60f, 2f, 180f) : 21f;
        state.hitFade = Float.isFinite(fadeSeconds) && fadeSeconds > 0f
                ? Mth.clamp(fadeSeconds * 60f, 1f, 36f) : 9f;
    }

    public static synchronized void position(ParticleEmitter emitter, double x, double y, double z) {
        if (!Double.isFinite(x) || !Double.isFinite(y) || !Double.isFinite(z)) return;
        State state = state(emitter);
        if (state != null && !state.stopped && !state.swing) state.position = new Vec3(x, y, z);
    }

    public static synchronized void size(ParticleEmitter emitter, float x, float y, float z) {
        if (!Float.isFinite(x) || !Float.isFinite(y) || !Float.isFinite(z)) return;
        State state = state(emitter);
        if (state != null && !state.stopped && !state.swing) {
            state.size = Mth.clamp((float) Math.cbrt(Math.abs((double) x * y * z)), 0f, 8f);
        }
    }

    public static synchronized void advance(ParticleEmitter emitter, float frames) {
        State state = ACTIVE.get(emitter);
        if (state == null || state.stopped || !Float.isFinite(frames) || frames <= 0f
                || Minecraft.getInstance().isPaused()) return;

        state.nativeClock = true;
        state.frames += frames * speed(emitter);
    }

    public static void readyToDraw(ParticleEmitter emitter) {}

    public static synchronized void stop(ParticleEmitter emitter) {
        State state = ACTIVE.get(emitter);
        if (state != null) state.stopped = true;
        AaapLightRegistry.remove(emitter);
        if (state != null && state.swing) {
            SWING_OWNERS.entrySet().removeIf(entry -> {
                if (entry.getValue().get() != emitter) return false;
                AaapLightRegistry.remove(entry.getKey());
                return true;
            });
        }
    }

    public static synchronized void clear() {
        SWING_OWNERS.keySet().forEach(AaapLightRegistry::remove);
        SWING_OWNERS.clear();
        for (ParticleEmitter emitter : ACTIVE.keySet()) {
            if (emitter != null) AaapLightRegistry.remove(emitter);
        }

        ACTIVE.clear();
        DEFINITIONS.clear();
        SWINGS.clear();
        world = null;
        lastScan = Long.MIN_VALUE;
        needsScan = false;
    }

    private static void useLevel(ClientLevel level) {
        if (world == level) return;
        clear();
        world = level;
    }

    private static State state(ParticleEmitter emitter) {
        if (emitter == null || emitter.type != ParticleEmitter.Type.WORLD
                || emitter == ParticleEmitter.dummy(emitter.type)) return null;

        Minecraft minecraft = Minecraft.getInstance();
        ClientLevel level = minecraft.level;
        if (level == null) return null;
        useLevel(level);

        return ACTIVE.computeIfAbsent(emitter, unused -> {
            needsScan = true;
            return new State(now(level, minecraft.getFrameTime()));
        });
    }

    private static double now(ClientLevel level, float partial) {
        return level.getGameTime() + (double) Mth.clamp(partial, 0f, 1f);
    }

    private static float speed(ParticleEmitter emitter) {
        float speed = emitter.getSpeed();
        return Float.isFinite(speed) && speed >= 0f ? speed : 1f;
    }

    private static Definition inspect(EffectDefinition definition) {
        ResourceLocation id = null;
        float term = 0f;

        try {
            Object value = definition.getClass().getMethod("getId").invoke(definition);
            if (value instanceof ResourceLocation resource) id = resource;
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
                    float frames = number.floatValue();
                    if (Float.isFinite(frames) && frames >= 1f && frames <= 18000f) term = frames;
                }
            }
        } catch (ReflectiveOperationException | RuntimeException | LinkageError ignored) {
        }

        return new Definition(id, term);
    }

    private static void discover(long tick) {
        if (lastScan == tick && !needsScan) return;
        lastScan = tick;
        needsScan = false;
        if (ACTIVE.values().stream().noneMatch(state -> !state.swing && !state.stopped && state.nativeId == null)) return;

        EffectRegistry.entries().forEach(entry -> entry.getValue().lazyGet().ifPresent(definition -> {
            definition.emitters(ParticleEmitter.Type.WORLD).forEach(emitter -> {
                State state = ACTIVE.get(emitter);
                if (state == null || state.swing || state.stopped || state.nativeId != null) return;

                state.nativeId = entry.getKey();
                if (state.term <= 0f) state.term = DEFINITIONS.computeIfAbsent(definition, AaapEmitterLights::inspect).term();
            });
        }));
    }

    private static boolean authoredColor(ResourceLocation id) {
        return id != null && (AaapTransientLights.spec(id) != null || AaapTransientLights.isHydro(id)
                || AaapLightExtraBoost.color("aaa." + id, -1) >= 0);
    }

    private static ResourceLocation colorId(State state) {
        if (authoredColor(state.explicitId)) return state.explicitId;
        if (authoredColor(state.requestedId)) return state.requestedId;
        if (authoredColor(state.nativeId)) return state.nativeId;
        if (state.explicitId != null) return state.explicitId;
        return state.requestedId == null ? state.nativeId : state.requestedId;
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

    static synchronized boolean ownsNearby(ResourceLocation id, Vec3 point) {
        if (id == null) return false;

        for (var entry : ACTIVE.entrySet()) {
            State state = entry.getValue();
            if (state.swing || state.stopped || state.position == null
                    || state.position.distanceToSqr(point) > 0.64) continue;
            if (!(id.equals(state.explicitId) || id.equals(state.requestedId) || id.equals(state.nativeId))) continue;

            ParticleEmitter emitter = entry.getKey();
            if (emitter != null && emitter.exists() && emitter.isVisible()) return true;
        }
        return false;
    }

    static synchronized AaapLightRegistry.Light useRegisteredColor(ParticleEmitter emitter, AaapLightRegistry.Light light) {
        State state = ACTIVE.get(emitter);
        if (state == null) return light;
        if (state.swing || state.stopped) {
            return new AaapLightRegistry.Light(light.x(), light.y(), light.z(), light.radius(), light.innerRadius(),
                    light.r(), light.g(), light.b(), 0f);
        }

        ResourceLocation id = colorId(state);
        if (!authoredColor(id)) return light;
        var color = AaapTransientLights.color(id, false);
        return new AaapLightRegistry.Light(light.x(), light.y(), light.z(), light.radius(), light.innerRadius(),
                color.r(), color.g(), color.b(), light.intensity());
    }

    public static synchronized boolean publishSwing(Object owner, ParticleEmitter emitter, ResourceLocation id,
                                                    Vec3 position, float visualScale, float weight,
                                                    double time, boolean oneShot) {
        State state = ACTIVE.get(emitter);
        if (owner == null || id == null || state == null || state.stopped || !state.swing
                || !emitter.exists() || !emitter.isVisible() || position == null
                || !Double.isFinite(position.x) || !Double.isFinite(position.y) || !Double.isFinite(position.z)
                || !Float.isFinite(visualScale) || visualScale <= 0f || !Float.isFinite(weight)) {
            removeSwing(owner);
            return false;
        }

        float opacity = alpha(emitter, state) * Mth.clamp(weight, 0f, 1f);
        if (oneShot) opacity *= lifespan(emitter, state, time, true, false);
        if (!(opacity > 0.0001f)) {
            removeSwing(owner);
            return false;
        }

        var color = AaapTransientLights.color(id, true);
        var previous = SWING_OWNERS.get(owner);
        if (previous == null || previous.get() != emitter) SWING_OWNERS.put(owner, new WeakReference<>(emitter));
        AaapLightRegistry.put(owner, new AaapLightRegistry.Light(position.x, position.y, position.z,
                WEAPON_TRAIL_RADIUS, 0f, color.r(), color.g(), color.b(), WEAPON_TRAIL_INTENSITY * opacity));
        return true;
    }

    private static void removeSwing(Object owner) {
        if (owner == null) return;
        SWING_OWNERS.remove(owner);
        AaapLightRegistry.remove(owner);
    }

    private static void pruneSwingLights() {
        SWING_OWNERS.entrySet().removeIf(entry -> {
            Object owner = entry.getKey();
            ParticleEmitter emitter = entry.getValue().get();
            State state = emitter == null ? null : ACTIVE.get(emitter);
            if (state != null && state.swing && !state.stopped && emitter.exists() && emitter.isVisible()
                    && AaapLightRegistry.contains(owner)) return false;
            AaapLightRegistry.remove(owner);
            return true;
        });
    }

    static synchronized void collect(ClientLevel level, Vec3 camera, float partial,
                                     List<AaapLightRegistry.Light> lights) {
        useLevel(level);
        pruneSwingLights();
        discover(level.getGameTime());
        double time = now(level, partial);
        float worldIntensity = AaapLightExtraBoost.worldIntensity();
        float worldRadius = AaapLightExtraBoost.worldRadius();

        for (var iterator = ACTIVE.entrySet().iterator(); iterator.hasNext();) {
            var entry = iterator.next();
            ParticleEmitter emitter = entry.getKey();
            State state = entry.getValue();

            if (emitter == null) {
                iterator.remove();
                continue;
            }
            if (state.stopped) continue;
            if (!emitter.exists()) {
                if (time - state.birth > 2.0) {
                    AaapLightRegistry.remove(emitter);
                    iterator.remove();
                }
                continue;
            }
            if (state.swing || !emitter.isVisible() || state.size <= 0f) continue;

            ResourceLocation id = colorId(state);
            boolean trail = !state.hit && trailId(id);
            boolean hit = state.hit || !trail && hitId(id);
            float opacity = alpha(emitter, state) * lifespan(emitter, state, time, trail, hit);
            if (!(opacity > 0.0001f)) continue;

            Vec3 position = state.position;
            AaapLightRegistry.Light specified = AaapLightRegistry.get(emitter);
            if (position == null && specified != null) position = new Vec3(specified.x(), specified.y(), specified.z());
            if (position == null || position.distanceToSqr(camera) > 96 * 96) continue;

            if (state.hit || hit && specified == null) {
                ResourceLocation hitEffect = state.explicitId == null ? id : state.explicitId;
                collectHit(lights, hitEffect, position, state.size, opacity, worldIntensity, worldRadius);
                continue;
            }

            if (specified != null) {
                var colored = useRegisteredColor(emitter, specified);
                lights.add(new AaapLightRegistry.Light(position.x, position.y, position.z, colored.radius(),
                        colored.innerRadius(), colored.r(), colored.g(), colored.b(), colored.intensity() * opacity));
                continue;
            }

            var color = AaapTransientLights.color(id, trail);
            var tuning = AaapLightExtraBoost.scale(trail ? "aaa.trail" : "aaa.emitter");
            if (id != null) tuning = AaapLightExtraBoost.scale("aaa." + id, tuning);
            if (AaapTransientLights.isHydro(id)) {
                var hydro = AaapLightExtraBoost.scale("ambient.hydro");
                tuning = new AaapLightExtraBoost.Scale(tuning.intensity() * hydro.intensity(),
                        tuning.radius() * hydro.radius());
            }

            float intensity = color.intensity() * (trail ? 1.25f : 0.80f)
                    * (float) Math.sqrt(state.size) * opacity * tuning.intensity()
                    * worldIntensity * AaapLightExtraBoost.getIntensityMultiplier(trail);
            float radius = color.radiusPerSize() * (trail ? 1.09f : 0.98f)
                    * (float) Math.pow(state.size, 0.68) * tuning.radius()
                    * worldRadius * AaapLightExtraBoost.getRadiusMultiplier(trail);

            if (intensity > 0f && radius > 0f) {
                lights.add(new AaapLightRegistry.Light(position.x, position.y, position.z, radius, 0f,
                        color.r(), color.g(), color.b(), intensity));
            }
        }
    }

    private static void collectHit(List<AaapLightRegistry.Light> lights, ResourceLocation id, Vec3 position,
                                   float particleSize, float opacity, float worldIntensity, float worldRadius) {
        if (!(worldIntensity > 0f) || !(worldRadius > 0f)) return;
        var hitScale = AaapLightExtraBoost.scale("weapon.hit", HIT_SCALE);

        float referenceRadius;
        float referenceIntensity;
        float innerFraction;
        float r;
        float g;
        float b;

        if (SwingFxProfiles.HIT_FIRE_C01.equals(id)) {
            var swing = AaapLightExtraBoost.weaponTrail(id, position.x, position.y, position.z, 1f);
            referenceRadius = swing.radius() * SHARED_SWING_ASSET_HIT_RADIUS;
            referenceIntensity = swing.intensity() * SHARED_SWING_ASSET_HIT_INTENSITY;
            innerFraction = 0.17f;
            r = swing.r();
            g = swing.g();
            b = swing.b();
        } else {
            var color = AaapTransientLights.color(id, false);
            var effectScale = id == null ? HIT_SCALE : AaapLightExtraBoost.scale("aaa." + id, HIT_SCALE);
            referenceRadius = HIT_REFERENCE_RADIUS * worldRadius * effectScale.radius();
            referenceIntensity = HIT_REFERENCE_INTENSITY * Math.min(worldIntensity, 1f) * effectScale.intensity();
            if (AaapTransientLights.spec(id) != null) {
                referenceRadius *= color.radiusPerSize() / 2.85f;
                referenceIntensity *= color.intensity() / 1.19f;
            }
            if (AaapTransientLights.isHydro(id)) {
                var hydro = AaapLightExtraBoost.scale("ambient.hydro");
                referenceRadius *= hydro.radius();
                referenceIntensity *= hydro.intensity();
            }
            innerFraction = 0.12f;
            r = color.r();
            g = color.g();
            b = color.b();
        }

        float radius = Math.min(MAX_HIT_RADIUS, referenceRadius * particleSize * hitScale.radius());
        float intensity = Math.min(MAX_HIT_INTENSITY, referenceIntensity * (float) Math.sqrt(particleSize)
                * hitScale.intensity()) * Mth.clamp(opacity, 0f, 1f);

        if (!Float.isFinite(radius) || !Float.isFinite(intensity) || radius <= 0.05f || intensity <= 0.0001f) return;
        lights.add(new AaapLightRegistry.Light(position.x, position.y, position.z, radius, radius * innerFraction,
                r, g, b, intensity));
    }

    private static float alpha(ParticleEmitter emitter, State state) {
        if (ElementAaapEmitterAlpha.has(emitter)) {
            float value = ElementAaapEmitterAlpha.get(emitter);
            if (Float.isFinite(value)) {
                state.managedAlpha = true;
                state.alpha = Mth.clamp(value, 0f, 1f);
            }
        }
        return state.alpha;
    }

    private static float lifespan(ParticleEmitter emitter, State state, double time, boolean trail, boolean hit) {
        if (state.managedAlpha && !trail && !hit) return 1f;

        float term = state.term;
        if (hit && state.hitTerm > 0f) term = term > 0f ? Math.min(term, state.hitTerm) : state.hitTerm;
        if (term <= 0f && hit) term = 21f;
        if (term <= 0f && trail && !state.named) term = 14f;
        if (term <= 0f) return 1f;

        float age = state.nativeClock ? state.frames : (float) Math.max(0.0, time - state.birth) * 3f * speed(emitter);
        float preferredFade = hit && state.hitFade > 0f ? state.hitFade : hit ? 9f : trail ? 7f : 17f;
        float fadeWindow = Math.max(0.75f, Math.min(preferredFade, term * (hit || trail ? 0.55f : 0.25f)));
        float amount = Mth.clamp((term - age) / fadeWindow, 0f, 1f);
        return amount * amount * (3f - 2f * amount);
    }
}
