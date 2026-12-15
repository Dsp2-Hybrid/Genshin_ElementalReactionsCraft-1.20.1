package com.dsp2.genshinerc.client.render.vfx.lumenfx;

import com.dsp2.genshinerc.client.render.vfx.lumenfx.post.GercNiagaraStyle;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

public final class GercNiagaraLightDynamics {

    public record Evaluation(
            float intensity,
            float radius,
            float hdrGain,
            float pulseGain,
            float exposureGain,
            float distanceGain,
            float lifecycleGain
    ) {
        public boolean visible() {
            return intensity > 0.0001f
                    && radius > 0.0001f
                    && distanceGain > 0.0001f;
        }
    }

    private static final float REFERENCE_HDR_PEAK = 25f;

    private static final float MIN_HDR_GAIN = 0.55f;
    private static final float MAX_HDR_GAIN = 1.85f;

    private static final double TWO_PI =
            Math.PI * 2.0;

    private static final double LOG_TWO =
            Math.log(2.0);

    private static boolean hdrEnabled = true;

    private static boolean pulseEnabled = true;

    private static boolean exposureEnabled = true;

    private static boolean distanceEnabled = true;

    private static float fullDistance = 16f;

    private static float cutoffDistance = 48f;

    private GercNiagaraLightDynamics() {
    }

    public static void setHdrEnabled(boolean value) {
        hdrEnabled = value;
    }

    public static void setPulseEnabled(boolean value) {
        pulseEnabled = value;
    }

    public static void setExposureEnabled(boolean value) {
        exposureEnabled = value;
    }

    public static void setDistanceEnabled(boolean value) {
        distanceEnabled = value;
    }

    public static void setDistances(
            float full,
            float cutoff
    ) {
        if (!Float.isFinite(full)
                || !Float.isFinite(cutoff)
                || full < 0f
                || cutoff <= full) {
            throw new IllegalArgumentException(
                    "Invalid Niagara light distances"
            );
        }

        fullDistance = Mth.clamp(
                full,
                0f,
                240f
        );

        cutoffDistance = Mth.clamp(
                cutoff,
                fullDistance + 1f,
                256f
        );
    }

    public static float hdrGain(float peak) {
        if (!hdrEnabled
                || !Float.isFinite(peak)
                || peak <= 1f) {
            return 1f;
        }

        double ratio =
                (1.0 + peak)
                        / (1.0 + REFERENCE_HDR_PEAK);

        float gain = (float) (
                1.0 + 0.16
                        * Math.log(ratio)
                        / LOG_TWO
        );

        gain = Mth.clamp(
                gain,
                MIN_HDR_GAIN,
                MAX_HDR_GAIN
        );

        float weight = smooth(
                1f,
                5f,
                peak
        );

        return Mth.lerp(
                weight,
                1f,
                gain
        );
    }

    public static float timeSeconds() {
        Minecraft minecraft = Minecraft.getInstance();

        if (minecraft.level == null) {
            return 0f;
        }

        return (
                minecraft.level.getGameTime() % 72000L
                        + minecraft.getFrameTime()
        ) / 20f;
    }

    public static float pulseGain(
            GercNiagaraStyle.Profile style
    ) {
        if (!pulseEnabled
                || style == null
                || style.neutral()) {
            return 1f;
        }

        float amount = Mth.clamp(
                style.get(
                        GercNiagaraStyle.Param.PULSE
                ),
                0f,
                1f
        );

        if (amount <= 0.001f) {
            return 1f;
        }

        float speed = style.get(
                GercNiagaraStyle.Param.PULSE_SPEED
        );

        if (!Float.isFinite(speed)) {
            return 1f;
        }

        float pulse = (float) (
                0.5 + 0.5
                        * Math.sin(
                                timeSeconds()
                                        * speed
                                        * TWO_PI
                        )
        );

        return Mth.lerp(
                amount,
                1f,
                pulse
        );
    }

    public static float exposureGain(
            GercNiagaraStyle.Profile style
    ) {
        if (!exposureEnabled
                || style == null
                || style.neutral()) {
            return 1f;
        }

        float stops = style.get(
                GercNiagaraStyle.Param.EXPOSURE
        );

        if (!Float.isFinite(stops)) {
            return 1f;
        }

        return Mth.clamp(
                (float) Math.pow(
                        2.0,
                        stops * 0.35
                ),
                0.25f,
                2.5f
        );
    }

