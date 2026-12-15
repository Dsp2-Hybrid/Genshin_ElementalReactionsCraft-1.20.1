package com.dsp2.genshinerc.client.render.vfx.lumenfx.post;

import com.kltyton.lumenfx.client.compat.shaderpack.ShaderpackFrame;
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
public final class GercShaderpackInspector {

    public record Snapshot(
            long frame,
            long time,
            String stage,
            String pack,
            String kind,
            String encoding,
            String format,
            int texture,
            int target,
            int internalFormat,
            int width,
            int height,
            boolean alternate,
            boolean depth0,
            boolean depth1,
            boolean surfaces,
            boolean jitter,
            float exposure
    ) {
    }

    private static volatile boolean enabled = true;

    private static volatile Snapshot last;

    private static long imports;
    private static long exports;
    private static long failures;

    private GercShaderpackInspector() {
    }

    public static void observe(
            ShaderpackFrame frame,
            boolean exporting
    ) {
        if (!enabled || frame == null) {
            return;
        }

        try {
            if (!frame.available()) {
                return;
            }

            Snapshot snapshot = new Snapshot(
                    frame.hostFrameIdentity(),
                    System.nanoTime(),
                    exporting ? "EXPORT" : "IMPORT",
                    String.valueOf(frame.packName()),
                    String.valueOf(frame.packKind()),
                    String.valueOf(frame.colourEncoding()),
                    String.valueOf(frame.sceneColorFormatName()),
                    frame.sceneColorGlTextureId(),
                    frame.sceneColorGlTarget(),
                    frame.sceneColorGlFormat(),
                    frame.sceneColorWidth(),
                    frame.sceneColorHeight(),
                    frame.sceneColorAltSide(),
                    frame.depth0() != null,
                    frame.depth1() != null,
                    frame.materialSurfaces() != null,
                    frame.sourceJitterKnown(),
                    frame.cameraExposure()
            );

            last = snapshot;

            if (exporting) {
                exports++;
            } else {
                imports++;
            }
        } catch (RuntimeException | LinkageError error) {
            failures++;
        }
    }

    public static Snapshot current() {
        return last;
    }

    public static String status() {
        Snapshot frame = last;

        String summary = "monitor=" + enabled
                + " imports=" + imports
                + " exports=" + exports
                + " failures=" + failures;

        if (frame == null) {
            return summary + " frame=UNOBSERVED";
        }

        long age = Math.max(
                0L,
                (System.nanoTime() - frame.time()) / 1_000_000L
        );

        return summary
                + " stage=" + frame.stage()
                + " pack=" + frame.pack()
                + " kind=" + frame.kind()
                + " encoding=" + frame.encoding()
                + " format=" + frame.format()
                + " texture=" + frame.texture()
                + " size=" + frame.width() + "x" + frame.height()
                + " alt=" + frame.alternate()
                + " depth=" + frame.depth0() + "/" + frame.depth1()
                + " surfaces=" + frame.surfaces()
                + " jitter=" + frame.jitter()
                + " exposure=" + frame.exposure()
                + " ageMs=" + age;
    }

    public static void clear() {
        last = null;
        imports = 0L;
        exports = 0L;
        failures = 0L;
    }

    @SubscribeEvent
    public static void logout(
            ClientPlayerNetworkEvent.LoggingOut event
    ) {
        clear();
    }

    @SubscribeEvent
    public static void register(
            RegisterClientCommandsEvent event
    ) {
        var root = Commands.literal("gercshaderpack")
                .executes(context -> message());

        root.then(Commands.literal("on").executes(context -> {
            enabled = true;
            return message();
        }));

        root.then(Commands.literal("off").executes(context -> {
            enabled = false;
            clear();
            return message();
        }));

        root.then(Commands.literal("reset").executes(context -> {
            clear();
            return message();
        }));

        event.getDispatcher().register(root);
    }

    private static int message() {
        Minecraft mc = Minecraft.getInstance();

        if (mc.player != null) {
            mc.player.displayClientMessage(
                    Component.literal(
                            "[GERC-Shaderpack] " + status()
                    ),
                    false
            );
        }

        return 1;
    }
}
