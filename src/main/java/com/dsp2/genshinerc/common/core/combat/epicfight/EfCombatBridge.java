package com.dsp2.genshinerc.common.core.combat.epicfight;

import com.dsp2.genshinerc.common.core.combat.zhenmie.AttackIntensity;
import com.dsp2.genshinerc.common.core.combat.zhenmie.ClashResult;
import com.dsp2.genshinerc.common.core.combat.zhenmie.ZhenMieAttributeAPI;
import com.dsp2.genshinerc.common.core.combat.shield.ShieldManager;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import yesman.epicfight.world.capabilities.EpicFightCapabilities;
import yesman.epicfight.world.capabilities.entitypatch.LivingEntityPatch;
import yesman.epicfight.world.damagesource.EpicFightDamageSource;
import yesman.epicfight.world.damagesource.StunType;

import java.util.Optional;

public final class EfCombatBridge {
    private static final float HEAVY_IMPACT = 2.0f;

    private EfCombatBridge() {}

    public static void applyStun(LivingEntity entity, ClashResult result) {
        if (result != null) applyStun(entity, result.stunType(), result.stunSeconds());
    }

    public static void applyStun(LivingEntity entity, StunType type, float seconds) {
        if (entity == null || type == null || !(seconds > 0f) || ShieldManager.protectsFromImpact(entity)) return;
        applyStunDirect(entity, type, seconds);
    }

    public static void applyStunDirect(LivingEntity entity, StunType type, float seconds) {
        if (entity == null || type == null || !(seconds > 0f)) return;
        try {
            Optional<?> patch = EpicFightCapabilities.getUnparameterizedEntityPatch(entity, LivingEntityPatch.class);
            if (patch != null && patch.isPresent()) ((LivingEntityPatch<?>) patch.get()).applyStun(type, seconds);
        } catch (NoSuchMethodError ignored) {
        }
    }

    public static boolean hasCombatPatch(LivingEntity entity) {
        if (entity == null) return false;
        try {
            Optional<?> patch = EpicFightCapabilities.getUnparameterizedEntityPatch(entity, LivingEntityPatch.class);
            return patch != null && patch.isPresent();
        } catch (NoSuchMethodError ignored) {
            return false;
        }
    }

    public static AttackIntensity classify(DamageSource source) {
        if (source instanceof EpicFightDamageSource ef) {
            if (ef.getStunType() == StunType.KNOCKDOWN) return AttackIntensity.ASSAULT;
            if (ef.calculateImpact() >= HEAVY_IMPACT) return AttackIntensity.HEAVY;
        }
        return AttackIntensity.LIGHT;
    }

    public static float durationScale(LivingEntity entity) {
        return (float) ZhenMieAttributeAPI.staggerDurationMultiplier(entity);
    }

    public static float knockupScale(LivingEntity entity) {
        return (float) ZhenMieAttributeAPI.knockupMultiplier(entity);
    }
}