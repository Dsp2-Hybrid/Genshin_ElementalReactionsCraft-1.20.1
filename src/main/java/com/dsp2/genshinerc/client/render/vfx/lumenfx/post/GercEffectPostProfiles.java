package com.dsp2.genshinerc.client.render.vfx.lumenfx.post;

import com.dsp2.genshinerc.client.render.vfx.lumenfx.GercNiagaraRuntime;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.mojang.logging.LogUtils;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.loading.FMLPaths;
import org.slf4j.Logger;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Mod.EventBusSubscriber(
        modid = "genshinerc",
        value = Dist.CLIENT,
        bus = Mod.EventBusSubscriber.Bus.FORGE
)
public final class GercEffectPostProfiles {

    private static final Logger LOGGER = LogUtils.getLogger();

    private static final Gson GSON =
            new GsonBuilder()
                    .setPrettyPrinting()
                    .create();

    private static final Map<String, Profile> REGISTERED =
            new LinkedHashMap<>();

    private static final Map<String, Profile> OVERRIDES =
            new LinkedHashMap<>();

    private static final Pattern NUMBER =
            Pattern.compile(
                    "([a-zA-Z]+)=([-+0-9.eE]+)"
            );

    private static final Pattern TINT =
            Pattern.compile(
                    "tint=([-+0-9.eE]+),([-+0-9.eE]+),([-+0-9.eE]+)"
            );

    private static final Profile BUILTIN =
            new Profile(
                    1.20F,
                    0.48F,
                    0.55F,
                    1.15F,
                    0.85F,
                    1.10F,
                    6.0F,
                    0.0F,
                    1.0F,
                    1.0F,
                    1.0F
            );

    private static Profile base = BUILTIN;

    private static boolean loaded;
    private static boolean automatic = true;
    private static boolean initialized;

    private static String appliedKey;
    private static String lockedKey;

    private static int activeKinds;

    private GercEffectPostProfiles() {
    }

    public record Profile(
            float intensity,
            float threshold,
            float knee,
            float radius,
            float scatter,
            float saturation,
            float limit,
            float anamorphic,
            float red,
            float green,
            float blue
    ) {
        public Profile {
            intensity = checked(intensity, 0F, 8F);
            threshold = checked(threshold, 0F, 5F);
            knee = checked(knee, 0.01F, 1F);
            radius = checked(radius, 0.2F, 4F);
            scatter = checked(scatter, 0F, 4F);
            saturation = checked(saturation, 0F, 3F);
            limit = checked(limit, 0.1F, 64F);
            anamorphic = checked(anamorphic, 0F, 4F);
            red = checked(red, 0F, 4F);
            green = checked(green, 0F, 4F);
            blue = checked(blue, 0F, 4F);
        }

        public Profile with(String key, float value) {
            return new Profile(
                    key.equals("intensity") ? value : intensity,
                    key.equals("threshold") ? value : threshold,
                    key.equals("knee") ? value : knee,
                    key.equals("radius") ? value : radius,
                    key.equals("scatter") ? value : scatter,
                    key.equals("saturation") ? value : saturation,
                    key.equals("limit") ? value : limit,
                    key.equals("anamorphic") ? value : anamorphic,
                    key.equals("red") ? value : red,
                    key.equals("green") ? value : green,
                    key.equals("blue") ? value : blue
            );
        }

        public float get(String key) {
            return switch (key) {
                case "intensity" -> intensity;
                case "threshold" -> threshold;
                case "knee" -> knee;
                case "radius" -> radius;
                case "scatter" -> scatter;
                case "saturation" -> saturation;
                case "limit" -> limit;
                case "anamorphic" -> anamorphic;
                case "red" -> red;
                case "green" -> green;
                case "blue" -> blue;
                default -> throw new IllegalArgumentException(key);
            };
        }

        public Profile bloom(
                float intensity,
                float threshold,
                float radius
        ) {
            return with("intensity", intensity)
                    .with("threshold", threshold)
                    .with("radius", radius);
        }

        public Profile tint(float r, float g, float b) {
            return with("red", r)
                    .with("green", g)
                    .with("blue", b);
        }

        public void apply() {
            GercNiagaraBloom.set("intensity", intensity);
            GercNiagaraBloom.set("threshold", threshold);
            GercNiagaraBloom.set("knee", knee);
            GercNiagaraBloom.set("radius", radius);
            GercNiagaraBloom.set("scatter", scatter);
            GercNiagaraBloom.set("saturation", saturation);
            GercNiagaraBloom.set("limit", limit);
            GercNiagaraBloom.set("anamorphic", anamorphic);
            GercNiagaraBloom.set("red", red);
            GercNiagaraBloom.set("green", green);
            GercNiagaraBloom.set("blue", blue);
        }
    }

