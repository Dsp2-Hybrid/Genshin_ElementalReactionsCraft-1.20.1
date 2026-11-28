package com.dsp2.genshinerc.common.core.combat.zhenmie;

import com.dsp2.genshinerc.common.registry.ModAttributes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraftforge.registries.RegistryObject;

public final class ZhenMieAttributeAPI {
    private ZhenMieAttributeAPI() {}

    public static double breakPower(LivingEntity e) { return value(e, ModAttributes.ZHEN_MIE_BREAK_POWER); }
    public static double crushPower(LivingEntity e) { return value(e, ModAttributes.ZHEN_MIE_CRUSH_POWER); }
    public static double resolve(LivingEntity e) { return value(e, ModAttributes.ZHEN_MIE_RESOLVE); }
    public static double breakResistance(LivingEntity e) { return value(e, ModAttributes.ZHEN_MIE_BREAK_RESISTANCE); }
    public static double crushResistance(LivingEntity e) { return value(e, ModAttributes.ZHEN_MIE_CRUSH_RESISTANCE); }
    public static double critForce(LivingEntity e) { return value(e, ModAttributes.ZHEN_MIE_CRIT_FORCE); }
    public static double impactForce(LivingEntity e) { return value(e, ModAttributes.ZHEN_MIE_IMPACT_FORCE); }
    public static double impactResistance(LivingEntity e) { return value(e, ModAttributes.ZHEN_MIE_IMPACT_RESISTANCE); }
    public static double staggerResistance(LivingEntity e) { return value(e, ModAttributes.ZHEN_MIE_STAGGER_RESISTANCE); }
    public static double penetration(LivingEntity e) { return value(e, ModAttributes.ZHEN_MIE_PENETRATION); }
    public static double staggerForce(LivingEntity e) { return value(e, ModAttributes.ZHEN_MIE_STAGGER_FORCE); }

    public static void setBreakPower(LivingEntity e, double v) { set(e, ModAttributes.ZHEN_MIE_BREAK_POWER, v); }
    public static void setCrushPower(LivingEntity e, double v) { set(e, ModAttributes.ZHEN_MIE_CRUSH_POWER, v); }
    public static void setResolve(LivingEntity e, double v) { set(e, ModAttributes.ZHEN_MIE_RESOLVE, v); }
    public static void setBreakResistance(LivingEntity e, double v) { set(e, ModAttributes.ZHEN_MIE_BREAK_RESISTANCE, v); }
    public static void setCrushResistance(LivingEntity e, double v) { set(e, ModAttributes.ZHEN_MIE_CRUSH_RESISTANCE, v); }
    public static void setCritForce(LivingEntity e, double v) { set(e, ModAttributes.ZHEN_MIE_CRIT_FORCE, v); }
    public static void setImpactForce(LivingEntity e, double v) { set(e, ModAttributes.ZHEN_MIE_IMPACT_FORCE, v); }
    public static void setImpactResistance(LivingEntity e, double v) { set(e, ModAttributes.ZHEN_MIE_IMPACT_RESISTANCE, v); }
    public static void setStaggerResistance(LivingEntity e, double v) { set(e, ModAttributes.ZHEN_MIE_STAGGER_RESISTANCE, v); }
    public static void setPenetration(LivingEntity e, double v) { set(e, ModAttributes.ZHEN_MIE_PENETRATION, v); }
    public static void setStaggerForce(LivingEntity e, double v) { set(e, ModAttributes.ZHEN_MIE_STAGGER_FORCE, v); }

    public static double attackPowerMultiplier(LivingEntity e) {
        return ZhenMieRules.powerMultiplier(breakPower(e));
    }

    public static double staggerDurationMultiplier(LivingEntity e) {
        double resolveValue = Math.max(0.0, resolve(e));
        double resistance = Math.max(0.0, staggerResistance(e));
        return Math.max(0.12, 1.0 / (1.0 + resolveValue * 0.08 + resistance * 0.06));
    }

    public static double staggerChanceMultiplier(LivingEntity e) {
        return Math.max(0.0, 1.0 / (1.0 + Math.max(0.0, staggerResistance(e)) * 0.05));
    }

    public static double impactMultiplier(LivingEntity e) {
        return ZhenMieRules.critForceMultiplier(Math.max(0.0, impactForce(e) + critForce(e) * 0.5));
    }

    public static double impactResistanceMultiplier(LivingEntity e) {
        double value = Math.max(0.0, impactResistance(e) + resolve(e) * 0.25);
        return Math.max(0.0, 1.0 / (1.0 + value * 0.05));
    }

    public static double penetrationMultiplier(LivingEntity e) {
        double value = Math.max(0.0, penetration(e));
        return Math.min(0.85, value / (value + 100.0));
    }

    public static double knockupMultiplier(LivingEntity e) {
        double force = Math.max(0.0, impactForce(e) + staggerForce(e) * 0.5);
        double resistance = Math.max(0.0, impactResistance(e) + staggerResistance(e) * 0.5);
        return Math.max(0.1, 1.0 + (force - resistance) / 100.0);
    }

    public static double damageMultiplierAgainstStaggered(LivingEntity attacker, LivingEntity defender) {
        double attackerPower = attacker == null ? 0.0 : crushPower(attacker);
        double defenderResistance = defender == null ? 0.0 : crushResistance(defender);
        double offense = Math.min(2.0, Math.max(0.0, attackerPower) / (Math.max(0.0, attackerPower) + 100.0) * 2.0);
        double defense = Math.min(0.85, Math.max(0.0, defenderResistance) / (Math.max(0.0, defenderResistance) + 100.0));
        return 1.5 + offense * (1.0 - defense);
    }

    public static void add(LivingEntity e, RegistryObject<Attribute> attribute, double amount) {
        if (e == null || e.level().isClientSide()) return;
        AttributeInstance instance = e.getAttribute(attribute.get());
        if (instance != null) {
            instance.setBaseValue(Math.max(0.0, Math.min(10000.0, instance.getBaseValue() + amount)));
        }
    }

    private static void set(LivingEntity e, RegistryObject<Attribute> attribute, double value) {
        if (e == null || e.level().isClientSide()) return;
        AttributeInstance instance = e.getAttribute(attribute.get());
        if (instance != null) {
            instance.setBaseValue(Math.max(0.0, Math.min(10000.0, value)));
        }
    }

    private static double value(LivingEntity e, RegistryObject<Attribute> attribute) {
        if (e == null) return 0.0;
        AttributeInstance instance = e.getAttribute(attribute.get());
        return instance == null ? 0.0 : Math.max(0.0, instance.getValue());
    }
}