package com.dsp2.genshinerc.common.core.combat.zhenmie;

import com.dsp2.genshinerc.common.core.combat.epicfight.EfCombatBridge;
import com.dsp2.genshinerc.common.core.combat.epicfight.ZhenMieClip;
import com.dsp2.genshinerc.common.core.combat.shield.ShieldManager;
import com.dsp2.genshinerc.common.core.element.FrozenControl;
import com.dsp2.genshinerc.common.core.reaction.OverloadImpulse;
import com.dsp2.genshinerc.common.level.EntityLevelManager;
import com.dsp2.genshinerc.common.network.GenshinercNetwork;
import com.dsp2.genshinerc.common.network.base.combat.SyncZhenMiePacket;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.network.PacketDistributor;
import org.jetbrains.annotations.Nullable;
import yesman.epicfight.api.animation.types.StaticAnimation;
import yesman.epicfight.api.asset.AssetAccessor;
import yesman.epicfight.world.damagesource.StunType;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;

public final class ZhenMieManager {
    private static final String NBT_KEY = "GenshinZhenMie";
    private static final float EPSILON = 0.0001f;
    private static final Map<LivingEntity, State> STATES = new WeakHashMap<>();
    private static final Set<LivingEntity> DIRTY = Collections.newSetFromMap(new WeakHashMap<>());
    private static net.minecraft.server.MinecraftServer lastServer;
    private static int lastServerTick = Integer.MIN_VALUE;

    private static final class State {
        float zhen;
        float mie;
        boolean zhenBuff;
        boolean mieBuff;
        boolean decaying;
        long lastCombatTick;
        long paralysisUntil;
        long hitStaggerUntil;
        long hitStaggerStart;
        long paralysisRecoveryUntil;
        long hitStaggerRecoveryUntil;
        long resistanceUntil;
        int recentClashes;
        float clashPoint;
        @Nullable ClashResult clash;
        @Nullable StunType pendingMotion;
        @Nullable AssetAccessor<? extends StaticAnimation> ownedMotion;
        long motionAfter;
        boolean waitForLanding;
        int flightParalysisTicks;
        long flightTimeout;
        double flightStartY;
        double flightRise;
        boolean flightImpulseApplied;
        boolean flightLeftGround;
        long flightLastProgress;
        double flightPreviousY;
        long paralysisStart;
        float downYaw = Float.NaN;

        boolean idle(long now) {
            return zhen <= 0f && mie <= 0f && !zhenBuff && !mieBuff && recentClashes == 0
                    && paralysisUntil == 0L && hitStaggerUntil == 0L && flightParalysisTicks == 0
                    && paralysisRecoveryUntil <= now && hitStaggerRecoveryUntil <= now;
        }
    }

    private ZhenMieManager() {}

    private static int levelOf(@Nullable LivingEntity entity, int fallback) {
        if (entity == null) return fallback;
        return entity instanceof Player player ? EntityLevelManager.getPlayerLevel(player)
                : EntityLevelManager.getLevel(entity);
    }

    private static float capacity(LivingEntity entity) {
        return ZhenMieRules.maxCapacity(entity.getMaxHealth(), levelOf(entity, 0));
    }

    private static boolean valid(@Nullable LivingEntity entity) {
        return entity != null && !entity.level().isClientSide() && entity.isAlive()
                && !entity.isRemoved() && !entity.isSpectator();
    }

    public static boolean paralyzed(LivingEntity entity) {
        if (!valid(entity)) return false;
        State state = STATES.get(entity);
        return state != null && state.paralysisUntil > entity.level().getGameTime();
    }

    public static boolean staggered(LivingEntity entity) {
        if (!valid(entity)) return false;
        State state = STATES.get(entity);
        if (state == null) return false;
        long now = entity.level().getGameTime();
        return state.flightParalysisTicks > 0 || state.paralysisUntil > now || state.hitStaggerUntil > now;
    }

    public static int paralysisTicksRemaining(LivingEntity entity) {
        if (!paralyzed(entity)) return 0;
        return (int) (STATES.get(entity).paralysisUntil - entity.level().getGameTime());
    }

    public static int hitStaggerTicksRemaining(LivingEntity entity) {
        if (!valid(entity)) return 0;
        State state = STATES.get(entity);
        return state == null ? 0 : (int) Math.max(0L, state.hitStaggerUntil - entity.level().getGameTime());
    }

    public static float incomingMultiplier(LivingEntity entity) {
        return incomingMultiplier(entity, null);
    }

    public static boolean hasParalysisSequence(LivingEntity entity) {
        return valid(entity) && (paralyzed(entity) || waitingForOverload(entity));
    }

    public static float incomingMultiplier(LivingEntity entity, @Nullable LivingEntity attacker) {
        if (!valid(entity)) return 1f;
        if (ZhenMieGuardRecovery.active(entity)) return 1f;
        State state = STATES.get(entity);
        if (state == null) return 1f;
        long now = entity.level().getGameTime();
        boolean down = state.paralysisUntil > now;
        boolean stagger = state.hitStaggerUntil > now;
        if (!down && !stagger) return 1f;
        double resistance = ZhenMieRules.resistanceMultiplier(ZhenMieAttributeAPI.crushResistance(entity));
        double penetration = ZhenMieAttributeAPI.penetrationMultiplier(attacker);
        double offense = ZhenMieRules.soft(ZhenMieAttributeAPI.crushPower(attacker), 24.0);
        double bonus = (ZhenMieRules.vulnerability(state.clashPoint) + 0.24 * offense)
                * (resistance + (1.0 - resistance) * penetration);
        return (float) (1.0 + bonus * (down ? 1.0 : 0.5));
    }

