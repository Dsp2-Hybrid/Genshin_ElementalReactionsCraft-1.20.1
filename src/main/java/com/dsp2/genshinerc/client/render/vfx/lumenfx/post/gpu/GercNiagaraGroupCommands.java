package com.dsp2.genshinerc.client.render.vfx.lumenfx.post.gpu;

import com.dsp2.genshinerc.client.render.vfx.lumenfx.post.GercNiagaraDrawPlan;
import net.minecraft.client.Minecraft;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.RegisterClientCommandsEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(
        modid = "genshinerc",
        value = Dist.CLIENT,
        bus = Mod.EventBusSubscriber.Bus.FORGE
)
public final class GercNiagaraGroupCommands {

    private GercNiagaraGroupCommands() {
    }

    @SubscribeEvent
    public static void register(
            RegisterClientCommandsEvent event
    ) {
        event.getDispatcher().register(
                Commands.literal("gercgroups")
                        .executes(context -> message(
                                GercNiagaraGroupRouter.status()
                        ))
                        .then(
                                Commands.literal("on")
                                        .executes(context -> {
                                            GercNiagaraGroupRouter.setEnabled(true);

                                            return message(
                                                    GercNiagaraGroupRouter.status()
                                            );
                                        })
                        )
                        .then(
                                Commands.literal("off")
                                        .executes(context -> {
                                            GercNiagaraGroupRouter.setEnabled(false);

                                            return message(
                                                    GercNiagaraGroupRouter.status()
                                            );
                                        })
                        )
                        .then(
                                Commands.literal("reset")
                                        .executes(context -> {
                                            GercNiagaraGroupRouter.reset();
                                            GercNiagaraGpuOwners.resetStatistics();

                                            return message(
                                                    GercNiagaraGroupRouter.status()
                                            );
                                        })
                        )
                        .then(
                                Commands.literal("owners")
                                        .executes(context -> message(
                                                GercNiagaraGpuOwners.status()
                                        ))
                        )
                        .then(
                                Commands.literal("plan")
                                        .executes(context -> message(
                                                GercNiagaraDrawPlan.status()
                                        ))
                        )
        );
    }

    private static int message(String text) {
        Minecraft minecraft = Minecraft.getInstance();

        if (minecraft.player != null) {
            minecraft.player.displayClientMessage(
                    Component.literal(
                            "[GERC-Groups] " + text
                    ),
                    false
            );
        }

        return 1;
    }

    @SubscribeEvent
    public static void logout(
            ClientPlayerNetworkEvent.LoggingOut event
    ) {
        GercNiagaraGroupRouter.reset();
    }
}
