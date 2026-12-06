package com.dsp2.genshinerc.common.network.packet.reaction;

import com.dsp2.genshinerc.client.render.vfx.feature.light.apply.ReactionClientAaapLightVisuals;
import com.dsp2.genshinerc.common.network.GenshinercNetwork;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;
import net.minecraftforge.network.PacketDistributor;

import java.util.function.Supplier;

public record ReactionVisualPacket(ResourceLocation dimension, Kind kind, Vec3 position, int color,
                                   int entityId, long key, long expires, int duration, float radius) {
    public enum Kind {
        OVERLOAD, SUPERCONDUCT, CRYSTALLIZE, BLOOM, BURGEON, HYPERBLOOM, BLOCK, PARRY,
        ELECTRO_WATER, ELECTRO_ENTITY, SWIRL, MELT, VAPORIZE, FREEZE, SHATTER, ELECTRO_PULSE,
        BURNING, CATALYZE, AGGRAVATE, SPREAD, BLOOM_START, SHIELD_HIT, SHIELD_BREAK
    }

    public static void flash(ServerLevel level, Kind kind, Vec3 at, int color) {
        send(level, kind, at, color, -1, 0L, 0L, 0, 0f);
    }

    public static void flashFromCore(ServerLevel level, Kind kind, Vec3 at, int color, int coreId) {
        send(level, kind, at, color, coreId, 0L, 0L, 0, 0f);
    }

    public static void shieldBreak(ServerLevel level, Vec3 center, int color, float radius) {
        send(level, Kind.SHIELD_BREAK, center, color, -1, level.random.nextLong(), 0L, 0, radius);
    }

    public static void ambient(ServerLevel level, Kind kind, Vec3 at, int entityId, long key,
                               long expires, int duration, float radius) {
        send(level, kind, at, 0, entityId, key, expires, duration, radius);
    }

    private static void send(ServerLevel level, Kind kind, Vec3 at, int color, int entityId, long key,
                             long expires, int duration, float radius) {
        var packet = new ReactionVisualPacket(level.dimension().location(), kind, at, color, entityId,
                key, expires, duration, radius);
        GenshinercNetwork.CHANNEL.send(PacketDistributor.NEAR.with(
                () -> new PacketDistributor.TargetPoint(at.x, at.y, at.z, 48.0, level.dimension())), packet);
    }

    public void encode(FriendlyByteBuf buf) {
        buf.writeResourceLocation(dimension);
        buf.writeEnum(kind);
        buf.writeDouble(position.x);
        buf.writeDouble(position.y);
        buf.writeDouble(position.z);
        buf.writeInt(color);
        buf.writeVarInt(entityId);
        buf.writeLong(key);
        buf.writeLong(expires);
        buf.writeVarInt(duration);
        buf.writeFloat(radius);
    }

    public static ReactionVisualPacket decode(FriendlyByteBuf buf) {
        return new ReactionVisualPacket(buf.readResourceLocation(), buf.readEnum(Kind.class),
                new Vec3(buf.readDouble(), buf.readDouble(), buf.readDouble()), buf.readInt(),
                buf.readVarInt(), buf.readLong(), buf.readLong(), buf.readVarInt(), buf.readFloat());
    }

    public static void handle(ReactionVisualPacket packet, Supplier<NetworkEvent.Context> supplier) {
        var context = supplier.get();
        context.enqueueWork(() ->
                DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> ReactionClientAaapLightVisuals.receive(packet)));
        context.setPacketHandled(true);
    }
}