    public static void applyDefense(LivingEntity defender, AttackIntensity intensity, DefenseOutcome outcome) {
        applyDefense(defender, null, intensity, outcome, 0f);
    }

    public static void applyDefense(LivingEntity defender, @Nullable LivingEntity attacker,
                                    AttackIntensity intensity, DefenseOutcome outcome, float damage) {
        applyDefense(defender, attacker, ZhenMieAttackAPI.defaults(intensity), outcome, damage, true);
    }

    public static void applyDefense(LivingEntity defender, @Nullable LivingEntity attacker,
                                    ZhenMieAttackAPI.Profile profile, DefenseOutcome outcome, float damage,
                                    boolean rollHitStagger) {
        applyDefense(defender, attacker, profile, outcome, damage, rollHitStagger, false);
    }

    public static void applyDefense(LivingEntity defender, @Nullable LivingEntity attacker,
                                    ZhenMieAttackAPI.Profile profile, DefenseOutcome outcome, float damage,
                                    boolean rollHitStagger, boolean suppressClashImpulse) {
        settleDefense(defender, attacker, profile, outcome, damage, rollHitStagger,
                suppressClashImpulse, false, false);
    }

    public static void applyOrdinaryGuard(LivingEntity defender, LivingEntity attacker,
                                          ZhenMieAttackAPI.Profile profile, float damage) {
        settleDefense(defender, attacker, profile, DefenseOutcome.BLOCK, damage, false,
                false, true, false);
    }

    public static void applyGuardBreak(LivingEntity defender, @Nullable LivingEntity attacker,
                                       ZhenMieAttackAPI.Profile profile, float damage) {
        settleDefense(defender, attacker, profile, DefenseOutcome.HIT, damage, false,
                false, false, true);
    }

    private static void settleDefense(LivingEntity defender, @Nullable LivingEntity attacker,
                                      ZhenMieAttackAPI.Profile profile, DefenseOutcome outcome, float damage,
                                      boolean rollHitStagger, boolean suppressClashImpulse,
                                      boolean ordinaryGuard, boolean guardBreak) {
        if (!valid(defender) || outcome == DefenseOutcome.DODGE || !Float.isFinite(damage)) return;
        if (attacker != null) markCombat(attacker);
        if (paralyzed(defender) || waitingForOverload(defender)) return;

        int defenderLevel = levelOf(defender, 0);
        int attackerLevel = levelOf(attacker, defenderLevel);
        float capacity = capacity(defender);
        double penetration = ZhenMieAttributeAPI.penetrationMultiplier(attacker);
        float levelScale = ZhenMieRules.suppression(attackerLevel, defenderLevel);
        float damageScale = ZhenMieRules.damageFactor(damage);
        var base = ZhenMieRules.forDefense(profile.intensity(), outcome);

        float rawZhen = base.zhen() * damageScale * profile.zhenMultiplier() + profile.flatZhen();
        float rawMie = base.mie() * damageScale * profile.mieMultiplier() + profile.flatMie();
        if (ordinaryGuard) {
            rawZhen += 100f;
            rawMie += 50f;
        }

        float zhen = (float) (rawZhen * levelScale
                * ZhenMieRules.powerMultiplier(ZhenMieAttributeAPI.breakPower(attacker))
                * effectiveResistance(ZhenMieAttributeAPI.breakResistance(defender), penetration));
        float mie = (float) (rawMie * levelScale
                * ZhenMieRules.powerMultiplier(ZhenMieAttributeAPI.crushPower(attacker))
                * effectiveResistance(ZhenMieAttributeAPI.crushResistance(defender), penetration));

        float profileScale = Math.max(1f, Math.max(profile.zhenMultiplier(), profile.mieMultiplier()));
        float baseLimit = ZhenMieRules.hitFractionLimit(profile.intensity());
        float limit = Math.min(0.95f, baseLimit * Math.min(2.5f, levelScale * (float) Math.sqrt(profileScale))
                + Math.min(0.25f, (profile.flatZhen() + profile.flatMie()) / capacity));
        var delta = ZhenMieRules.limit(new ZhenMieRules.Delta(zhen, mie), capacity * limit);

        if (guardBreak || outcome == DefenseOutcome.BLOCK || outcome == DefenseOutcome.PARRY) {
            applyGuardBuildup(defender, delta.zhen(), delta.mie());
            return;
        }

        float damageRatio = Mth.clamp(damage / Math.max(1f, defender.getMaxHealth()) * 3f, 0f, 1f);
        boolean clash = addInternal(defender, attacker, delta.zhen(), delta.mie(), profile,
                damageRatio, suppressClashImpulse);
        if (!clash && rollHitStagger && outcome == DefenseOutcome.HIT && damage > 0f
                && !ZhenMieGuardRecovery.active(defender)) {
            tryHitStagger(defender, attacker, profile, damage, attackerLevel, defenderLevel);
        }
    }

    public static void applyGuardBuildup(LivingEntity entity, float zhen, float mie) {
        if (!valid(entity) || paralyzed(entity) || waitingForOverload(entity)
                || !Float.isFinite(zhen) || !Float.isFinite(mie)
                || (zhen <= 0f && mie <= 0f)) return;
        addWithoutClash(entity, Math.max(0f, zhen), Math.max(0f, mie));
    }

