package com.dsp2.genshinerc.client.render.vfx.feature.light;

import com.dsp2.genshinerc.common.core.reaction.ReactionVFX;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

public final class AaapTransientLights {
    public record Spec(float r, float g, float b, float intensity, float radiusPerSize, boolean isTrail) {}

    static final int WARM_DEFAULT = 0xFFD077;
    private static final int WARM_TRAIL = 0xFFC468;
    private static final float REACTION_RADIUS_MAX = 2.5f;
    private static final float REACTION_RADIUS_TO_INTENSITY = 0.5f;
    private static final Map<ResourceLocation, Spec> SPECS = new HashMap<>();
    private static final Set<ResourceLocation> TRAILS = new HashSet<>();
    private static final List<Entry> ACTIVE = new ArrayList<>();
    private static final List<GuardFlash> GUARDS = new ArrayList<>();
    private static ClientLevel world;

    private static final class Entry {
        final ResourceLocation id;
        Spec spec;
        boolean explicitColor;
        boolean dynamicPhotometry;
        final AaapLightExtraBoost.Scale scale;
        final double born;
        Vec3 position;
        float size;
        double ends = Double.POSITIVE_INFINITY;
        double fadeWindow;
        boolean dead;

        Entry(ResourceLocation id, Spec spec, AaapLightExtraBoost.Scale scale, double born, Vec3 position, float size) {
            this.id = id;
            this.spec = spec;
            this.scale = scale;
            this.born = born;
            this.position = position;
            this.size = size;
        }
    }

    private record GuardFlash(int entityId, boolean parry, Entry light) {}

    public static final class Handle {
        private final Entry entry;

        private Handle(Entry entry) {
            this.entry = entry;
        }

        public void setExplicitColor(int value) {
            if (entry.dead || Double.isFinite(entry.ends)) return;

            int color = value & 0xFFFFFF;

            Spec previous = entry.spec;

            if (entry.explicitColor
                    && rgb(previous.r(), previous.g(), previous.b()) == color) {
                return;
            }

            entry.spec = tint(previous, color);
            entry.explicitColor = true;
        }

        public void moveTo(double x, double y, double z) {
            if (finite(x, y, z)) entry.position = new Vec3(x, y, z);
        }

        public void setSize(float size) {
            if (Float.isFinite(size)) entry.size = Mth.clamp(size, 0f, 8f);
        }

        public void setPhotometry(
                float intensity,
                float radiusPerSize
        ) {
            if (entry.dead
                    || Double.isFinite(entry.ends)
                    || !Float.isFinite(intensity)
                    || !Float.isFinite(radiusPerSize)) {
                return;
            }

            entry.dynamicPhotometry = true;

            float power = Mth.clamp(
                    intensity,
                    0f,
                    64f
            );

            float radius = Mth.clamp(
                    radiusPerSize,
                    0f,
                    64f
            );

            Spec previous = entry.spec;

            if (Math.abs(previous.intensity() - power) < 0.0001f
                    && Math.abs(previous.radiusPerSize() - radius) < 0.0001f) {
                return;
            }

            entry.spec = new Spec(
                    previous.r(),
                    previous.g(),
                    previous.b(),
                    power,
                    radius,
                    previous.isTrail()
            );
        }

        public boolean alive() {
            return !entry.dead && currentTime() < entry.ends;
        }

        public void release(float seconds) {
            if (!alive() || Double.isFinite(entry.ends)) return;
            if (entry.spec.isTrail()) {
                entry.dead = true;
                return;
            }
            entry.fadeWindow = (Float.isFinite(seconds) ? Mth.clamp(seconds, 0.025f, 1f) : 0.15f) * 20.0;
            entry.ends = currentTime() + entry.fadeWindow;
        }
    }

    private AaapTransientLights() {}

    public static void register(ResourceLocation id, Spec spec) {
        if (id == null || spec == null) return;
        SPECS.put(id, spec);
        if (spec.isTrail()) TRAILS.add(id);
        else TRAILS.remove(id);
    }

    public static Spec spec(ResourceLocation id) {
        return SPECS.get(id);
    }

