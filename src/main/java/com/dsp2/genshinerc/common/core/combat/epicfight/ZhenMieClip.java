package com.dsp2.genshinerc.common.core.combat.epicfight;

import com.dsp2.genshinerc.common.core.combat.zhenmie.ZhenMieManager;
import com.mojang.datafixers.util.Pair;
import net.minecraft.world.entity.LivingEntity;
import yesman.epicfight.api.animation.property.AnimationProperty.StaticAnimationProperty;
import yesman.epicfight.api.animation.types.DynamicAnimation;
import yesman.epicfight.api.animation.types.KnockdownAnimation;
import yesman.epicfight.api.animation.types.StaticAnimation;
import yesman.epicfight.api.asset.AssetAccessor;
import yesman.epicfight.gameasset.Animations;
import yesman.epicfight.main.EpicFightSharedConstants;
import yesman.epicfight.world.capabilities.EpicFightCapabilities;
import yesman.epicfight.world.capabilities.entitypatch.LivingEntityPatch;
import yesman.epicfight.world.damagesource.StunType;

import java.util.Collections;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.function.ToIntFunction;

public final class ZhenMieClip {
    private static final Set<DynamicAnimation> INSTALLED = Collections.newSetFromMap(new WeakHashMap<>());
    private static final float BIPED_HOLD_TIME = 1.1667F;
    private static final float TIME_EPSILON = 0.00001F;
    private static volatile ToIntFunction<LivingEntity> clientClock = entity -> 0;

    private ZhenMieClip() {}

    public static void setClientClock(ToIntFunction<LivingEntity> clock) {
        clientClock = clock;
    }

    public static int minimumParalysisTicks(LivingEntity entity) {
        var motion = EfCombatBridge.paralysisMotion(entity, StunType.KNOCKDOWN);
        if (motion == null) return 1;
        LivingEntityPatch<?> patch = EpicFightCapabilities.getEntityPatch(entity, LivingEntityPatch.class);
        if (patch == null) return 1;

        StaticAnimation clip = motion.get();
        float length = clip.getTotalTime();
        float transition = Math.max(0f, clip.getTransitionTime());
        if (!Float.isFinite(length) || !Float.isFinite(transition) || length <= 0f) return 1;

        float entryStep = naturalStep(clip, patch, 0f);
        if (!(clip instanceof KnockdownAnimation knockdown) || length <= 0.30f) {
            return ticksToComplete(length + transition, entryStep) + 2;
        }
        float hold = holdTime(knockdown, length);
        float recoveryStep = naturalStep(clip, patch, hold);
        return ticksToComplete(hold + transition, entryStep)
                + ticksToComplete(length - hold, recoveryStep) + 2;
    }

    public static synchronized void install(DynamicAnimation raw) {
        if (!(raw instanceof KnockdownAnimation clip) || !INSTALLED.add(raw)) return;

        var previous = clip.getProperty(StaticAnimationProperty.ELAPSED_TIME_MODIFIER).orElse(null);
        clip.addProperty(StaticAnimationProperty.ELAPSED_TIME_MODIFIER, (self, patch, speed, prev, elapsed) -> {
            Pair<Float, Float> natural = previous == null
                    ? Pair.of(prev, elapsed)
                    : previous.modify(self, patch, speed, prev, elapsed);
            if (self != clip) return natural;

            LivingEntity entity = patch.getOriginal();
            if (entity == null) return natural;
            int remaining = entity.level().isClientSide()
                    ? clientClock.applyAsInt(entity)
                    : ZhenMieManager.paralysisTicksRemaining(entity);
            if (remaining <= 0) return natural;

            float length = clip.getTotalTime();
            float from = natural.getFirst();
            float to = natural.getSecond();
            float step = EpicFightSharedConstants.A_TICK * speed;
            if (!Float.isFinite(length) || length <= 0.30f || !Float.isFinite(step)
                    || step <= TIME_EPSILON || !Float.isFinite(from) || !Float.isFinite(to) || to < from) {
                return natural;
            }

            float hold = holdTime(clip, length);
            if (from > hold + TIME_EPSILON) return natural;

            int recoveryTicks = ticksToComplete(length - hold, step);
            if (remaining >= recoveryTicks) {
                return Pair.of(Math.min(from, hold), Math.min(to, hold));
            }
            if (from >= hold - TIME_EPSILON) return natural;

            float missedRecovery = Math.max(0, recoveryTicks - remaining - 1) * step;
            float recoveryFrom = Math.min(hold + missedRecovery, Math.nextDown(length));
            return Pair.of(recoveryFrom, recoveryFrom + (to - from));
        });
    }

    private static float holdTime(KnockdownAnimation clip, float length) {
        AssetAccessor<?> currentAnimation = clip.getAccessor();
        AssetAccessor<?> bipedKnockdown = Animations.BIPED_KNOCKDOWN;
        if (bipedKnockdown != null && currentAnimation == bipedKnockdown
                && Math.abs(length - 2.3333f) < 0.08f) {
            return BIPED_HOLD_TIME;
        }
        return length * 0.495f;
    }

    private static float naturalStep(StaticAnimation clip, LivingEntityPatch<?> patch, float time) {
        float speed = clip.getPlaySpeed(patch, clip);
        var modifier = clip.getProperty(StaticAnimationProperty.PLAY_SPEED_MODIFIER).orElse(null);
        if (modifier != null) speed = modifier.modify(clip, patch, speed, time, time);
        float step = EpicFightSharedConstants.A_TICK * Math.abs(speed);
        return Float.isFinite(step) && step > TIME_EPSILON ? step : EpicFightSharedConstants.A_TICK;
    }

    private static int ticksToComplete(float duration, float step) {
        if (duration <= 0f) return 1;
        return 1 + (int) Math.min(Integer.MAX_VALUE / 8, Math.floor((double) duration / step));
    }
}
