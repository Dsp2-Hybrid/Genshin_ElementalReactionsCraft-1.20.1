package com.dsp2.genshinerc.client.render.vfx.lumenfx;

import com.mojang.brigadier.arguments.FloatArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import net.minecraft.client.Minecraft;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterClientCommandsEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.function.Consumer;

@Mod.EventBusSubscriber(
        modid = "genshinerc",
        value = Dist.CLIENT,
        bus = Mod.EventBusSubscriber.Bus.FORGE
)
public final class GercNiagaraLightDynamicsCommands {

    private GercNiagaraLightDynamicsCommands() {
    }

    @SubscribeEvent
    public static void register(
            RegisterClientCommandsEvent event
    ) {
        var root = Commands.literal("gerclightv2")
                .executes(context -> status());

        root.then(
                Commands.literal("on")
                        .executes(context -> {
                            GercNiagaraLights.setEnabled(true);

                            return status();
                        })
        );

        root.then(
                Commands.literal("off")
                        .executes(context -> {
                            GercNiagaraLights.setEnabled(false);

                            return status();
                        })
        );

        root.then(
                toggle(
                        "hdr",
                        GercNiagaraLightDynamics::setHdrEnabled
                )
        );

        root.then(
                toggle(
                        "pulse",
                        GercNiagaraLightDynamics::setPulseEnabled
                )
        );

        root.then(
                toggle(
                        "exposure",
                        GercNiagaraLightDynamics::setExposureEnabled
                )
        );

        root.then(
                toggle(
                        "lod",
                        GercNiagaraLightDynamics::setDistanceEnabled
                )
        );

        root.then(
                Commands.literal("distance")
                        .then(
                                Commands.argument(
                                        "full",
                                        FloatArgumentType.floatArg(
                                                0f,
                                                240f
                                        )
                                ).then(
                                        Commands.argument(
                                                "cutoff",
                                                FloatArgumentType.floatArg(
                                                        1f,
                                                        256f
                                                )
                                        ).executes(context -> {
                                            float full =
                                                    FloatArgumentType.getFloat(
                                                            context,
                                                            "full"
                                                    );

                                            float cutoff =
                                                    FloatArgumentType.getFloat(
                                                            context,
                                                            "cutoff"
                                                    );

                                            if (cutoff <= full) {
                                                return message(
                                                        "cutoff must be greater than full"
                                                );
                                            }

                                            GercNiagaraLightDynamics.setDistances(
                                                    full,
                                                    cutoff
                                            );

                                            return status();
                                        })
                                )
                        )
        );

        root.then(
                Commands.literal("reset")
                        .executes(context -> {
                            GercNiagaraLightDynamics.reset();
                            GercNiagaraLights.setEnabled(true);

                            return status();
                        })
        );

        root.then(
                Commands.literal("sample")
                        .executes(context -> {
                            var sample =
                                    GercNiagaraLightColors.cached(
                                            GercNiagaraRegistry.ELECTRIC_SOURCE
                                    );

                            if (sample == null) {
                                return message("NO_SAMPLE");
                            }

                            return message(
                                    "rgb=" + sample.hex()
                                            + " source=" + sample.origin()
                                            + " confidence=" + sample.confidence()
                                            + " peak=" + sample.hdrPeak()
                                            + " gain="
                                            + GercNiagaraLightDynamics.hdrGain(
                                                    sample.hdrPeak()
                                            )
                            );
                        })
        );

        event.getDispatcher().register(root);
    }

    private static LiteralArgumentBuilder<CommandSourceStack> toggle(
            String name,
            Consumer<Boolean> setter
    ) {
        return Commands.literal(name)
                .then(
                        Commands.literal("on")
                                .executes(context -> {
                                    setter.accept(true);

                                    return status();
                                })
                )
                .then(
                        Commands.literal("off")
                                .executes(context -> {
                                    setter.accept(false);

                                    return status();
                                })
                );
    }

    private static int status() {
        return message(
                GercNiagaraLights.status()
                        + " "
                        + GercNiagaraLightDynamics.status()
        );
    }

    private static int message(String text) {
        Minecraft minecraft = Minecraft.getInstance();

        if (minecraft.player != null) {
            minecraft.player.displayClientMessage(
                    Component.literal(
                            "[GERC-Light-V2] " + text
                    ),
                    false
            );
        }

        return 1;
    }
}
