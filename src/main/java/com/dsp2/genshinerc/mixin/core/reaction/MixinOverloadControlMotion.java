package com.dsp2.genshinerc.mixin.core.reaction;

import com.dsp2.genshinerc.common.core.combat.zhenmie.ZhenMieOverloadMotion;
import com.dsp2.genshinerc.common.core.reaction.Reaction;
import com.dsp2.genshinerc.common.core.reaction.ReactionDamage;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = ReactionDamage.class, remap = false)
public abstract class MixinOverloadControlMotion {
    @Inject(method = "allow(Lnet/minecraft/world/entity/LivingEntity;Lcom/dsp2/genshinerc/common/core/reaction/Reaction;J)Z",
            at = @At("RETURN"))
    private static void genshinerc$observeOverloadInterval(LivingEntity target, Reaction reaction, long now,
                                                           CallbackInfoReturnable<Boolean> cir) {
        if (reaction == Reaction.OVERLOAD) {
            ZhenMieOverloadMotion.observeDamageInterval(target, now, cir.getReturnValue());
        }
    }
}
