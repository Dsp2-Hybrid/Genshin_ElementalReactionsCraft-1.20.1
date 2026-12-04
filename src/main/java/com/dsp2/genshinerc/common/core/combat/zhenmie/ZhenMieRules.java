package com.dsp2.genshinerc.common.core.combat.zhenmie;

import net.minecraft.util.Mth;

public final class ZhenMieRules {
    public static final float PARALYSIS_MAX_POINT = 0.40f;
    public static final float LONG_STAGGER_MIN_POINT = PARALYSIS_MAX_POINT;
    public static final float KNOCKDOWN_MIN_POINT = 0.20f;
    public static final float KNOCKUP_MIN_POINT = 0f;
    public static final int MIN_CLASH_STAGGER_TICKS = 4;
    public static final double MIN_CLASH_LAUNCH_VELOCITY = 0.20;
    public static final double MIN_CLASH_FLIGHT_RISE = 0.20;
    public static final int MAX_PARALYSIS_FLIGHT_TICKS = 80;
    private static final float MIN_COLLISION_FACTOR = 0.30f;
    public static final float MIE_KEPT_AFTER_CLASH = 0.50f;
    public static final int ZHEN_DECAY_DELAY_TICKS = 60;
    public static final float ZHEN_DECAY_PER_TICK = 1.0f;
    public static final int MIE_DECAY_DELAY_TICKS = 140;
    public static final float MIE_DECAY_PER_TICK = 0.4f;
    public static final int DECAY_SYNC_INTERVAL = 4;
    public static final int STAGGER_MEMORY_STEP = 120;
    public static final int DIRECT_IMPACT_IMMUNITY_TICKS = 12;
    public static final int COMMON_IMMUNITY_TICKS = 80;
    public static final int COMMON_IMMUNITY_FADE_TICKS = 100;
    public static final float SUPPRESSION_MIN = 0.38f;
    public static final float SUPPRESSION_MAX = 1.85f;
    public static final float SUPPRESSION_UP_DIVISOR = 35.0f;
    public static final float SUPPRESSION_DOWN_DIVISOR = 30.0f;
    public static final int MIN_PARALYSIS_TICKS = 92;
    public static final int MAX_PARALYSIS_TICKS = 240;
    public static final int MAX_HIT_STAGGER_TICKS = 80;
    public static final int PARALYSIS_RECOVERY_TICKS = 20;
    public static final int HIT_STAGGER_RECOVERY_TICKS = 10;

    private ZhenMieRules() {}

    public static float vulnerability(float meetingPoint) {
        return 0.28f + 0.27f * (1f - Mth.clamp(meetingPoint, 0f, 1f));
    }

    public static float resistanceMultiplier(double resistance) {
        double value = positive(resistance);
        if (value <= 0.75) return (float) (1.0 - value);
        return (float) Math.max(0.08, 0.25 / (1.0 + (value - 0.75) * 2.0));
    }

    public static float powerMultiplier(double power) {
        return (float) (1.0 + 2.8 * soft(power, 12.0));
    }

    public static float resolveMultiplier(double resolve, double force) {
        return (float) (1.0 - 0.60 * soft(positive(resolve) + positive(force) * 0.25, 18.0));
    }

    public static float critForceMultiplier(double force) {
        return (float) (1.0 + 1.5 * soft(force, 24.0));
    }

    public static double positive(double value) {
        return Double.isFinite(value) ? Math.max(0.0, value) : 0.0;
    }

    public static double soft(double value, double scale) {
        double x = positive(value);
        return x / (x + scale);
    }

    public static double levelPressure(int attackerLevel, int defenderLevel) {
        return Math.tanh(((double) attackerLevel - defenderLevel) / 45.0);
    }

    public static float impactImmunityMultiplier(long now, long directUntil, long commonUntil) {
        return immunityProgress(now, directUntil, commonUntil);
    }

