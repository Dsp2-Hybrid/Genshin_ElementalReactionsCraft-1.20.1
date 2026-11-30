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
    public static float instantIntensity = 0.7f;
    public static float instantRadius = 1.25f;
    public static float trailExtraIntensity = 0.7f;
    public static float trailRadius = 0.9f;

    public record Scale(float intensity, float radius) {}

    private static final Scale DEFAULT = new Scale(1f, 1f);
    public static final Map<String, Scale> TUNING = Map.ofEntries(
            Map.entry("reaction.overload", new Scale(1.04f, 1.08f)),
            Map.entry("reaction.superconduct", new Scale(0.92f, 0.96f)),
            Map.entry("reaction.crystallize", new Scale(0.90f, 0.94f)),
            Map.entry("reaction.bloom", new Scale(1.03f, 1.02f)),
            Map.entry("reaction.burgeon", new Scale(1.05f, 1.04f)),
            Map.entry("reaction.hyperbloom", new Scale(1.00f, 1.01f)),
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
            Map.entry("ambient.core", new Scale(0.90f, 0.87f)),
            Map.entry("ambient.missile", DEFAULT),
            Map.entry("ambient.shard", new Scale(0.91f, 0.90f)),
            Map.entry("ambient.shield", DEFAULT),
            Map.entry("ambient.electro_water", DEFAULT),
            Map.entry("ambient.electro_entity", DEFAULT),
            Map.entry("aaa.genshinerc:hit_fire_c01", new Scale(0.85f, 0.90f)),
            Map.entry("aaa.instant", DEFAULT),
            Map.entry("aaa.trail", DEFAULT)
    );

    private static volatile Properties overrides;

    private AaapLightExtraBoost() {}

    public static float getIntensityMultiplier(boolean isTrail) {
        return isTrail ? instantIntensity * trailExtraIntensity : instantIntensity;
    }

    public static float getRadiusMultiplier(boolean isTrail) {
        return isTrail ? trailRadius : instantRadius;
    }

    public static float worldIntensity() {
        return Mth.clamp(VFXConfig.get().aaaLightIntensity * 0.5f, 0f, 5f);
    }

    public static float worldRadius() {
        return Mth.clamp(VFXConfig.get().aaaLightRadiusScale / 6f, 0.025f, 4f);
    }

    public static Scale scale(String key) {
        return scale(key, TUNING.getOrDefault(key, DEFAULT));
    }

    public static Scale scale(String key, Scale fallback) {
        Scale base = TUNING.getOrDefault(key, fallback);
        Properties properties = overrides;
        if (properties == null) {
            reload();
            properties = overrides;
        }
        return new Scale(number(properties, key + ".intensity", base.intensity()),
                number(properties, key + ".radius", base.radius()));
    }

    public static void reload() {
        Properties properties = new Properties();
        var file = FMLPaths.CONFIGDIR.get().resolve("genshinerc-light.properties");
        if (Files.isRegularFile(file)) {
            try (var reader = Files.newBufferedReader(file)) {
                properties.load(reader);
            } catch (IOException | IllegalArgumentException ex) {
                LogUtils.getLogger().warn("Could not load genshinerc-light.properties", ex);
                properties.clear();
            }
        }
        overrides = properties;
    }

    private static float number(Properties properties, String key, float fallback) {
        String value = properties.getProperty(key);
        if (value == null) return fallback;
        try {
            float parsed = Float.parseFloat(value.trim());
            return Float.isFinite(parsed) ? Mth.clamp(parsed, 0f, 4f) : fallback;
        } catch (NumberFormatException ex) {
            return fallback;
        }
    }
}