    public static float distanceGain(
            Vec3 position
    ) {
        if (!distanceEnabled) {
            return 1f;
        }

        Minecraft minecraft = Minecraft.getInstance();

        if (minecraft.level == null
                || minecraft.player == null
                || position == null) {
            return 0f;
        }

        var camera =
                minecraft.gameRenderer.getMainCamera();

        Vec3 eye = camera.isInitialized()
                ? camera.getPosition()
                : minecraft.player.getEyePosition();

        double distanceSquared =
                eye.distanceToSqr(position);

        if (!Double.isFinite(distanceSquared)) {
            return 0f;
        }

        if (distanceSquared
                <= fullDistance * fullDistance) {
            return 1f;
        }

        if (distanceSquared
                >= cutoffDistance * cutoffDistance) {
            return 0f;
        }

        float distance =
                (float) Math.sqrt(distanceSquared);

        return 1f - smooth(
                fullDistance,
                cutoffDistance,
                distance
        );
    }

    public static float lifecycleGain(
            double ageTicks,
            GercNiagaraRegistry.Kind kind
    ) {
        if (!Double.isFinite(ageTicks)) {
            return 1f;
        }

        if (kind == GercNiagaraRegistry.Kind.INSTANT
                || kind == GercNiagaraRegistry.Kind.WEAPON_TRAIL) {
            return 1f;
        }

        float age = (float) Math.max(
                0.0,
                ageTicks
        );

        return Mth.lerp(
                smooth(0f, 2.5f, age),
                0.35f,
                1f
        );
    }

    public static Evaluation evaluate(
            GercNiagaraRegistry.LightProfile profile,
            GercNiagaraRegistry.Effect definition,
            GercNiagaraLightColors.Sample sample,
            GercNiagaraStyle.Profile style,
            Vec3 position,
            double ageTicks
    ) {
        float distance = distanceGain(position);

        float hdr = 1f;

        if (sample != null
                && sample.origin()
                == GercNiagaraLightColors.Origin.USER_COLOR
                && sample.hdr()) {
            hdr = hdrGain(sample.hdrPeak());
        }

        float pulse = pulseGain(style);

        float exposure = exposureGain(style);

        float lifecycle = definition == null
                ? 1f
                : lifecycleGain(
                        ageTicks,
                        definition.kind()
                );

        float power =
                profile.intensity()
                        * hdr
                        * exposure
                        * pulse
                        * lifecycle
                        * distance;

        float radiusGain =
                (float) Math.pow(
                        Math.max(
                                0.0,
                                hdr * exposure
                        ),
                        0.20
                );

        radiusGain = Mth.clamp(
                radiusGain,
                0.75f,
                1.35f
        );

        float radius =
                profile.radius()
                        * radiusGain
                        * Mth.lerp(
                                distance,
                                0.65f,
                                1f
                        );

        if (!Float.isFinite(power)) {
            power = 0f;
        }

        if (!Float.isFinite(radius)) {
            radius = 0f;
        }

        return new Evaluation(
                Mth.clamp(power, 0f, 32f),
                Mth.clamp(radius, 0f, 32f),
                hdr,
                pulse,
                exposure,
                distance,
                lifecycle
        );
    }

    private static float smooth(
            float lower,
            float upper,
            float value
    ) {
        float t = Mth.clamp(
                (value - lower)
                        / (upper - lower),
                0f,
                1f
        );

        return t * t * (3f - 2f * t);
    }

    public static void reset() {
        hdrEnabled = true;
        pulseEnabled = true;
        exposureEnabled = true;
        distanceEnabled = true;
        fullDistance = 16f;
        cutoffDistance = 48f;
    }

    public static String status() {
        return "hdr=" + hdrEnabled
                + " pulse=" + pulseEnabled
                + " exposure=" + exposureEnabled
                + " lod=" + distanceEnabled
                + " distance=" + fullDistance
                + ".." + cutoffDistance
                + " reference=" + REFERENCE_HDR_PEAK;
    }
}