    static Spec color(ResourceLocation id, boolean trail) {
        trail |= isTrailEffect(id);
        Spec registered = spec(id);
        int fallback = defaultColor(id, trail);
        if (registered != null) {
            fallback = nonNeutral(rgb(registered.r(), registered.g(), registered.b()), fallback);
        }
        int configured = id == null ? -1 : AaapLightExtraBoost.color("aaa." + id, -1);
        int rgb = nonNeutral(configured, fallback);
        float strength = registered == null ? trail ? 1.03f : 1.19f : registered.intensity();
        float radius = registered == null ? trail ? 2.40f : 2.85f : registered.radiusPerSize();
        return new Spec(channel(rgb, 16), channel(rgb, 8), channel(rgb, 0), strength, radius, trail);
    }

    private static int defaultColor(ResourceLocation id, boolean trail) {
        if (id == null) return trail ? WARM_TRAIL : WARM_DEFAULT;
        String path = id.getPath();
        if (path.contains("parry") || path.contains("clash") || path.contains("zhenmie")
                || path.contains("zhen_mie") || path.contains("zhendao") || path.contains("zhen_dao")) {
            return ReactionVFX.guardLightColor(true);
        }
        if (path.equals("block") || path.startsWith("block_") || path.endsWith("_block")
                || path.contains("/block") || path.equals("guard") || path.startsWith("guard_")
                || path.endsWith("_guard") || path.contains("/guard")) {
            return ReactionVFX.guardLightColor(false);
        }
        if (isHydro(id)) return nonNeutral(AaapLightExtraBoost.hydroColor(), 0x40A0FF);
        if (path.contains("hyperbloom")) return 0xBCF64C;
        if (path.contains("burgeon") || path.contains("overload")) return 0xFF7045;
        if (path.contains("superconduct")) return 0x82B5FF;
        if (path.contains("cryo") || path.equals("ice") || path.startsWith("ice_")
                || path.endsWith("_ice") || path.contains("_ice_") || path.contains("/ice")) return 0x8EDFFF;
        if (path.contains("electro") || path.contains("lightning")) return 0xB078FF;
        if (path.contains("dendro") || path.contains("bloom")) return 0x8DF04A;
        if (path.contains("anemo") || path.contains("wind")) return 0x73E1CF;
        if (path.contains("geo") || path.contains("crystal")) return 0xE8B944;
        if (trail && id.getNamespace().equals("genshinerc") && path.equals("hit_fire_c01")) return WARM_TRAIL;
        if (path.contains("pyro") || path.contains("fire") || path.contains("flame")) return 0xFF813A;
        if (path.contains("murasama") || path.contains("muramasa")) return 0xFF673C;
        return trail ? WARM_TRAIL : WARM_DEFAULT;
    }

    static boolean isHydro(ResourceLocation id) {
        if (id == null) return false;
        String path = id.getPath();
        return path.contains("hydro") || path.contains("water") || path.contains("aqua") || path.equals("wet")
                || path.startsWith("wet_") || path.endsWith("_wet") || path.contains("/wet");
    }

    static boolean isTrailEffect(ResourceLocation id) {
        if (id == null) return false;
        if (TRAILS.contains(id)) return true;
        String path = id.getPath();
        return path.contains("trail") || path.contains("swing") || path.contains("sweep") || path.contains("slash");
    }

    static int rgb(float r, float g, float b) {
        return Math.round(255f * Mth.clamp(r, 0f, 1f)) << 16
                | Math.round(255f * Mth.clamp(g, 0f, 1f)) << 8
                | Math.round(255f * Mth.clamp(b, 0f, 1f));
    }

    static float channel(int rgb, int shift) {
        return (rgb >>> shift & 255) / 255f;
    }

    static boolean isNeutral(int rgb) {
        int r = rgb >>> 16 & 255;
        int g = rgb >>> 8 & 255;
        int b = rgb & 255;
        int high = Math.max(r, Math.max(g, b));
        int low = Math.min(r, Math.min(g, b));
        return high > 0 && (high - low) * 100 <= high * 9;
    }

    static int nonNeutral(int rgb, int fallback) {
        return rgb < 0 || isNeutral(rgb) ? fallback : rgb;
    }

