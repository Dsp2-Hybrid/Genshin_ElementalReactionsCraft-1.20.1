package com.dsp2.genshinerc.common.core.damage;

import com.dsp2.genshinerc.common.config.ServerConfig;
import com.dsp2.genshinerc.common.core.reaction.DrownReaction;
import com.dsp2.genshinerc.common.core.reaction.ReactionDamage;
import com.dsp2.genshinerc.common.level.WorldLevelScaling;
import com.dsp2.genshinerc.server.render.damageindicator.DamageServerEventHandler;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.item.PrimedTnt;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.event.entity.living.ShieldBlockEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.ArrayDeque;

@Mod.EventBusSubscriber(modid = "genshinerc")
public final class EnvironmentDamageHandler {
    private static final float VANILLA_HEALTH = 20f;
    private static final ThreadLocal<ArrayDeque<Hit>> CURRENT = new ThreadLocal<>();

    private static final class Hit {
        final LivingEntity entity;
        final DamageSource source;
        float savedAbsorption;
        boolean suspended;

        Hit(LivingEntity entity, DamageSource source) {
            this.entity = entity;
            this.source = source;
        }
    }

    private EnvironmentDamageHandler() {}

    public static boolean proportional(DamageSource source) {
        return source.is(DamageTypes.DROWN) || source.is(DamageTypes.FALL) || source.is(DamageTypes.IN_WALL)
                || source.is(DamageTypes.FLY_INTO_WALL) || source.is(DamageTypes.CRAMMING)
                || source.is(DamageTypes.STARVE) || source.is(DamageTypes.FELL_OUT_OF_WORLD)
                || (source.is(DamageTypes.OUTSIDE_BORDER) && source.getEntity() == null);
    }

    public static boolean bypassesProtection(DamageSource source) {
        return proportional(source) || DamageMapper.classify(source).isTrue();
    }

    private static boolean vanilla(DamageSource source) {
        return source.typeHolder().unwrapKey().map(key -> key.location().getNamespace().equals("minecraft")).orElse(false);
    }

    public static boolean usesWorldLevel(LivingEntity target, DamageSource source) {
        if (proportional(source) || source.is(DamageTypes.GENERIC_KILL) || !vanilla(source)) return false;
        if (source.is(DamageTypes.ON_FIRE) && PlayerEnvironmentalFire.owns(source, target)) return true;
        if (source.is(DamageTypeTags.IS_EXPLOSION) && source.getDirectEntity() instanceof PrimedTnt) return true;
        return !(source.getEntity() instanceof LivingEntity) && !(source.getDirectEntity() instanceof LivingEntity)
                && !StatusDamageScaling.hasTrackedSource(target, source);
    }

    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onHurt(LivingHurtEvent event) {
        LivingEntity entity = event.getEntity();
        float amount = event.getAmount();
        if (entity.level().isClientSide() || !(amount > 0f) || !Float.isFinite(amount)
                || entity instanceof ArmorStand || ReactionDamage.isDealing()) return;
        DamageSource source = event.getSource();

        if (proportional(source)) {
            double damage = (amount / VANILLA_HEALTH) * entity.getMaxHealth();
            if (source.is(DamageTypes.DROWN)) {
                var attribute = DamageKind.HYDRO.resistanceAttribute();
                var resistance = attribute == null ? null : entity.getAttribute(attribute);
                double multiplier = resistance == null ? 1.0 : ElementalMath.resistanceMultiplier(resistance.getValue());
                double floor = Math.max(0.50, ServerConfig.DROWN_FLOOR.get());
                multiplier = Double.isFinite(multiplier) ? Mth.clamp(multiplier, floor, 3.0) : 1.0;
                damage *= multiplier * DrownReaction.trigger(entity);
                DamageServerEventHandler.tag(entity, DamageKind.HYDRO.indicatorKey());
            } else {
                DamageServerEventHandler.tag(entity, DamageKind.TRUE.indicatorKey());
            }
            if (source.is(DamageTypes.FELL_OUT_OF_WORLD)) damage = Math.max(1.0, damage);
            event.setAmount(finiteDamage(damage));
        } else if (usesWorldLevel(entity, source)) {
            event.setAmount(finiteDamage(amount * WorldLevelScaling.damageMultiplier()));
        }
    }

    private static float finiteDamage(double amount) {
        return (float) Math.min(Float.MAX_VALUE / 4.0, Math.max(0.0, amount));
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void block(ShieldBlockEvent event) {
        if (!event.getEntity().level().isClientSide() && bypassesProtection(event.getDamageSource())) {
            event.setCanceled(true);
        }
    }

    public static void begin(LivingEntity entity, DamageSource source) {
        if (entity.level().isClientSide() || !bypassesProtection(source)) return;
        ArrayDeque<Hit> hits = CURRENT.get();
        if (hits == null) {
            hits = new ArrayDeque<>();
            CURRENT.set(hits);
        }
        hits.push(new Hit(entity, source));
    }

    public static void skipAbsorption(LivingEntity entity, DamageSource source) {
        ArrayDeque<Hit> hits = CURRENT.get();
        Hit hit = hits == null ? null : hits.peek();
        if (hit == null || hit.source != source || hit.entity != entity || hit.suspended) return;
        hit.savedAbsorption = entity.getAbsorptionAmount();
        if (hit.savedAbsorption > 0f) {
            hit.suspended = true;
            entity.setAbsorptionAmount(0f);
        }
    }

    public static void end(LivingEntity entity, DamageSource source) {
        if (entity.level().isClientSide() || !bypassesProtection(source)) return;
        var hits = CURRENT.get();
        Hit hit = hits == null ? null : hits.peek();
        if (hit == null || hit.source != source || hit.entity != entity) return;
        hits.pop();
        if (hit.suspended) entity.setAbsorptionAmount(entity.getAbsorptionAmount() + hit.savedAbsorption);
        if (hits.isEmpty()) CURRENT.remove();
    }
}
