package com.dsp2.genshinerc.common.core.combat.epicfight;

import com.dsp2.genshinerc.common.core.damage.DamageKind;
import com.dsp2.genshinerc.common.core.damage.DamageMapper;
import com.dsp2.genshinerc.common.core.element.AttachCooldown;
import com.dsp2.genshinerc.common.core.element.ElementAttachment;
import com.dsp2.genshinerc.common.core.element.ElementAuraManager;
import com.dsp2.genshinerc.common.core.element.ElementType;
import com.dsp2.genshinerc.common.core.element.apply.probe.ElementImbue;
import com.dsp2.genshinerc.common.core.reaction.ReactionText;
import com.dsp2.genshinerc.common.core.combat.zhenmie.ZhenMieAttackAPI;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraftforge.event.entity.living.LivingAttackEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import yesman.epicfight.world.capabilities.EpicFightCapabilities;
import yesman.epicfight.world.capabilities.entitypatch.LivingEntityPatch;
import java.lang.ref.WeakReference;
import com.dsp2.genshinerc.common.core.reaction.ElementReactions;
import com.dsp2.genshinerc.common.core.reaction.ReactionResult;
import com.dsp2.genshinerc.mixin.core.damage.DamageSourceTypeAccessor;
import com.dsp2.genshinerc.server.render.damageindicator.DamageServerEventHandler;
import net.minecraft.core.registries.Registries;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.AxeItem;
import org.jetbrains.annotations.Nullable;
import yesman.epicfight.api.animation.types.AttackAnimation;
import yesman.epicfight.world.damagesource.EpicFightDamageSource;
import yesman.epicfight.world.damagesource.StunType;

import java.util.Map;
import java.util.WeakHashMap;

@Mod.EventBusSubscriber(modid = "genshinerc")
public final class EfElementalHit {
    public enum AttachMode { STANDARD, REFRESH, SKIP }

    public record PhaseRule(String slot, AttachCooldown cooldown, AttachMode mode,
                            @Nullable ElementType element, float units) {
        public PhaseRule {
            if (slot == null || slot.isBlank() || cooldown == null || mode == null
                    || !Float.isFinite(units) || units < 0f
                    || (element != null && (!ElementAttachment.isTrigger(element) || units <= 0f))) {
                throw new IllegalArgumentException("Invalid Epic Fight attachment phase");
            }
        }
    }

    private static final class Cast {
        final AttackAnimation animation;
        final Map<LivingEntity, java.util.BitSet> refreshed = new WeakHashMap<>();
        final Map<Float, ReactionText.Scope> phaseText = new java.util.HashMap<>();
        float elapsed = -1f;
        long touched = Long.MIN_VALUE;

        Cast(AttackAnimation animation) {
            this.animation = animation;
        }

        ReactionText.Scope text(float phase) {
            return phaseText.computeIfAbsent(phase, ignored -> new ReactionText.Scope());
        }

        boolean firstRefresh(LivingEntity target, int phase) {
            var phases = refreshed.computeIfAbsent(target, ignored -> new java.util.BitSet());
            if (phases.get(phase)) return false;
            phases.set(phase);
            return true;
        }
    }

    private record HitContext(WeakReference<LivingEntity> attacker, ElementImbue.State imbue,
                              @Nullable PhaseRule rule, @Nullable Cast cast, int phase, ReactionText.Scope text) {}
    private static final Map<DamageSource, HitContext> IMBUED = new WeakHashMap<>();
    private static final Map<LivingEntity, Cast> CASTS = new WeakHashMap<>();
    private static final Map<AttackAnimation, Map<Integer, PhaseRule>> PROFILES = new java.util.IdentityHashMap<>();

    public static synchronized void registerPhase(AttackAnimation animation, int phase, PhaseRule rule) {
        java.util.Objects.requireNonNull(animation);
        java.util.Objects.requireNonNull(rule);
        if (phase < 0 || phase >= animation.phases.length) throw new IllegalArgumentException("Invalid phase index");
        PROFILES.computeIfAbsent(animation, ignored -> new java.util.HashMap<>()).put(phase, rule);
    }

    @Nullable
    private static synchronized PhaseRule phaseRule(AttackAnimation animation, int phase) {
        var phases = PROFILES.get(animation);
        return phases == null ? null : phases.get(phase);
    }

    public static void beginCast(Entity entity, AttackAnimation animation) {
        if (entity instanceof LivingEntity attacker && !attacker.level().isClientSide()) {
            Cast cast = new Cast(animation);
            cast.touched = attacker.level().getGameTime();
            CASTS.put(attacker, cast);
        }
    }