    private static void addWithoutClash(LivingEntity entity, float dZhen, float dMie) {
        State state = STATES.computeIfAbsent(entity, key -> new State());
        float baseZhen = Math.max(0f, state.zhen + Math.min(0f, dZhen));
        float baseMie = Math.max(0f, state.mie + Math.min(0f, dMie));
        double room = Math.max(0.0, capacity(entity) * 0.995 - baseZhen - baseMie);
        double gainZhen = Math.max(0f, dZhen);
        double gainMie = Math.max(0f, dMie);
        double gain = gainZhen + gainMie;
        double scale = gain > room ? room / gain : 1.0;
        float newZhen = (float) (baseZhen + gainZhen * scale);
        float newMie = (float) (baseMie + gainMie * scale);
        markCombat(entity);
        if (newZhen == state.zhen && newMie == state.mie) return;
        state.zhen = newZhen;
        state.mie = newMie;
        DIRTY.add(entity);
    }

    private static double effectiveResistance(double stat, double penetration) {
        double multiplier = ZhenMieRules.resistanceMultiplier(stat);
        return multiplier + (1.0 - multiplier) * penetration;
    }

    public static void fillMie(LivingEntity entity) {
        if (valid(entity)) add(entity, 0f, capacity(entity));
    }

    public static boolean applyBuildup(LivingEntity defender, @Nullable LivingEntity attacker,
                                       float zhen, float mie, ZhenMieAttackAPI.Profile profile) {
        return profile != null && addInternal(defender, attacker, zhen, mie, profile);
    }

    public static void add(LivingEntity entity, float dZhen, float dMie) {
        addInternal(entity, null, dZhen, dMie, ZhenMieAttackAPI.defaults(AttackIntensity.LIGHT));
    }

    private static boolean addInternal(LivingEntity entity, @Nullable LivingEntity attacker,
                                       float dZhen, float dMie, ZhenMieAttackAPI.Profile profile) {
        return addInternal(entity, attacker, dZhen, dMie, profile, 0f, false);
    }

    private static boolean addInternal(LivingEntity entity, @Nullable LivingEntity attacker,
                                       float dZhen, float dMie, ZhenMieAttackAPI.Profile profile,
                                       float damageRatio, boolean suppressClashImpulse) {
        if (!valid(entity) || paralyzed(entity) || waitingForOverload(entity) || !Float.isFinite(dZhen) || !Float.isFinite(dMie)
                || (dZhen == 0f && dMie == 0f)) return false;

        if (ZhenMieGuardRecovery.active(entity)) {
            addWithoutClash(entity, dZhen, dMie);
            return false;
        }

        State state = STATES.computeIfAbsent(entity, key -> new State());
        long now = entity.level().getGameTime();
        state.lastCombatTick = now;
        state.decaying = false;
        float capacity = capacity(entity);
        float oldZhen = Mth.clamp(state.zhen, 0f, capacity);
        float oldMie = Mth.clamp(state.mie, 0f, capacity);
        float newZhen = Mth.clamp(oldZhen + dZhen, 0f, capacity);
        float newMie = Mth.clamp(oldMie + dMie, 0f, capacity);
        if ((double) newZhen + newMie >= capacity - EPSILON && (dZhen > 0f || dMie > 0f)) {
            float point = ZhenMieRules.meetingPoint(oldZhen, oldMie, dZhen, dMie, capacity);
            ClashResult result = ZhenMieRules.classify(point);
            boolean stagger = result == ClashResult.LONG_STAGGER;
            if (now < state.paralysisRecoveryUntil || (stagger && now < state.hitStaggerRecoveryUntil)) {
                float scale = 0.995f * capacity / (newZhen + newMie);
                state.zhen = newZhen * scale;
                state.mie = newMie * scale;
                DIRTY.add(entity);
                return false;
            }

            float overflow = Mth.clamp((oldZhen + oldMie + dZhen + dMie - capacity) / capacity, 0f, 1f);
            state.zhen = 0f;
            state.mie = newMie * ZhenMieRules.MIE_KEPT_AFTER_CLASH;
            int sourceLevel = levelOf(attacker, levelOf(entity, 0));
            if (stagger) {
                beginClashStagger(entity, attacker, state, point, overflow, sourceLevel, profile, damageRatio);
            } else {
                Vec3 impulse = suppressClashImpulse ? Vec3.ZERO
                        : OverloadImpulse.clashVelocity(entity, attacker, point, 1f);
                boolean waitForLanding = ZhenMieHitMotion.meaningfulLaunch(entity, impulse);
                beginParalysis(entity, attacker, state, result, point, overflow, -1f, 0.0,
                        sourceLevel, profile, waitForLanding, damageRatio);
                ZhenMieHitMotion.queueClash(entity, impulse, waitForLanding);
            }
            return true;
        }

        state.zhen = newZhen;
        state.mie = newMie;
        DIRTY.add(entity);
        return false;
    }

    private static void beginClashStagger(LivingEntity entity, @Nullable LivingEntity attacker, State state,
                                         float point, float overflow, int sourceLevel,
                                         ZhenMieAttackAPI.Profile profile, float damageRatio) {
        long now = entity.level().getGameTime();
        recoverResistance(state, now);
        int ticks = ZhenMieRules.clashStaggerTicks(profile, state.recentClashes, point, overflow,
                ZhenMieRules.levelPressure(sourceLevel, levelOf(entity, 0)),
                ZhenMieAttributeAPI.staggerAttackPressure(attacker, entity),
                ZhenMieAttributeAPI.staggerDefensivePressure(entity, attacker), damageRatio);
        state.paralysisUntil = 0L;
        state.paralysisStart = 0L;
        state.hitStaggerStart = now;
        state.hitStaggerUntil = now + ticks;
        state.hitStaggerRecoveryUntil = state.hitStaggerUntil + ZhenMieRules.HIT_STAGGER_RECOVERY_TICKS;
        state.recentClashes = Math.min(4, state.recentClashes + 1);
        state.resistanceUntil = state.hitStaggerUntil + ZhenMieRules.STAGGER_MEMORY_STEP;
        state.clashPoint = point;
        state.clash = ClashResult.LONG_STAGGER;
        state.downYaw = Float.NaN;
        scheduleMotion(entity, state, StunType.LONG, now, false);
        FrozenControl.refresh(entity);
        DIRTY.add(entity);
        syncControl(entity, state);
    }

