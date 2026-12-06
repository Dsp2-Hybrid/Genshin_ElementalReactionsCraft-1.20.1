package com.dsp2.genshinerc.common.network.packet.combat;

import com.dsp2.genshinerc.client.render.hud.bar.ClientCombatBars;
import com.dsp2.genshinerc.common.core.combat.shield.ShieldKind;
import com.dsp2.genshinerc.common.core.element.ElementType;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

public record SyncShieldPacket(int entityId, boolean hit, List<Entry> shields) {
    private static final int MAX_ENTRIES = 32;

    public record Entry(ShieldKind kind, @Nullable ElementType element, float amount, float max, int ticksLeft,
                        int durationTicks) {
        public Entry(ShieldKind kind, @Nullable ElementType element, float amount, float max, int ticksLeft) {
            this(kind, element, amount, max, ticksLeft, 0);
        }
    }

    public void encode(FriendlyByteBuf buf) {
        buf.writeVarInt(entityId);
        buf.writeBoolean(hit);
        buf.writeVarInt(shields.size());
        for (Entry entry : shields) {
            buf.writeEnum(entry.kind());
            buf.writeVarInt(entry.element() == null ? -1 : entry.element().ordinal());
            buf.writeFloat(entry.amount());
            buf.writeFloat(entry.max());
            buf.writeVarInt(entry.ticksLeft());
        }
        for (Entry entry : shields) buf.writeVarInt(entry.durationTicks());
    }

    public static SyncShieldPacket decode(FriendlyByteBuf buf) {
        int id = buf.readVarInt();
        boolean hit = buf.readBoolean();
        int size = buf.readVarInt();
        if (size < 0 || size > MAX_ENTRIES) throw new IllegalArgumentException("Bad shield count " + size);
        ElementType[] types = ElementType.values();
        List<Entry> entries = new ArrayList<>(size);
        for (int i = 0; i < size; i++) {
            ShieldKind kind = buf.readEnum(ShieldKind.class);
            int ordinal = buf.readVarInt();
            ElementType element = ordinal >= 0 && ordinal < types.length ? types[ordinal] : null;
            entries.add(new Entry(kind, element, buf.readFloat(), buf.readFloat(), buf.readVarInt()));
        }
        if (buf.isReadable()) {
            for (int i = 0; i < size; i++) {
                Entry old = entries.get(i);
                entries.set(i, new Entry(old.kind(), old.element(), old.amount(), old.max(), old.ticksLeft(),
                        buf.readVarInt()));
            }
        }
        return new SyncShieldPacket(id, hit, entries);
    }

    public static void handle(SyncShieldPacket msg, Supplier<NetworkEvent.Context> supplier) {
        NetworkEvent.Context context = supplier.get();
        if (context.getSender() == null) {
            context.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT,
                    () -> () -> ClientCombatBars.applyShield(msg)));
        }
        context.setPacketHandled(true);
    }
}
