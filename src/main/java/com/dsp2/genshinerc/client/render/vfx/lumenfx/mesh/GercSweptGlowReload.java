package com.dsp2.genshinerc.client.render.vfx.lumenfx.mesh;

import net.minecraft.server.packs.resources.ResourceManagerReloadListener;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterClientReloadListenersEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(
        modid = "genshinerc",
        value = Dist.CLIENT,
        bus = Mod.EventBusSubscriber.Bus.MOD
)
public final class GercSweptGlowReload {

    private GercSweptGlowReload() {
    }

    @SubscribeEvent
    public static void register(
            RegisterClientReloadListenersEvent event
    ) {
        event.registerReloadListener(
                (ResourceManagerReloadListener)
                        manager -> GercSweptGlow.reload()
        );
    }
}
