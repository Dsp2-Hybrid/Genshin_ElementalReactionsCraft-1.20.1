package com.dsp2.genshinerc.client.render.vfx.lumenfx;

import com.dsp2.genshinerc.client.render.vfx.lumenfx.post.GercNiagaraStyle;
import com.dsp2.genshinerc.client.render.vfx.lumenfx.post.GercNiagaraStyle.Param;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;

import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;

public final class GercNiagaraLightColors {

    public enum Origin {
        MANUAL,
        USER_COLOR,
        COLOR_CURVE,
        EMISSIVE,
        TEXTURE,
        FALLBACK
    }

    public record Sample(
            int rgb,
            Origin origin,
            float confidence,
            float hdrPeak
    ) {
        public Sample(
                int rgb,
                Origin origin,
                float confidence
        ) {
            this(
                    rgb,
                    origin,
                    confidence,
                    1f
            );
        }

        public Sample {
            rgb &= 0xFFFFFF;

            Objects.requireNonNull(origin);

            if (!Float.isFinite(confidence)) {
                confidence = 0f;
            }

            if (!Float.isFinite(hdrPeak)
                    || hdrPeak < 0f) {
                hdrPeak = 1f;
            }

            confidence = Mth.clamp(
                    confidence,
                    0f,
                    1f
            );

            hdrPeak = Mth.clamp(
                    hdrPeak,
                    0f,
                    65504f
            );
        }

        public boolean hdr() {
            return hdrPeak > 1f;
        }

        public String hex() {
            return String.format("#%06X", rgb);
        }
    }

    private static final Map<ResourceLocation, Integer> MANUAL =
            new ConcurrentHashMap<>();

    private static volatile Map<ResourceLocation, Sample> assets =
            Map.of();

    private static volatile boolean automatic = true;

    private static volatile boolean followStyle = true;

    private static volatile boolean followTint = true;

    private GercNiagaraLightColors() {
    }

    public static void register(
            ResourceLocation effect,
            int rgb
    ) {
        MANUAL.put(
                Objects.requireNonNull(effect),
                rgb & 0xFFFFFF
        );
    }

    public static void remove(ResourceLocation effect) {
        if (effect != null) {
            MANUAL.remove(effect);
        }
    }

    public static void clearManual() {
        MANUAL.clear();
    }

    public static void setAutomatic(boolean value) {
        automatic = value;
    }

    public static boolean automatic() {
        return automatic;
    }

    public static void setFollowStyle(boolean value) {
        followStyle = value;
    }

    public static boolean followStyle() {
        return followStyle;
    }

    public static void setFollowTint(boolean value) {
        followTint = value;
    }

    public static boolean followTint() {
        return followTint;
    }

    static void publish(
            Map<ResourceLocation, Sample> values
    ) {
        assets = Map.copyOf(values);
    }

    public static int cachedCount() {
        return assets.size();
    }

    public static Sample cached(ResourceLocation source) {
        return source == null ? null : assets.get(source);
    }

    public static Sample inspect(
            GercNiagaraRegistry.Effect definition
    ) {
        Integer override = MANUAL.get(definition.id());

        if (override == null) {
            override = MANUAL.get(definition.source());
        }

        if (override != null) {
            return new Sample(
                    override,
                    Origin.MANUAL,
                    1f
            );
        }

        if (automatic) {
            Sample sample = assets.get(definition.source());

            if (sample != null) {
                return sample;
            }
        }

        return new Sample(
                definition.light().rgb(),
                Origin.FALLBACK,
                0f
        );
    }

    public static int resolve(
            GercNiagaraRegistry.Effect definition,
            float tintRed,
            float tintGreen,
            float tintBlue
    ) {
        return resolve(
                definition,
                tintRed,
                tintGreen,
                tintBlue,
                GercNiagaraStyle.appliedLightStyle()
        );
    }

