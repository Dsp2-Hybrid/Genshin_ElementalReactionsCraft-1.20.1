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
        if (!canLaunch(entity)) return false;
        float strength = (float) Math.min(4.0, ZhenMieRules.positive(height));
        if (strength <= 0f) return false;
        double dx = direction == null ? 0.0 : direction.x;
        double dz = direction == null ? 0.0 : direction.z;
        if (!Double.isFinite(dx) || !Double.isFinite(dz)) return false;
        var event = new LivingKnockBackEvent(entity, strength, -dx, -dz);
        if (MinecraftForge.EVENT_BUS.post(event) || !canLaunch(entity)) return false;
        float accepted = event.getStrength();
        if (!Float.isFinite(accepted) || accepted <= 0f
                || !Double.isFinite(event.getRatioX()) || !Double.isFinite(event.getRatioZ())) return false;

        double movement = (1.0 - knockbackResistance(entity))
                * ZhenMieAttributeAPI.impactResistanceMultiplier(entity);
        double up = Mth.clamp(accepted * movement, 0.0, 0.88);
        double side = Mth.clamp(ZhenMieRules.positive(horizontal) * (accepted / strength) * movement * 0.25,
                0.0, 0.55);
        if (up <= 0.04) return false;

        Vec3 away = new Vec3(-event.getRatioX(), 0.0, -event.getRatioZ()).normalize();
        Vec3 velocity = entity.getDeltaMovement();
        entity.setDeltaMovement(velocity.x + away.x * side, Math.max(0.0, velocity.y) + up,
                velocity.z + away.z * side);
        entity.setOnGround(false);
        entity.hasImpulse = true;
        entity.hurtMarked = true;
        return true;
    }
}
