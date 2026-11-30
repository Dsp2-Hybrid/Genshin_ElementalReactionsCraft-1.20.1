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
    public static float modelYaw(LivingEntity entity) {
        var p = patch(entity);
        float yaw = p instanceof yesman.epicfight.world.capabilities.entitypatch.player.PlayerPatch player ? player.getYRot() : entity.yBodyRot;
        return Float.isFinite(yaw) ? net.minecraft.util.Mth.wrapDegrees(yaw) : 0f;
    }

    public static void lockPlayerModelYaw(LivingEntity entity, float yaw) {
        if (!(entity instanceof net.minecraft.world.entity.player.Player) || !Float.isFinite(yaw)) return;
        var p = patch(entity);
        if (p instanceof yesman.epicfight.world.capabilities.entitypatch.player.PlayerPatch player) {
            player.setModelYRot(yaw, false);
            player.setYRotO(yaw);
        }
        entity.yBodyRot = yaw;
        entity.yBodyRotO = yaw;
        entity.yHeadRot = yaw;
        entity.yHeadRotO = yaw;
    }

    public static AssetAccessor<? extends StaticAnimation> paralysisMotion(LivingEntity entity, StunType fallback) {
        var p = patch(entity);
        if (p == null) return null;
        var knock = p.getHitAnimation(StunType.KNOCKDOWN);
        if (knock != null && knock.get() instanceof yesman.epicfight.api.animation.types.KnockdownAnimation) return knock;
        if (entity instanceof net.minecraft.world.entity.player.Player) return yesman.epicfight.gameasset.Animations.BIPED_KNOCKDOWN;
        return p.getHitAnimation(fallback);
    }

    public static int paralysisMotionTicks(AssetAccessor<? extends StaticAnimation> motion) {
        if (motion == null || !(motion.get() instanceof yesman.epicfight.api.animation.types.KnockdownAnimation clip)) return 0;
        return (int)Math.ceil(20f * (clip.getTotalTime() + clip.getTransitionTime())) + 2;
    }

    public static AssetAccessor<? extends StaticAnimation> playParalysisMotion(LivingEntity entity, AssetAccessor<? extends StaticAnimation> motion, int remaining) {
        var p = patch(entity);
        if (p == null) return null;
        if (motion == null) return playControlMotion(entity, StunType.LONG, remaining);
        ZhenMieClip.install(motion.get());
        p.playAnimationSynchronized(motion, 0f);
        return motion;
    }

    public static void prepareClientParalysis(LivingEntity entity) {
        var p = patch(entity);
        if (p == null) return;
        var candidate = paralysisMotion(entity, StunType.LONG);
        if (candidate != null) ZhenMieClip.install(candidate.get());
        var player = p.getAnimator().getPlayerFor(null);
        if (player != null && !player.isEmpty()) ZhenMieClip.install(player.getRealAnimation().get());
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