    public static int resolve(
            GercNiagaraRegistry.Effect definition,
            float tintRed,
            float tintGreen,
            float tintBlue,
            GercNiagaraStyle.Profile appliedStyle
    ) {
        Integer manual = MANUAL.get(definition.id());

        if (manual == null) {
            manual = MANUAL.get(definition.source());
        }

        if (manual != null) {
            return manual;
        }

        int base = definition.light().rgb() & 0xFFFFFF;

        if (automatic) {
            Sample sample = assets.get(definition.source());

            if (sample != null) {
                base = sample.rgb();
            }
        }

        GercNiagaraStyle.Profile style =
                followStyle && appliedStyle != null
                        ? appliedStyle
                        : GercNiagaraStyle.builder();

        if ((!followTint
                || (tintRed == 1f
                && tintGreen == 1f
                && tintBlue == 1f))
                && style.neutral()) {
            return base;
        }

        float red = ((base >>> 16) & 255) / 255f;
        float green = ((base >>> 8) & 255) / 255f;
        float blue = (base & 255) / 255f;

        if (followTint) {
            red *= safeTint(tintRed);
            green *= safeTint(tintGreen);
            blue *= safeTint(tintBlue);
        }

        float peak = Math.max(red, Math.max(green, blue));

        if (peak <= 0.000001f) {
            return 0;
        }

        red /= peak;
        green /= peak;
        blue /= peak;

        if (style.neutral()) {
            return pack(red, green, blue);
        }

        float hue = style.get(Param.HUE);

        if (Math.abs(hue) > 0.0001f) {
            double angle = Math.toRadians(hue);

            float c = (float) Math.cos(angle);

            float s = (float) Math.sin(angle) * 0.577350269f;

            float gray = (red + green + blue)
                    * (1f - c) / 3f;

            float r = red * c + (blue - green) * s + gray;
            float g = green * c + (red - blue) * s + gray;
            float b = blue * c + (green - red) * s + gray;

            red = Math.max(0f, r);
            green = Math.max(0f, g);
            blue = Math.max(0f, b);
        }

        float temperature = style.get(Param.TEMPERATURE);
        float tint = style.get(Param.TINT);

        red *= 1f + temperature * 0.35f;
        green *= 1f + tint * 0.25f;
        blue *= 1f - temperature * 0.35f;

        float luminance = luma(red, green, blue);

        float range = Math.max(red, Math.max(green, blue))
                - Math.min(red, Math.min(green, blue));

        float vibrance = 1f + style.get(Param.VIBRANCE)
                * (1f - Mth.clamp(range, 0f, 1f));

        red = mix(luminance, red, vibrance);
        green = mix(luminance, green, vibrance);
        blue = mix(luminance, blue, vibrance);

        float contrast = style.get(Param.CONTRAST);

        red = Math.max(0f, (red - 0.5f) * contrast + 0.5f);
        green = Math.max(0f, (green - 0.5f) * contrast + 0.5f);
        blue = Math.max(0f, (blue - 0.5f) * contrast + 0.5f);

        float gamma = style.get(Param.GAMMA);

        if (Math.abs(gamma - 1f) > 0.0001f) {
            float exponent = 1f / Math.max(gamma, 0.05f);

            red = (float) Math.pow(red, exponent);
            green = (float) Math.pow(green, exponent);
            blue = (float) Math.pow(blue, exponent);
        }

        float mono = style.get(Param.MONO);

        if (mono > 0f) {
            float gray = luma(red, green, blue);

            red = mix(red, gray, mono);
            green = mix(green, gray, mono);
            blue = mix(blue, gray, mono);
        }

        float sepia = style.get(Param.SEPIA);

        if (sepia > 0f) {
            float r = red * 0.393f
                    + green * 0.769f
                    + blue * 0.189f;

            float g = red * 0.349f
                    + green * 0.686f
                    + blue * 0.168f;

            float b = red * 0.272f
                    + green * 0.534f
                    + blue * 0.131f;

            red = mix(red, r, sepia);
            green = mix(green, g, sepia);
            blue = mix(blue, b, sepia);
        }

        float invert = style.get(Param.INVERT);

        if (invert > 0f) {
            red = mix(red, Math.max(0f, 1f - red), invert);
            green = mix(green, Math.max(0f, 1f - green), invert);
            blue = mix(blue, Math.max(0f, 1f - blue), invert);
        }

        float posterize = style.get(Param.POSTERIZE);

        if (posterize >= 2f) {
            float levels = Math.max(2f, (float) Math.floor(posterize)) - 1f;

            red = Math.round(red * levels) / levels;
            green = Math.round(green * levels) / levels;
            blue = Math.round(blue * levels) / levels;
        }

        float high = Math.max(red, Math.max(green, blue));

        if (!Float.isFinite(high) || high <= 0.000001f) {
            return 0;
        }

        return pack(
                red / high,
                green / high,
                blue / high
        );
    }

    private static float safeTint(float value) {
        return Float.isFinite(value)
                ? Mth.clamp(value, 0f, 64f)
                : 1f;
    }

    private static float luma(
            float red,
            float green,
            float blue
    ) {
        return red * 0.2126f
                + green * 0.7152f
                + blue * 0.0722f;
    }

    private static float mix(
            float first,
            float second,
            float amount
    ) {
        return first + (second - first) * amount;
    }

    static int pack(
            float red,
            float green,
            float blue
    ) {
        return Math.round(Mth.clamp(red, 0f, 1f) * 255f) << 16
                | Math.round(Mth.clamp(green, 0f, 1f) * 255f) << 8
                | Math.round(Mth.clamp(blue, 0f, 1f) * 255f);
    }
}
