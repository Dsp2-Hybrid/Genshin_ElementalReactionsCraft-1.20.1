package com.dsp2.genshinerc.client.render.vfx.lumenfx;

import com.kltyton.lumenfx.api.client.EffectHandle;
import com.kltyton.lumenfx.api.client.VfxEffects;
import com.mojang.logging.LogUtils;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.slf4j.Logger;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicLong;

public final class GercNiagaraRuntime {

    private static final Logger LOGGER = LogUtils.getLogger();

    private static final AtomicLong IDS = new AtomicLong();

    private static final Map<Long, Instance> ACTIVE =
            new LinkedHashMap<>();

    private static final Map<EffectHandle, Instance> BY_HANDLE =
            new java.util.IdentityHashMap<>();

    private static final int MAX_INSTANCES = 96;

    private static String lastStopReason = "NONE";

    private static long totalCreated;
    private static long totalStopped;
    private static long totalInvalidated;
    private static long totalFailures;

    private GercNiagaraRuntime() {
    }

    public enum Channel {
        PREVIEW,
        COMBAT,
        GAMEPLAY
    }

    public enum EndReason {
        USER,
        TIMEOUT,
        HANDLE_INVALID,
        HANDLE_STOPPING,
        WORLD_CHANGE,
        ENTITY_REMOVED,
        ATTACK_FINISHED,
        REPLACED,
        UPDATE_FAILED,
        LOGOUT,
        RESOURCE_RELOAD
    }

    public static final class Instance implements AutoCloseable {

        private final long id;
        private final ClientLevel level;
        private final GercNiagaraRegistry.Effect definition;
        private final EffectHandle handle;
        private final Channel channel;
        private final GercNiagaraLights lights;

        private Vec3 position;
        private Vec3 bladeLightPosition;
        private Entity attachedEntity;
        private Vec3 attachedOffset = Vec3.ZERO;

        private int age;
        private boolean closed;
        private EndReason endReason;

        private Instance(
                long id,
                ClientLevel level,
                GercNiagaraRegistry.Effect definition,
                EffectHandle handle,
                Channel channel,
                Vec3 position
        ) {
            this.id = id;
            this.level = level;
            this.definition = definition;
            this.handle = handle;
            this.channel = channel;
            this.position = position;
            this.lights = new GercNiagaraLights(
                    definition,
                    id
            );
        }

        public long id() {
            return id;
        }


        public EffectHandle effectHandle() {
            return handle;
        }

        public int age() {
            return age;
        }

        public Channel channel() {
            return channel;
        }

        public ClientLevel level() {
            return level;
        }

        public Vec3 position() {
            return position;
        }

        public GercNiagaraRegistry.Effect definition() {
            return definition;
        }

        public EndReason endReason() {
            return endReason;
        }

        public boolean alive() {
            return !closed
                    && handle.isAlive()
                    && !handle.stopping();
        }

        public boolean stopping() {
            return closed || handle.stopping();
        }

        public void setPosition(Vec3 value) {
            if (closed || !finite(value)) {
                return;
            }

            position = value;

            bladeLightPosition = null;


            handle.setPose(
                    EffectHandle.Pose.at(value)
            );

            lights.update(value);
        }

        public void setPose(EffectHandle.Pose pose) {
            if (closed || pose == null) {
                return;
            }

            handle.setPose(pose);
        }

        public void setBladeSegment(
                Vec3 bladeStart,
                Vec3 bladeEnd
        ) {
            if (closed || !finite(bladeStart) || !finite(bladeEnd)) {
                return;
            }

            if (bladeStart.distanceToSqr(bladeEnd) < 1.0E-10D) {
                setPosition(bladeStart);
                return;
            }

            handle.setBladeSegment(
                    bladeStart,
                    bladeEnd
            );

            position = bladeStart.lerp(bladeEnd, 0.5D);

            bladeLightPosition =
                    bladeStart.lerp(
                            bladeEnd,
                            0.62D
                    );

            lights.update(
                    bladeLightPosition
            );
        }

        public void clearBladeSegment() {
            if (!closed) {
                bladeLightPosition = null;
                handle.clearBladeSegment();
            }
        }

        public void setColor(
                float red,
                float green,
                float blue,
                float alpha
        ) {
            if (!closed
                    && Float.isFinite(red)
                    && Float.isFinite(green)
                    && Float.isFinite(blue)
                    && Float.isFinite(alpha)) {
                handle.setColor(red, green, blue, alpha);
                lights.setTint(red, green, blue);
            }
        }

        public void setParameter(
                String name,
                float value
        ) {
            if (!closed
                    && name != null
                    && !name.isBlank()
                    && Float.isFinite(value)) {
                handle.setParameter(name, value);
            }
        }

        /** Named Niagara runtime_parameters bound to the renderer's MaterialInstance uniform block. */
        public void setRendererVector(String variable, float x, float y, float z, float w) {
            if (variable == null || !variable.startsWith("User.") || variable.length() == 5
                    || !Float.isFinite(x) || !Float.isFinite(y) || !Float.isFinite(z) || !Float.isFinite(w))
                throw new IllegalArgumentException("Invalid Niagara renderer vector");
            if (!closed) handle.setParameter(variable, EffectHandle.ParameterValue.ofFloats(x, y, z, w));
        }

