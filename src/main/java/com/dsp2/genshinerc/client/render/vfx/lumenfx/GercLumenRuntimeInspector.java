package com.dsp2.genshinerc.client.render.vfx.lumenfx;

import com.mojang.logging.LogUtils;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.FMLClientSetupEvent;
import net.minecraftforge.fml.loading.FMLEnvironment;
import org.slf4j.Logger;

import java.io.InputStream;
import java.lang.reflect.Method;
import java.net.URL;
import java.security.CodeSource;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.List;

@Mod.EventBusSubscriber(
        modid = "genshinerc",
        value = Dist.CLIENT,
        bus = Mod.EventBusSubscriber.Bus.MOD
)
public final class GercLumenRuntimeInspector {

    private static final Logger LOGGER = LogUtils.getLogger();

    private static final String PREFIX =
            "[GERC-Lumen-Runtime]";

    private static final List<String> CLASSES = List.of(
            "com.kltyton.lumenfx.api.client.EffectHandle",
            "com.kltyton.lumenfx.api.client.EffectHandle$Pose",
            "com.kltyton.lumenfx.api.client.VfxEffects",
            "com.kltyton.lumenfx.gpu.LumenGpuBootstrap",
            "com.kltyton.lumenfx.client.render.niagara.gpu.NiagaraGpuPrograms",
            "com.kltyton.lumenfx.client.render.material.vertex.MaterialVertexShaders",
            "com.kltyton.lumenfx.client.resource.EffectResources",
            "com.kltyton.lumenfx.client.render.hdr.WorldHdrCapture",
            "com.kltyton.lumenfx.client.resource.shader.NiagaraEmitterShaderAbi"
    );

    private GercLumenRuntimeInspector() {
    }

    @SubscribeEvent
    public static void setup(FMLClientSetupEvent event) {
        event.enqueueWork(GercLumenRuntimeInspector::inspect);
    }

    public static void inspect() {
        LOGGER.info(
                "{} production={} java={}",
                PREFIX,
                FMLEnvironment.production,
                System.getProperty("java.version")
        );

        try {
            var container = ModList.get()
                    .getModContainerById("lumenfx");

            if (container.isEmpty()) {
                LOGGER.error(
                        "{} LumenFX mod container missing",
                        PREFIX
                );

                return;
            }

            var info = container.get().getModInfo();

            LOGGER.info(
                    "{} version={}",
                    PREFIX,
                    info.getVersion()
            );

            LOGGER.info(
                    "{} modFile={}",
                    PREFIX,
                    info.getOwningFile()
                            .getFile()
                            .getFilePath()
                            .toAbsolutePath()
                            .normalize()
            );

        } catch (RuntimeException | LinkageError error) {
            LOGGER.warn(
                    "{} mod container inspection failed: {}",
                    PREFIX,
                    error.toString()
            );
        }

        ClassLoader loader =
                GercLumenRuntimeInspector.class.getClassLoader();

        int available = 0;

        for (String name : CLASSES) {
            try {
                Class<?> type = Class.forName(
                        name,
                        false,
                        loader
                );

                URL location = location(type);

                String resource = "/" +
                        name.replace('.', '/') +
                        ".class";

                URL classUrl = type.getResource(resource);

                LOGGER.info(
                        "{} class={} origin={} resource={} resourceSHA256={}",
                        PREFIX,
                        name,
                        location,
                        classUrl,
                        resourceHash(type, resource)
                );

                available++;

                if (name.equals(
                        "com.kltyton.lumenfx.api.client.EffectHandle"
                )) {
                    inspectHandle(type);
                }

            } catch (ClassNotFoundException
                     | LinkageError
                     | RuntimeException error) {
                LOGGER.error(
                        "{} unavailable={} reason={}",
                        PREFIX,
                        name,
                        error.toString()
                );
            }
        }

        LOGGER.info(
                "{} available={}/{}",
                PREFIX,
                available,
                CLASSES.size()
        );
    }

    private static void inspectHandle(Class<?> type) {
        try {
            Method blade = type.getMethod(
                    "setBladeSegment",
                    Vec3.class,
                    Vec3.class
            );

            LOGGER.info(
                    "{} setBladeSegment={} return={}",
                    PREFIX,
                    blade.toGenericString(),
                    blade.getReturnType().getName()
            );

        } catch (ReflectiveOperationException
                 | LinkageError
                 | RuntimeException error) {
            LOGGER.error(
                    "{} setBladeSegment unavailable: {}",
                    PREFIX,
                    error.toString()
            );
        }

        try {
            Method clear = type.getMethod(
                    "clearBladeSegment"
            );

            LOGGER.info(
                    "{} clearBladeSegment={} return={}",
                    PREFIX,
                    clear.toGenericString(),
                    clear.getReturnType().getName()
            );

        } catch (ReflectiveOperationException
                 | LinkageError
                 | RuntimeException error) {
            LOGGER.warn(
                    "{} clearBladeSegment unavailable: {}",
                    PREFIX,
                    error.toString()
            );
        }
    }

    private static URL location(Class<?> type) {
        try {
            CodeSource source = type.getProtectionDomain()
                    .getCodeSource();

            return source == null
                    ? null
                    : source.getLocation();

        } catch (RuntimeException error) {
            return null;
        }
    }

    private static String resourceHash(
            Class<?> type,
            String path
    ) {
        try (InputStream stream = type.getResourceAsStream(path)) {
            if (stream == null) {
                return "UNAVAILABLE";
            }

            MessageDigest digest = MessageDigest.getInstance(
                    "SHA-256"
            );

            byte[] buffer = new byte[16384];

            int count;

            while ((count = stream.read(buffer)) != -1) {
                digest.update(buffer, 0, count);
            }

            return HexFormat.of()
                    .withUpperCase()
                    .formatHex(digest.digest());

        } catch (Exception error) {
            return "ERROR:" + error.getClass().getSimpleName();
        }
    }
}
