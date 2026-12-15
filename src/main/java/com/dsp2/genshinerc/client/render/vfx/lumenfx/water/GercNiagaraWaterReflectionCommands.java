package com.dsp2.genshinerc.client.render.vfx.lumenfx.water;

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
public final class GercNiagaraWaterReflectionCommands {

    private GercNiagaraWaterReflectionCommands() {
    }

    @SubscribeEvent
    public static void register(RegisterClientCommandsEvent event) {
        var root = Commands.literal("gercreflect")
                .executes(context -> status());

        root.then(Commands.literal("on").executes(context -> {
            GercNiagaraWaterSettings.setEnabled(true);
            GercNiagaraWaterReflection.setEnabled(true);
            return status();
        }));

        root.then(Commands.literal("off").executes(context -> {
            GercNiagaraWaterReflection.setEnabled(false);
            return status();
        }));

        root.then(Commands.literal("reset").executes(context -> {
            GercNiagaraWaterReflection.reset();
            return status();
        }));

        root.then(parameter("strength", 0f, 2f));
        root.then(parameter("distance", 4f, 48f));
        root.then(parameter("wave", 0f, 0.12f));
        root.then(parameter("roughness", 0f, 1f));
        root.then(parameter("tolerance", 0.01f, 0.4f));
        root.then(parameter("passes", 1f, 4f));
        root.then(parameter("debug", 0f, 3f));

        event.getDispatcher().register(root);
    }

    private static LiteralArgumentBuilder<CommandSourceStack> parameter(
            String key,
            float minimum,
            float maximum
    ) {
        return Commands.literal(key)
                .then(
                        Commands.argument(
                                "value",
                                FloatArgumentType.floatArg(minimum, maximum)
                        ).executes(context -> {
                            GercNiagaraWaterReflection.set(
                                    key,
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
                            "[GERC-Reflection] "
                                    + GercNiagaraWaterReflection.status()
                    ),
                    false
            );
        }

        return 1;
    }
}
