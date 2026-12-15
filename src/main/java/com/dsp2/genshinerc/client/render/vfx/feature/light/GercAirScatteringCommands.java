package com.dsp2.genshinerc.client.render.vfx.feature.light;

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

@Mod.EventBusSubscriber(
        modid = "genshinerc",
        value = Dist.CLIENT,
        bus = Mod.EventBusSubscriber.Bus.FORGE
)
public final class GercAirScatteringCommands {

    private GercAirScatteringCommands() {
    }

    @SubscribeEvent
    public static void register(RegisterClientCommandsEvent event) {
        var root = Commands.literal("gercair")
                .executes(context -> status());

        root.then(Commands.literal("on").executes(context -> {
            GercLocalAirScattering.setEnabled(true);
            return status();
        }));

        root.then(Commands.literal("off").executes(context -> {
            GercLocalAirScattering.setEnabled(false);
            return status();
        }));

        root.then(parameter("density", 0f, 0.65f));
        root.then(parameter("rain", 0f, 2f));
        root.then(parameter("daylight", 0f, 1f));
        root.then(parameter("distance", 4f, 128f));

        root.then(
                Commands.literal("shaderpack")
                        .then(Commands.literal("on").executes(context -> {
                            GercLocalAirScattering.setShaderpackEnabled(true);
                            return status();
                        }))
                        .then(Commands.literal("off").executes(context -> {
                            GercLocalAirScattering.setShaderpackEnabled(false);
                            return status();
                        }))
        );

        root.then(Commands.literal("reset").executes(context -> {
            GercLocalAirScattering.reset();
            return status();
        }));

        event.getDispatcher().register(root);
    }

    private static LiteralArgumentBuilder<CommandSourceStack> parameter(
            String name,
            float min,
            float max
    ) {
        return Commands.literal(name)
                .then(
                        Commands.argument(
                                "value",
                                FloatArgumentType.floatArg(min, max)
                        ).executes(context -> {
                            GercLocalAirScattering.set(
                                    name,
                                    FloatArgumentType.getFloat(context, "value")
                            );

                            return status();
                        })
                );
    }

    private static int status() {
        Minecraft mc = Minecraft.getInstance();

        if (mc.player != null) {
            mc.player.displayClientMessage(
                    Component.literal(
                            "[GERC-Air] "
                                    + GercLocalAirScattering.status()
                    ),
                    false
            );
        }

        return 1;
    }
}
