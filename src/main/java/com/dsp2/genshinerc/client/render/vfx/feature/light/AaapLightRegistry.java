package com.dsp2.genshinerc.client.render.vfx.feature.light;

import com.dsp2.genshinerc.common.core.reaction.CrystallizeShardDrop;
import com.dsp2.genshinerc.common.core.reaction.DendroCoreEntity;
import mod.chloeprime.aaaparticles.api.client.effekseer.ParticleEmitter;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Map;
import java.util.WeakHashMap;

public final class AaapLightRegistry {
    public record Light(double x, double y, double z, float radius, float innerRadius,
                        float r, float g, float b, float intensity) {}

    private record SwingLight(WeakReference<ParticleEmitter> emitter, Light light) {}

    private static final Map<Object, Light> LIGHTS = new WeakHashMap<>();
    private static final Map<Object, SwingLight> SWINGS = new WeakHashMap<>();

    private AaapLightRegistry() {}

    public static void put(Object key, Light light) {
        if (key == null || light == null) return;
        if (key instanceof ParticleEmitter emitter && !AaapEmitterLights.track(emitter)) return;
        Light colored = warmNeutral(light);
        synchronized (LIGHTS) {
            SWINGS.remove(key);
            LIGHTS.put(key, colored);
        }
    }

    public static boolean putSwing(Object owner, ParticleEmitter emitter, Light light) {
        if (owner == null || emitter == null || light == null || !emitter.exists()
                || !Float.isFinite(light.intensity()) || light.intensity() <= 0f) {
            remove(owner);
            return false;
        }
        Light colored = warmNeutral(light);
        synchronized (LIGHTS) {
            SwingLight previous = SWINGS.get(owner);
            WeakReference<ParticleEmitter> reference = previous != null && previous.emitter().get() == emitter
                    ? previous.emitter() : new WeakReference<>(emitter);
            LIGHTS.remove(owner);
            SWINGS.put(owner, new SwingLight(reference, colored));
        }
        return true;
    }

    private static Light warmNeutral(Light light) {
        if (!Float.isFinite(light.r()) || !Float.isFinite(light.g()) || !Float.isFinite(light.b())) return light;
        int rgb = AaapTransientLights.rgb(light.r(), light.g(), light.b());
        if (!AaapTransientLights.isNeutral(rgb)) return light;
        int warm = AaapTransientLights.WARM_DEFAULT;
        float peak = Math.min(1f, Math.max(light.r(), Math.max(light.g(), light.b())));
        return new Light(light.x(), light.y(), light.z(), light.radius(), light.innerRadius(),
                peak * AaapTransientLights.channel(warm, 16),
                peak * AaapTransientLights.channel(warm, 8),
                peak * AaapTransientLights.channel(warm, 0), light.intensity());
    }

    public static boolean containsSwing(Object owner) {
        if (owner == null) return false;
        synchronized (LIGHTS) {
            SwingLight swing = SWINGS.get(owner);
            if (swing == null) return false;
            ParticleEmitter emitter = swing.emitter().get();
            if (emitter != null && emitter.exists()) return true;
            SWINGS.remove(owner);
            return false;
        }
    }

    public static void remove(Object key) {
        if (key == null) return;
        synchronized (LIGHTS) {
            LIGHTS.remove(key);
            SWINGS.remove(key);
        }
    }

    public static void clear() {
        synchronized (LIGHTS) {
            LIGHTS.clear();
            SWINGS.clear();
        }
    }

    static Light get(Object key) {
        synchronized (LIGHTS) {
            return LIGHTS.get(key);
        }
    }

    static boolean contains(Object key) {
        synchronized (LIGHTS) {
            return LIGHTS.containsKey(key) || SWINGS.containsKey(key);
        }
    }

    public static Collection<Light> all() {
        synchronized (LIGHTS) {
            var result = new ArrayList<Light>(LIGHTS.size() + SWINGS.size());
            var swings = SWINGS.entrySet().iterator();
            while (swings.hasNext()) {
                var entry = swings.next();
                ParticleEmitter emitter = entry.getValue().emitter().get();
                if (entry.getKey() == null || emitter == null || !emitter.exists()) {
                    swings.remove();
                    continue;
                }
                result.add(entry.getValue().light());
            }

            var entries = LIGHTS.entrySet().iterator();
            while (entries.hasNext()) {
                var entry = entries.next();
                Object owner = entry.getKey();
                if (owner == null || owner instanceof Entity entity && entity.isRemoved()) {
                    entries.remove();
                    continue;
                }
                if (owner instanceof ParticleEmitter || owner instanceof DendroCoreEntity
                        || owner instanceof ItemEntity item && CrystallizeShardDrop.isShard(item.getItem())) continue;
                result.add(entry.getValue());
            }
            return result;
        }
    }
}
