package com.dsp2.genshinerc.client.events.reaction;

import com.dsp2.genshinerc.common.core.combat.zhenmie.ZhenMieMotionTrace;
import io.netty.channel.Channel;
import io.netty.channel.ChannelDuplexHandler;
import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.ChannelPromise;
import net.minecraft.client.Minecraft;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundBundlePacket;
import net.minecraft.network.protocol.game.ClientboundPlayerPositionPacket;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.RegisterClientCommandsEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.io.IOException;
import java.nio.file.Path;

@Mod.EventBusSubscriber(modid = "genshinerc", value = Dist.CLIENT)
public final class ZhenMieMotionTraceClient {
    private static final String HANDLER = "genshinerc_zm_motion_trace";

    private ZhenMieMotionTraceClient() {}

    @SubscribeEvent
    public static void commands(RegisterClientCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("zmtraceclient")
                .then(Commands.literal("start").executes(context -> start(context.getSource())))
                .then(Commands.literal("stop").executes(context -> stop(context.getSource()))));
    }

    private static int start(CommandSourceStack source) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.getConnection() == null) return 0;
        Channel channel = mc.getConnection().getConnection().channel();
        if (channel == null || !channel.isActive() || channel.pipeline().get("packet_handler") == null) {
            source.sendFailure(Component.literal("ZM trace could not attach to the game connection."));
            return 0;
        }

        int entityId = mc.player.getId();
        ZhenMieMotionTrace.start(mc.player);
        channel.eventLoop().execute(() -> {
            var pipeline = channel.pipeline();
            if (!channel.isActive() || pipeline.get("packet_handler") == null) return;
            if (pipeline.get(HANDLER) != null) pipeline.remove(HANDLER);
            pipeline.addBefore("packet_handler", HANDLER, new MotionPackets(entityId));
        });
        source.sendSuccess(() -> Component.literal("ZM client trace started. Entity ID " + entityId), false);
        return 1;
    }

    private static int stop(CommandSourceStack source) {
        var listener = Minecraft.getInstance().getConnection();
        if (listener != null) detach(listener.getConnection().channel());
        try {
            Path path = ZhenMieMotionTrace.stop(true);
            if (path == null) {
                source.sendFailure(Component.literal("Run /zmtraceclient start first."));
                return 0;
            }
            source.sendSuccess(() -> Component.literal("ZM trace saved " + path), false);
            return 1;
        } catch (IOException e) {
            source.sendFailure(Component.literal("ZM trace export failed " + e.getMessage()));
            return 0;
        }
    }

    @SubscribeEvent
    public static void logout(ClientPlayerNetworkEvent.LoggingOut event) {
        if (event.getConnection() != null) detach(event.getConnection().channel());
    }

    private static void detach(Channel channel) {
        if (channel == null || channel.eventLoop().isShuttingDown()) return;
        channel.eventLoop().execute(() -> {
            if (channel.pipeline().get(HANDLER) != null) channel.pipeline().remove(HANDLER);
        });
    }

    private static final class MotionPackets extends ChannelDuplexHandler {
        private final int entityId;

        MotionPackets(int entityId) {
            this.entityId = entityId;
        }

        @Override
        public void channelRead(ChannelHandlerContext ctx, Object message) throws Exception {
            inspect(message);
            super.channelRead(ctx, message);
        }

        private void inspect(Object message) {
            if (message instanceof ClientboundSetEntityMotionPacket motion) {
                ZhenMieMotionTrace.clientMotion(motion);
            } else if (message instanceof ClientboundPlayerPositionPacket correction) {
                ZhenMieMotionTrace.clientPositionEvent(entityId, "POSITION_CORRECTION_IN",
                        new Vec3(correction.getX(), correction.getY(), correction.getZ()), false);
            } else if (message instanceof ClientboundBundlePacket bundle) {
                bundle.subPackets().forEach(this::inspect);
            }
        }

        @Override
        public void write(ChannelHandlerContext ctx, Object message, ChannelPromise promise) throws Exception {
            if (message instanceof ServerboundMovePlayerPacket move && move.hasPosition()) {
                ZhenMieMotionTrace.clientPositionEvent(entityId, "PLAYER_MOVE_OUT",
                        new Vec3(move.getX(0.0), move.getY(0.0), move.getZ(0.0)), move.isOnGround());
            }
            super.write(ctx, message, promise);
        }
    }
}
