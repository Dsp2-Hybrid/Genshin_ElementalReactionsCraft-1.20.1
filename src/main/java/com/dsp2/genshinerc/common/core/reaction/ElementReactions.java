package com.dsp2.genshinerc.common.core.reaction;

import com.dsp2.genshinerc.common.core.element.ElementGauge;
import com.dsp2.genshinerc.common.core.element.FrozenControl;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import com.dsp2.genshinerc.common.config.ServerConfig;
import com.dsp2.genshinerc.common.core.damage.DamageKind;
import com.dsp2.genshinerc.common.network.base.element.ReactionVisualPacket.Kind;
import net.minecraft.world.entity.player.Player;
import com.dsp2.genshinerc.common.core.damage.ElementalMath;
import com.dsp2.genshinerc.common.core.damage.ElementalStats;
import com.dsp2.genshinerc.common.core.element.ElementAuraManager;
import com.dsp2.genshinerc.common.core.element.ElementType;
import com.dsp2.genshinerc.common.registry.ModAttributes;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraftforge.registries.RegistryObject;
import org.jetbrains.annotations.Nullable;
import java.nio.charset.StandardCharsets;
import java.util.EnumSet;
import java.util.Map;
import java.util.UUID;

public final class ElementReactions {
    public enum NaturalSource {
        WATER, SWAMP_WATER, RAIN, SNOWFALL, POWDER_SNOW, LAVA, FIRE, SOUL_FIRE,
        NEAR_SWAMP, SNOW_SUPPORT, PLANT
    }

    private static final float EPS = 1.0e-4f;
    private static final String BLOOM_COOLDOWN = "GenshinERC_BloomReadyTick";
    private static final int BLOOM_INTERVAL = 20;
    private static final float MIN_NATURAL_SCALE = 0.25f;
    private static final float PRESSURE_PER_TICK = 0.016f;
    private static final float RECOVERY_PER_TICK = 0.0125f;

    private static final Map<LivingEntity, Long> CRYSTALLIZE_AT = new java.util.WeakHashMap<>();
    private static final Map<LivingEntity, java.util.EnumMap<Reaction, Long>> REACTION_COOLDOWNS =
            new java.util.WeakHashMap<>();
    private static final Map<LivingEntity, java.util.EnumMap<Reaction, Long>> NATURAL_EFFECTS =
            new java.util.WeakHashMap<>();
    private static final Map<LivingEntity, java.util.EnumMap<NaturalSource, NaturalPressure>> NATURAL_PRESSURE =
            new java.util.WeakHashMap<>();

    private static final class NaturalPressure {
        float scale = 1f;
        long lastSupply = Long.MIN_VALUE;
        int interval;
    }

    private record NaturalResult(ReactionResult reaction, float reactedUnits) {}
    public static float calcAmplify(ElementType trigger, ElementType aura) {
        if (trigger == ElementType.PYRO && aura == ElementType.HYDRO) return 1.5f;
        if (trigger == ElementType.HYDRO && aura == ElementType.PYRO) return 2.0f;
        if (trigger == ElementType.PYRO && (aura == ElementType.CRYO || aura == ElementType.FROZEN)) return 2.0f;
        if (trigger == ElementType.CRYO && aura == ElementType.PYRO) return 1.5f;
        return 1.0f;
    }

    public static boolean isAmpReaction(ElementType t, ElementType a) {
        return calcAmplify(t, a) > 1.0f;
    }
    private static final UUID SUPERCONDUCT_SHRED = UUID.fromString("5b9c2a52-7a3e-4a1d-9d0c-3f6a7e1b8c01");
    private static boolean naturalMode;
    public static final float TNT_GAUGE_CENTER = 3.0f;
    public static final float TNT_GAUGE_EDGE = 0.4f;

    private ElementReactions() {}

    public static boolean isNatural() { return naturalMode; }

