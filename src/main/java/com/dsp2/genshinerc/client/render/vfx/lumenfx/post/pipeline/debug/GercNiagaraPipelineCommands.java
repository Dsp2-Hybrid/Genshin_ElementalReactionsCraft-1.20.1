package com.dsp2.genshinerc.client.render.vfx.lumenfx.post.pipeline.debug;

import com.dsp2.genshinerc.client.render.vfx.lumenfx.post.GercNiagaraDrawPlan;
import com.dsp2.genshinerc.client.render.vfx.lumenfx.post.pipeline.api.GercNiagaraPostApi;
import com.dsp2.genshinerc.client.render.vfx.lumenfx.post.pipeline.resource.GercNiagaraPostLibrary;
import com.dsp2.genshinerc.client.render.vfx.lumenfx.post.pipeline.runtime.GercNiagaraPostRuntime;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.logging.LogUtils;
import net.minecraft.client.Minecraft;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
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
public final class GercNiagaraPipelineCommands {
    private GercNiagaraPipelineCommands() {
    }

    @SubscribeEvent
    public static void register(RegisterClientCommandsEvent event) {
        var root = Commands.literal("gercpipeline")
                .executes(context -> status());

        root.then(
                Commands.literal("status")
                        .executes(context -> status())
        );

        root.then(
                Commands.literal("list")
                        .executes(context -> {
                            message("Chains: " + GercNiagaraPostLibrary.ids());
                            return 1;
                        })
        );

        root.then(
                Commands.literal("clear")
                        .executes(context -> {
                            GercNiagaraPostApi.clearPreviews();
                            message("Temporary bindings cleared");
                            return 1;
                        })
        );

        root.then(
                Commands.literal("preview")
                        .then(
                                Commands.argument(
                                        "source",
                                        StringArgumentType.string()
                                ).then(
                                        Commands.argument(
                                                "chain",
                                                StringArgumentType.greedyString()
                                        ).executes(context -> preview(
                                                StringArgumentType.getString(
                                                        context,
                                                        "source"
                                                ),
                                                StringArgumentType.getString(
                                                        context,
                                                        "chain"
                                                )
                                        ))
                                )
                        )
        );

        root.then(
                Commands.literal("electric")
                        .then(
                                Commands.argument(
                                        "chain",
                                        StringArgumentType.greedyString()
                                ).executes(context -> preview(
                                        "genshinerc:effects/ns_slashtrail_electric_mc",
                                        StringArgumentType.getString(
                                                context,
                                                "chain"
                                        )
                                ))
                        )
        );

        event.getDispatcher().register(root);
    }

    private static int preview(String sourceText, String chainText) {
        ResourceLocation source =
                ResourceLocation.tryParse(sourceText);

        ResourceLocation key =
                ResourceLocation.tryParse(
                        chainText.contains(":")
                                ? chainText.trim()
                                : "genshinerc:" + chainText.trim()
                );

        if (source == null || key == null) {
            message("Invalid source or chain ID");
            return 0;
        }

        var chain = GercNiagaraPostLibrary.chain(key);

        if (chain == null) {
            message("Unknown chain: " + key);
            return 0;
        }

        GercNiagaraPostApi.preview(source, chain);

        message(
                source + " -> " + key
                        + " passes=" + chain.passes().size()
        );

        return 1;
    }

    private static int status() {
        message(GercNiagaraPostApi.status());
        message(GercNiagaraPostRuntime.status());
        message(GercNiagaraDrawPlan.status());

        return 1;
    }

    private static void message(String text) {
        var player = Minecraft.getInstance().player;

        if (player != null) {
            player.displayClientMessage(
                    Component.literal("[GERC-Pipeline] " + text),
                    false
            );
        }

        LogUtils.getLogger().info(
                "[GERC-Pipeline] {}",
                text
        );
    }

    @SubscribeEvent
    public static void logout(
            ClientPlayerNetworkEvent.LoggingOut event
    ) {
        GercNiagaraPostApi.clearPreviews();
    }
}
