package com.dsp2.genshinerc.client.render.vfx.feature.light;

import com.dsp2.genshinerc.client.render.vfx.config.VFXConfig;
import com.mojang.logging.LogUtils;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraftforge.fml.loading.FMLPaths;

import java.io.IOException;
import java.io.StringReader;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.attribute.BasicFileAttributes;
import java.nio.file.attribute.FileTime;
import java.util.Map;
import java.util.Objects;
import java.util.Properties;

public final class AaapLightExtraBoost {
    public static float instantIntensity = 2.60f;
    public static float instantRadius = 1.60f;
    public static float trailExtraIntensity = 6.90f;
    public static float trailRadius = 2.25f;

    public record Scale(float intensity, float radius, boolean reactionFlash) {
        public Scale(float intensity, float radius) {
            this(intensity, radius, false);
        }
    }

    private record FileStamp(FileTime modified, long size) {}

    private static final Scale DEFAULT = new Scale(2.4f, 1.5f);
    private static final Scale WEAPON_TRAIL_DEFAULT = new Scale(1f, 1f);
    private static final float WEAPON_TRAIL_INTENSITY = 11f;
    private static final float WEAPON_TRAIL_RADIUS = 4.85f;
    private static final int HYDRO_DEFAULT = 0x40A0FF;

    public static final Map<String, Scale> TUNING = Map.ofEntries(
            Map.entry("reaction.overload", new Scale(6.05f, 1.08f)),
            Map.entry("reaction.superconduct", new Scale(3.08f, 2f)),
            Map.entry("reaction.crystallize", DEFAULT),
            Map.entry("reaction.bloom", new Scale(2.48f, 1.94f)),
            Map.entry("reaction.burgeon", new Scale(1.94f, 1.67f)),
            Map.entry("reaction.hyperbloom", new Scale(2.10f, 1.80f)),
            Map.entry("reaction.block", DEFAULT),
            Map.entry("reaction.parry", DEFAULT),
            Map.entry("reaction.swirl", DEFAULT),
            Map.entry("reaction.melt", DEFAULT),
            Map.entry("reaction.vaporize", DEFAULT),
            Map.entry("reaction.freeze", DEFAULT),
            Map.entry("reaction.shatter", DEFAULT),
            Map.entry("reaction.electro_pulse", DEFAULT),
            Map.entry("reaction.burning", DEFAULT),
            Map.entry("reaction.catalyze", DEFAULT),
            Map.entry("reaction.aggravate", DEFAULT),
            Map.entry("reaction.spread", DEFAULT),
            Map.entry("reaction.bloom_start", DEFAULT),
            Map.entry("reaction.shield_hit", DEFAULT),
            Map.entry("reaction.shield_break", DEFAULT),
            Map.entry("ambient.core", new Scale(3f, 1.34f)),
            Map.entry("ambient.missile", DEFAULT),
            Map.entry("ambient.shard", DEFAULT),
            Map.entry("ambient.shield", DEFAULT),
            Map.entry("ambient.electro_water", DEFAULT),
            Map.entry("ambient.electro_entity", DEFAULT),
            Map.entry("ambient.hydro", DEFAULT),
            Map.entry("aaa.instant", DEFAULT),
            Map.entry("aaa.trail", DEFAULT),
            Map.entry("aaa.emitter", DEFAULT),
            Map.entry("weapon.trail", WEAPON_TRAIL_DEFAULT)
    );

    private static volatile Properties overrides;
    private static volatile long nextPoll;
    private static FileStamp lastStamp;

    private AaapLightExtraBoost() {}

    public static float getIntensityMultiplier(boolean trail) {
        return instantIntensity * (trail ? trailExtraIntensity : 1f);
    }

    public static float getRadiusMultiplier(boolean trail) {
        return trail ? trailRadius : instantRadius;
    }

    public static float worldIntensity() {
        return Mth.clamp(VFXConfig.get().aaaLightIntensity / 2f, 0f, 5f);
    }

    public static float worldRadius() {
        return Mth.clamp(VFXConfig.get().aaaLightRadiusScale / 6f, 0.025f, 4f);
    }

    public static Scale scale(String key) {
        return scale(key, DEFAULT);
    }

    public static Scale scale(String key, Scale fallback) {
        Scale base = TUNING.getOrDefault(key, fallback);
        Properties values = values();
        return new Scale(number(values, key + ".intensity", base.intensity(), 64f),
                number(values, key + ".radius", base.radius(), 16f), isReactionFlash(key));
    }

    private static boolean isReactionFlash(String key) {
        return switch (key) {
            case "reaction.overload", "reaction.superconduct", "reaction.crystallize",
                 "reaction.bloom", "reaction.burgeon", "reaction.hyperbloom", "reaction.swirl",
                 "reaction.melt", "reaction.vaporize", "reaction.freeze", "reaction.shatter",
                 "reaction.electro_pulse", "reaction.burning", "reaction.catalyze",
                 "reaction.aggravate", "reaction.spread", "reaction.bloom_start" -> true;
            default -> key.startsWith("reaction.swirl.");
        };
    }

