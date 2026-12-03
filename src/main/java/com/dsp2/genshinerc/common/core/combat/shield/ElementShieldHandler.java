package com.dsp2.genshinerc.common.core.combat.shield;

import com.dsp2.genshinerc.common.config.ServerConfig;
import com.dsp2.genshinerc.common.core.combat.epicfight.ZhenMieCombatEvents;
import com.dsp2.genshinerc.common.core.combat.zhenmie.ZhenMieHitMotion;
import com.dsp2.genshinerc.common.core.combat.zhenmie.ZhenMieManager;
import com.dsp2.genshinerc.common.core.damage.DamageKind;
import com.dsp2.genshinerc.common.core.damage.DamageMapper;
import com.dsp2.genshinerc.common.core.damage.EnvironmentDamageHandler;
import com.dsp2.genshinerc.common.core.reaction.ReactionDamage;
import com.dsp2.genshinerc.common.core.reaction.ReactionParticles;
import com.dsp2.genshinerc.common.core.reaction.ReactionSoundEvents;
import com.dsp2.genshinerc.server.render.damageindicator.DamageServerEventHandler;
import net.minecraft.world.entity.LivingEntity;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid = "genshinerc")
public final class ElementShieldHandler {
    private ElementShieldHandler() {}

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onHurt(LivingHurtEvent event) {
        LivingEntity entity = event.getEntity();
        float amount = event.getAmount();
        if (entity.level().isClientSide() || !(amount > 0f) || !Float.isFinite(amount)) return;

        var source = event.getSource();
        if (EnvironmentDamageHandler.bypassesProtection(source)) return;

        LivingEntity attacker = source.getEntity() instanceof LivingEntity living ? living : null;
        float multiplier = ZhenMieManager.incomingMultiplier(entity, attacker);
        if (multiplier > 1f) {
            amount = (float) Math.min(Float.MAX_VALUE, (double) amount * multiplier);
            event.setAmount(amount);
        }

        if (!ServerConfig.SHIELD_ENABLED.get()) return;
        DamageKind kind = DamageMapper.classify(source);
        if (kind.isTrue()) return;

        boolean protectedFromImpact = ShieldManager.protectsFromImpact(entity);
        float rockCost = ReactionDamage.overloadShieldCost(entity, source);
        ShieldManager.AbsorbResult result = ShieldManager.absorbElemental(entity, amount, kind, rockCost);
        if (result.blocked() <= 0f) return;

        if (protectedFromImpact) ZhenMieHitMotion.markShieldedHit(entity, source);
        ZhenMieCombatEvents.onElementShielded(entity, source, amount, result.blocked());

        if (result.shieldSpent() > 0f) {
            DamageServerEventHandler.shieldAbsorb(entity, result.shieldSpent(), kind.indicatorKey());
            if (!result.broke()) {
                ReactionSoundEvents.playShieldHit(entity);
                ReactionParticles.spawnShieldHit(entity, result.shieldElement());
            }
        }

        float left = amount - result.blocked();
        if (left <= 0.001f) {
            ZhenMieHitMotion.explicitHitLaunch(entity, source, amount);
            event.setAmount(0f);
            event.setCanceled(true);
        } else {
            event.setAmount(left);
        }
    }
}
