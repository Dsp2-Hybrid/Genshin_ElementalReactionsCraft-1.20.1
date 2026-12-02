package com.dsp2.genshinerc.client.render.vfx.feature.light;

import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

public final class AaapTransientLights {
    public record Spec(float r, float g, float b, float intensity, float radiusPerSize, boolean isTrail) {}

    private static final Map<ResourceLocation, Spec> SPECS = new HashMap<>();
    private static final List<Entry> ACTIVE = new ArrayList<>();
    private static final java.util.Set<ResourceLocation> TRAIL_IDS = new java.util.HashSet<>();
    private static final int CAPACITY = 128;
    private static double clock;
    private static long previousNanos;

    private static final class Entry {
        final Spec spec;
        final AaapLightExtraBoost.Scale scale;
        double x, y, z;
        float size;
        double fadeStart = Double.POSITIVE_INFINITY;
        float fadeSeconds;
        boolean dead;

        Entry(Spec spec, AaapLightExtraBoost.Scale scale, double x, double y, double z, float size) {
            this.spec = spec;
            this.scale = scale;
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
            if (Float.isFinite(size)) entry.size = Math.max(0f, size);
        }

        public boolean alive() {
            return !entry.dead;
        }

        public void release(float seconds) {
            if (entry.dead || Double.isFinite(entry.fadeStart)) return;
            entry.fadeStart = clock;
            entry.fadeSeconds = Float.isFinite(seconds) ? Mth.clamp(seconds, 0.05f, entry.spec.isTrail() ? 0.25f : 1.0f) : 0.15f;
        }
    }

    private AaapTransientLights() {}

    public static void register(ResourceLocation id, Spec spec) {
        SPECS.put(id, spec); if (spec.isTrail()) TRAIL_IDS.add(id);
    }

    public static Spec spec(ResourceLocation id) {
        return SPECS.get(id);
    }

    static Spec color(ResourceLocation id, boolean trail) {
        Spec registered = spec(id);
        trail |= isTrailEffect(id);
        String path = id == null ? "" : id.getPath();
        int rgb = isHydro(id) ? 0x359FFF
                : path.contains("cryo") || path.contains("ice") ? 0x8EDFFF
                : path.contains("electro") || path.contains("lightning") ? 0xB078FF
                : path.contains("dendro") || path.contains("bloom") ? 0x8DF04A
                : path.contains("anemo") || path.contains("wind") ? 0x73E1CF
                : path.contains("geo") ? 0xE8B944
                : path.contains("pyro") || path.contains("fire") || path.contains("flame") ? 0xFF813A
                : trail ? 0xE7A75D : 0xDFAB72;
        float intensity = trail ? 0.88f : 1.24f;
        float radius = trail ? 1.80f : 2.85f;
        if (registered != null) {
            rgb = rgb(registered.r(), registered.g(), registered.b());
            intensity = registered.intensity();
            radius = registered.radiusPerSize();
        }
        if (id != null) rgb = AaapLightExtraBoost.color("aaa." + id, rgb);
        return new Spec(channel(rgb, 16), channel(rgb, 8), channel(rgb, 0), intensity, radius, trail);
    }

    static boolean isHydro(ResourceLocation id) {
        if (id == null) return false;
        String path = id.getPath();
        return path.contains("hydro") || path.contains("water") || path.contains("aqua")
                || path.equals("wet") || path.startsWith("wet_") || path.endsWith("_wet")
                || path.contains("/wet");
    }

    static int rgb(float red, float green, float blue) {
        return Math.round(255f * Mth.clamp(red, 0f, 1f)) << 16
                | Math.round(255f * Mth.clamp(green, 0f, 1f)) << 8
                | Math.round(255f * Mth.clamp(blue, 0f, 1f));
    }

    static float channel(int rgb, int shift) {
        return (rgb >>> shift & 255) / 255f;
    }

    static boolean isTrailEffect(ResourceLocation id) {
        if (id == null) return false;
        if (TRAIL_IDS.contains(id)) return true;
        String path = id.getPath();
        return path.contains("trail") || path.contains("swing") || path.contains("sweep") || path.contains("slash");
    }

    public static void spawnCustom(ResourceLocation id, double x, double y, double z, float size,
                                   float duration, float fade) {
        if (id == null) return;
        Spec spec = color(id, id.getPath().contains("trail"));
        spawnCustom(spec, effectScale(id, spec.isTrail()), x, y, z, size, duration, fade);
    }

    public static void spawnCustom(Spec spec, double x, double y, double z, float size,
                                   float duration, float fade) {
        if (spec == null) return;
        spawnCustom(spec, effectScale(null, spec.isTrail()), x, y, z, size, duration, fade);
    }

    public static void spawnCustom(ResourceLocation id, Spec spec, double x, double y, double z, float size,
                                   float duration, float fade) {
        if (spec == null) return;
        if (id != null && spec.isTrail()) TRAIL_IDS.add(id);
        spawnCustom(spec, effectScale(id, spec.isTrail()), x, y, z, size, duration, fade);
    }

