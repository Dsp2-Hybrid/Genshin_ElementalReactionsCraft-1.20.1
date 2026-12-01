package com.dsp2.genshinerc.mixin.client.render;

import com.dsp2.genshinerc.client.render.entity.elereaction.overlay.FrozenLocalYsmFacing;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Pseudo
@Mixin(targets = "yesman.epicfight.api.client.camera.EpicFightCameraAPI", remap = false)
public abstract class MixinFrozenYsmEpicCamera {
    @Inject(method = "getForwardYRot()F", at = @At("HEAD"), cancellable = true, require = 0, remap = false)
    private void genshinerc$frozenModelForwardYaw(CallbackInfoReturnable<Float> callback) {
        Float yaw = FrozenLocalYsmFacing.playerYaw();
        if (yaw != null) callback.setReturnValue(yaw);
    }

    @Inject(method = "getForwardXRot()F", at = @At("HEAD"), cancellable = true, require = 0, remap = false)
    private void genshinerc$frozenModelForwardPitch(CallbackInfoReturnable<Float> callback) {
        Float pitch = FrozenLocalYsmFacing.playerPitch();
        if (pitch != null) callback.setReturnValue(pitch);
    }

    @Inject(method = "getYRotForHead(Lnet/minecraft/world/entity/player/Player;)F",
            at = @At("HEAD"), cancellable = true, require = 0, remap = false)
    private void genshinerc$frozenModelHeadYaw(Player player, CallbackInfoReturnable<Float> callback) {
        Float yaw = FrozenLocalYsmFacing.playerHeadYaw(player);
        if (yaw != null) callback.setReturnValue(yaw);
    }
}
