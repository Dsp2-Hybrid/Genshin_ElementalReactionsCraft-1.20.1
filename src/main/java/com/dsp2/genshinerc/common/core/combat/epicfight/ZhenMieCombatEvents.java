package com.dsp2.genshinerc.common.core.combat.epicfight;

import com.dsp2.genshinerc.common.core.combat.shield.ShieldManager;
import com.dsp2.genshinerc.common.core.combat.zhenmie.DefenseOutcome;
import com.dsp2.genshinerc.common.core.combat.zhenmie.ZhenMieAttackAPI;
import com.dsp2.genshinerc.common.core.combat.zhenmie.ZhenMieAttributeAPI;
import com.dsp2.genshinerc.common.core.combat.zhenmie.ZhenMieGuardRecoil;
import com.dsp2.genshinerc.common.core.combat.zhenmie.ZhenMieGuardRecovery;
import com.dsp2.genshinerc.common.core.combat.zhenmie.ZhenMieHitMotion;
import com.dsp2.genshinerc.common.core.combat.zhenmie.ZhenMieManager;
import com.dsp2.genshinerc.common.core.combat.zhenmie.ZhenMieOverloadMotion;
import com.dsp2.genshinerc.common.core.combat.zhenmie.ZhenMieRules;
import com.dsp2.genshinerc.common.core.damage.EnvironmentDamageHandler;
import com.dsp2.genshinerc.common.core.element.FrozenControl;
import com.dsp2.genshinerc.common.core.reaction.Reaction;
import com.dsp2.genshinerc.common.core.reaction.ReactionDamage;
import com.dsp2.genshinerc.common.core.reaction.ReactionVFX;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraftforge.event.entity.living.LivingAttackEvent;
import net.minecraftforge.event.entity.living.LivingDamageEvent;
import net.minecraftforge.event.entity.living.LivingEntityUseItemEvent;
import net.minecraftforge.event.entity.living.LivingEvent;
import net.minecraftforge.event.entity.living.ShieldBlockEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.jetbrains.annotations.Nullable;
import yesman.epicfight.api.forgeevent.EntityStunEvent;
import yesman.epicfight.api.utils.AttackResult;
import yesman.epicfight.world.damagesource.EpicFightDamageSource;
import yesman.epicfight.world.damagesource.EpicFightDamageTypeTags;
import yesman.epicfight.world.damagesource.StunType;
import yesman.epicfight.world.effect.EpicFightMobEffects;
import yesman.epicfight.world.entity.eventlistener.TakeDamageEvent;

import java.util.ArrayDeque;
import java.util.Collections;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;