    public static int color(String key, int fallback) {
        Properties values = values();
        int rgb = readColor(values, key);
        if (rgb >= 0) return rgb;

        if (key.equals("ambient.hydro")) return fallback < 0 ? fallback : HYDRO_DEFAULT;
        if (key.startsWith("aaa.")) {
            ResourceLocation id = ResourceLocation.tryParse(key.substring(4));
            if (AaapTransientLights.isHydro(id)) {
                rgb = readColor(values, "ambient.hydro");
                if (rgb >= 0) return rgb;
            }
        }
        return fallback;
    }

    public static int hydroColor() {
        return color("ambient.hydro", HYDRO_DEFAULT);
    }

    public static AaapLightRegistry.Light weaponTrail(ResourceLocation id, double x, double y, double z, float life) {
        return weaponTrail(id, x, y, z, life, 0.05f);
    }

    public static AaapLightRegistry.Light weaponTrail(ResourceLocation id, double x, double y, double z,
                                                       float life, float particleScale) {
        var base = AaapTransientLights.color(id, true);
        int fallback = AaapTransientLights.rgb(base.r(), base.g(), base.b());
        int group = AaapTransientLights.nonNeutral(color("weapon.trail", -1), fallback);
        int rgb = id == null ? group : AaapTransientLights.nonNeutral(color("aaa." + id, -1), group);

        Scale tuning = scale("weapon.trail", WEAPON_TRAIL_DEFAULT);
        if (id != null) tuning = scale("aaa." + id, tuning);
        float size = Mth.clamp((float) Math.sqrt(particleScale / 0.05f), 0.85f, 1.35f);
        float radius = Math.min(9.0f, WEAPON_TRAIL_RADIUS * size * worldRadius() * tuning.radius());
        float intensity = Math.min(24f, WEAPON_TRAIL_INTENSITY
                * Mth.clamp(worldIntensity(), 0f, 1f) * tuning.intensity())
                * Mth.clamp(life, 0f, 1f);

        return new AaapLightRegistry.Light(x, y, z, radius, radius * 0.17f,
                AaapTransientLights.channel(rgb, 16), AaapTransientLights.channel(rgb, 8),
                AaapTransientLights.channel(rgb, 0), intensity);
    }

    private static Properties values() {
        long now = System.nanoTime();
        Properties current = overrides;
        if (current == null || now - nextPoll >= 0L) refresh(now, false);
        return overrides;
    }

    public static void reload() {
        refresh(System.nanoTime(), true);
    }

    private static synchronized void refresh(long now, boolean force) {
        if (!force && overrides != null && now - nextPoll < 0L) return;
        try {
            Path path = FMLPaths.CONFIGDIR.get().resolve("genshinerc-light.properties");
            BasicFileAttributes attributes = Files.readAttributes(path, BasicFileAttributes.class);
            FileStamp stamp = new FileStamp(attributes.lastModifiedTime(), attributes.size());
            if (!force && overrides != null && Objects.equals(lastStamp, stamp)) return;

            String content = Files.readString(path);
            if (!content.isEmpty() && content.charAt(0) == '\uFEFF') content = content.substring(1);
            Properties parsed = new Properties();
            try (var reader = new StringReader(content)) {
                parsed.load(reader);
            }

            for (String line : content.split("\\R")) {
                String text = line.stripLeading();
                if (!text.startsWith("aaa.")) continue;
                int equals = text.indexOf('=');
                int colon = text.indexOf(':');
                if (colon < 0 || equals <= colon || text.charAt(colon - 1) == '\\') continue;
                String key = text.substring(0, equals).stripTrailing();
                if (!key.endsWith(".color") && !key.endsWith(".intensity") && !key.endsWith(".radius")) continue;
                String escapedKey = key.substring(0, colon) + '\\' + key.substring(colon);
                try (var reader = new StringReader(escapedKey + text.substring(equals))) {
                    parsed.load(reader);
                }
            }

            lastStamp = stamp;
            overrides = parsed;
        } catch (NoSuchFileException absent) {
            lastStamp = null;
            overrides = new Properties();
        } catch (IOException | IllegalArgumentException ex) {
            if (overrides == null) overrides = new Properties();
            if (force) LogUtils.getLogger().warn("Could not read genshinerc-light.properties", ex);
        } finally {
            nextPoll = System.nanoTime() + 750_000_000L;
        }
    }

    private static int readColor(Properties values, String key) {
        String value = values.getProperty(key + ".color");
        if (value == null) return -1;
        value = value.strip();
        if (value.startsWith("#")) value = value.substring(1);
        else if (value.startsWith("0x") || value.startsWith("0X")) value = value.substring(2);
        if (value.length() != 6) return -1;
        try {
            return Integer.parseUnsignedInt(value, 16);
        } catch (NumberFormatException ignored) {
            return -1;
        }
    }

    private static float number(Properties values, String key, float fallback, float maximum) {
        String value = values.getProperty(key);
        if (value == null) return fallback;
        try {
            float parsed = Float.parseFloat(value.strip());
            return Float.isFinite(parsed) ? Mth.clamp(parsed, 0f, maximum) : fallback;
        } catch (NumberFormatException ignored) {
            return fallback;
        }
    }
}