    public static boolean paralyzeFromOverload(LivingEntity defender, @Nullable LivingEntity attacker,
                                              float exposure, int sourceLevel, double intensity, boolean willLaunch) {
        if (!valid(defender) || !Float.isFinite(exposure) || paralyzed(defender) || waitingForOverload(defender)) return false;
        if (ZhenMieGuardRecovery.active(defender)) return false;
        long now = defender.level().getGameTime();
        State state = STATES.computeIfAbsent(defender, key -> new State());
        if (now < state.paralysisRecoveryUntil) return false;

        float falloff = Mth.clamp(exposure, 0f, 1f);
        float capacity = capacity(defender);
        float naturalPoint = Mth.clamp(state.zhen / capacity, 0f, 1f);
        float point = Mth.clamp(0.65f * naturalPoint + 0.55f * (1f - falloff), 0f, 0.89f);
        state.zhen = 0f;
        state.mie = Math.min(capacity * 0.50f, state.mie * 0.50f + capacity * (0.18f + 0.20f * falloff));
        if (attacker != null) markCombat(attacker);
        beginParalysis(defender, attacker, state, ZhenMieRules.paralysisResult(point), point, 0f, falloff,
                ZhenMieRules.positive(intensity), sourceLevel, ZhenMieAttackAPI.defaults(AttackIntensity.HEAVY),
                willLaunch && ZhenMieHitMotion.canLift(defender), 0f);
        return true;
    }

    private static void beginParalysis(LivingEntity entity, @Nullable LivingEntity attacker, State state,
                                       ClashResult result, float point, float overflow, float exposure,
                                       double reactionForce, int sourceLevel, ZhenMieAttackAPI.Profile profile,
                                       boolean airborne, float damageRatio) {
        long now = entity.level().getGameTime();
        recoverResistance(state, now);
        double levelPressure = ZhenMieRules.levelPressure(sourceLevel, levelOf(entity, 0));
        double force = Math.min(1.0, ZhenMieAttributeAPI.controlForce(attacker) + reactionForce);
        double resistance = ZhenMieAttributeAPI.controlResistance(entity, attacker);
        int ticks = ZhenMieRules.paralysisTicks(result, state.recentClashes, point, overflow, levelPressure,
                force, resistance, exposure, profile, damageRatio);

        if (exposure >= 0f && entity instanceof net.minecraft.world.entity.animal.IronGolem) {
            ticks = Math.min(ZhenMieRules.MAX_PARALYSIS_TICKS, Math.max(122, ticks + 22));
        }
        state.lastCombatTick = now;
        state.decaying = false;
        state.hitStaggerUntil = 0L;
        state.recentClashes = Math.min(4, state.recentClashes + 1);
        state.clashPoint = point;
        state.clash = result;
        state.downYaw = Float.NaN;
        StunType motion = StunType.KNOCKDOWN;
        if (airborne) {
            state.flightParalysisTicks = ticks;
            state.flightStartY = entity.getY();
            state.flightPreviousY = state.flightStartY;
            state.flightRise = 0.0;
            state.flightImpulseApplied = false;
            state.flightLeftGround = false;
            state.flightLastProgress = now;
            state.flightTimeout = now + ZhenMieRules.MAX_PARALYSIS_FLIGHT_TICKS;
            state.paralysisUntil = 0L;
            state.resistanceUntil = state.flightTimeout + ZhenMieRules.STAGGER_MEMORY_STEP;
            scheduleMotion(entity, state, motion, now, true);
            FrozenControl.refresh(entity);
            DIRTY.add(entity);
            syncControl(entity, state);
            save(entity);
            return;
        }
        setParalysisDeadline(entity, state, now, ticks);
        scheduleMotion(entity, state, motion, now, false);
        announceParalysis(entity);
    }

    private static boolean waitingForOverload(LivingEntity entity) {
        State state = STATES.get(entity);
        return state != null && state.flightParalysisTicks > 0;
    }

    private static void setParalysisDeadline(LivingEntity entity, State state, long now, int ticks) {
        ticks = Math.max(ticks, ZhenMieClip.minimumParalysisTicks(entity));
        state.paralysisStart = now;
        state.paralysisUntil = now + ticks;
        state.paralysisRecoveryUntil = state.paralysisUntil + ZhenMieRules.PARALYSIS_RECOVERY_TICKS;
        state.hitStaggerRecoveryUntil = state.paralysisRecoveryUntil;
        state.resistanceUntil = state.paralysisUntil + ZhenMieRules.STAGGER_MEMORY_STEP;
    }

    static void resolveInitialLaunch(LivingEntity entity, boolean lifted) {
        if (!valid(entity)) return;
        State state = STATES.get(entity);
        if (state == null || state.flightParalysisTicks <= 0) return;
        if (!lifted) {
            finishOverloadFlight(entity);
            return;
        }

        long now = entity.level().getGameTime();
        state.flightImpulseApplied = true;
        state.flightLeftGround = false;
        state.flightStartY = entity.getY();
        state.flightPreviousY = state.flightStartY;
        state.flightRise = 0.0;
        state.flightLastProgress = now;
        state.flightTimeout = now + ZhenMieRules.MAX_PARALYSIS_FLIGHT_TICKS;
        state.resistanceUntil = state.flightTimeout + ZhenMieRules.STAGGER_MEMORY_STEP;
        save(entity);
    }