@Mod.EventBusSubscriber(modid = "genshinerc")
public final class ZhenMieCombatEvents {
    private record GuardRoll(long tick, boolean allowed) {}
    private record GuardScope(LivingEntity defender, DamageSource source, ZhenMieAttackAPI.Profile profile) {}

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
                && source.getDirectEntity() == attacker
                && (ZhenMieManager.staggered(attacker) || ZhenMieGuardRecovery.active(attacker))
                && ReactionDamage.reactionOf(source) == null) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onUseItem(LivingEntityUseItemEvent.Start event) {
        if (ZhenMieGuardRecovery.active(event.getEntity())) event.setCanceled(true);
    }

    @SubscribeEvent
    public static void onLivingTick(LivingEvent.LivingTickEvent event) {
        ZhenMieGuardRecovery.tick(event.getEntity());
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onNativeStun(EntityStunEvent event) {
        var patch = event.getStunnedEntityPatch();
        var victim = patch.getOriginal();
        if (victim == null || victim.level().isClientSide()) return;
        DamageSource source = event.getDamageSource();
        if (ZhenMieManager.staggered(victim)) return;

        if ((ShieldManager.protectsFromImpact(victim) && event.getStunType() != StunType.KNOCKDOWN)
                || (source != null && ZhenMieAttackAPI.registered(source) != null)) {
            event.setCanceled(true);
            return;
        }

        if (ZhenMieGuardRecovery.active(victim)) {
            event.setCanceled(true);
            preserveNativeKnockback(event, source);
        }
    }

    private static void preserveNativeKnockback(EntityStunEvent event, @Nullable DamageSource source) {
        if (!(source instanceof EpicFightDamageSource epicSource)) return;
        var position = epicSource.getInitialPosition();
        if (position == null) return;

        var patch = event.getStunnedEntityPatch();
        var victim = patch.getOriginal();
        float impact = epicSource.calculateImpact();
        if (!Float.isFinite(impact) || impact < 0f) return;

        float knockback = switch (event.getStunType()) {
            case LONG, KNOCKDOWN -> Math.min(impact * 0.05f, 5f);
            case SHORT -> {
                float stunTime = (0.25f + impact * 0.1f) * (1f - patch.getStunReduction());
                if (victim.hasEffect(EpicFightMobEffects.STUN_IMMUNITY.get())
                        || patch.getStunShield() > impact || stunTime < 0.075f) {
                    yield 0f;
                }
                yield Math.min(stunTime >= 0.83f ? impact * 0.05f : stunTime, 2f);
            }
            default -> 0f;
        };

        if (knockback > 0f) {
            patch.knockBackEntity(position, knockback * (40f / Math.max(1f, patch.getWeight())));
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onDamage(LivingDamageEvent event) {
        LivingEntity victim = event.getEntity();
        float damage = event.getAmount();
        if (victim.level().isClientSide() || !Float.isFinite(damage) || damage <= 0f) return;

        DamageSource source = event.getSource();
        if (EnvironmentDamageHandler.bypassesProtection(source)) return;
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

        var attack = ZhenMieAttackAPI.resolve(source);
        var profile = attack.edit().buildup(0f, attack.mieMultiplier())
                .flatBuildup(0f, attack.flatMie())
                .stagger(0f, 0f, 0f).launch(0f).build();
        float force = blocked * 0.84f + Math.max(0f, incoming - blocked);
        ZhenMieManager.applyDefense(defender, attacker, profile, DefenseOutcome.HIT, force, false,
                ZhenMieHitMotion.wasShielded(defender, source));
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
        float blocked = event.getBlockedDamage();
        if (defender.level().isClientSide() || !Float.isFinite(blocked) || blocked <= 0f
                || source.getEntity() == null || ReactionDamage.reactionOf(source) != null
                || inGuardScope(defender, source)) return;

        SHIELD_BLOCKS.computeIfAbsent(source, key -> new WeakHashMap<>())
                .put(defender, defender.level().getGameTime());
        settleGuard(defender, attacker(source), ZhenMieAttackAPI.resolve(source),
                DefenseOutcome.BLOCK, blocked, false, true);
    }

    public static boolean allowsGuard(LivingEntity defender, DamageSource source) {
        if (FrozenControl.locked(defender) || ZhenMieGuardRecovery.active(defender)) return false;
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

    public static boolean shouldCountGuardHurtTime(LivingEntity defender, TakeDamageEvent.Attack event) {
        DamageSource source = event.getDamageSource();
        return event.isParried() || BROKEN_GUARDS.contains(event) || ReactionDamage.reactionOf(source) != null
                || !ZhenMieGuardRecovery.eligible(defender, attacker(source), event.getDamage());
    }

    public static void onGuard(LivingEntity defender, TakeDamageEvent.Attack event) {
        DamageSource source = event.getDamageSource();
        if (defender.level().isClientSide() || ReactionDamage.reactionOf(source) != null
                || !SETTLED_GUARDS.add(event)) return;

        boolean broken = BROKEN_GUARDS.remove(event);
        GuardScope scope = findGuardScope(defender, source);
        var result = event.getResult();
        boolean reducedGuard = result == AttackResult.ResultType.SUCCESS && scope != null;
        if (!broken && result != AttackResult.ResultType.BLOCKED && !reducedGuard) return;

        var profile = scope == null ? ZhenMieAttackAPI.resolve(source) : scope.profile();
        LivingEntity attacker = attacker(source);
        float damage = event.getDamage();
        if (!Float.isFinite(damage) || damage <= 0f) return;

        if (broken) {
            ZhenMieManager.applyGuardBreak(defender, attacker, profile, damage);
            return;
        }

        boolean parry = event.isParried() && !reducedGuard;
        ReactionVFX.guard(defender, attacker, parry);
        settleGuard(defender, attacker, profile, parry ? DefenseOutcome.PARRY : DefenseOutcome.BLOCK,
                damage, reducedGuard, false);
    }

    private static void settleGuard(LivingEntity defender, @Nullable LivingEntity attacker,
                                    ZhenMieAttackAPI.Profile profile, DefenseOutcome outcome,
                                    float damage, boolean reducedGuard, boolean fromShieldEvent) {
        boolean ordinaryGuard = outcome == DefenseOutcome.BLOCK && attacker != null
                && ZhenMieGuardRecovery.eligible(defender, attacker, damage);

        if (ordinaryGuard) {
            ZhenMieManager.applyOrdinaryGuard(defender, attacker, profile, damage);
        } else {
            ZhenMieManager.applyDefense(defender, attacker, profile, outcome, damage, false);
        }

        ZhenMieGuardRecoil.apply(defender, attacker, profile, outcome, damage, reducedGuard);

        if (ordinaryGuard) {
            ZhenMieGuardRecovery.begin(defender, profile.intensity(), fromShieldEvent);
        }
    }

    public static void withGuardScope(LivingEntity defender, DamageSource source, Runnable operation) {
        var profile = ZhenMieAttackAPI.resolve(source);
        var scopes = GUARD_SCOPES.get();
        if (scopes == null) {
            scopes = new ArrayDeque<>();
            GUARD_SCOPES.set(scopes);
        }
        scopes.push(new GuardScope(defender, source, profile));
        try {
            operation.run();
        } finally {
            scopes.pop();
            if (scopes.isEmpty()) GUARD_SCOPES.remove();
        }
    }

    private static boolean inGuardScope(LivingEntity defender, DamageSource source) {
        return findGuardScope(defender, source) != null;
    }

    @Nullable
    private static GuardScope findGuardScope(LivingEntity defender, DamageSource source) {
        var scopes = GUARD_SCOPES.get();
        if (scopes == null) return null;
        for (GuardScope scope : scopes) {
            if (scope.defender() != defender) continue;
            DamageSource original = scope.source();
            if (original == source || (source.is(EpicFightDamageTypeTags.UNBLOCKALBE)
                    && source.is(EpicFightDamageTypeTags.NO_STUN)
                    && source.getEntity() == original.getEntity()
                    && source.getDirectEntity() == original.getDirectEntity())) return scope;
        }
        return null;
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
        ZhenMieGuardRecovery.clear();
        GUARD_SCOPES.remove();
    }
}
