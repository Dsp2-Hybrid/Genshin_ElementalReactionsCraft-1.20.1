package com.dsp2.genshinerc.common.core.combat.zhenmie;

import com.dsp2.genshinerc.common.core.combat.shield.ShieldManager;
import com.dsp2.genshinerc.common.core.element.FrozenControl;
import com.dsp2.genshinerc.common.core.reaction.ReactionDamage;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.IronGolem;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingDamageEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import yesman.epicfight.world.damagesource.EpicFightDamageSource;
import yesman.epicfight.world.damagesource.EpicFightDamageTypeTags;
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
    private record NativeMotion(Level level, long tick, Vec3 velocity) {}

    private static final Map<LivingEntity, Hit> HITS = new WeakHashMap<>();
    private static final Map<LivingEntity, Impulse> IMPULSES = new WeakHashMap<>();
    private static final Map<LivingEntity, NativeMotion> NATIVE_MOTION = new WeakHashMap<>();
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

    public static boolean usesPassivePhysics(LivingEntity entity) {
        return entity != null && entity.isAlive() && !entity.isSpectator() && !entity.isPassenger()
                && controlled(entity) && !FrozenControl.active(entity);
    }

    private static boolean canReceiveImpulse(LivingEntity entity) {
        return entity != null && !entity.level().isClientSide() && entity.isAlive()
                && !entity.isRemoved() && !entity.isSpectator() && !entity.isPassenger()
                && !ZhenMieImpactAPI.isImmune(entity) && !FrozenControl.active(entity);
    }

    public static boolean canPush(LivingEntity entity) {
        return canReceiveImpulse(entity) && !ShieldManager.protectsFromImpact(entity);
    }

    public static boolean canLift(LivingEntity entity) {
        return canPush(entity) && ZhenMieImpactAPI.canLaunch(entity)
                && (!(entity instanceof Player player) || !player.getAbilities().flying)
                && !entity.hasEffect(EpicFightMobEffects.STUN_IMMUNITY.get());
    }

    private static boolean canLiftFromHit(LivingEntity entity) {
        return canReceiveImpulse(entity) && !(entity instanceof IronGolem)
                && ZhenMieImpactAPI.knockbackResistance(entity) < 0.85
                && !entity.isInWater() && !entity.isInLava() && !entity.isNoGravity()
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

    public static void recordNativeMotion(LivingEntity entity, Vec3 velocity) {
        if (!canPush(entity) || !controlled(entity) || !finite(velocity)
                || velocity.lengthSqr() < 1.0e-6) return;

        NATIVE_MOTION.put(entity, new NativeMotion(entity.level(), entity.level().getGameTime(), velocity));
    }

    public static void beforeTravel(LivingEntity entity) {
        if (entity instanceof Player || entity.level().isClientSide()) return;
        NativeMotion nativeMotion = NATIVE_MOTION.remove(entity);
        if (!currentNativeMotion(entity, nativeMotion) || !usesPassivePhysics(entity) || !canPush(entity)) return;

        Vec3 current = entity.getDeltaMovement();
        Vec3 applied = nativeMotion.velocity();
        boolean recoverSide = current.horizontalDistanceSqr() < 1.0e-6
                && applied.horizontalDistanceSqr() >= 1.0e-6;
        boolean recoverUp = Math.abs(current.y) < 0.003 && applied.y > 0.01;
        if (recoverSide || recoverUp) {
            entity.setDeltaMovement(recoverSide ? applied.x : current.x,
                    recoverUp ? applied.y : current.y,
                    recoverSide ? applied.z : current.z);
            entity.hasImpulse = true;
        }
    }

    private static boolean currentNativeMotion(LivingEntity entity, NativeMotion motion) {
        if (motion == null || motion.level() != entity.level()) return false;
        long age = entity.level().getGameTime() - motion.tick();
        return age >= 0L && age <= 1L;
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
        if (!canReceiveImpulse(entity) || !Float.isFinite(height) || !Float.isFinite(horizontal)) return;
        float up = Math.max(0f, height);
        float side = canPush(entity) ? Math.max(0f, horizontal) : 0f;
        if (side <= 0f && (!launch || up <= 0f)) return;

        Vec3 away = new Vec3(direction.x, 0.0, direction.z);
        if (!finite(away) || away.lengthSqr() < 1.0e-6) side = 0f;
        if (side <= 0f && (!launch || up <= 0f)) return;

        Hit next = new Hit(entity.level(), side > 0f ? away.normalize() : Vec3.ZERO, up, side, launch);
        HITS.merge(entity, next, (old, update) -> {
            if (old.level() != update.level()) return update;
            if (old.launch() != update.launch()) return update.launch() ? update : old;
            return update.horizontal() + update.height() >= old.horizontal() + old.height() ? update : old;
        });
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void acceptedHit(LivingDamageEvent event) {
        explicitHitLaunch(event.getEntity(), event.getSource(), event.getAmount());
    }

    public static void explicitHitLaunch(LivingEntity victim, DamageSource source, float damage) {
        if (!canLiftFromHit(victim) || !controlled(victim) || !(damage > 0f) || !Float.isFinite(damage)
                || source.getEntity() == victim || ReactionDamage.reactionOf(source) != null) return;

        boolean nativeLaunch = source instanceof EpicFightDamageSource epic
                && epic.getStunType() == StunType.KNOCKDOWN
                && !source.is(EpicFightDamageTypeTags.NO_STUN);
        double impact = source instanceof EpicFightDamageSource epic
                ? ZhenMieRules.positive(epic.calculateImpact()) : 0.0;
        var profile = ZhenMieAttackAPI.registered(source);
        boolean profileLaunch = profile != null && profile.launchMultiplier() > 0f
                && (profile.intensity() == AttackIntensity.ASSAULT || profile.intensity() == AttackIntensity.FINISHER);
        if (!nativeLaunch && !profileLaunch) return;

        float damageRatio = Mth.clamp(damage / Math.max(1f, victim.getMaxHealth()) * 2.5f, 0f, 1f);
        double attackerForce = source.getEntity() instanceof LivingEntity attacker
                ? ZhenMieAttributeAPI.impactForce(attacker) : 0.0;
        double force = ZhenMieRules.soft(impact + 0.45 * attackerForce, 10.0);
        float height = (float) (0.32 + 0.18 * damageRatio + 0.17 * force);
        queueHit(victim, Vec3.ZERO, height, 0f, true);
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

        var applied = java.util.Collections.newSetFromMap(new IdentityHashMap<LivingEntity, Boolean>());
        for (var entry : impulses) {
            LivingEntity entity = entry.getKey();
            Impulse impulse = entry.getValue();
            if (entity.level() == impulse.level() && applyImpulse(entity, impulse)) applied.add(entity);
        }
        for (var entry : hits) {
            LivingEntity entity = entry.getKey();
            Hit hit = entry.getValue();
            if (entity.level() == hit.level() && !applied.contains(entity)) applyHit(entity, hit);
        }

        NATIVE_MOTION.entrySet().removeIf(entry -> {
            LivingEntity entity = entry.getKey();
            return entity == null || entity instanceof Player || !currentNativeMotion(entity, entry.getValue());
        });
        SHIELDED.clear();
    }

    private static boolean applyImpulse(LivingEntity entity, Impulse impulse) {
        if (!canPush(entity) || !finite(impulse.velocity())) {
            if (impulse.initialFlight()) ZhenMieManager.resolveInitialLaunch(entity, false);
            return false;
        }

        Vec3 requested = impulse.velocity();
        Vec3 old = entity.getDeltaMovement();
        double up = canLift(entity) ? Math.max(0.0, requested.y) : 0.0;
        boolean moved = up > 0.0 || requested.horizontalDistanceSqr() > 1.0e-5;
        if (moved) {
            NATIVE_MOTION.remove(entity);
            entity.setDeltaMovement(requested.x, up > 0.0 ? Math.max(old.y, up) : old.y, requested.z);
            if (up > 0.0) entity.setOnGround(false);
            syncVelocity(entity);
        }
        if (impulse.initialFlight()) {
            ZhenMieManager.resolveInitialLaunch(entity, moved && up >= ZhenMieRules.MIN_CLASH_LAUNCH_VELOCITY);
        }
        return moved;
    }

    private static void applyHit(LivingEntity entity, Hit hit) {
        if (!canReceiveImpulse(entity)) return;

        Vec3 old = entity.getDeltaMovement();
        double horizontalResistance = 1.0 - ZhenMieImpactAPI.knockbackResistance(entity);
        double verticalResistance = ZhenMieAttributeAPI.impactResistanceMultiplier(entity);
        boolean horizontalAllowed = canPush(entity);
        double sideways = horizontalAllowed ? hit.horizontal() * horizontalResistance * verticalResistance : 0.0;
        double up = hit.launch()
                ? (canLiftFromHit(entity) ? hit.height() * verticalResistance : 0.0)
                : (canLift(entity) && entity.onGround() ? hit.height() * horizontalResistance * verticalResistance : 0.0);
        double along = old.dot(hit.away());
        boolean needsHorizontal = sideways > 0.01 && along < sideways * 0.82;
        boolean needsVertical = up > 0.01 && old.y < up;
        if (!needsHorizontal && !needsVertical) return;

        Vec3 side = new Vec3(old.x, 0.0, old.z);
        NativeMotion nativeMotion = NATIVE_MOTION.remove(entity);
        if (horizontalAllowed && currentNativeMotion(entity, nativeMotion)
                && (entity instanceof ServerPlayer || side.horizontalDistanceSqr() < 1.0e-6)) {
            Vec3 applied = nativeMotion.velocity();
            side = new Vec3(applied.x, 0.0, applied.z);
        }
        if (needsHorizontal) {
            double directed = side.dot(hit.away());
            side = side.subtract(hit.away().scale(directed)).scale(0.30)
                    .add(hit.away().scale(Math.max(sideways, directed)));
        }
        entity.setDeltaMovement(side.x, needsVertical ? up : old.y, side.z);
        if (needsVertical) entity.setOnGround(false);
        syncVelocity(entity);
    }

    private static void syncVelocity(LivingEntity entity) {
        entity.hasImpulse = true;
        if (entity instanceof ServerPlayer player && player.connection != null) {
            player.connection.send(new ClientboundSetEntityMotionPacket(entity));
            entity.hurtMarked = false;
        } else {
            entity.hurtMarked = true;
        }
    }

    private static boolean finite(Vec3 velocity) {
        return Double.isFinite(velocity.x) && Double.isFinite(velocity.y) && Double.isFinite(velocity.z);
    }

    static void clear() {
        HITS.clear();
        IMPULSES.clear();
        NATIVE_MOTION.clear();
        SHIELDED.clear();
    }
}
