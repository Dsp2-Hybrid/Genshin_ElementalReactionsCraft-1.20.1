package com.dsp2.genshinerc.client.render.vfx.lumenfx;

import com.kltyton.lumenfx.client.render.hdr.HdrPostProcessCoordinator;
import com.mojang.brigadier.arguments.FloatArgumentType;
import net.minecraft.client.Minecraft;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterClientCommandsEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid = "genshinerc", value = Dist.CLIENT)
public final class GercNiagaraHdr {
    @SubscribeEvent
    public static void register(RegisterClientCommandsEvent event) {
        var root = Commands.literal("gerchdr").executes(c -> status());
        root.then(Commands.literal("status").executes(c -> status()));
        root.then(Commands.literal("bloom").then(Commands.argument("value", FloatArgumentType.floatArg(0, 4)).executes(c -> {
            HdrPostProcessCoordinator.setUserBloomScale(FloatArgumentType.getFloat(c, "value"));
            return status();
        })));
        root.then(Commands.literal("exposure").then(Commands.argument("value", FloatArgumentType.floatArg(0.1F, 8)).executes(c -> {
            HdrPostProcessCoordinator.setUserExposureScale(FloatArgumentType.getFloat(c, "value"));
            return status();
        })));
        root.then(Commands.literal("reset").executes(c -> {
            HdrPostProcessCoordinator.setUserBloomScale(1);
            HdrPostProcessCoordinator.setUserExposureScale(1);
            return status();
        }));
        event.getDispatcher().register(root);
    }

    private static int status() {
        var player = Minecraft.getInstance().player;
        if (player != null) {
            player.displayClientMessage(Component.literal("[GERC-HDR] " + HdrPostProcessCoordinator.current()), false);
            player.displayClientMessage(Component.literal("[GERC-HDR] " + HdrPostProcessCoordinator.metrics()), false);
        }
        return 1;
    }
}