    public static void tick() {
        ElectroChargedTracker.tick();
        WorldElementFields.tick();
        BurningTracker.tick();
        ResistanceShred.tick();
        OverloadImpulse.tick();
        ReactionText.tick();
    }
    public static void reset() {
        ElectroChargedTracker.reset();
        WorldElementFields.reset();
        BurningTracker.reset();
        ResistanceShred.reset();
        ReactionDamage.reset();
        ReactionText.reset();
        OverloadImpulse.reset();
        CRYSTALLIZE_AT.clear();
        REACTION_COOLDOWNS.clear();
        NATURAL_EFFECTS.clear();
        NATURAL_PRESSURE.clear();
    }
    public static float tntGauge(double distance, double radius) {
        if (radius <= 1.0e-4) return TNT_GAUGE_CENTER;
        double t = Math.max(0.0, Math.min(1.0, distance / radius));
        return (float) (TNT_GAUGE_CENTER + (TNT_GAUGE_EDGE - TNT_GAUGE_CENTER) * t);
    }

    public static ReactionResult trigger(LivingEntity target, @Nullable Entity attacker, ElementType trigger, float units) {
        return run(target, attacker, trigger, units, false, false);
    }

    public static ReactionResult triggerProbe(
            LivingEntity target,
            @Nullable Entity attacker,
            ElementType trigger,
            float units) {
        thawProbeTarget(target, attacker, trigger, units);
        return run(target, attacker, trigger, units, false, false, true, false);
    }

    public static ReactionResult triggerProbeFalloff(
            LivingEntity target,
            @Nullable Entity attacker,
            ElementType trigger,
            float units,
            float falloff) {
        thawProbeTarget(target, attacker, trigger, units);
        ReactionResult result = run(target, attacker, trigger, units, false, false, true, true);
        if (target != attacker && ReactionTargets.isEnemy(attacker, target)) {
            ReactionDamage.dealProbeFalloff(target, attacker, DamageKind.fromElement(trigger),
                    ElementalStats.of(attacker), falloff);
        }
        return result;
    }

    private static void thawProbeTarget(LivingEntity target, @Nullable Entity attacker, ElementType trigger, float units) {
        if (trigger == ElementType.PYRO && target != attacker && Float.isFinite(units) && units > EPS) {
            com.dsp2.genshinerc.common.core.element.FrozenEscape.thaw(target, true);
        }
    }

    public static void forceSendText(LivingEntity target, ReactionResult rr) {
        if (rr == null || rr.reactions().isEmpty()) return;
        for (Reaction r : rr.reactions()) {
            ReactionText.send(target, r, r.first(), r.second(), true);
        }
    }

    public static float natural(LivingEntity target, ElementType type, float units) {
        return resolveNatural(target, type, units, true).reaction().remaining();
    }

