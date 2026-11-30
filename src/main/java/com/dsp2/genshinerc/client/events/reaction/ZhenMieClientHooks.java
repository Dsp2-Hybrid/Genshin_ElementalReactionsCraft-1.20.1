package com.dsp2.genshinerc.client.events.reaction;

import com.dsp2.genshinerc.client.render.hud.bar.ClientCombatBars;
import com.dsp2.genshinerc.common.core.combat.epicfight.EfCombatBridge;
import com.dsp2.genshinerc.common.core.combat.epicfight.ZhenMieClip;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.LivingEntity;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ComputeFovModifierEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.FMLClientSetupEvent;
import yesman.epicfight.api.client.camera.EpicFightCameraAPI;
import yesman.epicfight.api.client.event.EpicFightClientHooks;

@Mod.EventBusSubscriber(modid = "genshinerc", value = Dist.CLIENT)
public final class ZhenMieClientHooks {
    private ZhenMieClientHooks() {}

    private static int left(LivingEntity entity) {
        if (entity == null) return 0;
        var state = ClientCombatBars.zhenMie(entity.getId());
        return state == null ? 0 : state.controlTicks();
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void fov(ComputeFovModifierEvent event) {
        if (left(event.getPlayer()) > 0) event.setNewFovModifier(1f);
    }

    @SubscribeEvent
    public static void tick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.START) return;
        var mc = Minecraft.getInstance();
        if (mc.level == null) return;
        if (left(mc.player) > 0) EpicFightCameraAPI.getInstance().zoomOut(0);
        for (var entity : mc.level.entitiesForRendering()) {
            if (entity instanceof LivingEntity living && left(living) > 0) EfCombatBridge.prepareClientParalysis(living);
        }
    }

    @SubscribeEvent
    public static void render(TickEvent.RenderTickEvent event) {
        if (event.phase != TickEvent.Phase.START) return;
        var level = Minecraft.getInstance().level;
        if (level == null) return;
        for (var player : level.players()) {
            var state = ClientCombatBars.zhenMie(player.getId());
            if (state != null && state.controlTicks() > 0 && Float.isFinite(state.downYaw())) {
                EfCombatBridge.lockPlayerModelYaw(player, state.downYaw());
            }
        }
    }

    @Mod.EventBusSubscriber(modid = "genshinerc", value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.MOD)
    public static final class Lifecycle {
        @SubscribeEvent
        public static void setup(FMLClientSetupEvent event) {
            event.enqueueWork(() -> {
                ZhenMieClip.setClientClock(ZhenMieClientHooks::left);
                EpicFightClientHooks.Camera.ACTIVATE_TPS_CAMERA.registerEvent(e -> {
                    if (left(Minecraft.getInstance().player) > 0) e.cancel();
                }, "genshinerc:zm_normal_camera", 80);
            });
        }
    }
}
