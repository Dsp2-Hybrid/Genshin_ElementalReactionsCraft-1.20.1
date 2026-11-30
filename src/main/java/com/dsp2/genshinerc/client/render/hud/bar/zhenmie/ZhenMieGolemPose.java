package com.dsp2.genshinerc.client.render.hud.bar.zhenmie;

import com.dsp2.genshinerc.client.render.hud.bar.ClientCombatBars;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.world.entity.animal.IronGolem;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderLivingEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.IdentityHashMap;
import java.util.Map;

@Mod.EventBusSubscriber(modid = "genshinerc", value = Dist.CLIENT)
public final class ZhenMieGolemPose {
    private static final Map<PoseStack, IronGolem> ACTIVE = new IdentityHashMap<>();

    private ZhenMieGolemPose() {}

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void pre(RenderLivingEvent.Pre<?, ?> event) {
        if (!(event.getEntity() instanceof IronGolem golem)) return;
        ClientZhenMieState state = ClientCombatBars.zhenMie(golem.getId());
        if (state == null || state.clash() == null) return;
        float stance = state.stance();
        if (stance <= 0.001f || ACTIVE.containsKey(event.getPoseStack())) return;
        PoseStack poses = event.getPoseStack();
        poses.pushPose();
        float yaw = golem.yBodyRotO + (golem.yBodyRot - golem.yBodyRotO) * event.getPartialTick();
        poses.translate(0, -0.24f * stance, 0);
        poses.mulPose(Axis.YP.rotationDegrees(-yaw));
        poses.mulPose(Axis.XP.rotationDegrees(33f * stance));
        poses.mulPose(Axis.YP.rotationDegrees(yaw));
        ACTIVE.put(poses, golem);
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void post(RenderLivingEvent.Post<?, ?> event) {
        if (ACTIVE.get(event.getPoseStack()) == event.getEntity()) {
            ACTIVE.remove(event.getPoseStack());
            event.getPoseStack().popPose();
        }
    }
}