    public static float naturalSupply(LivingEntity target, NaturalSource source,
                                      ElementType type, float units, int interval) {
        if (!Float.isFinite(units) || units <= EPS || interval < 1
                || target.level().isClientSide() || !target.isAlive()) return 0f;

        long now = target.level().getGameTime();
        NaturalPressure pressure = NATURAL_PRESSURE
                .computeIfAbsent(target, ignored -> new java.util.EnumMap<>(NaturalSource.class))
                .computeIfAbsent(source, ignored -> new NaturalPressure());

        if (pressure.lastSupply != Long.MIN_VALUE) {
            long elapsed = now - pressure.lastSupply;
            if (elapsed < 0L) {
                pressure.scale = 1f;
            } else {
                long quietTicks = Math.max(0L, elapsed - pressure.interval);
                pressure.scale = Math.min(1f, pressure.scale + RECOVERY_PER_TICK * Math.min(120L, quietTicks));
            }
        }

        float effective = units * pressure.scale;
        NaturalResult result = resolveNatural(target, type, effective, true);
        int weight = Math.min(interval, 4);
        float fraction = Math.max(0f, Math.min(1f, result.reactedUnits() / effective));
        pressure.scale = fraction > EPS
                ? Math.max(MIN_NATURAL_SCALE, pressure.scale - PRESSURE_PER_TICK * weight * fraction)
                : Math.min(1f, pressure.scale + RECOVERY_PER_TICK * weight);
        pressure.lastSupply = now;
        pressure.interval = interval;
        return result.reaction().remaining();
    }
    private static NaturalResult resolveNatural(LivingEntity target, ElementType trigger,
                                                 float units, boolean allowElectroCharged) {
        ReactionResult result = new ReactionResult();
        result.setRemaining(units);
        if (target.level().isClientSide() || !target.isAlive() || !Float.isFinite(units) || units <= EPS) {
            return new NaturalResult(result, 0f);
        }

        float remaining = units;
        boolean previous = naturalMode;
        naturalMode = true;
        try {
            for (ElementType aura : ReactionRules.order(trigger)) {
                if (remaining <= EPS || !target.isAlive()) break;
                if (ElementAuraManager.amount(target, aura) <= EPS) continue;

                Reaction reaction = ReactionRules.rule(trigger, aura);
                if (reaction == null || (reaction == Reaction.ELECTRO_CHARGED && !allowElectroCharged)) continue;
                if (reaction == Reaction.FREEZE && FrozenControl.resistance(target) >= 1.0) continue;

                boolean consumes = reaction.consumes() || reaction == Reaction.BURNING
                        || reaction == Reaction.ELECTRO_CHARGED || reaction == Reaction.SHATTER;
                float used = 0f;
                float input = 0f;

                if (consumes) {
                    float ratio = trigger == ElementType.PYRO && aura == ElementType.HYDRO
                            ? 1.5f : ReactionRules.ratio(trigger, aura);
                    used = ElementAuraManager.consumeNatural(target, aura, remaining * ratio);
                    if (used <= 0f) continue;
                    input = Math.min(remaining, used / ratio);
                    remaining = Math.max(0f, remaining - input);
                }

                if (reaction == Reaction.FREEZE) {
                    if (!ElementAuraManager.addFreeze(target, 2f * Math.min(input, used), true)) continue;
                }
                if (target.isUnderWater() && (reaction == Reaction.SWIRL || reaction == Reaction.CRYSTALLIZE)) continue;
                if (reaction.once() && result.has(reaction)) continue;
                if (!allowNaturalEffect(target, reaction)) continue;
                result.add(reaction);

                switch (reaction) {
                    case FREEZE -> {
                        ReactionSoundEvents.playFreeze(target);
                        ReactionParticles.spawnFreeze(target);
                    }
                    case SHATTER -> {
                        ReactionSoundEvents.playShatter(target);
                        ReactionParticles.spawnShatter(target);
                        ReactionDamage.deal(target, null, DamageKind.PHYSICAL, reaction, ElementalStats.NONE);
                    }
                    case ELECTRO_CHARGED -> ElectroChargedTracker.startNatural(target, Math.min(input, used));
                    case BURNING -> {
                        effect(reaction, target, null, ElementalStats.NONE, trigger, aura, used, input, result);
                        ReactionDamage.deal(target, null, DamageKind.PYRO, reaction, ElementalStats.NONE);
                    }
                    default -> effect(reaction, target, null, ElementalStats.NONE, trigger, aura, used, input, result);
                }
                ReactionText.send(target, reaction, trigger, aura);
            }
        } finally {
            naturalMode = previous;
        }

        result.setRemaining(remaining);
        return new NaturalResult(result, units - remaining);
    }

    private static boolean bloomReady(LivingEntity target, long now) {
        return !target.getPersistentData().contains(BLOOM_COOLDOWN)
                || now >= target.getPersistentData().getLong(BLOOM_COOLDOWN);
    }

    private static void markBloom(LivingEntity target, long now) {
        target.getPersistentData().putLong(BLOOM_COOLDOWN, now + BLOOM_INTERVAL);
    }
    private static int sharedCooldown(Reaction reaction) {
        return switch (reaction) {
            case OVERLOAD, SUPERCONDUCT -> 8;
            case SWIRL -> 6;
            case ELECTRO_CHARGED -> 10;
            default -> 0;
        };
    }

