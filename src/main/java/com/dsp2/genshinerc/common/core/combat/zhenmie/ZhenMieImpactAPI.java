package com.dsp2.genshinerc.common.core.combat.zhenmie;

import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.phys.Vec3;

@SuppressWarnings({"deprecation", "removal"})
public final class ZhenMieImpactAPI {
    public static final TagKey<EntityType<?>> NO_IMPACT =
            TagKey.create(Registries.ENTITY_TYPE,
                    new ResourceLocation("genshinerc", "no_impact"));

    private ZhenMieImpactAPI() {}

    public static boolean isImmune(LivingEntity entity) {
        if (entity == null) return true;
        if (entity.getType().is(NO_IMPACT)) return true;
        var instance = entity.getAttribute(Attributes.KNOCKBACK_RESISTANCE);
        return instance != null && instance.getValue() >= 1.0;
    }

    public static boolean applyKnockup(LivingEntity entity, float height, float horizontal, Vec3 direction) {
        if (entity == null || !entity.isAlive() || isImmune(entity)) return false;

        double resistance = Math.max(0.0, Math.min(1.0,
                entity.getAttributeValue(Attributes.KNOCKBACK_RESISTANCE)));
        double y = Math.max(0.0, height) * (1.0 - resistance);
        double xz = Math.max(0.0, horizontal) * (1.0 - resistance) * 0.25;

        if (y <= 0.025) return false;

        Vec3 horizontalDirection = new Vec3(direction.x, 0.0, direction.z);
        if (horizontalDirection.lengthSqr() < 1.0e-6) horizontalDirection = new Vec3(0.0, 0.0, 1.0);
        horizontalDirection = horizontalDirection.normalize();

        entity.push(horizontalDirection.x * xz, y, horizontalDirection.z * xz);
        entity.hasImpulse = true;
        entity.hurtMarked = true;
        return true;
    }
}