package com.dsp2.genshinerc.mixin.mods.core.combat.epicfight;

import com.dsp2.genshinerc.common.registry.ModItems;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import java.util.Set;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import yesman.epicfight.client.world.capabilites.entitypatch.player.LocalPlayerPatch;
import yesman.epicfight.config.ClientConfig;

@Mixin(value = LocalPlayerPatch.class, remap = false)
public abstract class MixinLowStepSwordInput {
    @WrapOperation(method = "canPlayAttackAnimation", at = @At(value = "INVOKE",
            target = "Ljava/util/Set;contains(Ljava/lang/Object;)Z"))
    private boolean genshinerc$preferSwordCombat(Set<?> items, Object item, Operation<Boolean> original) {
        // Existing EF profiles predate the test sword. Respect an explicit mining preference.
        return original.call(items, item) || (items == ClientConfig.combatPreferredItems
                && item == ModItems.LOW_STEP_SWORD.get() && !ClientConfig.miningPreferredItems.contains(item));
    }
}
