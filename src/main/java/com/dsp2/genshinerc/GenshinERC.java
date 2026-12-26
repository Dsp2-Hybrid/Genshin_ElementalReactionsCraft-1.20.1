package com.dsp2.genshinerc;

import com.dsp2.genshinerc.common.config.ServerConfig;
import com.dsp2.genshinerc.common.config.ConfigInitCore;
import com.dsp2.genshinerc.common.level.EntityLevelManager;
import com.dsp2.genshinerc.common.network.GenshinercNetwork;
import com.dsp2.genshinerc.common.registry.ModAttributes;
import com.dsp2.genshinerc.common.registry.ModEffects;
import com.dsp2.genshinerc.common.registry.ModEntities;
import com.dsp2.genshinerc.common.registry.ModItems;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.config.ModConfig;
import net.minecraftforge.fml.event.lifecycle.FMLCommonSetupEvent;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import com.dsp2.genshinerc.common.registry.block.ModBlocks;
import com.dsp2.genshinerc.common.registry.block.ModBlockEntities;


@Mod(GenshinERC.MODID)
public class GenshinERC {
    public static final String MODID = "genshinerc";

    public GenshinERC(FMLJavaModLoadingContext context) {
        IEventBus modEventBus = context.getModEventBus();

        //Config
        context.registerConfig(ModConfig.Type.SERVER, ServerConfig.SPEC);
        ConfigInitCore.init();
        MinecraftForge.EVENT_BUS.register(EntityLevelManager.class);

        //Network
        GenshinercNetwork.register();

        //Registries
        ModItems.REGISTRY.register(modEventBus);
        ModItems.TABS.register(modEventBus);
        ModEffects.REGISTRY.register(modEventBus);
        ModAttributes.REGISTRY.register(modEventBus);
        ModEntities.REGISTRY.register(modEventBus);
        ModBlocks.REGISTRY.register(modEventBus);
        ModBlockEntities.REGISTRY.register(modEventBus);


        modEventBus.addListener(this::onCommonSetup);
    }

    //Debug_HPATK++
    private void onCommonSetup(final FMLCommonSetupEvent event) {
        event.enqueueWork(() -> {
            try {
                java.lang.reflect.Field maxValueField = net.minecraft.world.entity.ai.attributes.RangedAttribute.class.getDeclaredField("maxValue");
                maxValueField.setAccessible(true);
                maxValueField.setDouble(net.minecraft.world.entity.ai.attributes.Attributes.MAX_HEALTH, 13107200.0D);
                maxValueField.setDouble(net.minecraft.world.entity.ai.attributes.Attributes.ATTACK_DAMAGE, 13107200.0D);
            } catch (Exception e) {
                System.err.println("Failed");
                e.printStackTrace();
            }
        });
    }
}
