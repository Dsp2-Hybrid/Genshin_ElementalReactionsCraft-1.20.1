package com.dsp2.genshinerc.client.render.vfx.lumenfx.mesh;

import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.logging.LogUtils;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterShadersEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.slf4j.Logger;

import java.io.IOException;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

@SuppressWarnings({"deprecation", "removal"})
@Mod.EventBusSubscriber(
        modid = "genshinerc",
        value = Dist.CLIENT,
        bus = Mod.EventBusSubscriber.Bus.MOD
)
public final class GercSweptMaterial {

    private static final Logger LOGGER =
            LogUtils.getLogger();

    public enum Param {
        FLOW_A(0.65f, -8f, 8f),
        FLOW_B(-0.35f, -8f, 8f),
        TILING(1.6f, 0.05f, 16f),
        DISTORTION(0.045f, 0f, 0.5f),
        ROOT_FADE(0.24f, 0f, 1f),
        TIP_POWER(1.1f, 0.05f, 8f),
        DISSOLVE(0.10f, 0f, 1f),
        SOFTNESS(0.12f, 0.005f, 1f),
        INTENSITY(1.15f, 0f, 8f),
        EDGE(0.8f, 0f, 6f),
        CORE(0.7f, 0f, 6f),
        TIP_BOOST(0.45f, 0f, 5f),
        DETAIL(0.48f, 0f, 1f),
        NOISE(0.15f, 0f, 1f),
        PULSE(0.25f, 0f, 1f),
        TINT(0f, 0f, 1f);

        private final float initial;
        private final float minimum;
        private final float maximum;

        Param(float initial, float minimum, float maximum) {
            this.initial = initial;
            this.minimum = minimum;
            this.maximum = maximum;
        }

        public String key() {
            return name().toLowerCase(Locale.ROOT);
        }

        public float initial() {
            return initial;
        }

        public float minimum() {
            return minimum;
        }

        public float maximum() {
            return maximum;
        }
    }

    public static final class Profile {

        private final int root;
        private final int tip;
        private final int core;

        private final EnumMap<Param, Float> values;

        private final int hash;

        private Profile(
                int root,
                int tip,
                int core,
                EnumMap<Param, Float> values
        ) {
            this.root = root & 0xFFFFFF;
            this.tip = tip & 0xFFFFFF;
            this.core = core & 0xFFFFFF;

            this.values = new EnumMap<>(values);

            this.hash = Objects.hash(
                    this.root,
                    this.tip,
                    this.core,
                    this.values
            );
        }

        public int root() {
            return root;
        }

        public int tip() {
            return tip;
        }

        public int core() {
            return core;
        }

        public float get(Param parameter) {
            return values.getOrDefault(
                    parameter,
                    parameter.initial
            );
        }

        public Profile colors(int root, int tip, int core) {
            return new Profile(root, tip, core, values);
        }

        public Profile with(Param parameter, float value) {
            Objects.requireNonNull(parameter);

            if (!Float.isFinite(value)) {
                throw new IllegalArgumentException(
                        "Invalid material parameter"
                );
            }

            float clamped = Mth.clamp(
                    value,
                    parameter.minimum,
                    parameter.maximum
            );

            if (get(parameter) == clamped) {
                return this;
            }

            EnumMap<Param, Float> next =
                    new EnumMap<>(values);

            if (clamped == parameter.initial) {
                next.remove(parameter);
            } else {
                next.put(parameter, clamped);
            }

            return new Profile(
                    root,
                    tip,
                    core,
                    next
            );
        }

        public Profile flow(float first, float second) {
            return with(Param.FLOW_A, first)
                    .with(Param.FLOW_B, second);
        }

        public Profile intensity(float value) {
            return with(Param.INTENSITY, value);
        }

        public Profile dissolve(float value) {
            return with(Param.DISSOLVE, value);
        }

        public Profile edge(float value) {
            return with(Param.EDGE, value);
        }

        public Profile distortion(float value) {
            return with(Param.DISTORTION, value);
        }

        public Profile rootFade(float value) {
            return with(Param.ROOT_FADE, value);
        }

        public Profile tipBoost(float value) {
            return with(Param.TIP_BOOST, value);
        }

