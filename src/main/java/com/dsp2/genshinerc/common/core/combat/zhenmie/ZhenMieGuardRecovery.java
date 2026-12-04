package com.dsp2.genshinerc.common.core.combat.zhenmie;

import com.dsp2.genshinerc.common.core.combat.epicfight.EfCombatBridge;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.jetbrains.annotations.Nullable;
import yesman.epicfight.api.animation.AnimationClip;
import yesman.epicfight.api.animation.AnimationManager;
import yesman.epicfight.api.animation.AnimationManager.AnimationAccessor;
import yesman.epicfight.api.animation.AnimationManager.AnimationRegistryEvent;
import yesman.epicfight.api.animation.Pose;
import yesman.epicfight.api.animation.types.EntityState;
import yesman.epicfight.api.animation.types.MainFrameAnimation;
import yesman.epicfight.gameasset.Armatures;
import yesman.epicfight.world.capabilities.EpicFightCapabilities;
import yesman.epicfight.world.capabilities.entitypatch.LivingEntityPatch;

import java.util.Map;
import java.util.WeakHashMap;

@Mod.EventBusSubscriber(modid = "genshinerc", bus = Mod.EventBusSubscriber.Bus.MOD)
public final class ZhenMieGuardRecovery {
    private static final int LIGHT_TICKS = 6;
    private static final int HEAVY_TICKS = 24;
    private static final Map<LivingEntity, Recovery> RECOVERIES = new WeakHashMap<>();
    private static AnimationAccessor<GuardHitAnimation> lightAnimation;
    private static AnimationAccessor<GuardHitAnimation> heavyAnimation;

    private record Recovery(long until, boolean stopItemOnTick,
                            @Nullable AnimationAccessor<GuardHitAnimation> animation) {}

    private ZhenMieGuardRecovery() {}

    @SubscribeEvent
    public static void registerAnimations(AnimationRegistryEvent event) {
        event.newBuilder("genshinerc_guard", builder -> {
            lightAnimation = builder.nextAccessor("biped/combat/guard_hit",
                    accessor -> new GuardHitAnimation(accessor, "epicfight:biped/combat/hit_short", LIGHT_TICKS));
            heavyAnimation = builder.nextAccessor("biped/combat/guard_knockdown",
                    accessor -> new GuardHitAnimation(accessor, "epicfight:biped/combat/knockdown", HEAVY_TICKS));
        });
    }

    public static boolean active(LivingEntity entity) {
        if (entity.level().isClientSide()) return false;
        Recovery recovery = RECOVERIES.get(entity);
        return recovery != null && entity.isAlive() && !entity.isRemoved()
                && recovery.until() > entity.level().getGameTime();
    }

    public static boolean eligible(LivingEntity defender, @Nullable LivingEntity attacker, float damage) {
        return attacker != null && attacker != defender && attacker.level() == defender.level()
                && defender.isAlive() && !defender.isRemoved() && !defender.isSpectator()
                && !defender.level().isClientSide() && Float.isFinite(damage) && damage > 0f;
    }

    public static void begin(LivingEntity defender, AttackIntensity intensity, boolean fromShieldEvent) {
        if (defender.level().isClientSide() || !defender.isAlive()
                || ZhenMieManager.staggered(defender) || active(defender)) return;

        boolean heavy = switch (intensity) {
            case SILENT, LIGHT -> false;
            case HEAVY, ASSAULT, FINISHER -> true;
        };
        int duration = heavy ? HEAVY_TICKS : LIGHT_TICKS;
        LivingEntityPatch<?> patch = EpicFightCapabilities.getEntityPatch(defender, LivingEntityPatch.class);
        AnimationAccessor<GuardHitAnimation> animation = patch != null
                && Armatures.BIPED.get().getClass().isInstance(patch.getArmature())
                ? (heavy ? heavyAnimation : lightAnimation) : null;

        RECOVERIES.put(defender, new Recovery(defender.level().getGameTime() + duration, fromShieldEvent, animation));

        if (!fromShieldEvent) stopItemUse(defender, patch);
        if (defender instanceof Mob mob) mob.getNavigation().stop();
        defender.swinging = false;
        defender.swingTime = 0;

        if (patch == null) return;
        if (animation != null) {
            patch.playAnimationSynchronized(animation, 0f);
        } else {
            EfCombatBridge.stopAttackMotion(defender);
        }
    }

    public static void yieldToZhenMie(LivingEntity entity) {
        Recovery recovery = RECOVERIES.remove(entity);
        if (recovery == null || recovery.animation() == null) return;
        EfCombatBridge.stopControlMotion(entity, recovery.animation());
    }

    public static void tick(LivingEntity entity) {
        if (entity.level().isClientSide()) return;
        Recovery recovery = RECOVERIES.get(entity);
        if (recovery == null) return;
        if (!active(entity)) {
            RECOVERIES.remove(entity);
            return;
        }
        if (recovery.stopItemOnTick()) {
            RECOVERIES.put(entity, new Recovery(recovery.until(), false, recovery.animation()));
            stopItemUse(entity, EpicFightCapabilities.getEntityPatch(entity, LivingEntityPatch.class));
        }
    }

    private static void stopItemUse(LivingEntity entity, @Nullable LivingEntityPatch<?> patch) {
        if (!entity.isUsingItem()) return;
        if (patch == null) {
            entity.stopUsingItem();
        } else {
            patch.cancelItemUse();
        }
    }

    public static void clear() {
        RECOVERIES.clear();
    }

    private static final class GuardHitAnimation extends MainFrameAnimation {
        private final String clipKey;
        private final float duration;

        private GuardHitAnimation(AnimationAccessor<? extends MainFrameAnimation> accessor, String clipKey, int ticks) {
            super(0.05f, accessor, Armatures.BIPED);
            this.clipKey = clipKey;
            this.duration = ticks / 20f;
            this.stateSpectrumBlueprint.clear()
                    .newTimePair(0f, Float.MAX_VALUE)
                    .addState(EntityState.MOVEMENT_LOCKED, true)
                    .addState(EntityState.UPDATE_LIVING_MOTION, false)
                    .addState(EntityState.CAN_BASIC_ATTACK, false)
                    .addState(EntityState.CAN_SKILL_EXECUTION, false)
                    .addState(EntityState.INACTION, true)
                    .addState(EntityState.HURT_LEVEL, 1);
        }

        @Override
        public AnimationClip getAnimationClip() {
            return AnimationManager.byKey(this.clipKey).get().getAnimationClip();
        }

        @Override
        public float getTotalTime() {
            return this.duration - 0.0001f;
        }

        @Override
        public Pose getPoseByTime(LivingEntityPatch<?> patch, float time, float partialTicks) {
            float clipTime = this.getAnimationClip().getClipTime();
            float progress = Mth.clamp(time / this.getTotalTime(), 0f, 1f);
            float poseTime = progress * Math.max(0f, clipTime - 0.0001f);
            return super.getPoseByTime(patch, poseTime, partialTicks);
        }
    }
}
