package com.dsp2.genshinerc.client.render.vfx.feature.light;

import java.util.ArrayList;
import java.util.Collection;
import mod.chloeprime.aaaparticles.api.client.effekseer.ParticleEmitter;
import java.util.WeakHashMap;
import java.util.Map;

public final class AaapLightRegistry {
    public record Light(double x, double y, double z, float radius, float innerRadius,
                        float r, float g, float b, float intensity) {}
    private static final Map<Object, Light> LIGHTS = new WeakHashMap<>();

    private AaapLightRegistry() {}
    public static void put(Object key, Light l) { LIGHTS.put(key, l); }
    public static void remove(Object key) { LIGHTS.remove(key); }
    public static void clear() { LIGHTS.clear(); }
    static boolean contains(Object key) { return LIGHTS.containsKey(key); }

    public static Collection<Light> all() {
        var result = new ArrayList<Light>(LIGHTS.size());
        for (var entry : LIGHTS.entrySet()) {
            Object owner = entry.getKey();
            if (owner == null || owner instanceof ParticleEmitter emitter && (!emitter.exists() || !emitter.isVisible())) continue;
            result.add(entry.getValue());
        }
        return result;
    }
}
