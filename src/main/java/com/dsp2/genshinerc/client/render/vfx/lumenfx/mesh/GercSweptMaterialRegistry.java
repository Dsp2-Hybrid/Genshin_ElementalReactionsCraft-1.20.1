package com.dsp2.genshinerc.client.render.vfx.lumenfx.mesh;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.mojang.logging.LogUtils;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.fml.loading.FMLPaths;
import net.minecraftforge.registries.ForgeRegistries;
import org.slf4j.Logger;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

public final class GercSweptMaterialRegistry {

    public enum Mode {
        GLOBAL,
        AUTOMATIC,
        REGISTERED
    }

    private static final Logger LOGGER =
            LogUtils.getLogger();

    private static final Gson GSON =
            new GsonBuilder()
                    .setPrettyPrinting()
                    .create();

    private static final Map<
            ResourceLocation,
            GercSweptMaterial.Profile
    > REGISTERED = new LinkedHashMap<>();

    private static final Map<
            ResourceLocation,
            GercSweptMaterial.Profile
    > LOCAL = new LinkedHashMap<>();

    private static boolean loaded;

    private static Mode mode = Mode.GLOBAL;

    private static long revision;

    private static final class Storage {

        int version = 1;

        String mode = "GLOBAL";

        Map<String, MaterialData> weapons =
                new LinkedHashMap<>();
    }

    private static final class MaterialData {

        String root;

        String tip;

        String core;

        Map<String, Float> parameters =
                new LinkedHashMap<>();
    }

    private GercSweptMaterialRegistry() {
    }

    public static void register(
            ResourceLocation id,
            GercSweptMaterial.Profile profile
    ) {
        REGISTERED.put(
                Objects.requireNonNull(id),
                Objects.requireNonNull(profile)
        );

        revision++;
    }

    public static void register(
            Item item,
            GercSweptMaterial.Profile profile
    ) {
        ResourceLocation id = ForgeRegistries.ITEMS.getKey(item);

        if (id == null) {
            throw new IllegalArgumentException(
                    "Unregistered entity"
            );
        }

        register(id, profile);
    }

    public static void unregister(ResourceLocation id) {
        if (REGISTERED.remove(id) != null) {
            revision++;
        }
    }

    public static GercSweptMaterial.Profile registered(
            ResourceLocation id
    ) {
        ensureLoaded();

        if (id == null) {
            return null;
        }

        GercSweptMaterial.Profile local = LOCAL.get(id);

        return local != null
                ? local
                : REGISTERED.get(id);
    }

    public static GercSweptMaterial.Profile resolve(
            ItemStack stack
    ) {
        ResourceLocation id =
                stack == null || stack.isEmpty()
                        ? null
                        : ForgeRegistries.ITEMS.getKey(
                                stack.getItem()
                        );

        return resolve(id);
    }

    public static GercSweptMaterial.Profile resolve(
            ResourceLocation id
    ) {
        ensureLoaded();

        if (mode == Mode.GLOBAL) {
            return GercSweptMaterial.current();
        }

        GercSweptMaterial.Profile profile =
                registered(id);

        if (profile != null) {
            return profile;
        }

        return mode == Mode.REGISTERED
                ? null
                : GercSweptMaterial.current();
    }

    public static void save(
            ResourceLocation id,
            GercSweptMaterial.Profile profile
    ) {
        ensureLoaded();

        Objects.requireNonNull(id);
        Objects.requireNonNull(profile);

        Map<ResourceLocation, GercSweptMaterial.Profile> next =
                new LinkedHashMap<>(LOCAL);

        next.put(id, profile);

        persist(next, mode);

        LOCAL.clear();
        LOCAL.putAll(next);

        revision++;
    }

    public static boolean removeLocal(
            ResourceLocation id
    ) {
        ensureLoaded();

        if (!LOCAL.containsKey(id)) {
            return false;
        }

        Map<ResourceLocation, GercSweptMaterial.Profile> next =
                new LinkedHashMap<>(LOCAL);

        next.remove(id);

        persist(next, mode);

        LOCAL.clear();
        LOCAL.putAll(next);

        revision++;

        return true;
    }

    public static void setMode(Mode value) {
        ensureLoaded();

        Objects.requireNonNull(value);

        persist(LOCAL, value);

        mode = value;

        revision++;
    }

    public static Mode mode() {
        ensureLoaded();

        return mode;
    }

    public static int registeredCount() {
        return REGISTERED.size();
    }

    public static int localCount() {
        ensureLoaded();

        return LOCAL.size();
    }

    public static long revision() {
        return revision;
    }

    public static Map<ResourceLocation, GercSweptMaterial.Profile>
    localProfiles() {
        ensureLoaded();

        return Map.copyOf(LOCAL);
    }

    public static String origin(ResourceLocation id) {
        ensureLoaded();

        if (LOCAL.containsKey(id)) {
            return "LOCAL";
        }

        if (REGISTERED.containsKey(id)) {
            return "REGISTERED";
        }

        return "GLOBAL";
    }

    public static Path file() {
        return FMLPaths.CONFIGDIR.get()
                .resolve("genshinerc")
                .resolve("swept-materials.json");
    }