    private static final class Storage {
        int version = 1;
        Profile base;
        Map<String, Profile> effects = new LinkedHashMap<>();
    }

    private static float checked(
            float value,
            float min,
            float max
    ) {
        if (!Float.isFinite(value)) {
            throw new IllegalArgumentException("Non-finite parameter");
        }

        return Mth.clamp(value, min, max);
    }

    private static Path file() {
        return FMLPaths.CONFIGDIR.get()
                .resolve("genshinerc")
                .resolve("niagara-post-profiles.json");
    }

    public static void load() {
        if (loaded) return;

        loaded = true;

        try {
            Path file = file();

            if (!Files.isRegularFile(file)) {
                return;
            }

            Storage storage = GSON.fromJson(
                    Files.readString(file, StandardCharsets.UTF_8),
                    Storage.class
            );

            if (storage == null) return;

            if (storage.base != null) {
                base = storage.base;
            }

            if (storage.effects != null) {
                for (var entry : storage.effects.entrySet()) {
                    if (entry.getValue() != null
                            && ResourceLocation.tryParse(
                            entry.getKey()
                    ) != null) {
                        OVERRIDES.put(
                                entry.getKey(),
                                entry.getValue()
                        );
                    }
                }
            }

        } catch (Exception error) {
            LOGGER.error(
                    "[GERC-Post] Cannot load profiles",
                    error
            );
        }
    }

