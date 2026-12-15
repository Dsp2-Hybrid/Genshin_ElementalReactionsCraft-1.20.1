package com.dsp2.genshinerc.client.render.vfx.lumenfx;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.mojang.logging.LogUtils;
import net.minecraft.resources.ResourceLocation;
import org.slf4j.Logger;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Base64;
import java.util.List;
import java.util.Locale;

public final class GercNiagaraLinearColors {

    private static final Logger LOGGER =
            LogUtils.getLogger();

    public enum Source {
        INSTANCE_OVERRIDE,
        INSTANCE_NUMERIC,
        INSTANCE_STORE
    }

    public enum Encoding {
        LINEAR,
        SRGB
    }

    public record Result(
            String parameter,
            Source source,
            float red,
            float green,
            float blue,
            float alpha,
            int offset
    ) {

        public float peak() {
            return Math.max(
                    red,
                    Math.max(green, blue)
            );
        }

        public float saturation() {
            float high = peak();

            if (high <= 0.000001f) {
                return 0f;
            }

            float low = Math.min(
                    red,
                    Math.min(green, blue)
            );

            return (high - low) / high;
        }

        public boolean hdr() {
            return peak() > 1f;
        }

        public boolean neutralMultiplier() {
            return Math.abs(red - 1f) < 0.00001f
                    && Math.abs(green - 1f) < 0.00001f
                    && Math.abs(blue - 1f) < 0.00001f;
        }

        public int rgb(Encoding encoding) {
            float high = peak();

            if (high <= 0.000001f || alpha <= 0f) {
                return 0;
            }

            float r = red / high;
            float g = green / high;
            float b = blue / high;

            if (encoding == Encoding.SRGB) {
                r = linearToSrgb(r);
                g = linearToSrgb(g);
                b = linearToSrgb(b);
            }

            return channel(r) << 16
                    | channel(g) << 8
                    | channel(b);
        }

        public int linearRgb() {
            return rgb(Encoding.LINEAR);
        }

        public int srgb() {
            return rgb(Encoding.SRGB);
        }

        public String hex(Encoding encoding) {
            return String.format(
                    Locale.ROOT,
                    "#%06X",
                    rgb(encoding)
            );
        }
    }

    private static final int MAX_STORE_BYTES =
            4 * 1024 * 1024;

    private static final List<String> PARAMETERS =
            List.of(
                    "User.LightColor",
                    "User.EmissiveColor",
                    "User.Color",
                    "User.MainColor",
                    "User.BaseColor",
                    "User.GlowColor",
                    "User.TintColor",
                    "User.Colour"
            );

    private static volatile Encoding encoding =
            Encoding.SRGB;

    private GercNiagaraLinearColors() {
    }

    public static Encoding encoding() {
        return encoding;
    }

    public static void setEncoding(Encoding value) {
        if (value != null) {
            encoding = value;
        }
    }

    public static GercNiagaraLightColors.Sample sample(
            ResourceLocation source,
            JsonObject root
    ) {
        Result result = resolve(root);

        if (result == null) {
            return null;
        }

        LOGGER.info(
                "[GERC-LightColor-V2] source={} store={} parameter={} offset={} rgba=({}, {}, {}, {}) peak={} linear={} srgb={}",
                source,
                result.source(),
                result.parameter(),
                result.offset(),
                result.red(),
                result.green(),
                result.blue(),
                result.alpha(),
                result.peak(),
                result.hex(Encoding.LINEAR),
                result.hex(Encoding.SRGB)
        );

        if (result.neutralMultiplier()
                && result.alpha() > 0f) {
            return null;
        }

        return new GercNiagaraLightColors.Sample(
                result.rgb(encoding),
                GercNiagaraLightColors.Origin.USER_COLOR,
                1f,
                result.alpha() > 0f
                        ? result.peak()
                        : 0f
        );
    }

    public static Result resolve(JsonObject root) {
        return resolve(root, PARAMETERS);
    }