    private static void syncControl(LivingEntity entity, State state) {
        GenshinercNetwork.CHANNEL.send(PacketDistributor.TRACKING_ENTITY_AND_SELF.with(() -> entity),
                snapshot(entity, state));
    }

    public static void finishOverloadFlight(LivingEntity entity) {
        if (!valid(entity)) return;
        State state = STATES.get(entity);
        if (state == null || state.flightParalysisTicks <= 0) return;

        long now = entity.level().getGameTime();
        int ticks = state.flightParalysisTicks;
        state.flightParalysisTicks = 0;
        state.flightImpulseApplied = false;
        state.flightLeftGround = false;
        state.flightLastProgress = 0L;
        state.flightTimeout = 0L;
        state.lastCombatTick = now;
        setParalysisDeadline(entity, state, now, ticks);
        scheduleMotion(entity, state, StunType.KNOCKDOWN, now, false);
        announceParalysis(entity);
        save(entity);
    }

    private static void announceParalysis(LivingEntity entity) {
        State state = STATES.get(entity);
        if (state == null) return;
        if (!Float.isFinite(state.downYaw)) state.downYaw = EfCombatBridge.modelYaw(entity);

        FrozenControl.refresh(entity);
        DIRTY.add(entity);
        playPendingMotion(entity, state, entity.level().getGameTime());

        if (entity.level() instanceof ServerLevel level) {
            Vec3 center = entity.getBoundingBox().getCenter();
            level.sendParticles(ParticleTypes.CRIT, center.x, center.y, center.z, 18, 0.35, 0.45, 0.35, 0.12);
            level.sendParticles(ParticleTypes.ELECTRIC_SPARK, center.x, center.y, center.z, 14, 0.42, 0.48, 0.42, 0.10);
            level.playSound(null, entity.blockPosition(), SoundEvents.ANVIL_LAND, SoundSource.PLAYERS, 0.80f, 0.80f);
            level.playSound(null, entity.blockPosition(), SoundEvents.LIGHTNING_BOLT_IMPACT, SoundSource.PLAYERS, 0.42f, 1.2f);
        }
    }

    private static void tryHitStagger(LivingEntity defender, @Nullable LivingEntity attacker,
                                      ZhenMieAttackAPI.Profile profile, float damage, int attackerLevel,
                                      int defenderLevel) {
        if (profile.staggerChance() <= 0f || (profile.staggerMultiplier() <= 0f
                && profile.extraStaggerSeconds() <= 0f) || ShieldManager.protectsFromImpact(defender)) return;

        long now = defender.level().getGameTime();
        State existing = STATES.get(defender);
        if (existing != null && (existing.flightParalysisTicks > 0 || existing.hitStaggerUntil > now
                || existing.paralysisUntil > now || existing.hitStaggerRecoveryUntil > now
                || existing.paralysisRecoveryUntil > now)) return;

        double pressure = ZhenMieRules.levelPressure(attackerLevel, defenderLevel);
        double force = ZhenMieAttributeAPI.controlForce(attacker);
        double resistance = ZhenMieAttributeAPI.controlResistance(defender, attacker);
        float damageRatio = Mth.clamp(damage / Math.max(1f, defender.getMaxHealth()) * 3f, 0f, 1f);
        double chance = profile.staggerChance();
        if (chance < 1.0) {
            chance = Mth.clamp(chance * (1.0 + 0.55 * force + 0.27 * pressure
                    + 0.14 * damageRatio - 0.72 * resistance), 0.0, 0.95);
        }
        if (chance < 1.0 && defender.getRandom().nextFloat() >= chance) return;

        State state = STATES.computeIfAbsent(defender, key -> new State());
        int ticks = ZhenMieRules.hitStaggerTicks(profile, pressure,
                ZhenMieAttributeAPI.staggerAttackPressure(attacker, defender),
                ZhenMieAttributeAPI.staggerDefensivePressure(defender, attacker), damageRatio);
        state.hitStaggerStart = now;
        state.clash = null;
        state.clashPoint = 0.70f;
        state.downYaw = Float.NaN;
        state.hitStaggerUntil = now + ticks;
        state.hitStaggerRecoveryUntil = state.hitStaggerUntil + ZhenMieRules.HIT_STAGGER_RECOVERY_TICKS;
        scheduleMotion(defender, state, StunType.SHORT, now, false);
        FrozenControl.refresh(defender);
        DIRTY.add(defender);
        syncControl(defender, state);
    }

    private static void scheduleMotion(LivingEntity entity, State state, StunType type, long now,
                                       boolean waitForLanding) {
        releaseMotion(entity, state);
        state.pendingMotion = type;
        state.motionAfter = now + (waitForLanding ? 3L : 0L);
        state.waitForLanding = waitForLanding;
        if (waitForLanding) EfCombatBridge.stopAttackMotion(entity);
    }

    private static void releaseMotion(LivingEntity entity, State state) {
        var ownedMotion = state.ownedMotion;
        state.pendingMotion = null;
        state.ownedMotion = null;
        state.waitForLanding = false;
        EfCombatBridge.stopControlMotion(entity, ownedMotion);
    }

