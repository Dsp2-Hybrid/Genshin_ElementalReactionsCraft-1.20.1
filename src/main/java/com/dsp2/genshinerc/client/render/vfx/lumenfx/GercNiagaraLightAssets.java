package com.dsp2.genshinerc.client.render.vfx.lumenfx;

import com.dsp2.genshinerc.client.render.vfx.lumenfx.GercNiagaraLightColors.Origin;
import com.dsp2.genshinerc.client.render.vfx.lumenfx.GercNiagaraLightColors.Sample;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.logging.LogUtils;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimplePreparableReloadListener;
import net.minecraft.util.profiling.ProfilerFiller;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterClientReloadListenersEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.slf4j.Logger;

import java.io.InputStream;
import java.io.Reader;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

@SuppressWarnings({"deprecation", "removal"})
@Mod.EventBusSubscriber(
        modid = "genshinerc",
        value = Dist.CLIENT,
        bus = Mod.EventBusSubscriber.Bus.MOD
)
public final class GercNiagaraLightAssets {

    private static final Logger LOGGER = LogUtils.getLogger();

    private static final String PREFIX = "lumenfx/effects/";

    private static final int MAX_TEXTURES = 12;

    private static final int SAMPLE_SIDE = 32;

    private GercNiagaraLightAssets() {
    }

    @SubscribeEvent
    public static void register(
            RegisterClientReloadListenersEvent event
    ) {
        event.registerReloadListener(new Loader());
    }

    private static final class Loader extends
            SimplePreparableReloadListener<Map<ResourceLocation, Sample>> {

        @Override
        protected Map<ResourceLocation, Sample> prepare(
                ResourceManager manager,
                ProfilerFiller profiler
        ) {
            Map<ResourceLocation, Sample> result = new HashMap<>();

            Map<ResourceLocation, Optional<Sample>> textureCache =
                    new HashMap<>();

            Map<ResourceLocation, Resource> resources =
                    manager.listResources(
                            "lumenfx/effects",
                            id -> id.getPath().endsWith(".json")
                    );

            for (var entry : resources.entrySet()) {
                ResourceLocation id = entry.getKey();

                String path = id.getPath();

                if (!path.startsWith(PREFIX)
                        || path.length() <= PREFIX.length() + 5) {
                    continue;
                }

                try (Reader reader = entry.getValue().openAsReader()) {
                    JsonElement document = JsonParser.parseReader(reader);

                    if (!document.isJsonObject()) {
                        continue;
                    }

                    JsonObject root = document.getAsJsonObject();

                    if (!root.has("materials")) {
                        continue;
                    }

                    ResourceLocation source = new ResourceLocation(
                            id.getNamespace(),
                            path.substring(
                                    PREFIX.length(),
                                    path.length() - 5
                            )
                    );

                    Sample sample = GercNiagaraLinearColors.sample(
                            source,
                            root
                    );

                    if (sample == null) {
                        sample = analyze(
                                manager,
                                root,
                                textureCache
                        );
                    }

                    if (sample != null) {
                        result.put(source, sample);

                        LOGGER.info(
                                "[GERC-LightColor] {} -> {} {} confidence={}",
                                source,
                                sample.hex(),
                                sample.origin(),
                                sample.confidence()
                        );
                    } else {
                        LOGGER.info(
                                "[GERC-LightColor] {} -> FALLBACK",
                                source
                        );
                    }
                } catch (Exception error) {
                    LOGGER.warn(
                            "[GERC-LightColor] Cannot inspect {}",
                            id,
                            error
                    );
                }
            }

            return result;
        }

        @Override
        protected void apply(
                Map<ResourceLocation, Sample> prepared,
                ResourceManager manager,
                ProfilerFiller profiler
        ) {
            GercNiagaraLightColors.publish(prepared);

            LOGGER.info(
                    "[GERC-LightColor] Reload completed, cached={}",
                    prepared.size()
            );
        }
    }

