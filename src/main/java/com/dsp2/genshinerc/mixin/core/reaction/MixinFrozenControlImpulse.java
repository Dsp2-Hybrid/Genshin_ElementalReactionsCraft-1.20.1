package com.dsp2.genshinerc.mixin.core.reaction;

import com.dsp2.genshinerc.common.core.combat.zhenmie.ZhenMieHitMotion;
import com.dsp2.genshinerc.common.core.element.FrozenControl;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.entity.living.LivingEvent.LivingTickEvent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(value = FrozenControl.class, remap = false)
public abstract class MixinFrozenControlImpulse {
    @Redirect(method = "*", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/entity/LivingEntity;setDeltaMovement(DDD)V",
            remap = true), require = 0)
    private static void genshinerc$preserveLivingMotion(LivingEntity entity, double x, double y, double z) {
        entity.setDeltaMovement(genshinerc$preserveMotion(entity, new Vec3(x, y, z)));
    }

    @Redirect(method = "*", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/entity/LivingEntity;setDeltaMovement(Lnet/minecraft/world/phys/Vec3;)V",
            remap = true), require = 0)
    private static void genshinerc$preserveLivingVelocity(LivingEntity entity, Vec3 velocity) {
        entity.setDeltaMovement(genshinerc$preserveMotion(entity, velocity));
    }

    @Redirect(method = "*", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/entity/Mob;setDeltaMovement(DDD)V",
            remap = true), require = 0)
    private static void genshinerc$preserveMobMotion(Mob entity, double x, double y, double z) {
        entity.setDeltaMovement(genshinerc$preserveMotion(entity, new Vec3(x, y, z)));
    }

    @Redirect(method = "*", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/entity/Mob;setDeltaMovement(Lnet/minecraft/world/phys/Vec3;)V",
            remap = true), require = 0)
    private static void genshinerc$preserveMobVelocity(Mob entity, Vec3 velocity) {
        entity.setDeltaMovement(genshinerc$preserveMotion(entity, velocity));
    }

    @Redirect(method = "*", at = @At(value = "INVOKE",
            target = "Lnet/minecraftforge/event/entity/living/LivingEvent$LivingTickEvent;setCanceled(Z)V"),
            require = 0)
    private static void genshinerc$keepPassivePhysicsTick(LivingTickEvent event, boolean canceled) {
        if (!canceled || !ZhenMieHitMotion.usesPassivePhysics(event.getEntity())) {
            event.setCanceled(canceled);
        }
    }

    @Unique
    private static Vec3 genshinerc$preserveMotion(LivingEntity entity, Vec3 requested) {
        if (!ZhenMieHitMotion.usesPassivePhysics(entity)) return requested;

        Vec3 current = entity.getDeltaMovement();
        if ((requested.x == 0.0 || requested.x == current.x)
                && (requested.y == 0.0 || requested.y == current.y)
                && (requested.z == 0.0 || requested.z == current.z)) {
            return current;
        }
        return requested;
    }
}
