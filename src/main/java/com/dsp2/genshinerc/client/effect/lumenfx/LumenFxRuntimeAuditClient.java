package com.dsp2.genshinerc.client.effect.lumenfx;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.logging.LogUtils;
import net.minecraft.client.Minecraft;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterClientCommandsEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.common.Mod;
import org.slf4j.Logger;

import java.io.InputStream;
import java.io.Reader;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;

@SuppressWarnings({"deprecation", "removal"})
@Mod.EventBusSubscriber(
        modid = "genshinerc",
        value = Dist.CLIENT,
        bus = Mod.EventBusSubscriber.Bus.FORGE
)
public final class LumenFxRuntimeAuditClient {
    private static final Logger LOGGER = LogUtils.getLogger();

    private static final Path AGENT = Path.of(
            "C:\\Users\\ShiHaomiao\\Desktop\\Del\\Del.0\\gerc\\gerc_agent"
    );

    private static final Path PREVIEW = Path.of(
            "E:\\CZone\\ABN\\AN\\AN.2\\UE5\\asset\\mcue_preview"
    );

    private static final Path COMPUTE = PREVIEW.resolve(
            "assets/genshinerc/shaders/compute"
    );

    private static final String PREFIX =
            "com.kltyton.lumenfx.";

    private static final String[] CLASSES = {
            "api.client.VfxEffects",
            "api.client.EffectHandle",
            "api.client.EffectHandle$BladeSegment",
            "api.client.EffectHandle$Pose",
            "client.VfxEngine",
            "client.resource.EffectResources",
            "client.resource.shader.NiagaraEmitterShaderAbi",
            "client.resource.shader.NiagaraShaderResources",
            "client.resource.shader.NiagaraUtilityShaderResources",
            "client.resource.shader.PreparedNiagaraDrawShaders",
            "client.resource.shader.PreparedNiagaraSortShaders",
            "client.resource.shader.PreparedNiagaraIdShaders",
            "client.render.niagara.gpu.NiagaraGpuPrograms",
            "client.render.niagara.gpu.NiagaraGpuComputeStage",
            "client.resource.texture.EffectTextureLoader",
            "client.resource.texture.TextureMetadata"
    };

    private static final String[] CLASS_MARKERS = {
            "unity-texture2d-png",
            "prepareRawPng",
            "downsampleRgba8",
            "matchesUtility",
            "Niagara GPU shader engine version mismatch",
            "acf0265dd82938ee7ee971165f14f7bfea7d3808",
            "2f66b3f91297f7ad9261f18a70c836fa5472d645",
            "setBladeSegment",
            "setPose",
            "createNiagaraComponent",
            "RWInstanceCounts",
            "RWOutputFloat",
            "RWOutputInt",
            "InputFloat",
            "InputInt",
            "StaticInputFloat"
    };

    private LumenFxRuntimeAuditClient() {
    }

    @SubscribeEvent
    public static void register(
            RegisterClientCommandsEvent event
    ) {
        event.getDispatcher().register(
                Commands.literal("gercfxaudit")
                        .executes(context -> audit())
        );
    }