    private static Sample analyze(
            ResourceManager manager,
            JsonObject root,
            Map<ResourceLocation, Optional<Sample>> textureCache
    ) {
        Candidates candidates = new Candidates();

        scan(root, "", candidates, 0);

        Sample semantic = candidates.best();

        if (semantic != null) {
            return semantic;
        }

        JsonElement materials = root.get("materials");

        if (materials == null || !materials.isJsonObject()) {
            return null;
        }

        Set<ResourceLocation> textures = new LinkedHashSet<>();

        for (var entry : materials.getAsJsonObject().entrySet()) {
            if (!entry.getValue().isJsonObject()) {
                continue;
            }

            JsonObject material = entry.getValue().getAsJsonObject();

            JsonElement element = material.get("textures");

            if (element == null || !element.isJsonObject()) {
                continue;
            }

            for (var sampler : element.getAsJsonObject().entrySet()) {
                if (!sampler.getValue().isJsonPrimitive()
                        || !sampler.getValue().getAsJsonPrimitive().isString()) {
                    continue;
                }

                ResourceLocation texture = ResourceLocation.tryParse(
                        sampler.getValue().getAsString()
                );

                if (texture == null || !usableTexture(texture)) {
                    continue;
                }

                if (textures.size() < MAX_TEXTURES) {
                    textures.add(texture);
                }
            }
        }

        Sample best = null;

        for (ResourceLocation texture : textures) {
            Optional<Sample> value = textureCache.computeIfAbsent(
                    texture,
                    key -> Optional.ofNullable(
                            sampleTexture(manager, key)
                    )
            );

            if (value.isEmpty()) {
                continue;
            }

            Sample sample = value.get();

            if (best == null || sample.confidence() > best.confidence()) {
                best = sample;
            }
        }

        return best;
    }

    private static boolean usableTexture(ResourceLocation texture) {
        String path = texture.getPath().toLowerCase(Locale.ROOT);

        if (!path.endsWith(".png")) {
            return false;
        }

        return !path.contains("normal")
                && !path.contains("roughness")
                && !path.contains("metallic")
                && !path.contains("distortion")
                && !path.contains("noise")
                && !path.contains("flowmap")
                && !path.contains("vectorfield")
                && !path.contains("mask")
                && !path.endsWith("_n.png")
                && !path.endsWith("_orm.png");
    }

    private static final class Candidates {

        Sample user;

        Sample curve;

        Sample emissive;

        int visited;

        void add(Sample sample) {
            if (sample == null) {
                return;
            }

            switch (sample.origin()) {
                case USER_COLOR -> user = stronger(user, sample);
                case COLOR_CURVE -> curve = stronger(curve, sample);
                case EMISSIVE -> emissive = stronger(emissive, sample);
                default -> {
                }
            }
        }

        Sample best() {
            if (user != null) {
                return user;
            }

            return curve != null ? curve : emissive;
        }

        private static Sample stronger(
                Sample first,
                Sample second
        ) {
            return first == null
                    || second.confidence() > first.confidence()
                    ? second
                    : first;
        }
    }

    private static void scan(
            JsonElement element,
            String parent,
            Candidates output,
            int depth
    ) {
        if (element == null
                || element.isJsonNull()
                || depth > 18
                || output.visited >= 30000) {
            return;
        }

        output.visited++;

        if (element.isJsonArray()) {
            JsonArray array = element.getAsJsonArray();

            int count = Math.min(array.size(), 128);

            for (int index = 0; index < count; index++) {
                JsonElement child = array.get(index);

                if (child.isJsonObject() || child.isJsonArray()) {
                    scan(child, parent, output, depth + 1);
                }
            }

            return;
        }

        if (!element.isJsonObject()) {
            return;
        }

        JsonObject object = element.getAsJsonObject();

        String name = text(object, "name");

        if (name == null) {
            name = text(object, "parameter_name");
        }

        if (name != null) {
            Origin origin = classify(normalize(name), parent);

            if (origin != null) {
                for (String key : new String[]{
                        "value",
                        "default",
                        "default_value",
                        "color",
                        "data"
                }) {
                    output.add(readColor(object.get(key), origin));
                }
            }
        }

        for (var entry : object.entrySet()) {
            String key = normalize(entry.getKey());

            JsonElement value = entry.getValue();

            Origin origin = classify(key, parent);

            if (origin != null) {
                output.add(readColor(value, origin));

                if (origin == Origin.COLOR_CURVE
                        && value.isJsonArray()) {
                    JsonArray points = value.getAsJsonArray();

                    int limit = Math.min(points.size(), 64);

                    for (int index = 0; index < limit; index++) {
                        JsonElement point = points.get(index);

                        output.add(readColor(point, origin));

                        if (point.isJsonObject()) {
                            output.add(readColor(
                                    point.getAsJsonObject().get("value"),
                                    origin
                            ));
                        }
                    }
                }
            }

            if (!value.isJsonObject() && !value.isJsonArray()) {
                continue;
            }

            if (key.equals("bytecode")
                    || key.equals("spirv")
                    || key.equals("shadercode")
                    || key.equals("indices")
                    || key.equals("vertices")
                    || key.equals("compileddata")) {
                continue;
            }

            scan(
                    value,
                    key,
                    output,
                    depth + 1
            );
        }
    }

