package com.dsp2.genshinerc.client.render.vfx.lumenfx;

import com.dsp2.genshinerc.client.render.vfx.feature.light.AaapTransientLights;
import com.mojang.logging.LogUtils;
import net.minecraft.world.phys.Vec3;
import org.slf4j.Logger;

public final class GercNiagaraLights {

    private static final Logger LOGGER = LogUtils.getLogger();

    private static boolean enabled = true;

    private static final int MAX_ACTIVE_LIGHTS = 24;

    private static int activeLights;

    private final GercNiagaraRegistry.LightProfile profile;

    private AaapTransientLights.Handle light;

    private boolean faulted;
    private boolean closed;

    public GercNiagaraLights(
            GercNiagaraRegistry.LightProfile profile
    ) {
        this.profile = profile;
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
                activeLights = Math.max(0, activeLights - 1);
            }

            if (light == null) {
                if (activeLights >= MAX_ACTIVE_LIGHTS) {
                    return;
                }

                int rgb = profile.rgb();

                AaapTransientLights.Spec spec =
                        new AaapTransientLights.Spec(
                                ((rgb >> 16) & 255) / 255.0F,
                                ((rgb >> 8) & 255) / 255.0F,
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
                }
            }

            if (light != null) {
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