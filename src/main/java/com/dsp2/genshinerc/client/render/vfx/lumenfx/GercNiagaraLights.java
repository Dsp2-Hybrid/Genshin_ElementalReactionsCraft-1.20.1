package com.dsp2.genshinerc.client.render.vfx.lumenfx;

import com.dsp2.genshinerc.client.render.vfx.feature.light.AaapTransientLights;
import com.dsp2.genshinerc.client.render.vfx.lumenfx.post.GercNiagaraDrawPlan;
import com.dsp2.genshinerc.client.render.vfx.lumenfx.post.GercNiagaraStyle;
import com.dsp2.genshinerc.client.render.vfx.lumenfx.post.gpu.GercNiagaraGroupRouter;
import com.dsp2.genshinerc.client.render.vfx.lumenfx.post.gpu.GercNiagaraRenderReceipts;
import com.mojang.logging.LogUtils;
import net.minecraft.client.Minecraft;
import net.minecraft.world.phys.Vec3;
import org.slf4j.Logger;

import java.util.Objects;

public final class GercNiagaraLights {

    private static final Logger LOGGER =
            LogUtils.getLogger();

    private static final int MAX_ACTIVE_LIGHTS = 24;

    private static boolean enabled = true;

    private static int activeLights;

    private static long created;
    private static long released;
    private static long distanceSkipped;
    private static long nativeSkipped;
    private static long capacitySkipped;
    private static long failures;

    private final long instanceId;

    private final GercNiagaraRegistry.LightProfile profile;

    private final GercNiagaraRegistry.Effect definition;

    private AaapTransientLights.Handle light;

    private boolean faulted;

    private boolean closed;

    private float tintRed = 1f;
    private float tintGreen = 1f;
    private float tintBlue = 1f;

    private int lastColor = -1;

    private double born = Double.NaN;

    private float lastIntensity = -1f;
    private float lastRadius = -1f;

    private GercNiagaraLightDynamics.Evaluation lastEvaluation;

    public GercNiagaraLights(
            GercNiagaraRegistry.Effect definition
    ) {
        this(definition, -1L);
    }

    public GercNiagaraLights(
            GercNiagaraRegistry.Effect definition,
            long instanceId
    ) {
        this.definition = Objects.requireNonNull(
                definition
        );

        this.profile = definition.light();
        this.instanceId = instanceId;
    }

    public GercNiagaraLights(
            GercNiagaraRegistry.LightProfile profile
    ) {
        this.definition = null;
        this.instanceId = -1L;

        this.profile = Objects.requireNonNull(
                profile
        );
    }

    public static void setEnabled(boolean value) {
        enabled = value;
    }

    public static boolean enabled() {
        return enabled;
    }

    public static int activeCount() {
        return activeLights;
    }

    public void setTint(
            float red,
            float green,
            float blue
    ) {
        if (!Float.isFinite(red)
                || !Float.isFinite(green)
                || !Float.isFinite(blue)) {
            return;
        }

        tintRed = Math.max(0f, red);
        tintGreen = Math.max(0f, green);
        tintBlue = Math.max(0f, blue);
    }

    private static double currentTime() {
        Minecraft minecraft = Minecraft.getInstance();

        if (minecraft.level == null) {
            return 0.0;
        }

        return minecraft.level.getGameTime()
                + (double) minecraft.getFrameTime();
    }

    private GercNiagaraStyle.Profile resolveStyle() {
        if (definition == null
                || !GercNiagaraLightColors.followStyle()
                || !GercNiagaraStyle.available()) {
            return GercNiagaraStyle.builder();
        }

        GercNiagaraDrawPlan.Snapshot plan =
                GercNiagaraDrawPlan.current();

        if (!plan.mixed()) {
            return GercNiagaraStyle.appliedLightStyle();
        }

        if (!GercNiagaraGroupRouter.enabled()) {
            return GercNiagaraStyle.appliedLightStyle();
        }

        GercNiagaraRenderReceipts.Receipt receipt =
                GercNiagaraRenderReceipts.find(
                        instanceId,
                        definition.source()
                );

        if (receipt != null) {
            return GercNiagaraRenderReceipts.appliedStyle(
                    instanceId,
                    definition.source()
            );
        }

        return GercNiagaraStyle.appliedLightStyle();
    }

    private int resolveColor(
            GercNiagaraStyle.Profile style
    ) {
        if (definition == null) {
            return profile.rgb() & 0xFFFFFF;
        }

        return GercNiagaraLightColors.resolve(
                definition,
                tintRed,
                tintGreen,
                tintBlue,
                style
        );
    }

    private GercNiagaraLightColors.Sample sample() {
        return definition == null
                ? null
                : GercNiagaraLightColors.inspect(
                        definition
                );
    }