    private static boolean allowNaturalEffect(LivingEntity target, Reaction reaction) {
        long now = target.level().getGameTime();
        if (reaction == Reaction.BLOOM && !bloomReady(target, now)) return false;
        if (reaction == Reaction.CRYSTALLIZE && now < CRYSTALLIZE_AT.getOrDefault(target, Long.MIN_VALUE)) {
            return false;
        }

        int shared = sharedCooldown(reaction);
        var combat = REACTION_COOLDOWNS.get(target);
        if (shared > 0 && combat != null && now < combat.getOrDefault(reaction, Long.MIN_VALUE)) return false;

        var effects = NATURAL_EFFECTS.computeIfAbsent(target, ignored -> new java.util.EnumMap<>(Reaction.class));
        if (now < effects.getOrDefault(reaction, Long.MIN_VALUE)) return false;

        int interval = switch (reaction) {
            case MELT, VAPORIZE -> 12;
            case FREEZE, CRYSTALLIZE, ELECTRO_CHARGED, BLOOM -> 20;
            case BURNING -> 10;
            default -> shared > 0 ? shared : 10;
        };
        effects.put(reaction, now + interval);
        if (shared > 0) {
            REACTION_COOLDOWNS.computeIfAbsent(target, ignored -> new java.util.EnumMap<>(Reaction.class))
                    .put(reaction, now + shared);
        }
        if (reaction == Reaction.CRYSTALLIZE) CRYSTALLIZE_AT.put(target, now + 20L);
        return true;
    }
    public static ReactionResult run(LivingEntity target, @Nullable Entity attacker, ElementType trigger, float units, boolean natural, boolean applyWear) {
        return run(target, attacker, trigger, units, natural, applyWear, true);
    }

    public static ReactionResult run(LivingEntity target, @Nullable Entity attacker, ElementType trigger, float units,
                                     boolean natural, boolean applyWear, boolean allowElectroCharged) {
        return run(target, attacker, trigger, units, natural, applyWear, allowElectroCharged, true);
    }

    public static ReactionResult run(LivingEntity target, @Nullable Entity attacker, ElementType trigger, float units,
                                     boolean natural, boolean applyWear, boolean allowElectroCharged,
                                     boolean allowAuraApplication) {
        if (natural) return resolveNatural(target, trigger, units, allowElectroCharged).reaction();
        ReactionResult result = new ReactionResult();
        result.setRemaining(units);
        if (target.level().isClientSide() || !target.isAlive() || !Float.isFinite(units) || units <= EPS) return result;
        boolean previous = naturalMode;
        naturalMode = natural;
        try {
            ElementalStats stats = ElementalStats.of(attacker);
            if (!natural && (trigger == ElementType.ELECTRO || trigger == ElementType.PYRO)) DendroCores.detonateNear(target, attacker, trigger);

            EnumSet<ElementType> before = EnumSet.noneOf(ElementType.class);
            before.addAll(ElementAuraManager.getAuras(target).keySet());

            float gauge = units;
            boolean consumedAny = false;
            boolean force = false;
            EnumSet<ElementType> swirled = EnumSet.noneOf(ElementType.class);

            for (ElementType aura : ReactionRules.order(trigger)) {
                if (gauge <= EPS) break;
                if (ElementAuraManager.amount(target, aura) <= EPS) continue;
                Reaction reaction = ReactionRules.rule(trigger, aura);
                if (reaction == null || (!allowElectroCharged && reaction == Reaction.ELECTRO_CHARGED)) continue;
                if (reaction == Reaction.FREEZE && FrozenControl.resistance(target) >= 1.0) continue;
                if (target.isUnderWater() && (reaction == Reaction.SWIRL || reaction == Reaction.CRYSTALLIZE)) continue;
                if (reaction == Reaction.CRYSTALLIZE
                        && target.level().getGameTime() < CRYSTALLIZE_AT.getOrDefault(target, Long.MIN_VALUE)) continue;

                long reactionNow = target.level().getGameTime();
                if (reaction == Reaction.BLOOM && !bloomReady(target, reactionNow)) continue;
                java.util.EnumMap<Reaction, Long> cooldowns =
                        REACTION_COOLDOWNS.computeIfAbsent(target, ignored -> new java.util.EnumMap<>(Reaction.class));
                long reactionCooldown = cooldowns.getOrDefault(reaction, Long.MIN_VALUE);
                if (reactionNow < reactionCooldown) continue;
                ElementType swirlElement = aura == ElementType.FROZEN ? ElementType.CRYO : aura;
                if (reaction == Reaction.SWIRL && swirled.contains(swirlElement)) continue;

                float used = 0f;
                float triggerUsed = 0f;
                if (reaction.consumes()) {
                    if (gauge <= EPS) continue;
                    float ratio = ReactionRules.ratio(trigger, aura);
                    used = ElementAuraManager.consume(target, aura, gauge * ratio, true);
                    if (used <= EPS) continue;
                    triggerUsed = used / ratio;
                    gauge = Math.max(0f, gauge - triggerUsed);
                    consumedAny = true;
                    if (reaction == Reaction.CRYSTALLIZE) {
                        CRYSTALLIZE_AT.put(target, target.level().getGameTime() + 20L);
                    }
                } else if (!before.contains(aura)) continue;

                if (reaction == Reaction.FREEZE) {
                    if (ElementAuraManager.addFreeze(target, 2f * Math.min(triggerUsed, used), false)) {
                        result.add(reaction);
                        ReactionSoundEvents.playFreeze(target);
                        ReactionParticles.spawnFreeze(target);
                        ReactionText.send(target, reaction, trigger, aura);
                    }
                    continue;
                }
                if (reaction == Reaction.SWIRL) swirled.add(swirlElement);
                boolean first = result.add(reaction);
                if (!first && reaction.once()) continue;
                int interval = sharedCooldown(reaction);
                if (interval > 0) cooldowns.put(reaction, reactionNow + interval);
                force |= effect(reaction, target, attacker, stats, trigger, aura, used, triggerUsed, result);

                ReactionText.send(target, reaction, trigger, aura);
            }
            result.setRemaining(gauge);

            if (allowAuraApplication && !natural && gauge > EPS && attachable(trigger) && (!consumedAny || force)) {
                if (consumedAny) {
                    ElementAuraManager.apply(target, trigger, gauge, ElementGauge.durationTicksFromUnits(gauge));
                } else {
                    ElementAuraManager.applyUnits(target, trigger, units);
                }
            }

            if (result.has(Reaction.BURNING)) BurningTracker.start(target, attacker);
            if (result.has(Reaction.ELECTRO_CHARGED)) ElectroChargedTracker.start(target, attacker, natural);
        } finally {
            naturalMode = previous;
        }
        return result;
    }