    private static boolean initialFlightEnded(LivingEntity entity, State state, long now) {
        if (entity.isInWater() || entity.isInLava() || entity.isPassenger() || entity.isNoGravity()
                || (entity instanceof Player player && player.getAbilities().flying)) {
            return true;
        }
        if (!state.flightImpulseApplied) return now >= state.flightTimeout;

        double feetY = entity.getY();
        double change = feetY - state.flightPreviousY;
        state.flightPreviousY = feetY;
        state.flightRise = Math.max(state.flightRise, feetY - state.flightStartY);
        boolean grounded = entity.onGround();
        boolean reachedHeight = state.flightRise + 1.0e-6 >= ZhenMieRules.MIN_CLASH_FLIGHT_RISE;

        if (Math.abs(change) > 0.001) {
            state.flightLastProgress = now;
            if (!grounded || change > 0.001) state.flightLeftGround = true;
        }

        if (reachedHeight) {
            return grounded && change <= 0.001;
        }
        if (state.flightLeftGround && grounded && change <= 0.001) return true;
        if (change < -0.001 && state.flightRise > 0.001) return true;

        long stillTicks = now - state.flightLastProgress;
        long grace = entity instanceof ServerPlayer ? 4L : 2L;
        return stillTicks >= grace || now >= state.flightTimeout;
    }

    private static void updateControl(LivingEntity entity, State state, long now) {
        if (state.flightParalysisTicks > 0) {
            if (!initialFlightEnded(entity, state, now)) return;
            finishOverloadFlight(entity);
        }
        boolean expired = false;
        if (state.paralysisUntil != 0L && state.paralysisUntil <= now) {
            state.paralysisUntil = 0L;
            state.downYaw = Float.NaN;
            state.clash = null;
            expired = true;
        }
        if (state.hitStaggerUntil != 0L && state.hitStaggerUntil <= now) {
            state.hitStaggerUntil = 0L;
            if (state.clash == ClashResult.LONG_STAGGER) state.clash = null;
            expired = true;
        }
        if (expired) {
            releaseMotion(entity, state);
            FrozenControl.refresh(entity);
            DIRTY.add(entity);
        }

        playPendingMotion(entity, state, now);
    }

    private static void playPendingMotion(LivingEntity entity, State state, long now) {
        if (state.pendingMotion == null || now < state.motionAfter) return;
        if (state.waitForLanding && !entity.onGround() && !entity.isInWater() && !entity.isInLava()) return;

        int remaining = (int) (Math.max(state.paralysisUntil, state.hitStaggerUntil) - now);
        StunType type = state.pendingMotion;
        state.pendingMotion = null;
        state.waitForLanding = false;
        if (remaining > 0) {
            Vec3 velocity = entity.getDeltaMovement();
            try {
                if (state.paralysisUntil > now) {
                    if (!Float.isFinite(state.downYaw)) state.downYaw = EfCombatBridge.modelYaw(entity);
                    var motion = EfCombatBridge.paralysisMotion(entity, type);
                    syncControl(entity, state);
                    state.ownedMotion = EfCombatBridge.playParalysisMotion(entity, motion, remaining);
                } else {
                    syncControl(entity, state);
                    state.ownedMotion = EfCombatBridge.playControlMotion(entity, type, remaining);
                }
            } finally {
                if (!entity.getDeltaMovement().equals(velocity)) {
                    entity.setDeltaMovement(velocity);
                    entity.hasImpulse = true;
                    if (!(entity instanceof ServerPlayer)) entity.hurtMarked = true;
                }
            }
        }
    }

    private static void recoverResistance(State state, long now) {
        while (state.recentClashes > 0 && now >= state.resistanceUntil) {
            state.recentClashes--;
            state.resistanceUntil += ZhenMieRules.STAGGER_MEMORY_STEP;
        }
        if (state.recentClashes == 0) state.resistanceUntil = 0L;
    }

    public static void setBuffs(LivingEntity entity, boolean zhenBuff, boolean mieBuff) {
        if (!valid(entity)) return;
        State state = STATES.computeIfAbsent(entity, key -> new State());
        state.zhenBuff = zhenBuff;
        state.mieBuff = mieBuff;
        DIRTY.add(entity);
    }

    public static void markCombat(LivingEntity entity) {
        if (!valid(entity)) return;
        State state = STATES.get(entity);
        if (state != null) {
            state.lastCombatTick = entity.level().getGameTime();
            if (state.decaying) {
                state.decaying = false;
                DIRTY.add(entity);
            }
        }
    }

    public static float zhen(LivingEntity entity) {
        State state = STATES.get(entity);
        return state == null ? 0f : state.zhen;
    }

    public static float mie(LivingEntity entity) {
        State state = STATES.get(entity);
        return state == null ? 0f : state.mie;
    }

    public static void clear(LivingEntity entity) {
        if (entity == null || entity.level().isClientSide()) return;
        State old = STATES.put(entity, new State());
        if (old != null) releaseMotion(entity, old);
        entity.getPersistentData().remove(NBT_KEY);
        FrozenControl.refresh(entity);
        DIRTY.add(entity);
    }

