package com.dsp2.genshinerc.common.core.combat.epicfight;

import com.dsp2.genshinerc.common.core.combat.shield.ShieldManager;
import com.dsp2.genshinerc.common.core.combat.zhenmie.DefenseOutcome;
import com.dsp2.genshinerc.common.core.combat.zhenmie.ZhenMieAttackAPI;
import com.dsp2.genshinerc.common.core.combat.zhenmie.ZhenMieAttributeAPI;
import com.dsp2.genshinerc.common.core.combat.zhenmie.ZhenMieHitMotion;
import com.dsp2.genshinerc.common.core.combat.zhenmie.ZhenMieOverloadMotion;
import com.dsp2.genshinerc.common.core.combat.zhenmie.ZhenMieManager;
import com.dsp2.genshinerc.common.core.combat.zhenmie.ZhenMieRules;
import com.dsp2.genshinerc.common.core.element.FrozenControl;
import com.dsp2.genshinerc.common.core.reaction.Reaction;
import com.dsp2.genshinerc.common.core.reaction.ReactionDamage;
import com.dsp2.genshinerc.common.core.reaction.ReactionVFX;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.entity.living.LivingAttackEvent;
import net.minecraftforge.event.entity.living.LivingDamageEvent;
import net.minecraftforge.event.entity.living.ShieldBlockEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import yesman.epicfight.api.forgeevent.EntityStunEvent;
import yesman.epicfight.world.damagesource.EpicFightDamageSource;
import yesman.epicfight.world.damagesource.EpicFightDamageTypeTags;
import yesman.epicfight.world.damagesource.StunType;
import yesman.epicfight.world.entity.eventlistener.TakeDamageEvent;
import yesman.epicfight.world.effect.EpicFightMobEffects;

import java.util.ArrayDeque;
import java.util.Collections;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;

@Mod.EventBusSubscriber(modid = "genshinerc")
public final class ZhenMieCombatEvents {
    private record GuardRoll(long tick, boolean allowed) {}
    private record GuardScope(LivingEntity defender, DamageSource source) {}

    private static final Map<DamageSource, Map<LivingEntity, GuardRoll>> GUARD_ROLLS = new WeakHashMap<>();
    private static final Map<DamageSource, Map<LivingEntity, Long>> SHIELD_BLOCKS = new WeakHashMap<>();
    private static final Set<TakeDamageEvent.Attack> BROKEN_GUARDS =
            Collections.newSetFromMap(new WeakHashMap<>());
    private static final Set<TakeDamageEvent.Attack> SETTLED_GUARDS =
            Collections.newSetFromMap(new WeakHashMap<>());
    private static final ThreadLocal<ArrayDeque<GuardScope>> GUARD_SCOPES = new ThreadLocal<>();

    private ZhenMieCombatEvents() {}

