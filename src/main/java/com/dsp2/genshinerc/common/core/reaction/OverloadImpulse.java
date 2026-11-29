package com.dsp2.genshinerc.common.core.reaction;

import com.dsp2.genshinerc.common.config.ServerConfig;
import com.dsp2.genshinerc.common.core.combat.zhenmie.ZhenMieAttributeAPI;
import com.dsp2.genshinerc.common.core.combat.zhenmie.ZhenMieImpactAPI;
import com.dsp2.genshinerc.common.core.combat.zhenmie.ZhenMieManager;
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
import java.util.Map;
import java.util.WeakHashMap;

@Mod.EventBusSubscriber(modid = "genshinerc")
public final class OverloadImpulse {
    private record Launch(ServerLevel level, Vec3 velocity) {}

    private static final Map<LivingEntity, Launch> QUEUED = new WeakHashMap<>();

    private OverloadImpulse() {}

    @SubscribeEvent
    public static void onKnockBack(LivingKnockBackEvent event) {
        if (!event.getEntity().level().isClientSide() && ReactionDamage.isOverloadHit()) event.setCanceled(true);
    }

    public static void apply(LivingEntity center, @Nullable Entity attacker, ElementalStats stats) {
        if (center == null || !(center.level() instanceof ServerLevel level)) return;
        double radius = ServerConfig.OVERLOAD_RADIUS.get();
        List<LivingEntity> targets = new ArrayList<>(ReactionTargets.nearbyEnemies(center, attacker, radius));
        if (ReactionTargets.isEnemy(attacker, center)) targets.add(center);
        applyAt(level, center.getBoundingBox().getCenter(), attacker, stats, targets);
    }

    public static void applyAt(ServerLevel level, Vec3 center, @Nullable Entity attacker, ElementalStats stats,
                               List<LivingEntity> targets) {
        double radius = Math.max(0.01, ServerConfig.OVERLOAD_RADIUS.get());
        LivingEntity livingAttacker = attacker instanceof LivingEntity living ? living : null;
        double mastery = ZhenMieRules.positive(stats.mastery());
        int worldLevel = Math.max(0, WorldLevel.get());
        int sourceLevel = attacker == null ? 1 + Math.min(15, worldLevel) * 8 : stats.level();
        double masteryScale = attacker == null ? 1.0 + worldLevel * 0.15
                : 1.0 + ZhenMieRules.soft(mastery, 1200.0);
        masteryScale = Math.min(ServerConfig.OVERLOAD_EM_CAP.get(), masteryScale);

        for (LivingEntity target : targets) {
            if (target.level() != level || !ReactionTargets.isEnemy(attacker, target)) continue;
            Vec3 offset = target.getBoundingBox().getCenter().subtract(center);
            double distance = offset.length();
            if (!Double.isFinite(distance) || distance > radius + 0.0001) continue;

            double radial = Mth.clamp(distance / radius, 0.0, 1.0);
            float exposure = (float) (0.22 + 0.78 * Math.pow(1.0 - radial, 1.25));
            double reactionForce = 0.22 * exposure + 0.27 * (masteryScale - 1.0);
            Vec3 push = launchVelocity(target, attacker, center, offset, exposure, masteryScale);
            boolean launched = push.y > 0.04;

            if (ZhenMieManager.paralyzeFromOverload(target, livingAttacker, exposure, sourceLevel,
                    reactionForce, launched) && launched) {
                QUEUED.put(target, new Launch(level, push));
            }
        }
    }

    private static Vec3 launchVelocity(LivingEntity target, @Nullable Entity attacker, Vec3 center,
                                       Vec3 offset, float exposure, double masteryScale) {
        if (!ZhenMieImpactAPI.canLaunch(target)) return Vec3.ZERO;
        double movement = (1.0 - ZhenMieImpactAPI.knockbackResistance(target))
                * ZhenMieAttributeAPI.impactResistanceMultiplier(target);
        double upward = (ServerConfig.OVERLOAD_UP_BASE.get() + ServerConfig.OVERLOAD_UP_SCALE.get() * exposure)
                * masteryScale * movement;
        double horizontal = (ServerConfig.OVERLOAD_SIDE_BASE.get() + ServerConfig.OVERLOAD_SIDE_SCALE.get() * exposure)
                * masteryScale * movement;

        if (upward <= 0.04) return Vec3.ZERO;
        Vec3 direction = horizontal(offset);
        if (direction.lengthSqr() < 1.0e-6 && attacker != null) {
            direction = horizontal(center.subtract(attacker.position()));
            if (direction.lengthSqr() < 1.0e-6) direction = horizontal(attacker.getLookAngle());
        }
        return direction.normalize().scale(Mth.clamp(horizontal, 0.0, 0.76))
                .add(0.0, Mth.clamp(upward, 0.0, 0.92), 0.0);
    }

    private static Vec3 horizontal(Vec3 vector) {
        return new Vec3(vector.x, 0.0, vector.z);
    }

    public static void tick() {
        QUEUED.forEach((target, launch) -> {
            if (target.level() != launch.level() || !ZhenMieManager.paralyzed(target)
                    || !ZhenMieImpactAPI.canLaunch(target)) return;
            Vec3 velocity = target.getDeltaMovement();
            Vec3 push = launch.velocity();
            target.setDeltaMovement(velocity.x + push.x, Math.max(0.0, velocity.y) + push.y, velocity.z + push.z);
            target.hurtMarked = true;
            target.hasImpulse = true;
        });
        QUEUED.clear();
    }

    public static void reset() {
        QUEUED.clear();
    }
}