        /** Replaces all four material lanes for this instance, never a global preset. */
        public void setTrailLook(GercTrailLook look) {
            if (definition() != GercNiagaraRegistry.ELECTRIC_TRAIL)
                throw new IllegalArgumentException("Unsupported emitter layout");
            setMaterialParameters(look.sparks(), look.arcs(), look.ribbon(), look.astral() ? -72f : -71f);
        }

        public void setMaterialParameters(
                float x,
                float y,
                float z,
                float w
        ) {
            if (!closed
                    && Float.isFinite(x)
                    && Float.isFinite(y)
                    && Float.isFinite(z)
                    && Float.isFinite(w)) {
                handle.setMaterialParameters(x, y, z, w);
            }
        }

        public void attach(
                Entity entity,
                Vec3 offset
        ) {
            Objects.requireNonNull(entity);

            if (entity.level() != level) {
                throw new IllegalArgumentException(
                        "Attached entity is in a different level"
                );
            }

            this.attachedEntity = entity;
            this.attachedOffset = offset == null ? Vec3.ZERO : offset;

            setPosition(
                    entity.position().add(attachedOffset)
            );
        }

        public void detach() {
            attachedEntity = null;
            attachedOffset = Vec3.ZERO;
        }

        private void tick() {
            if (closed) {
                return;
            }

            Minecraft minecraft = Minecraft.getInstance();

            if (minecraft.level != level || minecraft.player == null) {
                stop(EndReason.WORLD_CHANGE);
                return;
            }

            if (!handle.isAlive()) {
                totalInvalidated++;
                stop(EndReason.HANDLE_INVALID);
                return;
            }

            if (handle.stopping()) {
                stop(EndReason.HANDLE_STOPPING);
                return;
            }

            age++;

            if (definition.durationTicks() > 0
                    && age >= definition.durationTicks()) {
                stop(EndReason.TIMEOUT);
                return;
            }

            if (attachedEntity != null) {
                if (attachedEntity.isRemoved()
                        || attachedEntity.level() != level
                        || !attachedEntity.isAlive()) {
                    stop(EndReason.ENTITY_REMOVED);
                    return;
                }

                setPosition(
                        attachedEntity.position().add(attachedOffset)
                );
            } else {
                lights.update(
                        bladeLightPosition == null
                                ? position
                                : bladeLightPosition
                );
            }
        }

        public void stopEmission() {
            stop(EndReason.USER);
        }

        public void stop(EndReason reason) {
            if (closed) {
                return;
            }

            com.dsp2.genshinerc.client.render.vfx.lumenfx.post.gpu.GercNiagaraTailProfiles.retain(
                    this,
                    reason
            );

            closed = true;
            endReason = reason;

            ACTIVE.remove(id);

            synchronized (BY_HANDLE) {
                if (BY_HANDLE.get(handle) == this) {
                    BY_HANDLE.remove(handle);
                }
            }

            GercNiagaraNativeLights.forget(id);

            com.dsp2.genshinerc.client.render.vfx.lumenfx.post.gpu.GercNiagaraRenderReceipts.forget(
                    id
            );


            totalStopped++;

            lastStopReason =
                    "#" + id + " "
                            + definition.id()
                            + " "
                            + reason
                            + " age=" + age;

            if (channel == Channel.PREVIEW
                    || reason == EndReason.UPDATE_FAILED
                    || reason == EndReason.HANDLE_INVALID) {
                LOGGER.info(
                        "[GERC-Niagara] STOP {}",
                        lastStopReason
                );
            }

            try {
                lights.close();
            } finally {
                try {
                    handle.close();
                } catch (RuntimeException | LinkageError error) {
                    LOGGER.warn(
                            "[GERC-Niagara] Handle close failed, id={}",
                            id,
                            error
                    );
                }
            }
        }

        @Override
        public void close() {
            stopEmission();
        }
    }

    public static boolean registered(
            GercNiagaraRegistry.Effect definition
    ) {
        return VfxEffects.hasEffect(definition.source());
    }

    public static Instance spawn(
            GercNiagaraRegistry.Effect definition,
            ClientLevel level,
            Vec3 position
    ) {
        return spawn(
                definition,
                level,
                position,
                Channel.GAMEPLAY
        );
    }