    public static Result resolve(
            JsonObject root,
            List<String> parameters
    ) {
        JsonObject niagara = object(root, "niagara");

        if (niagara == null
                || parameters == null
                || parameters.isEmpty()) {
            return null;
        }

        JsonObject stores = object(
                niagara,
                "instance_stores"
        );

        Result result = readStore(
                object(stores, "override"),
                parameters,
                Source.INSTANCE_OVERRIDE
        );

        if (result != null) {
            return result;
        }

        result = readStore(
                object(niagara, "instance_numeric"),
                parameters,
                Source.INSTANCE_NUMERIC
        );

        if (result != null) {
            return result;
        }

        return readStore(
                object(stores, "instance"),
                parameters,
                Source.INSTANCE_STORE
        );
    }

    private static Result readStore(
            JsonObject store,
            List<String> parameters,
            Source source
    ) {
        if (store == null) {
            return null;
        }

        JsonElement variables = store.get("variables");

        if (variables == null || !variables.isJsonArray()) {
            return null;
        }

        String data = string(store, "data");

        if (data == null
                || data.isEmpty()
                || data.length() > ((MAX_STORE_BYTES + 2) / 3) * 4) {
            return null;
        }

        ByteBuffer buffer = null;

        for (String parameter : parameters) {
            if (parameter == null || parameter.isBlank()) {
                continue;
            }

            for (JsonElement element : variables.getAsJsonArray()) {
                if (!element.isJsonObject()) {
                    continue;
                }

                JsonObject variable = element.getAsJsonObject();

                String name = string(variable, "name");

                if (!parameter.equalsIgnoreCase(name)) {
                    continue;
                }

                if (!"/Script/CoreUObject.LinearColor".equals(
                        string(variable, "source_type")
                )) {
                    continue;
                }

                int offset = integer(variable, "offset");

                int bytes = integer(variable, "bytes");

                if (offset < 0
                        || offset > MAX_STORE_BYTES - 16
                        || bytes != 16) {
                    continue;
                }

                if (buffer == null) {
                    try {
                        byte[] decoded =
                                Base64.getDecoder().decode(data);

                        if (decoded.length > MAX_STORE_BYTES) {
                            return null;
                        }

                        buffer = ByteBuffer.wrap(decoded)
                                .order(ByteOrder.LITTLE_ENDIAN);

                    } catch (IllegalArgumentException error) {
                        return null;
                    }
                }

                if (offset > buffer.limit() - 16) {
                    continue;
                }

                float red = buffer.getFloat(offset);

                float green = buffer.getFloat(offset + 4);

                float blue = buffer.getFloat(offset + 8);

                float alpha = buffer.getFloat(offset + 12);

                if (!Float.isFinite(red)
                        || !Float.isFinite(green)
                        || !Float.isFinite(blue)
                        || !Float.isFinite(alpha)
                        || red < 0f
                        || green < 0f
                        || blue < 0f
                        || alpha < 0f) {
                    continue;
                }

                return new Result(
                        name,
                        source,
                        red,
                        green,
                        blue,
                        alpha,
                        offset
                );
            }
        }

        return null;
    }

    public static float linearToSrgb(float value) {
        if (!Float.isFinite(value) || value <= 0f) {
            return 0f;
        }

        if (value >= 1f) {
            return 1f;
        }

        if (value <= 0.0031308f) {
            return value * 12.92f;
        }

        return 1.055f
                * (float) Math.pow(value, 1.0 / 2.4)
                - 0.055f;
    }

    private static int channel(float value) {
        return Math.round(
                Math.max(
                        0f,
                        Math.min(1f, value)
                ) * 255f
        );
    }

    private static JsonObject object(
            JsonObject parent,
            String name
    ) {
        if (parent == null) {
            return null;
        }

        JsonElement element = parent.get(name);

        return element != null && element.isJsonObject()
                ? element.getAsJsonObject()
                : null;
    }

    private static String string(
            JsonObject parent,
            String name
    ) {
        JsonElement element = parent.get(name);

        if (element == null
                || !element.isJsonPrimitive()
                || !element.getAsJsonPrimitive().isString()) {
            return null;
        }

        return element.getAsString();
    }

    private static int integer(
            JsonObject parent,
            String name
    ) {
        JsonElement element = parent.get(name);

        if (element == null
                || !element.isJsonPrimitive()
                || !element.getAsJsonPrimitive().isNumber()) {
            return -1;
        }

        try {
            return element.getAsBigDecimal().intValueExact();
        } catch (RuntimeException error) {
            return -1;
        }
    }
}