    private static void save() {
        load();

        try {
            Storage storage = new Storage();

            storage.base = base;
            storage.effects.putAll(OVERRIDES);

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
                    "Cannot save post profiles",
                    error
            );
        }
    }

    public static Profile base() {
        load();

        return base;
    }

    public static Profile builtin() {
        return BUILTIN;
    }

    public static Profile current() {
        String text = GercNiagaraBloom.parameters();

        Profile result = base();

        Matcher matcher = NUMBER.matcher(text);

        while (matcher.find()) {
            String key = matcher.group(1);

            if (List.of(
                    "intensity",
                    "threshold",
                    "knee",
                    "radius",
                    "scatter",
                    "saturation",
                    "limit",
                    "anamorphic"
            ).contains(key)) {
                result = result.with(
                        key,
                        Float.parseFloat(matcher.group(2))
                );
            }
        }

        Matcher tint = TINT.matcher(text);

        if (tint.find()) {
            result = result.tint(
                    Float.parseFloat(tint.group(1)),
                    Float.parseFloat(tint.group(2)),
                    Float.parseFloat(tint.group(3))
            );
        }

        return result;
    }

    public static void register(
            ResourceLocation effect,
            Profile profile
    ) {
        Objects.requireNonNull(effect);
        Objects.requireNonNull(profile);

        REGISTERED.put(effect.toString(), profile);

        appliedKey = null;
    }

    public static Profile resolve(ResourceLocation effect) {
        load();

        if (effect == null) return base;

        String key = effect.toString();

        Profile override = OVERRIDES.get(key);

        if (override != null) return override;

        return REGISTERED.getOrDefault(
                key,
                base
        );
    }

    public static boolean automaticMode() {
        return automatic;
    }

    public static Profile manualDrawProfile() {
        if (automatic) {
            return null;
        }

        return current();
    }

    public static Profile resolveForDraw(
            ResourceLocation source
    ) {
        if (!automatic) {
            return current();
        }

        return resolve(source);
    }

    public static String drawPlanStatus() {
        return GercNiagaraDrawPlan.status();
    }
    public static void saveBase(Profile profile) {
        load();

        base = Objects.requireNonNull(profile);

        save();

        appliedKey = null;
    }

    public static void saveEffect(
            ResourceLocation effect,
            Profile profile
    ) {
        load();

        OVERRIDES.put(
                Objects.requireNonNull(effect).toString(),
                Objects.requireNonNull(profile)
        );

        save();

        appliedKey = null;
    }

    public static void removeEffect(ResourceLocation effect) {
        load();

        OVERRIDES.remove(effect.toString());

        save();

        appliedKey = null;
    }

    public static void preview(
            ResourceLocation effect,
            Profile profile
    ) {
        lockedKey = effect == null
                ? "BASE"
                : effect.toString();

        automatic = false;

        profile.apply();

        if (!GercNiagaraBloom.enabled()) {
            GercNiagaraBloom.setEnabled(true);
        }
    }

    public static void automatic() {
        automatic = true;
        appliedKey = null;
        lockedKey = null;
    }

    public static void manual() {
        automatic = false;
        lockedKey = "MANUAL";
    }

    public static String activeProfile() {
        if (!automatic) {
            return lockedKey == null
                    ? "MANUAL"
                    : lockedKey;
        }

        return appliedKey == null
                ? "BASE"
                : appliedKey;
    }

    public static int activeKinds() {
        return activeKinds;
    }

    public static List<ResourceLocation> available() {
        load();

        List<ResourceLocation> result = new ArrayList<>();

        var resources = Minecraft.getInstance()
                .getResourceManager()
                .listResources(
                        "lumenfx/effects",
                        id -> id.getNamespace().equals("genshinerc")
                                && id.getPath().endsWith(".json")
                );

        String prefix = "lumenfx/effects/";

        for (ResourceLocation resource : resources.keySet()) {
            String path = resource.getPath();

            if (!path.startsWith(prefix)) continue;

            String name = path.substring(
                    prefix.length(),
                    path.length() - 5
            );

            ResourceLocation id = ResourceLocation.tryParse(
                    resource.getNamespace() + ":" + name
            );

            if (id != null && !result.contains(id)) {
                result.add(id);
            }
        }

        for (String key : REGISTERED.keySet()) {
            ResourceLocation id = ResourceLocation.tryParse(key);

            if (id != null && !result.contains(id)) {
                result.add(id);
            }
        }

        for (String key : OVERRIDES.keySet()) {
            ResourceLocation id = ResourceLocation.tryParse(key);

            if (id != null && !result.contains(id)) {
                result.add(id);
            }
        }

        result.sort(
                java.util.Comparator.comparing(
                        ResourceLocation::toString
                )
        );

        return result;
    }

    private static Profile lastAutomaticBloom;

    @SubscribeEvent
    public static void tick(
            TickEvent.ClientTickEvent event
    ) {
        if (event.phase != TickEvent.Phase.END) {
            return;
        }

        Minecraft minecraft = Minecraft.getInstance();

        if (minecraft.level == null
                || minecraft.player == null) {
            GercNiagaraDrawPlan.clear();
            activeKinds = 0;
            return;
        }

        load();

        if (!initialized) {
            initialized = true;

            if (automatic) {
                base.apply();
                lastAutomaticBloom = base;
                GercNiagaraBloom.setEnabled(true);
            }
        }

        GercNiagaraDrawPlan.Snapshot plan =
                GercNiagaraDrawPlan.refresh();

        activeKinds = plan.sourceCount();

        if (!automatic) {
            lastAutomaticBloom = null;
            return;
        }

        if (plan.empty()) {
            if (appliedKey != null
                    || !base.equals(lastAutomaticBloom)) {
                base.apply();
                lastAutomaticBloom = base;
            }

            appliedKey = null;
            return;
        }

        Profile selected;

        String key;

        if (activeKinds == 1) {
            ResourceLocation source =
                    plan.sources().keySet().iterator().next();

            selected = resolve(source);
            key = source.toString();
        } else {
            Profile common = null;
            boolean mixed = false;

            for (ResourceLocation source : plan.sources().keySet()) {
                Profile next = resolve(source);

                if (common == null) {
                    common = next;
                } else if (!common.equals(next)) {
                    mixed = true;
                    break;
                }
            }

            if (mixed || common == null) {
                selected = base;
                key = "MIXED_BASE";
            } else {
                selected = common;
                key = "SHARED";
            }
        }

        if (!key.equals(appliedKey)
                || !selected.equals(lastAutomaticBloom)) {
            selected.apply();

            lastAutomaticBloom = selected;
            appliedKey = key;
        }
    }

    @SubscribeEvent
    public static void logout(
            ClientPlayerNetworkEvent.LoggingOut event
    ) {
        GercNiagaraDrawPlan.clear();

        lastAutomaticBloom = null;
        appliedKey = null;
        lockedKey = null;
        activeKinds = 0;
        automatic = true;
        initialized = false;
    }
}
