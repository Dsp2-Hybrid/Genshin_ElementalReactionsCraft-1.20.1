package com.dsp2.genshinerc.common.core.combat.zhenmie;

import com.dsp2.genshinerc.common.registry.ModAttributes;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraftforge.registries.RegistryObject;

public final class ZhenMieAttributeAPI {
    private ZhenMieAttributeAPI() {}

    public static double breakPower(LivingEntity entity) { return value(entity, ModAttributes.ZHEN_MIE_BREAK_POWER); }
    public static double crushPower(LivingEntity entity) { return value(entity, ModAttributes.ZHEN_MIE_CRUSH_POWER); }
    public static double resolve(LivingEntity entity) { return value(entity, ModAttributes.ZHEN_MIE_RESOLVE); }
    public static double breakResistance(LivingEntity entity) { return value(entity, ModAttributes.ZHEN_MIE_BREAK_RESISTANCE); }
    public static double crushResistance(LivingEntity entity) { return value(entity, ModAttributes.ZHEN_MIE_CRUSH_RESISTANCE); }
    public static double critForce(LivingEntity entity) { return value(entity, ModAttributes.ZHEN_MIE_CRIT_FORCE); }
    public static double impactForce(LivingEntity entity) { return value(entity, ModAttributes.ZHEN_MIE_IMPACT_FORCE); }
    public static double impactResistance(LivingEntity entity) { return value(entity, ModAttributes.ZHEN_MIE_IMPACT_RESISTANCE); }
    public static double staggerResistance(LivingEntity entity) { return value(entity, ModAttributes.ZHEN_MIE_STAGGER_RESISTANCE); }
    public static double penetration(LivingEntity entity) { return value(entity, ModAttributes.ZHEN_MIE_PENETRATION); }
    public static double staggerForce(LivingEntity entity) { return value(entity, ModAttributes.ZHEN_MIE_STAGGER_FORCE); }

    public static void setBreakPower(LivingEntity entity, double value) { set(entity, ModAttributes.ZHEN_MIE_BREAK_POWER, value); }
    public static void setCrushPower(LivingEntity entity, double value) { set(entity, ModAttributes.ZHEN_MIE_CRUSH_POWER, value); }
    public static void setResolve(LivingEntity entity, double value) { set(entity, ModAttributes.ZHEN_MIE_RESOLVE, value); }
    public static void setBreakResistance(LivingEntity entity, double value) { set(entity, ModAttributes.ZHEN_MIE_BREAK_RESISTANCE, value); }
    public static void setCrushResistance(LivingEntity entity, double value) { set(entity, ModAttributes.ZHEN_MIE_CRUSH_RESISTANCE, value); }
    public static void setCritForce(LivingEntity entity, double value) { set(entity, ModAttributes.ZHEN_MIE_CRIT_FORCE, value); }
    public static void setImpactForce(LivingEntity entity, double value) { set(entity, ModAttributes.ZHEN_MIE_IMPACT_FORCE, value); }
    public static void setImpactResistance(LivingEntity entity, double value) { set(entity, ModAttributes.ZHEN_MIE_IMPACT_RESISTANCE, value); }
    public static void setStaggerResistance(LivingEntity entity, double value) { set(entity, ModAttributes.ZHEN_MIE_STAGGER_RESISTANCE, value); }
    public static void setPenetration(LivingEntity entity, double value) { set(entity, ModAttributes.ZHEN_MIE_PENETRATION, value); }
    public static void setStaggerForce(LivingEntity entity, double value) { set(entity, ModAttributes.ZHEN_MIE_STAGGER_FORCE, value); }

    public static double attackPowerMultiplier(LivingEntity entity) {
        return ZhenMieRules.powerMultiplier(breakPower(entity));
    }

    public static double controlForce(LivingEntity attacker) {
        return ZhenMieRules.soft(staggerForce(attacker) + 0.36 * impactForce(attacker)
                + 0.28 * crushPower(attacker) + 0.24 * critForce(attacker), 22.0);
    }

