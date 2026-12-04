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
import net.minecraftforge.common.ForgeMod;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingDamageEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import yesman.epicfight.world.damagesource.EpicFightDamageSource;
import yesman.epicfight.world.damagesource.EpicFightDamageTypeTags;
import yesman.epicfight.world.damagesource.StunType;
import yesman.epicfight.world.effect.EpicFightMobEffects;

import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.function.Predicate;

@Mod.EventBusSubscriber(modid = "genshinerc")
public final class ZhenMieHitMotion {
    private static final int OVERLOAD_FALLBACK = 1;
    private static final int OVERLOAD = 2;
    private static final int CLASH = 3;
    private static final double MOTION_EPSILON = 0.01;
    private static final double MOTION_EPSILON_SQUARED = MOTION_EPSILON * MOTION_EPSILON;

    private record Hit(Level level, Vec3 away, float height, float horizontal, boolean launch) {}
    private record Impulse(Level level, Vec3 velocity, int priority, boolean initialFlight) {}
    private record NativeMotion(Level level, long tick, Vec3 velocity) {}
    private record PlayerHit(Level level, long tick) {}
    private record ClientMotion(Level level, int tick, Vec3 velocity) {}

    private static final Map<LivingEntity, Hit> HITS = new WeakHashMap<>();
    private static final Map<LivingEntity, Impulse> IMPULSES = new WeakHashMap<>();
    private static final Map<LivingEntity, NativeMotion> NATIVE_MOTION = new WeakHashMap<>();
    private static final Map<ServerPlayer, PlayerHit> PLAYER_HITS = new WeakHashMap<>();
    private static final Map<LivingEntity, Map<DamageSource, Long>> SHIELDED = new WeakHashMap<>();
    private static final Map<LivingEntity, ClientMotion> CLIENT_MOTION = new WeakHashMap<>();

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
        if (!finite(impulse) || impulse.y < MOTION_EPSILON || !canLift(entity)) {
            ZhenMieMotionTrace.note(entity, "FLIGHT_PREDICTION",
                    "requested=%s wait=false reason=velocity-or-lift", impulse);
            return false;
        }

        var gravityAttribute = entity.getAttribute(ForgeMod.ENTITY_GRAVITY.get());
        double gravity = gravityAttribute == null ? 0.08 : gravityAttribute.getValue();
        double threshold = ZhenMieRules.MIN_CLASH_FLIGHT_RISE;
        double rise = 0.0;
        double vertical = impulse.y;

        for (int tick = 0; tick < 12 && vertical > 0.0; tick++) {
            rise += vertical;
            if (rise + 1.0e-6 >= threshold) {
                boolean clear = entity.level().noCollision(entity, entity.getBoundingBox().move(0.0, threshold, 0.0));
                ZhenMieMotionTrace.note(entity, "FLIGHT_PREDICTION",
                        "requested=%s gravity=%.5f rise=%.5f clearance=%s wait=%s",
                        impulse, gravity, rise, clear, clear);
                return clear;
            }
            vertical = (vertical - gravity) * 0.98;
        }

