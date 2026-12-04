package com.dsp2.genshinerc.mixin.client.render;

import com.dsp2.genshinerc.client.render.entity.elereaction.overlay.FrozenSurface;
import com.mojang.blaze3d.Blaze3D;
import net.minecraft.client.Minecraft;
import net.minecraft.client.MouseHandler;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.SmoothDouble;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = MouseHandler.class, priority = 2000)
public abstract class MixinFrozenYsmMouse {
    @Shadow(aliases = "f_91507_", remap = false)
    private double xpos;

    @Shadow(aliases = "f_91508_", remap = false)
    private double ypos;

    @Shadow(aliases = "f_91511_", remap = false)
    private boolean ignoreFirstMove;

    @Shadow(aliases = "f_91514_", remap = false)
    @Final
    private SmoothDouble smoothTurnX;

    @Shadow(aliases = "f_91515_", remap = false)
    @Final
    private SmoothDouble smoothTurnY;

    @Shadow(aliases = "f_91516_", remap = false)
    private double accumulatedDX;

    @Shadow(aliases = "f_91517_", remap = false)
    private double accumulatedDY;

    @Shadow(aliases = "f_91519_", remap = false)
    private double lastMouseEventTime;

    @Inject(method = "/^(?:onMove|m_91561_)$/", at = @At("HEAD"),
            cancellable = true, require = 1, allow = 1, remap = false)
    private void genshinerc$discardFrozenCursorDelta(long window, double x, double y, CallbackInfo callback) {
        Minecraft minecraft = Minecraft.getInstance();
        if (window != minecraft.getWindow().getWindow() || !genshinerc$hasFrozenMouseLook(minecraft)) {
            return;
        }

        xpos = x;
        ypos = y;
        ignoreFirstMove = false;
        genshinerc$clearPendingTurn();
        callback.cancel();
    }

    @Inject(method = "/^(?:turnPlayer|m_91523_)$/", at = @At("HEAD"),
            cancellable = true, require = 1, allow = 1, remap = false)
    private void genshinerc$blockFrozenMouseLook(CallbackInfo callback) {
        Minecraft minecraft = Minecraft.getInstance();
        if (!genshinerc$hasFrozenMouseLook(minecraft)) {
            return;
        }

        lastMouseEventTime = Blaze3D.getTime();
        genshinerc$clearPendingTurn();
        callback.cancel();
    }

    @Unique
    private void genshinerc$clearPendingTurn() {
        accumulatedDX = 0.0D;
        accumulatedDY = 0.0D;
        smoothTurnX.reset();
        smoothTurnY.reset();
    }

    @Unique
    private static boolean genshinerc$hasFrozenMouseLook(Minecraft minecraft) {
        LocalPlayer player = minecraft.player;
        return player != null
                && player.level() == minecraft.level
                && minecraft.getCameraEntity() == player
                && !minecraft.options.getCameraType().isFirstPerson()
                && !player.isSpectator()
                && !player.isSleeping()
                && minecraft.screen == null
                && minecraft.getOverlay() == null
                && minecraft.isWindowActive()
                && minecraft.mouseHandler.isMouseGrabbed()
                && FrozenSurface.frozen(player);
    }
}
