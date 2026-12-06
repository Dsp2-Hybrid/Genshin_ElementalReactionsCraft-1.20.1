package com.dsp2.genshinerc.common.network.packet.reaction;

import com.dsp2.genshinerc.client.events.reaction.ClientFrozenEscape;
import com.dsp2.genshinerc.common.core.element.FrozenEscape;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

public final class FrozenEscapePacket {
    private FrozenEscapePacket() {}

    public record Press() {
        public void encode(FriendlyByteBuf buffer) {}

        public static Press decode(FriendlyByteBuf buffer) {
            return new Press();
        }

        public static void handle(Press packet, Supplier<NetworkEvent.Context> supplier) {
            var context = supplier.get();
            var sender = context.getSender();
            if (sender != null) FrozenEscape.press(sender);
            context.setPacketHandled(true);
        }
    }

    public record State(int count, long expires, float chance, boolean escaped) {
        public void encode(FriendlyByteBuf buffer) {
            buffer.writeVarInt(count);
            buffer.writeLong(expires);
            buffer.writeFloat(chance);
            buffer.writeBoolean(escaped);
        }

        public static State decode(FriendlyByteBuf buffer) {
            return new State(buffer.readVarInt(), buffer.readLong(), buffer.readFloat(), buffer.readBoolean());
        }

        public static void handle(State packet, Supplier<NetworkEvent.Context> supplier) {
            DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> ClientFrozenEscape.apply(packet));
            supplier.get().setPacketHandled(true);
        }
    }
}
