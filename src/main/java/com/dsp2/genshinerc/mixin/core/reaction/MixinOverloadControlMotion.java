package com.dsp2.genshinerc.mixin.core.reaction;

import com.dsp2.genshinerc.common.core.combat.zhenmie.ZhenMieManager;
import com.dsp2.genshinerc.common.core.combat.zhenmie.ZhenMieOverloadMotion;
import com.dsp2.genshinerc.common.core.reaction.OverloadImpulse;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(value = OverloadImpulse.class, remap = false)
public abstract class MixinOverloadControlMotion {
    @Redirect(method = "*", at = @At(value = "INVOKE",
            target = "Lcom/dsp2/genshinerc/common/core/combat/zhenmie/ZhenMieManager;paralyzeFromOverload(Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/world/entity/LivingEntity;FIDZ)Z"),
            require = 0)
    private static boolean genshinerc$keepExistingParalysis(LivingEntity victim, LivingEntity attacker,
                                                           float exposure, int level, double force, boolean launch) {
        return ZhenMieManager.hasParalysisSequence(victim)
                || ZhenMieManager.paralyzeFromOverload(victim, attacker, exposure, level, force, launch);
    }

    @Redirect(method = "*", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/entity/LivingEntity;setDeltaMovement(DDD)V", remap = true),
            require = 0)
    private static void genshinerc$applyReactionVelocity(LivingEntity entity, double x, double y, double z) {
        ZhenMieOverloadMotion.applyReactionVelocity(entity, x, y, z);
    }
}
