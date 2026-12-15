package com.dsp2.genshinerc.client.render.vfx.feature.light;

import net.minecraft.util.Mth;

public final class GercLocalAirScattering {

    private static boolean enabled = true;
    private static boolean shaderpackEnabled;

    private static float density = 0.065f;
    private static float rainBoost = 0.45f;
    private static float daylightSuppression = 0.55f;
    private static float maximumDistance = 40f;

    private static long evaluations;
    private static long active;
    private static long shaderpackSkipped;

    private GercLocalAirScattering() {
    }

    public static float evaluate(
            boolean shaderpack,
            double distanceSquared,
            float ambient,
            float rain
    ) {
        evaluations++;

        if (!enabled || density <= 0f) {
            return 0f;
        }

        if (shaderpack && !shaderpackEnabled) {
            shaderpackSkipped++;
            return 0f;
        }

        if (!Double.isFinite(distanceSquared)
                || distanceSquared < 0.0
                || distanceSquared >= maximumDistance * maximumDistance) {
            return 0f;
        }

        float distance = (float) Math.sqrt(distanceSquared);

        float t = Mth.clamp(
                (distance - maximumDistance * 0.45f)
                        / (maximumDistance * 0.55f),
                0f,
                1f
        );

        float lod = 1f - t * t * (3f - 2f * t);

        float daylight = 1f
                - Mth.clamp(ambient, 0f, 1f)
                * daylightSuppression;

        float weather = 1f
                + Mth.clamp(rain, 0f, 1f)
                * rainBoost;

        float result = density * lod * daylight * weather;

        if (!Float.isFinite(result) || result <= 0.00001f) {
            return 0f;
        }

        active++;

        return Mth.clamp(result, 0f, 0.65f);
    }

    public static void setEnabled(boolean value) {
        enabled = value;
    }

    public static void setShaderpackEnabled(boolean value) {
        shaderpackEnabled = value;
    }

    public static void set(String name, float value) {
        if (!Float.isFinite(value)) {
            return;
        }

        switch (name) {
            case "density" ->
                    density = Mth.clamp(value, 0f, 0.65f);
            case "rain" ->
                    rainBoost = Mth.clamp(value, 0f, 2f);
            case "daylight" ->
                    daylightSuppression = Mth.clamp(value, 0f, 1f);
            case "distance" ->
                    maximumDistance = Mth.clamp(value, 4f, 128f);
            default ->
                    throw new IllegalArgumentException(name);
        }
    }

    public static void reset() {
        enabled = true;
        shaderpackEnabled = false;
        density = 0.065f;
        rainBoost = 0.45f;
        daylightSuppression = 0.55f;
        maximumDistance = 40f;
    }

    public static String status() {
        return "enabled=" + enabled
                + " shaderpack=" + shaderpackEnabled
                + " density=" + density
                + " rain=" + rainBoost
                + " daylight=" + daylightSuppression
                + " distance=" + maximumDistance
                + " evaluated=" + evaluations
                + " active=" + active
                + " shaderpackSkipped=" + shaderpackSkipped;
    }
}
