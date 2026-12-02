package com.dsp2.genshinerc.common.core.combat.zhenmie;

import com.dsp2.genshinerc.common.core.combat.shield.ShieldManager;
import com.dsp2.genshinerc.common.core.element.FrozenControl;
import com.dsp2.genshinerc.common.core.reaction.ReactionDamage;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingDamageEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import yesman.epicfight.world.damagesource.EpicFightDamageSource;
import yesman.epicfight.world.damagesource.StunType;
import yesman.epicfight.world.effect.EpicFightMobEffects;

import java.util.IdentityHashMap;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.function.Predicate;

@Mod.EventBusSubscriber(modid = "genshinerc")
public final class ZhenMieHitMotion {
    private static final int OVERLOAD_FALLBACK = 1;
    private static final int OVERLOAD = 2;
    private static final int CLASH = 3;

    private record Hit(Level level, Vec3 away, float height, float horizontal, boolean launch) {}
    private record Impulse(Level level, Vec3 velocity, int priority, boolean initialFlight) {}

    private static final Map<LivingEntity, Hit> HITS = new WeakHashMap<>();
    private static final Map<LivingEntity, Impulse> IMPULSES = new WeakHashMap<>();
    private static final Map<LivingEntity, Map<DamageSource, Long>> SHIELDED = new WeakHashMap<>();
    private static volatile Predicate<LivingEntity> clientControl = entity -> false;
    private static volatile Predicate<LivingEntity> clientParalysis = entity -> false;

    private ZhenMieHitMotion() {}

    public static void setClientControl(Predicate<LivingEntity> reader) {
        clientControl = reader;
    }

    public static void setClientParalysis(Predicate<LivingEntity> reader) {
        clientParalysis = reader;
    }

    public static boolean controlled(LivingEntity entity) {
        if (entity == null) return false;
        return entity.level().isClientSide() ? clientControl.test(entity) : ZhenMieManager.staggered(entity);
    }

    public static boolean downed(LivingEntity entity) {
        if (entity == null) return false;
        return entity.level().isClientSide() ? clientParalysis.test(entity) : ZhenMieManager.paralyzed(entity);
    }

    public static boolean canPush(LivingEntity entity) {
        return entity != null && !entity.level().isClientSide() && entity.isAlive()
                && !entity.isRemoved() && !entity.isSpectator() && !entity.isPassenger()
                && !ShieldManager.protectsFromImpact(entity) && !ZhenMieImpactAPI.isImmune(entity)
                && !FrozenControl.active(entity);
    }

    public static boolean canLift(LivingEntity entity) {
        return canPush(entity) && ZhenMieImpactAPI.canLaunch(entity)
                && (!(entity instanceof Player player) || !player.getAbilities().flying)
                && !entity.hasEffect(EpicFightMobEffects.STUN_IMMUNITY.get());
    }

    public static boolean meaningfulLaunch(LivingEntity entity, Vec3 impulse) {
        return impulse.y >= ZhenMieRules.MIN_CLASH_LAUNCH_VELOCITY && canLift(entity);
    }

    public static void markShieldedHit(LivingEntity entity, DamageSource source) {
        SHIELDED.computeIfAbsent(entity, ignored -> new IdentityHashMap<>())
                .put(source, entity.level().getGameTime());
    }

    public static boolean wasShielded(LivingEntity entity, DamageSource source) {
        if (source == null) return false;
        Map<DamageSource, Long> hits = SHIELDED.get(entity);
        Long tick = hits == null ? null : hits.get(source);
        return tick != null && tick == entity.level().getGameTime();
    }

    public static void queueClash(LivingEntity entity, Vec3 velocity, boolean initialFlight) {
        queueImpulse(entity, velocity, CLASH, initialFlight);
    }

    public static void queueOverload(LivingEntity entity, Vec3 velocity, boolean initialFlight) {
        queueImpulse(entity, velocity, OVERLOAD, initialFlight);
    }

    static void queueOverloadFallback(LivingEntity entity, Vec3 velocity) {
        queueImpulse(entity, velocity, OVERLOAD_FALLBACK, false);
    }

