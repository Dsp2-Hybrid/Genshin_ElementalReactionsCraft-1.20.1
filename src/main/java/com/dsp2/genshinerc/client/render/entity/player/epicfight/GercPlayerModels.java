package com.dsp2.genshinerc.client.render.entity.player.epicfight;

import com.dsp2.genshinerc.GenshinERC;
import com.dsp2.genshinerc.client.render.entity.player.epicfight.api.EpicFightPlayerModelRegistry;
import com.dsp2.genshinerc.common.network.sync.packet.PlayerModelPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.FMLClientSetupEvent;

import java.util.List;

@Mod.EventBusSubscriber(modid = GenshinERC.MODID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.MOD)
public final class GercPlayerModels {
    public static final ResourceLocation BIPED = ResourceLocation.fromNamespaceAndPath("epicfight", "entity/biped");
    public static final ResourceLocation NACHONEKO = PlayerModelPacket.Model.NACHONEKO.id;

    private GercPlayerModels() {}

    @SubscribeEvent
    public static void setup(FMLClientSetupEvent event) {
        event.enqueueWork(() -> {
            EpicFightPlayerModelRegistry.registerSkeleton(BIPED, List.of(
                    "Root", "Thigh_R", "Leg_R", "Knee_R", "Thigh_L", "Leg_L", "Knee_L", "Torso", "Chest", "Head",
                    "Shoulder_R", "Arm_R", "Hand_R", "Tool_R", "Elbow_R",
                    "Shoulder_L", "Arm_L", "Hand_L", "Tool_L", "Elbow_L"));
            EpicFightPlayerModelRegistry.registerModel(NACHONEKO, BIPED);
        });
    }
}
