package com.dsp2.genshinerc.mixin.core.reaction;

import com.dsp2.genshinerc.common.core.combat.zhenmie.ZhenMieManager;
import com.dsp2.genshinerc.common.core.element.FrozenControl;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(value = FrozenControl.class, remap = false)
public abstract class MixinFrozenControlImpulse {
    @Redirect(method = "*", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/entity/LivingEntity;setDeltaMovement(DDD)V", remap = true),
            require = 0)
    private static void genshinerc$preserveParalysisAscent(LivingEntity entity, double x, double y, double z) {
        Vec3 old = entity.getDeltaMovement();
        if (old.y > 0.0 && y == 0.0 && x == old.x && z == old.z && !entity.isNoGravity()
                && ZhenMieManager.paralyzed(entity)) return;
        entity.setDeltaMovement(x, y, z);
    }
}
