package com.dsp2.genshinerc.mixin.core.reaction;

import com.dsp2.genshinerc.common.core.combat.zhenmie.ZhenMieHitMotion;
import com.dsp2.genshinerc.common.core.element.FrozenControl;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(value = FrozenControl.class, remap = false)
public abstract class MixinFrozenControlImpulse {
    @Redirect(method = "*", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/entity/LivingEntity;setDeltaMovement(DDD)V", remap = true),
            require = 0)
    private static void genshinerc$preserveExternalMotion(LivingEntity entity, double x, double y, double z) {
        entity.setDeltaMovement(genshinerc$keepMotion(entity, new Vec3(x, y, z)));
    }

    @Redirect(method = "*", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/entity/LivingEntity;setDeltaMovement(Lnet/minecraft/world/phys/Vec3;)V",
            remap = true), require = 0)
    private static void genshinerc$preserveExternalMotionVector(LivingEntity entity, Vec3 velocity) {
        entity.setDeltaMovement(genshinerc$keepMotion(entity, velocity));
    }

    @Unique
    private static Vec3 genshinerc$keepMotion(LivingEntity entity, Vec3 requested) {
        if (!ZhenMieHitMotion.controlled(entity) || FrozenControl.active(entity)) return requested;

        Vec3 old = entity.getDeltaMovement();
        if ((requested.x == old.x || requested.x == 0.0)
                && (requested.y == old.y || requested.y == 0.0)
                && (requested.z == old.z || requested.z == 0.0)) return old;
        return requested;
    }
}