    private static int audit() {
        Minecraft minecraft = Minecraft.getInstance();

        ResourceManager resources =
                minecraft.getResourceManager();

        StringBuilder summary = new StringBuilder();

        StringBuilder details = new StringBuilder();

        try {
            Files.createDirectories(AGENT);

            section(summary, "RUNTIME ENVIRONMENT");

            line(summary, "Java: " + System.getProperty("java.version"));

            line(summary, "Java home: " + System.getProperty("java.home"));

            line(summary, "Game directory: " +
                    minecraft.gameDirectory.getAbsolutePath());

            line(summary, "LumenFX loaded: " +
                    ModList.get().isLoaded("lumenfx"));

            ModList.get().getModContainerById("lumenfx")
                    .ifPresent(container -> {
                        line(summary, "Mod version: " +
                                container.getModInfo().getVersion());

                        line(summary, "Mod file: " +
                                container.getModInfo()
                                        .getOwningFile()
                                        .getFile()
                                        .getFilePath());
                    });

            section(summary, "ACTUAL RUNTIME CLASSES");

            for (String className : CLASSES) {
                inspectClass(
                        PREFIX + className,
                        summary
                );
            }

            section(summary, "ACTIVE COMPUTE SHADER INDEXES");

            Map<ResourceLocation, Resource> indexResources =
                    resources.listResources(
                            "shaders/compute",
                            id -> id.getPath().endsWith("/index.json")
                    );

            List<ResourceLocation> ids =
                    new ArrayList<>(indexResources.keySet());

            ids.sort(
                    Comparator.comparing(
                            ResourceLocation::toString
                    )
            );

            Map<String, String> utilityHeads =
                    new TreeMap<>();

            Map<String, Integer> headCounts =
                    new TreeMap<>();

            int utilityCount = 0;

            for (ResourceLocation id : ids) {
                if (!id.getNamespace().equals("lumenfx")) {
                    continue;
                }

                try {
                    Resource resource = indexResources.get(id);

                    JsonObject index = read(resource);

                    String pipeline = string(
                            index,
                            "pipeline"
                    );

                    String head = string(
                            index,
                            "engineHead"
                    );

                    utilityHeads.put(pipeline, head);

                    headCounts.merge(
                            head,
                            1,
                            Integer::sum
                    );

                    utilityCount++;

                    line(summary, "");

                    line(summary, "Resource: " + id);

                    line(summary, "Source pack: " +
                            resource.sourcePackId());

                    line(summary, "Pipeline: " + pipeline);

                    line(summary, "EngineHead: " + head);

                    JsonArray programs = array(
                            index,
                            "programs"
                    );

                    line(summary, "Programs: " +
                            programs.size());

                    if (selectedUtility(pipeline)) {
                        inspectUtility(
                                resources,
                                id,
                                index,
                                details
                        );
                    }
                } catch (Exception error) {
                    line(summary, "Index error " +
                            id + ": " + error);
                }
            }

            section(summary, "UTILITY HEAD COUNTS");

            for (Map.Entry<String, Integer> entry :
                    headCounts.entrySet()) {
                line(summary, entry.getKey() +
                        " = " + entry.getValue());
            }

            line(summary, "Utility indexes: " + utilityCount);

            String drawHead = utilityHeads.get(
                    "niagara_draw_indirect"
            );

            if (drawHead == null) {
                ResourceLocation drawIndex =
                        new ResourceLocation(
                                "lumenfx",
                                "shaders/compute/niagara_draw_indirect/index.json"
                        );

                Optional<Resource> draw =
                        resources.getResource(drawIndex);

                if (draw.isPresent()) {
                    JsonObject index = read(draw.get());

                    drawHead = string(index, "engineHead");

                    inspectUtility(
                            resources,
                            drawIndex,
                            index,
                            details
                    );
                }
            }

            section(summary, "ACTIVE INDIRECT DRAW HEAD");

            line(summary, String.valueOf(drawHead));

            Map<String, String> localHeads =
                    inspectLocalPipelines(
                            summary,
                            details
                    );

            section(summary, "ABI COMPATIBILITY MATRIX");

            for (Map.Entry<String, String> entry :
                    localHeads.entrySet()) {
                line(summary, "");

                line(summary, "Emitter: " + entry.getKey());

                line(summary, "Emitter HEAD: " + entry.getValue());

                line(summary, "Draw HEAD: " + drawHead);

                if (drawHead != null &&
                        !drawHead.isBlank()) {
                    testCompatibility(
                            entry.getValue(),
                            drawHead,
                            summary
                    );
                }
            }

            section(summary, "ACTIVE RESOURCE PACK EFFECT");

            ResourceLocation effect =
                    new ResourceLocation(
                            "genshinerc",
                            "lumenfx/effects/effects/ns_slashtrail_electric_mc.json"
                    );

            Optional<Resource> active =
                    resources.getResource(effect);

            line(summary, "Effect active: " +
                    active.isPresent());

            active.ifPresent(resource ->
                    line(summary, "Effect source pack: " +
                            resource.sourcePackId())
            );

            Files.writeString(
                    AGENT.resolve("temp4.txt"),
                    summary.toString(),
                    StandardCharsets.UTF_8
            );

            Files.writeString(
                    AGENT.resolve("temp5.txt"),
                    details.toString(),
                    StandardCharsets.UTF_8
            );

            message("LumenFX runtime audit complete.");

            message("Utility indexes: " + utilityCount);

            message("Local emitter indexes: " +
                    localHeads.size());

            message("Utility HEAD: " + drawHead);

            message("Reports: temp4.txt / temp5.txt");

            return 1;
        } catch (Exception | LinkageError error) {
            LOGGER.error(
                    "[GERC-FX-AUDIT] Runtime inspection failed",
                    error
            );

            line(summary, "ERROR: " + error);

            try {
                Files.writeString(
                        AGENT.resolve("temp4.txt"),
                        summary.toString(),
                        StandardCharsets.UTF_8
                );

                Files.writeString(
                        AGENT.resolve("temp5.txt"),
                        details.toString(),
                        StandardCharsets.UTF_8
                );
            } catch (Exception ignored) {
            }

            message("Audit failed: " + error);

            return 0;
        }
    }

