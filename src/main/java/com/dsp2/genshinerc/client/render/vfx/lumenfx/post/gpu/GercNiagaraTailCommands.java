package com.dsp2.genshinerc.client.render.vfx.lumenfx.post.gpu;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import net.minecraft.client.Minecraft;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterClientCommandsEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(
        modid = "genshinerc",
        value = Dist.CLIENT,
        bus = Mod.EventBusSubscriber.Bus.FORGE
)
public final class GercNiagaraTailCommands {

    private GercNiagaraTailCommands() {
    }

    @SubscribeEvent
    public static void register(
            RegisterClientCommandsEvent event
    ) {
        var root = Commands.literal("gerctails")
                .executes(context -> status());

        root.then(
                Commands.literal("on")
                        .executes(context -> {
                            GercNiagaraTailProfiles.setEnabled(
                                    true
                            );

                            return status();
                        })
        );

        root.then(
                Commands.literal("off")
                        .executes(context -> {
                            GercNiagaraTailProfiles.setEnabled(
                                    false
                            );

                            return status();
                        })
        );

        root.then(
                Commands.literal("hold")
                        .then(
                                Commands.argument(
                                        "milliseconds",
                                        IntegerArgumentType.integer(
                                                0,
                                                1000
                                        )
                                ).executes(context -> {
                                    GercNiagaraTailProfiles.setHoldMilliseconds(
                                            IntegerArgumentType.getInteger(
                                                    context,
                                                    "milliseconds"
                                            )
                                    );

                                    return status();
                                })
                        )
        );

        root.then(
                Commands.literal("clear")
                        .executes(context -> {
                            GercNiagaraTailProfiles.clear();

                            return status();
                        })
        );

        root.then(
                Commands.literal("reset")
                        .executes(context -> {
                            GercNiagaraTailProfiles.reset();

                            return status();
                        })
        );

        event.getDispatcher().register(root);
    }

    private static int status() {
        Minecraft minecraft =
                Minecraft.getInstance();

        if (minecraft.player != null) {
            minecraft.player.displayClientMessage(
                    Component.literal(
                            "[GERC-Niagara-Tails] "
                                    + GercNiagaraTailProfiles.status()
                    ),
                    false
            );
        }

        return 1;
    }
}
