package com.dsp2.genshinerc.client.debug.studio;

import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.logging.LogUtils;
import net.minecraft.client.Minecraft;
import net.minecraft.commands.Commands;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterClientCommandsEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(
        modid = "genshinerc",
        value = Dist.CLIENT,
        bus = Mod.EventBusSubscriber.Bus.FORGE
)
public final class GercDeveloperStudio {

    private static boolean openRequested;

    private GercDeveloperStudio() {
    }

    @SubscribeEvent
    public static void register(
            RegisterClientCommandsEvent event
    ) {
        var root = Commands.literal("d")
                .executes(context -> {
                    openRequested = true;
                    return 1;
                });

        root.then(
                Commands.literal("run")
                        .then(
                                Commands.argument(
                                                "preset",
                                                StringArgumentType.greedyString()
                                        )
                                        .suggests((context, builder) -> {
                                            for (String name :
                                                    GercStudioPresets.names()) {
                                                if (name.startsWith(
                                                        builder.getRemaining()
                                                )) {
                                                    builder.suggest(name);
                                                }
                                            }

                                            return builder.buildFuture();
                                        })
                                        .executes(context -> {
                                            String name =
                                                    StringArgumentType.getString(
                                                            context,
                                                            "preset"
                                                    );

                                            var commands =
                                                    GercStudioPresets.get(name);

                                            if (commands != null) {
                                                var result =
                                                        GercCommandWorkspace.execute(
                                                                commands
                                                        );

                                                if (!result.success()) {
                                                    LogUtils.getLogger().warn(
                                                            "[GERC-Studio] {}",
                                                            result.message()
                                                    );
                                                }

                                                return result.success()
                                                        ? 1
                                                        : 0;
                                            }

                                            if (name.indexOf(';') >= 0) {
                                                return GercStudioSequence.start(
                                                        name
                                                );
                                            }

                                            return GercStudioSequence.unknownPreset(
                                                    name
                                            );
                                        })
                        )
        );

        root.then(
                Commands.literal("seq")
                        .then(
                                Commands.argument(
                                                "sequence",
                                                StringArgumentType.greedyString()
                                        )
                                        .executes(context ->
                                                GercStudioSequence.start(
                                                        StringArgumentType.getString(
                                                                context,
                                                                "sequence"
                                                        )
                                                )
                                        )
                        )
        );

        root.then(
                Commands.literal("next")
                        .executes(context ->
                                GercStudioSequence.resume()
                        )
        );

        root.then(
                Commands.literal("stop")
                        .executes(context ->
                                GercStudioSequence.stop()
                        )
        );

        root.then(
                Commands.literal("status")
                        .executes(context ->
                                GercStudioSequence.status()
                        )
        );

        root.then(
                Commands.literal("repeat")
                        .executes(context ->
                                GercStudioSequence.repeat()
                        )
        );

        var tests = Commands.literal("test");

        for (String name : GercStudioSequence.tests()) {
            tests.then(
                    Commands.literal(name)
                            .executes(context ->
                                    GercStudioSequence.test(name)
                            )
            );
        }

        root.then(tests);

        event.getDispatcher().register(root);
    }

    @SubscribeEvent
    public static void tick(
            TickEvent.ClientTickEvent event
    ) {
        if (event.phase != TickEvent.Phase.END) {
            return;
        }

        GercStudioSequence.tick();

        if (!openRequested) {
            return;
        }

        openRequested = false;

        Minecraft minecraft = Minecraft.getInstance();

        if (minecraft.player != null && minecraft.level != null) {
            minecraft.setScreen(
                    new GercStudioScreen()
            );
        }
    }

    @SubscribeEvent
    public static void renderTick(
            TickEvent.RenderTickEvent event
    ) {
        if (event.phase == TickEvent.Phase.END) {
            GercStudioSequence.renderTick();
        }
    }
}
