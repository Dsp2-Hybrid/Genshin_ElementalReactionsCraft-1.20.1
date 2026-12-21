package com.dsp2.genshinerc.client.render.vfx.lumenfx;

import com.kltyton.lumenfx.gpu.gl.DirectGlShaderPreprocessor;
import com.kltyton.lumenfx.gpu.pipeline.LumenShaderDefines;
import com.kltyton.lumenfx.gpu.pipeline.LumenShaderType;
import com.mojang.logging.LogUtils;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import org.slf4j.Logger;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashSet;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;


@SuppressWarnings({"deprecation", "removal"})
public final class LumenFxShaderImports {
    private static final Logger LOGGER = LogUtils.getLogger();

    private static final Pattern IMPORT =
            Pattern.compile("(?m)^[\\t ]*#[\\t ]*moj_import\\b");

    private static final String MATERIAL_ROOT =
            "lumenfx/effects/ns_slashtrail_electric_mc/";

    private static final Set<String> HOST_VERTEX_SHADERS = Set.of(
            "core/niagara_gpu_ribbon",
            "core/niagara_gpu_sprite",
            "core/niagara_gpu_mesh",
            "core/instance_sprite",
            "core/instance_mesh",
            "core/instance_ribbon"
    );

    private static final int MAX_INCLUDE_BYTES =
            4 * 1024 * 1024;

    private static final int MAX_INCLUDE_COUNT = 256;

    private LumenFxShaderImports() {
    }

    public static String prepare(
            ResourceLocation id,
            LumenShaderType type,
            String source
    ) {
        if (id == null ||
                type == null ||
                source == null ||
                source.isEmpty()) {
            return source;
        }

        if (!supports(id, type)) {
            return source;
        }

        if (!IMPORT.matcher(source).find()) {
            return source;
        }

        ResourceManager resources =
                Minecraft.getInstance().getResourceManager();

        ResourceLocation sourceFile =
                shaderFile(id, type);

        Set<ResourceLocation> requested =
                new LinkedHashSet<>();

        LOGGER.info(
                "[GERC-LFX-GLSL] BEGIN id={} type={} length={}",
                id,
                type,
                source.length()
        );

        try {
            String expanded =
                    DirectGlShaderPreprocessor.preprocess(
                            source,
                            sourceFile,
                            LumenShaderDefines.EMPTY,
                            include -> resolve(
                                    resources,
                                    requested,
                                    include
                            )
                    );

            if (expanded == null || expanded.isBlank()) {
                throw new IllegalStateException(
                        "Empty preprocessed shader: " + id
                );
            }

            if (IMPORT.matcher(expanded).find()) {
                throw new IllegalStateException(
                        "Unresolved #moj_import after preprocessing: " + id
                );
            }

            LOGGER.info(
                    "[GERC-LFX-GLSL] READY id={} type={} raw={} expanded={} includes={}",
                    id,
                    type,
                    source.length(),
                    expanded.length(),
                    requested.size()
            );

            return expanded;
        } catch (RuntimeException error) {
            LOGGER.error(
                    "[GERC-LFX-GLSL] FAILED id={} type={} requested={}",
                    id,
                    type,
                    requested,
                    error
            );

            throw error;
        }
    }

    private static boolean supports(
            ResourceLocation id,
            LumenShaderType type
    ) {
        String namespace = id.getNamespace();

        String path = id.getPath();

        if (path.startsWith("shaders/")) {
            path = path.substring("shaders/".length());
        }

        String extension = type.extension();

        if (path.endsWith(extension)) {
            path = path.substring(
                    0,
                    path.length() - extension.length()
            );
        }

        if ("genshinerc".equals(namespace)) {
            return path.startsWith(MATERIAL_ROOT)
                    || path.startsWith("lumenfx/effects/ns_gerc_astral_mc/")
                    || path.startsWith("lumenfx/effects/ns_gerc_astral_accents_mc/")
                    || path.startsWith("lumenfx/effects/ns_gerc_vesperbloom_mc/")
                    || path.startsWith("lumenfx/effects/ns_gerc_vesperbloom_accents_mc/");
        }

        if (!"lumenfx".equals(namespace)) {
            return false;
        }

        return type == LumenShaderType.VERTEX &&
                HOST_VERTEX_SHADERS.contains(path);
    }

    private static ResourceLocation shaderFile(
            ResourceLocation id,
            LumenShaderType type
    ) {
        String path = id.getPath();

        if (!path.startsWith("shaders/")) {
            path = "shaders/" + path;
        }

        if (!path.endsWith(type.extension())) {
            path = path + type.extension();
        }

        return new ResourceLocation(
                id.getNamespace(),
                path
        );
    }

    private static String resolve(
            ResourceManager resources,
            Set<ResourceLocation> requested,
            ResourceLocation include
    ) {
        if (include == null) {
            return null;
        }

        String path = include.getPath();

        if (path.contains("..") ||
                path.startsWith("/") ||
                path.contains("\\")) {
            throw new IllegalArgumentException(
                    "Invalid shader include: " + include
            );
        }

        if (!path.startsWith("shaders/")) {
            return null;
        }

        requested.add(include);

        if (requested.size() > MAX_INCLUDE_COUNT) {
            throw new IllegalStateException(
                    "Too many GLSL imports"
            );
        }

        Optional<Resource> resource =
                resources.getResource(include);

        if (resource.isEmpty()) {
            LOGGER.warn(
                    "[GERC-LFX-GLSL] MISSING INCLUDE {}",
                    include
            );

            return null;
        }

        try (InputStream stream = resource.get().open()) {
            byte[] bytes = stream.readNBytes(
                    MAX_INCLUDE_BYTES + 1
            );

            if (bytes.length > MAX_INCLUDE_BYTES) {
                throw new IOException(
                        "Shader include exceeds size limit: " +
                                include
                );
            }

            String text = new String(
                    bytes,
                    StandardCharsets.UTF_8
            );

            if (!text.isEmpty() &&
                    text.charAt(0) == '\uFEFF') {
                text = text.substring(1);
            }

            LOGGER.debug(
                    "[GERC-LFX-GLSL] INCLUDE {} from {} bytes={}",
                    include,
                    resource.get().sourcePackId(),
                    bytes.length
            );

            return text;
        } catch (IOException error) {
            throw new UncheckedIOException(
                    "Cannot read shader include " + include,
                    error
            );
        }
    }
}
