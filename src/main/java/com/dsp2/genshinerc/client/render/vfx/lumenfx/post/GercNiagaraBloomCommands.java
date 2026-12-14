package com.dsp2.genshinerc.client.render.vfx.lumenfx.post;

import com.mojang.brigadier.arguments.FloatArgumentType;
import com.mojang.logging.LogUtils;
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
public final class GercNiagaraBloomCommands {

    private GercNiagaraBloomCommands() {
    }

    @SubscribeEvent
    public static void register(
            RegisterClientCommandsEvent event
    ) {
        var root = Commands.literal("gercbloom")
                .executes(context -> status());

        root.then(
                Commands.literal("on")
                        .executes(context -> {
                            GercNiagaraBloom.setEnabled(true);
                            return status();
                        })
        );

        root.then(
                Commands.literal("off")
                        .executes(context -> {
                            GercNiagaraBloom.setEnabled(false);
                            return status();
                        })
        );

        root.then(
                Commands.literal("status")
                        .executes(context -> status())
        );

        root.then(
                Commands.literal("reset")
                        .executes(context -> {
                            GercNiagaraBloom.reset();
                            return status();
                        })
        );

        root.then(
                Commands.literal("reload")
                        .executes(context -> {
                            GercNiagaraBloom.release();
                            GercNiagaraBloom.setEnabled(true);

                            message("Shader resources released.");

                            return status();
                        })
        );

        root.then(
                Commands.literal("electric")
                        .executes(context -> {
                            GercNiagaraBloom.reset();

                            GercNiagaraBloom.set("intensity", 1.55F);
                            GercNiagaraBloom.set("threshold", 0.32F);
                            GercNiagaraBloom.set("radius", 1.25F);
                            GercNiagaraBloom.set("scatter", 1.10F);

                            GercNiagaraBloom.set("red", 1.0F);
                            GercNiagaraBloom.set("green", 0.88F);
                            GercNiagaraBloom.set("blue", 0.68F);

                            GercNiagaraBloom.setEnabled(true);

                            return status();
                        })
        );

        root.then(
                Commands.literal("strong")
                        .executes(context -> {
                            GercNiagaraBloom.reset();

                            GercNiagaraBloom.set("intensity", 2.6F);
                            GercNiagaraBloom.set("threshold", 0.25F);
                            GercNiagaraBloom.set("radius", 1.5F);
                            GercNiagaraBloom.set("scatter", 1.4F);

                            GercNiagaraBloom.setEnabled(true);

                            return status();
                        })
        );

        root.then(
                Commands.literal("soft")
                        .executes(context -> {
                            GercNiagaraBloom.reset();

                            GercNiagaraBloom.set("intensity", 0.75F);
                            GercNiagaraBloom.set("threshold", 0.42F);
                            GercNiagaraBloom.set("radius", 1.2F);
                            GercNiagaraBloom.set("scatter", 0.8F);

                            GercNiagaraBloom.setEnabled(true);

                            return status();
                        })
        );

        String[] parameters = {
                "intensity",
                "threshold",
                "knee",
                "radius",
                "scatter",
                "saturation",
                "limit",
                "anamorphic",
                "red",
                "green",
                "blue"
        };

        for (String parameter : parameters) {
            root.then(
                    Commands.literal(parameter)
                            .then(
                                    Commands.argument(
                                                    "value",
                                                    FloatArgumentType.floatArg(
                                                            0.0F,
                                                            64.0F
                                                    )
                                            )
                                            .executes(context -> {
                                                float value =
                                                        FloatArgumentType.getFloat(
                                                                context,
                                                                "value"
                                                        );

                                                GercNiagaraBloom.set(
                                                        parameter,
                                                        value
                                                );

                                                return status();
                                            })
                            )
            );
        }

        var debug = Commands.literal("debug");

        String[] modes = {
                "off",
                "glow",
                "near",
                "far"
        };

        for (int i = 0; i < modes.length; i++) {
            int mode = i;

            debug.then(
                    Commands.literal(modes[i])
                            .executes(context -> {
                                GercNiagaraBloom.debug(mode);

                                if (mode != 0) {
                                    GercNiagaraBloom.setEnabled(
                                            true
                                    );
                                }

                                return status();
                            })
            );
        }

        root.then(debug);

        event.getDispatcher().register(root);
    }

    @SubscribeEvent
    public static void logout(
            ClientPlayerNetworkEvent.LoggingOut event
    ) {
        GercNiagaraBloom.release();
    }

    private static int status() {
        message(GercNiagaraBloom.status());
        message(GercNiagaraBloom.parameters());

        return 1;
    }

    private static void message(String text) {
        var player = Minecraft.getInstance().player;

        if (player != null) {
            player.displayClientMessage(
                    Component.literal("[GERC-Bloom] " + text),
                    false
            );
        }

        LogUtils.getLogger().info(
                "[GERC-Bloom] {}",
                text
        );
    }
}