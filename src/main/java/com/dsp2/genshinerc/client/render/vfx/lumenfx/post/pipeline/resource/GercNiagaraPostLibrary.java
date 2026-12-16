package com.dsp2.genshinerc.client.render.vfx.lumenfx.post.pipeline.resource;

import com.dsp2.genshinerc.client.render.vfx.lumenfx.post.GercEffectPostProfiles;
import com.dsp2.genshinerc.client.render.vfx.lumenfx.post.GercNiagaraStyle;
import com.dsp2.genshinerc.client.render.vfx.lumenfx.post.pipeline.api.GercNiagaraPostChain;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.logging.LogUtils;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterClientReloadListenersEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.slf4j.Logger;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

@SuppressWarnings({"deprecation", "removal"})
@Mod.EventBusSubscriber(
        modid = "genshinerc",
        value = Dist.CLIENT,
        bus = Mod.EventBusSubscriber.Bus.MOD
)
public final class GercNiagaraPostLibrary {
    private static final Logger LOGGER = LogUtils.getLogger();

    private static final String ROOT =
            "vfx/unreal/niagara/post_processing/";

    private static final String CHAINS = ROOT + "chains";
    private static final String BINDINGS = ROOT + "bindings";

    private static final Set<String> BLOOM_KEYS = Set.of(
            "intensity",
            "threshold",
            "knee",
            "radius",
            "scatter",
            "saturation",
            "limit",
            "anamorphic",
            "red",
            "green",
            "blue"
    );

    private record Library(
            Map<ResourceLocation, GercNiagaraPostChain> chains,
            Map<ResourceLocation, GercNiagaraPostChain> effects,
            Map<ResourceLocation, GercNiagaraPostChain> sources,
            long generation
    ) {
    }

    private static volatile Library current =
            new Library(Map.of(), Map.of(), Map.of(), 0L);

    private static volatile long failures;

    private GercNiagaraPostLibrary() {
    }

    @SubscribeEvent
    public static void register(RegisterClientReloadListenersEvent event) {
        event.registerReloadListener(
                (ResourceManagerReloadListener) GercNiagaraPostLibrary::reload
        );
    }

    public static GercNiagaraPostChain chain(ResourceLocation id) {
        return current.chains().get(id);
    }

    public static GercNiagaraPostChain effect(ResourceLocation id) {
        return current.effects().get(id);
    }

    public static GercNiagaraPostChain source(ResourceLocation id) {
        return current.sources().get(id);
    }

    public static Set<ResourceLocation> ids() {
        return current.chains().keySet();
    }

    private static JsonObject read(Resource resource) throws Exception {
        try (var reader = new InputStreamReader(
                resource.open(),
                StandardCharsets.UTF_8
        )) {
            return JsonParser.parseReader(reader).getAsJsonObject();
        }
    }

    private static ResourceLocation id(String text) {
        ResourceLocation id = ResourceLocation.tryParse(text);

        if (id == null) {
            throw new IllegalArgumentException("Invalid identifier: " + text);
        }

        return id;
    }

    private static boolean enabled(JsonObject object) {
        return !object.has("enabled")
                || object.get("enabled").getAsBoolean();
    }

    private static void version(JsonObject object) {
        if (!object.has("version")
                || object.get("version").getAsInt() != 1) {
            throw new IllegalArgumentException("Expected version 1");
        }
    }

    private static float number(JsonElement element) {
        if (!element.isJsonPrimitive()
                || !element.getAsJsonPrimitive().isNumber()) {
            throw new IllegalArgumentException("Expected a number");
        }

        float value = element.getAsFloat();

        if (!Float.isFinite(value)) {
            throw new IllegalArgumentException("Non-finite value");
        }

        return value;
    }

