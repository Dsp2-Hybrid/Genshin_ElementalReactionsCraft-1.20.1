package com.dsp2.genshinerc.client.render.vfx.lumenfx;

import com.kltyton.lumenfx.client.render.hdr.HdrPostProcessCoordinator;
import com.mojang.brigadier.arguments.FloatArgumentType;
import com.mojang.logging.LogUtils;
import net.minecraft.client.Minecraft;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterClientCommandsEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.slf4j.Logger;

import java.util.LinkedHashMap;
import java.util.Map;

@Mod.EventBusSubscriber(
        modid = "genshinerc",
        value = Dist.CLIENT,
        bus = Mod.EventBusSubscriber.Bus.FORGE
)
public final class GercNiagaraPostProfiles {

    private static final Logger LOGGER = LogUtils.getLogger();

    public record Profile(
            float bloom,
            float exposure
    ) {
        public Profile {
            if (!Float.isFinite(bloom)
                    || !Float.isFinite(exposure)) {
                throw new IllegalArgumentException("Invalid HDR parameters");
            }

            bloom = Mth.clamp(bloom, 0.0F, 4.0F);
            exposure = Mth.clamp(exposure, 0.1F, 8.0F);
        }
    }

    private static final Map<String, Profile> PROFILES =
            new LinkedHashMap<>();

    private static String activeProfile = "unmodified";

    private static HdrPostProcessCoordinator.Metrics baseline;

    private static int sampleFrames;
    private static boolean sampling;

    static {
        register("default", new Profile(1.0F, 1.0F));
        register("cinematic", new Profile(1.65F, 0.90F));
        register("electric", new Profile(2.20F, 0.85F));
        register("soft", new Profile(1.35F, 0.80F));
        register("strong", new Profile(3.20F, 0.90F));
        register("nobloom", new Profile(0.0F, 1.0F));
    }

    private GercNiagaraPostProfiles() {
    }

    public static void register(
            String name,
            Profile profile
    ) {
        if (name == null || name.isBlank() || profile == null) {
            throw new IllegalArgumentException("Invalid HDR profile");
        }

        PROFILES.put(name, profile);
    }

    public static void apply(
            String name
    ) {
        Profile profile = PROFILES.get(name);

        if (profile == null) {
            throw new IllegalArgumentException(
                    "Unknown HDR profile: " + name
            );
        }

        apply(profile);

        activeProfile = name;
    }

    public static void apply(
            Profile profile
    ) {
        HdrPostProcessCoordinator.setUserBloomScale(
                profile.bloom()
        );

        HdrPostProcessCoordinator.setUserExposureScale(
                profile.exposure()
        );

        activeProfile = "custom";
    }

    @SubscribeEvent
    public static void registerCommands(
            RegisterClientCommandsEvent event
    ) {
        var root = Commands.literal("gercpost")
                .executes(context -> status());

        for (String name : PROFILES.keySet()) {
            root.then(
                    Commands.literal(name)
                            .executes(context -> {
                                apply(name);

                                Profile profile = PROFILES.get(name);

                                message(
                                        "Profile=" + name
                                                + " bloom=" + profile.bloom()
                                                + " exposure=" + profile.exposure()
                                );

                                return 1;
                            })
            );
        }

        root.then(
                Commands.literal("status")
                        .executes(context -> status())
        );

        root.then(
                Commands.literal("sample")
                        .executes(context -> startSample())
        );

        root.then(
                Commands.literal("custom")
                        .then(
                                Commands.argument(
                                                "bloom",
                                                FloatArgumentType.floatArg(
                                                        0.0F,
                                                        4.0F
                                                )
                                        )
                                        .then(
                                                Commands.argument(
                                                                "exposure",
                                                                FloatArgumentType.floatArg(
                                                                        0.1F,
                                                                        8.0F
                                                                )
                                                        )
                                                        .executes(context -> {
                                                            float bloom =
                                                                    FloatArgumentType.getFloat(
                                                                            context,
                                                                            "bloom"
                                                                    );

                                                            float exposure =
                                                                    FloatArgumentType.getFloat(
                                                                            context,
                                                                            "exposure"
                                                                    );

                                                            apply(
                                                                    new Profile(
                                                                            bloom,
                                                                            exposure
                                                                    )
                                                            );

                                                            message(
                                                                    "Bloom=" + bloom
                                                                            + " exposure=" + exposure
                                                            );

                                                            return 1;
                                                        })
                                        )
                        )
        );

        event.getDispatcher().register(root);
    }

    private static int status() {
        var metrics = HdrPostProcessCoordinator.metrics();

        message("Last applied profile=" + activeProfile);

        message(
                "Bloom passes=" + metrics.bloomPasses()
                        + " tonemap=" + metrics.tonemapPasses()
        );

        message(
                "External yields=" + metrics.externalPostYields()
                        + " GPU encode=" + metrics.gpuEncodePasses()
        );

        message(
                "Native encode=" + metrics.lastNativeEncodeMode()
                        + " external transfer="
                        + metrics.lastExternalTransferMode()
        );

        return 1;
    }

    private static int startSample() {
        baseline = HdrPostProcessCoordinator.metrics();

        sampleFrames = 0;
        sampling = true;

        message("Sampling 120 render frames.");

        return 1;
    }

    @SubscribeEvent
    public static void renderTick(
            TickEvent.RenderTickEvent event
    ) {
        if (!sampling
                || event.phase != TickEvent.Phase.END) {
            return;
        }

        Minecraft minecraft = Minecraft.getInstance();

        if (minecraft.level == null) {
            sampling = false;
            baseline = null;
            return;
        }

        if (minecraft.isPaused()) {
            return;
        }

        sampleFrames++;

        if (sampleFrames < 120) {
            return;
        }

        sampling = false;

        var current = HdrPostProcessCoordinator.metrics();

        long bloom = current.bloomPasses()
                - baseline.bloomPasses();

        long tonemap = current.tonemapPasses()
                - baseline.tonemapPasses();

        long external = current.externalPostYields()
                - baseline.externalPostYields();

        long encode = current.gpuEncodePasses()
                - baseline.gpuEncodePasses();

        message(
                "120 frames: bloom=" + bloom
                        + " tonemap=" + tonemap
                        + " external=" + external
                        + " encode=" + encode
        );

        if (bloom == 0L) {
            message("No recorded native Bloom pass.");
        }

        if (tonemap == 0L) {
            message("No recorded native tonemap pass.");
        }

        if (external > 0L) {
            message("External post-processing detected.");
        }

        baseline = null;
    }

    private static void message(String text) {
        var player = Minecraft.getInstance().player;

        if (player != null) {
            player.displayClientMessage(
                    Component.literal("[GERC-Post] " + text),
                    false
            );
        }

        LOGGER.info("[GERC-Post] {}", text);
    }
}