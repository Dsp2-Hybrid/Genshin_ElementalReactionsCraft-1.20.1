package com.dsp2.genshinerc.common.core.combat.zhenmie;

import com.dsp2.genshinerc.common.core.combat.shield.ShieldManager;
import com.dsp2.genshinerc.common.core.element.FrozenControl;
import com.dsp2.genshinerc.common.core.reaction.ReactionDamage;
import com.dsp2.genshinerc.common.network.GenshinercNetwork;
import com.dsp2.genshinerc.common.network.packet.combat.SyncZhenMiePacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.IronGolem;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.ForgeMod;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingDamageEvent;
import net.minecraftforge.event.entity.living.LivingKnockBackEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.network.PacketDistributor;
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
    private static final float VANILLA_HIT_KNOCKBACK = 0.4f;
    private static final double MOTION_EPSILON = 0.003;
    private static final double MOTION_EPSILON_SQUARED = MOTION_EPSILON * MOTION_EPSILON;

    private record Hit(Level level, Vec3 away, float height, float horizontal, boolean launch) {}
    private record Impulse(Level level, Vec3 velocity, int priority, boolean initialFlight) {}
    private record NativeMotion(Level level, long tick, Vec3 velocity) {}
    private record PlayerHit(Level level, long tick, Vec3 beforeNativeKnockback, Vec3 meleeDirection) {}
    private record ClientMotion(Level level, int tick, Vec3 velocity) {}
    private record PlayerImpulse(Level level, int entityId, int receivedTick, Vec3 velocity,
                                 boolean horizontal, boolean vertical) {}

    private static final Map<LivingEntity, Hit> HITS = new WeakHashMap<>();
    private static final Map<LivingEntity, Impulse> IMPULSES = new WeakHashMap<>();
    private static final Map<LivingEntity, NativeMotion> NATIVE_MOTION = new WeakHashMap<>();
    private static final Map<ServerPlayer, PlayerHit> PLAYER_HITS = new WeakHashMap<>();
    private static final Map<ServerPlayer, LivingKnockBackEvent> PLAYER_KNOCKBACK = new IdentityHashMap<>();
    private static final Map<LivingEntity, Map<DamageSource, Long>> SHIELDED = new WeakHashMap<>();
    private static final Map<LivingEntity, ClientMotion> CLIENT_MOTION = new WeakHashMap<>();

    private static PlayerImpulse pendingPlayerImpulse;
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
        for (int step = 0; step < 12 && vertical > 0.0; step++) {
            rise += vertical;
            if (rise + 1.0e-6 >= threshold) {
                boolean clear = entity.level().noCollision(entity, entity.getBoundingBox().move(0.0, threshold, 0.0));
                ZhenMieMotionTrace.note(entity, "FLIGHT_PREDICTION",
                        "requested=%s gravity=%.5f rise=%.5f clearance=%s wait=%s", impulse, gravity, rise, clear, clear);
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
        if (!canReceiveImpulse(entity) || !controlled(entity) || !finite(velocity)
                || velocity.lengthSqr() < MOTION_EPSILON_SQUARED) return;

        NATIVE_MOTION.put(entity, new NativeMotion(entity.level(), entity.level().getGameTime(), velocity));
        ZhenMieMotionTrace.note(entity, "NATIVE_SAVED", "velocity=%s", velocity);
    }

    public static void receivePlayerImpulse(Player player, Vec3 velocity, boolean horizontal, boolean vertical) {
        if (!player.level().isClientSide() || !player.isLocalPlayer() || !finite(velocity)
                || (!horizontal && !vertical)) return;

        PlayerImpulse previous = pendingPlayerImpulse;
        if (previous != null && previous.level() == player.level() && previous.entityId() == player.getId()
                && player.tickCount - previous.receivedTick() <= 2) {
            if (!horizontal && previous.horizontal()) {
                velocity = new Vec3(previous.velocity().x, velocity.y, previous.velocity().z);
                horizontal = true;
            }
            if (!vertical && previous.vertical()) {
                velocity = new Vec3(velocity.x, previous.velocity().y, velocity.z);
                vertical = true;
            }
        }

        pendingPlayerImpulse = new PlayerImpulse(player.level(), player.getId(), player.tickCount,
                velocity, horizontal, vertical);
        ZhenMieMotionTrace.note(player, "PLAYER_IMPULSE_RECEIVED",
                "velocity=%s horizontal=%s vertical=%s", velocity, horizontal, vertical);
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
            if (!(entity instanceof Player player) || !player.isLocalPlayer()) return;
            ClientMotion captured = CLIENT_MOTION.remove(entity);
            if (consumePlayerImpulse(player)) return;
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

    private static boolean consumePlayerImpulse(Player player) {
        PlayerImpulse impulse = pendingPlayerImpulse;
        if (impulse == null) return false;
        pendingPlayerImpulse = null;

        int age = player.tickCount - impulse.receivedTick();
        if (impulse.level() != player.level() || impulse.entityId() != player.getId() || age < 0 || age > 4
                || !player.isAlive() || player.isSpectator() || player.isPassenger()
                || FrozenControl.active(player)) return false;

        Vec3 current = player.getDeltaMovement();
        Vec3 requested = impulse.velocity();
        Vec3 next = new Vec3(impulse.horizontal() ? requested.x : current.x,
                impulse.vertical() ? requested.y : current.y,
                impulse.horizontal() ? requested.z : current.z);
        player.setDeltaMovement(next);
        if (impulse.vertical() && next.y > MOTION_EPSILON) player.setOnGround(false);
        player.hasImpulse = true;

        ZhenMieMotionTrace.note(player, "PLAYER_IMPULSE_APPLIED", "before=%s after=%s age=%d", current, next, age);
        return true;
    }

    private static void restoreLostMotion(LivingEntity entity, Vec3 captured) {
        Vec3 current = entity.getDeltaMovement();
        boolean lostHorizontal = !hasHorizontal(current) && hasHorizontal(captured);
        boolean lostLift = Math.abs(current.y) < MOTION_EPSILON && captured.y >= MOTION_EPSILON;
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
        boolean dropped = (!finite(velocity) || velocity.lengthSqr() < MOTION_EPSILON_SQUARED) && !initialFlight;
        ZhenMieMotionTrace.note(entity, "QUEUE_IMPULSE", "priority=%d requested=%s initialFlight=%s dropped=%s",
                priority, velocity, initialFlight, dropped);
        if (dropped) return;

        Impulse incoming = new Impulse(entity.level(), velocity, priority, initialFlight);
        IMPULSES.merge(entity, incoming, (previous, next) -> {
            if (previous.level() != next.level()) return next;
            Impulse selected = previous.priority() > next.priority() ? previous : next;
            return new Impulse(selected.level(), selected.velocity(), selected.priority(),
                    previous.initialFlight() || next.initialFlight());
        });
    }

    public static void queueHit(LivingEntity entity, Vec3 direction, float height, float horizontal, boolean launch) {
        if (!canReceiveImpulse(entity) || !Float.isFinite(height) || !Float.isFinite(horizontal)) return;

        float up = Math.max(0f, height);
        float side = canPush(entity) ? Math.max(0f, horizontal) : 0f;
        Vec3 away = horizontalUnit(direction);
        if (away.lengthSqr() == 0.0) side = 0f;
        if (side <= 0f && (!launch || up <= 0f)) return;

        Hit incoming = new Hit(entity.level(), side > 0f ? away : Vec3.ZERO, up, side, launch);
        HITS.merge(entity, incoming, (previous, next) -> {
            if (previous.level() != next.level()) return next;
            Hit horizontalHit = previous.horizontal() > next.horizontal() ? previous : next;
            Hit verticalHit;
            if (previous.launch() != next.launch()) {
                verticalHit = previous.launch() ? previous : next;
            } else {
                verticalHit = previous.height() > next.height() ? previous : next;
            }
            return new Hit(next.level(), horizontalHit.away(), verticalHit.height(),
                    horizontalHit.horizontal(), verticalHit.launch());
        });
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void acceptedHit(LivingDamageEvent event) {
        LivingEntity entity = event.getEntity();
        DamageSource source = event.getSource();
        float damage = event.getAmount();
        if (!canReceiveImpulse(entity) || !controlled(entity) || !(damage > 0f) || !Float.isFinite(damage)
                || source.getEntity() == entity || ReactionDamage.reactionOf(source) != null) return;

        if (entity instanceof ServerPlayer player && !wasShielded(player, source)) {
            long now = player.level().getGameTime();
            PlayerHit prior = PLAYER_HITS.get(player);
            Vec3 direction = meleeKnockbackDirection(player, source);
            if (prior == null || prior.level() != player.level() || prior.tick() != now) {
                PLAYER_KNOCKBACK.remove(player);
                PLAYER_HITS.put(player, new PlayerHit(player.level(), now, player.getDeltaMovement(), direction));
            } else if (direction.lengthSqr() > 0.0) {
                PLAYER_KNOCKBACK.remove(player);
                PLAYER_HITS.put(player, new PlayerHit(player.level(), now, prior.beforeNativeKnockback(), direction));
            }
        }

        explicitHitLaunch(entity, source, damage);
    }

    private static Vec3 meleeKnockbackDirection(ServerPlayer player, DamageSource source) {
        if (!downed(player) || !canPush(player) || source.is(DamageTypeTags.NO_IMPACT)
                || !(source.getDirectEntity() instanceof LivingEntity attacker) || source.getEntity() != attacker
                || (player.invulnerableTime > 10 && !source.is(DamageTypeTags.BYPASSES_COOLDOWN))) {
            return Vec3.ZERO;
        }

        Vec3 away = horizontalUnit(player.position().subtract(attacker.position()));
        if (away.lengthSqr() > 0.0) return away;

        away = horizontalUnit(attacker.getLookAngle());
        if (away.lengthSqr() > 0.0) return away;
        return horizontalUnit(player.getLookAngle().scale(-1.0));
    }

    @SubscribeEvent(priority = EventPriority.LOWEST, receiveCanceled = true)
    public static void observePlayerKnockback(LivingKnockBackEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        PlayerHit hit = currentPlayerHit(player);
        if (hit == null || hit.meleeDirection().lengthSqr() == 0.0) return;
        PLAYER_KNOCKBACK.put(player, event);
    }

    public static void explicitHitLaunch(LivingEntity victim, DamageSource source, float damage) {
        if (!canLiftFromHit(victim) || !controlled(victim) || !(damage > 0f) || !Float.isFinite(damage)
                || source.getEntity() == victim || ReactionDamage.reactionOf(source) != null) return;

        if (!(source instanceof EpicFightDamageSource) && source.getDirectEntity() instanceof IronGolem
                && source.getDirectEntity() == source.getEntity()) {
            if (!(victim instanceof ServerPlayer)) return;

            double nativeHeight = 0.4 * (1.0 - ZhenMieImpactAPI.knockbackResistance(victim));
            queueHit(victim, Vec3.ZERO, (float) nativeHeight, 0f, true);
            ZhenMieMotionTrace.note(victim, "IRON_GOLEM_MELEE_LIFT",
                    "source=%s expectedY=%.5f", source.getMsgId(), nativeHeight);
            return;
        }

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

        Set<LivingEntity> settled = Collections.newSetFromMap(new IdentityHashMap<>());
        for (var entry : impulses) {
            LivingEntity entity = entry.getKey();
            Impulse impulse = entry.getValue();
            if (entity.level() == impulse.level() && applyImpulse(entity, impulse)) settled.add(entity);
        }
        for (var entry : hits) {
            LivingEntity entity = entry.getKey();
            Hit hit = entry.getValue();
            if (entity.level() == hit.level() && !settled.contains(entity) && applyHit(entity, hit)) {
                settled.add(entity);
            }
        }

        flushNativePlayerMotion(settled);
        NATIVE_MOTION.entrySet().removeIf(entry -> entry.getKey() == null
                || !currentNativeMotion(entry.getKey(), entry.getValue()));
        PLAYER_HITS.clear();
        PLAYER_KNOCKBACK.clear();
        SHIELDED.clear();
    }

    private static void flushNativePlayerMotion(Set<LivingEntity> settled) {
        Set<ServerPlayer> targets = Collections.newSetFromMap(new IdentityHashMap<>());
        targets.addAll(PLAYER_HITS.keySet());
        for (LivingEntity entity : NATIVE_MOTION.keySet()) {
            if (entity instanceof ServerPlayer player) targets.add(player);
        }

        for (ServerPlayer player : targets) {
            if (player == null) continue;
            NativeMotion captured = NATIVE_MOTION.remove(player);
            if (settled.contains(player) || !usesPassivePhysics(player) || !canReceiveImpulse(player)) continue;

            Vec3 chosen = nativePlayerVelocity(player, captured, true);
            boolean horizontal = canPush(player) && hasHorizontal(chosen);
            boolean vertical = chosen.y > MOTION_EPSILON;
            if (horizontal || vertical) {
                publishVelocity(player, chosen, horizontal, vertical);
            } else {
                ZhenMieMotionTrace.note(player, "PLAYER_FLUSH_NO_VELOCITY", "native=%s", chosen);
            }
        }
    }

    private static PlayerHit currentPlayerHit(ServerPlayer player) {
        PlayerHit hit = PLAYER_HITS.get(player);
        return hit != null && hit.level() == player.level() && hit.tick() == player.level().getGameTime()
                ? hit : null;
    }

    private static Vec3 nativePlayerVelocity(ServerPlayer player, NativeMotion captured, boolean allowMeleeFallback) {
        PlayerHit hit = currentPlayerHit(player);
        Vec3 saved = currentNativeMotion(player, captured) ? captured.velocity() : Vec3.ZERO;
        Vec3 current = player.getDeltaMovement();
        if (!finite(current)) current = Vec3.ZERO;

        boolean freshHorizontal = hit != null && hasHorizontal(current)
                && hasHorizontal(current.subtract(hit.beforeNativeKnockback()));
        boolean freshVertical = hit != null
                && Math.abs(current.y - hit.beforeNativeKnockback().y) >= MOTION_EPSILON;
        Vec3 side = Vec3.ZERO;
        if (hasHorizontal(saved)) {
            side = saved;
        } else if (freshHorizontal) {
            side = current;
        } else if (allowMeleeFallback && hit != null) {
            side = meleeKnockbackFallback(player, hit.meleeDirection());
        }

        double vertical = freshVertical ? Math.max(current.y, saved.y) : saved.y;
        return new Vec3(side.x, vertical, side.z);
    }

    private static Vec3 meleeKnockbackFallback(ServerPlayer player, Vec3 away) {
        if (away.lengthSqr() == 0.0 || !downed(player) || !canPush(player)) return Vec3.ZERO;

        LivingKnockBackEvent knockback = PLAYER_KNOCKBACK.get(player);
        if (knockback == null) {
            knockback = new LivingKnockBackEvent(player, VANILLA_HIT_KNOCKBACK, -away.x, -away.z);
            PLAYER_KNOCKBACK.put(player, knockback);
            MinecraftForge.EVENT_BUS.post(knockback);
        }
        if (knockback.isCanceled() || !Float.isFinite(knockback.getStrength()) || knockback.getStrength() <= 0f
                || !canPush(player)) return Vec3.ZERO;

        double strength = knockback.getStrength() * (1.0 - ZhenMieImpactAPI.knockbackResistance(player));
        Vec3 direction = horizontalUnit(new Vec3(-knockback.getRatioX(), 0.0, -knockback.getRatioZ()));
        Vec3 velocity = direction.scale(strength);
        ZhenMieMotionTrace.note(player, "PLAYER_MELEE_KNOCKBACK_FALLBACK", "velocity=%s", velocity);
        return velocity;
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

        double up = canLift(entity) ? Math.max(0.0, requested.y) : 0.0;
        boolean vertical = up >= MOTION_EPSILON;
        boolean horizontal = hasHorizontal(requested);
        Vec3 old = entity.getDeltaMovement();

        if (vertical || horizontal) {
            NATIVE_MOTION.remove(entity);
            double appliedY = up;
            if (impulse.priority() != CLASH && !(entity instanceof ServerPlayer)) {
                appliedY = Math.max(old.y, up);
            }
            publishVelocity(entity, new Vec3(requested.x, appliedY, requested.z), horizontal, vertical);
        }

        ZhenMieMotionTrace.note(entity, "IMPULSE_RESULT",
                "priority=%d before=%s requested=%s after=%s horizontal=%s vertical=%s initialFlight=%s",
                impulse.priority(), old, requested, entity.getDeltaMovement(), horizontal, vertical,
                impulse.initialFlight());
        if (impulse.initialFlight()) ZhenMieManager.resolveInitialLaunch(entity, vertical);
        return vertical || horizontal;
    }

    private static boolean applyHit(LivingEntity entity, Hit hit) {
        if (!canReceiveImpulse(entity)) return false;

        NativeMotion captured = NATIVE_MOTION.get(entity);
        boolean horizontalAllowed = canPush(entity);
        Vec3 old = entity.getDeltaMovement();
        Vec3 nativeVelocity = Vec3.ZERO;
        if (entity instanceof ServerPlayer player) {
            nativeVelocity = nativePlayerVelocity(player, captured, hit.horizontal() <= 0f);
        } else if (horizontalAllowed && currentNativeMotion(entity, captured)) {
            restoreLostMotion(entity, captured.velocity());
            old = entity.getDeltaMovement();
        }

        double horizontalResistance = 1.0 - ZhenMieImpactAPI.knockbackResistance(entity);
        double verticalResistance = ZhenMieAttributeAPI.impactResistanceMultiplier(entity);
        double sideways = horizontalAllowed ? hit.horizontal() * horizontalResistance * verticalResistance : 0.0;
        double up = 0.0;
        if (hit.launch() && canLiftFromHit(entity)) {
            up = hit.height() * verticalResistance;
        } else if (!hit.launch() && canLift(entity) && entity.onGround()) {
            up = hit.height() * horizontalResistance * verticalResistance;
        }

        Vec3 base = entity instanceof ServerPlayer ? nativeVelocity : old;
        Vec3 side = new Vec3(base.x, 0.0, base.z);
        boolean needsHorizontal = sideways > MOTION_EPSILON && side.dot(hit.away()) < sideways * 0.82;
        if (needsHorizontal) {
            double directed = side.dot(hit.away());
            side = side.subtract(hit.away().scale(directed)).scale(0.30)
                    .add(hit.away().scale(Math.max(sideways, directed)));
        }

        boolean horizontal = needsHorizontal
                || (entity instanceof ServerPlayer && horizontalAllowed && hasHorizontal(side));
        boolean vertical;
        double appliedY;
        if (entity instanceof ServerPlayer) {
            appliedY = Math.max(up, nativeVelocity.y);
            vertical = appliedY > MOTION_EPSILON;
        } else {
            appliedY = up;
            vertical = up > MOTION_EPSILON && old.y < up;
        }
        if (!horizontal && !vertical) return false;

        NATIVE_MOTION.remove(entity);
        publishVelocity(entity, new Vec3(side.x, appliedY, side.z), horizontal, vertical);
        return true;
    }

    private static void publishVelocity(LivingEntity entity, Vec3 velocity, boolean horizontal, boolean vertical) {
        Vec3 current = entity.getDeltaMovement();
        Vec3 applied = new Vec3(horizontal ? velocity.x : current.x, vertical ? velocity.y : current.y,
                horizontal ? velocity.z : current.z);
        entity.setDeltaMovement(applied);
        entity.hasImpulse = true;

        if (entity instanceof ServerPlayer player && player.connection != null) {
            GenshinercNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(() -> player),
                    SyncZhenMiePacket.impact(player.getId(), velocity, horizontal, vertical));
            player.hurtMarked = false;
            ZhenMieMotionTrace.note(player, "PLAYER_IMPULSE_SENT", "velocity=%s horizontal=%s vertical=%s",
                    velocity, horizontal, vertical);
            return;
        }

        if (vertical && applied.y > MOTION_EPSILON) entity.setOnGround(false);
        entity.hurtMarked = true;
        ZhenMieMotionTrace.note(entity, "VELOCITY_TRACKER_MARK", "velocity=%s", applied);
    }

    private static Vec3 horizontalUnit(Vec3 vector) {
        if (!finite(vector) || vector.horizontalDistanceSqr() < 1.0e-6) return Vec3.ZERO;
        return new Vec3(vector.x, 0.0, vector.z).normalize();
    }

    private static boolean hasHorizontal(Vec3 velocity) {
        return finite(velocity) && velocity.horizontalDistanceSqr() >= MOTION_EPSILON_SQUARED;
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
        PLAYER_KNOCKBACK.clear();
        SHIELDED.clear();
    }
}
