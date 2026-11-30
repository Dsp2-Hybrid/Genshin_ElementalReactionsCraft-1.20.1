package com.dsp2.genshinerc.client.render.vfx.feature.light;

import com.dsp2.genshinerc.client.render.vfx.config.VFXConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

public final class AaapTransientLights {
    public record Spec(
            float r,
            float g,
            float b,
            float intensity,
            float radiusPerSize,
            boolean isTrail) {}

    private static final class Entry {
        final AaapLightExtraBoost.Scale scale;
        final Object key = new Object();
        final Spec spec;
        double x;
        double y;
        double z;
        float size;
        double fadeStart = Double.POSITIVE_INFINITY;
        float fadeSec = 0.01f;
        boolean dead;

        Entry(Spec spec, AaapLightExtraBoost.Scale scale, double x, double y, double z, float size) {
            this.scale = scale;
            this.spec = spec;
            this.x = x;
            this.y = y;
            this.z = z;
            this.size = size;
        }
    }

    public static final class Handle {
        private final Entry entry;

        private Handle(Entry entry) {
            this.entry = entry;
        }

        public void moveTo(double x, double y, double z) {
            entry.x = x;
            entry.y = y;
            entry.z = z;
        }

        public void setSize(float size) {
            entry.size = Math.max(0f, size);
        }

        public boolean alive() {
            return !entry.dead;
        }

        public void release(float fadeOutSec) {
            if (entry.dead || entry.fadeStart != Double.POSITIVE_INFINITY) return;
            entry.fadeStart = clock;
            entry.fadeSec = Math.max(0.01f, fadeOutSec);
        }
    }

    private static final Map<ResourceLocation, Spec> SPECS = new ConcurrentHashMap<>();
    private static final List<Entry> ACTIVE = new ArrayList<>();
    private static final int MAX_ACTIVE = 96;
    private static double clock;
    private static long lastNanos;

    private AaapTransientLights() {}

    public static void register(ResourceLocation effectId, Spec spec) {
        SPECS.put(effectId, spec);
    }

    public static Spec spec(ResourceLocation effectId) {
        return SPECS.get(effectId);
    }

    public static void spawnCustom(Spec spec, double x, double y, double z, float size,
                                   float durationSec, float fadeOutSec) {
        var scale = AaapLightExtraBoost.scale(spec != null && spec.isTrail() ? "aaa.trail" : "aaa.instant");
        spawnCustom(spec, scale, x, y, z, size, durationSec, fadeOutSec);
    }

    static void spawnCustom(Spec spec, AaapLightExtraBoost.Scale scale,
                            double x, double y, double z, float size, float durationSec, float fadeOutSec) {
        if (spec == null || !Float.isFinite(size) || !(size > 0f)
                || !Float.isFinite(durationSec) || !(durationSec > 0f)
                || !Double.isFinite(x) || !Double.isFinite(y) || !Double.isFinite(z)) return;

        Entry entry = add(spec, scale, x, y, z, size);
        float fade = Math.min(durationSec, Math.max(0.01f,
                fadeOutSec > 0f && Float.isFinite(fadeOutSec) ? fadeOutSec : durationSec * 0.65f));
        entry.fadeStart = clock + durationSec - fade;
        entry.fadeSec = fade;
    }

    public static void spawnCustom(ResourceLocation effectId, double x, double y, double z,
                                   float size, float durationSec, float fadeOutSec) {
        if (effectId == null) return;
        Spec spec = SPECS.get(effectId);
        if (spec == null) spec = fallback(effectId);
        var base = AaapLightExtraBoost.scale(spec.isTrail() ? "aaa.trail" : "aaa.instant");
        spawnCustom(spec, AaapLightExtraBoost.scale("aaa." + effectId, base), x, y, z, size, durationSec, fadeOutSec);
    }

    private static Spec fallback(ResourceLocation effectId) {
        String path = effectId.getPath();
        int rgb = path.contains("lightning") || path.contains("electro") ? 0xB16CFF
                : path.contains("water") || path.contains("hydro") ? 0x43B9EE
                : path.contains("ice") || path.contains("cryo") ? 0x92E2FF
                : path.contains("dendro") || path.contains("bloom") ? 0x86E747
                : path.contains("wind") || path.contains("anemo") ? 0x67DBC5
                : path.contains("fire") || path.contains("flame") || path.contains("pyro") ? 0xFF793B
                : 0xFFC285;
        return new Spec(((rgb >>> 16) & 255) / 255f, ((rgb >>> 8) & 255) / 255f, (rgb & 255) / 255f,
                0.92f, 2.5f, path.contains("trail"));
    }

    public static Handle attach(Spec spec, double x, double y, double z, float size) {
        if (spec == null || !Float.isFinite(size) || !(size > 0f)) return null;
        var scale = AaapLightExtraBoost.scale(spec.isTrail() ? "aaa.trail" : "aaa.instant");
        return new Handle(add(spec, scale, x, y, z, size));
    }

    private static Entry add(Spec spec, AaapLightExtraBoost.Scale scale, double x, double y, double z, float size) {
        if (ACTIVE.size() >= MAX_ACTIVE) kill(ACTIVE.remove(0));
        Entry entry = new Entry(spec, scale, x, y, z, size);
        ACTIVE.add(entry);
        return entry;
    }

    static void tick() {
        long now = System.nanoTime();

        if (lastNanos != 0L && !Minecraft.getInstance().isPaused()) {
            clock += Math.min((now - lastNanos) / 1.0e9, 0.25);
        }

        lastNanos = now;

        for (Iterator<Entry> iterator = ACTIVE.iterator(); iterator.hasNext();) {
            Entry entry = iterator.next();
            float fade = 1f;

            if (clock >= entry.fadeStart) {
                float progress = (float) ((clock - entry.fadeStart) / entry.fadeSec);
                if (progress >= 1f) {
                    kill(entry);
                    iterator.remove();
                    continue;
                }
                float smooth = progress * progress * (3f - 2f * progress);
                fade = 1f - smooth;
            }

            Spec spec = entry.spec;
            float radius = spec.radiusPerSize() * entry.size * entry.scale.radius()
                    * AaapLightExtraBoost.worldRadius() * AaapLightExtraBoost.getRadiusMultiplier(spec.isTrail())
                    * (0.50f + 0.50f * (float) Math.sqrt(fade));
            float intensity = spec.intensity() * (float) Math.sqrt(Math.max(0f, entry.size))
                    * fade * entry.scale.intensity() * AaapLightExtraBoost.worldIntensity()
                    * AaapLightExtraBoost.getIntensityMultiplier(spec.isTrail());

            AaapLightRegistry.put(
                    entry.key,
                    new AaapLightRegistry.Light(
                            entry.x,
                            entry.y,
                            entry.z,
                            radius,
                            0f,
                            spec.r(),
                            spec.g(),
                            spec.b(),
                            intensity));
        }
    }

    private static void kill(Entry entry) {
        AaapLightRegistry.remove(entry.key);
        entry.dead = true;
    }

    public static void clear() {
        for (Entry entry : ACTIVE) kill(entry);
        ACTIVE.clear();
        clock = 0.0;
        lastNanos = 0L;
    }
}
