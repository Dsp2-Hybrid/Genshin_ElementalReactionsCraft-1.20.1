package com.dsp2.genshinerc.common.core.reaction;

import com.dsp2.genshinerc.GenshinERC;
import com.dsp2.genshinerc.common.config.ServerConfig;
import com.dsp2.genshinerc.common.core.element.ElementAuraManager;
import com.dsp2.genshinerc.common.core.element.ElementGauge;
import com.dsp2.genshinerc.common.core.element.ElementType;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid = GenshinERC.MODID)
public final class EnvironmentalReactions {
    private EnvironmentalReactions() {}

    @SubscribeEvent(priority = EventPriority.NORMAL)
    public static void onHurt(LivingHurtEvent event) {
        LivingEntity entity = event.getEntity();
        if (entity.level().isClientSide() || !entity.isAlive() || entity.isSpectator()
                || !(event.getAmount() > 0f) || !event.getSource().is(DamageTypes.ON_FIRE)
                || !ServerConfig.NATURAL_ENABLED.get()) return;

        float rest = ElementReactions.natural(entity, ElementType.PYRO, 0.3f);
        if (rest <= 1.0e-4f) return;
        float current = ElementAuraManager.amount(entity, ElementType.PYRO);
        float amount = Math.min(2.0f, current + rest);
        if (amount > current) {
            ElementAuraManager.apply(entity, ElementType.PYRO, amount,
                    ElementGauge.durationTicksFromUnits(amount / ElementGauge.AURA_TAX));
        }
    }
}
