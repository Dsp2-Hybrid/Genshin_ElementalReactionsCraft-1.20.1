package com.dsp2.genshinerc.client.render.vfx.lumenfx.mesh;

import com.mojang.brigadier.arguments.FloatArgumentType;
import com.mojang.logging.LogUtils;
import net.minecraft.client.Minecraft;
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
public final class GercSweptGlowCommands {

    private static final Logger LOGGER =
            LogUtils.getLogger();

    private GercSweptGlowCommands() {
    }

    @SubscribeEvent
    public static void register(
            RegisterClientCommandsEvent event
    ) {
        var root = Commands.literal("gercmeshglow")
                .executes(context -> status());

        root.then(
                Commands.literal("on")
                        .executes(context -> {
                            GercSweptGlow.setEnabled(true);

                            return status();
                        })
        );

        root.then(
                Commands.literal("off")
                        .executes(context -> {
                            GercSweptGlow.setEnabled(false);

                            GercSweptGlow.reload();

                            return status();
                        })
        );

        root.then(
                Commands.literal("reset")
                        .executes(context -> {
                            GercSweptGlow.reset();

                            return status();
                        })
        );

        root.then(
                Commands.literal("status")
                        .executes(context -> status())
        );

        root.then(
                Commands.literal("reload")
                        .executes(context -> {
                            GercSweptGlow.reload();

                            return status();
                        })
        );

        var values = Commands.literal("set");

        for (GercSweptGlow.Param parameter
                : GercSweptGlow.Param.values()) {

            values.then(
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

                                        GercSweptGlow.set(
                                                parameter,
                                                value
                                        );

                                        return message(
                                                parameter.key()
                                                        + "="
                                                        + GercSweptGlow.current()
                                                        .get(parameter)
                                        );
                                    })
                            )
            );
        }

        root.then(values);

        var presets = Commands.literal("preset");

        presets.then(
                Commands.literal("soft")
                        .executes(context -> {
                            GercSweptGlow.use(
                                    GercSweptGlow.builder()
                                            .intensity(0.58f)
                                            .radius(1.65f)
                                            .threshold(0.28f)
                                            .with(
                                                    GercSweptGlow.Param.ITERATIONS,
                                                    3f
                                            )
                            );

                            return status();
                        })
        );

        presets.then(
                Commands.literal("sharp")
                        .executes(context -> {
                            GercSweptGlow.use(
                                    GercSweptGlow.builder()
                                            .intensity(0.95f)
                                            .radius(0.62f)
                                            .threshold(0.55f)
                                            .with(
                                                    GercSweptGlow.Param.ITERATIONS,
                                                    1f
                                            )
                            );

                            return status();
                        })
        );

        presets.then(
                Commands.literal("cinematic")
                        .executes(context -> {
                            GercSweptGlow.use(
                                    GercSweptGlow.builder()
                                            .intensity(0.85f)
                                            .radius(1.8f)
                                            .threshold(0.4f)
                                            .with(
                                                    GercSweptGlow.Param.ITERATIONS,
                                                    3f
                                            )
                                            .with(
                                                    GercSweptGlow.Param.PROTECTION,
                                                    0.82f
                                            )
                            );

                            return status();
                        })
        );

        presets.then(
                Commands.literal("energy")
                        .executes(context -> {
                            GercSweptGlow.use(
                                    GercSweptGlow.builder()
                                            .intensity(1.35f)
                                            .radius(1.15f)
                                            .threshold(0.25f)
                                            .with(
                                                    GercSweptGlow.Param.SATURATION,
                                                    1.3f
                                            )
                            );

                            return status();
                        })
        );

        presets.then(
                Commands.literal("low")
                        .executes(context -> {
                            GercSweptGlow.use(
                                    GercSweptGlow.builder()
                                            .intensity(0.7f)
                                            .radius(1f)
                                            .threshold(0.4f)
                                            .with(
                                                    GercSweptGlow.Param.ITERATIONS,
                                                    1f
                                            )
                            );

                            return status();
                        })
        );

        root.then(presets);

        event.getDispatcher().register(root);
    }

    private static int status() {
        return message(
                GercSweptGlow.status()
        );
    }

    private static int message(String value) {
        String text = "[GERC-MeshGlow] " + value;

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
