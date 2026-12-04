package com.dsp2.genshinerc.common.network.base.combat;

import com.dsp2.genshinerc.client.render.hud.bar.ClientCombatBars;
import com.dsp2.genshinerc.common.core.combat.zhenmie.ClashResult;
import com.dsp2.genshinerc.common.core.combat.zhenmie.ZhenMieMotionTrace;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;
import org.jetbrains.annotations.Nullable;

import java.util.function.Supplier;

public record SyncZhenMiePacket(int entityId, float zhen, float mie, boolean zhenBuff, boolean mieBuff,
                                boolean decaying, @Nullable ClashResult clash, float clashPoint, int staggerTicks,
                                float breakPower, float crushPower, float resolve,
                                float breakResistance, float crushResistance, float critForce,
                                long paralysisStart, long paralysisEnd, float modelYaw) {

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

    public void encode(FriendlyByteBuf buf) {
        ZhenMieMotionTrace.controlPacket(false, this);
        buf.writeVarInt(entityId);
        buf.writeFloat(zhen);
        buf.writeFloat(mie);
        buf.writeByte((zhenBuff ? 1 : 0) | (mieBuff ? 2 : 0) | (decaying ? 4 : 0));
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
    }

    public static SyncZhenMiePacket decode(FriendlyByteBuf buf) {
        int id = buf.readVarInt();
        float zhen = buf.readFloat();
        float mie = buf.readFloat();
        int flags = buf.readByte();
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

        return new SyncZhenMiePacket(id, zhen, mie,
                (flags & 1) != 0,
                (flags & 2) != 0,
                (flags & 4) != 0,
                clash, clashPoint, staggerTicks, breakPower, crushPower, resolve,
                breakResistance, crushResistance, critForce, start, end, yaw);
    }

    public static void handle(SyncZhenMiePacket msg, Supplier<NetworkEvent.Context> ctx) {
        DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> {
            ZhenMieMotionTrace.controlPacket(true, msg);
            ClientCombatBars.applyZhenMie(msg);
        });
    }
}