    private static Spec tint(Spec spec, int rgb) {
        return new Spec(channel(rgb, 16), channel(rgb, 8), channel(rgb, 0),
                spec.intensity(), spec.radiusPerSize(), spec.isTrail());
    }

    public static void spawnCustom(ResourceLocation id, double x, double y, double z, float size,
                                   float duration, float fade) {
        if (id != null) spawnCustom(id, color(id, isTrailEffect(id)), x, y, z, size, duration, fade);
    }

    public static void spawnCustom(Spec spec, double x, double y, double z, float size,
                                   float duration, float fade) {
        spawnCustom(null, spec, x, y, z, size, duration, fade);
    }

    public static void spawnCustom(ResourceLocation id, Spec spec, double x, double y, double z, float size,
                                   float duration, float fade) {
        if (spec == null) return;
        if (id != null && spec.isTrail()) TRAILS.add(id);
        flash(id, spec, scale(id, spec.isTrail()), x, y, z, size, duration, fade);
    }

    public static void spawnCustom(Spec spec, AaapLightExtraBoost.Scale scale, double x, double y, double z, float size,
                                   float duration, float fade) {
        flash(null, spec, scale, x, y, z, size, duration, fade);
    }

    public static void guard(int entityId, boolean parry, Spec spec, AaapLightExtraBoost.Scale scale,
                             Vec3 position, float duration, float fade) {
        if (spec == null || position == null || !finite(position.x, position.y, position.z)) return;
        useLevel(Minecraft.getInstance().level);
        double now = currentTime();
        GUARDS.removeIf(entry -> entry.light().dead || now - entry.light().born > 2.0);
        for (var iterator = GUARDS.iterator(); iterator.hasNext();) {
            GuardFlash previous = iterator.next();
            boolean sameActor = entityId >= 0 && previous.entityId() >= 0
                    ? entityId == previous.entityId()
                    : previous.light().position.distanceToSqr(position) <= 7.30;
            if (!sameActor) continue;
            if (previous.entityId() >= 0 && entityId < 0) return;
            if (previous.entityId() >= 0 && previous.parry() && !parry) return;
            previous.light().dead = true;
            iterator.remove();
        }

        int fallback = ReactionVFX.guardLightColor(parry);
        String key = parry ? "reaction.parry" : "reaction.block";
        int rgb = nonNeutral(AaapLightExtraBoost.color(key, -1), fallback);
        Entry entry = flash(null, tint(spec, rgb), scale, position.x, position.y, position.z, 1f, duration, fade);
        if (entry != null) GUARDS.add(new GuardFlash(entityId, parry, entry));
    }

    private static Entry flash(ResourceLocation id, Spec spec, AaapLightExtraBoost.Scale scale,
                               double x, double y, double z, float size, float duration, float fade) {
        if (spec == null || spec.isTrail() || !Float.isFinite(duration) || duration <= 0f) return null;
        Entry entry = add(id, spec, scale, x, y, z, size);
        if (entry == null) return null;
        float seconds = Float.isFinite(fade) && fade > 0f ? fade : duration * 0.78f;
        entry.fadeWindow = Math.min(duration, Math.max(0.025f, seconds)) * 20.0;
        entry.ends = entry.born + duration * 20.0;
        return entry;
    }

    public static Handle attach(Spec spec, double x, double y, double z, float size) {
        return attach(null, spec, x, y, z, size);
    }

    public static Handle attach(ResourceLocation id, Spec spec, double x, double y, double z, float size) {
        if (spec == null) return null;
        if (id != null && spec.isTrail()) TRAILS.add(id);
        Entry entry = add(id, spec, scale(id, spec.isTrail()), x, y, z, size);
        return entry == null ? null : new Handle(entry);
    }

    private static AaapLightExtraBoost.Scale scale(ResourceLocation id, boolean trail) {
        var base = AaapLightExtraBoost.scale(trail ? "aaa.trail" : "aaa.instant");
        return id == null ? base : AaapLightExtraBoost.scale("aaa." + id, base);
    }