    public static void tick() {
        var server = net.minecraftforge.server.ServerLifecycleHooks.getCurrentServer();
        if (server == null) return;
        int tick = server.getTickCount();
        if (server == lastServer && tick == lastServerTick) return;
        lastServer = server;
        lastServerTick = tick;
        for (LivingEntity entity : new ArrayList<>(STATES.keySet())) {
            if (entity == null) continue;
            State state = STATES.get(entity);
            if (state == null) continue;
            if (entity.isRemoved()) {
                STATES.remove(entity);
                DIRTY.remove(entity);
                continue;
            }
            if (!entity.isAlive() || entity.isSpectator()) {
                clear(entity);
                continue;
            }

            long now = entity.level().getGameTime();
            updateControl(entity, state, now);
            int oldClashes = state.recentClashes;
            recoverResistance(state, now);
            if (oldClashes != state.recentClashes) DIRTY.add(entity);

            if (state.paralysisUntil > now || state.flightParalysisTicks > 0) continue;
            long quietTicks = now - state.lastCombatTick;
            float oldZhen = state.zhen;
            float oldMie = state.mie;
            if (quietTicks > ZhenMieRules.ZHEN_DECAY_DELAY_TICKS) {
                state.zhen = Math.max(0f, state.zhen - ZhenMieRules.ZHEN_DECAY_PER_TICK);
            }
            if (quietTicks > ZhenMieRules.MIE_DECAY_DELAY_TICKS) {
                state.mie = Math.max(0f, state.mie - ZhenMieRules.MIE_DECAY_PER_TICK);
            }
            if (oldZhen != state.zhen || oldMie != state.mie) {
                state.decaying = true;
                if ((state.zhen <= 0f && state.mie <= 0f) || now % ZhenMieRules.DECAY_SYNC_INTERVAL == 0) {
                    DIRTY.add(entity);
                }
            }
            if (state.idle(now)) DIRTY.add(entity);
        }

        var outgoing = new ArrayList<>(DIRTY);
        DIRTY.clear();
        for (LivingEntity entity : outgoing) {
            if (entity == null || entity.isRemoved()) continue;
            State state = STATES.get(entity);
            if (state == null) continue;
            save(entity);
            GenshinercNetwork.CHANNEL.send(PacketDistributor.TRACKING_ENTITY_AND_SELF.with(() -> entity),
                    snapshot(entity, state));
            if (state.idle(entity.level().getGameTime())) STATES.remove(entity, state);
        }
    }

