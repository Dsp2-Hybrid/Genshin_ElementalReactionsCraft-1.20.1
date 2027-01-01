package com.dsp2.genshinerc.client.render.vfx.lumenfx.mesh;

import com.mojang.logging.LogUtils;
import net.minecraft.client.Minecraft;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterClientCommandsEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.ForgeRegistries;
import org.slf4j.Logger;

import java.util.Locale;

@Mod.EventBusSubscriber(
        modid = "genshinerc",
        value = Dist.CLIENT,
        bus = Mod.EventBusSubscriber.Bus.FORGE
)
public final class GercSweptRegistryCommands {

    private static final Logger LOGGER =
            LogUtils.getLogger();

    private GercSweptRegistryCommands() {
    }

    @SubscribeEvent
    public static void register(
            RegisterClientCommandsEvent event
    ) {
        var root = Commands.literal("gercmeshbind")
                .executes(context -> status());

        root.then(
                Commands.literal("status")
                        .executes(context -> status())
        );

        root.then(
                Commands.literal("save")
                        .executes(context -> save())
        );

        root.then(
                Commands.literal("remove")
                        .executes(context -> remove())
        );

        root.then(
                Commands.literal("inspect")
                        .executes(context -> inspect())
        );

        root.then(
                Commands.literal("edit")
                        .executes(context -> edit())
        );

        root.then(
                Commands.literal("reload")
                        .executes(context -> {
                            boolean success =
                                    GercSweptMaterialRegistry.reload();

                            return message(
                                    success
                                            ? "Reloaded"
                                            : "Reload failed"
                            );
                        })
        );

        root.then(
                Commands.literal("list")
                        .executes(context -> list())
        );

        for (var mode
                : GercSweptMaterialRegistry.Mode.values()) {

            String name = mode.name()
                    .toLowerCase(Locale.ROOT);

            root.then(
                    Commands.literal(name)
                            .executes(context -> changeMode(mode))
            );
        }

        var presetRoot = Commands.literal("preset");

        for (String name : GercSweptMaterial.presets()) {
            presetRoot.then(
                    Commands.literal(name)
                            .executes(context -> bindPreset(name))
            );
        }

        root.then(presetRoot);

        event.getDispatcher().register(root);
    }

    private static ResourceLocation held() {
        Minecraft minecraft = Minecraft.getInstance();

        if (minecraft.player == null) {
            return null;
        }

        ItemStack stack =
                minecraft.player.getMainHandItem();

        if (stack.isEmpty()) {
            return null;
        }

        return ForgeRegistries.ITEMS.getKey(
                stack.getItem()
        );
    }

    private static int changeMode(
            GercSweptMaterialRegistry.Mode mode
    ) {
        try {
            GercSweptMaterialRegistry.setMode(mode);

            GercSweptMaterial.setEnabled(true);

            return status();

        } catch (RuntimeException error) {
            return failure(error);
        }
    }

    private static int save() {
        ResourceLocation id = held();

        if (id == null) {
            return message("Hold an entity in your main hand");
        }

        try {
            GercSweptMaterialRegistry.save(
                    id,
                    GercSweptMaterial.current()
            );

            return message("Saved " + id);

        } catch (RuntimeException error) {
            return failure(error);
        }
    }

    private static int bindPreset(String name) {
        ResourceLocation id = held();

        if (id == null) {
            return message("Hold an entity in your main hand");
        }

        var profile = GercSweptMaterial.find(name);

        if (profile == null) {
            return message("Unknown preset " + name);
        }

        try {
            GercSweptMaterialRegistry.save(
                    id,
                    profile
            );

            return message(
                    "Bound " + id + " -> " + name
            );

        } catch (RuntimeException error) {
            return failure(error);
        }
    }

    private static int remove() {
        ResourceLocation id = held();

        if (id == null) {
            return message("Hold an entity in your main hand");
        }

        try {
            boolean removed =
                    GercSweptMaterialRegistry.removeLocal(id);

            return message(
                    removed
                            ? "Removed local profile " + id
                            : "No local profile " + id
            );

        } catch (RuntimeException error) {
            return failure(error);
        }
    }

    private static int edit() {
        ResourceLocation id = held();

        if (id == null) {
            return message("Hold an entity in your main hand");
        }

        var profile =
                GercSweptMaterialRegistry.registered(id);

        if (profile == null) {
            return message("No registered profile " + id);
        }

        try {
            GercSweptMaterialRegistry.setMode(
                    GercSweptMaterialRegistry.Mode.GLOBAL
            );

            GercSweptMaterial.use(profile);

            return message(
                    "Editing " + id + " in GLOBAL mode"
            );

        } catch (RuntimeException error) {
            return failure(error);
        }
    }

    private static int inspect() {
        ResourceLocation id = held();

        if (id == null) {
            return message("Hold an entity in your main hand");
        }

        var profile =
                GercSweptMaterialRegistry.resolve(id);

        message(
                "entity=" + id
                        + " origin="
                        + GercSweptMaterialRegistry.origin(id)
                        + " mode="
                        + GercSweptMaterialRegistry.mode()
        );

        if (profile == null) {
            return message("No active mesh profile");
        }

        message(
                "root=" + hex(profile.root())
                        + " tip=" + hex(profile.tip())
                        + " core=" + hex(profile.core())
        );

        return message(
                "intensity="
                        + profile.get(
                                GercSweptMaterial.Param.INTENSITY
                        )
                        + " dissolve="
                        + profile.get(
                                GercSweptMaterial.Param.DISSOLVE
                        )
                        + " edge="
                        + profile.get(
                                GercSweptMaterial.Param.EDGE
                        )
        );
    }

    private static int list() {
        var entries =
                GercSweptMaterialRegistry.localProfiles();

        message("Local material profiles=" + entries.size());

        entries.entrySet().stream()
                .limit(20)
                .forEach(entry ->
                        message(
                                entry.getKey()
                                        + " "
                                        + hex(entry.getValue().tip())
                        )
                );

        return 1;
    }

    private static String hex(int value) {
        return String.format(
                Locale.ROOT,
                "#%06X",
                value & 0xFFFFFF
        );
    }

    private static int status() {
        message(GercSweptMaterialRegistry.status());

        return message(GercSweptMaterial.status());
    }

    private static int failure(RuntimeException error) {
        LOGGER.error(
                "[GERC-MeshRegistry] Command failed",
                error
        );

        message("Operation failed: " + error.getMessage());

        return 0;
    }

    private static int message(String value) {
        String text = "[GERC-MeshRegistry] " + value;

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