    private static Entry add(ResourceLocation id, Spec spec, AaapLightExtraBoost.Scale scale,
                             double x, double y, double z, float size) {
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null || !finite(x, y, z) || !Float.isFinite(size) || size <= 0f || scale == null) return null;
        useLevel(level);
        long tick = level.getGameTime();
        float partial = Minecraft.getInstance().getFrameTime();
        Entry entry = new Entry(id, spec, scale, tick + (double) Mth.clamp(partial, 0f, 1f),
                new Vec3(x, y, z), Math.min(8f, size));
        if (!spec.isTrail()) ACTIVE.add(entry);
        return entry;
    }

    static void collect(
            ClientLevel level,
            float partial,
            List<AaapLightRegistry.Light> lights
    ) {
        collect(level, partial, lights, null);
    }

    static void collect(
            ClientLevel level,
            float partial,
            List<AaapLightRegistry.Light> lights,
            Set<AaapLightRegistry.Light> dynamic
    ) {
        useLevel(level);
        double now = level.getGameTime() + (double) Mth.clamp(partial, 0f, 1f);
        float radiusScale = AaapLightExtraBoost.worldRadius() * AaapLightExtraBoost.getRadiusMultiplier(false);
        float powerScale = AaapLightExtraBoost.worldIntensity() * AaapLightExtraBoost.getIntensityMultiplier(false);
        for (var iterator = ACTIVE.iterator(); iterator.hasNext();) {
            Entry entry = iterator.next();
            if (entry.dead || now >= entry.ends) {
                entry.dead = true;
                iterator.remove();
                continue;
            }
            if (entry.size <= 0f) continue;
            if (entry.id != null && AaapEmitterLights.ownsNearby(entry.id, entry.position)) {
                entry.dead = true;
                iterator.remove();
                continue;
            }

            Spec spec = entry.spec;
            if (!entry.explicitColor && !entry.scale.reactionFlash() && isNeutral(rgb(spec.r(), spec.g(), spec.b()))) {
                spec = tint(spec, defaultColor(entry.id, false));
            }
            float radius = spec.radiusPerSize() * (float) Math.pow(entry.size, 0.68) * radiusScale * entry.scale.radius();
            float intensity = spec.intensity() * (float) Math.sqrt(entry.size) * powerScale * entry.scale.intensity();
            if (!Float.isFinite(radius) || !Float.isFinite(intensity) || radius <= 0f || intensity <= 0f) continue;

            if (entry.scale.reactionFlash() && Double.isFinite(entry.ends) && radius > REACTION_RADIUS_MAX) {
                intensity += (radius - REACTION_RADIUS_MAX) * REACTION_RADIUS_TO_INTENSITY;
                radius = REACTION_RADIUS_MAX;
            }

            double u = entry.fadeWindow > 0.0 ? Mth.clamp((entry.ends - now) / entry.fadeWindow, 0.0, 1.0) : 1.0;
            float fade = (float) (u * u * (3.0 - 2.0 * u));
            Vec3 at = entry.position;
            AaapLightRegistry.Light output =
                    new AaapLightRegistry.Light(
                            at.x,
                            at.y,
                            at.z,
                            radius,
                            0f,
                            spec.r(),
                            spec.g(),
                            spec.b(),
                            intensity * fade
                    );

            lights.add(output);

            if (dynamic != null && entry.dynamicPhotometry) {
                dynamic.add(output);
            }
        }
        GUARDS.removeIf(entry -> entry.light().dead || now - entry.light().born > 2.0);
    }

    private static double currentTime() {
        Minecraft mc = Minecraft.getInstance();
        return mc.level == null ? 0.0 : mc.level.getGameTime() + (double) Mth.clamp(mc.getFrameTime(), 0f, 1f);
    }

    private static boolean finite(double x, double y, double z) {
        return Double.isFinite(x) && Double.isFinite(y) && Double.isFinite(z);
    }

    private static void useLevel(ClientLevel level) {
        if (world == level) return;
        clear();
        world = level;
    }

    public static void clear() {
        ACTIVE.forEach(entry -> entry.dead = true);
        ACTIVE.clear();
        GUARDS.clear();
        world = null;
    }
}
