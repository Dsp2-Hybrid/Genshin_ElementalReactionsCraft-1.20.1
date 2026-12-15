package com.dsp2.genshinerc.client.render.vfx.lumenfx.water;

import com.dsp2.genshinerc.client.render.vfx.feature.light.AaapLightRenderer;
import com.mojang.brigadier.arguments.FloatArgumentType;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import net.minecraft.client.Minecraft;
import net.minecraft.commands.CommandSourceStack;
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
public final class GercNiagaraWaterCommands {

    private GercNiagaraWaterCommands() {
    }

    @SubscribeEvent
    public static void register(
            RegisterClientCommandsEvent event
    ) {
        var root = Commands.literal("gercwater")
                .executes(context -> status());

        root.then(
                Commands.literal("on")
                        .executes(context -> {
                            GercNiagaraWaterSettings.setEnabled(true);

                            return status();
                        })
        );

        root.then(
                Commands.literal("off")
                        .executes(context -> {
                            GercNiagaraWaterSettings.setEnabled(false);
                            GercNiagaraWaterSurfaceGeometry.clear();

                            return status();
                        })
        );

        root.then(toggle("specular"));
        root.then(toggle("reflection"));
        root.then(toggle("waves"));

        root.then(
                parameter("strength", 0f, 4f)
        );

        root.then(
                parameter("reflectionStrength", 0f, 4f)
        );

        root.then(
                parameter("roughness", 0.04f, 1f)
        );

        root.then(
                parameter("waveAmplitude", 0f, 0.25f)
        );

        root.then(
                parameter("waveSpeed", 0f, 8f)
        );

        root.then(
                parameter("distance", 4f, 48f)
        );

        root.then(
                parameter("depthTolerance", 0.005f, 0.5f)
        );

        root.then(
                parameter("lights", 1f, 8f)
        );

        root.then(
                parameter("surfaces", 16f, 1024f)
        );

        root.then(
                Commands.literal("debug")
                        .then(
                                Commands.argument(
                                        "mode",
                                        IntegerArgumentType.integer(
                                                0,
                                                3
                                        )
                                ).executes(context -> {
                                    GercNiagaraWaterSettings.debug(
                                            IntegerArgumentType.getInteger(
                                                    context,
                                                    "mode"
                                            )
                                    );

                                    return status();
                                })
                        )
        );

        root.then(
                Commands.literal("cache")
                        .executes(context -> message(
                                GercNiagaraWaterCache.status()
                        ))
        );

        root.then(
                Commands.literal("clear")
                        .executes(context -> {
                            GercNiagaraWaterCache.clear();
                            GercNiagaraWaterSurfaceGeometry.clear();

                            return status();
                        })
        );

        root.then(
                Commands.literal("reset")
                        .executes(context -> {
                            GercNiagaraWaterSettings.reset();

                            GercNiagaraWaterCache.clear();

                            GercNiagaraWaterSurfaceGeometry.clear();

                            AaapLightRenderer.resetWaterProgram();

                            return status();
                        })
        );

        event.getDispatcher().register(root);
    }

    private static LiteralArgumentBuilder<CommandSourceStack> toggle(
            String name
    ) {
        return Commands.literal(name)
                .then(
                        Commands.literal("on")
                                .executes(context -> {
                                    GercNiagaraWaterSettings.setToggle(
                                            name,
                                            true
                                    );

                                    return status();
                                })
                )
                .then(
                        Commands.literal("off")
                                .executes(context -> {
                                    GercNiagaraWaterSettings.setToggle(
                                            name,
                                            false
                                    );

                                    return status();
                                })
                );
    }

    private static LiteralArgumentBuilder<CommandSourceStack> parameter(
            String name,
            float minimum,
            float maximum
    ) {
        return Commands.literal(name)
                .then(
                        Commands.argument(
                                "value",
                                FloatArgumentType.floatArg(
                                        minimum,
                                        maximum
                                )
                        ).executes(context -> {
                            GercNiagaraWaterSettings.set(
                                    name,
                                    FloatArgumentType.getFloat(
                                            context,
                                            "value"
                                    )
                            );

                            return status();
                        })
                );
    }

    private static int status() {
        return message(
                GercNiagaraWaterSettings.status()
        );
    }

    private static int message(String text) {
        Minecraft minecraft = Minecraft.getInstance();

        if (minecraft.player != null) {
            minecraft.player.displayClientMessage(
                    Component.literal(
                            "[GERC-Water] " + text
                    ),
                    false
            );
        }

        return 1;
    }
}
