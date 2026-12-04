package com.dsp2.genshinerc.common.core.reaction;

import com.dsp2.genshinerc.common.config.ServerConfig;
import com.dsp2.genshinerc.common.core.combat.zhenmie.ZhenMieAttributeAPI;
import com.dsp2.genshinerc.common.core.combat.zhenmie.ZhenMieHitMotion;
import com.dsp2.genshinerc.common.core.combat.zhenmie.ZhenMieImpactAPI;
import com.dsp2.genshinerc.common.core.combat.zhenmie.ZhenMieManager;
import com.dsp2.genshinerc.common.core.combat.zhenmie.ZhenMieMotionTrace;
import com.dsp2.genshinerc.common.core.combat.zhenmie.ZhenMieOverloadMotion;
import com.dsp2.genshinerc.common.core.combat.zhenmie.ZhenMieRules;
import com.dsp2.genshinerc.common.core.damage.ElementalStats;
import com.dsp2.genshinerc.common.level.WorldLevel;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.entity.living.LivingKnockBackEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

@Mod.EventBusSubscriber(modid = "genshinerc")
public final class OverloadImpulse {
    private OverloadImpulse() {}

    @SubscribeEvent
    public static void onKnockBack(LivingKnockBackEvent event) {
        if (!event.getEntity().level().isClientSide() && ReactionDamage.isOverloadHit()) {
            event.setCanceled(true);
        }
    }

    public static void apply(LivingEntity center, @Nullable Entity attacker, ElementalStats stats) {
        if (center == null || !(center.level() instanceof ServerLevel level)) return;

        double radius = ServerConfig.OVERLOAD_RADIUS.get();
        var targets = new ArrayList<>(ReactionTargets.nearbyEnemies(center, attacker, radius));
        if (ReactionTargets.isEnemy(attacker, center)) targets.add(center);
        applyAt(level, center.getBoundingBox().getCenter(), attacker, stats, targets);
    }

    public static void applyAt(ServerLevel level, Vec3 center, @Nullable Entity attacker, ElementalStats stats,
                               List<LivingEntity> targets) {
        double radius = Math.max(0.01, ServerConfig.OVERLOAD_RADIUS.get());
        LivingEntity livingAttacker = attacker instanceof LivingEntity living ? living : null;
        int worldLevel = Math.max(0, WorldLevel.get());
        int sourceLevel = attacker == null ? 1 + Math.min(15, worldLevel) * 8 : stats.level();
        double masteryScale = masteryScale(attacker, stats, worldLevel);

        for (LivingEntity target : targets) {
            if (target.level() != level || !target.isAlive() || !ReactionTargets.isEnemy(attacker, target)) continue;

            Vec3 offset = target.getBoundingBox().getCenter().subtract(center);
            double distance = offset.length();
            if (!Double.isFinite(distance) || distance > radius + 0.0001) continue;

            int admission = ZhenMieOverloadMotion.consumeAdmission(target);
            if (admission == 0) continue;

            double radial = Mth.clamp(distance / radius, 0.0, 1.0);
            float exposure = (float) (0.50 + 0.50 * Math.pow(1.0 - radial, 1.20));
            Vec3 requested = admission < 0 ? Vec3.ZERO : velocity(target,
                    direction(target, attacker, center, offset), exposure, masteryScale);
            boolean waitForGround = ZhenMieHitMotion.meaningfulLaunch(target, requested);
            double control = 0.14 * exposure + 0.16 * (masteryScale - 1.0);

            boolean started = ZhenMieManager.paralyzeFromOverload(target, livingAttacker, exposure, sourceLevel,
                    control, waitForGround);
            ZhenMieHitMotion.queueOverload(target, requested, started && waitForGround);
        }
    }

