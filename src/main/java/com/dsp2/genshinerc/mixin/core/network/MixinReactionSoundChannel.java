package com.dsp2.genshinerc.mixin.core.network;

import com.dsp2.genshinerc.common.network.GenshinercNetwork;
import com.dsp2.genshinerc.common.network.packet.reaction.ReactionSoundPacket;
import com.mojang.logging.LogUtils;
import net.minecraft.network.protocol.Packet;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkEvent;
import net.minecraftforge.network.NetworkInstance;
import net.minecraftforge.network.simple.IndexedMessageCodec;
import net.minecraftforge.network.simple.SimpleChannel;
import org.slf4j.Logger;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

@Mixin(value = SimpleChannel.class, remap = false)
public abstract class MixinReactionSoundChannel {
    @Unique
    private static final Logger genshinerc$logger = LogUtils.getLogger();

    @Unique
    private static final Set<String> genshinerc$reportedChannels = ConcurrentHashMap.newKeySet();

    @Shadow
    @Final
    private IndexedMessageCodec indexedCodec;

    @Shadow
    @Final
    private NetworkInstance instance;

    @Inject(
            method = "toVanillaPacket(Ljava/lang/Object;Lnet/minecraftforge/network/NetworkDirection;)Lnet/minecraft/network/protocol/Packet;",
            at = @At("HEAD"),
            cancellable = true
    )
    private void genshinerc$routeReactionSound(Object message, NetworkDirection direction,
                                               CallbackInfoReturnable<Packet<?>> callback) {
        if (direction != NetworkDirection.PLAY_TO_CLIENT
                || message == null || message.getClass() != ReactionSoundPacket.class) {
            return;
        }

        SimpleChannel channel = genshinerc$registeredSoundChannel((ReactionSoundPacket)message);
        if (channel != null) {
            callback.setReturnValue(channel.toVanillaPacket(message, direction));
        }
    }

    @Inject(
            method = "reply(Ljava/lang/Object;Lnet/minecraftforge/network/NetworkEvent$Context;)V",
            at = @At("HEAD"),
            cancellable = true
    )
    private void genshinerc$routeReactionSoundReply(Object message, NetworkEvent.Context context,
                                                    CallbackInfo callback) {
        if (context.getDirection() != NetworkDirection.PLAY_TO_SERVER
                || message == null || message.getClass() != ReactionSoundPacket.class) {
            return;
        }

        SimpleChannel channel = genshinerc$registeredSoundChannel((ReactionSoundPacket)message);
        if (channel != null) {
            channel.reply(message, context);
            callback.cancel();
        }
    }

    @Unique
    private SimpleChannel genshinerc$registeredSoundChannel(ReactionSoundPacket message) {
        SimpleChannel source = (SimpleChannel)(Object)this;
        SimpleChannel main = GenshinercNetwork.CHANNEL;
        if (main == null || source == main || indexedCodec.findMessageType(message) != null) {
            return null;
        }

        String sourceName = instance.getChannelName().toString();
        if (genshinerc$reportedChannels.add(sourceName)) {
            genshinerc$logger.warn("Routing unregistered ReactionSoundPacket from {} to genshinerc:main", sourceName);
        }
        return main;
    }
}