    public static boolean blunt(LivingEntity target, @Nullable Entity attacker) {
        if (target.level().isClientSide() || !ElementAuraManager.hasAura(target, ElementType.FROZEN)) return false;
        ReactionText.send(target, Reaction.SHATTER, ElementType.FROZEN, null);
        shatter(target, attacker, ElementalStats.of(attacker));
        return true;
    }

    private static boolean attachable(ElementType e) {
        return switch (e) { case PYRO, HYDRO, ELECTRO, CRYO, DENDRO -> true; default -> false; };
    }

    private static boolean effect(Reaction r, LivingEntity t, @Nullable Entity atk, ElementalStats s, ElementType trigger, ElementType aura, float used, float triggerUsed, ReactionResult res) {
        switch (r) {
            case MELT -> {
                if (res.amplify() == 1f) res.setAmplify(ElementalMath.amplify(trigger == ElementType.PYRO ? 2f : 1.5f, s.mastery()));
                ReactionSoundEvents.playMelt(t);
                ReactionParticles.spawnMelt(t);
            }
            case VAPORIZE -> {
                if (res.amplify() == 1f) res.setAmplify(ElementalMath.amplify(trigger == ElementType.HYDRO ? 2f : 1.5f, s.mastery()));
                ReactionSoundEvents.playVaporize(t);
                ReactionParticles.spawnVaporize(t);
            }
            case OVERLOAD -> {
                overload(t, atk, s);
                ReactionSoundEvents.playOverload(t);
                ReactionParticles.spawnOverload(t);
                OverloadVFX.play(t);
            }
            case SUPERCONDUCT -> {
                superconduct(t, atk, s);
            }
            case SHATTER -> {
                shatter(t, atk, s);
            }
            case SWIRL -> {
                swirl(t, atk, s, aura, used);
            }
            case CRYSTALLIZE -> {
                res.noteCrystallized(aura);
                crystallize(t, atk, aura, s);
                ReactionSoundEvents.playCrystallize(t);
                ReactionParticles.spawnCrystallize(t, aura);
            }
            case BLOOM -> {
                Entity owner = naturalMode && t instanceof Player ? t : atk;
                ElementalStats stats = owner == null ? s : ElementalStats.of(owner);
                long now = t.level().getGameTime();
                if (bloomReady(t, now)) {
                    markBloom(t, now);
                    if (DendroCores.spawn(t, owner, stats)) {
                        ReactionSoundEvents.playBloom(t);
                        ReactionParticles.spawnBloom(t);
                    }
                }
            }
            case CATALYZE -> {
                ElementAuraManager.quicken(t, used);
                ReactionSoundEvents.playCatalyze(t);
                ReactionParticles.spawnCatalyze(t);
            }
            case AGGRAVATE -> {
                res.raiseFlat(ElementalMath.catalyze(1.15f, s));
                ReactionSoundEvents.playAggravate(t);
                ReactionParticles.spawnAggravate(t);
            }
            case SPREAD -> {
                res.raiseFlat(ElementalMath.catalyze(1.25f, s));
                ReactionSoundEvents.playSpread(t);
                ReactionParticles.spawnSpread(t);
            }
            case ELECTRO_CHARGED -> {
                return true;
            }
            case BURNING -> {
                ReactionSoundEvents.playBurning(t);
                ReactionParticles.spawnBurning(t);
                return true;
            }
            default -> { }
        }
        return false;
    }

