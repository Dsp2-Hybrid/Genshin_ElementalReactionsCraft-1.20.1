package com.dsp2.genshinerc.client.debug.studio;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.mojang.logging.LogUtils;
import net.minecraftforge.fml.loading.FMLPaths;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class GercStudioPresets {

    private static final Gson GSON =
            new GsonBuilder()
                    .setPrettyPrinting()
                    .create();

    private static final Map<String, List<String>> BUILTIN =
            new LinkedHashMap<>();

    private static final Map<String, List<String>> CUSTOM =
            new LinkedHashMap<>();

    private static boolean loaded;

    private static final class Storage {
        int version = 1;
        Map<String, List<String>> presets = new LinkedHashMap<>();
    }

    static {
        BUILTIN.put(
                "UE 独立刀光",
                List.of(
                        "gercfx stop",
                        "gerclayer solo ue",
                        "gerclayer light off",
                        "gercpost nobloom",
                        "gercbloom on"
                )
        );

        BUILTIN.put(
                "UE 基础组合",
                List.of(
                        "gercfx stop",
                        "gerclayer solo ue",
                        "gerclayer light on",
                        "gercpost nobloom",
                        "gercbloom on"
                )
        );

        BUILTIN.put(
                "UE 跟随预览",
                List.of(
                        "gercfx stop",
                        "gerclayer none",
                        "gerclayer light on",
                        "gercpost nobloom",
                        "gercbloom on",
                        "gercfx follow"
                )
        );

        BUILTIN.put(
                "UE 与扫掠网格",
                List.of(
                        "gercfx stop",
                        "gerclayer hybrid",
                        "gerclayer light on",
                        "gercmesh ribbon",
                        "gercmesh opacity 0.65",
                        "gercbloom on"
                )
        );

        BUILTIN.put(
                "纯 AAA 挥舞",
                List.of(
                        "gercfx stop",
                        "gerclayer solo aaa",
                        "gercbloom off"
                )
        );

        BUILTIN.put(
                "纯原生刀光",
                List.of(
                        "gercfx stop",
                        "gerclayer solo native",
                        "gercbloom off"
                )
        );

        BUILTIN.put(
                "网格 UV 检查",
                List.of(
                        "gercfx stop",
                        "gerclayer solo mesh",
                        "gercmesh checker",
                        "gercbloom off"
                )
        );

        BUILTIN.put(
                "完整四层",
                List.of(
                        "gercfx stop",
                        "gerclayer all",
                        "gerclayer light on",
                        "gercmesh ribbon",
                        "gercbloom on"
                )
        );

        BUILTIN.put(
                "Bloom V2 默认",
                List.of(
                        "gercbloom reset",
                        "gercbloom on",
                        "gercbloom debug off"
                )
        );

        BUILTIN.put(
                "自然闪电",
                List.of(
                        "gercbloom on",
                        "gercbloom debug off",
                        "gercbloom intensity 0.85",
                        "gercbloom threshold 0.5",
                        "gercbloom knee 0.72",
                        "gercbloom radius 1.1",
                        "gercbloom scatter 0.65",
                        "gercbloom saturation 0.92",
                        "gercbloom limit 4",
                        "gercbloom anamorphic 0",
                        "gercbloom red 1",
                        "gercbloom green 1",
                        "gercbloom blue 1"
                )
        );

        BUILTIN.put(
                "电影感泛光",
                List.of(
                        "gercbloom on",
                        "gercbloom debug off",
                        "gercbloom reset",
                        "gercbloom intensity 1.15",
                        "gercbloom threshold 0.42",
                        "gercbloom knee 0.85",
                        "gercbloom radius 1.35",
                        "gercbloom scatter 1",
                        "gercbloom saturation 0.95",
                        "gercbloom limit 5",
                        "gercbloom anamorphic 0.35"
                )
        );

        BUILTIN.put(
                "查看发光缓冲",
                List.of(
                        "gercbloom on",
                        "gercbloom debug glow"
                )
        );

        BUILTIN.put(
                "查看近光",
                List.of(
                        "gercbloom on",
                        "gercbloom debug near"
                )
        );

        BUILTIN.put(
                "查看远光",
                List.of(
                        "gercbloom on",
                        "gercbloom debug far"
                )
        );

        BUILTIN.put(
                "恢复正常画面",
                List.of(
                        "gercbloom debug off",
                        "gercbloom on",
                        "gercfx stop",
                        "gerclayer reset",
                        "gerclayer light on"
                )
        );

        BUILTIN.put(
                "停止全部预览",
                List.of(
                        "gercfx stop",
                        "gerclayer none",
                        "gercbloom off"
                )
        );
    }

    private GercStudioPresets() {
    }

    private static Path file() {
        return FMLPaths.CONFIGDIR.get()
                .resolve("genshinerc")
                .resolve("developer-studio.json");
    }

    public static void load() {
        if (loaded) return;

        loaded = true;

        try {
            Path file = file();

            if (!Files.isRegularFile(file)) return;

            Storage storage = GSON.fromJson(
                    Files.readString(file, StandardCharsets.UTF_8),
                    Storage.class
            );

            if (storage == null || storage.presets == null) {
                return;
            }

            for (var entry : storage.presets.entrySet()) {
                String name = entry.getKey();
                List<String> commands = entry.getValue();

                if (name == null
                        || name.isBlank()
                        || BUILTIN.containsKey(name)
                        || commands == null
                        || commands.size() > 64
                        || commands.stream().anyMatch(
                        java.util.Objects::isNull
                )) {
                    continue;
                }

                CUSTOM.put(name, List.copyOf(commands));
            }
        } catch (Exception error) {
            LogUtils.getLogger().error(
                    "[GERC-Studio] Cannot load presets",
                    error
            );
        }
    }

    public static List<String> names() {
        load();

        List<String> names =
                new ArrayList<>(BUILTIN.keySet());

        names.addAll(CUSTOM.keySet());

        return names;
    }

    public static List<String> get(String name) {
        load();

        return BUILTIN.containsKey(name)
                ? BUILTIN.get(name)
                : CUSTOM.get(name);
    }

    public static boolean custom(String name) {
        load();

        return CUSTOM.containsKey(name);
    }

    public static void put(
            String name,
            List<String> commands
    ) {
        load();

        name = name.trim();

        if (name.isBlank()
                || name.length() > 40
                || BUILTIN.containsKey(name)) {
            throw new IllegalArgumentException(
                    "名称为空、过长或与内置预设重名"
            );
        }

        if (commands.isEmpty() || commands.size() > 64) {
            throw new IllegalArgumentException(
                    "组合需要 1 至 64 项"
            );
        }

        CUSTOM.put(name, List.copyOf(commands));

        save();
    }

    public static void remove(String name) {
        load();

        if (CUSTOM.remove(name) != null) {
            save();
        }
    }

    private static void save() {
        try {
            Storage storage = new Storage();

            storage.presets.putAll(CUSTOM);

            Path target = file();

            Files.createDirectories(target.getParent());

            Path temp = target.resolveSibling(
                    target.getFileName() + ".tmp"
            );

            Files.writeString(
                    temp,
                    GSON.toJson(storage),
                    StandardCharsets.UTF_8
            );

            Files.move(
                    temp,
                    target,
                    StandardCopyOption.REPLACE_EXISTING
            );
        } catch (Exception error) {
            throw new IllegalStateException(
                    "无法保存组合预设",
                    error
            );
        }
    }
}