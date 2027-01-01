package com.dsp2.genshinerc.common.network.sync.packet;

import com.dsp2.genshinerc.client.render.entity.player.epicfight.api.EpicFightPlayerModelRegistry;
import com.dsp2.genshinerc.common.network.sync.render.PlayerModelSyncEvents;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.UUID;
import java.util.function.Supplier;

public final class PlayerModelPacket {
    private PlayerModelPacket() {}

    // Wire order is part of the channel version. Never accept paths or mesh data from a peer.
    public enum Model {
        OFF(null), NACHONEKO(ResourceLocation.fromNamespaceAndPath("genshinerc", "nachoneko"));

        public final ResourceLocation id;

        Model(ResourceLocation id) { this.id = id; }

        public static Model of(ResourceLocation id) {
            for (Model model : values()) if (model.id != null && model.id.equals(id)) return model;
            return OFF; // Client-only registrations are not advertised to other players.
        }
    }

    public record Select(Model model) {
        public void encode(FriendlyByteBuf buf) { buf.writeEnum(model); }
        public static Select decode(FriendlyByteBuf buf) { return new Select(buf.readEnum(Model.class)); }

        public static void handle(Select packet, Supplier<NetworkEvent.Context> context) {
            var sender = context.get().getSender();
            if (sender != null && !sender.isRemoved()) PlayerModelSyncEvents.select(sender, packet.model);
        }
    }

    public record State(UUID player, Model model) {
        public void encode(FriendlyByteBuf buf) {
            buf.writeUUID(player);
            buf.writeEnum(model);
        }

        public static State decode(FriendlyByteBuf buf) {
            return new State(buf.readUUID(), buf.readEnum(Model.class));
        }

        public static void handle(State packet, Supplier<NetworkEvent.Context> context) {
            DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () ->
                    EpicFightPlayerModelRegistry.receive(packet.player, packet.model.id));
        }
    }
}
