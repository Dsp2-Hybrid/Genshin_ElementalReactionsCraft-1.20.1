package com.dsp2.genshinerc.common.core.combat.zhenmie;

import com.dsp2.genshinerc.common.core.combat.shield.ShieldManager;
import com.dsp2.genshinerc.common.core.element.FrozenControl;
import com.dsp2.genshinerc.common.core.reaction.ReactionDamage;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingDamageEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import yesman.epicfight.world.damagesource.EpicFightDamageSource;
import yesman.epicfight.world.damagesource.StunType;
import yesman.epicfight.world.effect.EpicFightMobEffects;

import java.util.Map;
import java.util.WeakHashMap;
import java.util.function.Predicate;

@Mod.EventBusSubscriber(modid = "genshinerc")
public final class ZhenMieHitMotion {
    private record Hit(Vec3 away, float height, float horizontal, boolean launch) {}
    private static final Map<LivingEntity, Hit> PENDING = new WeakHashMap<>();
    private static volatile Predicate<LivingEntity> clientControl = entity -> false;

    private ZhenMieHitMotion() {}

    public static void setClientControl(Predicate<LivingEntity> reader) {
        clientControl = reader;
    }

    public static boolean controlled(LivingEntity entity) {
        if (entity == null) return false;
        return entity.level().isClientSide() ? clientControl.test(entity) : ZhenMieManager.staggered(entity);
    }

    private static boolean canPush(LivingEntity entity) {
        return entity.isAlive() && !entity.isRemoved() && !entity.isSpectator() && !entity.isPassenger()
                && !ShieldManager.protectsFromImpact(entity) && !ZhenMieImpactAPI.isImmune(entity)
                && !FrozenControl.active(entity);
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void acceptedHit(LivingDamageEvent event) {
        LivingEntity victim = event.getEntity();
        if (victim.level().isClientSide() || !controlled(victim) || !canPush(victim)) return;

        var source = event.getSource();
        float damage = event.getAmount();
        if (!(damage > 0f) || !Float.isFinite(damage) || damage >= victim.getHealth()
                || source.getEntity() == victim || ReactionDamage.reactionOf(source) != null
                || source.getEntity() == null && source.getDirectEntity() == null) return;

        Vec3 origin = source.getSourcePosition();
        if (source instanceof EpicFightDamageSource epic && epic.getInitialPosition() != null) {
            origin = epic.getInitialPosition();
        }
        if (origin == null && source.getDirectEntity() != null) origin = source.getDirectEntity().position();
        if (origin == null && source.getEntity() != null) origin = source.getEntity().position();
        if (origin == null) return;

        Vec3 away = victim.position().subtract(origin);
        away = new Vec3(away.x, 0.0, away.z);
        if (away.lengthSqr() < 1.0e-6 && source.getEntity() != null) {
            Vec3 look = source.getEntity().getLookAngle();
            away = new Vec3(look.x, 0.0, look.z);
        }
        if (away.lengthSqr() < 1.0e-6) return;
        away = away.normalize();

        boolean launch = false;
        double impact = 0.0;
        if (source instanceof EpicFightDamageSource epic) {
            impact = ZhenMieRules.positive(epic.calculateImpact());
            launch = epic.getStunType() == StunType.KNOCKDOWN;
        }
        var profile = ZhenMieAttackAPI.registered(source);
        if (profile != null && profile.launchMultiplier() > 0f) {
            launch |= profile.intensity() == AttackIntensity.ASSAULT
                    || profile.intensity() == AttackIntensity.FINISHER;
        }
        if (victim.hasEffect(EpicFightMobEffects.STUN_IMMUNITY.get())) launch = false;

        float damageRatio = Mth.clamp(damage / Math.max(1f, victim.getMaxHealth()) * 2.5f, 0f, 1f);
        double attackerForce = source.getEntity() instanceof LivingEntity attacker
                ? ZhenMieAttributeAPI.impactForce(attacker) : 0.0;
        float force = (float) ZhenMieRules.soft(impact + 0.45 * attackerForce, 10.0);
        float horizontal = Mth.clamp(0.30f + 0.27f * damageRatio + 0.23f * force, 0.30f, 0.76f);
        float height = launch ? 0.32f + 0.18f * damageRatio + 0.17f * force : 0.12f + 0.08f * damageRatio;
        Hit next = new Hit(away, height, horizontal, launch);
        PENDING.merge(victim, next, (old, update) ->
                update.horizontal() + update.height() >= old.horizontal() + old.height() ? update : old);
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void flush(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || PENDING.isEmpty()) return;

        var hits = PENDING.entrySet().stream().map(entry -> Map.entry(entry.getKey(), entry.getValue())).toList();
        PENDING.clear();
        for (var entry : hits) {
            LivingEntity victim = entry.getKey();
            Hit hit = entry.getValue();
            if (!canPush(victim)) continue;

            Vec3 current = victim.getDeltaMovement();
            double resistance = 1.0 - ZhenMieImpactAPI.knockbackResistance(victim);
            double directed = current.dot(hit.away());
            double height = hit.launch() || victim.onGround() ? hit.height() : 0.005;
            boolean alreadyMoving = directed >= hit.horizontal() * resistance * 0.82
                    && (height < 0.04 || current.y >= height * resistance * 0.72);
            if (!alreadyMoving) {
                if (ZhenMieImpactAPI.canLaunch(victim)) {
                    ZhenMieImpactAPI.applyExternalLaunch(victim, (float) height, hit.horizontal(), hit.away());
                } else {
                    victim.knockback(hit.horizontal(), -hit.away().x, -hit.away().z);
                }
            }

            Vec3 velocity = victim.getDeltaMovement();
            if (velocity.equals(current) && !alreadyMoving) continue;
            victim.hasImpulse = true;
            victim.hurtMarked = true;
            if (victim instanceof ServerPlayer player) {
                player.connection.send(new ClientboundSetEntityMotionPacket(victim));
            }
        }
    }
}
