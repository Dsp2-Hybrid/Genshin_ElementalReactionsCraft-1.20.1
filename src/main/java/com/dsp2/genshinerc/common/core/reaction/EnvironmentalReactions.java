package com.dsp2.genshinerc.common.core.reaction;

import com.dsp2.genshinerc.GenshinERC;
import com.dsp2.genshinerc.common.config.ServerConfig;
import com.dsp2.genshinerc.common.core.element.*;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraftforge.event.entity.living.LivingDamageEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid = GenshinERC.MODID)
public final class EnvironmentalReactions {

    private EnvironmentalReactions() {}

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onDamage(LivingDamageEvent event) {
        var entity = event.getEntity();

        if (entity.level().isClientSide()) return;
        if (!entity.isAlive()) return;
        if (entity.isSpectator()) return;
        if (!(event.getAmount() > 0f)) return;
        if (!event.getSource().is(DamageTypes.ON_FIRE)) return;
        if (!ServerConfig.NATURAL_ENABLED.get()) return;
        if (entity.getRemainingFireTicks() <= 0) return;

        float restAmount = ElementReactions.naturalSupply(
                entity,
                ElementReactions.NaturalSource.IGNITION,
                ElementType.PYRO,
                0.30f,
                20
        );

        if (restAmount > 0.0001f) {
            ElementAuraManager.hold(entity, ElementType.PYRO, restAmount, 2f, 1);
        }
    }
}