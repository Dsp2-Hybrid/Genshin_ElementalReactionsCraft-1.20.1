package com.dsp2.genshinerc.client.render.vfx.lumenfx;

import com.dsp2.genshinerc.client.render.vfx.lumenfx.post.gpu.GercNiagaraGpuOwners;
import com.kltyton.lumenfx.effect.render.light.ParticleLight;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Mod.EventBusSubscriber(
        modid = "genshinerc",
        value = Dist.CLIENT,
        bus = Mod.EventBusSubscriber.Bus.FORGE
)
public final class GercNiagaraNativeLights {

    public record Observation(
            long instanceId,
            ResourceLocation source,
            long primitive,
            int count,
            float peak,
            float radius,
            long observedAt
    ) {
    }

    private static final Map<Long, Observation> OBSERVED =
            new HashMap<>();

    private static final long DEFAULT_HOLD =
            180_000_000L;

    private static final long RETENTION =
            2_000_000_000L;

    private static volatile boolean enabled = true;

    private static volatile long holdNanos = DEFAULT_HOLD;

    private static long observations;

    private static long emittedLights;

    private static long suppressed;

    private static long rejected;

    private static int cleanupTicks;

    private GercNiagaraNativeLights() {
    }

    public static void setEnabled(boolean value) {
        enabled = value;
    }

    public static boolean enabled() {
        return enabled;
    }

    public static void setHoldMilliseconds(int milliseconds) {
        holdNanos = Math.max(
                0L,
                Math.min(
                        1000L,
                        milliseconds
                )
        ) * 1_000_000L;
    }

    public static synchronized void observe(
            GercNiagaraGpuOwners.Owner owner,
            List<?> lights,
            int first
    ) {
        if (owner == null
                || lights == null
                || first < 0
                || first >= lights.size()) {
            return;
        }

        int count = 0;

        float peak = 0f;
        float radius = 0f;

        long primitive = 0L;

        for (int i = first; i < lights.size(); i++) {
            Object object = lights.get(i);

            if (!(object instanceof ParticleLight light)) {
                continue;
            }

            if (!valid(light)) {
                rejected++;
                continue;
            }

            Vec3 color = light.color();

            float nextPeak = (float) Math.max(
                    color.x,
                    Math.max(
                            color.y,
                            color.z
                    )
            );

            peak = Math.max(
                    peak,
                    nextPeak
            );

            radius = Math.max(
                    radius,
                    light.radius()
            );

            primitive = light.sourcePrimitive();

            count++;
        }

        if (count == 0) {
            return;
        }

        observations++;
        emittedLights += count;

        OBSERVED.put(
                owner.instanceId(),
                new Observation(
                        owner.instanceId(),
                        owner.source(),
                        primitive,
                        count,
                        peak,
                        radius,
                        System.nanoTime()
                )
        );
    }

    private static boolean valid(
            ParticleLight light
    ) {
        if (!Float.isFinite(light.radius())
                || light.radius() <= 0.001f) {
            return false;
        }

        Vec3 position = light.position();
        Vec3 color = light.color();

        if (!finite(position) || !finite(color)) {
            return false;
        }

        double peak = Math.max(
                color.x,
                Math.max(
                        color.y,
                        color.z
                )
        );

        if (peak <= 0.00001
                || peak > Float.MAX_VALUE) {
            return false;
        }

        return Float.isFinite(light.diffuseScale())
                && light.diffuseScale() > 0.0001f;
    }

    private static boolean finite(Vec3 value) {
        return value != null
                && Double.isFinite(value.x)
                && Double.isFinite(value.y)
                && Double.isFinite(value.z);
    }

    public static synchronized boolean shouldSuppress(
            long instanceId,
            ResourceLocation source
    ) {
        if (!enabled
                || instanceId <= 0L
                || source == null) {
            return false;
        }

        Observation observation =
                OBSERVED.get(instanceId);

        if (observation == null
                || !source.equals(observation.source())) {
            return false;
        }

        long elapsed =
                System.nanoTime()
                        - observation.observedAt();

        if (elapsed < 0L || elapsed > holdNanos) {
            return false;
        }

        suppressed++;

        return true;
    }

    public static synchronized Observation observation(
            long instanceId
    ) {
        return OBSERVED.get(instanceId);
    }

    public static synchronized void forget(
            long instanceId
    ) {
        OBSERVED.remove(instanceId);
    }

    public static synchronized void clear() {
        OBSERVED.clear();
    }

    public static synchronized String status() {
        return "enabled=" + enabled
                + " tracked=" + OBSERVED.size()
                + " observations=" + observations
                + " emitted=" + emittedLights
                + " suppressed=" + suppressed
                + " rejected=" + rejected
                + " holdMs=" + holdNanos / 1_000_000L;
    }

    @SubscribeEvent
    public static void tick(
            TickEvent.ClientTickEvent event
    ) {
        if (event.phase != TickEvent.Phase.END) {
            return;
        }

        if (++cleanupTicks < 20) {
            return;
        }

        cleanupTicks = 0;

        long now = System.nanoTime();

        synchronized (GercNiagaraNativeLights.class) {
            OBSERVED.entrySet().removeIf(entry -> {
                long elapsed =
                        now - entry.getValue().observedAt();

                return elapsed < 0L
                        || elapsed > RETENTION
                        || GercNiagaraRuntime.get(
                                entry.getKey()
                        ) == null;
            });
        }
    }

    @SubscribeEvent
    public static void logout(
            ClientPlayerNetworkEvent.LoggingOut event
    ) {
        clear();

        cleanupTicks = 0;
    }
}