    private static void inspectClass(
            String className,
            StringBuilder out
    ) {
        line(out, "");

        line(out, "CLASS: " + className);

        try {
            Class<?> type = Class.forName(
                    className,
                    false,
                    LumenFxRuntimeAuditClient.class.getClassLoader()
            );

            String relative = "/" +
                    className.replace('.', '/') +
                    ".class";

            line(out, "Class resource: " +
                    type.getResource(relative));

            if (type.getProtectionDomain() != null &&
                    type.getProtectionDomain().getCodeSource() != null) {
                line(out, "Code source: " +
                        type.getProtectionDomain()
                                .getCodeSource()
                                .getLocation());
            }

            try (InputStream input =
                         type.getResourceAsStream(relative)) {
                if (input != null) {
                    byte[] bytes = input.readAllBytes();

                    String text = new String(
                            bytes,
                            StandardCharsets.ISO_8859_1
                    );

                    String hash = HexFormat.of().formatHex(
                            MessageDigest.getInstance("SHA-256")
                                    .digest(bytes)
                    );

                    line(out, "Class SHA256: " + hash);

                    for (String marker : CLASS_MARKERS) {
                        if (text.contains(marker)) {
                            line(out, "Contains: " + marker);
                        }
                    }
                }
            }

            if (className.endsWith(".EffectHandle") ||
                    className.endsWith(".VfxEffects") ||
                    className.endsWith(".NiagaraEmitterShaderAbi") ||
                    className.endsWith(".EffectHandle$Pose")) {
                Method[] methods = type.getDeclaredMethods();

                Arrays.sort(
                        methods,
                        Comparator.comparing(Method::getName)
                );

                for (Method method : methods) {
                    if (!Modifier.isPublic(
                            method.getModifiers())) {
                        continue;
                    }

                    String name = method.getName();

                    if (className.endsWith(".NiagaraEmitterShaderAbi") ||
                            name.equals("spawn") ||
                            name.equals("hasEffect") ||
                            name.equals("createNiagaraComponent") ||
                            name.equals("setBladeSegment") ||
                            name.equals("clearBladeSegment") ||
                            name.equals("setPose") ||
                            name.equals("setPosition") ||
                            name.equals("setColor") ||
                            name.equals("setScale") ||
                            name.equals("setRotation") ||
                            name.equals("setActorPosition") ||
                            name.equals("setOwnerVelocity") ||
                            name.equals("setFirstPerson") ||
                            name.equals("close") ||
                            name.equals("isAlive") ||
                            name.equals("stopping") ||
                            name.equals("at")) {
                        line(out, method.toGenericString());
                    }
                }
            }
        } catch (Exception | LinkageError error) {
            line(out, "Class inspection error: " + error);
        }
    }