        ZhenMieMotionTrace.note(entity, "FLIGHT_PREDICTION",
                "requested=%s gravity=%.5f rise=%.5f wait=false reason=rise", impulse, gravity, rise);
        return false;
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
                || velocity.lengthSqr() < MOTION_EPSILON_SQUARED) {
            ZhenMieMotionTrace.note(entity, "NATIVE_NOT_SAVED", "velocity=%s", velocity);
            return;
        }

        NATIVE_MOTION.put(entity, new NativeMotion(entity.level(), entity.level().getGameTime(), velocity));
        ZhenMieMotionTrace.note(entity, "NATIVE_SAVED", "velocity=%s", velocity);
    }

    public static void captureClientMotion(LivingEntity entity) {
        if (!entity.level().isClientSide() || !(entity instanceof Player player) || !player.isLocalPlayer()) return;

        CLIENT_MOTION.remove(entity);
        if (!usesPassivePhysics(entity)) return;

        Vec3 velocity = entity.getDeltaMovement();
        if (finite(velocity) && velocity.lengthSqr() >= MOTION_EPSILON_SQUARED) {
            CLIENT_MOTION.put(entity, new ClientMotion(entity.level(), entity.tickCount, velocity));
        }
    }

    public static void beforeTravel(LivingEntity entity) {
        if (entity.level().isClientSide()) {
            ClientMotion captured = CLIENT_MOTION.remove(entity);
            if (captured == null || captured.level() != entity.level() || !usesPassivePhysics(entity)) return;

            int age = entity.tickCount - captured.tick();
            if (age >= 0 && age <= 1) restoreLostMotion(entity, captured.velocity());
            return;
        }

        if (entity instanceof Player) return;
        NativeMotion captured = NATIVE_MOTION.remove(entity);
        if (currentNativeMotion(entity, captured) && usesPassivePhysics(entity) && canPush(entity)) {
            restoreLostMotion(entity, captured.velocity());
        }
    }

    private static void restoreLostMotion(LivingEntity entity, Vec3 captured) {
        Vec3 current = entity.getDeltaMovement();
        boolean lostHorizontal = current.horizontalDistanceSqr() < MOTION_EPSILON_SQUARED
                && captured.horizontalDistanceSqr() >= MOTION_EPSILON_SQUARED;
        boolean lostLift = Math.abs(current.y) < 0.003 && captured.y >= MOTION_EPSILON;
        if (!lostHorizontal && !lostLift) return;

        entity.setDeltaMovement(lostHorizontal ? captured.x : current.x,
                lostLift ? captured.y : current.y,
                lostHorizontal ? captured.z : current.z);
        entity.hasImpulse = true;

        ZhenMieMotionTrace.note(entity, "RESTORE_VELOCITY", "before=%s saved=%s after=%s",
                current, captured, entity.getDeltaMovement());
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
        boolean dropped = (!finite(velocity) || velocity.lengthSqr() <= 1.0e-5) && !initialFlight;
        ZhenMieMotionTrace.note(entity, "QUEUE_IMPULSE",
                "priority=%d requested=%s initialFlight=%s dropped=%s", priority, velocity, initialFlight, dropped);
        if (dropped) return;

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
        LivingEntity entity = event.getEntity();
        DamageSource source = event.getSource();
        float damage = event.getAmount();

        if (entity instanceof ServerPlayer player && damage > 0f && Float.isFinite(damage)
                && controlled(player) && canPush(player) && !wasShielded(player, source)
                && source.getEntity() != player && ReactionDamage.reactionOf(source) == null) {
            PLAYER_HITS.put(player, new PlayerHit(player.level(), player.level().getGameTime()));
            ZhenMieMotionTrace.note(player, "PLAYER_HIT_TRACKED", "source=%s", source.getMsgId());
        }

        explicitHitLaunch(entity, source, damage);
    }

    public static void explicitHitLaunch(LivingEntity victim, DamageSource source, float damage) {
        if (!canLiftFromHit(victim) || !controlled(victim) || !(damage > 0f) || !Float.isFinite(damage)
                || source.getEntity() == victim || ReactionDamage.reactionOf(source) != null) return;

        boolean nativeLaunch = source instanceof EpicFightDamageSource epic
                && epic.getStunType() == StunType.KNOCKDOWN && !source.is(EpicFightDamageTypeTags.NO_STUN);
        var profile = ZhenMieAttackAPI.registered(source);
        boolean profileLaunch = profile != null && profile.launchMultiplier() > 0f
                && (profile.intensity() == AttackIntensity.ASSAULT || profile.intensity() == AttackIntensity.FINISHER);
        if (!nativeLaunch && !profileLaunch) return;

        double impact = source instanceof EpicFightDamageSource epic
                ? ZhenMieRules.positive(epic.calculateImpact()) : 0.0;
        double attackerForce = source.getEntity() instanceof LivingEntity attacker
                ? ZhenMieAttributeAPI.impactForce(attacker) : 0.0;
        float damageRatio = Mth.clamp(damage / Math.max(1f, victim.getMaxHealth()) * 2.5f, 0f, 1f);
        double force = ZhenMieRules.soft(impact + 0.45 * attackerForce, 10.0);
        float height = (float) (0.32 + 0.18 * damageRatio + 0.17 * force);

        ZhenMieMotionTrace.note(victim, "EXPLICIT_HIT_LAUNCH", "source=%s height=%.5f", source.getMsgId(), height);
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

        Set<LivingEntity> sent = Collections.newSetFromMap(new IdentityHashMap<>());
        for (var entry : impulses) {
            LivingEntity entity = entry.getKey();
            Impulse impulse = entry.getValue();
            if (entity.level() == impulse.level() && applyImpulse(entity, impulse)) sent.add(entity);
        }

        for (var entry : hits) {
            LivingEntity entity = entry.getKey();
            Hit hit = entry.getValue();
            if (entity.level() == hit.level() && !sent.contains(entity) && applyHit(entity, hit)) sent.add(entity);
        }

        flushPlayerMotion(sent);

        NATIVE_MOTION.entrySet().removeIf(entry -> entry.getKey() == null
                || !currentNativeMotion(entry.getKey(), entry.getValue()));
        PLAYER_HITS.clear();
        SHIELDED.clear();
    }

    private static void flushPlayerMotion(Set<LivingEntity> sent) {
        Set<ServerPlayer> players = Collections.newSetFromMap(new IdentityHashMap<>());
        players.addAll(PLAYER_HITS.keySet());
        for (LivingEntity entity : NATIVE_MOTION.keySet()) {
            if (entity instanceof ServerPlayer player) players.add(player);
        }

        for (ServerPlayer player : players) {
            if (player == null) continue;

            NativeMotion captured = NATIVE_MOTION.remove(player);
            PlayerHit hit = PLAYER_HITS.get(player);
            boolean currentHit = hit != null && hit.level() == player.level()
                    && hit.tick() == player.level().getGameTime();
            boolean currentCapture = currentNativeMotion(player, captured);
            boolean alreadySent = sent.contains(player);

            if (alreadySent || !usesPassivePhysics(player) || !canPush(player) || (!currentHit && !currentCapture)) {
                ZhenMieMotionTrace.note(player, "PLAYER_FLUSH_SKIP", "sent=%s currentHit=%s native=%s",
                        alreadySent, currentHit, currentCapture);
                continue;
            }

            if (currentCapture) restoreLostMotion(player, captured.velocity());
            Vec3 velocity = player.getDeltaMovement();
            if (finite(velocity) && (velocity.horizontalDistanceSqr() >= MOTION_EPSILON_SQUARED
                    || velocity.y >= MOTION_EPSILON)) {
                syncVelocity(player);
            } else {
                ZhenMieMotionTrace.note(player, "PLAYER_FLUSH_NO_VELOCITY", "current=%s native=%s",
                        velocity, currentCapture ? captured.velocity() : null);
            }
        }
    }

    private static boolean applyImpulse(LivingEntity entity, Impulse impulse) {
        Vec3 requested = impulse.velocity();
        if (!canPush(entity) || !finite(requested)) {
            if (ZhenMieMotionTrace.enabled(entity)) {
                ZhenMieMotionTrace.note(entity, "IMPULSE_BLOCKED", "requested=%s initialFlight=%s %s",
                        requested, impulse.initialFlight(), ZhenMieMotionTrace.rules(entity));
            }
            if (impulse.initialFlight()) ZhenMieManager.resolveInitialLaunch(entity, false);
            return false;
        }

        Vec3 old = entity.getDeltaMovement();
        double up = canLift(entity) ? Math.max(0.0, requested.y) : 0.0;
        boolean lifted = up >= MOTION_EPSILON;
        boolean moved = lifted || requested.horizontalDistanceSqr() >= MOTION_EPSILON_SQUARED;

        if (moved) {
            NATIVE_MOTION.remove(entity);

            double vertical = old.y;
            if (lifted) {
                vertical = impulse.priority() == CLASH ? up : Math.max(old.y, up);
            }

            entity.setDeltaMovement(requested.x, vertical, requested.z);
            if (lifted && !(entity instanceof ServerPlayer)) entity.setOnGround(false);
            syncVelocity(entity);
        }

        ZhenMieMotionTrace.note(entity, "IMPULSE_RESULT",
                "priority=%d before=%s requested=%s after=%s moved=%s lifted=%s initialFlight=%s",
                impulse.priority(), old, requested, entity.getDeltaMovement(), moved, lifted, impulse.initialFlight());
        if (impulse.initialFlight()) ZhenMieManager.resolveInitialLaunch(entity, lifted);
        return moved;
    }

    private static boolean applyHit(LivingEntity entity, Hit hit) {
        if (!canReceiveImpulse(entity)) return false;

        boolean horizontalAllowed = canPush(entity);
        NativeMotion captured = NATIVE_MOTION.get(entity);
        if (horizontalAllowed && currentNativeMotion(entity, captured)) {
            restoreLostMotion(entity, captured.velocity());
        }

        Vec3 old = entity.getDeltaMovement();
        double horizontalResistance = 1.0 - ZhenMieImpactAPI.knockbackResistance(entity);
        double verticalResistance = ZhenMieAttributeAPI.impactResistanceMultiplier(entity);
        double sideways = horizontalAllowed ? hit.horizontal() * horizontalResistance * verticalResistance : 0.0;
        double up = 0.0;

        if (hit.launch()) {
            if (canLiftFromHit(entity)) up = hit.height() * verticalResistance;
        } else if (canLift(entity) && entity.onGround()) {
            up = hit.height() * horizontalResistance * verticalResistance;
        }

        boolean needsHorizontal = sideways > MOTION_EPSILON && old.dot(hit.away()) < sideways * 0.82;
        boolean needsVertical = up > MOTION_EPSILON && old.y < up;
        if (!needsHorizontal && !needsVertical) return false;

        Vec3 side = new Vec3(old.x, 0.0, old.z);
        if (needsHorizontal) {
            double directed = side.dot(hit.away());
            side = side.subtract(hit.away().scale(directed)).scale(0.30)
                    .add(hit.away().scale(Math.max(sideways, directed)));
        }

        NATIVE_MOTION.remove(entity);
        entity.setDeltaMovement(side.x, needsVertical ? up : old.y, side.z);
        if (needsVertical && !(entity instanceof ServerPlayer)) entity.setOnGround(false);
        syncVelocity(entity);
        return true;
    }

    private static void syncVelocity(LivingEntity entity) {
        entity.hasImpulse = true;
        if (entity instanceof ServerPlayer player && player.connection != null) {
            var packet = new ClientboundSetEntityMotionPacket(player);
            ZhenMieMotionTrace.note(entity, "VELOCITY_PACKET_SEND", "raw=%d,%d,%d velocity=%s",
                    packet.getXa(), packet.getYa(), packet.getZa(), entity.getDeltaMovement());
            player.connection.send(packet);
            entity.hurtMarked = false;
        } else {
            entity.hurtMarked = true;
            ZhenMieMotionTrace.note(entity, "VELOCITY_TRACKER_MARK", "velocity=%s", entity.getDeltaMovement());
        }
    }

    private static boolean finite(Vec3 velocity) {
        return velocity != null && Double.isFinite(velocity.x)
                && Double.isFinite(velocity.y) && Double.isFinite(velocity.z);
    }

    static void clear() {
        HITS.clear();
        IMPULSES.clear();
        NATIVE_MOTION.clear();
        PLAYER_HITS.clear();
        SHIELDED.clear();
    }
}
