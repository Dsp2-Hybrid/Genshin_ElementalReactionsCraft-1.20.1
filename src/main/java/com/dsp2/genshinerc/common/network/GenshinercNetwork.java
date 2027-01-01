package com.dsp2.genshinerc.common.network;

import com.dsp2.genshinerc.common.network.packet.combat.SyncShieldPacket;
import com.dsp2.genshinerc.common.network.packet.combat.SyncZhenMiePacket;
import com.dsp2.genshinerc.common.network.packet.reaction.FrozenEscapePacket;
import com.dsp2.genshinerc.common.network.packet.reaction.ReactionSoundPacket;
import com.dsp2.genshinerc.common.network.packet.reaction.ReactionTextPacket;
import com.dsp2.genshinerc.common.network.packet.reaction.ReactionVisualPacket;
import com.dsp2.genshinerc.common.network.packet.reaction.SyncAuraPacket;
import com.dsp2.genshinerc.common.network.packet.vfx.aaap.S2CHitEffectPacket;
import com.dsp2.genshinerc.common.network.sync.packet.PlayerModelPacket;
import com.dsp2.genshinerc.common.network.sync.packet.SyncPlayerHudPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.simple.SimpleChannel;

@SuppressWarnings({"deprecation", "removal"})
public final class GenshinercNetwork {
    private static final String VERSION = "13";

    public static final SimpleChannel CHANNEL;

    static {
        CHANNEL = createChannel();
    }

    private GenshinercNetwork() {}

    public static void register() {}

    private static SimpleChannel createChannel() {
        SimpleChannel channel = NetworkRegistry.newSimpleChannel(
                new ResourceLocation("genshinerc", "main"),
                () -> VERSION,
                VERSION::equals,
                VERSION::equals);

        channel.messageBuilder(SyncAuraPacket.class, 0, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(SyncAuraPacket::encode)
                .decoder(SyncAuraPacket::decode)
                .consumerMainThread(SyncAuraPacket::handle)
                .add();

        channel.messageBuilder(SyncShieldPacket.class, 1, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(SyncShieldPacket::encode)
                .decoder(SyncShieldPacket::decode)
                .consumerMainThread(SyncShieldPacket::handle)
                .add();

        channel.messageBuilder(SyncZhenMiePacket.class, 2, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(SyncZhenMiePacket::encode)
                .decoder(SyncZhenMiePacket::decode)
                .consumerMainThread(SyncZhenMiePacket::handle)
                .add();

        channel.messageBuilder(SyncPlayerHudPacket.class, 3, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(SyncPlayerHudPacket::encode)
                .decoder(SyncPlayerHudPacket::decode)
                .consumerMainThread(SyncPlayerHudPacket::handle)
                .add();

        channel.messageBuilder(S2CHitEffectPacket.class, 4, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(S2CHitEffectPacket::encode)
                .decoder(S2CHitEffectPacket::decode)
                .consumerMainThread(S2CHitEffectPacket::handle)
                .add();

        channel.messageBuilder(ReactionTextPacket.class, 5, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(ReactionTextPacket::encode)
                .decoder(ReactionTextPacket::decode)
                .consumerMainThread(ReactionTextPacket::handle)
                .add();

        channel.messageBuilder(ReactionSoundPacket.class, 6, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(ReactionSoundPacket::encode)
                .decoder(ReactionSoundPacket::decode)
                .consumerNetworkThread(ReactionSoundPacket::handle)
                .add();

        channel.messageBuilder(ReactionVisualPacket.class, 7, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(ReactionVisualPacket::encode)
                .decoder(ReactionVisualPacket::decode)
                .consumerMainThread(ReactionVisualPacket::handle)
                .add();

        channel.messageBuilder(FrozenEscapePacket.Press.class, 8, NetworkDirection.PLAY_TO_SERVER)
                .encoder(FrozenEscapePacket.Press::encode)
                .decoder(FrozenEscapePacket.Press::decode)
                .consumerMainThread(FrozenEscapePacket.Press::handle)
                .add();

        channel.messageBuilder(FrozenEscapePacket.State.class, 9, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(FrozenEscapePacket.State::encode)
                .decoder(FrozenEscapePacket.State::decode)
                .consumerMainThread(FrozenEscapePacket.State::handle)
                .add();

        channel.messageBuilder(PlayerModelPacket.Select.class, 10, NetworkDirection.PLAY_TO_SERVER)
                .encoder(PlayerModelPacket.Select::encode)
                .decoder(PlayerModelPacket.Select::decode)
                .consumerMainThread(PlayerModelPacket.Select::handle)
                .add();

        channel.messageBuilder(PlayerModelPacket.State.class, 11, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(PlayerModelPacket.State::encode)
                .decoder(PlayerModelPacket.State::decode)
                .consumerMainThread(PlayerModelPacket.State::handle)
                .add();

        return channel;
    }
}