    private static void testCompatibility(
            String emitterHead,
            String utilityHead,
            StringBuilder out
    ) {
        try {
            Class<?> abi = Class.forName(
                    PREFIX +
                            "client.resource.shader.NiagaraEmitterShaderAbi"
            );

            Method matches = abi.getMethod(
                    "matchesUtility",
                    String.class,
                    String.class
            );

            Object result = matches.invoke(
                    null,
                    emitterHead,
                    utilityHead
            );

            line(out, "Actual matchesUtility: " + result);

            line(out, "Identical utility control: " +
                    matches.invoke(
                            null,
                            utilityHead,
                            utilityHead
                    ));

            line(out, "Identical emitter control: " +
                    matches.invoke(
                            null,
                            emitterHead,
                            emitterHead
                    ));
        } catch (Exception | LinkageError error) {
            line(out, "ABI method error: " + error);
        }
    }

    private static Map<String, String> inspectLocalPipelines(
            StringBuilder summary,
            StringBuilder details
    ) throws Exception {
        Map<String, String> heads = new TreeMap<>();

        section(summary, "DISABLED PREVIEW PIPELINES ON DISK");

        if (!Files.isDirectory(COMPUTE)) {
            line(summary, "Missing directory: " + COMPUTE);
            return heads;
        }

        try (var paths = Files.list(COMPUTE)) {
            for (Path directory :
                    paths.filter(Files::isDirectory)
                            .sorted()
                            .toList()) {
                String name = directory.getFileName().toString();

                if (!name.matches("niagara_[0-9a-f]{64}")) {
                    continue;
                }

                Path indexFile = directory.resolve(
                        "index.json"
                );

                if (!Files.isRegularFile(indexFile)) {
                    continue;
                }

                JsonObject index = JsonParser.parseString(
                        Files.readString(
                                indexFile,
                                StandardCharsets.UTF_8
                        )
                ).getAsJsonObject();

                String head = string(
                        index,
                        "engineHead"
                );

                heads.put(name, head);

                line(summary, "");

                line(summary, "Pipeline: " + name);

                line(summary, "EngineHead: " + head);

                for (JsonElement entry :
                        array(index, "programs")) {
                    JsonObject programEntry =
                            entry.getAsJsonObject();

                    String relative = string(
                            programEntry,
                            "path"
                    );

                    Path programPath = COMPUTE.resolve(
                            relative
                    ).normalize();

                    if (!programPath.startsWith(COMPUTE) ||
                            !Files.isRegularFile(programPath)) {
                        line(summary, "Invalid program: " +
                                relative);
                        continue;
                    }

                    JsonObject program =
                            JsonParser.parseString(
                                    Files.readString(
                                            programPath,
                                            StandardCharsets.UTF_8
                                    )
                            ).getAsJsonObject();

                    describeProgram(
                            "LOCAL " + name,
                            program,
                            details
                    );
                }
            }
        }

        return heads;
    }

    private static void inspectUtility(
            ResourceManager resources,
            ResourceLocation indexId,
            JsonObject index,
            StringBuilder details
    ) {
        String pipeline = string(
                index,
                "pipeline"
        );

        section(details, "UTILITY: " + pipeline);

        line(details, "Index: " + indexId);

        line(details, "EngineHead: " +
                string(index, "engineHead"));

        JsonArray programs = array(
                index,
                "programs"
        );

        int count = 0;

        for (JsonElement entry : programs) {
            if (count >= 2) {
                break;
            }

            try {
                JsonObject programEntry =
                        entry.getAsJsonObject();

                String relative = string(
                        programEntry,
                        "path"
                );

                if (relative.contains("..") ||
                        relative.contains(":") ||
                        relative.contains("\\")) {
                    line(details, "Invalid path: " +
                            relative);

                    continue;
                }

                ResourceLocation programId =
                        new ResourceLocation(
                                indexId.getNamespace(),
                                "shaders/compute/" + relative
                        );

                Optional<Resource> resource =
                        resources.getResource(programId);

                if (resource.isEmpty()) {
                    line(details, "Program not found: " +
                            programId);
                    continue;
                }

                JsonObject program = read(
                        resource.get()
                );

                describeProgram(
                        pipeline,
                        program,
                        details
                );

                count++;
            } catch (Exception error) {
                line(details, "Utility error: " + error);
            }
        }
    }