    private static final double SUPERCONDUCT_RADIUS = 2.5;

    public static void probeSuperconduct(ServerLevel level, @Nullable Entity attacker, Vec3 at) {
        if (level == null || at == null) return;
        superconductArea(level, at, null, attacker, ElementalStats.of(attacker));
    }

    public static void probeCrystallize(ServerLevel level, @Nullable LivingEntity attacker,
                                        Vec3 at, ElementType aura) {
        if (level == null || at == null || aura == null) return;
        ReactionSoundEvents.playCrystallize(level, net.minecraft.core.BlockPos.containing(at));
        ReactionParticles.spawnCrystallize(level, at, aura);
        if (attacker == null) return;
        float amount = (float) ElementalMath.crystallizeShield(
                ElementalStats.of(attacker).level(), ElementalStats.of(attacker).mastery());
        int ticks = Math.round(ServerConfig.CRYSTALLIZE_SECONDS.get().floatValue() * 20f);
        CrystallizeShardDrop.spawnAt(level, at, aura, amount, ticks);
        ReactionText.send(attacker, Reaction.CRYSTALLIZE, ElementType.GEO, aura);
    }

    private static void superconduct(LivingEntity target, @Nullable Entity attacker, ElementalStats stats) {
        if (!(target.level() instanceof ServerLevel level)) return;
        superconductArea(level, target.getBoundingBox().getCenter(), target, attacker, stats);
    }

    private static void superconductArea(ServerLevel level, Vec3 center, @Nullable LivingEntity primary,
                                           @Nullable Entity attacker, ElementalStats stats) {
        double radius = SUPERCONDUCT_RADIUS;
        ReactionVFX.flash(level, Kind.SUPERCONDUCT, center, 0);
        WorldReactionProbe.sphere(level, center, radius, attacker, ElementType.CRYO, 1.0f);

        int ticks = Math.round(ServerConfig.SUPERCONDUCT_RES_SECONDS.get().floatValue() * 20f);
        double shred = ServerConfig.SUPERCONDUCT_RES_SHRED.get();
        if (primary == null) {
            ReactionSoundEvents.playSuperconduct(level, net.minecraft.core.BlockPos.containing(center));
            ReactionParticles.spawnSuperconduct(level, center);
        } else {
            ReactionSoundEvents.playSuperconduct(primary);
        }

        AABB bounds = new AABB(center, center).inflate(radius);
        for (LivingEntity target : level.getEntitiesOfClass(LivingEntity.class, bounds,
                entity -> entity.isAlive() && !entity.isSpectator()
                        && (entity == primary || ReactionTargets.isEnemy(attacker, entity))
                        && WorldReactionProbe.intersectsSphere(entity.getBoundingBox(), center, radius))) {
            ReactionDamage.deal(target, attacker, DamageKind.CRYO, Reaction.SUPERCONDUCT, stats);
            if (!target.isAlive()) continue;
            ResistanceShred.apply(target, ModAttributes.PHYSICAL_RESISTANCE, SUPERCONDUCT_SHRED, shred, ticks);
            ReactionParticles.spawnSuperconduct(target);
            if (target != primary) ReactionText.send(target, Reaction.SUPERCONDUCT, ElementType.ELECTRO, ElementType.CRYO);
        }
        if (primary == null) ReactionText.at(level, center, Reaction.SUPERCONDUCT, ElementType.ELECTRO, ElementType.CRYO);
    }