    public static Instance spawn(
            GercNiagaraRegistry.Effect definition,
            ClientLevel level,
            Vec3 position,
            Channel channel
    ) {
        Objects.requireNonNull(definition);
        Objects.requireNonNull(level);
        Objects.requireNonNull(channel);

        Minecraft minecraft = Minecraft.getInstance();

        if (!minecraft.isSameThread()) {
            throw new IllegalStateException(
                    "Niagara effects must be created on the client thread"
            );
        }

        if (minecraft.level != level || !finite(position)) {
            return null;
        }

        if (ACTIVE.size() >= MAX_INSTANCES) {
            return null;
        }

        if (!registered(definition)) {
            return null;
        }

        EffectHandle handle = VfxEffects.spawn(
                level,
                definition.source(),
                position,
                System.nanoTime()
        );

        if (handle == null) {
            return null;
        }

        long id = IDS.incrementAndGet();

        Instance instance = new Instance(
                id,
                level,
                definition,
                handle,
                channel,
                position
        );

        com.dsp2.genshinerc.client.render.vfx.lumenfx.post.gpu.GercNiagaraTailProfiles.onSpawn(
                handle
        );

        ACTIVE.put(id, instance);

        synchronized (BY_HANDLE) {
            BY_HANDLE.put(handle, instance);
        }


        totalCreated++;

        try {
            instance.lights.update(position);
        } catch (RuntimeException | LinkageError error) {
            instance.stop(EndReason.UPDATE_FAILED);
            throw error;
        }

        if (channel == Channel.PREVIEW) {
            LOGGER.info(
                    "[GERC-Niagara] START #{} {} source={}",
                    id,
                    definition.id(),
                    definition.source()
            );
        }

        return instance;
    }

    public static Instance attach(
            GercNiagaraRegistry.Effect definition,
            Entity entity,
            Vec3 offset
    ) {
        Objects.requireNonNull(entity);

        if (!(entity.level() instanceof ClientLevel level)) {
            return null;
        }

        Vec3 actualOffset = offset == null ? Vec3.ZERO : offset;

        Instance instance = spawn(
                definition,
                level,
                entity.position().add(actualOffset)
        );

        if (instance != null) {
            try {
                instance.attach(entity, actualOffset);
            } catch (RuntimeException | LinkageError error) {
                instance.stop(EndReason.UPDATE_FAILED);
                throw error;
            }
        }

        return instance;
    }

    public static Instance get(long id) {
        return ACTIVE.get(id);
    }


    public static Instance findByHandle(
            EffectHandle handle
    ) {
        if (handle == null) {
            return null;
        }

        synchronized (BY_HANDLE) {
            return BY_HANDLE.get(handle);
        }
    }

    public static long instanceId(
            EffectHandle handle
    ) {
        Instance instance = findByHandle(handle);

        return instance == null
                ? -1L
                : instance.id();
    }

    public static int indexedHandleCount() {
        synchronized (BY_HANDLE) {
            return BY_HANDLE.size();
        }
    }

    public static List<Instance> instances() {
        return List.copyOf(ACTIVE.values());
    }

    public static int count() {
        return ACTIVE.size();
    }

    public static int count(Channel channel) {
        int count = 0;

        for (Instance instance : ACTIVE.values()) {
            if (instance.channel == channel) {
                count++;
            }
        }

        return count;
    }

    public static void tick() {
        if (ACTIVE.isEmpty()) {
            return;
        }

        Minecraft minecraft = Minecraft.getInstance();

        if (minecraft.isPaused()) {
            return;
        }

        for (Instance instance : new ArrayList<>(ACTIVE.values())) {
            try {
                instance.tick();
            } catch (RuntimeException | LinkageError error) {
                totalFailures++;

                LOGGER.error(
                        "[GERC-Niagara] Instance update failed, id={}",
                        instance.id(),
                        error
                );

                instance.stop(EndReason.UPDATE_FAILED);
            }
        }
    }

    public static void stopChannel(
            Channel channel,
            EndReason reason
    ) {
        for (Instance instance : new ArrayList<>(ACTIVE.values())) {
            if (instance.channel == channel) {
                instance.stop(reason);
            }
        }
    }

    public static void stopAll(EndReason reason) {
        for (Instance instance : new ArrayList<>(ACTIVE.values())) {
            instance.stop(reason);
        }

        if (reason == EndReason.LOGOUT
                || reason == EndReason.WORLD_CHANGE
                || reason == EndReason.RESOURCE_RELOAD) {
            com.dsp2.genshinerc.client.render.vfx.lumenfx.post.gpu.GercNiagaraTailProfiles.clear();

            com.dsp2.genshinerc.client.render.vfx.lumenfx.post.gpu.GercNiagaraGpuOwners.clear();

            com.dsp2.genshinerc.client.render.vfx.lumenfx.post.GercNiagaraDrawPlan.clear();

            com.dsp2.genshinerc.client.render.vfx.lumenfx.post.gpu.GercNiagaraRenderReceipts.clear();
        }
    }

    public static String lastStopReason() {
        return lastStopReason;
    }

    public static String statistics() {
        return "active=" + ACTIVE.size()
                + " created=" + totalCreated
                + " stopped=" + totalStopped
                + " invalid=" + totalInvalidated
                + " failures=" + totalFailures;
    }

    private static boolean finite(Vec3 value) {
        return value != null
                && Double.isFinite(value.x)
                && Double.isFinite(value.y)
                && Double.isFinite(value.z);
    }
}