    public static Vec3 clashVelocity(LivingEntity target, @Nullable LivingEntity attacker,
                                    float meetingPoint, float profileScale) {
        float factor = ZhenMieRules.clashLaunchFactor(meetingPoint);
        if (profileScale <= 0f || !ZhenMieHitMotion.canPush(target)) {
            if (ZhenMieMotionTrace.enabled(target)) {
                ZhenMieMotionTrace.note(target, "CLASH_CALC_BLOCKED", "point=%.5f factor=%.5f scale=%.5f %s",
                        meetingPoint, factor, profileScale, ZhenMieMotionTrace.rules(target));
            }
            return Vec3.ZERO;
        }

        Vec3 away = attacker == null ? target.getLookAngle().scale(-1.0)
                : target.position().subtract(attacker.position());
        double peakScale = attacker == null ? 1.0
                : masteryScale(attacker, ElementalStats.of(attacker), Math.max(0, WorldLevel.get()));
        Vec3 requested = velocity(target, direction(target, attacker, target.position(), away), factor,
                peakScale * profileScale);

        if (ZhenMieMotionTrace.enabled(target)) {
            double configuredUp = ServerConfig.OVERLOAD_UP_BASE.get() + ServerConfig.OVERLOAD_UP_SCALE.get();
            double configuredSide = ServerConfig.OVERLOAD_SIDE_BASE.get() + ServerConfig.OVERLOAD_SIDE_SCALE.get();
            ZhenMieMotionTrace.note(target, "CLASH_CALC",
                    "point=%.5f factor=%.5f profileScale=%.5f peakScale=%.5f upConfig=%.5f sideConfig=%.5f requested=%s %s",
                    meetingPoint, factor, profileScale, peakScale, configuredUp, configuredSide,
                    ZhenMieMotionTrace.vector(requested), ZhenMieMotionTrace.rules(target));
        }

        return requested;
    }

    private static double masteryScale(@Nullable Entity attacker, ElementalStats stats, int worldLevel) {
        double scale = attacker == null ? 1.0 + worldLevel * 0.15
                : 1.0 + ZhenMieRules.soft(stats.mastery(), 1200.0);
        return Math.min(ServerConfig.OVERLOAD_EM_CAP.get(), scale);
    }

    private static Vec3 velocity(LivingEntity target, Vec3 direction, float factor, double peakScale) {
        if (!ZhenMieHitMotion.canPush(target)) return Vec3.ZERO;

        double configuredUp = ServerConfig.OVERLOAD_UP_BASE.get() + ServerConfig.OVERLOAD_UP_SCALE.get();
        double configuredSide = ServerConfig.OVERLOAD_SIDE_BASE.get() + ServerConfig.OVERLOAD_SIDE_SCALE.get();
        double horizontalResistance = 1.0 - ZhenMieImpactAPI.knockbackResistance(target);
        double verticalResistance = ZhenMieAttributeAPI.impactResistanceMultiplier(target);
        double side = Math.min(1.18, configuredSide * 2.25 * peakScale * horizontalResistance) * factor;
        double up = ZhenMieHitMotion.canLift(target)
                ? Math.min(1.04, configuredUp * 1.28 * peakScale * verticalResistance)
                        * horizontalResistance * factor
                : 0.0;
        return direction.scale(side).add(0.0, up, 0.0);
    }

    private static Vec3 direction(LivingEntity target, @Nullable Entity attacker, Vec3 center, Vec3 offset) {
        Vec3 away = horizontal(offset);
        if (away.lengthSqr() < 1.0e-6 && attacker != null) {
            away = horizontal(center.subtract(attacker.position()));
            if (away.lengthSqr() < 1.0e-6) away = horizontal(attacker.getLookAngle());
        }
        if (away.lengthSqr() < 1.0e-6) {
            away = horizontal(target.getLookAngle().scale(-1.0));
        }
        if (away.lengthSqr() < 1.0e-6) {
            double angle = target.getRandom().nextDouble() * Math.PI * 2.0;
            away = new Vec3(Math.cos(angle), 0.0, Math.sin(angle));
        }
        return away.normalize();
    }

    private static Vec3 horizontal(Vec3 vector) {
        return new Vec3(vector.x, 0.0, vector.z);
    }

    public static void tick() {
        ZhenMieOverloadMotion.tick();
    }

    public static void reset() {
        ZhenMieOverloadMotion.clear();
    }
}
