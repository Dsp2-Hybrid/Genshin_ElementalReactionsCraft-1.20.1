package com.dsp2.genshinerc.client.effect.lumenfx;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.RegisterClientCommandsEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.slf4j.Logger;
import com.mojang.logging.LogUtils;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;

@SuppressWarnings({"deprecation", "removal"})
@Mod.EventBusSubscriber(
        modid = "genshinerc",
        value = Dist.CLIENT,
        bus = Mod.EventBusSubscriber.Bus.FORGE
)
public final class LumenFxPreviewClient {
    private static final Logger LOGGER = LogUtils.getLogger();

    private static final ResourceLocation EFFECT =
            new ResourceLocation(
                    "genshinerc",
                    "effects/ns_slashtrail_electric_mc"
            );

    private static final ResourceLocation JSON =
            new ResourceLocation(
                    "genshinerc",
                    "lumenfx/effects/effects/ns_slashtrail_electric_mc.json"
            );

    private static final String API_CLASS =
            "com.kltyton.lumenfx.api.client.VfxEffects";

    private static final String HANDLE_CLASS =
            "com.kltyton.lumenfx.api.client.EffectHandle";

    private static final String POSE_CLASS =
            "com.kltyton.lumenfx.api.client.EffectHandle$Pose";

    private static final int PLAY_TICKS = 60;
    private static final int FOLLOW_TICKS = 400;
    private static final int SWING_TICKS = 24;

    private static Api api;
    private static Session active;

    private LumenFxPreviewClient() {
    }

    private enum Mode {
        PLAY,
        FOLLOW,
        SWING
    }

    private static final class Session {
        private final ClientLevel level;
        private final Object handle;
        private final Mode mode;
        private final Vec3 origin;
        private final Vec3 forward;
        private final Vec3 right;
        private int age;

        private Session(
                ClientLevel level,
                Object handle,
                Mode mode,
                Vec3 origin,
                Vec3 forward,
                Vec3 right
        ) {
            this.level = level;
            this.handle = handle;
            this.mode = mode;
            this.origin = origin;
            this.forward = forward;
            this.right = right;
        }
    }

    private static final class Api {
        private final Method hasEffect;
        private final Method spawn;
        private final Method close;
        private final Method isAlive;
        private final Method setBladeSegment;
        private final Method setPose;
        private final Method poseAt;

        private Api() throws ReflectiveOperationException {
            Class<?> effectsType = Class.forName(API_CLASS);
            Class<?> handleType = Class.forName(HANDLE_CLASS);

            hasEffect = effectsType.getMethod(
                    "hasEffect",
                    ResourceLocation.class
            );

            spawn = effectsType.getMethod(
                    "spawn",
                    ClientLevel.class,
                    ResourceLocation.class,
                    Vec3.class,
                    long.class
            );

            close = handleType.getMethod("close");

            isAlive = optionalMethod(
                    handleType,
                    "isAlive"
            );

            setBladeSegment = optionalMethod(
                    handleType,
                    "setBladeSegment",
                    Vec3.class,
                    Vec3.class
            );

            Class<?> poseType = optionalClass(POSE_CLASS);

            setPose = poseType == null
                    ? null
                    : optionalMethod(
                            handleType,
                            "setPose",
                            poseType
                    );

            poseAt = poseType == null
                    ? null
                    : optionalMethod(
                            poseType,
                            "at",
                            Vec3.class
                    );
        }

        private boolean supportsPose() {
            return setPose != null && poseAt != null;
        }

        private boolean contains(
                ResourceLocation id
        ) throws ReflectiveOperationException {
            return Boolean.TRUE.equals(
                    hasEffect.invoke(null, id)
            );
        }

        private Object create(
                ClientLevel level,
                Vec3 position
        ) throws ReflectiveOperationException {
            return spawn.invoke(
                    null,
                    level,
                    EFFECT,
                    position,
                    System.nanoTime()
            );
        }

        private boolean alive(
                Object handle
        ) throws ReflectiveOperationException {
            return isAlive == null ||
                    Boolean.TRUE.equals(
                            isAlive.invoke(handle)
                    );
        }

        private void position(
                Object handle,
                Vec3 position
        ) throws ReflectiveOperationException {
            if (!supportsPose()) {
                throw new NoSuchMethodException(
                        "EffectHandle.setPose / Pose.at"
                );
            }

            Object pose = poseAt.invoke(
                    null,
                    position
            );

            setPose.invoke(
                    handle,
                    pose
            );
        }