    public static float commonImmunityMultiplier(long now, long commonUntil, long fadeUntil) {
        return immunityProgress(now, commonUntil, fadeUntil);
    }

    private static float immunityProgress(long now, long start, long end) {
        if (now < start) return 0f;
        if (now >= end) return 1f;
        float progress = (now - start) / (float) Math.max(1L, end - start);
        return progress * progress;
    }

    public static int staggerTicks(ClashResult result, int recentClashes) {
        return staggerTicks(result, recentClashes, 0.0, 0.0, representativePoint(result));
    }

    public static int staggerTicks(ClashResult result, int recentClashes, double resolve, double force,
                                   float meetingPoint) {
        return paralysisTicks(result, recentClashes, meetingPoint, 0f, 0.0,
                soft(force, 22.0), soft(resolve, 22.0), -1f,
                ZhenMieAttackAPI.defaults(AttackIntensity.LIGHT));
    }

    public static int paralysisTicks(ClashResult result, int recentClashes, float meetingPoint, float overflow,
                                     double levelPressure, double force, double resistance, float exposure,
                                     ZhenMieAttackAPI.Profile profile) {
        return paralysisTicks(result, recentClashes, meetingPoint, overflow, levelPressure, force, resistance,
                exposure, profile, 0f);
    }

    public static int paralysisTicks(ClashResult result, int recentClashes, float meetingPoint, float overflow,
                                     double levelPressure, double force, double resistance, float exposure,
                                     ZhenMieAttackAPI.Profile profile, float damageRatio) {
        if (result == ClashResult.LONG_STAGGER && exposure < 0f) {
            return clashStaggerTicks(profile, recentClashes, meetingPoint, overflow, levelPressure,
                    force, resistance, damageRatio);
        }
        boolean overload = exposure >= 0f;
        float point = safePoint(meetingPoint);
        double base = overload
                ? 103.0 + 17.0 * Mth.clamp(exposure, 0f, 1f) + 8.0 * (1.0 - point)
                : 152.0;
        double multiplier = profile.paralysisMultiplier();
        double scaled = multiplier <= 1.0 ? base * multiplier
                : base + 82.0 * (1.0 - Math.exp(-(multiplier - 1.0)));
        double raw = scaled + 36.0 * (1.0 - Math.exp(-profile.extraParalysisSeconds() / 2.0))
                + 14.0 * (profile.severity() - 1.0)
                + 21.0 * Mth.clamp(levelPressure, -1.0, 1.0)
                + 24.0 * Mth.clamp(force, 0.0, 1.0)
                + 19.0 * Mth.clamp(overflow, 0f, 1f)
                + 18.0 * Mth.clamp(damageRatio, 0f, 1f)
                - 25.0 * Mth.clamp(resistance, 0.0, 1.0)
                - 7.0 * Mth.clamp(recentClashes, 0, 4);
        int baseline = limitedDuration(raw, MIN_PARALYSIS_TICKS, 135, MAX_PARALYSIS_TICKS);
        return overload ? baseline : Math.round(baseline * clashLaunchFactor(point));
    }

    public static int clashStaggerTicks(ZhenMieAttackAPI.Profile profile, int recentClashes, float meetingPoint,
                                       float overflow, double levelPressure, double force, double resistance,
                                       float damageRatio) {
        double authored = switch (profile.intensity()) {
            case SILENT -> 31.0;
            case LIGHT -> 39.0;
            case HEAVY -> 48.0;
            case ASSAULT -> 55.0;
            case FINISHER -> 64.0;
        };
        double base = (authored + 9.0 * (profile.severity() - 1.0))
                * Mth.clamp(profile.staggerMultiplier(), 0.65f, 2.2f);
        double raw = base + 22.0 * (1.0 - Math.exp(-profile.extraStaggerSeconds()))
                + 24.0 * Mth.clamp(force, 0.0, 1.0)
                + 15.0 * Mth.clamp(levelPressure, -1.0, 1.0)
                + 13.0 * Mth.clamp(damageRatio, 0f, 1f)
                + 12.0 * Mth.clamp(overflow, 0f, 1f)
                - 24.0 * Mth.clamp(resistance, 0.0, 1.0)
                - 3.0 * Mth.clamp(recentClashes, 0, 4);
        int baseline = limitedDuration(raw, 14, 53, MAX_HIT_STAGGER_TICKS);
        float progress = (1f - safePoint(meetingPoint)) / (1f - PARALYSIS_MAX_POINT);
        return Math.max(MIN_CLASH_STAGGER_TICKS, Math.round(baseline * collisionFactor(progress)));
    }