    public static void sendTo(ServerPlayer player, LivingEntity entity) {
        State state = STATES.get(entity);
        if (state != null) {
            GenshinercNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), snapshot(entity, state));
        }
    }

    private static SyncZhenMiePacket snapshot(LivingEntity entity, State state) {
        float capacity = capacity(entity);
        long now = entity.level().getGameTime();
        boolean down = state.paralysisUntil > now;
        boolean stagger = !down && state.hitStaggerUntil > now;
        long end = down ? state.paralysisUntil : stagger ? state.hitStaggerUntil : 0L;
        long start = down ? state.paralysisStart : stagger ? state.hitStaggerStart : 0L;
        int remaining = state.flightParalysisTicks > 0 ? -1 : end > now ? (int) (end - now) : 0;
        return new SyncZhenMiePacket(entity.getId(), Mth.clamp(state.zhen / capacity, 0f, 1f),
                Mth.clamp(state.mie / capacity, 0f, 1f), state.zhenBuff, state.mieBuff,
                state.decaying, remaining > 0 ? state.clash : null, state.clashPoint, remaining,
                (float) ZhenMieAttributeAPI.breakPower(entity), (float) ZhenMieAttributeAPI.crushPower(entity),
                (float) ZhenMieAttributeAPI.resolve(entity), (float) ZhenMieAttributeAPI.breakResistance(entity),
                (float) ZhenMieAttributeAPI.crushResistance(entity), (float) ZhenMieAttributeAPI.critForce(entity),
                start, end, down ? state.downYaw : Float.NaN);
    }

    public static void save(LivingEntity entity) {
        if (entity.level().isClientSide()) return;
        State state = STATES.get(entity);
        CompoundTag persistent = entity.getPersistentData();
        if (state == null || state.idle(entity.level().getGameTime()) || !entity.isAlive()) {
            persistent.remove(NBT_KEY);
            return;
        }

        CompoundTag data = new CompoundTag();
        data.putFloat("zhen", state.zhen);
        data.putFloat("mie", state.mie);
        data.putBoolean("zhenBuff", state.zhenBuff);
        data.putBoolean("mieBuff", state.mieBuff);
        data.putLong("lastCombatTick", state.lastCombatTick);
        data.putLong("paralysisUntil", state.paralysisUntil);
        data.putLong("hitStaggerUntil", state.hitStaggerUntil);
        data.putLong("hitStaggerStart", state.hitStaggerStart);
        data.putLong("paralysisRecoveryUntil", state.paralysisRecoveryUntil);
        data.putLong("hitStaggerRecoveryUntil", state.hitStaggerRecoveryUntil);
        data.putLong("resistanceUntil", state.resistanceUntil);
        data.putInt("recentClashes", state.recentClashes);
        data.putFloat("clashPoint", state.clashPoint);
        data.putLong("paralysisStart", state.paralysisStart);
        if (Float.isFinite(state.downYaw)) data.putFloat("downYaw", state.downYaw);
        data.putBoolean("pendingKnockdown", state.waitForLanding);
        data.putInt("flightTicks", state.flightParalysisTicks);
        if (state.flightParalysisTicks > 0) {
            data.putLong("flightTimeout", state.flightTimeout);
            data.putDouble("flightStartY", state.flightStartY);
            data.putDouble("flightRise", state.flightRise);
            data.putBoolean("flightLeftGround", state.flightLeftGround);
        }
        if (state.clash != null) data.putString("clashResult", state.clash.name());
        persistent.put(NBT_KEY, data);
    }

    public static void load(LivingEntity entity) {
        if (!valid(entity) || STATES.containsKey(entity) || !entity.getPersistentData().contains(NBT_KEY)) return;
        CompoundTag data = entity.getPersistentData().getCompound(NBT_KEY);
        long now = entity.level().getGameTime();
        State state = new State();
        float capacity = capacity(entity);
        state.zhen = (float) Math.min(capacity, ZhenMieRules.positive(data.getFloat("zhen")));
        state.mie = (float) Math.min(capacity, ZhenMieRules.positive(data.getFloat("mie")));
        state.zhenBuff = data.getBoolean("zhenBuff");
        state.mieBuff = data.getBoolean("mieBuff");
        state.lastCombatTick = Math.min(now, data.getLong("lastCombatTick"));
        long savedParalysis = data.contains("paralysisUntil") ? data.getLong("paralysisUntil")
                : data.getLong("staggerUntil");
        int maxParalysis = savedParalysis > now
                ? Math.max(ZhenMieRules.MAX_PARALYSIS_TICKS, ZhenMieClip.minimumParalysisTicks(entity))
                : ZhenMieRules.MAX_PARALYSIS_TICKS;
        state.paralysisUntil = deadline(savedParalysis, now, maxParalysis);
        if (state.paralysisUntil > now && "LONG_STAGGER".equals(data.getString("clashResult"))) {
            state.hitStaggerUntil = Math.min(state.paralysisUntil, now + ZhenMieRules.MAX_HIT_STAGGER_TICKS);
            state.paralysisUntil = 0L;
        }
        state.paralysisStart = data.contains("paralysisStart") ? Math.min(now, data.getLong("paralysisStart")) : now;
        if (data.contains("downYaw", 99)) { float yaw = data.getFloat("downYaw"); if (Float.isFinite(yaw)) state.downYaw = Mth.wrapDegrees(yaw); }
        state.flightParalysisTicks = Mth.clamp(data.getInt("flightTicks"), 0, ZhenMieRules.MAX_PARALYSIS_TICKS);
        if (state.flightParalysisTicks > 0) {
            state.flightTimeout = Math.max(now, Math.min(now + ZhenMieRules.MAX_PARALYSIS_FLIGHT_TICKS,
                    data.getLong("flightTimeout")));
            double savedY = data.getDouble("flightStartY");
            state.flightStartY = Double.isFinite(savedY) && Math.abs(savedY - entity.getY()) <= 64.0
                    ? savedY : entity.getY();
            state.flightRise = Math.min(64.0, ZhenMieRules.positive(data.getDouble("flightRise")));
            state.flightPreviousY = entity.getY();
            state.flightImpulseApplied = true;
            state.flightLastProgress = now;
            state.flightLeftGround = data.getBoolean("flightLeftGround")
                    || state.flightRise + 1.0e-6 >= ZhenMieRules.MIN_CLASH_FLIGHT_RISE;
        }
        state.hitStaggerUntil = state.paralysisUntil > now ? 0L
                : Math.max(state.hitStaggerUntil,
                        deadline(data.getLong("hitStaggerUntil"), now, ZhenMieRules.MAX_HIT_STAGGER_TICKS));
        state.hitStaggerStart = data.contains("hitStaggerStart")
                ? Math.min(now, data.getLong("hitStaggerStart")) : now;
        state.paralysisRecoveryUntil = deadline(data.getLong("paralysisRecoveryUntil"), now,
                maxParalysis + ZhenMieRules.PARALYSIS_RECOVERY_TICKS);
        if (state.paralysisUntil > now) {
            state.paralysisRecoveryUntil = Math.max(state.paralysisRecoveryUntil,
                    state.paralysisUntil + ZhenMieRules.PARALYSIS_RECOVERY_TICKS);
        }
        state.hitStaggerRecoveryUntil = Math.max(state.paralysisRecoveryUntil,
                deadline(data.getLong("hitStaggerRecoveryUntil"), now,
                        ZhenMieRules.MAX_HIT_STAGGER_TICKS + ZhenMieRules.HIT_STAGGER_RECOVERY_TICKS));
        state.recentClashes = Mth.clamp(data.getInt("recentClashes"), 0, 4);
        state.resistanceUntil = Math.min(data.getLong("resistanceUntil"),
                now + maxParalysis + ZhenMieRules.STAGGER_MEMORY_STEP);
        state.clashPoint = (float) Math.min(1.0, ZhenMieRules.positive(data.getFloat("clashPoint")));
        recoverResistance(state, now);
        if (state.flightParalysisTicks > 0) {
            state.paralysisUntil = 0L;
            state.hitStaggerUntil = 0L;
            state.clash = ZhenMieRules.paralysisResult(state.clashPoint);
            state.pendingMotion = StunType.KNOCKDOWN;
            state.waitForLanding = true;
            state.motionAfter = now + 1L;
        } else if (state.paralysisUntil > now) {
            state.clash = "CRUSH".equals(data.getString("clashResult")) ? ClashResult.CRUSH
                    : ZhenMieRules.paralysisResult(state.clashPoint);
            if (!Float.isFinite(state.downYaw)) state.downYaw = EfCombatBridge.modelYaw(entity);
            state.pendingMotion = StunType.KNOCKDOWN;
            state.motionAfter = now + 1L;
        } else if (state.hitStaggerUntil > now) {
            boolean clash = "LONG_STAGGER".equals(data.getString("clashResult"));
            state.clash = clash ? ClashResult.LONG_STAGGER : null;
            state.pendingMotion = clash ? StunType.LONG : StunType.SHORT;
            state.motionAfter = now + 1L;
        }

        STATES.put(entity, state);
        FrozenControl.refresh(entity);
        DIRTY.add(entity);
    }

    private static long deadline(long value, long now, int maxTicks) {
        return value <= now ? 0L : Math.min(value, now + maxTicks);
    }

    public static void detach(LivingEntity entity) {
        save(entity);
        STATES.remove(entity);
        DIRTY.remove(entity);
    }

    public static void reset() {
        STATES.clear();
        DIRTY.clear();
        ZhenMieHitMotion.clear();
        lastServer = null;
        lastServerTick = Integer.MIN_VALUE;
    }
}