    private static void queueImpulse(LivingEntity entity, Vec3 velocity, int priority, boolean initialFlight) {
        if ((!finite(velocity) || velocity.lengthSqr() <= 1.0e-5) && !initialFlight) return;
        IMPULSES.merge(entity, new Impulse(entity.level(), velocity, priority, initialFlight), (old, next) -> {
            if (old.level() != next.level()) return next;
            Impulse selected = old.priority() > next.priority() ? old : next;
            return new Impulse(selected.level(), selected.velocity(), selected.priority(),
                    old.initialFlight() || next.initialFlight());
        });
    }

    public static void queueHit(LivingEntity entity, Vec3 direction, float height, float horizontal, boolean launch) {
        if (!canPush(entity) || !Float.isFinite(height) || !Float.isFinite(horizontal) || horizontal <= 0f) return;
        Vec3 away = horizontal(direction);
        if (!finite(away) || away.lengthSqr() < 1.0e-6) return;
        Hit next = new Hit(entity.level(), away.normalize(), Math.max(0f, height), horizontal, launch);
        HITS.merge(entity, next, (old, update) -> {
            if (old.level() != update.level()) return update;
            if (old.launch() != update.launch()) return update.launch() ? update : old;
            return update.horizontal() + update.height() >= old.horizontal() + old.height() ? update : old;
        });
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void acceptedHit(LivingDamageEvent event) {
        LivingEntity victim = event.getEntity();
        if (!controlled(victim) || !canPush(victim)) return;

        var source = event.getSource();
        float damage = event.getAmount();
        if (!(damage > 0f) || !Float.isFinite(damage) || damage >= victim.getHealth()
                || source.getEntity() == victim || ReactionDamage.reactionOf(source) != null
                || wasShielded(victim, source)
                || (source.getEntity() == null && source.getDirectEntity() == null)) return;

        Vec3 origin = source.getSourcePosition();
        if (source instanceof EpicFightDamageSource epic && epic.getInitialPosition() != null) {
            origin = epic.getInitialPosition();
        }
        if (origin == null && source.getDirectEntity() != null) origin = source.getDirectEntity().position();
        if (origin == null && source.getEntity() != null) origin = source.getEntity().position();
        if (origin == null) return;

        Vec3 away = horizontal(victim.position().subtract(origin));
        if (away.lengthSqr() < 1.0e-6 && source.getDirectEntity() != null) {
            away = horizontal(source.getDirectEntity().getDeltaMovement());
        }
        if (away.lengthSqr() < 1.0e-6 && source.getEntity() != null) {
            away = horizontal(source.getEntity().getLookAngle());
        }
        if (away.lengthSqr() < 1.0e-6) away = horizontal(victim.getLookAngle().scale(-1.0));

        boolean launch = false;
        double impact = 0.0;
        if (source instanceof EpicFightDamageSource epic) {
            impact = ZhenMieRules.positive(epic.calculateImpact());
            launch = epic.getStunType() == StunType.KNOCKDOWN;
        }
        var profile = ZhenMieAttackAPI.registered(source);
        if (profile != null && profile.launchMultiplier() > 0f) {
            launch |= profile.intensity() == AttackIntensity.ASSAULT
                    || profile.intensity() == AttackIntensity.FINISHER;
        }
        launch &= canLift(victim);

        float damageRatio = Mth.clamp(damage / Math.max(1f, victim.getMaxHealth()) * 2.5f, 0f, 1f);
        double attackerForce = source.getEntity() instanceof LivingEntity attacker
                ? ZhenMieAttributeAPI.impactForce(attacker) : 0.0;
        float force = (float) ZhenMieRules.soft(impact + 0.45 * attackerForce, 10.0);
        float sideways = Mth.clamp(0.30f + 0.27f * damageRatio + 0.23f * force, 0.30f, 0.76f);
        float height = launch ? 0.32f + 0.18f * damageRatio + 0.17f * force : 0.12f + 0.08f * damageRatio;
        queueHit(victim, away, height, sideways, launch);
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void flush(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;

        var impulses = IMPULSES.entrySet().stream()
                .map(entry -> Map.entry(entry.getKey(), entry.getValue())).toList();
        var hits = HITS.entrySet().stream()
                .map(entry -> Map.entry(entry.getKey(), entry.getValue())).toList();
        IMPULSES.clear();
        HITS.clear();
        SHIELDED.clear();

        var applied = java.util.Collections.newSetFromMap(new IdentityHashMap<LivingEntity, Boolean>());
        for (var entry : impulses) {
            LivingEntity entity = entry.getKey();
            Impulse impulse = entry.getValue();
            if (entity.level() != impulse.level()) continue;
            if (applyImpulse(entity, impulse)) applied.add(entity);
        }
        for (var entry : hits) {
            LivingEntity entity = entry.getKey();
            Hit hit = entry.getValue();
            if (entity.level() == hit.level() && !applied.contains(entity)) applyHit(entity, hit);
        }
    }

    private static boolean applyImpulse(LivingEntity entity, Impulse impulse) {
        if (!canPush(entity)) {
            if (impulse.initialFlight()) ZhenMieManager.resolveInitialLaunch(entity, false);
            return false;
        }

        Vec3 requested = impulse.velocity();
        if (!finite(requested)) {
            if (impulse.initialFlight()) ZhenMieManager.resolveInitialLaunch(entity, false);
            return false;
        }

        Vec3 old = entity.getDeltaMovement();
        double up = canLift(entity) ? Math.max(0.0, requested.y) : 0.0;
        double y = up > 0.0 ? Math.max(old.y, up) : old.y;
        Vec3 velocity = new Vec3(requested.x, y, requested.z);
        boolean moved = up > 0.0 || requested.horizontalDistanceSqr() > 1.0e-5;
        if (moved) {
            entity.setDeltaMovement(velocity);
            if (up > 0.0) entity.setOnGround(false);
            syncVelocity(entity);
        }
        if (impulse.initialFlight()) {
            ZhenMieManager.resolveInitialLaunch(entity, moved && up >= ZhenMieRules.MIN_CLASH_LAUNCH_VELOCITY);
        }
        return moved;
    }

    private static void applyHit(LivingEntity entity, Hit hit) {
        if (!canPush(entity)) return;

        Vec3 old = entity.getDeltaMovement();
        double resistance = (1.0 - ZhenMieImpactAPI.knockbackResistance(entity))
                * ZhenMieAttributeAPI.impactResistanceMultiplier(entity);
        double sideways = hit.horizontal() * resistance;
        double up = canLift(entity) && (hit.launch() || entity.onGround())
                ? hit.height() * resistance : 0.0;
        double along = old.dot(hit.away());
        boolean needsSideways = sideways > 0.01 && along < sideways * 0.82;
        boolean needsLift = up > 0.01 && old.y < up * 0.72;
        if (needsSideways || needsLift) {
            Vec3 side = needsSideways
                    ? horizontal(old).subtract(hit.away().scale(along)).scale(0.30)
                            .add(hit.away().scale(sideways))
                    : horizontal(old);
            entity.setDeltaMovement(side.x, needsLift ? up : old.y, side.z);
            if (needsLift) entity.setOnGround(false);
            syncVelocity(entity);
        } else if (sideways > 0.01 && along >= sideways * 0.82) {
            syncVelocity(entity);
        }
    }

    private static void syncVelocity(LivingEntity entity) {
        entity.hasImpulse = true;
        entity.hurtMarked = true;
        if (entity instanceof ServerPlayer player && player.connection != null) {
            player.connection.send(new ClientboundSetEntityMotionPacket(entity));
        }
    }

    private static boolean finite(Vec3 v) {
        return Double.isFinite(v.x) && Double.isFinite(v.y) && Double.isFinite(v.z);
    }

    private static Vec3 horizontal(Vec3 v) {
        return new Vec3(v.x, 0.0, v.z);
    }

    static void clear() {
        HITS.clear();
        IMPULSES.clear();
        SHIELDED.clear();
    }
}
