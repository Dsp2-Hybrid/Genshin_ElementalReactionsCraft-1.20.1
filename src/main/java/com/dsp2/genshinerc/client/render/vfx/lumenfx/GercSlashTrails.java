package com.dsp2.genshinerc.client.render.vfx.lumenfx;

import com.mojang.brigadier.arguments.FloatArgumentType;
import com.dsp2.genshinerc.client.render.vfx.lumenfx.post.pipeline.api.GercNiagaraPostApi;
import net.minecraft.client.Minecraft;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.ResourceLocationArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterClientCommandsEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.HashMap;
import java.util.Map;
import java.util.Objects;

@Mod.EventBusSubscriber(modid = "genshinerc", value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class GercSlashTrails {
    public record Sheet(float base, float tip, int tint) {
        public Sheet {
            if (!Float.isFinite(base) || !Float.isFinite(tip) || base < -1f || tip > 3f || tip <= base) {
                throw new IllegalArgumentException("Invalid blade range");
            }
        }
    }

    private static final Sheet DEFAULT = new Sheet(0f, 1f, 0xFFFFFF);
    private static final Map<ResourceLocation, Sheet> WEAPONS = new HashMap<>();
    private static boolean all;
    private static boolean nativeRibbon;

    static boolean nativeRibbon() {
        return nativeRibbon && accents && GercNiagaraRegistry.trailMode() != GercNiagaraRegistry.TrailMode.OFF
                && ready(GercNiagaraRegistry.AURIC_NATIVE);
    }
    private static boolean accents = true;
    private static GercSweptMesh.Mode previous = GercSweptMesh.Mode.OFF;

    private GercSlashTrails() {}

    public static void register(ResourceLocation item, Sheet sheet) {
        WEAPONS.put(Objects.requireNonNull(item), Objects.requireNonNull(sheet));
    }

    public static Sheet resolve(ItemStack stack) {
        if (stack.isEmpty()) return null;
        return all ? DEFAULT : WEAPONS.get(ForgeRegistries.ITEMS.getKey(stack.getItem()));
    }

    static boolean ready(GercNiagaraRegistry.Effect effect) {
        return GercNiagaraAbiRegistry.lastAudit().accepted()
                && GercNiagaraAbiRegistry.bundles().containsKey(effect.source())
                && GercNiagaraRuntime.registered(effect);
    }

    static GercNiagaraRegistry.WeaponProfile companion(Sheet sheet) {
        var effect = nativeRibbon() ? GercNiagaraRegistry.AURIC_NATIVE : GercNiagaraRegistry.AURIC_ACCENTS;
        return accents && ready(effect)
                ? new GercNiagaraRegistry.WeaponProfile(effect, sheet.base(), sheet.tip()) : null;
    }

    private static int status() {
        var player = Minecraft.getInstance().player;
        if (player != null) player.displayClientMessage(Component.literal("Auric Rift | " + GercSweptMesh.status()
                + " all=" + all + " items=" + WEAPONS.size() + " accents=" + accents
                + " approved+loaded=" + ready(GercNiagaraRegistry.AURIC_ACCENTS)
                + " native=" + ready(GercNiagaraRegistry.AURIC_NATIVE)), false);
        return 1;
    }

    private static int enable(boolean debug) {
        if (GercSweptMesh.mode() != GercSweptMesh.Mode.SHEET) previous = GercSweptMesh.mode();
        nativeRibbon = false;
        all = debug;
        GercSweptMesh.setMode(GercSweptMesh.Mode.SHEET);
        return status();
    }

    @SubscribeEvent
    public static void commands(RegisterClientCommandsEvent event) {
        var chain = GercNiagaraPostApi.chain().exposure(-0.25f).contrast(1.08f)
                .bloom(0.85f, 0.65f, 1.2f).build();
        GercNiagaraPostApi.bind(GercNiagaraRegistry.AURIC_ACCENTS, chain);
        GercNiagaraPostApi.bind(GercNiagaraRegistry.AURIC_NATIVE, chain);
        var root = Commands.literal("gercauric").executes(c -> status());
        root.then(Commands.literal("all").executes(c -> enable(true)));
        root.then(Commands.literal("native").executes(c -> {
            if (!ready(GercNiagaraRegistry.AURIC_NATIVE)
                    || GercNiagaraRegistry.trailMode() == GercNiagaraRegistry.TrailMode.OFF) {
                status();
                return 0;
            }
            enable(true);
            accents = true;
            nativeRibbon = true;
            return status();
        }));
        root.then(Commands.literal("registered").executes(c -> enable(false)));
        root.then(Commands.literal("preview").executes(c -> {
            GercSweptMesh.previewSheet(DEFAULT);
            return status();
        }));
        root.then(Commands.literal("bind").then(Commands.argument("item", ResourceLocationArgument.id())
                .then(Commands.argument("base", FloatArgumentType.floatArg(-1, 2))
                .then(Commands.argument("tip", FloatArgumentType.floatArg(0, 3)).executes(c -> {
                    var item = ResourceLocationArgument.getId(c, "item");
                    float base = FloatArgumentType.getFloat(c, "base");
                    float tip = FloatArgumentType.getFloat(c, "tip");
                    if (!ForgeRegistries.ITEMS.containsKey(item) || tip <= base) return 0;
                    register(item, new Sheet(base, tip, 0xFFFFFF));
                    return enable(false);
                })))));
        root.then(Commands.literal("accents").then(Commands.argument("enabled",
                com.mojang.brigadier.arguments.BoolArgumentType.bool()).executes(c -> {
            accents = com.mojang.brigadier.arguments.BoolArgumentType.getBool(c, "enabled");
            if (!accents) nativeRibbon = false;
            if (GercSweptMesh.mode() == GercSweptMesh.Mode.SHEET) GercNiagaraTrails.clear();
            return status();
        })));
        root.then(Commands.literal("off").executes(c -> {
            nativeRibbon = false;
            GercSweptMesh.previewSheet(null);
            if (GercSweptMesh.mode() == GercSweptMesh.Mode.SHEET) GercSweptMesh.setMode(previous);
            return status();
        }));
        event.getDispatcher().register(root);
    }
}
