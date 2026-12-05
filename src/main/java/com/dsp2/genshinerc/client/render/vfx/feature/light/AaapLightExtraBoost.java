package com.dsp2.genshinerc.client.render.vfx.feature.light;

import com.dsp2.genshinerc.client.render.vfx.config.VFXConfig;
import com.mojang.logging.LogUtils;
import net.minecraft.util.Mth;
import net.minecraftforge.fml.loading.FMLPaths;

import java.io.IOException;
import java.nio.file.Files;
import java.util.Map;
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

    private static final Scale DEFAULT = new Scale(2.4f, 1.5f);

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
            Map.entry("aaa.emitter", DEFAULT)
    );

    private static volatile Properties overrides;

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
        if (overrides == null) reload();
        Properties values = overrides;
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
        if (overrides == null) reload();
        String value = overrides.getProperty(key + ".color");
        if (value == null) return fallback;
        value = value.trim();
        if (value.startsWith("#")) value = value.substring(1);
        else if (value.startsWith("0x") || value.startsWith("0X")) value = value.substring(2);
        if (value.length() != 6) return fallback;
        try {
            return Integer.parseUnsignedInt(value, 16);
        } catch (NumberFormatException ignored) {
            return fallback;
        }
    }

    public static void reload() {
        Properties values = new Properties();
        var file = FMLPaths.CONFIGDIR.get().resolve("genshinerc-light.properties");
        if (Files.isRegularFile(file)) {
            try (var reader = Files.newBufferedReader(file)) {
                values.load(reader);
            } catch (IOException | IllegalArgumentException ex) {
                LogUtils.getLogger().warn("Could not read genshinerc-light.properties", ex);
                values.clear();
            }
        }
        overrides = values;
    }

    private static float number(Properties values, String key, float fallback, float maximum) {
        String value = values.getProperty(key);
        if (value == null) return fallback;
        try {
            float parsed = Float.parseFloat(value.trim());
            return Float.isFinite(parsed) ? Mth.clamp(parsed, 0f, maximum) : fallback;
        } catch (NumberFormatException ignored) {
            return fallback;
        }
    }

    public static int hydroColor() {
        return color("ambient.hydro", 0x40A0FF);
    }
}
