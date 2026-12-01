package com.dsp2.genshinerc.common.core.combat.zhenmie;

import com.dsp2.genshinerc.common.core.combat.shield.ShieldManager;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.IronGolem;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.entity.living.LivingKnockBackEvent;

@SuppressWarnings({"deprecation", "removal"})
public final class ZhenMieImpactAPI {
    public static final TagKey<EntityType<?>> NO_IMPACT =
            TagKey.create(Registries.ENTITY_TYPE, new ResourceLocation("genshinerc", "no_impact"));
    private static final ThreadLocal<LivingEntity> LAUNCH_TARGET = new ThreadLocal<>();

    public static boolean dispatchingLaunch(LivingEntity entity) {
        return entity != null && LAUNCH_TARGET.get() == entity;
    }

    private ZhenMieImpactAPI() {}

    public static double knockbackResistance(LivingEntity entity) {
        var attribute = entity.getAttribute(Attributes.KNOCKBACK_RESISTANCE);
        return attribute == null ? 0.0 : Mth.clamp(ZhenMieRules.positive(attribute.getValue()), 0.0, 1.0);
    }

    public static boolean isImmune(LivingEntity entity) {
        return entity == null || entity.getType().is(NO_IMPACT) || knockbackResistance(entity) >= 1.0;
    }

    public static boolean canLaunch(LivingEntity entity) {
        return entity != null && entity.isAlive() && !entity.isRemoved() && !entity.isSpectator()
                && !entity.level().isClientSide() && !(entity instanceof IronGolem)
                && !isImmune(entity) && knockbackResistance(entity) < 0.85
                && !ShieldManager.protectsFromImpact(entity) && !entity.isPassenger()
                && !entity.isInWater() && !entity.isInLava() && !entity.isNoGravity();
    }

    public static boolean applyKnockup(LivingEntity entity, float height, float horizontal, Vec3 direction) {
        return applyExternalLaunch(entity, height, horizontal * 0.25f, direction);
    }

    public static boolean applyExternalLaunch(LivingEntity entity, float height, float horizontal, Vec3 direction) {
        if (!canLaunch(entity)) return false;
        float requested = (float) Math.min(4.0, ZhenMieRules.positive(height));
        if (requested <= 0f) return false;

        Vec3 away = direction == null ? Vec3.ZERO : new Vec3(direction.x, 0.0, direction.z);
        if (!Double.isFinite(away.x) || !Double.isFinite(away.z)) return false;
        away = away.normalize();
        LivingKnockBackEvent event = new LivingKnockBackEvent(entity, requested, -away.x, -away.z);
        LivingEntity previous = LAUNCH_TARGET.get();
        LAUNCH_TARGET.set(entity);
        try {
            if (MinecraftForge.EVENT_BUS.post(event)) return false;
        } finally {
            if (previous == null) LAUNCH_TARGET.remove();
            else LAUNCH_TARGET.set(previous);
        }
        if (!canLaunch(entity) || !Float.isFinite(event.getStrength()) || event.getStrength() <= 0f
                || !Double.isFinite(event.getRatioX()) || !Double.isFinite(event.getRatioZ())) return false;

        double resistance = (1.0 - knockbackResistance(entity))
                * ZhenMieAttributeAPI.impactResistanceMultiplier(entity);
        double vertical = Mth.clamp(event.getStrength() * resistance, 0.0, 0.88);
        double sideways = Mth.clamp(ZhenMieRules.positive(horizontal) * resistance
                * (event.getStrength() / requested), 0.0, 0.78);
        if (vertical < 0.04 && sideways < 0.04) return false;

        Vec3 accepted = new Vec3(-event.getRatioX(), 0.0, -event.getRatioZ()).normalize();
        Vec3 old = entity.getDeltaMovement();
        double y = vertical >= 0.04 ? Math.max(old.y, vertical) : old.y;
        entity.setDeltaMovement(old.x * 0.30 + accepted.x * sideways, y, old.z * 0.30 + accepted.z * sideways);
        if (y > 0.0) entity.setOnGround(false);
        entity.hasImpulse = true;
        entity.hurtMarked = true;
        return true;
    }
}
