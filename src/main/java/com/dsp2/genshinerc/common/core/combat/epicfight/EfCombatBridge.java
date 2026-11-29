package com.dsp2.genshinerc.common.core.combat.epicfight;

import com.dsp2.genshinerc.common.core.combat.shield.ShieldManager;
import com.dsp2.genshinerc.common.core.combat.zhenmie.AttackIntensity;
import com.dsp2.genshinerc.common.core.combat.zhenmie.ClashResult;
import com.dsp2.genshinerc.common.core.combat.zhenmie.ZhenMieAttackAPI;
import com.dsp2.genshinerc.common.core.combat.zhenmie.ZhenMieAttributeAPI;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import org.jetbrains.annotations.Nullable;
import yesman.epicfight.api.animation.types.AttackAnimation;
import yesman.epicfight.api.animation.types.HitAnimation;
import yesman.epicfight.api.animation.types.StaticAnimation;
import yesman.epicfight.api.asset.AssetAccessor;
import yesman.epicfight.world.capabilities.EpicFightCapabilities;
import yesman.epicfight.world.capabilities.entitypatch.LivingEntityPatch;
import yesman.epicfight.world.damagesource.StunType;

public final class EfCombatBridge {
    private EfCombatBridge() {}

    @Nullable
    private static LivingEntityPatch<?> patch(LivingEntity entity) {
        return entity == null ? null : EpicFightCapabilities.getEntityPatch(entity, LivingEntityPatch.class);
    }

    public static void applyStun(LivingEntity entity, ClashResult result) {
        if (result != null) applyStun(entity, result.stunType(), result.stunSeconds());
    }

    public static void applyStun(LivingEntity entity, StunType type, float seconds) {
        if (entity != null && !entity.level().isClientSide() && !ShieldManager.protectsFromImpact(entity)) {
            applyStunDirect(entity, type, seconds);
        }
    }

    public static void applyStunDirect(LivingEntity entity, StunType type, float seconds) {
        if (entity == null || entity.level().isClientSide() || type == null
                || !Float.isFinite(seconds) || seconds <= 0f) return;
        LivingEntityPatch<?> patch = patch(entity);
        if (patch != null) patch.applyStun(type, seconds);
    }

    @Nullable
    public static AssetAccessor<? extends StaticAnimation> playControlMotion(LivingEntity entity, StunType type,
                                                                            int remainingTicks) {
        if (entity == null || entity.level().isClientSide() || remainingTicks <= 0) return null;
        LivingEntityPatch<?> patch = patch(entity);
        if (patch == null || patch.getServerAnimator() == null) return null;

        AssetAccessor<? extends StaticAnimation> motion = patch.getHitAnimation(type);
        if (motion == null && type == StunType.KNOCKDOWN) motion = patch.getHitAnimation(StunType.LONG);
        if (motion == null) motion = patch.getHitAnimation(StunType.SHORT);
        if (motion == null) {
            stopAttackMotion(entity);
            return null;
        }

        float transition = motion.get() instanceof HitAnimation
                ? Math.max(0.05f, Math.min(0.5f, remainingTicks / 20f - 0.10f)) : 0f;
        patch.playAnimationSynchronized(motion, transition);
        return motion;
    }

    public static void stopControlMotion(LivingEntity entity,
                                         @Nullable AssetAccessor<? extends StaticAnimation> motion) {
        if (motion == null || entity == null || entity.level().isClientSide() || entity.isRemoved()) return;
        LivingEntityPatch<?> patch = patch(entity);
        if (patch != null && patch.getServerAnimator() != null
                && patch.getServerAnimator().animationPlayer.getRealAnimation() == motion) {
            patch.stopPlaying(motion);
            patch.updateEntityState();
        }
    }

    public static void stopAttackMotion(LivingEntity entity) {
        if (entity == null || entity.level().isClientSide()) return;
        LivingEntityPatch<?> patch = patch(entity);
        if (patch == null || patch.getServerAnimator() == null) return;

        var current = patch.getServerAnimator().animationPlayer.getRealAnimation();
        if (current != null && current.get() instanceof AttackAnimation attack) {
            patch.stopPlaying(attack.getAccessor());
        }
    }

    public static boolean hasCombatPatch(LivingEntity entity) {
        return patch(entity) != null;
    }

    public static AttackIntensity classify(DamageSource source) {
        return ZhenMieAttackAPI.resolve(source).intensity();
    }

    public static float durationScale(LivingEntity entity) {
        return (float) ZhenMieAttributeAPI.staggerDurationMultiplier(entity);
    }

    public static float knockupScale(LivingEntity entity) {
        return (float) ZhenMieAttributeAPI.knockupMultiplier(entity);
    }
}
