package com.dsp2.genshinerc.client.render.vfx.lumenfx.post;

import com.mojang.brigadier.arguments.FloatArgumentType;
import net.minecraft.client.Minecraft;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.commands.arguments.ResourceLocationArgument;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterClientCommandsEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.LinkedHashMap;
import java.util.Map;

@Mod.EventBusSubscriber(
        modid = "genshinerc",
        value = Dist.CLIENT,
        bus = Mod.EventBusSubscriber.Bus.FORGE
)
public final class GercNiagaraStyleCommands {

    private static final Map<String, GercNiagaraStyle.Profile> PRESETS =
            new LinkedHashMap<>();

    static {
        PRESETS.put(
                "cyber",
                GercNiagaraStyle.builder()
                        .hue(145)
                        .chromatic(4)
                        .glitch(12, 15)
                        .scanline(0.24F)
                        .grain(0.12F)
                        .contrast(1.15F)
        );

        PRESETS.put(
                "electric",
                GercNiagaraStyle.builder()
                        .hue(-65)
                        .chromatic(2)
                        .pulse(0.15F, 4F)
                        .edge(0.15F)
        );

        PRESETS.put(
                "ice",
                GercNiagaraStyle.builder()
                        .hue(165)
                        .temperature(-0.65F)
                        .gamma(1.15F)
                        .vibrance(0.45F)
        );

        PRESETS.put(
                "fire",
                GercNiagaraStyle.builder()
                        .temperature(0.65F)
                        .vibrance(0.4F)
                        .wave(1.5F, 4F)
                        .pulse(0.12F, 2F)
        );

        PRESETS.put(
                "void",
                GercNiagaraStyle.builder()
                        .hue(-100F)
                        .contrast(1.3F)
                        .ghost(0.35F)
                        .chromatic(3F)
                        .grain(0.15F)
        );

        PRESETS.put(
                "retro",
                GercNiagaraStyle.builder()
                        .pixelate(4F)
                        .scanline(0.32F)
                        .chromatic(1.5F)
                        .with(
                                GercNiagaraStyle.Param.POSTERIZE,
                                6F
                        )
        );

        PRESETS.put(
                "mono",
                GercNiagaraStyle.builder()
                        .with(
                                GercNiagaraStyle.Param.MONO,
                                1F
                        )
                        .contrast(1.15F)
        );

        PRESETS.put(
                "spectral",
                GercNiagaraStyle.builder()
                        .hue(105F)
                        .ghost(0.45F)
                        .pulse(0.3F, 0.75F)
                        .wave(3F, 2F)
        );

        PRESETS.put(
                "glitch",
                GercNiagaraStyle.builder()
                        .glitch(35F, 18F)
                        .chromatic(7F)
                        .scanline(0.35F)
                        .grain(0.25F)
        );

        PRESETS.put(
                "dream",
                GercNiagaraStyle.builder()
                        .gamma(1.35F)
                        .contrast(0.85F)
                        .ghost(0.32F)
                        .wave(2F, 1.5F)
                        .pulse(0.12F, 0.6F)
        );
    }

    private GercNiagaraStyleCommands() {
    }

    @SubscribeEvent
    public static void register(
            RegisterClientCommandsEvent event
    ) {
        var root = Commands.literal("gercstyle")
                .executes(context -> status());

        root.then(
                Commands.literal("status")
                        .executes(context -> status())
        );

        root.then(
                Commands.literal("on")
                        .executes(context -> {
                            GercNiagaraStyle.setEnabled(true);
                            GercNiagaraBloom.setEnabled(true);
                            return 1;
                        })
        );

        root.then(
                Commands.literal("off")
                        .executes(context -> {
                            GercNiagaraStyle.setEnabled(false);
                            return 1;
                        })
        );

        root.then(
                Commands.literal("reset")
                        .executes(context -> {
                            GercNiagaraStyle.reset();
                            return 1;
                        })
        );

        root.then(
                Commands.literal("auto")
                        .executes(context -> {
                            GercNiagaraStyle.automatic();
                            return 1;
                        })
        );

        root.then(
                Commands.literal("reload")
                        .executes(context -> {
                            GercNiagaraStyle.release();
                            return 1;
                        })
        );

        var preset = Commands.literal("preset");

        for (var entry : PRESETS.entrySet()) {
            String name = entry.getKey();

            preset.then(
                    Commands.literal(name)
                            .executes(context -> {
                                GercNiagaraStyle.preview(
                                        entry.getValue()
                                );

                                GercNiagaraBloom.setEnabled(true);

                                return 1;
                            })
            );
        }

        root.then(preset);

        var set = Commands.literal("set");

        for (GercNiagaraStyle.Param param :
                GercNiagaraStyle.Param.values()) {

            set.then(
                    Commands.literal(param.key())
                            .then(
                                    Commands.argument(
                                                    "value",
                                                    FloatArgumentType.floatArg(
                                                            param.minimum(),
                                                            param.maximum()
                                                    )
                                            )
                                            .executes(context -> {
                                                GercNiagaraStyle.set(
                                                        param,
                                                        FloatArgumentType.getFloat(
                                                                context,
                                                                "value"
                                                        )
                                                );

                                                GercNiagaraBloom.setEnabled(
                                                        true
                                                );

                                                return 1;
                                            })
                            )
            );
        }

        root.then(set);

        root.then(
                Commands.literal("save")
                        .then(
                                Commands.argument(
                                                "effect",
                                                ResourceLocationArgument.id()
                                        )
                                        .suggests((context, builder) -> {
                                            for (ResourceLocation id :
                                                    GercEffectPostProfiles.available()) {
                                                if (id.toString().startsWith(
                                                        builder.getRemaining()
                                                )) {
                                                    builder.suggest(
                                                            id.toString()
                                                    );
                                                }
                                            }

                                            return builder.buildFuture();
                                        })
                                        .executes(context -> {
                                            ResourceLocation id =
                                                    ResourceLocationArgument.getId(
                                                            context,
                                                            "effect"
                                                    );

                                            GercNiagaraStyle.save(
                                                    id,
                                                    GercNiagaraStyle.current()
                                            );

                                            GercNiagaraStyle.automatic();

                                            return 1;
                                        })
                        )
        );

        event.getDispatcher().register(root);
    }

    private static int status() {
        var player = Minecraft.getInstance().player;

        if (player != null) {
            player.displayClientMessage(
                    Component.literal(
                            "[GERC-Style] "
                                    + GercNiagaraStyle.status()
                    ),
                    false
            );
        }

        return 1;
    }
}