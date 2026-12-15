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
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;
import org.lwjgl.opengl.GL13;
import org.lwjgl.opengl.GL15;
import org.lwjgl.opengl.GL20;
import org.lwjgl.opengl.GL30;
import org.lwjgl.opengl.GL33;
import org.lwjgl.opengl.GL42;
import org.lwjgl.opengl.GL43;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

@SuppressWarnings({"deprecation", "removal"})
@Mod.EventBusSubscriber(
        modid = "genshinerc",
        value = Dist.CLIENT,
        bus = Mod.EventBusSubscriber.Bus.FORGE
)
public final class GercNiagaraStyle {

    public enum Param {
        HUE("Hue", 0, -180, 180),
        VIBRANCE("Vibrance", 0, -1, 2),
        CONTRAST("Contrast", 1, 0, 4),
        GAMMA("GammaValue", 1, 0.1F, 4),
        EXPOSURE("Exposure", 0, -6, 6),
        TEMPERATURE("Temperature", 0, -1, 1),
        TINT("Tint", 0, -1, 1),
        MONO("Mono", 0, 0, 1),
        SEPIA("Sepia", 0, 0, 1),
        INVERT("Invert", 0, 0, 1),
        POSTERIZE("Posterize", 0, 0, 64),
        RGB_SPLIT("RgbSplit", 0, -48, 48),
        GLITCH("Glitch", 0, 0, 96),
        GLITCH_SPEED("GlitchSpeed", 12, 0.1F, 60),
        SCANLINE("Scanline", 0, 0, 1),
        GRAIN("Grain", 0, 0, 1),
        PIXEL_SIZE("PixelSize", 1, 1, 48),
        WAVE("Wave", 0, 0, 64),
        WAVE_SPEED("WaveSpeed", 4, 0, 50),
        PULSE("Pulse", 0, 0, 1),
        PULSE_SPEED("PulseSpeed", 1, 0, 20),
        EDGE("Edge", 0, 0, 3),
        GHOST("Ghost", 0, 0, 2),
        CUTOFF("Cutoff", 0, 0, 8),
        DISSOLVE("Dissolve", 0, 0, 1);

        final String uniform;

        final float initial;
        final float min;
        final float max;

        Param(
                String uniform,
                float initial,
                float min,
                float max
        ) {
            this.uniform = uniform;
            this.initial = initial;
            this.min = min;
            this.max = max;
        }

        public String key() {
            return name().toLowerCase(Locale.ROOT);
        }

        public float minimum() {
            return min;
        }

        public float maximum() {
            return max;
        }
    }

    public static final class Profile {

        private final EnumMap<Param, Float> values;

        private Profile(EnumMap<Param, Float> values) {
            this.values = new EnumMap<>(values);
        }

        public float get(Param param) {
            return values.getOrDefault(
                    param,
                    param.initial
            );
        }

        public Profile with(
                Param param,
                float value
        ) {
            if (!Float.isFinite(value)) {
                throw new IllegalArgumentException(
                        "Invalid parameter"
                );
            }

            EnumMap<Param, Float> copy =
                    new EnumMap<>(values);

            float clamped = Mth.clamp(
                    value,
                    param.min,
                    param.max
            );

            if (clamped == param.initial) {
                copy.remove(param);
            } else {
                copy.put(param, clamped);
            }

            return new Profile(copy);
        }

        public Profile hue(float value) {
            return with(Param.HUE, value);
        }

        public Profile contrast(float value) {
            return with(Param.CONTRAST, value);
        }

        public Profile exposure(float value) {
            return with(Param.EXPOSURE, value);
        }

        public Profile gamma(float value) {
            return with(Param.GAMMA, value);
        }

        public Profile temperature(float value) {
            return with(Param.TEMPERATURE, value);
        }

        public Profile vibrance(float value) {
            return with(Param.VIBRANCE, value);
        }

        public Profile chromatic(float value) {
            return with(Param.RGB_SPLIT, value);
        }

        public Profile glitch(float pixels, float speed) {
            return with(Param.GLITCH, pixels)
                    .with(Param.GLITCH_SPEED, speed);
        }

        public Profile pulse(float amount, float speed) {
            return with(Param.PULSE, amount)
                    .with(Param.PULSE_SPEED, speed);
        }

        public Profile wave(float pixels, float speed) {
            return with(Param.WAVE, pixels)
                    .with(Param.WAVE_SPEED, speed);
        }

        public Profile scanline(float strength) {
            return with(Param.SCANLINE, strength);
        }

        public Profile grain(float strength) {
            return with(Param.GRAIN, strength);
        }

        public Profile dissolve(float amount) {
            return with(Param.DISSOLVE, amount);
        }

