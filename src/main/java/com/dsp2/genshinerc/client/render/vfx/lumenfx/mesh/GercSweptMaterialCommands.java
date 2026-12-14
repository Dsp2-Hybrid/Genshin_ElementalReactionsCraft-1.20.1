package com.dsp2.genshinerc.client.render.vfx.lumenfx.mesh;

import com.dsp2.genshinerc.client.render.vfx.lumenfx.GercSweptMesh;
import com.mojang.brigadier.arguments.FloatArgumentType;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.logging.LogUtils;
import net.minecraft.client.Minecraft;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterClientCommandsEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.slf4j.Logger;

@Mod.EventBusSubscriber(
        modid = "genshinerc",
        value = Dist.CLIENT,
        bus = Mod.EventBusSubscriber.Bus.FORGE
)
public final class GercSweptMaterialCommands {

    private static final Logger LOGGER = LogUtils.getLogger();

    private GercSweptMaterialCommands() {
    }

    @SubscribeEvent
    public static void register(
            RegisterClientCommandsEvent event
    ) {
        var root = Commands.literal("gercmaterial")
                .executes(context -> status());

        root.then(
                Commands.literal("status")
                        .executes(context -> status())
        );

        root.then(
                Commands.literal("on")
                        .executes(context -> {
                            GercSweptMaterial.setEnabled(true);

                            return status();
                        })
        );

        root.then(
                Commands.literal("off")
                        .executes(context -> {
                            GercSweptMaterial.setEnabled(false);

                            return status();
                        })
        );

        root.then(
                Commands.literal("reset")
                        .executes(context -> {
                            GercSweptMaterial.reset();

                            return status();
                        })
        );

        root.then(
                Commands.literal("preview")
                        .executes(context -> {
                            GercSweptMaterial.setEnabled(true);

                            GercSweptMesh.setMode(
                                    GercSweptMesh.Mode.RIBBON
                            );

                            return status();
                        })
        );

        root.then(
                Commands.literal("alternate")
                        .executes(context -> {
                            GercSweptMaterial.setEnabled(true);

                            GercSweptMesh.setMode(
                                    GercSweptMesh.Mode.RIBBON_ALT
                            );

                            return status();
                        })
        );

        root.then(
                Commands.literal("stop")
                        .executes(context -> {
                            GercSweptMesh.setMode(
                                    GercSweptMesh.Mode.OFF
                            );

                            return status();
                        })
        );

        var preset = Commands.literal("preset");

        for (String name : GercSweptMaterial.presets()) {
            preset.then(
                    Commands.literal(name)
                            .executes(context -> {
                                GercSweptMaterial.preset(name);

                                return status();
                            })
            );
        }

        root.then(preset);

        var parameters = Commands.literal("set");

        for (GercSweptMaterial.Param parameter
                : GercSweptMaterial.Param.values()) {
            parameters.then(
                    Commands.literal(parameter.key())
                            .then(
                                    Commands.argument(
                                            "value",
                                            FloatArgumentType.floatArg(
                                                    parameter.minimum(),
                                                    parameter.maximum()
                                            )
                                    ).executes(context -> {
                                        float value =
                                                FloatArgumentType.getFloat(
                                                        context,
                                                        "value"
                                                );

                                        GercSweptMaterial.set(
                                                parameter,
                                                value
                                        );

                                        return message(
                                                parameter.key()
                                                        + "="
                                                        + value
                                        );
                                    })
                            )
            );
        }

        root.then(parameters);

        var color = Commands.literal("color");

        for (String name : new String[]{
                "root",
                "tip",
                "core"
        }) {
            color.then(
                    Commands.literal(name)
                            .then(
                                    Commands.argument(
                                            "red",
                                            IntegerArgumentType.integer(0, 255)
                                    ).then(
                                            Commands.argument(
                                                    "green",
                                                    IntegerArgumentType.integer(0, 255)
                                            ).then(
                                                    Commands.argument(
                                                            "blue",
                                                            IntegerArgumentType.integer(0, 255)
                                                    ).executes(context ->
                                                            setColor(
                                                                    name,
                                                                    context
                                                            )
                                                    )
                                            )
                                    )
                            )
            );
        }

        root.then(color);

        root.then(
                Commands.literal("opacity")
                        .then(
                                Commands.argument(
                                        "value",
                                        FloatArgumentType.floatArg(0f, 1f)
                                ).executes(context -> {
                                    float value =
                                            FloatArgumentType.getFloat(
                                                    context,
                                                    "value"
                                            );

                                    GercSweptMesh.setOpacity(value);

                                    return message(
                                            "opacity=" + value
                                    );
                                })
                        )
        );

        event.getDispatcher().register(root);
    }

    private static int setColor(
            String name,
            com.mojang.brigadier.context.CommandContext<CommandSourceStack> context
    ) {
        int red = IntegerArgumentType.getInteger(
                context,
                "red"
        );

        int green = IntegerArgumentType.getInteger(
                context,
                "green"
        );

        int blue = IntegerArgumentType.getInteger(
                context,
                "blue"
        );

        int rgb = red << 16 | green << 8 | blue;

        var profile = GercSweptMaterial.current();

        switch (name) {
            case "root" -> GercSweptMaterial.setColors(
                    rgb,
                    profile.tip(),
                    profile.core()
            );

            case "tip" -> GercSweptMaterial.setColors(
                    profile.root(),
                    rgb,
                    profile.core()
            );

            case "core" -> GercSweptMaterial.setColors(
                    profile.root(),
                    profile.tip(),
                    rgb
            );

            default -> {
                return 0;
            }
        }

        return message(
                name + "=" + String.format("#%06X", rgb)
        );
    }

    private static int status() {
        message(GercSweptMaterial.status());

        return message(GercSweptMesh.status());
    }

    private static int message(String value) {
        String text = "[GERC-MeshMaterial] " + value;

        LOGGER.info(text);

        Minecraft minecraft = Minecraft.getInstance();

        if (minecraft.player != null) {
            minecraft.player.displayClientMessage(
                    Component.literal(text),
                    false
            );
        }

        return 1;
    }
}
