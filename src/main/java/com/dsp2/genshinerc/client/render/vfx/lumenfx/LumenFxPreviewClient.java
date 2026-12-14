package com.dsp2.genshinerc.client.render.vfx.lumenfx;

import com.mojang.brigadier.arguments.LongArgumentType;
import com.mojang.logging.LogUtils;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.RegisterClientCommandsEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.slf4j.Logger;

import java.util.ArrayList;
import java.util.List;

@Mod.EventBusSubscriber(
        modid = "genshinerc",
        value = Dist.CLIENT,
        bus = Mod.EventBusSubscriber.Bus.FORGE
)
public final class LumenFxPreviewClient {

    private static final Logger LOGGER = LogUtils.getLogger();

    private static final int SWING_TICKS = 24;

    private static final List<Preview> PREVIEWS =
            new ArrayList<>();

    private static ClientLevel currentLevel;

    private static boolean followRequested;
    private static int followRetry;
    private static int followRestarts;
    private static int followFailureStreak;

    private static boolean lastWet;
    private static boolean wetInitialized;

    private static String lastPreviewEnd = "NONE";

    private LumenFxPreviewClient() {
    }

    private enum Mode {
        PLAY,
        FOLLOW,
        SWING,
        PERSISTENT,
        ATTACH
    }

    private static final class Preview {

        private final Mode mode;
        private final GercNiagaraRuntime.Instance instance;
        private final Vec3 origin;
        private final Vec3 forward;
        private final Vec3 right;

