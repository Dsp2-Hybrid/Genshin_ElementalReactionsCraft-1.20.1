package com.dsp2.genshinerc.client.render.vfx.lumenfx;

import com.dsp2.genshinerc.client.render.vfx.lumenfx.mesh.GercSweptGlow;
import java.util.EnumMap;
import java.util.Objects;

/** Client-thread controls shared by the EF material and Niagara renderer material instances. */
public final class GercVesperMaterial {
    public enum Layer {
        BASE("VesperBase", .93f, 1.07f, .94f, .46f),
        ECHO("VesperEcho", .79f, .84f, .89f, .31f),
        SPARK("VesperSpark", 1.06f, 1.19f, .93f, 4.1f),
        DUST("VesperDust", .84f, .93f, .78f, 2.3f),
        STREAK("VesperStreak", .97f, 1.08f, .86f, 3.5f),
        HELIX("VesperHelix", .91f, .91f, .68f, .64f),
        // Procedural mesh channels stay local to the EF replay, not Niagara user variables.
        PRISM("VesperPrism", 1.05f, 1.13f, .95f, 2.7f),
        CRESCENT("VesperCrescent", .98f, 1.07f, .86f, 3.1f),
        WISP("VesperWisp", .91f, 1.01f, .88f, 3.6f),
        NOVA("VesperNova", 1.13f, 1.18f, .96f, 5.1f);

        public final String uniform;
        public final String variable;
        private final Settings defaults;

        Layer(String uniform, float gain, float packGain, float opacity, float speed) {
            this.uniform = uniform;
            this.variable = "User." + uniform;
            this.defaults = new Settings(gain, packGain, opacity, speed, 1f);
        }
    }

    /** Glow weights the emission pass only. Native post chains are configured via GercNiagaraPostApi. */
    public record Settings(float gain, float packGain, float opacity, float speed, float glow) {
        public Settings {
            if (!(gain >= 0 && gain <= 2 && packGain >= 0 && packGain <= 2 && opacity >= 0 && opacity <= 1.4f
                    && speed >= -8 && speed <= 8 && glow >= 0 && glow <= 2)) {
                throw new IllegalArgumentException("Invalid Vesper layer settings");
            }
        }
        public float gain(boolean pack) { return pack ? packGain : gain; }
    }

    // Only these four uniforms exist on the approved Niagara accents system.
    static final java.util.List<Layer> ACCENT_LAYERS =
            java.util.List.of(Layer.SPARK, Layer.DUST, Layer.STREAK, Layer.HELIX);

    private static final EnumMap<Layer, Settings> OVERRIDES = new EnumMap<>(Layer.class);
    private static long revision;

    private GercVesperMaterial() {}

    private static final GercSweptGlow.Profile DAY = scattering(.91f);
    private static final GercSweptGlow.Profile PACK = scattering(.57f);
    private static GercSweptGlow.Profile day = DAY, pack = PACK;

    private static GercSweptGlow.Profile scattering(float strength) {
        return GercSweptGlow.builder().intensity(strength).radius(1.72f).threshold(.225f)
                .tint(.84f,.915f,1f).with(GercSweptGlow.Param.HALO,.78f)
                .with(GercSweptGlow.Param.VEIL,.58f).with(GercSweptGlow.Param.KNEE,.22f)
                .with(GercSweptGlow.Param.PROTECTION,1.27f).with(GercSweptGlow.Param.SATURATION,1.16f);
    }

    public static GercSweptGlow.Profile bloom(boolean shaderpack) { return shaderpack ? pack : day; }
    public static void setBloom(boolean shaderpack, GercSweptGlow.Profile profile) {
        Objects.requireNonNull(profile);
        if (shaderpack) pack=profile; else day=profile;
    }
    public static void resetBloom() { day=DAY; pack=PACK; }

    public static Settings get(Layer layer) { return OVERRIDES.getOrDefault(layer, layer.defaults); }
    public static void set(Layer layer, Settings value) {
        Objects.requireNonNull(layer);
        Objects.requireNonNull(value);
        if ((layer == Layer.BASE || layer == Layer.ECHO) && Math.abs(value.speed()) > 2f)
            throw new IllegalArgumentException("Ribbon speed exceeds the UE material range [-2, 2]");
        OVERRIDES.put(layer, value);
        revision++;
    }
    public static void reset(Layer layer) {
        if (OVERRIDES.remove(Objects.requireNonNull(layer)) != null) revision++;
    }
    static long revision() { return revision; }
}
