package com.dsp2.genshinerc.client.render.vfx.lumenfx.post;

import com.dsp2.genshinerc.client.render.vfx.lumenfx.GercNiagaraNativeLights;
import com.dsp2.genshinerc.client.render.vfx.lumenfx.post.gpu.GercNiagaraLayerPool;
import com.dsp2.genshinerc.client.render.vfx.lumenfx.post.gpu.GercNiagaraRenderReceipts;
import com.mojang.brigadier.arguments.IntegerArgumentType;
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
public final class GercNiagaraIntegrationCommands {

    private GercNiagaraIntegrationCommands() {
    }

    @SubscribeEvent
    public static void register(
            RegisterClientCommandsEvent event
    ) {
        var root = Commands.literal("gerchdr")
                .executes(context -> message(
                        GercNiagaraScenePolicy.status()
                ));

        root.then(
                Commands.literal("scene")
                        .executes(context -> message(
                                GercNiagaraScenePolicy.status()
                        ))
        );

        root.then(
                Commands.literal("receipts")
                        .executes(context -> message(
                                GercNiagaraRenderReceipts.status()
                        ))
        );

        root.then(
                Commands.literal("layer")
                        .executes(context -> message(
                                GercNiagaraLayerPool.status()
                        ))
                        .then(
                                Commands.literal("budget")
                                        .then(
                                                Commands.argument(
                                                        "mib",
                                                        IntegerArgumentType.integer(
                                                                8,
                                                                512
                                                        )
                                                ).executes(context -> {
                                                    int budget =
                                                            IntegerArgumentType.getInteger(
                                                                    context,
                                                                    "mib"
                                                            );

                                                    GercNiagaraLayerPool.setBudgetMiB(
                                                            budget
                                                    );

                                                    return message(
                                                            GercNiagaraLayerPool.status()
                                                    );
                                                })
                                        )
                        )
        );

        root.then(
                Commands.literal("native")
                        .executes(context -> message(
                                GercNiagaraNativeLights.status()
                        ))
                        .then(
                                Commands.literal("on")
                                        .executes(context -> {
                                            GercNiagaraNativeLights.setEnabled(
                                                    true
                                            );

                                            return message(
                                                    GercNiagaraNativeLights.status()
                                            );
                                        })
                        )
                        .then(
                                Commands.literal("off")
                                        .executes(context -> {
                                            GercNiagaraNativeLights.setEnabled(
                                                    false
                                            );

                                            return message(
                                                    GercNiagaraNativeLights.status()
                                            );
                                        })
                        )
                        .then(
                                Commands.literal("hold")
                                        .then(
                                                Commands.argument(
                                                        "milliseconds",
                                                        IntegerArgumentType.integer(
                                                                0,
                                                                1000
                                                        )
                                                ).executes(context -> {
                                                    GercNiagaraNativeLights.setHoldMilliseconds(
                                                            IntegerArgumentType.getInteger(
                                                                    context,
                                                                    "milliseconds"
                                                            )
                                                    );

                                                    return message(
                                                            GercNiagaraNativeLights.status()
                                                    );
                                                })
                                        )
                        )
        );

        root.then(
                Commands.literal("post")
                        .executes(context -> message(
                                "style="
                                        + GercNiagaraStyle.completedFrames()
                                        + " bloom="
                                        + GercNiagaraBloom.completedComposites()
                                        + " captures="
                                        + GercNiagaraBloom.successfulCaptures()
                                        + " result="
                                        + GercNiagaraBloom.lastResult()
                        ))
        );

        event.getDispatcher().register(root);
    }

    private static int message(String text) {
        Minecraft minecraft = Minecraft.getInstance();

        if (minecraft.player != null) {
            minecraft.player.displayClientMessage(
                    Component.literal(
                            "[GERC-HDR] " + text
                    ),
                    false
            );
        }

        return 1;
    }

    @SubscribeEvent
    public static void logout(
            ClientPlayerNetworkEvent.LoggingOut event
    ) {
        GercNiagaraLayerPool.release();
        GercNiagaraScenePolicy.reset();
        GercNiagaraRenderReceipts.clear();
    }
}
