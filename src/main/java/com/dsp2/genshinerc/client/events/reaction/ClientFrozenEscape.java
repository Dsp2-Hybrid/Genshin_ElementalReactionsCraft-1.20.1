package com.dsp2.genshinerc.client.events.reaction;

import com.dsp2.genshinerc.client.render.entity.elereaction.overlay.FrozenSurface;
import com.dsp2.genshinerc.common.network.GenshinercNetwork;
import com.dsp2.genshinerc.common.network.packet.reaction.FrozenEscapePacket;
import net.minecraft.client.Minecraft;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.InputEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.lwjgl.glfw.GLFW;

@Mod.EventBusSubscriber(modid = "genshinerc", value = Dist.CLIENT)
public final class ClientFrozenEscape {
    private static FrozenEscapePacket.State progress = new FrozenEscapePacket.State(0, 0, 0, false);

    private ClientFrozenEscape() {}

    @SubscribeEvent
    public static void press(InputEvent.Key event) {
        if (event.getAction() != GLFW.GLFW_PRESS) return;
        var minecraft = Minecraft.getInstance();
        if (minecraft.player == null || minecraft.screen != null || minecraft.isPaused()
                || !minecraft.player.isAlive() || !FrozenSurface.frozen(minecraft.player)) return;
        if (event.getKey() == GLFW.GLFW_KEY_SPACE || minecraft.options.keyJump.matches(event.getKey(), event.getScanCode())) {
            GenshinercNetwork.CHANNEL.sendToServer(new FrozenEscapePacket.Press());
        }
    }

    public static void apply(FrozenEscapePacket.State state) {
        progress = state;
    }

    public static FrozenEscapePacket.State progress() {
        var level = Minecraft.getInstance().level;
        return progress.count() > 0 && (level == null || level.getGameTime() >= progress.expires())
                ? new FrozenEscapePacket.State(0, 0, 0, false) : progress;
    }

    @SubscribeEvent
    public static void logout(ClientPlayerNetworkEvent.LoggingOut event) {
        progress = new FrozenEscapePacket.State(0, 0, 0, false);
    }
}
