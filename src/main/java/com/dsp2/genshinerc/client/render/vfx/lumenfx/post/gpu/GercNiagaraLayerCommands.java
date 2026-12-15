package com.dsp2.genshinerc.client.render.vfx.lumenfx.post.gpu;

import com.dsp2.genshinerc.client.render.vfx.lumenfx.post.GercNiagaraBloom;
import net.minecraft.client.Minecraft;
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
public final class GercNiagaraLayerCommands {

    private GercNiagaraLayerCommands() {
    }

    @SubscribeEvent
    public static void register(
            RegisterClientCommandsEvent event
    ) {
        var root = Commands.literal("gerclayers")
                .executes(context -> status());

        root.then(
                Commands.literal("on")
                        .executes(context -> {
                            GercNiagaraTransmissionRenderer.setEnabled(
                                    true
                            );

                            return status();
                        })
        );

        root.then(
                Commands.literal("off")
                        .executes(context -> {
                            GercNiagaraTransmissionRenderer.setEnabled(
                                    false
                            );

                            GercNiagaraGroupRouter.setForceTransmission(
                                    false
                            );

                            GercNiagaraRenderReceipts.clear();

                            return status();
                        })
        );

        root.then(
                Commands.literal("force")
                        .then(
                                Commands.literal("on")
                                        .executes(context -> {
                                            GercNiagaraGroupRouter.setEnabled(
                                                    true
                                            );

                                            GercNiagaraTransmissionRenderer.setEnabled(
                                                    true
                                            );

                                            GercNiagaraGroupRouter.setForceTransmission(
                                                    true
                                            );

                                            return status();
                                        })
                        )
                        .then(
                                Commands.literal("off")
                                        .executes(context -> {
                                            GercNiagaraGroupRouter.setForceTransmission(
                                                    false
                                            );

                                            return status();
                                        })
                        )
        );

        root.then(
                Commands.literal("pool")
                        .executes(context -> message(
                                GercNiagaraLayerPool.status()
                        ))
        );

        root.then(
                Commands.literal("reset")
                        .executes(context -> {
                            GercNiagaraGroupRouter.reset();

                            GercNiagaraTransmissionRenderer.reset();

                            GercNiagaraRenderReceipts.clear();

                            GercNiagaraGroupRouter.setForceTransmission(
                                    false
                            );

                            return status();
                        })
        );

        event.getDispatcher().register(root);
    }

    private static int status() {
        return message(
                GercNiagaraTransmissionRenderer.status()
                        + " force="
                        + GercNiagaraGroupRouter.forceTransmission()
                        + " composite="
                        + GercNiagaraBloom.completedLayerComposites()
        );
    }

    private static int message(String text) {
        Minecraft minecraft = Minecraft.getInstance();

        if (minecraft.player != null) {
            minecraft.player.displayClientMessage(
                    Component.literal(
                            "[GERC-Layers] " + text
                    ),
                    false
            );
        }

        return 1;
    }
}
