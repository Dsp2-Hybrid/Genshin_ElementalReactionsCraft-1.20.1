package com.dsp2.genshinerc.common.core.combat.zhenmie;

import com.dsp2.genshinerc.common.core.combat.shield.ShieldManager;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

import java.util.Map;
import java.util.WeakHashMap;

public final class ZhenMieOverloadMotion {
    private record Admission(Level level, long tick, boolean allowed, boolean shielded) {}

    private static final Map<LivingEntity, Admission> ADMISSIONS = new WeakHashMap<>();

    private ZhenMieOverloadMotion() {}

    public static void observeDamageInterval(LivingEntity victim, long now, boolean allowed) {
        ADMISSIONS.put(victim, new Admission(victim.level(), now, allowed,
                allowed && ShieldManager.protectsFromImpact(victim)));
    }

    public static int consumeAdmission(LivingEntity victim) {
        Admission admission = ADMISSIONS.remove(victim);
        if (!isCurrent(victim, admission) || !admission.allowed()) return 0;
        return admission.shielded() ? -1 : 1;
    }

    public static void recordDamage(LivingEntity victim, DamageSource source, float damage) {
        Admission admission = ADMISSIONS.get(victim);
        if (!isCurrent(victim, admission) || !admission.allowed() || admission.shielded()
                || ZhenMieHitMotion.wasShielded(victim, source)
                || !ZhenMieManager.hasParalysisSequence(victim) || !ZhenMieHitMotion.canPush(victim)) return;

        Vec3 origin = source.getSourcePosition();
        if (origin == null && source.getEntity() != null) origin = source.getEntity().position();
        Vec3 away = origin == null ? victim.getLookAngle().scale(-1.0) : victim.position().subtract(origin);
        if (away.horizontalDistanceSqr() < 1.0e-6) away = victim.getLookAngle().scale(-1.0);
        away = new Vec3(away.x, 0.0, away.z).normalize();

        float ratio = Mth.clamp(damage / Math.max(1f, victim.getMaxHealth()) * 2f, 0f, 1f);
        double side = Mth.lerp(ratio, 0.25f, 0.58f) * (1.0 - ZhenMieImpactAPI.knockbackResistance(victim));
        double up = ZhenMieHitMotion.canLift(victim)
                ? Mth.lerp(ratio, 0.36f, 0.69f) * ZhenMieAttributeAPI.impactResistanceMultiplier(victim) : 0.0;
        ZhenMieHitMotion.queueOverloadFallback(victim, away.scale(side).add(0.0, up, 0.0));
    }

    public static void tick() {
        ADMISSIONS.entrySet().removeIf(entry -> entry.getKey() == null
                || !isCurrent(entry.getKey(), entry.getValue()));
    }

    private static boolean isCurrent(LivingEntity victim, Admission admission) {
        return admission != null && admission.level() == victim.level()
                && admission.tick() == victim.level().getGameTime();
    }

    public static void clear() {
        ADMISSIONS.clear();
    }
}
