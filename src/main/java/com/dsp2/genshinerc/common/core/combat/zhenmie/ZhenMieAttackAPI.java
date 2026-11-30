package com.dsp2.genshinerc.common.core.combat.zhenmie;

import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import org.jetbrains.annotations.Nullable;
import yesman.epicfight.api.animation.types.AttackAnimation;
import yesman.epicfight.world.damagesource.EpicFightDamageSource;
import yesman.epicfight.world.damagesource.StunType;

import java.util.Collections;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.WeakHashMap;

public final class ZhenMieAttackAPI {
    private static final int ALL_PHASES = -1;

    private record MoveKey(@Nullable EntityType<?> attackerType, int phase) {}

    private static final Map<AttackAnimation, Map<MoveKey, Profile>> PROFILES = new WeakHashMap<>();
    private static final Map<DamageSource, Profile> BOUND =
            Collections.synchronizedMap(new WeakHashMap<>());
    private static final Map<AttackIntensity, Profile> DEFAULTS = new EnumMap<>(AttackIntensity.class);

    static {
        DEFAULTS.put(AttackIntensity.SILENT, builder(AttackIntensity.SILENT)
                .stagger(0f, 1f, 0f).launch(0f).build());
        DEFAULTS.put(AttackIntensity.LIGHT, builder(AttackIntensity.LIGHT)
                .severity(0.7f).stagger(0.07f, 1f, 0f).build());
        DEFAULTS.put(AttackIntensity.HEAVY, builder(AttackIntensity.HEAVY)
                .severity(1.08f).stagger(0.26f, 1f, 0f).paralysis(1.05f, 0f).build());
        DEFAULTS.put(AttackIntensity.ASSAULT, builder(AttackIntensity.ASSAULT)
                .severity(1.25f).stagger(0.48f, 1.1f, 0f).paralysis(1.15f, 0f).build());
        DEFAULTS.put(AttackIntensity.FINISHER, builder(AttackIntensity.FINISHER)
                .severity(1.55f).stagger(0.68f, 1.25f, 0.1f).paralysis(1.35f, 0.6f)
                .guard(true, 1f).build());
    }

    private ZhenMieAttackAPI() {}

    public record Profile(
            AttackIntensity intensity,
            float zhenMultiplier,
            float mieMultiplier,
            float flatZhen,
            float flatMie,
            float severity,
            float staggerChance,
            float staggerMultiplier,
            float extraStaggerSeconds,
            float paralysisMultiplier,
            float extraParalysisSeconds,
            boolean blockable,
            float blockChance,
            float launchMultiplier) {

        public Profile {
            Objects.requireNonNull(intensity);
            zhenMultiplier = bounded(zhenMultiplier, 0f, 12f);
            mieMultiplier = bounded(mieMultiplier, 0f, 12f);
            flatZhen = bounded(flatZhen, 0f, 100000f);
            flatMie = bounded(flatMie, 0f, 100000f);
            severity = bounded(severity, 0f, 4f);
            staggerChance = bounded(staggerChance, 0f, 1f);
            staggerMultiplier = bounded(staggerMultiplier, 0f, 8f);
            extraStaggerSeconds = bounded(extraStaggerSeconds, 0f, 10f);
            paralysisMultiplier = bounded(paralysisMultiplier, 0f, 8f);
            extraParalysisSeconds = bounded(extraParalysisSeconds, 0f, 30f);
            blockChance = bounded(blockChance, 0f, 1f);
            launchMultiplier = bounded(launchMultiplier, 0f, 4f);
        }

        public Builder edit() {
            return builder(intensity)
                    .buildup(zhenMultiplier, mieMultiplier)
                    .flatBuildup(flatZhen, flatMie)
                    .severity(severity)
                    .stagger(staggerChance, staggerMultiplier, extraStaggerSeconds)
                    .paralysis(paralysisMultiplier, extraParalysisSeconds)
                    .guard(blockable, blockChance)
                    .launch(launchMultiplier);
        }
    }

    public static final class Builder {
        private final AttackIntensity intensity;
        private float zhenMultiplier = 1f;
        private float mieMultiplier = 1f;
        private float flatZhen;
        private float flatMie;
        private float severity = 1f;
        private float staggerChance;
        private float staggerMultiplier = 1f;
        private float extraStaggerSeconds;
        private float paralysisMultiplier = 1f;
        private float extraParalysisSeconds;
        private boolean blockable = true;
        private float blockChance = 1f;
        private float launchMultiplier = 1f;

        private Builder(AttackIntensity intensity) {
            this.intensity = Objects.requireNonNull(intensity);
        }

        public Builder buildup(float zhen, float mie) {
            zhenMultiplier = zhen;
            mieMultiplier = mie;
            return this;
        }

        public Builder flatBuildup(float zhen, float mie) {
            flatZhen = zhen;
            flatMie = mie;
            return this;
        }

        public Builder severity(float value) {
            severity = value;
            return this;
        }

        public Builder stagger(float chance, float multiplier, float extraSeconds) {
            staggerChance = chance;
            staggerMultiplier = multiplier;
            extraStaggerSeconds = extraSeconds;
            return this;
        }

