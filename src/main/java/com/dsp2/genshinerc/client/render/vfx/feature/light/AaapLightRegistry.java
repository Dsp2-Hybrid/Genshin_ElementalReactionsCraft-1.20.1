package com.dsp2.genshinerc.client.render.vfx.feature.light;

import com.dsp2.genshinerc.common.core.reaction.CrystallizeShardDrop;
import com.dsp2.genshinerc.common.core.reaction.DendroCoreEntity;
import mod.chloeprime.aaaparticles.api.client.effekseer.ParticleEmitter;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Map;
import java.util.WeakHashMap;

public final class AaapLightRegistry {
    public record Light(double x, double y, double z, float radius, float innerRadius,
                        float r, float g, float b, float intensity) {}

    private static final Map<Object, Light> LIGHTS = new WeakHashMap<>();

    private AaapLightRegistry() {}

    public static void put(Object key, Light light) {
        if (key == null || light == null) return;
        if (key instanceof ParticleEmitter emitter) {
            if (!AaapEmitterLights.track(emitter)) return;
        }
        synchronized (LIGHTS) {
            LIGHTS.put(key, light);
        }
    }

    public static void remove(Object key) {
        synchronized (LIGHTS) {
            LIGHTS.remove(key);
        }
    }

    public static void clear() {
        synchronized (LIGHTS) {
            LIGHTS.clear();
        }
    }

    static Light get(Object key) {
        synchronized (LIGHTS) {
            return LIGHTS.get(key);
        }
    }

    static boolean contains(Object key) {
        return get(key) != null;
    }

    public static Collection<Light> all() {
        synchronized (LIGHTS) {
            var result = new ArrayList<Light>(LIGHTS.size());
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