    private static Origin classify(
            String key,
            String parent
    ) {
        if (key.equals("usercolor")
                || key.equals("usercolour")
                || key.equals("userlightcolor")
                || key.equals("usermaincolor")
                || key.equals("userbasecolor")
                || key.equals("useremissivecolor")
                || key.equals("usertintcolor")) {
            return Origin.USER_COLOR;
        }

        if ((parent.equals("userparameters")
                || parent.equals("userparams")
                || parent.equals("user"))
                && (key.equals("color")
                || key.equals("maincolor")
                || key.equals("basecolor")
                || key.equals("lightcolor")
                || key.equals("emissivecolor"))) {
            return Origin.USER_COLOR;
        }

        if (key.equals("colorcurve")
                || key.equals("particlecolorcurve")
                || key.equals("emissivecolorcurve")) {
            return Origin.COLOR_CURVE;
        }

        if (key.equals("emissivecolor")
                || key.equals("emissiveconstant")
                || key.equals("emissioncolor")
                || key.equals("glowcolor")
                || key.equals("lightcolor")) {
            return Origin.EMISSIVE;
        }

        return null;
    }

    private static String normalize(String value) {
        return value.toLowerCase(Locale.ROOT)
                .replace("_", "")
                .replace(".", "")
                .replace("-", "")
                .replace(" ", "");
    }

    private static String text(
            JsonObject object,
            String key
    ) {
        JsonElement value = object.get(key);

        if (value == null
                || !value.isJsonPrimitive()
                || !value.getAsJsonPrimitive().isString()) {
            return null;
        }

        return value.getAsString();
    }

    private static Sample readColor(
            JsonElement element,
            Origin origin
    ) {
        if (element == null || element.isJsonNull()) {
            return null;
        }

        float red;
        float green;
        float blue;
        float alpha = 1f;

        if (element.isJsonArray()) {
            JsonArray array = element.getAsJsonArray();

            if (array.size() != 3 && array.size() != 4) {
                return null;
            }

            red = number(array.get(0));
            green = number(array.get(1));
            blue = number(array.get(2));

            if (array.size() == 4) {
                alpha = number(array.get(3));
            }

        } else if (element.isJsonObject()) {
            JsonObject object = element.getAsJsonObject();

            red = channel(object, "r", "R");
            green = channel(object, "g", "G");
            blue = channel(object, "b", "B");

            if (object.has("a") || object.has("A")) {
                alpha = channel(object, "a", "A");
            }

        } else {
            return null;
        }

        if (!Float.isFinite(red)
                || !Float.isFinite(green)
                || !Float.isFinite(blue)
                || !Float.isFinite(alpha)
                || red < 0f
                || green < 0f
                || blue < 0f
                || alpha <= 0.01f) {
            return null;
        }

        float high = Math.max(red, Math.max(green, blue));

        float low = Math.min(red, Math.min(green, blue));

        if (high <= 0.0001f) {
            return null;
        }

        float saturation = (high - low) / high;

        if (saturation < 0.08f && origin != Origin.USER_COLOR) {
            return null;
        }

        if (saturation < 0.02f
                && Math.abs(high - 1f) < 0.0001f) {
            return null;
        }

        int rgb = GercNiagaraLightColors.pack(
                red / high,
                green / high,
                blue / high
        );

        float confidence = switch (origin) {
            case USER_COLOR -> 0.90f + 0.10f * saturation;
            case COLOR_CURVE -> 0.75f + 0.15f * saturation;
            case EMISSIVE -> 0.60f + 0.20f * saturation;
            default -> 0.5f;
        };

        return new Sample(rgb, origin, confidence);
    }

    private static float channel(
            JsonObject object,
            String first,
            String second
    ) {
        return number(
                object.has(first)
                        ? object.get(first)
                        : object.get(second)
        );
    }

    private static float number(JsonElement value) {
        if (value == null
                || !value.isJsonPrimitive()
                || !value.getAsJsonPrimitive().isNumber()) {
            return Float.NaN;
        }

        try {
            return value.getAsFloat();
        } catch (RuntimeException error) {
            return Float.NaN;
        }
    }

