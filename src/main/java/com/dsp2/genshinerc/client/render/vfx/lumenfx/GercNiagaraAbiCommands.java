package com.dsp2.genshinerc.client.render.vfx.lumenfx;

import net.minecraft.client.Minecraft;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterClientCommandsEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.StringJoiner;

@Mod.EventBusSubscriber(
        modid = "genshinerc",
        value = Dist.CLIENT,
        bus = Mod.EventBusSubscriber.Bus.FORGE
)
public final class GercNiagaraAbiCommands {

    private GercNiagaraAbiCommands() {
    }

    @SubscribeEvent
    public static void register(
            RegisterClientCommandsEvent event
    ) {
        event.getDispatcher().register(
                Commands.literal("gercabi")
                        .executes(context -> message(
                                GercNiagaraAbiRegistry.status()
                        ))
                        .then(
                                Commands.literal("bundles")
                                        .executes(context -> {
                                            StringJoiner result =
                                                    new StringJoiner(" | ");

                                            for (var bundle :
                                                    GercNiagaraAbiRegistry.bundles().values()) {
                                                result.add(
                                                        bundle.source()
                                                                + " count="
                                                                + bundle.pipelines().size()
                                                                + " required="
                                                                + bundle.required()
                                                );
                                            }

                                            return message(result.toString());
                                        })
                        )
                        .then(
                                Commands.literal("revision")
                                        .executes(context -> message(
                                                "runtime="
                                                        + GercNiagaraAbiRegistry.RUNTIME
                                                        + " emitter="
                                                        + GercNiagaraAbiRegistry.UE55_HEAD
                                                        + " utility="
                                                        + GercNiagaraAbiRegistry.UTILITY_HEAD
                                        ))
                        )
        );
    }

    private static int message(String text) {
        Minecraft mc = Minecraft.getInstance();

        if (mc.player != null) {
            mc.player.displayClientMessage(
                    Component.literal("[GERC-ABI] " + text),
                    false
            );
        }

        return 1;
    }
}