        private Preview(
                Mode mode,
                GercNiagaraRuntime.Instance instance,
                Vec3 origin,
                Vec3 forward,
                Vec3 right
        ) {
            this.mode = mode;
            this.instance = instance;
            this.origin = origin;
            this.forward = forward;
            this.right = right;
        }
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
                                Commands.literal("list")
                                        .executes(context -> list())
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
                                Commands.literal("persistent")
                                        .executes(context -> start(Mode.PERSISTENT))
                        )
                        .then(
                                Commands.literal("attach")
                                        .executes(context -> start(Mode.ATTACH))
                        )
                        .then(
                                Commands.literal("stop")
                                        .executes(context -> stopPreviews())
                                        .then(
                                                Commands.argument(
                                                                "id",
                                                                LongArgumentType.longArg(1L)
                                                        )
                                                        .executes(context ->
                                                                stopOne(
                                                                        LongArgumentType.getLong(
                                                                                context,
                                                                                "id"
                                                                        )
                                                                )
                                                        )
                                        )
                        )
                        .then(
                                Commands.literal("stopall")
                                        .executes(context -> stopAll())
                        )
                        .then(
                                Commands.literal("trail")
                                        .executes(context -> trailStatus())
                                        .then(
                                                Commands.literal("status")
                                                        .executes(context -> trailStatus())
                                        )
                                        .then(
                                                Commands.literal("on")
                                                        .executes(context ->
                                                                trailMode(
                                                                        GercNiagaraRegistry.TrailMode.DEBUG
                                                                )
                                                        )
                                        )
                                        .then(
                                                Commands.literal("debug")
                                                        .executes(context ->
                                                                trailMode(
                                                                        GercNiagaraRegistry.TrailMode.DEBUG
                                                                )
                                                        )
                                        )
                                        .then(
                                                Commands.literal("normal")
                                                        .executes(context ->
                                                                trailMode(
                                                                        GercNiagaraRegistry.TrailMode.REGISTERED
                                                                )
                                                        )
                                        )
                                        .then(
                                                Commands.literal("off")
                                                        .executes(context ->
                                                                trailMode(
                                                                        GercNiagaraRegistry.TrailMode.OFF
                                                                )
                                                        )
                                        )
                        )
                        .then(
                                Commands.literal("light")
                                        .executes(context -> lightStatus())
                                        .then(
                                                Commands.literal("on")
                                                        .executes(context -> light(true))
                                        )
                                        .then(
                                                Commands.literal("off")
                                                        .executes(context -> light(false))
                                        )
                                        .then(
                                                Commands.literal("status")
                                                        .executes(context -> lightStatus())
                                        )
                        )
        );
    }

    private static int check() {
        Minecraft minecraft = Minecraft.getInstance();

        GercNiagaraRegistry.Effect effect =
                GercNiagaraRegistry.ELECTRIC_TRAIL;

        try {
            var resource = minecraft.getResourceManager()
                    .getResource(effect.resource());

            message("Source: " + effect.source());

            message(
                    "Effect JSON: "
                            + (resource.isPresent() ? "FOUND" : "MISSING")
            );

            resource.ifPresent(value ->
                    message("Resource pack: " + value.sourcePackId())
            );

            boolean registered =
                    GercNiagaraRuntime.registered(effect);

            message(
                    "Registered effect: "
                            + (registered ? "YES" : "NO")
            );

            message(GercNiagaraRuntime.statistics());

            message(
                    "Preview=" + GercNiagaraRuntime.count(
                            GercNiagaraRuntime.Channel.PREVIEW
                    )
                            + " combat=" + GercNiagaraRuntime.count(
                            GercNiagaraRuntime.Channel.COMBAT
                    )
                            + " gameplay=" + GercNiagaraRuntime.count(
                            GercNiagaraRuntime.Channel.GAMEPLAY
                    )
            );

            message(
                    "Follow requested=" + followRequested
                            + " running=" + hasFollow()
                            + " restarts=" + followRestarts
                            + " retry=" + followRetry
            );

            message("Last preview end: " + lastPreviewEnd);

            message(
                    "Last runtime end: "
                            + GercNiagaraRuntime.lastStopReason()
            );

            LocalPlayer player = minecraft.player;

            if (player != null) {
                message(
                        "Water=" + player.isInWater()
                                + " wet=" + player.isInWaterOrRain()
                );
            }

            for (Preview preview : PREVIEWS) {
                GercNiagaraRuntime.Instance instance =
                        preview.instance;

                message(
                        "#" + instance.id()
                                + " " + preview.mode
                                + " age=" + instance.age()
                                + " alive=" + instance.alive()
                                + " stopping=" + instance.stopping()
                );
            }

            trailStatus();
            lightStatus();

            return registered ? 1 : 0;
        } catch (RuntimeException | LinkageError error) {
            report("Status check failed", error);
            return 0;
        }
    }

    private static int list() {
        List<GercNiagaraRuntime.Instance> list =
                GercNiagaraRuntime.instances();

        message("Active instances: " + list.size());

        for (GercNiagaraRuntime.Instance instance : list) {
            message(
                    "#" + instance.id()
                            + " " + instance.channel()
                            + " " + instance.definition().id()
                            + " age=" + instance.age()
                            + " alive=" + instance.alive()
            );
        }

        return 1;
    }

    private static int start(Mode mode) {
        Minecraft minecraft = Minecraft.getInstance();

        ClientLevel level = minecraft.level;
        LocalPlayer player = minecraft.player;

        if (level == null || player == null) {
            message("Enter a world first.");
            return 0;
        }

        ensureLevel(level);

        if (mode == Mode.FOLLOW) {
            followRequested = true;
            followRetry = 0;
            followFailureStreak = 0;

            if (hasFollow()) {
                message("FOLLOW is already running.");
                return 1;
            }
        }

        try {
            Preview preview = createPreview(
                    mode,
                    level,
                    player
            );

            if (preview == null) {
                message("Unable to create effect. Check registration and limits.");

                if (mode == Mode.FOLLOW) {
                    followRetry = 40;
                }

                return 0;
            }

            message(
                    "Started #" + preview.instance.id()
                            + " " + mode
                            + " " + preview.instance.definition().source()
            );

            return 1;
        } catch (RuntimeException | LinkageError error) {
            if (mode == Mode.FOLLOW) {
                followRetry = 40;
            }

            report("Start failed", error);
            return 0;
        }
    }

    private static Preview createPreview(
            Mode mode,
            ClientLevel level,
            LocalPlayer player
    ) {
        Vec3 forward = forward(player);

        Vec3 right = new Vec3(
                -forward.z,
                0.0D,
                forward.x
        );

        Vec3 origin = player.position().add(
                0.0D,
                1.15D,
                0.0D
        );

        Vec3 position = switch (mode) {
            case PLAY, PERSISTENT -> origin.add(
                    forward.scale(2.5D)
            );
            case FOLLOW -> origin.add(
                    forward.scale(2.0D)
            );
            case ATTACH -> origin;
            case SWING -> origin.add(
                    swingDirection(forward, right, 0.0D).scale(1.5D)
            );
        };

        GercNiagaraRegistry.Effect definition = switch (mode) {
            case PLAY -> GercNiagaraRegistry.ELECTRIC_INSTANT;
            case FOLLOW, PERSISTENT -> GercNiagaraRegistry.ELECTRIC_PERSISTENT;
            case ATTACH -> GercNiagaraRegistry.ELECTRIC_ATTACHED;
            case SWING -> GercNiagaraRegistry.ELECTRIC_TRAIL;
        };

        GercNiagaraRuntime.Instance instance =
                GercNiagaraRuntime.spawn(
                        definition,
                        level,
                        position,
                        GercNiagaraRuntime.Channel.PREVIEW
                );

        if (instance == null) {
            return null;
        }

        Preview preview = new Preview(
                mode,
                instance,
                origin,
                forward,
                right
        );

        try {
            if (mode == Mode.ATTACH) {
                instance.attach(
                        player,
                        new Vec3(0.0D, 1.15D, 0.0D)
                );
            }

            if (mode == Mode.SWING) {
                updateSwing(preview, 0.0D);
            }

            PREVIEWS.add(preview);

            return preview;
        } catch (RuntimeException | LinkageError error) {
            instance.stop(
                    GercNiagaraRuntime.EndReason.UPDATE_FAILED
            );

            throw error;
        }
    }

    private static Vec3 forward(LocalPlayer player) {
        double yaw = Math.toRadians(player.getYRot());

        return new Vec3(
                -Math.sin(yaw),
                0.0D,
                Math.cos(yaw)
        );
    }

    private static Vec3 swingDirection(
            Vec3 forward,
            Vec3 right,
            double progress
    ) {
        double angle = Math.toRadians(
                -75.0D + 150.0D * progress
        );

        return forward.scale(Math.cos(angle))
                .add(right.scale(Math.sin(angle)));
    }

    private static void updateSwing(
            Preview preview,
            double progress
    ) {
        double clamped = Math.max(
                0.0D,
                Math.min(1.0D, progress)
        );

        double smooth = clamped * clamped
                * (3.0D - 2.0D * clamped);

        Vec3 direction = swingDirection(
                preview.forward,
                preview.right,
                smooth
        );

        double height = 0.28D * Math.sin(
                Math.PI * smooth
        );

        Vec3 start = preview.origin
                .add(direction.scale(0.65D))
                .add(0.0D, height, 0.0D);

        Vec3 end = preview.origin
                .add(direction.scale(2.35D))
                .add(0.0D, height, 0.0D);

        preview.instance.setBladeSegment(start, end);
    }

    @SubscribeEvent
    public static void clientTick(
            TickEvent.ClientTickEvent event
    ) {
        if (event.phase != TickEvent.Phase.END) {
            return;
        }

        Minecraft minecraft = Minecraft.getInstance();

        ClientLevel level = minecraft.level;
        LocalPlayer player = minecraft.player;

        if (level == null || player == null) {
            if (currentLevel != null
                    || !PREVIEWS.isEmpty()
                    || GercNiagaraRuntime.count() > 0) {
                clear(
                        GercNiagaraRuntime.EndReason.WORLD_CHANGE
                );
            }

            return;
        }

        ensureLevel(level);

        if (minecraft.isPaused()) {
            return;
        }

        GercNiagaraRuntime.tick();
        GercNiagaraTrails.tick();

        boolean wet = player.isInWaterOrRain();

        if (!wetInitialized || wet != lastWet) {
            wetInitialized = true;
            lastWet = wet;

            if (followRequested) {
                LOGGER.info(
                        "[GERC-Niagara] WATER wet={} inWater={} follow={} runtime={}",
                        wet,
                        player.isInWater(),
                        hasFollow(),
                        GercNiagaraRuntime.statistics()
                );
            }
        }

        for (Preview preview : new ArrayList<>(PREVIEWS)) {
            GercNiagaraRuntime.Instance instance =
                    preview.instance;

            if (!instance.alive()) {
                removePreview(preview);
                continue;
            }

            try {
                switch (preview.mode) {
                    case FOLLOW -> {
                        Vec3 position = player.position()
                                .add(0.0D, 1.15D, 0.0D)
                                .add(forward(player).scale(2.0D));

                        instance.setPosition(position);

                        if (instance.age() >= 100) {
                            followFailureStreak = 0;
                        }
                    }

                    case SWING -> {
                        if (instance.age() > SWING_TICKS) {
                            instance.stop(
                                    GercNiagaraRuntime.EndReason.TIMEOUT
                            );

                            removePreview(preview);
                        } else {
                            updateSwing(
                                    preview,
                                    instance.age() / (double) SWING_TICKS
                            );
                        }
                    }

                    case ATTACH, PLAY, PERSISTENT -> {
                    }
                }
            } catch (RuntimeException | LinkageError error) {
                instance.stop(
                        GercNiagaraRuntime.EndReason.UPDATE_FAILED
                );

                removePreview(preview);

                report("Preview update failed", error);
            }
        }

        retryFollow(level, player);
    }

    @SubscribeEvent
    public static void renderTick(
            TickEvent.RenderTickEvent event
    ) {
        if (event.phase != TickEvent.Phase.START) {
            return;
        }

        Minecraft minecraft = Minecraft.getInstance();

        if (minecraft.level == null || minecraft.isPaused()) {
            return;
        }

        GercNiagaraTrails.render(event.renderTickTime);

        for (Preview preview : PREVIEWS) {
            if (preview.mode != Mode.SWING
                    || !preview.instance.alive()) {
                continue;
            }

            try {
                double progress = (
                        preview.instance.age()
                                + event.renderTickTime
                ) / SWING_TICKS;

                updateSwing(preview, progress);
            } catch (RuntimeException | LinkageError error) {
                preview.instance.stop(
                        GercNiagaraRuntime.EndReason.UPDATE_FAILED
                );

                LOGGER.error(
                        "[GERC-Niagara] Render update failed",
                        error
                );
            }
        }
    }

    private static void retryFollow(
            ClientLevel level,
            LocalPlayer player
    ) {
        if (!followRequested || hasFollow()) {
            return;
        }

        if (followRetry > 0) {
            followRetry--;
            return;
        }

        if (followFailureStreak >= 5) {
            followRequested = false;

            message(
                    "FOLLOW recovery paused after repeated failures. "
                            + "Use /gercfx check."
            );

            return;
        }

        try {
            Preview preview = createPreview(
                    Mode.FOLLOW,
                    level,
                    player
            );

            followFailureStreak++;

            if (preview != null) {
                followRestarts++;

                LOGGER.info(
                        "[GERC-Niagara] FOLLOW recovered id={} restarts={}",
                        preview.instance.id(),
                        followRestarts
                );
            } else {
                followRetry = 40;
            }
        } catch (RuntimeException | LinkageError error) {
            followFailureStreak++;
            followRetry = 60;

            LOGGER.error(
                    "[GERC-Niagara] FOLLOW recovery failed",
                    error
            );
        }
    }

    private static void removePreview(Preview preview) {
        PREVIEWS.remove(preview);

        lastPreviewEnd =
                "#" + preview.instance.id()
                        + " " + preview.mode
                        + " reason=" + preview.instance.endReason()
                        + " age=" + preview.instance.age();

        LOGGER.info(
                "[GERC-Niagara] Preview removed {}",
                lastPreviewEnd
        );

        if (preview.mode == Mode.FOLLOW && followRequested) {
            followRetry = 10;
        }
    }

    private static boolean hasFollow() {
        for (Preview preview : PREVIEWS) {
            if (preview.mode == Mode.FOLLOW
                    && preview.instance.alive()) {
                return true;
            }
        }

        return false;
    }

    private static void ensureLevel(ClientLevel level) {
        if (currentLevel != null && currentLevel != level) {
            clear(
                    GercNiagaraRuntime.EndReason.WORLD_CHANGE
            );
        }

        currentLevel = level;
    }

    private static int stopOne(long id) {
        GercNiagaraRuntime.Instance instance =
                GercNiagaraRuntime.get(id);

        if (instance == null) {
            message("Unknown instance #" + id);
            return 0;
        }

        for (Preview preview : new ArrayList<>(PREVIEWS)) {
            if (preview.instance.id() == id) {
                if (preview.mode == Mode.FOLLOW) {
                    followRequested = false;
                    followRetry = 0;
                }

                PREVIEWS.remove(preview);
            }
        }

        instance.stop(GercNiagaraRuntime.EndReason.USER);

        message("Stopped #" + id);

        return 1;
    }

    private static int stopPreviews() {
        followRequested = false;
        followRetry = 0;
        followFailureStreak = 0;

        GercNiagaraRuntime.stopChannel(
                GercNiagaraRuntime.Channel.PREVIEW,
                GercNiagaraRuntime.EndReason.USER
        );

        PREVIEWS.clear();

        message("Preview effects stopped.");

        return 1;
    }

    private static int stopAll() {
        GercNiagaraRegistry.setTrailMode(
                GercNiagaraRegistry.TrailMode.OFF
        );

        clear(GercNiagaraRuntime.EndReason.USER);

        message("All managed Niagara effects stopped. Combat trails disabled.");

        return 1;
    }

    private static int trailMode(
            GercNiagaraRegistry.TrailMode mode
    ) {
        GercNiagaraTrails.clear();

        GercNiagaraRegistry.setTrailMode(mode);

        return trailStatus();
    }

    private static int trailStatus() {
        message(
                "Trail mode="
                        + GercNiagaraRegistry.trailMode()
                        + " registeredWeapons="
                        + GercNiagaraRegistry.registeredWeaponCount()
        );

        message(GercNiagaraTrails.statistics());

        message(
                "Last trail particle: "
                        + GercNiagaraTrails.lastParticle()
        );

        return 1;
    }

    private static int light(boolean enabled) {
        GercNiagaraLights.setEnabled(enabled);

        return lightStatus();
    }

    private static int lightStatus() {
        message(
                "Niagara lights="
                        + GercNiagaraLights.enabled()
                        + " active="
                        + GercNiagaraLights.activeCount()
        );

        return 1;
    }

    @SubscribeEvent
    public static void logout(
            ClientPlayerNetworkEvent.LoggingOut event
    ) {
        clear(GercNiagaraRuntime.EndReason.LOGOUT);
    }

    private static void clear(
            GercNiagaraRuntime.EndReason reason
    ) {
        followRequested = false;
        followRetry = 0;
        followFailureStreak = 0;

        wetInitialized = false;

        GercNiagaraTrails.clear();

        GercNiagaraRuntime.stopAll(reason);

        PREVIEWS.clear();

        currentLevel = null;
    }

    private static void report(
            String operation,
            Throwable error
    ) {
        LOGGER.error(
                "[GERC-Niagara] " + operation,
                error
        );

        message(
                operation
                        + ": "
                        + error.getClass().getSimpleName()
                        + " - "
                        + String.valueOf(error.getMessage())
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

        LOGGER.info("[GERC-Niagara] {}", text);
    }
}