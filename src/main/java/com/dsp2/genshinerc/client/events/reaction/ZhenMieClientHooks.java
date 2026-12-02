package com.dsp2.genshinerc.client.events.reaction;

import com.dsp2.genshinerc.client.render.hud.bar.ClientCombatBars;
import com.dsp2.genshinerc.common.core.combat.epicfight.EfCombatBridge;
import com.dsp2.genshinerc.common.core.combat.epicfight.ZhenMieClip;
import com.dsp2.genshinerc.common.core.combat.zhenmie.ZhenMieHitMotion;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.LivingEntity;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ComputeFovModifierEvent;
import net.minecraftforge.client.event.MovementInputUpdateEvent;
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
        return state == null ? 0 : state.paralysisTicks();
    }

    public static boolean controlActive(LivingEntity entity) {
        if (entity == null) return false;
        var state = ClientCombatBars.zhenMie(entity.getId());
        return state != null && (state.controlTicks() > 0 || state.awaitingLanding());
    }

    public static boolean suppressZoom() {
        Minecraft mc = Minecraft.getInstance();
        return mc.player != null && mc.getCameraEntity() == mc.player && controlActive(mc.player);
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void blockInput(MovementInputUpdateEvent event) {
        if (event.getEntity() != Minecraft.getInstance().player || !controlActive(event.getEntity())) return;
        var input = event.getInput();
        input.forwardImpulse = input.leftImpulse = 0f;
        input.up = input.down = input.left = input.right = input.jumping = input.shiftKeyDown = false;
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void fov(ComputeFovModifierEvent event) {
        if (event.getPlayer() == Minecraft.getInstance().player && suppressZoom()) {
            event.setNewFovModifier(1f);
        }
    }

    @SubscribeEvent
    public static void tick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.START) return;
        var mc = Minecraft.getInstance();
        if (mc.level == null) return;
        if (suppressZoom()) EpicFightCameraAPI.getInstance().zoomOut(0);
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
            if (state != null && state.paralysisTicks() > 0 && Float.isFinite(state.downYaw())) {
                EfCombatBridge.lockPlayerModelYaw(player, state.downYaw());
            }
        }
    }

    @Mod.EventBusSubscriber(modid = "genshinerc", value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.MOD)
    public static final class Lifecycle {
        @SubscribeEvent
        public static void setup(FMLClientSetupEvent event) {
            event.enqueueWork(() -> {
                ZhenMieHitMotion.setClientControl(ZhenMieClientHooks::controlActive);
                ZhenMieHitMotion.setClientParalysis(entity -> left(entity) > 0);
                ZhenMieClip.setClientClock(ZhenMieClientHooks::left);
                EpicFightClientHooks.Camera.ACTIVATE_TPS_CAMERA.registerEvent(e -> {
                    if (suppressZoom()) e.cancel();
                }, "genshinerc:zm_normal_camera", 80);
                EpicFightClientHooks.Camera.BUILD_TRANSFORM_PRE.registerEvent(e -> {
                    Minecraft mc = Minecraft.getInstance();
                    if (suppressZoom() && !mc.options.getCameraType().isFirstPerson()
                            && e.getCamera().getEntity() == mc.player) {
                        e.cancel();
                    }
                }, "genshinerc:zm_normal_camera_transform", 80);
            });
        }
    }
}
