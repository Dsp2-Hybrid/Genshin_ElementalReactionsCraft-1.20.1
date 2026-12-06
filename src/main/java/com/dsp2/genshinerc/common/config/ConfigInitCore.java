package com.dsp2.genshinerc.common.config;

import com.dsp2.genshinerc.client.render.hud.bar.config.BarConfig;
import com.dsp2.genshinerc.client.render.vfx.config.VFXConfig;
import com.dsp2.genshinerc.client.render.world.component.damageindicator.config.DamageIndicatorConfig;
import com.dsp2.genshinerc.common.network.handler.damageindicator.DamageIndicatorNetworkHandler;
import net.minecraftforge.fml.loading.FMLEnvironment;

public class ConfigInitCore {
    public static void init() {
        DamageIndicatorNetworkHandler.register();
        if (FMLEnvironment.dist.isClient()) {
            load();
        }
    }

    public static void load() {
        DamageIndicatorConfig.load();
        BarConfig.load();
        VFXConfig.load();
    }
}