    private static Cast cast(LivingEntity attacker, AttackAnimation animation) {
        Cast cast = CASTS.get(attacker);
        if (cast == null || cast.animation != animation) {
            cast = new Cast(animation);
            CASTS.put(attacker, cast);
        }
        return cast;
    }

    public static ReactionText.Scope sweepText(LivingEntity attacker, AttackAnimation animation, float phase, float elapsed) {
        Cast cast = cast(attacker, animation);
        long now = attacker.level().getGameTime();
        if (cast.touched > now || (cast.touched != Long.MIN_VALUE && now - cast.touched > 24L)
                || elapsed + 0.001f < cast.elapsed) {
            beginCast(attacker, animation);
            cast = CASTS.get(attacker);
        }
        cast.touched = now;
        cast.elapsed = elapsed;
        return cast.text(phase);
    }

    private EfElementalHit() {}

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void prepareAttack(LivingAttackEvent event) {
        if (!event.getEntity().level().isClientSide() && event.getAmount() > 0f) prepare(event.getSource());
    }

    public static void prepare(DamageSource source) {
        if (source == null || converted(source) || !(source.getEntity() instanceof LivingEntity attacker)
                || (source.getDirectEntity() != null && source.getDirectEntity() != attacker)
                || attacker.level().isClientSide() || source.is(DamageTypeTags.IS_PROJECTILE)
                || source.is(DamageTypeTags.IS_EXPLOSION)
                || com.dsp2.genshinerc.common.core.reaction.ReactionDamage.isDealing()) return;

        boolean epicSource = source instanceof EpicFightDamageSource;
        if (!epicSource && !source.is(DamageTypes.PLAYER_ATTACK) && !source.is(DamageTypes.MOB_ATTACK)) return;

        AttackAnimation animation = null;
        if (source instanceof EpicFightDamageSource epic && epic.getAnimation() != null
                && epic.getAnimation().get() instanceof AttackAnimation attack) {
            animation = attack;
        }
        AttackAnimation.Phase phase = null;
        var patch = EpicFightCapabilities.getEntityPatch(attacker, LivingEntityPatch.class);
        if (patch != null && patch.getAnimator() != null) {
            var player = patch.getAnimator().getPlayerFor(null);
            if (player != null && !player.isEmpty() && player.getAnimation() != null
                    && player.getAnimation().get() instanceof AttackAnimation active) {
                float elapsed = player.getElapsedTime();
                if (animation == null && (epicSource || active.getState(patch, elapsed).attacking()
                        || active.getState(patch, player.getPrevElapsedTime()).attacking())) {
                    animation = active;
                }
                if (animation == active) phase = animation.getPhaseByTime(elapsed);
            }
        }
        if (animation == null && !epicSource) return;
        if (animation != null && source instanceof EpicFightDamageSource epic) {
            ZhenMieAttackAPI.capture(attacker, epic, animation, phase);
        }
        bind(attacker, source, animation, phase);
    }

    public static void convert(Entity entity, EpicFightDamageSource source) {
        if (entity instanceof LivingEntity attacker && source != null) {
            prepare(source);
            if (!converted(source)) bind(attacker, source, null, null);
        }
    }

    public static void convert(Entity entity, EpicFightDamageSource source,
                               @Nullable AttackAnimation animation, @Nullable AttackAnimation.Phase phase) {
        if (entity instanceof LivingEntity attacker && source != null) bind(attacker, source, animation, phase);
    }

