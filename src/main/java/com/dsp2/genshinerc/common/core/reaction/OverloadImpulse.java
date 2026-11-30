package com.dsp2.genshinerc.common.core.reaction;

import com.dsp2.genshinerc.common.config.ServerConfig;
import com.dsp2.genshinerc.common.core.combat.shield.ShieldManager;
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
import net.minecraft.world.entity.player.Player;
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
        var targets = new ArrayList<>(ReactionTargets.nearbyEnemies(center, attacker, radius));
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
            float exposure = (float) (0.50 + 0.50 * Math.pow(1.0 - radial, 1.20));
            Vec3 velocity = velocity(target, attacker, center, offset, exposure, masteryScale);
            boolean waitForGround = velocity.y >= 0.20;
            double control = 0.14 * exposure + 0.16 * (masteryScale - 1.0);

            if (ZhenMieManager.paralyzeFromOverload(target, livingAttacker, exposure, sourceLevel,
                    control, waitForGround) && velocity.lengthSqr() > 1.0e-5) {
                QUEUED.put(target, new Launch(level, velocity));
            }
        }
    }

    private static Vec3 velocity(LivingEntity target, @Nullable Entity attacker, Vec3 center,
                                 Vec3 offset, float exposure, double masteryScale) {
        if (!canPush(target)) return Vec3.ZERO;
        double horizontalResist = 1.0 - ZhenMieImpactAPI.knockbackResistance(target);
        double verticalResist = ZhenMieAttributeAPI.impactResistanceMultiplier(target);
        double configuredUp = ServerConfig.OVERLOAD_UP_BASE.get() + ServerConfig.OVERLOAD_UP_SCALE.get();
        double configuredSide = ServerConfig.OVERLOAD_SIDE_BASE.get() + ServerConfig.OVERLOAD_SIDE_SCALE.get();
        double peakUp = Math.min(1.04, configuredUp * 1.28 * masteryScale * verticalResist);
        double peakSide = Math.min(1.18, configuredSide * 2.25 * masteryScale * horizontalResist);
        double upward = canLift(target) ? peakUp * exposure : 0.0;

        Vec3 direction = horizontal(offset);
        if (direction.lengthSqr() < 1.0e-6 && attacker != null) {
            direction = horizontal(center.subtract(attacker.position()));
            if (direction.lengthSqr() < 1.0e-6) direction = horizontal(attacker.getLookAngle());
        }
        if (direction.lengthSqr() < 1.0e-6) {
            double angle = target.getRandom().nextDouble() * Math.PI * 2.0;
            direction = new Vec3(Math.cos(angle), 0.0, Math.sin(angle));
        }
        return direction.normalize().scale(peakSide * exposure).add(0.0, upward < 0.20 ? 0.0 : upward, 0.0);
    }

    private static boolean canLift(LivingEntity target) {
        return ZhenMieImpactAPI.canLaunch(target)
                && (!(target instanceof Player player) || !player.getAbilities().flying);
    }

    private static boolean canPush(LivingEntity target) {
        return target.isAlive() && !target.isRemoved() && !target.isSpectator() && !target.isPassenger()
                && !ZhenMieImpactAPI.isImmune(target) && !ShieldManager.protectsFromImpact(target);
    }

    private static Vec3 horizontal(Vec3 vector) {
        return new Vec3(vector.x, 0.0, vector.z);
    }

    public static void tick() {
        var launches = new ArrayList<>(QUEUED.entrySet());
        QUEUED.clear();
        for (var entry : launches) {
            LivingEntity target = entry.getKey();
            Launch launch = entry.getValue();
            if (target == null || target.level() != launch.level() || !target.isAlive()) continue;
            if (!canPush(target)) {
                ZhenMieManager.finishOverloadFlight(target);
                continue;
            }
            Vec3 push = launch.velocity();
            if (push.y > 0.0 && !canLift(target)) {
                ZhenMieManager.finishOverloadFlight(target);
                push = horizontal(push);
            }
            Vec3 old = target.getDeltaMovement();
            double y = push.y > 0.0 ? Math.max(old.y, push.y) : old.y;
            target.setDeltaMovement(old.x * 0.30 + push.x, y, old.z * 0.30 + push.z);
            if (push.y > 0.0) target.setOnGround(false);
            target.hurtMarked = true;
            target.hasImpulse = true;
        }
    }

    public static void reset() {
        QUEUED.clear();
    }
}
