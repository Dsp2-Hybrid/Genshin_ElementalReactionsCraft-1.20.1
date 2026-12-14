package com.dsp2.genshinerc.client.render.vfx.lumenfx;

import com.dsp2.genshinerc.client.render.vfx.feature.light.AaapTransientLights;
import com.mojang.logging.LogUtils;
import net.minecraft.world.phys.Vec3;
import org.slf4j.Logger;

import java.util.Objects;

public final class GercNiagaraLights {

    private static final Logger LOGGER = LogUtils.getLogger();

    private static final int MAX_ACTIVE_LIGHTS = 24;

    private static boolean enabled = true;

    private static int activeLights;

    private final GercNiagaraRegistry.LightProfile profile;

    private final GercNiagaraRegistry.Effect definition;

    private AaapTransientLights.Handle light;

    private boolean faulted;

    private boolean closed;

    private float tintRed = 1f;

    private float tintGreen = 1f;

    private float tintBlue = 1f;

    private int lastColor = -1;

    public GercNiagaraLights(
            GercNiagaraRegistry.Effect definition
    ) {
        this.definition = Objects.requireNonNull(definition);
        this.profile = definition.light();
    }

    public GercNiagaraLights(
            GercNiagaraRegistry.LightProfile profile
    ) {
        this.definition = null;
        this.profile = Objects.requireNonNull(profile);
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

    private int resolveColor() {
        if (definition == null) {
            return profile.rgb() & 0xFFFFFF;
        }

        return GercNiagaraLightColors.resolve(
                definition,
                tintRed,
                tintGreen,
                tintBlue
        );
    }

    public void update(Vec3 position) {
        if (closed || faulted) {
            return;
        }

        if (!enabled || !profile.enabled()) {
            release(0.12F);
            return;
        }

        if (!finite(position)) {
            return;
        }

        try {
            if (light != null && !light.alive()) {
                light = null;
                lastColor = -1;
                activeLights = Math.max(0, activeLights - 1);
            }

            if (light == null && activeLights >= MAX_ACTIVE_LIGHTS) {
                return;
            }

            int rgb = resolveColor();

            if (light == null) {
                AaapTransientLights.Spec spec =
                        new AaapTransientLights.Spec(
                                ((rgb >>> 16) & 255) / 255.0F,
                                ((rgb >>> 8) & 255) / 255.0F,
                                (rgb & 255) / 255.0F,
                                profile.intensity(),
                                profile.radius(),
                                false
                        );

                light = AaapTransientLights.attach(
                        spec,
                        position.x,
                        position.y,
                        position.z,
                        profile.size()
                );

                if (light != null) {
                    activeLights++;
                    lastColor = -1;
                }
            }

            if (light != null) {
                if (lastColor != rgb) {
                    light.setExplicitColor(rgb);
                    lastColor = rgb;
                }

                light.moveTo(
                        position.x,
                        position.y,
                        position.z
                );

                light.setSize(profile.size());
            }

        } catch (RuntimeException | LinkageError error) {
            faulted = true;

            release(0.1F);

            LOGGER.error(
                    "[GERC-Niagara] Dynamic light update failed",
                    error
            );
        }
    }

    public void close() {
        if (closed) {
            return;
        }

        closed = true;

        release(profile.fadeSeconds());
    }

    private void release(float seconds) {
        AaapTransientLights.Handle previous = light;

        light = null;

        lastColor = -1;

        if (previous == null) {
            return;
        }

        activeLights = Math.max(0, activeLights - 1);

        try {
            previous.release(seconds);
        } catch (RuntimeException | LinkageError error) {
            LOGGER.warn(
                    "[GERC-Niagara] Dynamic light release failed",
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
}