        public Profile pixelate(float size) {
            return with(Param.PIXEL_SIZE, size);
        }

        public Profile ghost(float strength) {
            return with(Param.GHOST, strength);
        }

        public Profile edge(float strength) {
            return with(Param.EDGE, strength);
        }

        public boolean neutral() {
            return values.isEmpty();
        }

        public Map<String, Float> export() {
            Map<String, Float> result =
                    new LinkedHashMap<>();

            for (var entry : values.entrySet()) {
                result.put(
                        entry.getKey().key(),
                        entry.getValue()
                );
            }

            return result;
        }

        @Override
        public boolean equals(Object object) {
            return object instanceof Profile profile
                    && values.equals(profile.values);
        }

        @Override
        public int hashCode() {
            return values.hashCode();
        }
    }

    private static final class Storage {
        int version = 1;
        Map<String, Map<String, Float>> effects =
                new LinkedHashMap<>();
    }

    private static final Gson GSON =
            new GsonBuilder().setPrettyPrinting().create();

    private static final Profile NEUTRAL =
            new Profile(new EnumMap<>(Param.class));

    private static final Map<ResourceLocation, Profile> REGISTERED =
            new LinkedHashMap<>();

    private static final Map<ResourceLocation, Profile> LOCAL =
            new LinkedHashMap<>();

    private static final EnumMap<Param, Integer> LOCATIONS =
            new EnumMap<>(Param.class);

    private static Profile active = NEUTRAL;
    private static Profile preview;

    private static boolean enabled = true;
    private static boolean loaded;
    private static boolean failed;

    private static int program;
    private static int sceneCopy;
    private static int sampler;

    private static int width;
    private static int height;

    private static int timeLocation;

    private static int transmissionLocation = -1;


    private static long frames;

    private static Profile lastAppliedLightStyle = NEUTRAL;

    private static long lastAppliedLightStyleTime;

    public static Profile appliedLightStyle() {
        if (!enabled || failed) {
            return NEUTRAL;
        }

        if (lastAppliedLightStyleTime == 0L) {
            return NEUTRAL;
        }

        long elapsed = System.nanoTime() - lastAppliedLightStyleTime;

        if (elapsed < 0L || elapsed > 300_000_000L) {
            return NEUTRAL;
        }

        Profile selected = current();

        if (selected.neutral() || !selected.equals(lastAppliedLightStyle)) {
            return NEUTRAL;
        }

        return lastAppliedLightStyle;
    }

    private static String mode = "NEUTRAL";

    public static long completedFrames() {
        return frames;
    }

    public static boolean processingFailed() {
        return failed;
    }

    private GercNiagaraStyle() {
    }

    public static Profile builder() {
        return NEUTRAL;
    }

    public static void register(
            ResourceLocation effect,
            Profile profile
    ) {
        if (effect == null || profile == null) {
            throw new IllegalArgumentException(
                    "Invalid style registration"
            );
        }

        REGISTERED.put(effect, profile);
    }

    public static Profile resolve(ResourceLocation effect) {
        load();

        if (effect == null) return NEUTRAL;

        return LOCAL.getOrDefault(
                effect,
                REGISTERED.getOrDefault(effect, NEUTRAL)
        );
    }

    public static Profile current() {
        GercNiagaraDrawProfile draw =
                GercNiagaraPostScope.current();

        if (draw != null) {
            return draw.style();
        }

        return preview != null ? preview : active;
    }

    public static boolean requiresCapture() {
        return enabled
                && !failed
                && !current().neutral();
    }

    public static boolean available() {
        return enabled && !failed;
    }

    public static Profile resolveForDraw(ResourceLocation effect) {
        if (!enabled || failed) {
            return NEUTRAL;
        }

        if (preview != null) {
            return preview;
        }

        return resolve(effect);
    }

    public static void preview(Profile profile) {
        preview = profile;
        enabled = true;
        mode = "PREVIEW";
    }

    public static void automatic() {
        preview = null;
        enabled = true;
        mode = "AUTO";
    }

    public static void setEnabled(boolean value) {
        enabled = value;
    }

    public static void reset() {
        preview = NEUTRAL;
        enabled = true;
        mode = "NEUTRAL";
    }

    public static void set(
            Param parameter,
            float value
    ) {
        preview(
                current().with(
                        parameter,
                        value
                )
        );
    }

    public static void save(
            ResourceLocation id,
            Profile style
    ) {
        load();

        LOCAL.put(id, style);

        persist();
    }

    public static void remove(ResourceLocation id) {
        load();

        LOCAL.remove(id);

        persist();
    }

    private static Path file() {
        return FMLPaths.CONFIGDIR.get()
                .resolve("genshinerc")
                .resolve("niagara-style-profiles.json");
    }

