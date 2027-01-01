package com.dsp2.genshinerc.common.network.sync.render;

import com.dsp2.genshinerc.common.network.GenshinercNetwork;
import com.dsp2.genshinerc.common.network.sync.packet.PlayerModelPacket.Model;
import com.dsp2.genshinerc.common.network.sync.packet.PlayerModelPacket.State;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.network.PacketDistributor;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

@Mod.EventBusSubscriber(modid = "genshinerc")
public final class PlayerModelSyncEvents {
    private static final Map<UUID, Model> ACTIVE = new HashMap<>();
    private static final Map<UUID, Model> PENDING = new HashMap<>();

    private PlayerModelSyncEvents() {}

    public static void select(ServerPlayer sender, Model model) {
        PENDING.put(sender.getUUID(), model);
    }

    // Coalesce repeated requests; resolve the current player again after respawn or dimension travel.
    @SubscribeEvent
    public static void flush(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || PENDING.isEmpty() || event.getServer().getTickCount() % 4 != 0) return;
        PENDING.forEach((id, model) -> {
            var player = event.getServer().getPlayerList().getPlayer(id);
            if (player == null || ACTIVE.getOrDefault(id, Model.OFF) == model) return;
            if (model == Model.OFF) ACTIVE.remove(id);
            else ACTIVE.put(id, model);
            assert ACTIVE.getOrDefault(id, Model.OFF) == model && ACTIVE.get(id) != Model.OFF;
            GenshinercNetwork.CHANNEL.send(PacketDistributor.TRACKING_ENTITY.with(() -> player), new State(id, model));
        });
        PENDING.clear();
    }

    @SubscribeEvent
    public static void start(PlayerEvent.StartTracking event) {
        if (event.getEntity() instanceof ServerPlayer viewer && event.getTarget() instanceof ServerPlayer target) {
            var model = ACTIVE.get(target.getUUID());
            if (model != null) GenshinercNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(() -> viewer),
                    new State(target.getUUID(), model));
        }
    }

    @SubscribeEvent
    public static void stop(PlayerEvent.StopTracking event) {
        if (event.getEntity() instanceof ServerPlayer viewer && event.getTarget() instanceof ServerPlayer target
                && ACTIVE.containsKey(target.getUUID())) {
            GenshinercNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(() -> viewer), new State(target.getUUID(), Model.OFF));
        }
    }

    @SubscribeEvent
    public static void logout(PlayerEvent.PlayerLoggedOutEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        UUID id = player.getUUID();
        PENDING.remove(id);
        if (ACTIVE.remove(id) != null) {
            GenshinercNetwork.CHANNEL.send(PacketDistributor.TRACKING_ENTITY.with(() -> player), new State(id, Model.OFF));
        }
    }

    @SubscribeEvent
    public static void stopped(ServerStoppedEvent event) {
        ACTIVE.clear();
        PENDING.clear();
    }
}