    private static void describeProgram(
            String label,
            JsonObject program,
            StringBuilder out
    ) {
        section(out, "PROGRAM: " + label);

        line(out, "Pipeline: " +
                string(program, "pipeline"));

        line(out, "EngineHead: " +
                string(program, "engineHead"));

        line(out, "Pass: " +
                string(program, "pass"));

        JsonElement variant = program.get("variant");

        if (variant != null &&
                variant.isJsonObject()) {
            line(out, "Variant: " +
                    string(
                            variant.getAsJsonObject(),
                            "id"
                    ));
        }

        for (JsonElement stageElement :
                array(program, "stages")) {
            JsonObject stage =
                    stageElement.getAsJsonObject();

            line(out, "");
            line(out, "Stage: " + string(stage, "stage"));
            line(out, "Entry: " + string(stage, "entrypoint"));

            if (stage.has("workgroup")) {
                line(out, "Workgroup: " +
                        stage.get("workgroup"));
            }

            if (stage.has("capabilities")) {
                line(out, "Capabilities: " +
                        shorten(stage.get("capabilities"), 600));
            }

            JsonArray bindings = array(stage, "bindings");

            line(out, "Bindings: " + bindings.size());

            for (JsonElement bindingElement : bindings) {
                if (!bindingElement.isJsonObject()) {
                    continue;
                }

                JsonObject binding =
                        bindingElement.getAsJsonObject();

                JsonObject compact = new JsonObject();

                for (Map.Entry<String, JsonElement> field :
                        binding.entrySet()) {
                    JsonElement value = field.getValue();

                    if (value.isJsonPrimitive() ||
                            value.isJsonNull()) {
                        compact.add(
                                field.getKey(),
                                value
                        );
                    } else if (value.isJsonObject() &&
                            value.toString().length() < 450) {
                        compact.add(
                                field.getKey(),
                                value
                        );
                    }
                }

                line(out, "  " + shorten(compact, 850));
            }

            if (stage.has("artifacts")) {
                line(out, "Artifacts: " +
                        shorten(stage.get("artifacts"), 900));
            }

            if (stage.has("reflection") &&
                    stage.get("reflection").isJsonObject()) {
                JsonObject reflection =
                        stage.getAsJsonObject("reflection");

                line(out, "Reflection sections: " +
                        reflection.keySet());
            }
        }
    }

    private static boolean selectedUtility(
            String pipeline
    ) {
        return pipeline.equals("niagara_draw_indirect") ||
                pipeline.equals("niagara_persistent_ids") ||
                pipeline.equals("niagara_sort_key") ||
                pipeline.equals("niagara_ribbon_aggregation") ||
                pipeline.equals("niagara_ribbon_indices") ||
                pipeline.equals("niagara_ribbon_sort");
    }

    private static JsonObject read(
            Resource resource
    ) throws Exception {
        try (Reader reader = resource.openAsReader()) {
            return JsonParser.parseReader(reader)
                    .getAsJsonObject();
        }
    }

    private static JsonArray array(
            JsonObject object,
            String key
    ) {
        JsonElement value = object.get(key);

        return value != null &&
                value.isJsonArray()
                ? value.getAsJsonArray()
                : new JsonArray();
    }

    private static String string(
            JsonObject object,
            String key
    ) {
        JsonElement value = object.get(key);

        return value == null ||
                value.isJsonNull()
                ? ""
                : value.getAsString();
    }

    private static String shorten(
            JsonElement value,
            int max
    ) {
        String text = value.toString();

        return text.length() > max
                ? text.substring(0, max)
                : text;
    }

    private static void section(
            StringBuilder out,
            String name
    ) {
        out.append('\n');
        out.append("=".repeat(80));
        out.append('\n');
        out.append(name);
        out.append('\n');
        out.append("=".repeat(80));
        out.append('\n');
    }

    private static void line(
            StringBuilder out,
            String text
    ) {
        out.append(text).append('\n');
    }

    private static void message(String text) {
        LocalPlayerMessage.send(text);

        LOGGER.info(
                "[GERC-FX-AUDIT] {}",
                text
        );
    }

    private static final class LocalPlayerMessage {
        private static void send(String text) {
            Minecraft minecraft = Minecraft.getInstance();

            if (minecraft.player != null) {
                minecraft.player.displayClientMessage(
                        Component.literal(
                                "[GERC-FX-AUDIT] " + text
                        ),
                        false
                );
            }
        }
    }
}
