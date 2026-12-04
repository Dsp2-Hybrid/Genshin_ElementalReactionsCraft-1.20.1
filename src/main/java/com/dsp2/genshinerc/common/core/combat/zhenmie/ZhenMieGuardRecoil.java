package com.dsp2.genshinerc.common.core.combat.zhenmie;

import com.dsp2.genshinerc.common.level.EntityLevelManager;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import org.jetbrains.annotations.Nullable;

public final class ZhenMieGuardRecoil {
    private static final float PARRY_MULTIPLIER = 1.25f;
    private static final float REDUCED_GUARD_MULTIPLIER = 0.65f;
    private static final float ORDINARY_RECOIL_MULTIPLIER = 0.50f;
    private static final float PERFECT_PARRY_EXTRA_MIE = 50f;
    private static final float MAX_ZHEN_TO_MIE = 0.25f;
    private static final float RECOIL_FRACTION_SCALE = 0.55f;
    private static final float MAX_CAPACITY_FRACTION = 0.45f;
    private static final float MAX_FLAT_CAPACITY_BONUS = 0.08f;

    private record Weights(float mieMultiplier, float zhenShare) {}

    private ZhenMieGuardRecoil() {}

    public static void apply(LivingEntity defender, @Nullable LivingEntity attacker,
                             ZhenMieAttackAPI.Profile profile, DefenseOutcome outcome,
                             float guardedDamage, boolean reducedGuard) {
        if (outcome != DefenseOutcome.BLOCK && outcome != DefenseOutcome.PARRY) return;
        if (attacker == null || attacker == defender || defender.level().isClientSide()
                || attacker.level() != defender.level() || attacker.isRemoved()
                || !attacker.isAlive() || attacker.isSpectator()) return;
        if (!Float.isFinite(guardedDamage) || guardedDamage <= 0f) return;

        AttackIntensity intensity = profile.intensity();
        Weights weights = weights(intensity);
        boolean perfect = outcome == DefenseOutcome.PARRY && !reducedGuard;
        int attackerLevel = levelOf(attacker);
        int defenderLevel = levelOf(defender);
        float capacity = ZhenMieRules.maxCapacity(attacker.getMaxHealth(), attackerLevel);
        float levelScale = ZhenMieRules.suppression(defenderLevel, attackerLevel);
        float guardScale = reducedGuard ? REDUCED_GUARD_MULTIPLIER : perfect ? PARRY_MULTIPLIER : 1f;
        double resolveScale = 1.0 + 0.28 * ZhenMieRules.soft(ZhenMieAttributeAPI.resolve(defender), 22.0);
        double penetration = ZhenMieAttributeAPI.penetrationMultiplier(defender);
        double hitBase = ZhenMieRules.forDefense(intensity, DefenseOutcome.HIT).mie()
                * ZhenMieRules.damageFactor(guardedDamage);
        double recoilScale = weights.mieMultiplier() * levelScale * guardScale * resolveScale;

        double mie = (hitBase * profile.mieMultiplier() + profile.flatMie()) * recoilScale
                * ZhenMieRules.powerMultiplier(ZhenMieAttributeAPI.crushPower(defender))
                * effectiveResistance(ZhenMieAttributeAPI.crushResistance(attacker), penetration);
        double zhen = 0.0;
        float profileScale = Math.max(1f, profile.mieMultiplier());
        float flatBudget = profile.flatMie();
        if (weights.zhenShare() > 0f) {
            zhen = (hitBase * profile.zhenMultiplier() + profile.flatZhen()) * recoilScale * weights.zhenShare()
                    * ZhenMieRules.powerMultiplier(ZhenMieAttributeAPI.breakPower(defender))
                    * effectiveResistance(ZhenMieAttributeAPI.breakResistance(attacker), penetration);
            zhen = Math.min(zhen, mie * MAX_ZHEN_TO_MIE);
            profileScale = Math.max(profileScale, profile.zhenMultiplier());
            flatBudget += profile.flatZhen() * weights.zhenShare();
        }

        float authoredLimitScale = Math.min(1.85f, levelScale * (float) Math.sqrt(profileScale));
        float flatFraction = Math.min(MAX_FLAT_CAPACITY_BONUS, flatBudget * weights.mieMultiplier() / capacity);
        float limitFraction = Math.min(MAX_CAPACITY_FRACTION, guardScale
                * (ZhenMieRules.hitFractionLimit(intensity) * RECOIL_FRACTION_SCALE * authoredLimitScale + flatFraction));
        var base = ZhenMieRules.limit(new ZhenMieRules.Delta((float) zhen, (float) mie), capacity * limitFraction);

        float appliedZhen = perfect ? base.zhen() : base.zhen() * ORDINARY_RECOIL_MULTIPLIER;
        float appliedMie = perfect ? base.mie() + PERFECT_PARRY_EXTRA_MIE : base.mie() * ORDINARY_RECOIL_MULTIPLIER;
        ZhenMieManager.applyBuildup(attacker, defender, appliedZhen, appliedMie, ZhenMieAttackAPI.defaults(intensity));
    }

    private static Weights weights(AttackIntensity intensity) {
        return switch (intensity) {
            case SILENT -> new Weights(0.26f, 0f);
            case LIGHT -> new Weights(0.38f, 0f);
            case HEAVY -> new Weights(0.46f, 0.10f);
            case ASSAULT -> new Weights(0.52f, 0.13f);
            case FINISHER -> new Weights(0.56f, 0.16f);
        };
    }

    private static int levelOf(LivingEntity entity) {
        return entity instanceof Player player ? EntityLevelManager.getPlayerLevel(player)
                : EntityLevelManager.getLevel(entity);
    }

    private static double effectiveResistance(double resistance, double penetration) {
        double multiplier = ZhenMieRules.resistanceMultiplier(resistance);
        return multiplier + (1.0 - multiplier) * penetration;
    }
}