        public Profile pulse(float value) {
            return with(Param.PULSE, value);
        }

        public Profile noise(float value) {
            return with(Param.NOISE, value);
        }

        public Profile tiling(float value) {
            return with(Param.TILING, value);
        }

        @Override
        public boolean equals(Object other) {
            if (this == other) {
                return true;
            }

            return other instanceof Profile profile
                    && root == profile.root
                    && tip == profile.tip
                    && core == profile.core
                    && values.equals(profile.values);
        }

        @Override
        public int hashCode() {
            return hash;
        }
    }

    private static final Profile DEFAULT = new Profile(
            0x8C1F05,
            0xFFA626,
            0xFFF0B8,
            new EnumMap<>(Param.class)
    );

    private static final Map<String, Profile> PRESETS =
            new LinkedHashMap<>();

    private static Profile current = DEFAULT;

    private static ShaderInstance shader;

    private static String selected = "electric";

    private static boolean enabled;

    private static boolean failed;

    private static long binds;

    private static long reloads;

    static {
        register("electric", DEFAULT);

        register(
                "ice",
                DEFAULT.colors(
                        0x153B88,
                        0x46CFFF,
                        0xE5FFFF
                )
                .flow(0.34f, -0.22f)
                .distortion(0.022f)
                .edge(1.15f)
                .tipBoost(0.68f)
                .pulse(0.12f)
        );

        register(
                "fire",
                DEFAULT.colors(
                        0x8E0900,
                        0xFF5108,
                        0xFFE694
                )
                .flow(1.15f, -0.58f)
                .distortion(0.09f)
                .noise(0.65f)
                .pulse(0.62f)
                .intensity(1.22f)
        );

        register(
                "void",
                DEFAULT.colors(
                        0x23054A,
                        0xA638FF,
                        0xE4CCFF
                )
                .flow(-0.45f, 0.81f)
                .distortion(0.065f)
                .edge(1.1f)
                .dissolve(0.17f)
                .pulse(0.48f)
        );

        register(
                "jade",
                DEFAULT.colors(
                        0x054539,
                        0x1BF7A5,
                        0xDBFFF2
                )
                .flow(0.48f, -0.18f)
                .distortion(0.028f)
                .tipBoost(0.35f)
        );

        register(
                "blood",
                DEFAULT.colors(
                        0x350107,
                        0xEC1031,
                        0xFFB798
                )
                .flow(0.85f, -0.45f)
                .noise(0.48f)
                .edge(0.65f)
                .dissolve(0.18f)
        );

        register(
                "spectral",
                DEFAULT.colors(
                        0x6220FF,
                        0x00DCFF,
                        0xF4E9FF
                )
                .flow(0.83f, -0.62f)
                .tiling(2.2f)
                .edge(1.2f)
                .pulse(0.38f)
        );

        register(
                "moon",
                DEFAULT.colors(
                        0x344582,
                        0xAECFFF,
                        0xFFFFFF
                )
                .flow(0.24f, -0.12f)
                .distortion(0.018f)
                .noise(0.08f)
                .pulse(0.08f)
                .edge(0.95f)
        );
    }

    private GercSweptMaterial() {
    }

    @SubscribeEvent
    public static void registerShaders(
            RegisterShadersEvent event
    ) {
        shader = null;
        failed = false;

        try {
            ShaderInstance instance = new ShaderInstance(
                    event.getResourceProvider(),
                    new ResourceLocation(
                            "genshinerc",
                            "gerc_swept"
                    ),
                    DefaultVertexFormat.NEW_ENTITY
            );

            event.registerShader(
                    instance,
                    loaded -> {
                        shader = loaded;

                        failed = false;

                        reloads++;

                        LOGGER.info(
                                "[GERC-MeshMaterial] Shader V2 loaded"
                        );
                    }
            );
        } catch (IOException | RuntimeException | LinkageError error) {
            failed = true;

            LOGGER.error(
                    "[GERC-MeshMaterial] Shader registration failed",
                    error
            );
        }
    }

    public static Profile builder() {
        return DEFAULT;
    }

    public static void register(
            String name,
            Profile profile
    ) {
        if (name == null || name.isBlank()) {
            throw new IllegalArgumentException(
                    "Invalid material name"
            );
        }

        PRESETS.put(
                name.toLowerCase(Locale.ROOT),
                Objects.requireNonNull(profile)
        );
    }