    public static float clashLaunchFactor(float meetingPoint) {
        return collisionFactor((PARALYSIS_MAX_POINT - safePoint(meetingPoint)) / PARALYSIS_MAX_POINT);
    }

    private static float collisionFactor(float progress) {
        return Mth.lerp(Mth.clamp(progress, 0f, 1f), MIN_COLLISION_FACTOR, 1f);
    }

    private static float safePoint(float point) {
        return Float.isFinite(point) ? Mth.clamp(point, 0f, 1f) : 0f;
    }

    public static int hitStaggerTicks(ZhenMieAttackAPI.Profile profile, double levelPressure,
                                      double force, double resistance, float damageRatio) {
        int base = switch (profile.intensity()) {
            case SILENT -> 5;
            case LIGHT -> 8;
            case HEAVY -> 12;
            case ASSAULT -> 16;
            case FINISHER -> 21;
        };
        double raw = (base + 7.0 + 6.0 * (profile.severity() - 1.0)) * profile.staggerMultiplier()
                + profile.extraStaggerSeconds() * 20.0
                + 14.0 * Mth.clamp(force, 0.0, 1.0)
                + 8.0 * Mth.clamp(levelPressure, -1.0, 1.0)
                + 8.0 * Mth.clamp(damageRatio, 0f, 1f)
                - 14.0 * Mth.clamp(resistance, 0.0, 1.0);
        return limitedDuration(raw, 4, 23, 60);
    }

    private static int limitedDuration(double raw, int minimum, int knee, int maximum) {
        double headroom = maximum - knee;
        double ticks = raw <= knee ? raw : knee - headroom * Math.expm1((knee - raw) / headroom);
        return Mth.clamp((int) Math.round(ticks), minimum, maximum);
    }

    public static ClashResult classify(float meetingPoint) {
        float point = safePoint(meetingPoint);
        return point > PARALYSIS_MAX_POINT ? ClashResult.LONG_STAGGER : paralysisResult(point);
    }

    public static ClashResult paralysisResult(float meetingPoint) {
        return safePoint(meetingPoint) < KNOCKDOWN_MIN_POINT ? ClashResult.CRUSH : ClashResult.KNOCKDOWN;
    }

    private static float representativePoint(ClashResult result) {
        return switch (result) {
            case LONG_STAGGER -> 0.70f;
            case KNOCKDOWN -> 0.30f;
            case CRUSH -> 0.10f;
        };
    }

    public record Delta(float zhen, float mie) {
        public static final Delta NONE = new Delta(0f, 0f);
    }

    public static float maxCapacity(float maxHealth, int level) {
        return 40.0f * (float) Math.sqrt(Math.max(1.0, positive(maxHealth)) / 6.0)
                * (1f + Mth.clamp(level, 0, 120) * 0.0125f);
    }

    public static float suppression(int attackerLevel, int defenderLevel) {
        double difference = (double) attackerLevel - defenderLevel;
        double divisor = difference >= 0.0 ? SUPPRESSION_UP_DIVISOR : SUPPRESSION_DOWN_DIVISOR;
        return (float) Mth.clamp(Math.pow(2.0, difference / divisor), SUPPRESSION_MIN, SUPPRESSION_MAX);
    }