    private static void overload(LivingEntity t, @Nullable Entity atk, ElementalStats s) {
        double radius = ServerConfig.OVERLOAD_RADIUS.get();
        Vec3 center = t.getBoundingBox().getCenter();
        ReactionDamage.dealOverload(t, atk, s, center);
        for (LivingEntity near : ReactionTargets.nearbyEnemies(t, atk, radius)) {
            ReactionDamage.dealOverload(near, atk, s, center);
        }
        OverloadImpulse.apply(t, atk, s);
    }
    private static void shatter(LivingEntity t, @Nullable Entity atk, ElementalStats s) {
        ElementAuraManager.remove(t, ElementType.FROZEN, true);
        ReactionSoundEvents.playShatter(t);
        ReactionParticles.spawnShatter(t);
        ReactionDamage.deal(t, atk, DamageKind.PHYSICAL, Reaction.SHATTER, s);
    }

    private static void swirl(LivingEntity t, @Nullable Entity atk, ElementalStats s, ElementType aura, float consumed) {
        ReactionText.within(new ReactionText.Scope(), () -> {
            swirlVolume(t, atk, s, aura, consumed);
            return null;
        });
    }

    private static void swirlVolume(LivingEntity t, @Nullable Entity atk, ElementalStats s, ElementType aura, float consumed) {
        ElementType swirled = aura == ElementType.FROZEN ? ElementType.CRYO : aura;
        DamageKind kind = DamageKind.fromElement(swirled);
        double radius = Math.max(0.1, ServerConfig.SWIRL_RADIUS.get());
        float spread = Math.min(ServerConfig.SWIRL_SPREAD_UNITS.get().floatValue(), consumed * 2f);
        Vec3 origin = t.getBoundingBox().getCenter();
        ReactionText.send(t, Reaction.SWIRL, ElementType.ANEMO, swirled);

        ReactionSoundEvents.playSwirl(t, swirled);
        ReactionParticles.spawnSwirl(t, swirled, radius);
        WorldElementFields.applySwirlToWorld(t, atk, swirled, spread, radius);
        ReactionDamage.dealSwirlScaled(t, atk, kind, s, 1f);
        shred(t, kind);

        if (atk instanceof LivingEntity owner && owner != t && owner.isAlive()) {
            float ownerUnits = spread * 0.5f;
            if (ownerUnits > EPS) {
                ElementAuraManager.applyUnits(owner, swirled, ownerUnits);
                ReactionParticles.spawnSwirl(owner, swirled, Math.min(1.0, radius * 0.35));
                ReactionText.send(owner, Reaction.SWIRL, ElementType.ANEMO, swirled, true);
            }
        }

        for (LivingEntity near : ReactionTargets.nearbyEnemies(t, atk, radius)) {
            if (!near.isAlive() || near == atk) continue;
            double distance = near.getBoundingBox().getCenter().distanceTo(origin);
            float falloff = (float) Math.max(0.5, 1.0 - 0.5 * Math.min(1.0, distance / radius));
            ReactionDamage.dealSwirlScaled(near, atk, kind, s, falloff);
            if (!near.isAlive()) continue;
            shred(near, kind);
            ReactionParticles.spawnSwirl(near, swirled, Math.min(1.0, radius * 0.3));
            float spreadUnits = spread * falloff;
            if (spreadUnits > EPS) {
                thawProbeTarget(near, atk, swirled, spreadUnits);
                ReactionResult spreadResult = trigger(near, atk, swirled, spreadUnits);
                forceSendText(near, spreadResult);
            }
        }
    }

