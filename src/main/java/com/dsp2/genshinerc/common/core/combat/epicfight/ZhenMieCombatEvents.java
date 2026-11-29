package com.dsp2.genshinerc.common.core.combat.epicfight;

import com.dsp2.genshinerc.common.core.combat.zhenmie.DefenseOutcome;
import com.dsp2.genshinerc.common.core.combat.zhenmie.ZhenMieManager;
import com.dsp2.genshinerc.common.core.reaction.ReactionDamage;
import com.dsp2.genshinerc.common.core.reaction.Reaction;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraftforge.event.entity.living.LivingDamageEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import yesman.epicfight.world.entity.eventlistener.TakeDamageEvent;

@Mod.EventBusSubscriber(modid = "genshinerc")
public final class ZhenMieCombatEvents {
    private ZhenMieCombatEvents() {}

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onDamage(LivingDamageEvent event) {
        LivingEntity victim = event.getEntity();
        if (victim.level().isClientSide() || !(event.getAmount() > 0f)) return;

        event.setAmount(event.getAmount() * ZhenMieManager.incomingMultiplier(victim));
        var source = event.getSource();
        Reaction reaction = ReactionDamage.reactionOf(source);
        if (reaction != null && reaction != Reaction.SUPERCONDUCT) return;
        if (source.getEntity() == null && reaction == null) return;

        LivingEntity attacker = source.getEntity() instanceof LivingEntity living ? living : null;
        ZhenMieManager.applyDefense(victim, attacker, EfCombatBridge.classify(source),
                DefenseOutcome.HIT, event.getAmount());
        if (attacker != null) ZhenMieManager.markCombat(attacker);
    }

    public static void onGuard(LivingEntity defender, TakeDamageEvent.Attack event) {
        if (ReactionDamage.reactionOf(event.getDamageSource()) != null) return;
        DefenseOutcome outcome = event.isParried() ? DefenseOutcome.PARRY : DefenseOutcome.BLOCK;
        LivingEntity attacker = event.getDamageSource().getEntity() instanceof LivingEntity living ? living : null;
        float damage = attacker == null ? 1.0f : (float) attacker.getAttributeValue(Attributes.ATTACK_DAMAGE);
        ZhenMieManager.applyDefense(defender, attacker, EfCombatBridge.classify(event.getDamageSource()), outcome, damage);
    }
}