    public static float damageFactor(float damage) {
        return (float) Mth.clamp(Math.sqrt(positive(damage) / 6.0), 0.10, 10.0);
    }

    public static float hitFractionLimit(AttackIntensity intensity) {
        return switch (intensity) {
            case SILENT, LIGHT -> 0.08f;
            case HEAVY -> 0.20f;
            case ASSAULT -> 0.35f;
            case FINISHER -> 0.60f;
        };
    }

    public static Delta forDefense(AttackIntensity intensity, DefenseOutcome outcome) {
        return switch (outcome) {
            case DODGE -> Delta.NONE;
            case HIT -> switch (intensity) {
                case SILENT -> new Delta(0f, 5f);
                case LIGHT -> new Delta(0f, 8f);
                case HEAVY -> new Delta(0f, 18f);
                case ASSAULT -> new Delta(0f, 30f);
                case FINISHER -> new Delta(0f, 100f);
            };
            case BLOCK -> switch (intensity) {
                case SILENT -> new Delta(6f, 2.5f);
                case LIGHT -> new Delta(10f, 4f);
                case HEAVY -> new Delta(12f, 8f);
                case ASSAULT -> new Delta(15f, 15f);
                case FINISHER -> new Delta(0f, 60f);
            };
            case PARRY -> switch (intensity) {
                case SILENT -> new Delta(8f, 2f);
                case LIGHT -> new Delta(12f, 3.2f);
                case HEAVY -> new Delta(5f, 10f);
                case ASSAULT -> new Delta(5f, 18f);
                case FINISHER -> new Delta(0f, 40f);
            };
        };
    }

    public static Delta forDefense(AttackIntensity intensity, DefenseOutcome outcome, int attackerLevel,
                                   int defenderLevel, float damage, float capacity) {
        Delta base = forDefense(intensity, outcome);
        float factor = damageFactor(damage) * suppression(attackerLevel, defenderLevel);
        return limit(new Delta(base.zhen() * factor, base.mie() * factor),
                Math.max(0f, capacity) * hitFractionLimit(intensity));
    }

    public static Delta limit(Delta delta, float maximum) {
        float total = delta.zhen() + delta.mie();
        if (total <= maximum) return delta;
        if (maximum <= 0f || !Float.isFinite(total)) return Delta.NONE;
        float scale = maximum / total;
        return new Delta(delta.zhen() * scale, delta.mie() * scale);
    }

    public static float meetingPoint(float oldZhen, float oldMie, float deltaZhen, float deltaMie, float capacity) {
        if (!Float.isFinite(capacity) || capacity <= 0f) return 0f;
        double start = (double) oldZhen + oldMie;
        if (start >= capacity) return safePoint(oldZhen / capacity);
        double speed = (double) deltaZhen + deltaMie;
        if (deltaZhen >= 0f && deltaMie >= 0f && speed > 0.0) {
            double time = Mth.clamp((capacity - start) / speed, 0.0, 1.0);
            return safePoint((float) ((oldZhen + deltaZhen * time) / capacity));
        }
        double low = 0.0;
        double high = 1.0;
        for (int iteration = 0; iteration < 26; iteration++) {
            double time = (low + high) * 0.5;
            double zhen = Mth.clamp(oldZhen + deltaZhen * time, 0.0, capacity);
            double mie = Mth.clamp(oldMie + deltaMie * time, 0.0, capacity);
            if (zhen + mie >= capacity) high = time;
            else low = time;
        }
        return safePoint((float) ((oldZhen + deltaZhen * high) / capacity));
    }

    public static float knockupHeight(float meetingPoint, double force) {
        float peak = (float) (0.69 + 0.15 * soft(force, 24.0));
        return peak * clashLaunchFactor(meetingPoint);
    }

    public static float knockupHorizontal(float meetingPoint, double force) {
        float peak = (float) (0.58 + 0.20 * soft(force, 24.0));
        return peak * clashLaunchFactor(meetingPoint);
    }
}