    private static void shred(LivingEntity t, DamageKind kind) {
        RegistryObject<Attribute> attribute = kind.resistanceObject();
        if (attribute == null) return;
        UUID id = UUID.nameUUIDFromBytes(("genshinerc:swirl_shred:" + kind.name()).getBytes(StandardCharsets.UTF_8));
        int ticks = Math.round(ServerConfig.SWIRL_SHRED_SECONDS.get().floatValue() * 20f);
        ResistanceShred.apply(t, attribute, id, ServerConfig.SWIRL_SHRED.get(), ticks);
    }

    private static void crystallize(LivingEntity reactionTarget, @Nullable Entity atk, ElementType aura, ElementalStats s) {
        if (!(atk instanceof LivingEntity)) return;
        if (!(reactionTarget.level() instanceof ServerLevel level)) return;
        float amount = (float) ElementalMath.crystallizeShield(s.level(), s.mastery());
        int ticks = Math.round(ServerConfig.CRYSTALLIZE_SECONDS.get().floatValue() * 20f);
        CrystallizeShardDrop.spawnAt(level, reactionTarget.getBoundingBox().getCenter(), aura, amount, ticks);
    }

    public static void probeLightning(ServerLevel level, @Nullable LivingEntity attacker,
                                      Vec3 at, float units, double radius) {
        if (level == null || at == null || !Float.isFinite(units) || units <= 0f || radius <= 0.0) return;

        AABB bounds = new AABB(at, at).inflate(radius);
        for (LivingEntity target : level.getEntitiesOfClass(LivingEntity.class, bounds,
                entity -> entity.isAlive()
                        && entity.getBoundingBox().getCenter().distanceToSqr(at) <= radius * radius
                        && (attacker == null || entity == attacker || ReactionTargets.isEnemy(attacker, entity)))) {
            triggerProbe(target, attacker, ElementType.ELECTRO, units);
        }
    }

    public static void probeExplosion(ServerLevel level, @Nullable LivingEntity attacker,
                                      Vec3 at, float units, double radius) {
        if (level == null || at == null || !Float.isFinite(units) || units <= 0f || radius <= 0.0) return;

        AABB bounds = new AABB(at, at).inflate(radius);
        for (LivingEntity target : level.getEntitiesOfClass(LivingEntity.class, bounds,
                entity -> entity.isAlive()
                        && entity.getBoundingBox().getCenter().distanceToSqr(at) <= radius * radius
                        && (attacker == null || ReactionTargets.isEnemy(attacker, entity)))) {
            triggerProbe(target, attacker, ElementType.PYRO, units);
        }
    }

    public static void overloadAt(ServerLevel level, @Nullable LivingEntity attacker, Vec3 at) {
        ReactionText.within(new ReactionText.Scope(), () -> {
            overloadVolume(level, attacker, at);
            return null;
        });
    }

    private static void overloadVolume(ServerLevel level, @Nullable LivingEntity attacker, Vec3 at) {
        probeExplosion(level, attacker, at,
                Math.max(1.0f, ServerConfig.OVERLOAD_RADIUS.get().floatValue()),
                ServerConfig.OVERLOAD_RADIUS.get());
        double radius = ServerConfig.OVERLOAD_RADIUS.get();
        var targets = level.getEntitiesOfClass(LivingEntity.class, new AABB(at, at).inflate(radius),
                target -> ReactionTargets.isEnemy(attacker, target)
                        && target.getBoundingBox().getCenter().distanceToSqr(at) <= radius * radius);
        ElementalStats stats = ElementalStats.of(attacker);
        OverloadVFX.play(level, at);
        ReactionParticles.spawnOverload(level, at);
        ReactionSoundEvents.playOverload(level, net.minecraft.core.BlockPos.containing(at));
        for (LivingEntity target : targets) {
            ReactionText.send(target, Reaction.OVERLOAD, ElementType.ELECTRO, ElementType.PYRO);
            ReactionDamage.dealOverload(target, attacker, stats, at);
        }
        ReactionText.at(level, at, Reaction.OVERLOAD, ElementType.ELECTRO, ElementType.PYRO);
        OverloadImpulse.applyAt(level, at, attacker, stats, targets);
    }
}
