package com.dsp2.genshinerc.common.core.combat.zhenmie;

import com.dsp2.genshinerc.common.core.combat.shield.ShieldManager;
import net.minecraft.world.entity.LivingEntity;
import net.minecraftforge.event.entity.living.LivingKnockBackEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid = "genshinerc")
public final class ZhenMieImpactEvents {
    private ZhenMieImpactEvents() {}

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onKnockback(LivingKnockBackEvent event) {
        LivingEntity entity = event.getEntity();
        if (entity.level().isClientSide()) return;

        if (ZhenMieImpactAPI.isImmune(entity) || ShieldManager.protectsFromImpact(entity)) {
            event.setCanceled(true);
            entity.hurtMarked = true;
            return;
        }

        double resolve = ZhenMieAttributeAPI.resolve(entity);
        double resistance = ZhenMieAttributeAPI.impactResistance(entity);
        double reduction = Math.min(0.25, (resolve * 0.0025 + resistance * 0.0025));
        event.setStrength((float) (event.getStrength() * (1.0 - reduction)));
    }
}