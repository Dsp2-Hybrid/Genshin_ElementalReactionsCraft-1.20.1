package com.dsp2.genshinerc.common.network.packet.combat;

import com.dsp2.genshinerc.client.render.hud.bar.ClientCombatBars;
import com.dsp2.genshinerc.common.core.combat.zhenmie.ClashResult;
import com.dsp2.genshinerc.common.core.combat.zhenmie.ZhenMieHitMotion;
import com.dsp2.genshinerc.common.core.combat.zhenmie.ZhenMieMotionTrace;
import net.minecraft.client.Minecraft;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;
import org.jetbrains.annotations.Nullable;

import java.util.function.Supplier;

public record SyncZhenMiePacket(int entityId, float zhen, float mie, boolean zhenBuff, boolean mieBuff,
                                boolean decaying, @Nullable ClashResult clash, float clashPoint, int staggerTicks,
                                float breakPower, float crushPower, float resolve,
                                float breakResistance, float crushResistance, float critForce,
                                long paralysisStart, long paralysisEnd, float modelYaw,
                                @Nullable Vec3 impactVelocity, boolean impactHorizontal, boolean impactVertical) {

    public SyncZhenMiePacket(int entityId, float zhen, float mie, boolean zhenBuff, boolean mieBuff,
                            boolean decaying, @Nullable ClashResult clash, float clashPoint, int staggerTicks,
                            float breakPower, float crushPower, float resolve, float breakResistance,
                            float crushResistance, float critForce, long paralysisStart, long paralysisEnd,
                            float modelYaw) {
        this(entityId, zhen, mie, zhenBuff, mieBuff, decaying, clash, clashPoint, staggerTicks,
                breakPower, crushPower, resolve, breakResistance, crushResistance, critForce,
                paralysisStart, paralysisEnd, modelYaw, null, false, false);
    }

    public SyncZhenMiePacket(int entityId, float zhen, float mie, boolean zhenBuff, boolean mieBuff,
                            boolean decaying, @Nullable ClashResult clash, float clashPoint, int staggerTicks,
                            float breakPower, float crushPower, float resolve, float breakResistance,
                            float crushResistance, float critForce, long paralysisStart, long paralysisEnd) {
        this(entityId, zhen, mie, zhenBuff, mieBuff, decaying, clash, clashPoint, staggerTicks,
                breakPower, crushPower, resolve, breakResistance, crushResistance, critForce,
                paralysisStart, paralysisEnd, Float.NaN);
    }

    public SyncZhenMiePacket(int entityId, float zhen, float mie, boolean zhenBuff, boolean mieBuff,
                            boolean decaying, @Nullable ClashResult clash, float clashPoint, int staggerTicks,
                            float breakPower, float crushPower, float resolve, float breakResistance,
                            float crushResistance, float critForce) {
        this(entityId, zhen, mie, zhenBuff, mieBuff, decaying, clash, clashPoint, staggerTicks,
                breakPower, crushPower, resolve, breakResistance, crushResistance, critForce, 0L, 0L);
    }

    public static SyncZhenMiePacket impact(int entityId, Vec3 velocity, boolean horizontal, boolean vertical) {
        return new SyncZhenMiePacket(entityId, 0f, 0f, false, false, false, null, 0f, 0,
                0f, 0f, 0f, 0f, 0f, 0f, 0L, 0L, Float.NaN, velocity, horizontal, vertical);
    }

    public void encode(FriendlyByteBuf buf) {
        boolean impact = impactVelocity != null;
        if (!impact) ZhenMieMotionTrace.controlPacket(false, this);

        buf.writeVarInt(entityId);
        buf.writeFloat(zhen);
        buf.writeFloat(mie);
        int flags = (zhenBuff ? 1 : 0) | (mieBuff ? 2 : 0) | (decaying ? 4 : 0);
        if (impact) flags |= 8 | (impactHorizontal ? 16 : 0) | (impactVertical ? 32 : 0);
        buf.writeByte(flags);
        buf.writeByte(clash == null ? -1 : clash.ordinal());
        buf.writeFloat(clashPoint);
        buf.writeVarInt(staggerTicks);
        buf.writeFloat(breakPower);
        buf.writeFloat(crushPower);
        buf.writeFloat(resolve);
        buf.writeFloat(breakResistance);
        buf.writeFloat(crushResistance);
        buf.writeFloat(critForce);
        buf.writeLong(paralysisStart);
        buf.writeLong(paralysisEnd);
        buf.writeFloat(modelYaw);

        if (impact) {
            buf.writeDouble(impactVelocity.x);
            buf.writeDouble(impactVelocity.y);
            buf.writeDouble(impactVelocity.z);
        }
    }

    public static SyncZhenMiePacket decode(FriendlyByteBuf buf) {
        int id = buf.readVarInt();
        float zhen = buf.readFloat();
        float mie = buf.readFloat();
        int flags = buf.readUnsignedByte();
        int ordinal = buf.readByte();
        ClashResult[] results = ClashResult.values();
        ClashResult clash = ordinal >= 0 && ordinal < results.length ? results[ordinal] : null;
        float clashPoint = buf.readFloat();
        int staggerTicks = buf.readVarInt();
        float breakPower = buf.readFloat();
        float crushPower = buf.readFloat();
        float resolve = buf.readFloat();
        float breakResistance = buf.readFloat();
        float crushResistance = buf.readFloat();
        float critForce = buf.readFloat();
        long start = buf.readLong();
        long end = buf.readLong();
        float yaw = buf.readableBytes() >= Float.BYTES ? buf.readFloat() : Float.NaN;

        Vec3 velocity = null;
        if ((flags & 8) != 0 && buf.readableBytes() >= 3 * Double.BYTES) {
            velocity = new Vec3(buf.readDouble(), buf.readDouble(), buf.readDouble());
        }

        return new SyncZhenMiePacket(id, zhen, mie, (flags & 1) != 0, (flags & 2) != 0, (flags & 4) != 0,
                clash, clashPoint, staggerTicks, breakPower, crushPower, resolve,
                breakResistance, crushResistance, critForce, start, end, yaw, velocity,
                (flags & 16) != 0, (flags & 32) != 0);
    }

    public static void handle(SyncZhenMiePacket msg, Supplier<NetworkEvent.Context> supplier) {
        NetworkEvent.Context context = supplier.get();
        if (context.getDirection().getReceptionSide().isClient()) {
            context.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT,
                    () -> () -> ClientDelivery.receive(msg)));
        }
        context.setPacketHandled(true);
    }

    private static final class ClientDelivery {
        private static void receive(SyncZhenMiePacket msg) {
            if (msg.impactVelocity() != null) {
                var player = Minecraft.getInstance().player;
                if (player != null && player.getId() == msg.entityId()) {
                    ZhenMieHitMotion.receivePlayerImpulse(player, msg.impactVelocity(),
                            msg.impactHorizontal(), msg.impactVertical());
                }
                return;
            }

            ZhenMieMotionTrace.controlPacket(true, msg);
            ClientCombatBars.applyZhenMie(msg);
        }
    }
}