        private void segment(
                Object handle,
                Vec3 start,
                Vec3 end
        ) throws ReflectiveOperationException {
            if (setBladeSegment != null) {
                setBladeSegment.invoke(
                        handle,
                        start,
                        end
                );

                return;
            }

            position(
                    handle,
                    start.add(end).scale(0.5)
            );
        }

        private void release(
                Object handle
        ) throws ReflectiveOperationException {
            close.invoke(handle);
        }
    }

    private static Method optionalMethod(
            Class<?> type,
            String name,
            Class<?>... arguments
    ) {
        try {
            return type.getMethod(name, arguments);
        } catch (NoSuchMethodException ignored) {
            return null;
        }
    }

    private static Class<?> optionalClass(String name) {
        try {
            return Class.forName(name);
        } catch (ClassNotFoundException ignored) {
            return null;
        }
    }

    private static Api api() throws ReflectiveOperationException {
        if (api == null) {
            api = new Api();
        }

        return api;
    }

    @SubscribeEvent
    public static void registerCommands(
            RegisterClientCommandsEvent event
    ) {
        event.getDispatcher().register(
                Commands.literal("gercfx")
                        .executes(context -> check())
                        .then(
                                Commands.literal("check")
                                        .executes(context -> check())
                        )
                        .then(
                                Commands.literal("play")
                                        .executes(context -> start(Mode.PLAY))
                        )
                        .then(
                                Commands.literal("follow")
                                        .executes(context -> start(Mode.FOLLOW))
                        )
                        .then(
                                Commands.literal("swing")
                                        .executes(context -> start(Mode.SWING))
                        )
                        .then(
                                Commands.literal("stop")
                                        .executes(context -> stopCommand())
                        )
        );
    }

    private static int check() {
        Minecraft minecraft = Minecraft.getInstance();

        boolean resourcePresent = minecraft.getResourceManager()
                .getResource(JSON)
                .isPresent();

        message("Effect ID: " + EFFECT);

        message(
                "Effect JSON: " +
                        (resourcePresent ? "FOUND" : "MISSING")
        );

        try {
            Api runtime = api();

            boolean registered = runtime.contains(EFFECT);

            message("LumenFX API: AVAILABLE");

            message(
                    "Registered effect: " +
                            (registered ? "YES" : "NO")
            );

            message(
                    "Pose support: " +
                            runtime.supportsPose()
            );

            message(
                    "BladeSegment support: " +
                            (runtime.setBladeSegment != null)
            );

            message(
                    "Preview session: " +
                            (active == null ? "NONE" : active.mode.name())
            );

            return registered ? 1 : 0;
        } catch (ReflectiveOperationException | LinkageError | RuntimeException error) {
            report("Cannot inspect LumenFX", error);
            return 0;
        }
    }

    private static int start(Mode mode) {
        Minecraft minecraft = Minecraft.getInstance();

        ClientLevel level = minecraft.level;

        LocalPlayer player = minecraft.player;

        if (level == null || player == null) {
            message("Enter a world first.");
            return 0;
        }

        try {
            Api runtime = api();

            if (!runtime.contains(EFFECT)) {
                message("LumenFX has not registered " + EFFECT);
                message("Use /gercfx check and inspect latest.log.");
                return 0;
            }

            if (mode == Mode.FOLLOW && !runtime.supportsPose()) {
                message("This runtime does not expose the expected pose API.");
                return 0;
            }

            if (mode == Mode.SWING &&
                    runtime.setBladeSegment == null &&
                    !runtime.supportsPose()) {
                message("No supported motion API was found.");
                return 0;
            }

            stop();

            Vec3 forward = horizontalForward(player);

            Vec3 right = new Vec3(
                    -forward.z,
                    0.0,
                    forward.x
            );

            Vec3 origin = player.position()
                    .add(0.0, 1.15, 0.0);

            Vec3 initialPosition;

            if (mode == Mode.SWING) {
                Vec3 direction = swingDirection(
                        forward,
                        right,
                        0.0
                );

                initialPosition = origin.add(
                        direction.scale(1.5)
                );
            } else {
                initialPosition = origin.add(
                        forward.scale(2.5)
                );
            }

            Object handle = runtime.create(
                    level,
                    initialPosition
            );

            if (handle == null) {
                message("LumenFX returned a null handle.");
                return 0;
            }

            Session session = new Session(
                    level,
                    handle,
                    mode,
                    origin,
                    forward,
                    right
            );

            active = session;

            if (mode == Mode.SWING) {
                updateSwing(runtime, session, 0.0);
            }

            message("Started " + mode.name() + ": " + EFFECT);

            return 1;
        } catch (ReflectiveOperationException | LinkageError | RuntimeException error) {
            stop();
            report("Cannot start preview", error);
            return 0;
        }
    }