    public static double controlResistance(LivingEntity defender, LivingEntity attacker) {
        double resistance = ZhenMieRules.soft(resolve(defender) + staggerResistance(defender)
                + 0.30 * impactResistance(defender) + 0.30 * crushResistance(defender), 22.0);
        return resistance * (1.0 - 0.72 * penetrationMultiplier(attacker));
    }

    public static double staggerAttackPressure(LivingEntity attacker, LivingEntity defender) {
        double penetration = penetrationMultiplier(attacker);
        double attack = 1.35 * staggerForce(attacker) + 0.54 * impactForce(attacker)
                + 0.28 * breakPower(attacker) + 0.16 * crushPower(attacker)
                + 0.25 * critForce(attacker);
        double armor = 0.30 * breakResistance(defender) + 0.20 * crushResistance(defender);
        return Mth.clamp(ZhenMieRules.soft(attack, 24.0) + 0.18 * penetration
                - 0.13 * ZhenMieRules.soft(armor, 0.65) * (1.0 - penetration), 0.0, 1.0);
    }

    public static double staggerDefensivePressure(LivingEntity defender, LivingEntity attacker) {
        double resistance = 1.32 * staggerResistance(defender) + 0.75 * resolve(defender)
                + 0.50 * impactResistance(defender);
        double armor = ZhenMieRules.soft(breakResistance(defender) + 0.55 * crushResistance(defender), 0.8);
        double effective = 0.86 * ZhenMieRules.soft(resistance, 24.0) + 0.14 * armor;
        return Mth.clamp(effective * (1.0 - 0.78 * penetrationMultiplier(attacker)), 0.0, 1.0);
    }
    public static double staggerDurationMultiplier(LivingEntity entity) {
        return 1.0 - 0.60 * controlResistance(entity, null);
    }

    public static double staggerChanceMultiplier(LivingEntity entity) {
        return 1.0 - 0.70 * controlResistance(entity, null);
    }

    public static double impactMultiplier(LivingEntity entity) {
        return ZhenMieRules.critForceMultiplier(impactForce(entity) + critForce(entity) * 0.5);
    }

    public static double impactResistanceMultiplier(LivingEntity entity) {
        return 1.0 - 0.75 * ZhenMieRules.soft(impactResistance(entity) + resolve(entity) * 0.25, 24.0);
    }

    public static double penetrationMultiplier(LivingEntity entity) {
        return 0.85 * ZhenMieRules.soft(penetration(entity), 22.0);
    }

    public static double knockupMultiplier(LivingEntity entity) {
        return impactMultiplier(entity) * impactResistanceMultiplier(entity);
    }

    public static double damageMultiplierAgainstStaggered(LivingEntity attacker, LivingEntity defender) {
        double bonus = 0.35 + 0.55 * ZhenMieRules.soft(crushPower(attacker), 22.0);
        double resistance = 1.0 - ZhenMieRules.resistanceMultiplier(crushResistance(defender));
        return 1.0 + bonus * (1.0 - resistance * (1.0 - 0.75 * penetrationMultiplier(attacker)));
    }

    public static void add(LivingEntity entity, RegistryObject<Attribute> attribute, double amount) {
        if (entity == null || entity.level().isClientSide() || !Double.isFinite(amount)) return;
        AttributeInstance instance = entity.getAttribute(attribute.get());
        if (instance != null) {
            instance.setBaseValue(Mth.clamp(instance.getBaseValue() + amount, 0.0, 10000.0));
        }
    }

    private static void set(LivingEntity entity, RegistryObject<Attribute> attribute, double value) {
        if (entity == null || entity.level().isClientSide() || !Double.isFinite(value)) return;
        AttributeInstance instance = entity.getAttribute(attribute.get());
        if (instance != null) instance.setBaseValue(Mth.clamp(value, 0.0, 10000.0));
    }

    private static double value(LivingEntity entity, RegistryObject<Attribute> attribute) {
        if (entity == null) return 0.0;
        AttributeInstance instance = entity.getAttribute(attribute.get());
        return instance == null ? 0.0 : ZhenMieRules.positive(instance.getValue());
    }
}
