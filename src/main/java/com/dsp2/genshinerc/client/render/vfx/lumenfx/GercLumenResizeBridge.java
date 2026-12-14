package com.dsp2.genshinerc.client.render.vfx.lumenfx;

import com.kltyton.lumenfx.gpu.LumenGpuBootstrap;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.logging.LogUtils;
import net.minecraft.client.Minecraft;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.RegisterClientCommandsEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.slf4j.Logger;

@Mod.EventBusSubscriber(
        modid = "genshinerc",
        value = Dist.CLIENT,
        bus = Mod.EventBusSubscriber.Bus.FORGE
)
public final class GercLumenResizeBridge {

    private static final Logger LOGGER = LogUtils.getLogger();

    private static int width = -1;
    private static int height = -1;
    private static int viewWidth = -1;
    private static int viewHeight = -1;
    private static int framebuffer = -1;
    private static int color = -1;
    private static int depth = -1;

    private static boolean initialized;
    private static boolean enabled = true;
    private static boolean pending;
    private static boolean manual;

    private static long changedAt;
    private static long changes;
    private static long refreshes;
    private static long failures;

    private static final long SETTLE_TIME = 120_000_000L;

    private GercLumenResizeBridge() {
    }

    @SubscribeEvent
    public static void renderTick(
            TickEvent.RenderTickEvent event
    ) {
        if (event.phase != TickEvent.Phase.START) {
            return;
        }

        if (!RenderSystem.isOnRenderThread()) {
            return;
        }

        Minecraft minecraft = Minecraft.getInstance();

        if (minecraft.level == null) {
            return;
        }

        RenderTarget target = minecraft.getMainRenderTarget();

        if (target == null
                || target.width <= 0
                || target.height <= 0
                || target.viewWidth <= 0
                || target.viewHeight <= 0
                || target.frameBufferId <= 0
                || target.getColorTextureId() <= 0) {
            return;
        }

        boolean changed =
                target.width != width
                        || target.height != height
                        || target.viewWidth != viewWidth
                        || target.viewHeight != viewHeight
                        || target.frameBufferId != framebuffer
                        || target.getColorTextureId() != color
                        || target.getDepthTextureId() != depth;

        if (changed) {
            width = target.width;
            height = target.height;

            viewWidth = target.viewWidth;
            viewHeight = target.viewHeight;

            framebuffer = target.frameBufferId;
            color = target.getColorTextureId();
            depth = target.getDepthTextureId();

            if (initialized && enabled) {
                changes++;
                pending = true;
                changedAt = System.nanoTime();
            }

            initialized = true;
        }

        if (!manual && !pending) {
            return;
        }

        if (!manual
                && System.nanoTime() - changedAt < SETTLE_TIME) {
            return;
        }

        boolean requested = manual;

        manual = false;
        pending = false;

        try {
            var backend = LumenGpuBootstrap.directBackend();

            if (backend == null) {
                LOGGER.warn(
                        "[GERC-Resize] DirectGL backend unavailable"
                );
                return;
            }

            backend.directDevice().invalidateFramebuffers();

            refreshes++;

            LOGGER.info(
                    "[GERC-Resize] Framebuffers invalidated reason={} size={}x{} view={}x{} fbo={} color={} depth={} count={}",
                    requested ? "MANUAL" : "RESIZE",
                    width,
                    height,
                    viewWidth,
                    viewHeight,
                    framebuffer,
                    color,
                    depth,
                    refreshes
            );

            if (requested) {
                message("Framebuffer cache refreshed.");
            }
        } catch (RuntimeException | LinkageError error) {
            failures++;

            LOGGER.error(
                    "[GERC-Resize] Framebuffer invalidation failed",
                    error
            );

            if (requested) {
                message("Refresh failed. Check latest.log.");
            }
        }
    }

    @SubscribeEvent
    public static void register(
            RegisterClientCommandsEvent event
    ) {
        event.getDispatcher().register(
                Commands.literal("gercresize")
                        .executes(context -> status())
                        .then(
                                Commands.literal("status")
                                        .executes(context -> status())
                        )
                        .then(
                                Commands.literal("refresh")
                                        .executes(context -> {
                                            manual = true;
                                            message("Refresh scheduled.");
                                            return 1;
                                        })
                        )
                        .then(
                                Commands.literal("on")
                                        .executes(context -> {
                                            enabled = true;
                                            manual = true;
                                            return status();
                                        })
                        )
                        .then(
                                Commands.literal("off")
                                        .executes(context -> {
                                            enabled = false;
                                            pending = false;
                                            manual = false;
                                            return status();
                                        })
                        )
        );
    }

    private static int status() {
        message(
                "Enabled=" + enabled
                        + " pending=" + pending
                        + " changes=" + changes
                        + " refreshes=" + refreshes
                        + " failures=" + failures
        );

        message(
                "Size=" + width + "x" + height
                        + " view=" + viewWidth + "x" + viewHeight
                        + " FBO=" + framebuffer
                        + " color=" + color
                        + " depth=" + depth
        );

        return 1;
    }

    @SubscribeEvent
    public static void logout(
            ClientPlayerNetworkEvent.LoggingOut event
    ) {
        initialized = false;
        pending = false;
        manual = false;
    }

    private static void message(String text) {
        var player = Minecraft.getInstance().player;

        if (player != null) {
            player.displayClientMessage(
                    Component.literal("[GERC-Resize] " + text),
                    false
            );
        }

        LOGGER.info("[GERC-Resize] {}", text);
    }
}