    private static Vec3 horizontalForward(LocalPlayer player) {
        double yaw = Math.toRadians(
                player.getYRot()
        );

        return new Vec3(
                -Math.sin(yaw),
                0.0,
                Math.cos(yaw)
        );
    }

    private static Vec3 swingDirection(
            Vec3 forward,
            Vec3 right,
            double progress
    ) {
        double angle = Math.toRadians(
                -75.0 + 150.0 * progress
        );

        return forward.scale(Math.cos(angle))
                .add(right.scale(Math.sin(angle)));
    }

    private static void updateSwing(
            Api runtime,
            Session session,
            double progress
    ) throws ReflectiveOperationException {
        double clamped = Math.max(
                0.0,
                Math.min(1.0, progress)
        );

        double smooth = clamped * clamped * (
                3.0 - 2.0 * clamped
        );

        Vec3 direction = swingDirection(
                session.forward,
                session.right,
                smooth
        );

        double height = 0.28 * Math.sin(
                Math.PI * smooth
        );

        Vec3 start = session.origin
                .add(direction.scale(0.65))
                .add(0.0, height, 0.0);

        Vec3 end = session.origin
                .add(direction.scale(2.35))
                .add(0.0, height, 0.0);

        runtime.segment(
                session.handle,
                start,
                end
        );
    }

    @SubscribeEvent
    public static void clientTick(
            TickEvent.ClientTickEvent event
    ) {
        if (event.phase != TickEvent.Phase.END) {
            return;
        }

        Session session = active;

        if (session == null) {
            return;
        }

        Minecraft minecraft = Minecraft.getInstance();

        LocalPlayer player = minecraft.player;

        if (minecraft.level != session.level ||
                player == null) {
            stop();
            return;
        }

        if (minecraft.isPaused()) {
            return;
        }

        try {
            Api runtime = api();

            if (!runtime.alive(session.handle)) {
                active = null;
                return;
            }

            session.age++;

            switch (session.mode) {
                case PLAY -> {
                    if (session.age >= PLAY_TICKS) {
                        stop();
                    }
                }

                case FOLLOW -> {
                    if (session.age >= FOLLOW_TICKS) {
                        stop();
                        return;
                    }

                    Vec3 position = player.position()
                            .add(0.0, 1.15, 0.0)
                            .add(horizontalForward(player).scale(2.0));

                    runtime.position(
                            session.handle,
                            position
                    );
                }

                case SWING -> {
                    if (session.age > SWING_TICKS) {
                        stop();
                        return;
                    }

                    updateSwing(
                            runtime,
                            session,
                            session.age / (double) SWING_TICKS
                    );
                }
            }
        } catch (ReflectiveOperationException | LinkageError | RuntimeException error) {
            stop();
            report("Preview update failed", error);
        }
    }

    @SubscribeEvent
    public static void logout(
            ClientPlayerNetworkEvent.LoggingOut event
    ) {
        stop();
    }

    private static int stopCommand() {
        stop();
        message("Preview stopped.");
        return 1;
    }

    private static void stop() {
        Session previous = active;

        active = null;

        if (previous == null || api == null) {
            return;
        }

        try {
            api.release(previous.handle);
        } catch (ReflectiveOperationException | LinkageError | RuntimeException error) {
            LOGGER.warn(
                    "[GERC-LumenFX] Failed to release preview effect",
                    error
            );
        }
    }

    private static void report(
            String operation,
            Throwable error
    ) {
        Throwable cause = error;

        if (error instanceof InvocationTargetException invocation &&
                invocation.getCause() != null) {
            cause = invocation.getCause();
        }

        LOGGER.error(
                "[GERC-LumenFX] " + operation,
                cause
        );

        message(
                operation + ": " +
                        cause.getClass().getSimpleName() +
                        " - " +
                        String.valueOf(cause.getMessage())
        );
    }

    private static void message(String text) {
        LocalPlayer player = Minecraft.getInstance().player;

        if (player != null) {
            player.displayClientMessage(
                    Component.literal("[GERC-FX] " + text),
                    false
            );
        }

        LOGGER.info(
                "[GERC-LumenFX] {}",
                text
        );
    }
}
