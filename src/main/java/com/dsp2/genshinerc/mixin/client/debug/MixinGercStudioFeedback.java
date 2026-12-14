package com.dsp2.genshinerc.mixin.client.debug;

import com.dsp2.genshinerc.client.debug.studio.GercCommandWorkspace;
import net.minecraft.client.GuiMessageTag;
import net.minecraft.client.gui.components.ChatComponent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MessageSignature;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ChatComponent.class)
public abstract class MixinGercStudioFeedback {

    @Inject(
            method = "addMessage(Lnet/minecraft/network/chat/Component;Lnet/minecraft/network/chat/MessageSignature;Lnet/minecraft/client/GuiMessageTag;)V",
            at = @At("HEAD"),
            cancellable = true,
            require = 0
    )
    private void genshinerc$studioFeedback(
            Component message,
            MessageSignature signature,
            GuiMessageTag tag,
            CallbackInfo ci
    ) {
        if (!GercCommandWorkspace.executing()) {
            return;
        }

        if (signature != null || message == null) {
            return;
        }

        GercCommandWorkspace.captureFeedback(
                message.getString()
        );

        ci.cancel();
    }
}