    private static LivingEntity attacker(DamageSource source) {
        return source.getEntity() instanceof LivingEntity entity ? entity : null;
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onAttack(LivingAttackEvent event) {
        LivingEntity victim = event.getEntity();
        if (victim.level().isClientSide()) return;
        DamageSource source = event.getSource();
        if (source.getEntity() instanceof LivingEntity attacker && attacker != victim
                && source.getDirectEntity() == attacker && ZhenMieManager.staggered(attacker)
                && ReactionDamage.reactionOf(source) == null) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onNativeStun(EntityStunEvent event) {
        var patch = event.getStunnedEntityPatch();
        var victim = patch.getOriginal();
        if (victim == null || victim.level().isClientSide()) return;
        DamageSource source = event.getDamageSource();
        if (ZhenMieManager.staggered(victim)) {
            event.setCanceled(true);
            if (source instanceof EpicFightDamageSource epic && !source.is(EpicFightDamageTypeTags.NO_STUN)
                    && ReactionDamage.reactionOf(source) == null) {
                deliverControlledHitImpulse(victim, epic, event.getStunType(), patch.getWeight(),
                        patch.getStunShield(), patch.getStunReduction());
            }
            return;
        }

        if (ZhenMieHitMotion.controlled(victim) && FrozenControl.active(victim)) {
            event.setCanceled(true);
            return;
        }
        if ((ShieldManager.protectsFromImpact(victim) && event.getStunType() != StunType.KNOCKDOWN)
                || (source != null && ZhenMieAttackAPI.registered(source) != null)) {
            event.setCanceled(true);
        }
    }

    private static void deliverControlledHitImpulse(LivingEntity victim, EpicFightDamageSource source,
                                                    StunType type, float weight, float shield, float stunReduction) {
        if (!ZhenMieHitMotion.canPush(victim) || ZhenMieHitMotion.wasShielded(victim, source)) return;
        Vec3 origin = source.getInitialPosition();
        if (origin == null && source.getEntity() != null) origin = source.getEntity().position();
        if (origin == null) return;
        double impact = ZhenMieRules.positive(source.calculateImpact());
        if (impact <= 0.0) return;

        boolean stunImmune = victim.hasEffect(EpicFightMobEffects.STUN_IMMUNITY.get());
        double amount;
        switch (type) {
            case SHORT -> {
                if (stunImmune || shield > impact) return;
                double seconds = (0.25 + 0.10 * impact) * (1.0 - Mth.clamp(stunReduction, 0f, 1f));
                if (seconds < 0.075) return;
                amount = seconds >= 0.83 ? Math.min(2.0, impact * 0.05) : seconds;
            }
            case LONG, KNOCKDOWN -> amount = Math.min(5.0, impact * 0.05);
            default -> { return; }
        }

        double strength = Mth.clamp(amount * 40.0 / Math.max(1.0, ZhenMieRules.positive(weight)), 0.0, 1.7);
        Vec3 away = victim.position().subtract(origin);
        if (away.horizontalDistanceSqr() < 1.0e-6) away = victim.getLookAngle().scale(-1.0);
        if (away.horizontalDistanceSqr() < 1.0e-6) away = new Vec3(1.0, 0.0, 0.0);

        boolean launch = type == StunType.KNOCKDOWN && !stunImmune && ZhenMieHitMotion.canLift(victim);
        if (launch) {
            ZhenMieHitMotion.queueHit(victim, away, (float) Mth.clamp(0.23 + strength * 0.25, 0.23, 0.66),
                    (float) Math.min(0.65, 0.14 + strength * 0.48), true);
        } else if (strength > 0.0) {
            ZhenMieHitMotion.queueHit(victim, away, 0.12f, (float) strength, false);
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onDamage(LivingDamageEvent event) {
        LivingEntity victim = event.getEntity();
        float damage = event.getAmount();
        if (victim.level().isClientSide() || !Float.isFinite(damage) || damage <= 0f) return;

        DamageSource source = event.getSource();
        if (com.dsp2.genshinerc.common.core.damage.EnvironmentDamageHandler.bypassesProtection(source)) return;
        LivingEntity attacker = attacker(source);
        Reaction reaction = ReactionDamage.reactionOf(source);
        if (reaction == Reaction.OVERLOAD && damage < victim.getHealth()) {
            ZhenMieOverloadMotion.recordDamage(victim, source, damage);
        }
        if (reaction != null && reaction != Reaction.SUPERCONDUCT) return;
        if (source.getEntity() == null && reaction == null) return;
        if (attacker == victim || damage >= victim.getHealth() || inGuardScope(victim, source)
                || consumeShieldBlock(victim, source)) return;

        var profile = ZhenMieAttackAPI.resolve(source);
        boolean rollStagger = reaction == null && !source.is(EpicFightDamageTypeTags.NO_STUN)
                && (!(source instanceof EpicFightDamageSource epicSource) || epicSource.getStunType() == StunType.NONE
                || ZhenMieAttackAPI.registered(source) != null);
        ZhenMieManager.applyDefense(victim, attacker, profile, DefenseOutcome.HIT, damage, rollStagger);
    }


    public static void onElementShielded(LivingEntity defender, DamageSource source, float incoming, float blocked) {
        if (blocked <= 0f || !Float.isFinite(incoming) || defender.level().isClientSide()
                || inGuardScope(defender, source)) return;
        LivingEntity attacker = attacker(source);
        Reaction reaction = ReactionDamage.reactionOf(source);
        if (attacker == defender || (attacker == null && reaction == null)
                || (reaction != null && reaction != Reaction.SUPERCONDUCT)) return;
        var targets = SHIELD_BLOCKS.computeIfAbsent(source, ignored -> new WeakHashMap<>());
        long now = defender.level().getGameTime();
        Long previous = targets.put(defender, now);
        if (previous != null && previous == now) return;

        var profile = ZhenMieAttackAPI.resolve(source).edit().buildup(0f, ZhenMieAttackAPI.resolve(source).mieMultiplier())
                .flatBuildup(0f, ZhenMieAttackAPI.resolve(source).flatMie())
                .stagger(0f, 0f, 0f).launch(0f).build();
        float force = blocked * 0.84f + Math.max(0f, incoming - blocked);
        ZhenMieManager.applyDefense(defender, attacker, profile, DefenseOutcome.HIT, force, false);
    }
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onShieldAttempt(ShieldBlockEvent event) {
        LivingEntity defender = event.getEntity();
        if (!defender.level().isClientSide() && !allowsGuard(defender, event.getDamageSource())) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onShieldBlock(ShieldBlockEvent event) {
        LivingEntity defender = event.getEntity();
        DamageSource source = event.getDamageSource();
        if (defender.level().isClientSide() || event.getBlockedDamage() <= 0f || source.getEntity() == null
                || ReactionDamage.reactionOf(source) != null || inGuardScope(defender, source)) return;
        SHIELD_BLOCKS.computeIfAbsent(source, key -> new WeakHashMap<>())
                .put(defender, defender.level().getGameTime());
        LivingEntity attacker = attacker(source);
        ZhenMieManager.applyDefense(defender, attacker, ZhenMieAttackAPI.resolve(source),
                DefenseOutcome.BLOCK, event.getBlockedDamage(), false);
    }

    public static boolean allowsGuard(LivingEntity defender, DamageSource source) {
        if (FrozenControl.locked(defender)) return false;
        if (defender.level().isClientSide()) return true;
        if (source.is(EpicFightDamageTypeTags.UNBLOCKALBE)) return false;

        var registered = ZhenMieAttackAPI.registered(source);
        if (registered == null) return true;
        if (!registered.blockable() || registered.blockChance() <= 0f) return false;
        if (registered.blockChance() >= 1f) return true;

        long now = defender.level().getGameTime();
        var targets = GUARD_ROLLS.computeIfAbsent(source, key -> new WeakHashMap<>());
        GuardRoll saved = targets.get(defender);
        if (saved != null && saved.tick() == now) return saved.allowed();

        double resolve = ZhenMieRules.soft(ZhenMieAttributeAPI.resolve(defender), 22.0);
        double penetration = ZhenMieAttributeAPI.penetrationMultiplier(attacker(source));
        double probability = Mth.clamp(registered.blockChance()
                        * (1.0 + 0.30 * resolve - 0.42 * penetration - 0.10 * (registered.severity() - 1.0)),
                0.0, 1.0);
        boolean allowed = defender.getRandom().nextFloat() < probability;
        targets.put(defender, new GuardRoll(now, allowed));
        return allowed;
    }

    public static void markGuardBreak(TakeDamageEvent.Attack event) {
        BROKEN_GUARDS.add(event);
    }

    public static void onGuard(LivingEntity defender, TakeDamageEvent.Attack event) {
        DamageSource source = event.getDamageSource();
        if (defender.level().isClientSide() || ReactionDamage.reactionOf(source) != null
                || !SETTLED_GUARDS.add(event)) return;

        boolean broken = BROKEN_GUARDS.remove(event);
        DefenseOutcome outcome = broken ? DefenseOutcome.HIT
                : event.isParried() ? DefenseOutcome.PARRY : DefenseOutcome.BLOCK;
        var profile = ZhenMieAttackAPI.resolve(source);
        LivingEntity attacker = attacker(source);
        if (!broken) ReactionVFX.guard(defender, attacker, outcome == DefenseOutcome.PARRY);
        ZhenMieManager.applyDefense(defender, attacker, profile, outcome, event.getDamage(), false);
    }

    public static void withGuardScope(LivingEntity defender, DamageSource source, Runnable operation) {
        var scopes = GUARD_SCOPES.get();
        if (scopes == null) {
            scopes = new ArrayDeque<>();
            GUARD_SCOPES.set(scopes);
        }
        scopes.push(new GuardScope(defender, source));
        try {
            operation.run();
        } finally {
            scopes.pop();
            if (scopes.isEmpty()) GUARD_SCOPES.remove();
        }
    }

    private static boolean inGuardScope(LivingEntity defender, DamageSource source) {
        var scopes = GUARD_SCOPES.get();
        if (scopes == null) return false;
        for (GuardScope scope : scopes) {
            DamageSource original = scope.source();
            if (scope.defender() == defender && (original == source
                    || (source.is(EpicFightDamageTypeTags.UNBLOCKALBE)
                    && source.is(EpicFightDamageTypeTags.NO_STUN)
                    && source.getEntity() == original.getEntity()
                    && source.getDirectEntity() == original.getDirectEntity()))) return true;
        }
        return false;
    }

    private static boolean consumeShieldBlock(LivingEntity defender, DamageSource source) {
        var targets = SHIELD_BLOCKS.get(source);
        if (targets == null) return false;
        Long tick = targets.remove(defender);
        if (targets.isEmpty()) SHIELD_BLOCKS.remove(source);
        return tick != null && tick == defender.level().getGameTime();
    }

    public static void reset() {
        GUARD_ROLLS.clear();
        SHIELD_BLOCKS.clear();
        BROKEN_GUARDS.clear();
        SETTLED_GUARDS.clear();
        ZhenMieOverloadMotion.clear();
        GUARD_SCOPES.remove();
    }
}