    private boolean nativeLightActive() {
        return definition != null
                && instanceId > 0L
                && GercNiagaraNativeLights.shouldSuppress(
                        instanceId,
                        definition.source()
                );
    }

    private void checkHandle() {
        if (light == null || light.alive()) {
            return;
        }

        light = null;

        lastColor = -1;
        lastIntensity = -1f;
        lastRadius = -1f;

        activeLights = Math.max(
                0,
                activeLights - 1
        );
    }

    public void update(Vec3 position) {
        if (closed || faulted) {
            return;
        }

        if (!enabled || !profile.enabled()) {
            release(0.12f);
            return;
        }

        if (!finite(position)) {
            return;
        }

        try {
            checkHandle();

            double now = currentTime();

            if (!Double.isFinite(born)
                    || now < born) {
                born = now;
            }

            if (nativeLightActive()) {
                nativeSkipped++;

                if (light != null) {
                    light.setPhotometry(
                            0f,
                            profile.radius()
                    );

                    release(0.025f);
                }

                return;
            }

            GercNiagaraStyle.Profile style =
                    resolveStyle();

            GercNiagaraLightColors.Sample sample =
                    sample();

            GercNiagaraLightDynamics.Evaluation evaluation =
                    GercNiagaraLightDynamics.evaluate(
                            profile,
                            definition,
                            sample,
                            style,
                            position,
                            now - born
                    );

            lastEvaluation = evaluation;

            if (evaluation.distanceGain() <= 0.0001f) {
                distanceSkipped++;
                release(0.12f);
                return;
            }

            if (profile.size() <= 0f
                    || profile.intensity() <= 0f
                    || profile.radius() <= 0f) {
                release(0.1f);
                return;
            }

            if (light == null
                    && activeLights >= MAX_ACTIVE_LIGHTS) {
                capacitySkipped++;
                return;
            }

            int rgb = resolveColor(style);

            float intensity =
                    rgb == 0
                            ? 0f
                            : evaluation.intensity();

            float radius = evaluation.radius();

            if (light == null) {
                if (intensity <= 0.0001f
                        || radius <= 0.0001f) {
                    return;
                }

                AaapTransientLights.Spec spec =
                        new AaapTransientLights.Spec(
                                ((rgb >>> 16) & 255) / 255f,
                                ((rgb >>> 8) & 255) / 255f,
                                (rgb & 255) / 255f,
                                intensity,
                                radius,
                                false
                        );

                light = AaapTransientLights.attach(
                        spec,
                        position.x,
                        position.y,
                        position.z,
                        profile.size()
                );

                if (light == null) {
                    return;
                }

                activeLights++;
                created++;

                lastColor = -1;
                lastIntensity = -1f;
                lastRadius = -1f;
            }

            if (lastColor != rgb) {
                light.setExplicitColor(rgb);
                lastColor = rgb;
            }

            if (Math.abs(lastIntensity - intensity) > 0.0001f
                    || Math.abs(lastRadius - radius) > 0.0001f) {
                light.setPhotometry(
                        intensity,
                        radius
                );

                lastIntensity = intensity;
                lastRadius = radius;
            }

            light.moveTo(
                    position.x,
                    position.y,
                    position.z
            );

            light.setSize(
                    profile.size()
            );

        } catch (RuntimeException | LinkageError error) {
            faulted = true;
            failures++;

            release(0.1f);

            LOGGER.error(
                    "[GERC-Niagara] Dynamic light V2.1 update failed",
                    error
            );
        }
    }

    public GercNiagaraLightDynamics.Evaluation evaluation() {
        return lastEvaluation;
    }

    public boolean active() {
        return !closed
                && !faulted
                && light != null
                && light.alive();
    }

    public void close() {
        if (closed) {
            return;
        }

        closed = true;

        release(
                profile.fadeSeconds()
        );
    }

    private void release(float seconds) {
        AaapTransientLights.Handle previous = light;

        light = null;

        lastColor = -1;
        lastIntensity = -1f;
        lastRadius = -1f;

        if (previous == null) {
            return;
        }

        activeLights = Math.max(
                0,
                activeLights - 1
        );

        released++;

        try {
            previous.release(seconds);
        } catch (RuntimeException | LinkageError error) {
            LOGGER.warn(
                    "[GERC-Niagara] Cannot release dynamic light",
                    error
            );
        }
    }

    private static boolean finite(Vec3 value) {
        return value != null
                && Double.isFinite(value.x)
                && Double.isFinite(value.y)
                && Double.isFinite(value.z);
    }

    public static String status() {
        return "enabled=" + enabled
                + " active=" + activeLights
                + "/" + MAX_ACTIVE_LIGHTS
                + " created=" + created
                + " released=" + released
                + " distanceSkipped=" + distanceSkipped
                + " nativeSkipped=" + nativeSkipped
                + " capacitySkipped=" + capacitySkipped
                + " failures=" + failures;
    }
}