    private static void load() {
        if (loaded) return;

        loaded = true;

        try {
            Path file = file();

            if (!Files.isRegularFile(file)) {
                return;
            }

            Storage storage = GSON.fromJson(
                    Files.readString(
                            file,
                            StandardCharsets.UTF_8
                    ),
                    Storage.class
            );

            if (storage == null || storage.effects == null) {
                return;
            }

            for (var entry : storage.effects.entrySet()) {
                ResourceLocation id =
                        ResourceLocation.tryParse(
                                entry.getKey()
                        );

                if (id == null || entry.getValue() == null) {
                    continue;
                }

                Profile profile = NEUTRAL;

                for (Param parameter : Param.values()) {
                    Float value = entry.getValue().get(
                            parameter.key()
                    );

                    if (value != null && Float.isFinite(value)) {
                        profile = profile.with(
                                parameter,
                                value
                        );
                    }
                }

                LOCAL.put(id, profile);
            }
        } catch (Exception error) {
            LogUtils.getLogger().error(
                    "[GERC-Style] Profile loading failed",
                    error
            );
        }
    }

    private static void persist() {
        try {
            Storage storage = new Storage();

            for (var entry : LOCAL.entrySet()) {
                storage.effects.put(
                        entry.getKey().toString(),
                        entry.getValue().export()
                );
            }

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
                    "Style saving failed",
                    error
            );
        }
    }

    @SubscribeEvent
    public static void tick(
            TickEvent.ClientTickEvent event
    ) {
        if (event.phase != TickEvent.Phase.END
                || preview != null
                || !enabled) {
            return;
        }

        Profile selected = null;

        for (var instance : GercNiagaraRuntime.instances()) {
            if (!instance.alive()) continue;

            Profile profile = resolve(
                    instance.definition().source()
            );

            if (selected == null) {
                selected = profile;
            } else if (!selected.equals(profile)) {
                active = NEUTRAL;
                mode = "MIXED_NEUTRAL";
                return;
            }
        }

        active = selected == null
                ? NEUTRAL
                : selected;

        mode = active.neutral()
                ? "NEUTRAL"
                : "AUTO";
    }

    public static void process(
            int before,
            int scene,
            int w,
            int h
    ) {
        Profile profile = current();

        if (!enabled
                || failed
                || profile.neutral()
                || before <= 0
                || scene <= 0
                || w <= 0
                || h <= 0) {
            return;
        }

        try {
            ensureProgram();

            ensureTexture(w, h);

            GL42.glMemoryBarrier(
                    GL42.GL_FRAMEBUFFER_BARRIER_BIT
                            | GL42.GL_TEXTURE_UPDATE_BARRIER_BIT
            );

            GL43.glCopyImageSubData(
                    scene,
                    GL11.GL_TEXTURE_2D,
                    0,
                    0, 0, 0,
                    sceneCopy,
                    GL11.GL_TEXTURE_2D,
                    0,
                    0, 0, 0,
                    w, h, 1
            );

            GL42.glMemoryBarrier(
                    GL42.GL_TEXTURE_FETCH_BARRIER_BIT
                            | GL42.GL_TEXTURE_UPDATE_BARRIER_BIT
            );

            GL20.glUseProgram(program);

            bind(0, before);
            bind(1, sceneCopy);

            GL42.glBindImageTexture(
                    0,
                    scene,
                    0,
                    false,
                    0,
                    GL15.GL_WRITE_ONLY,
                    GL30.GL_RGBA16F
            );

            Minecraft minecraft = Minecraft.getInstance();

            float time = minecraft.level == null
                    ? 0f
                    : ((minecraft.level.getGameTime() % 72000L)
                    + minecraft.getFrameTime()) / 20f;

            GL20.glUniform1f(timeLocation, time);

            if (transmissionLocation >= 0) {
                GL20.glUniform1i(
                        transmissionLocation,
                        GercNiagaraSpatialContext.transmissionActive()
                                ? 1
                                : 0
                );
            }


            for (Param parameter : Param.values()) {
                int location = LOCATIONS.getOrDefault(
                        parameter,
                        -1
                );

                if (location >= 0) {
                    GL20.glUniform1f(
                            location,
                            profile.get(parameter)
                    );
                }
            }

            GL43.glDispatchCompute(
                    (w + 7) / 8,
                    (h + 7) / 8,
                    1
            );

            GL42.glMemoryBarrier(
                    GL42.GL_SHADER_IMAGE_ACCESS_BARRIER_BIT
                            | GL42.GL_TEXTURE_FETCH_BARRIER_BIT
                            | GL42.GL_FRAMEBUFFER_BARRIER_BIT
                            | GL42.GL_TEXTURE_UPDATE_BARRIER_BIT
            );

            frames++;

            lastAppliedLightStyle = profile;
            lastAppliedLightStyleTime = System.nanoTime();
        } catch (Exception | LinkageError error) {
            failed = true;

            LogUtils.getLogger().error(
                    "[GERC-Style] Post-processing failed",
                    error
            );
        }
    }

    private static void bind(int unit, int texture) {
        GL13.glActiveTexture(
                GL13.GL_TEXTURE0 + unit
        );

        GL11.glBindTexture(
                GL11.GL_TEXTURE_2D,
                texture
        );

        GL33.glBindSampler(unit, sampler);
    }

    private static void ensureTexture(int w, int h) {
        if (sceneCopy != 0 && width == w && height == h) {
            return;
        }

        if (sceneCopy != 0) {
            GL11.glDeleteTextures(sceneCopy);
        }

        sceneCopy = GL11.glGenTextures();

        GL13.glActiveTexture(GL13.GL_TEXTURE0);

        GL11.glBindTexture(
                GL11.GL_TEXTURE_2D,
                sceneCopy
        );

        GL42.glTexStorage2D(
                GL11.GL_TEXTURE_2D,
                1,
                GL30.GL_RGBA16F,
                w,
                h
        );

        width = w;
        height = h;
    }

    private static void ensureProgram() throws Exception {
        if (program != 0) return;

        ResourceLocation id = new ResourceLocation(
                "genshinerc",
                "shaders/gerc_niagara_style/style.comp"
        );

        String source;

        try (InputStream stream = Minecraft.getInstance()
                .getResourceManager()
                .getResourceOrThrow(id)
                .open()) {
            source = new String(
                    stream.readAllBytes(),
                    StandardCharsets.UTF_8
            );
        }

        int shader = GL20.glCreateShader(
                GL43.GL_COMPUTE_SHADER
        );

        int next = 0;

        try {
            GL20.glShaderSource(shader, source);

            GL20.glCompileShader(shader);

            if (GL20.glGetShaderi(
                    shader,
                    GL20.GL_COMPILE_STATUS
            ) == GL11.GL_FALSE) {
                throw new IllegalStateException(
                        GL20.glGetShaderInfoLog(shader)
                );
            }

            next = GL20.glCreateProgram();

            GL20.glAttachShader(next, shader);

            GL20.glLinkProgram(next);

            if (GL20.glGetProgrami(
                    next,
                    GL20.GL_LINK_STATUS
            ) == GL11.GL_FALSE) {
                throw new IllegalStateException(
                        GL20.glGetProgramInfoLog(next)
                );
            }

            for (Param parameter : Param.values()) {
                LOCATIONS.put(
                        parameter,
                        GL20.glGetUniformLocation(
                                next,
                                parameter.uniform
                        )
                );
            }

            timeLocation = GL20.glGetUniformLocation(
                    next,
                    "Time"
            );

            transmissionLocation =
                    GL20.glGetUniformLocation(
                            next,
                            "TransmissionLayer"
                    );


            sampler = GL33.glGenSamplers();

            GL33.glSamplerParameteri(
                    sampler,
                    GL11.GL_TEXTURE_MIN_FILTER,
                    GL11.GL_LINEAR
            );

            GL33.glSamplerParameteri(
                    sampler,
                    GL11.GL_TEXTURE_MAG_FILTER,
                    GL11.GL_LINEAR
            );

            GL33.glSamplerParameteri(
                    sampler,
                    GL11.GL_TEXTURE_WRAP_S,
                    GL12.GL_CLAMP_TO_EDGE
            );

            GL33.glSamplerParameteri(
                    sampler,
                    GL11.GL_TEXTURE_WRAP_T,
                    GL12.GL_CLAMP_TO_EDGE
            );

            program = next;
        } catch (RuntimeException error) {
            if (next != 0) GL20.glDeleteProgram(next);
            throw error;
        } finally {
            GL20.glDeleteShader(shader);
        }
    }

    public static void release() {
        if (program != 0) {
            GL20.glDeleteProgram(program);
            program = 0;
        }

        if (sceneCopy != 0) {
            GL11.glDeleteTextures(sceneCopy);
            sceneCopy = 0;
        }

        if (sampler != 0) {
            GL33.glDeleteSamplers(sampler);
            sampler = 0;
        }

        LOCATIONS.clear();

        width = 0;
        height = 0;

        failed = false;
    }

    public static String status() {
        return "enabled=" + enabled
                + " mode=" + mode
                + " frames=" + frames
                + " failed=" + failed
                + " parameters=" + current().export();
    }

    @SubscribeEvent
    public static void logout(
            ClientPlayerNetworkEvent.LoggingOut event
    ) {
        preview = null;
        active = NEUTRAL;
        mode = "NEUTRAL";
    }
}