    private static GercNiagaraPostChain parse(JsonObject object) {
        version(object);

        GercNiagaraPostChain.Builder builder =
                GercNiagaraPostChain.builder();

        var passes = object.getAsJsonArray("passes");

        if (passes == null || passes.size() > 32) {
            throw new IllegalArgumentException("Invalid pass array");
        }

        for (JsonElement element : passes) {
            JsonObject node = element.getAsJsonObject();

            if (!enabled(node)) {
                continue;
            }

            String type = node.get("type")
                    .getAsString()
                    .toLowerCase(Locale.ROOT);

            JsonObject parameters =
                    node.has("parameters")
                            ? node.getAsJsonObject("parameters")
                            : new JsonObject();

            if (type.equals("bloom")) {
                GercEffectPostProfiles.Profile profile =
                        GercEffectPostProfiles.builtin();

                for (var entry : parameters.entrySet()) {
                    String key = entry.getKey();

                    if (!BLOOM_KEYS.contains(key)) {
                        throw new IllegalArgumentException(
                                "Unknown Bloom parameter: " + key
                        );
                    }

                    profile = profile.with(
                            key,
                            number(entry.getValue())
                    );
                }

                builder.bloom(profile);
                continue;
            }

            if (type.equals("style")) {
                GercNiagaraStyle.Profile profile =
                        GercNiagaraStyle.builder();

                for (var entry : parameters.entrySet()) {
                    var parameter = GercNiagaraStyle.Param.valueOf(
                            entry.getKey().toUpperCase(Locale.ROOT)
                    );

                    float value = number(entry.getValue());

                    if (value < parameter.minimum()
                            || value > parameter.maximum()) {
                        throw new IllegalArgumentException(
                                "Style parameter outside range: " + parameter
                        );
                    }

                    profile = profile.with(
                            parameter,
                            value
                    );
                }

                builder.style(profile);
                continue;
            }

            GercNiagaraStyle.Param parameter =
                    GercNiagaraStyle.Param.valueOf(
                            type.toUpperCase(Locale.ROOT)
                    );

            if (!node.has("value")) {
                throw new IllegalArgumentException(
                        "Missing value for " + type
                );
            }

            float value = number(node.get("value"));

            if (value < parameter.minimum()
                    || value > parameter.maximum()) {
                throw new IllegalArgumentException(
                        "Style parameter outside range: " + parameter
                );
            }

            builder.parameter(parameter, value);
        }

        return builder.build();
    }

    private static void reload(ResourceManager manager) {
        Map<ResourceLocation, GercNiagaraPostChain> chains =
                new LinkedHashMap<>();

        Map<ResourceLocation, GercNiagaraPostChain> effects =
                new LinkedHashMap<>();

        Map<ResourceLocation, GercNiagaraPostChain> sources =
                new LinkedHashMap<>();

        ResourceLocation loading = null;

        try {
            var files = manager.listResources(
                    CHAINS,
                    key -> key.getPath().endsWith(".json")
            );

            for (var entry : files.entrySet()) {
                loading = entry.getKey();

                JsonObject object = read(entry.getValue());

                if (!enabled(object)) {
                    continue;
                }

                String path = loading.getPath();

                ResourceLocation key = new ResourceLocation(
                        loading.getNamespace(),
                        path.substring(
                                CHAINS.length() + 1,
                                path.length() - 5
                        )
                );

                chains.put(key, parse(object));
            }

            var bindings = manager.listResources(
                    BINDINGS,
                    key -> key.getPath().endsWith(".json")
            );

            for (var entry : bindings.entrySet()) {
                loading = entry.getKey();

                JsonObject object = read(entry.getValue());

                if (!enabled(object)) {
                    continue;
                }

                version(object);

                boolean byEffect = object.has("effect");
                boolean bySource = object.has("source");

                if (byEffect == bySource) {
                    throw new IllegalArgumentException(
                            "Exactly one binding target is required"
                    );
                }

                ResourceLocation key = id(
                        object.get(byEffect ? "effect" : "source")
                                .getAsString()
                );

                ResourceLocation reference =
                        id(object.get("chain").getAsString());

                GercNiagaraPostChain chain = chains.get(reference);

                if (chain == null) {
                    throw new IllegalArgumentException(
                            "Unknown chain: " + reference
                    );
                }

                var target = byEffect ? effects : sources;

                if (target.putIfAbsent(key, chain) != null) {
                    throw new IllegalArgumentException(
                            "Duplicate binding: " + key
                    );
                }
            }

            current = new Library(
                    Map.copyOf(chains),
                    Map.copyOf(effects),
                    Map.copyOf(sources),
                    current.generation() + 1L
            );

            LOGGER.info(
                    "[GERC-Niagara-Pipeline] Loaded {}",
                    status()
            );
        } catch (Exception | LinkageError error) {
            failures++;

            LOGGER.error(
                    "[GERC-Niagara-Pipeline] Rejected resource {}. Keeping previous library",
                    loading,
                    error
            );
        }
    }

    public static String status() {
        Library library = current;

        return "generation=" + library.generation()
                + " chains=" + library.chains().size()
                + " effectBindings=" + library.effects().size()
                + " sourceBindings=" + library.sources().size()
                + " reloadFailures=" + failures;
    }
}
