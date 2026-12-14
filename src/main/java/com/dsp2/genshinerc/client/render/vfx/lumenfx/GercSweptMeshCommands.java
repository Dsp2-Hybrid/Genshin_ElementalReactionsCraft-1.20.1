package com.dsp2.genshinerc.client.render.vfx.lumenfx;

import com.mojang.brigadier.arguments.FloatArgumentType;
import com.mojang.logging.LogUtils;
import net.minecraft.client.Minecraft;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterClientCommandsEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.Locale;

@Mod.EventBusSubscriber(
        modid = "genshinerc",
        value = Dist.CLIENT,
        bus = Mod.EventBusSubscriber.Bus.FORGE
)
public final class GercSweptMeshCommands {

    private GercSweptMeshCommands() {
    }

    @SubscribeEvent
    public static void register(
            RegisterClientCommandsEvent event
    ) {
        var root = Commands.literal("gercmesh")
                .executes(context -> status());

        for (GercSweptMesh.Mode mode : GercSweptMesh.Mode.values()) {
            root.then(
                    Commands.literal(
                            mode.name().toLowerCase(Locale.ROOT)
                    ).executes(context -> {
                        GercSweptMesh.setMode(mode);
                        return status();
                    })
            );
        }

        root.then(
                Commands.literal("status")
                        .executes(context -> status())
        );

        root.then(
                Commands.literal("opacity")
                        .then(
                                Commands.argument(
                                                "value",
                                                FloatArgumentType.floatArg(
                                                        0.0F,
                                                        1.0F
                                                )
                                        )
                                        .executes(context -> {
                                            GercSweptMesh.setOpacity(
                                                    FloatArgumentType.getFloat(
                                                            context,
                                                            "value"
                                                    )
                                            );

                                            return status();
                                        })
                        )
        );

        root.then(
                Commands.literal("range")
                        .then(
                                Commands.argument(
                                                "base",
                                                FloatArgumentType.floatArg(
                                                        -1.0F,
                                                        2.0F
                                                )
                                        )
                                        .then(
                                                Commands.argument(
                                                                "tip",
                                                                FloatArgumentType.floatArg(
                                                                        -1.0F,
                                                                        3.0F
                                                                )
                                                        )
                                                        .executes(context -> {
                                                            float base =
                                                                    FloatArgumentType.getFloat(
                                                                            context,
                                                                            "base"
                                                                    );

                                                            float tip =
                                                                    FloatArgumentType.getFloat(
                                                                            context,
                                                                            "tip"
                                                                    );

                                                            if (tip <= base) {
                                                                message("Tip must be greater than base.");
                                                                return 0;
                                                            }

                                                            GercSweptMesh.setRange(
                                                                    base,
                                                                    tip
                                                            );

                                                            return status();
                                                        })
                                        )
                        )
        );

        event.getDispatcher().register(root);
    }

    private static int status() {
        message(GercSweptMesh.status());
        return 1;
    }

    private static void message(String message) {
        var player = Minecraft.getInstance().player;

        if (player != null) {
            player.displayClientMessage(
                    Component.literal("[GERC-Mesh] " + message),
                    false
            );
        }

        LogUtils.getLogger().info(
                "[GERC-SweptMesh] {}",
                message
        );
    }
}