    private static void bind(LivingEntity attacker, DamageSource source,
                             @Nullable AttackAnimation animation, @Nullable AttackAnimation.Phase phase) {
        if (attacker.level().isClientSide() || converted(source)
                || (source.getEntity() != null && source.getEntity() != attacker)
                || (source.getDirectEntity() != null && source.getDirectEntity() != attacker)
                || source.is(DamageTypeTags.IS_PROJECTILE) || source.is(DamageTypeTags.IS_EXPLOSION)
                || DamageMapper.classify(source) != DamageKind.PHYSICAL) return;
        int phaseIndex = -1;
        if (animation != null && phase != null) {
            for (int i = 0; i < animation.phases.length; i++) {
                if (animation.phases[i] == phase) {
                    phaseIndex = i;
                    break;
                }
            }
        }

        PhaseRule rule = phaseIndex < 0 ? null : phaseRule(animation, phaseIndex);
        ElementImbue.State imbue = ElementImbue.get(attacker);
        if (rule != null && rule.element() != null) {
            imbue = new ElementImbue.State(rule.element(), rule.units());
        } else if (rule != null && rule.units() > 0f && imbue != null) {
            imbue = new ElementImbue.State(imbue.element(), rule.units());
        }
        if (imbue == null || imbue.element() == null || !ElementAttachment.isTrigger(imbue.element())
                || !Float.isFinite(imbue.units()) || imbue.units() <= 0f) return;

        if (source instanceof EpicFightDamageSource epic) {
            var holder = attacker.level().registryAccess().registryOrThrow(Registries.DAMAGE_TYPE)
                    .getHolderOrThrow(DamageKind.fromElement(imbue.element()).typeKey());
            source.typeHolder().tags().forEach(epic::addRuntimeTag);
            ((DamageSourceTypeAccessor) (Object) source).genshinerc$setType(holder);
        }

        Cast cast = animation == null ? null : cast(attacker, animation);
        if (cast != null) cast.touched = attacker.level().getGameTime();
        float phaseStart = phase == null
                ? animation != null && animation.phases.length == 1 ? animation.phases[0].start : Float.NEGATIVE_INFINITY
                : phase.start;
        ReactionText.Scope scope = cast == null ? new ReactionText.Scope() : cast.text(phaseStart);
        IMBUED.put(source, new HitContext(new WeakReference<>(attacker), imbue, rule,
                rule != null && rule.mode() == AttachMode.REFRESH && phaseIndex >= 0 ? cast : null, phaseIndex, scope));
    }

    public static boolean converted(DamageSource source) {
        return IMBUED.containsKey(source);
    }

    @Nullable
    public static DamageKind convertedKind(DamageSource source) {
        HitContext context = IMBUED.get(source);
        return context == null ? null : DamageKind.fromElement(context.imbue().element());
    }

    public static double apply(LivingEntity target, DamageSource source, DamageKind kind, double damage) {
        if (!(damage > 0.0) || source.is(DamageTypeTags.IS_PROJECTILE) || source.is(DamageTypeTags.IS_EXPLOSION)) return damage;
        HitContext context = IMBUED.get(source);
        LivingEntity attacker = context != null ? context.attacker().get()
                : source.getEntity() instanceof LivingEntity living && source.getDirectEntity() == living ? living : null;
        if (attacker == null || attacker == target) return damage;
        if (context != null) {
            return ReactionText.within(context.text(), () -> settle(target, attacker, source, kind, damage, context));
        }
        return settle(target, attacker, source, kind, damage, null);
    }

    private static double settle(LivingEntity target, LivingEntity attacker, DamageSource source,
                                 DamageKind kind, double damage, @Nullable HitContext context) {
        ElementImbue.State imbue = context == null ? null : context.imbue();
        if (source instanceof EpicFightDamageSource ef && ef.getAnimation() != null && ef.getAnimation().get() instanceof AttackAnimation) {
            boolean geo = imbue != null && imbue.element() == ElementType.GEO;
            if (geo || ef.getStunType() == StunType.KNOCKDOWN
                    || ef.calculateImpact() >= 2.0f || ef.getUsedItem().getItem() instanceof AxeItem) {
                ElementReactions.blunt(target, attacker);
            }
        } else if (kind == DamageKind.PHYSICAL && attacker.getMainHandItem().getItem() instanceof AxeItem) {
            ElementReactions.blunt(target, attacker);
        }

        if (imbue == null) return damage;
        var bonus = kind.damageBonusObject();
        var modifier = bonus == null ? null : attacker.getAttribute(bonus.get());
        double damageBonus = modifier == null ? 0.0 : modifier.getValue();
        PhaseRule rule = context.rule();
        String slot = rule == null ? "epicfight:imbue:" + imbue.element().name() : "epicfight:skill:" + rule.slot();
        AttachCooldown cooldown = rule == null ? AttachCooldown.EVERY_HIT : rule.cooldown();
        if (context.cast() != null && context.cast().firstRefresh(target, context.phase())) {
            ElementAttachment.refreshWindow(target, attacker, slot);
        }

        ReactionResult result = rule != null && rule.mode() == AttachMode.SKIP
                ? ReactionResult.none()
                : ElementAttachment.attach(target, attacker, imbue.element(), imbue.units(), slot, cooldown, true);
        DamageServerEventHandler.tag(target, result.indicatorKey(kind.indicatorKey()));
        DamageServerEventHandler.tagPalette(target, result.damagePalette(kind));
        return (damage + result.catalyzeFlat()) * Math.max(0.0, 1.0 + damageBonus) * result.amplify();
    }
}
