package com.dsp2.genshinerc.client.render.vfx.lumenfx.water;

import net.minecraft.util.Mth;

public final class GercNiagaraWaterSettings {

    private static boolean enabled = true;

    private static boolean specular = true;

    private static boolean reflection = true;

    private static boolean waves = true;

    private static float strength = 0.85f;

    private static float reflectionStrength = 0.45f;

    private static float roughness = 0.23f;

    private static float waveAmplitude = 0.035f;

    private static float waveSpeed = 1f;

    private static float distance = 32f;

    private static float depthTolerance = 0.10f;

    private static int maximumLights = 8;

    private static int maximumSurfaces = 512;

    private static int debugMode;

    private static String state = "IDLE";

    private static long draws;

    private static long frames;

    private static long failures;

    private static int lastLights;

    private static int lastSurfaces;

    private GercNiagaraWaterSettings() {
    }

    public static boolean enabled() {
        return enabled;
    }

    public static void setEnabled(boolean value) {
        enabled = value;

        GercNiagaraWaterCache.setEnabled(value);

        if (!value) {
            debugMode = 0;
            state = "DISABLED";
        }
    }

    public static void setToggle(
            String name,
            boolean value
    ) {
        switch (name) {
            case "specular" -> specular = value;
            case "reflection" -> reflection = value;
            case "waves" -> waves = value;
            default -> throw new IllegalArgumentException(name);
        }
    }

    public static void set(
            String name,
            float value
    ) {
        if (!Float.isFinite(value)) {
            return;
        }

        switch (name) {
            case "strength" ->
                    strength = Mth.clamp(value, 0f, 4f);

            case "reflectionStrength" ->
                    reflectionStrength = Mth.clamp(value, 0f, 4f);

            case "roughness" ->
                    roughness = Mth.clamp(value, 0.04f, 1f);

            case "waveAmplitude" ->
                    waveAmplitude = Mth.clamp(value, 0f, 0.25f);

            case "waveSpeed" ->
                    waveSpeed = Mth.clamp(value, 0f, 8f);

            case "distance" ->
                    distance = Mth.clamp(value, 4f, 48f);

            case "depthTolerance" ->
                    depthTolerance = Mth.clamp(value, 0.005f, 0.5f);

            case "lights" ->
                    maximumLights = Mth.clamp(
                            Math.round(value),
                            1,
                            8
                    );

            case "surfaces" ->
                    maximumSurfaces = Mth.clamp(
                            Math.round(value),
                            16,
                            1024
                    );

            default ->
                    throw new IllegalArgumentException(name);
        }
    }

    public static float strength() {
        return specular ? strength : 0f;
    }

    public static float reflectionStrength() {
        return reflection ? reflectionStrength : 0f;
    }

    public static float roughness() {
        return roughness;
    }

    public static float waveAmplitude() {
        return waves ? waveAmplitude : 0f;
    }

    public static float waveSpeed() {
        return waveSpeed;
    }

    public static float distance() {
        return distance;
    }

    public static float depthTolerance() {
        return depthTolerance;
    }

    public static int maximumLights() {
        return maximumLights;
    }

    public static int maximumSurfaces() {
        return maximumSurfaces;
    }

    public static int debugMode() {
        return debugMode;
    }

    public static void debug(int mode) {
        debugMode = Mth.clamp(mode, 0, 3);
    }

    public static void skipped(String reason) {
        state = reason;
        lastLights = 0;
        lastSurfaces = 0;
    }

    public static void rendered(
            int lights,
            int surfaces,
            int drawCount
    ) {
        frames++;
        draws += drawCount;

        lastLights = lights;
        lastSurfaces = surfaces;

        state = "RENDERED";
    }

    public static void failed() {
        failures++;
        state = "FAILED";
    }

    public static void reset() {
        enabled = true;
        specular = true;
        reflection = true;
        waves = true;

        strength = 0.85f;
        reflectionStrength = 0.45f;
        roughness = 0.23f;
        waveAmplitude = 0.035f;
        waveSpeed = 1f;
        distance = 32f;
        depthTolerance = 0.10f;

        maximumLights = 8;
        maximumSurfaces = 512;

        debugMode = 0;

        GercNiagaraWaterCache.setEnabled(true);

        state = "RESET";
    }

    public static String status() {
        return "enabled=" + enabled
                + " state=" + state
                + " lights=" + lastLights
                + " surfaces=" + lastSurfaces
                + " frames=" + frames
                + " draws=" + draws
                + " failures=" + failures
                + " specular=" + specular
                + " reflection=" + reflection
                + " waves=" + waves
                + " intensity=" + strength
                + " reflectionStrength=" + reflectionStrength
                + " roughness=" + roughness
                + " wave=" + waveAmplitude
                + " speed=" + waveSpeed
                + " distance=" + distance
                + " debug=" + debugMode;
    }
}