        public Builder paralysis(float multiplier, float extraSeconds) {
            paralysisMultiplier = multiplier;
            extraParalysisSeconds = extraSeconds;
            return this;
        }

        public Builder guard(boolean allowed, float chance) {
            blockable = allowed;
            blockChance = chance;
            return this;
        }

        public Builder launch(float multiplier) {
            launchMultiplier = multiplier;
            return this;
        }

        public Profile build() {
            return new Profile(intensity, zhenMultiplier, mieMultiplier, flatZhen, flatMie, severity,
                    staggerChance, staggerMultiplier, extraStaggerSeconds, paralysisMultiplier,
                    extraParalysisSeconds, blockable, blockChance, launchMultiplier);
        }
    }

    public static Builder builder(AttackIntensity intensity) {
        return new Builder(intensity);
    }

    public static Profile defaults(AttackIntensity intensity) {
        return DEFAULTS.get(Objects.requireNonNull(intensity));
    }

    public static void registerAnimation(AttackAnimation animation, Profile profile) {
        register(null, animation, ALL_PHASES, profile);
    }

    public static void registerAnimation(EntityType<?> attackerType, AttackAnimation animation, Profile profile) {
        register(Objects.requireNonNull(attackerType), animation, ALL_PHASES, profile);
    }

    public static void registerPhase(AttackAnimation animation, int phase, Profile profile) {
        checkPhase(animation, phase);
        register(null, animation, phase, profile);
    }

    public static void registerPhase(EntityType<?> attackerType, AttackAnimation animation, int phase, Profile profile) {
        checkPhase(animation, phase);
        register(Objects.requireNonNull(attackerType), animation, phase, profile);
    }

    private static void checkPhase(AttackAnimation animation, int phase) {
        if (phase < 0 || phase >= Objects.requireNonNull(animation).phases.length) {
            throw new IllegalArgumentException("Invalid Zhen-Mie phase index: " + phase);
        }
    }

    private static synchronized void register(@Nullable EntityType<?> attackerType, AttackAnimation animation,
                                              int phase, Profile profile) {
        Objects.requireNonNull(profile);
        PROFILES.computeIfAbsent(Objects.requireNonNull(animation), key -> new HashMap<>())
                .put(new MoveKey(attackerType, phase), profile);
    }

    public static void bind(DamageSource source, Profile profile) {
        BOUND.put(Objects.requireNonNull(source), Objects.requireNonNull(profile));
    }

    public static void capture(LivingEntity attacker, EpicFightDamageSource source, AttackAnimation animation,
                               @Nullable AttackAnimation.Phase phase) {
        if (attacker.level().isClientSide() || source == null || BOUND.containsKey(source)) return;
        Profile profile = lookup(animation, attacker.getType(), phaseIndex(animation, phase));
        if (profile != null) bind(source, profile);
    }

    @Nullable
    private static synchronized Profile lookup(AttackAnimation animation, @Nullable EntityType<?> type, int phase) {
        Map<MoveKey, Profile> entries = PROFILES.get(animation);
        if (entries == null) return null;
        Profile profile = entries.get(new MoveKey(type, phase));
        if (profile == null) profile = entries.get(new MoveKey(null, phase));
        if (profile == null) profile = entries.get(new MoveKey(type, ALL_PHASES));
        if (profile == null) profile = entries.get(new MoveKey(null, ALL_PHASES));
        return profile;
    }

    private static int phaseIndex(AttackAnimation animation, @Nullable AttackAnimation.Phase phase) {
        if (phase != null) {
            for (int index = 0; index < animation.phases.length; index++) {
                if (animation.phases[index] == phase) return index;
            }
        }
        return ALL_PHASES;
    }

    @Nullable
    public static Profile registered(DamageSource source) {
        Profile bound = BOUND.get(source);
        if (bound != null) return bound;
        if (source instanceof EpicFightDamageSource epicSource
                && epicSource.getAnimation() != null
                && epicSource.getAnimation().get() instanceof AttackAnimation animation) {
            EntityType<?> type = source.getEntity() == null ? null : source.getEntity().getType();
            return lookup(animation, type, ALL_PHASES);
        }
        return null;
    }

    public static Profile resolve(DamageSource source) {
        Profile registered = registered(source);
        return registered == null ? defaults(inferIntensity(source)) : registered;
    }

    public static AttackIntensity inferIntensity(DamageSource source) {
        if (source instanceof EpicFightDamageSource epicSource) {
            StunType type = epicSource.getStunType();
            if (type == StunType.KNOCKDOWN || type == StunType.NEUTRALIZE) return AttackIntensity.ASSAULT;
            if (type == StunType.LONG || epicSource.calculateImpact() >= 2f) return AttackIntensity.HEAVY;
        }
        return AttackIntensity.LIGHT;
    }

    private static float bounded(float value, float minimum, float maximum) {
        if (!Float.isFinite(value)) throw new IllegalArgumentException("Non-finite Zhen-Mie profile value");
        return Mth.clamp(value, minimum, maximum);
    }
}