    static void spawnCustom(Spec spec, AaapLightExtraBoost.Scale scale, double x, double y, double z, float size,
                            float duration, float fade) {
        if (spec == null || !Float.isFinite(duration) || duration <= 0f) return;
        if (spec.isTrail()) {
            duration = Mth.clamp(duration, 0.10f, 0.29f);
            for (int i = ACTIVE.size() - 1; i >= 0; i--) {
                Entry other = ACTIVE.get(i);
                if (!other.spec.isTrail() || !Double.isFinite(other.fadeStart) || clock >= other.fadeStart) continue;
                if (Math.abs(spec.r() - other.spec.r()) + Math.abs(spec.g() - other.spec.g()) + Math.abs(spec.b() - other.spec.b()) > 0.30f) continue;
                double dx = x - other.x, dy = y - other.y, dz = z - other.z;
                if (dx * dx + dy * dy + dz * dz < 0.38) return;
            }
        }
        Entry entry = add(spec, scale, x, y, z, size);
        if (entry == null) return;
        float requested = Float.isFinite(fade) && fade > 0f ? fade : duration * 0.74f;
        entry.fadeSeconds = Math.min(duration, Math.max(0.040f, requested));
        entry.fadeStart = clock + duration - entry.fadeSeconds;
    }

    public static Handle attach(Spec spec, double x, double y, double z, float size) {
        return attach(null, spec, x, y, z, size);
    }

    public static Handle attach(ResourceLocation id, Spec spec, double x, double y, double z, float size) {
        if (spec == null) return null;
        if (id != null && spec.isTrail()) TRAIL_IDS.add(id);
        Entry entry = add(spec, effectScale(id, spec.isTrail()), x, y, z, size);
        return entry == null ? null : new Handle(entry);
    }

    private static AaapLightExtraBoost.Scale effectScale(ResourceLocation id, boolean trail) {
        var base = AaapLightExtraBoost.scale(trail ? "aaa.trail" : "aaa.instant");
        return id == null ? base : AaapLightExtraBoost.scale("aaa." + id, base);
    }

    private static Entry add(Spec spec, AaapLightExtraBoost.Scale scale, double x, double y, double z, float size) {
        if (!Double.isFinite(x) || !Double.isFinite(y) || !Double.isFinite(z) || !Float.isFinite(size) || size <= 0f) return null;
        if (ACTIVE.size() >= CAPACITY) {
            int oldest = 0;
            for (int i = 0; i < ACTIVE.size(); i++) {
                if (Double.isFinite(ACTIVE.get(i).fadeStart)) {
                    oldest = i;
                    break;
                }
            }
            kill(ACTIVE.remove(oldest));
        }
        Entry entry = new Entry(spec, scale, x, y, z, size);
        ACTIVE.add(entry);
        return entry;
    }

    static void tick() {
        long now = System.nanoTime();
        if (previousNanos != 0L && !Minecraft.getInstance().isPaused()) {
            clock += Mth.clamp((now - previousNanos) / 1.0e9, 0.0, 0.25);
        }
        previousNanos = now;

        for (Iterator<Entry> it = ACTIVE.iterator(); it.hasNext();) {
            Entry entry = it.next();
            float fade = 1f;
            if (clock >= entry.fadeStart) {
                float remaining = 1f - (float) ((clock - entry.fadeStart) / entry.fadeSeconds);
                if (remaining <= 0f) {
                    kill(entry);
                    it.remove();
                    continue;
                }
                fade = remaining * remaining * (3f - 2f * remaining);
            }
            Spec spec = entry.spec;
            float intensity = spec.intensity() * (float) Math.sqrt(entry.size) * fade
                    * AaapLightExtraBoost.worldIntensity() * AaapLightExtraBoost.getIntensityMultiplier(spec.isTrail())
                    * entry.scale.intensity();
            float radius = spec.radiusPerSize() * entry.size
                    * AaapLightExtraBoost.worldRadius() * AaapLightExtraBoost.getRadiusMultiplier(spec.isTrail())
                    * entry.scale.radius();
            if (spec.isTrail()) {
                boolean fading = Double.isFinite(entry.fadeStart);
                radius = Math.min(radius * 0.79f, fading ? 1.76f : 1.91f);
                intensity = Math.min(intensity * 0.79f, (fading ? 0.84f : 0.97f) * fade);
            }
            AaapLightRegistry.put(entry, new AaapLightRegistry.Light(entry.x, entry.y, entry.z, radius, 0f,
                    spec.r(), spec.g(), spec.b(), intensity));
        }
    }

    private static void kill(Entry entry) {
        entry.dead = true;
        AaapLightRegistry.remove(entry);
    }

    public static void clear() {
        ACTIVE.forEach(AaapTransientLights::kill);
        ACTIVE.clear();
        clock = 0.0;
        previousNanos = 0L;
    }
}