    public static Profile find(String name) {
        return name == null
                ? null
                : PRESETS.get(
                        name.toLowerCase(Locale.ROOT)
                );
    }

    public static Set<String> presets() {
        return Set.copyOf(PRESETS.keySet());
    }

    public static Profile current() {
        return current;
    }

    public static String selected() {
        return selected;
    }

    public static boolean preset(String name) {
        Profile profile = find(name);

        if (profile == null) {
            return false;
        }

        current = profile;

        selected = name.toLowerCase(Locale.ROOT);

        enabled = true;

        return true;
    }

    public static void use(Profile profile) {
        current = Objects.requireNonNull(profile);

        selected = "custom";

        enabled = true;
    }

    public static void set(
            Param parameter,
            float value
    ) {
        use(current.with(parameter, value));
    }

    public static void setColors(
            int root,
            int tip,
            int core
    ) {
        use(current.colors(root, tip, core));
    }

    public static void reset() {
        current = DEFAULT;

        selected = "electric";

        enabled = true;
    }

    public static void setEnabled(boolean value) {
        enabled = value;
    }

    public static boolean enabled() {
        return enabled;
    }

    public static boolean available() {
        return shader != null && !failed;
    }

    public static boolean active() {
        return enabled && available();
    }

    static ShaderInstance shader() {
        return shader;
    }

    public static boolean prepare() {
        return prepare(current);
    }

    public static boolean prepare(Profile profile) {
        if (!active() || profile == null) {
            return false;
        }

        try {
            Minecraft minecraft = Minecraft.getInstance();

            float time = minecraft.level == null
                    ? 0f
                    : (
                            minecraft.level.getGameTime() % 72000L
                            + minecraft.getFrameTime()
                    ) / 20f;

            var timeUniform = shader.getUniform("GercTime");

            if (timeUniform != null) {
                timeUniform.set(time);
            }

            color("RootColor", profile.root());

            color("TipColor", profile.tip());

            color("CoreColor", profile.core());

            vector(
                    "Flow",
                    profile.get(Param.FLOW_A),
                    profile.get(Param.FLOW_B),
                    profile.get(Param.TILING),
                    profile.get(Param.DISTORTION)
            );

            vector(
                    "Shape",
                    profile.get(Param.ROOT_FADE),
                    profile.get(Param.TIP_POWER),
                    profile.get(Param.DISSOLVE),
                    profile.get(Param.SOFTNESS)
            );

            vector(
                    "Emission",
                    profile.get(Param.INTENSITY),
                    profile.get(Param.EDGE),
                    profile.get(Param.CORE),
                    profile.get(Param.TIP_BOOST)
            );

            vector(
                    "Surface",
                    profile.get(Param.DETAIL),
                    profile.get(Param.NOISE),
                    profile.get(Param.PULSE),
                    profile.get(Param.TINT)
            );

            binds++;

            return true;

        } catch (RuntimeException | LinkageError error) {
            failed = true;

            LOGGER.error(
                    "[GERC-MeshMaterial] Uniform preparation failed",
                    error
            );

            return false;
        }
    }

    private static void color(
            String name,
            int rgb
    ) {
        var uniform = shader.getUniform(name);

        if (uniform != null) {
            uniform.set(
                    ((rgb >>> 16) & 255) / 255f,
                    ((rgb >>> 8) & 255) / 255f,
                    (rgb & 255) / 255f
            );
        }
    }

    private static void vector(
            String name,
            float x,
            float y,
            float z,
            float w
    ) {
        var uniform = shader.getUniform(name);

        if (uniform != null) {
            uniform.set(x, y, z, w);
        }
    }

    public static String status() {
        return "enabled=" + enabled
                + " available=" + available()
                + " failed=" + failed
                + " preset=" + selected
                + " binds=" + binds
                + " reloads=" + reloads
                + " intensity=" + current.get(Param.INTENSITY)
                + " dissolve=" + current.get(Param.DISSOLVE)
                + " flow=" + current.get(Param.FLOW_A)
                + "/" + current.get(Param.FLOW_B);
    }
}
