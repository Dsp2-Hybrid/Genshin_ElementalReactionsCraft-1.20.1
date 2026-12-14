package com.dsp2.genshinerc.client.render.vfx.manager.layer;

import com.dsp2.genshinerc.client.render.vfx.lumenfx.GercNiagaraLights;
import com.dsp2.genshinerc.client.render.vfx.lumenfx.GercNiagaraRegistry;
import com.dsp2.genshinerc.client.render.vfx.lumenfx.GercNiagaraRuntime;
import com.dsp2.genshinerc.client.render.vfx.lumenfx.GercNiagaraTrails;
import com.dsp2.genshinerc.client.render.vfx.lumenfx.GercSweptMesh;

import com.mojang.logging.LogUtils;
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
public final class GercVfxLayerCommands {

    private GercVfxLayerCommands() {
    }

    @SubscribeEvent
    public static void register(
            RegisterClientCommandsEvent event
    ) {
        var root = Commands.literal("gerclayer")
                .executes(context -> status());

        var solo = Commands.literal("solo");

        for (var layer : GercVfxLayers.Layer.values()) {
            String name = GercVfxLayers.name(layer);

            root.then(
                    Commands.literal(name)
                            .executes(context -> {
                                GercVfxLayers.toggle(layer);
                                return summary();
                            })
                            .then(
                                    Commands.literal("on")
                                            .executes(context -> {
                                                GercVfxLayers.set(layer, true);
                                                return summary();
                                            })
                            )
                            .then(
                                    Commands.literal("off")
                                            .executes(context -> {
                                                GercVfxLayers.set(layer, false);
                                                return summary();
                                            })
                            )
                            .then(
                                    Commands.literal("toggle")
                                            .executes(context -> {
                                                GercVfxLayers.toggle(layer);
                                                return summary();
                                            })
                            )
                            .then(
                                    Commands.literal("solo")
                                            .executes(context -> {
                                                GercVfxLayers.solo(layer);
                                                return summary();
                                            })
                            )
            );

            solo.then(
                    Commands.literal(name)
                            .executes(context -> {
                                GercVfxLayers.solo(layer);
                                return summary();
                            })
            );
        }

        root.then(solo);

        root.then(
                Commands.literal("all")
                        .executes(context -> {
                            GercVfxLayers.all();
                            return summary();
                        })
        );

        root.then(
                Commands.literal("none")
                        .executes(context -> {
                            GercVfxLayers.none();
                            return summary();
                        })
        );

        root.then(
                Commands.literal("classic")
                        .executes(context -> {
                            GercVfxLayers.classic();
                            return summary();
                        })
        );

        root.then(
                Commands.literal("hybrid")
                        .executes(context -> {
                            GercVfxLayers.hybrid();
                            return summary();
                        })
        );

        root.then(
                Commands.literal("reset")
                        .executes(context -> {
                            GercVfxLayers.reset();
                            return summary();
                        })
        );

        root.then(
                Commands.literal("status")
                        .executes(context -> status())
        );

        root.then(
                Commands.literal("light")
                        .then(
                                Commands.literal("on")
                                        .executes(context -> {
                                            GercNiagaraLights.setEnabled(true);
                                            return summary();
                                        })
                        )
                        .then(
                                Commands.literal("off")
                                        .executes(context -> {
                                            GercNiagaraLights.setEnabled(false);
                                            return summary();
                                        })
                        )
        );

        event.getDispatcher().register(root);
    }

    private static int summary() {
        message(GercVfxLayers.status());
        message(GercVfxLayers.modes());
        return 1;
    }

    private static int status() {
        summary();

        message(GercVfxLayers.statistics());
        message(GercNiagaraTrails.statistics());
        message(GercSweptMesh.status());

        return 1;
    }

    private static void message(String text) {
        var player = Minecraft.getInstance().player;

        if (player != null) {
            player.displayClientMessage(
                    Component.literal("[GERC-Layer] " + text),
                    false
            );
        }

        LogUtils.getLogger().info(
                "[GERC-Layers] {}",
                text
        );
    }
}