    private static Sample sampleTexture(
            ResourceManager manager,
            ResourceLocation id
    ) {
        Optional<Resource> resource = manager.getResource(id);

        if (resource.isEmpty()) {
            return null;
        }

        try (InputStream stream = resource.get().open();
             NativeImage image = NativeImage.read(stream)) {

            int width = image.getWidth();

            int height = image.getHeight();

            if (width <= 0 || height <= 0) {
                return null;
            }

            int columns = Math.min(width, SAMPLE_SIDE);

            int rows = Math.min(height, SAMPLE_SIDE);

            double[] weights = new double[24];

            double[] reds = new double[24];

            double[] greens = new double[24];

            double[] blues = new double[24];

            double total = 0.0;

            int visible = 0;

            int colorful = 0;

            for (int row = 0; row < rows; row++) {
                int y = Math.min(
                        height - 1,
                        (int) ((row + 0.5) * height / rows)
                );

                for (int column = 0; column < columns; column++) {
                    int x = Math.min(
                            width - 1,
                            (int) ((column + 0.5) * width / columns)
                    );

                    int pixel = image.getPixelRGBA(x, y);

                    float alpha = ((pixel >>> 24) & 255) / 255f;

                    float red = (pixel & 255) / 255f;

                    float green = ((pixel >>> 8) & 255) / 255f;

                    float blue = ((pixel >>> 16) & 255) / 255f;

                    float high = Math.max(red, Math.max(green, blue));

                    float low = Math.min(red, Math.min(green, blue));

                    if (alpha < 0.08f || high < 0.12f) {
                        continue;
                    }

                    visible++;

                    float saturation = (high - low) / high;

                    if (saturation < 0.18f) {
                        continue;
                    }

                    colorful++;

                    int bin = hueBin(
                            red,
                            green,
                            blue,
                            high,
                            low
                    );

                    double weight = alpha
                            * high
                            * high
                            * saturation
                            * saturation;

                    weights[bin] += weight;

                    reds[bin] += red * weight;

                    greens[bin] += green * weight;

                    blues[bin] += blue * weight;

                    total += weight;
                }
            }

            if (visible < 4
                    || colorful < 4
                    || colorful < visible * 0.06
                    || total <= 0.01) {
                return null;
            }

            int best = 0;

            double strongest = -1.0;

            for (int index = 0; index < 24; index++) {
                int previous = (index + 23) % 24;

                int next = (index + 1) % 24;

                double combined = weights[index]
                        + weights[previous] * 0.5
                        + weights[next] * 0.5;

                if (combined > strongest) {
                    strongest = combined;
                    best = index;
                }
            }

            int previous = (best + 23) % 24;

            int next = (best + 1) % 24;

            double red = reds[best]
                    + reds[previous] * 0.5
                    + reds[next] * 0.5;

            double green = greens[best]
                    + greens[previous] * 0.5
                    + greens[next] * 0.5;

            double blue = blues[best]
                    + blues[previous] * 0.5
                    + blues[next] * 0.5;

            double peak = Math.max(red, Math.max(green, blue));

            if (peak <= 0.000001) {
                return null;
            }

            double dominance = strongest / total;

            if (dominance < 0.28) {
                return null;
            }

            int rgb = GercNiagaraLightColors.pack(
                    (float) (red / peak),
                    (float) (green / peak),
                    (float) (blue / peak)
            );

            float confidence = (float) Math.min(
                    0.70,
                    0.20
                            + dominance * 0.35
                            + ((double) colorful / visible) * 0.15
            );

            return new Sample(
                    rgb,
                    Origin.TEXTURE,
                    confidence
            );

        } catch (Exception error) {
            LOGGER.debug(
                    "[GERC-LightColor] Texture sampling failed: {}",
                    id,
                    error
            );

            return null;
        }
    }

    private static int hueBin(
            float red,
            float green,
            float blue,
            float high,
            float low
    ) {
        float delta = high - low;

        if (delta <= 0.000001f) {
            return 0;
        }

        float hue;

        if (high == red) {
            hue = (green - blue) / delta;
        } else if (high == green) {
            hue = (blue - red) / delta + 2f;
        } else {
            hue = (red - green) / delta + 4f;
        }

        if (hue < 0f) {
            hue += 6f;
        }

        return Math.floorMod(
                (int) Math.floor(hue * 4f),
                24
        );
    }
}