    private static void ensureLoaded() {
        if (loaded) {
            return;
        }

        loaded = true;

        reload();
    }

    public static boolean reload() {
        Path path = file();

        loaded = true;

        if (!Files.isRegularFile(path)) {
            LOCAL.clear();

            mode = Mode.GLOBAL;

            revision++;

            return true;
        }

        try {
            Storage storage = GSON.fromJson(
                    Files.readString(
                            path,
                            StandardCharsets.UTF_8
                    ),
                    Storage.class
            );

            if (storage == null
                    || storage.version != 1
                    || storage.weapons == null
                    || storage.mode == null) {
                throw new IllegalArgumentException(
                        "Invalid swept material storage"
                );
            }

            Mode nextMode = Mode.valueOf(
                    storage.mode.toUpperCase(Locale.ROOT)
            );

            Map<ResourceLocation, GercSweptMaterial.Profile> next =
                    new LinkedHashMap<>();

            for (var entry : storage.weapons.entrySet()) {
                ResourceLocation id =
                        ResourceLocation.tryParse(
                                entry.getKey()
                        );

                if (id == null || entry.getValue() == null) {
                    throw new IllegalArgumentException(
                            "Invalid material registration: "
                                    + entry.getKey()
                    );
                }

                next.put(
                        id,
                        decode(entry.getValue())
                );
            }

            LOCAL.clear();

            LOCAL.putAll(next);

            mode = nextMode;

            revision++;

            LOGGER.info(
                    "[GERC-MeshRegistry] Loaded {} profiles, mode={}",
                    LOCAL.size(),
                    mode
            );

            return true;

        } catch (Exception error) {
            LOGGER.error(
                    "[GERC-MeshRegistry] Reload failed",
                    error
            );

            return false;
        }
    }

    private static GercSweptMaterial.Profile decode(
            MaterialData data
    ) {
        GercSweptMaterial.Profile profile =
                GercSweptMaterial.builder();

        profile = profile.colors(
                parseColor(data.root, profile.root()),
                parseColor(data.tip, profile.tip()),
                parseColor(data.core, profile.core())
        );

        if (data.parameters != null) {
            for (GercSweptMaterial.Param parameter
                    : GercSweptMaterial.Param.values()) {

                Float value = data.parameters.get(
                        parameter.key()
                );

                if (value == null) {
                    continue;
                }

                if (!Float.isFinite(value)) {
                    throw new IllegalArgumentException(
                            "Non-finite material parameter"
                    );
                }

                profile = profile.with(
                        parameter,
                        value
                );
            }
        }

        return profile;
    }

    private static int parseColor(
            String value,
            int fallback
    ) {
        if (value == null || value.isBlank()) {
            return fallback;
        }

        String text = value.trim();

        if (text.startsWith("#")) {
            text = text.substring(1);
        }

        if (!text.matches("[0-9a-fA-F]{6}")) {
            throw new IllegalArgumentException(
                    "Invalid material color: " + value
            );
        }

        return Integer.parseInt(text, 16);
    }

    private static MaterialData encode(
            GercSweptMaterial.Profile profile
    ) {
        MaterialData data = new MaterialData();

        data.root = hex(profile.root());

        data.tip = hex(profile.tip());

        data.core = hex(profile.core());

        for (GercSweptMaterial.Param parameter
                : GercSweptMaterial.Param.values()) {

            data.parameters.put(
                    parameter.key(),
                    profile.get(parameter)
            );
        }

        return data;
    }

    private static String hex(int value) {
        return String.format(
                Locale.ROOT,
                "#%06X",
                value & 0xFFFFFF
        );
    }

    private static void persist(
            Map<ResourceLocation, GercSweptMaterial.Profile> values,
            Mode selectedMode
    ) {
        Storage storage = new Storage();

        storage.mode = selectedMode.name();

        for (var entry : values.entrySet()) {
            storage.weapons.put(
                    entry.getKey().toString(),
                    encode(entry.getValue())
            );
        }

        Path target = file();

        Path temporary = null;

        try {
            Files.createDirectories(
                    target.getParent()
            );

            temporary = Files.createTempFile(
                    target.getParent(),
                    "swept-materials-",
                    ".tmp"
            );

            Files.writeString(
                    temporary,
                    GSON.toJson(storage),
                    StandardCharsets.UTF_8
            );

            try {
                Files.move(
                        temporary,
                        target,
                        StandardCopyOption.ATOMIC_MOVE,
                        StandardCopyOption.REPLACE_EXISTING
                );
            } catch (
                    java.nio.file.AtomicMoveNotSupportedException error
            ) {
                Files.move(
                        temporary,
                        target,
                        StandardCopyOption.REPLACE_EXISTING
                );
            }

        } catch (IOException error) {
            throw new IllegalStateException(
                    "Cannot save swept material profiles",
                    error
            );
        } finally {
            if (temporary != null) {
                try {
                    Files.deleteIfExists(temporary);
                } catch (IOException ignored) {
                }
            }
        }
    }

    public static String status() {
        ensureLoaded();

        return "mode=" + mode
                + " registered=" + REGISTERED.size()
                + " local=" + LOCAL.size()
                + " revision=" + revision;
    }
}
