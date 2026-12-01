package com.dsp2.genshinerc.client.render.entity.elereaction.overlay;

import com.dsp2.genshinerc.client.render.hud.bar.element.ClientAuraCache;
import com.dsp2.genshinerc.client.render.vfx.config.VFXConfig;
import com.dsp2.genshinerc.common.core.element.ElementType;
import com.dsp2.genshinerc.common.core.element.FrozenControl;
import com.dsp2.genshinerc.patch.core.gui.render.GuiRenderContext;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterClientReloadListenersEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.Random;
import java.util.concurrent.ThreadLocalRandom;

@SuppressWarnings({"deprecation", "removal"})
@Mod.EventBusSubscriber(modid = "genshinerc", value = Dist.CLIENT)
public final class FrozenSurface {
    private static final int SIZE = 512;
    private static final int WRAP = SIZE - 1;
    private static final int COLS = 2;
    private static final int ROWS = 4;
    private static final int DEEP_STEPS = 6;
    private static final float PULSE_THRESHOLD = FrozenControl.MAX_GAUGE * 0.575f;
    private static final ResourceLocation MASKS = new ResourceLocation(
            "genshinerc", "textures/entity/frozen_long_crack_masks.png");
    private static final Map<LivingEntity, Visual> VISUALS = new IdentityHashMap<>();

    private static MaskSheet sheet;
    private static long generation;

    private FrozenSurface() {}

    private static float amount(LivingEntity entity) {
        var auras = ClientAuraCache.get(entity.getId());
        if (!entity.isAlive() || auras == null || !auras.hasActive(ElementType.FROZEN)) return 0f;
        return Mth.clamp(auras.gauge(ElementType.FROZEN), 0f, FrozenControl.MAX_GAUGE);
    }

    public static boolean frozen(LivingEntity entity) {
        return amount(entity) > 0f;
    }

    public static float gaugeRatio(LivingEntity entity) {
        return amount(entity) / FrozenControl.MAX_GAUGE;
    }

    public static float tintWeight(LivingEntity entity, float partialTick) {
        return 1f - gaugeRatio(entity);
    }

    private static Visual visual(LivingEntity entity) {
        return VISUALS.computeIfAbsent(entity, ignored -> new Visual());
    }

    private static float pulse(LivingEntity entity, Visual visual, float gauge, float partialTick) {
        double now = entity.tickCount + (double)Mth.clamp(partialTick, 0f, 1f);
        double progress = Mth.clamp((PULSE_THRESHOLD - gauge) / PULSE_THRESHOLD, 0.0, 1.0);
        progress = progress * progress * (3.0 - 2.0 * progress);
        if (progress <= 0.0) {
            visual.pulsing = false;
            visual.phase = 0.0;
            visual.time = now;
            return 0f;
        }

        double hz = 0.023 + (0.185 - 0.023) * progress;
        if (!visual.pulsing) {
            visual.pulsing = true;
            visual.phase = 0.0;
            visual.time = now;
            visual.hz = hz;
        } else if (now > visual.time) {
            visual.phase = (visual.phase + (now - visual.time) * (visual.hz + hz) / 2.0) % 1.0;
            visual.time = now;
            visual.hz = hz;
        }
        return (float)(progress * (0.5 - 0.5 * Math.cos(visual.phase * Math.PI * 2.0)));
    }

    public static float whiteFlashStrength(LivingEntity entity, float partialTick) {
        float gauge = amount(entity);
        return gauge <= 0f ? 0f : pulse(entity, visual(entity), gauge, partialTick);
    }

    public static boolean whiteFlash(LivingEntity entity, float partialTick) {
        return whiteFlashStrength(entity, partialTick) >= 0.98f;
    }

    public static float alpha(LivingEntity entity) {
        return alpha(entity, Minecraft.getInstance().getFrameTime());
    }

    public static float alpha(LivingEntity entity, float partialTick) {
        return FrozenMeshCapture.ownsClassicCoating(entity) ? 0f : coatingAlpha(entity, partialTick);
    }

    static float coatingAlpha(LivingEntity entity, float partialTick) {
        var mc = Minecraft.getInstance();
        float gauge = amount(entity);
        if (gauge <= 0f || !VFXConfig.get().cryoTintEnabled || GuiRenderContext.isInGui()
                || entity.isInvisible() || entity.isSpectator()
                || (entity == mc.getCameraEntity() && mc.options.getCameraType().isFirstPerson())) {
            return 0f;
        }
        float ratio = Mth.clamp(gauge / FrozenControl.MAX_GAUGE, 0f, 1f);
        float base = Mth.lerp((float)Math.sqrt(ratio), 0.35f, 0.80f);
        return Mth.clamp(base * (1f - pulse(entity, visual(entity), gauge, partialTick)), 0f, 0.80f);
    }

    public static RenderType layer(LivingEntity entity, boolean triangles) {
        Skin skin = skin(entity);
        return triangles ? skin.triangles : skin.quads;
    }

    static ResourceLocation coatingTexture(LivingEntity entity) {
        return skin(entity).id;
    }

    private static Skin skin(LivingEntity entity) {
        Visual visual = visual(entity);
        if (visual.skin == null) visual.skin = new Skin();
        Skin skin = visual.skin;
        float gauge = amount(entity);
        long tick = entity.level().getGameTime();
        int deep = Math.round(Mth.clamp(gauge - 3.0f, 0f, 1f) * DEEP_STEPS);
        boolean changed = !skin.initialized || (tick - skin.lastPatternTick >= 20L
                && Math.abs(gauge - skin.patternGauge) >= 0.5f);
        if (changed) {
            skin.patternGauge = gauge;
            skin.lastPatternTick = tick;
            skin.band = Mth.clamp(Mth.ceil(gauge * 2f), 1, 16);
            skin.initialized = true;
        }
        if (changed || deep != skin.deep || skin.generation != generation) {
            paint(skin.texture.getPixels(), skin.band, skin.seed, deep, masks());
            skin.texture.upload();
            skin.texture.setFilter(true, false);
            skin.deep = deep;
            skin.generation = generation;
        }
        return skin;
    }

    private static final class Visual {
        boolean pulsing;
        double time;
        double hz;
        double phase;
        Skin skin;
    }

    private static final class Skin {
        final DynamicTexture texture = new DynamicTexture(SIZE, SIZE, true);
        final ResourceLocation id = Minecraft.getInstance().getTextureManager()
                .register("genshinerc_frozen_coating", texture);
        final RenderType quads = new SkinLayer(id, VertexFormat.Mode.QUADS);
        final RenderType triangles = new SkinLayer(id, VertexFormat.Mode.TRIANGLES);
        final long seed = ThreadLocalRandom.current().nextLong();
        boolean initialized;
        float patternGauge;
        int band;
        int deep = -1;
        long lastPatternTick;
        long generation = -1;
    }

    private static final class SkinLayer extends RenderType {
        SkinLayer(ResourceLocation texture, VertexFormat.Mode mode) {
            this(RenderType.entityTranslucent(texture, false), mode);
        }

        private SkinLayer(RenderType base, VertexFormat.Mode mode) {
            super("genshinerc_frozen_coating_" + mode.name(), base.format(), mode, 4096, false, false,
                    () -> {
                        base.setupRenderState();
                        RenderSystem.depthMask(false);
                        GlStateManager._enablePolygonOffset();
                        GlStateManager._polygonOffset(-1f, -10f);
                    },
                    () -> {
                        GlStateManager._disablePolygonOffset();
                        RenderSystem.depthMask(true);
                        base.clearRenderState();
                    });
        }
    }

    @SubscribeEvent
    public static void tick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        var mc = Minecraft.getInstance();
        var iterator = VISUALS.entrySet().iterator();
        while (iterator.hasNext()) {
            var entry = iterator.next();
            LivingEntity entity = entry.getKey();
            if (entity.level() == mc.level && !entity.isRemoved() && frozen(entity)) continue;
            if (entry.getValue().skin != null) mc.getTextureManager().release(entry.getValue().skin.id);
            iterator.remove();
        }
        FrozenMeshCapture.tick(mc);
    }

    @Mod.EventBusSubscriber(modid = "genshinerc", value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.MOD)
    public static final class Reload {
        @SubscribeEvent
        public static void register(RegisterClientReloadListenersEvent event) {
            event.registerReloadListener((ResourceManagerReloadListener)manager -> {
                sheet = null;
                generation++;
            });
        }
    }

    private static MaskSheet masks() {
        if (sheet == null) sheet = readMasks(Minecraft.getInstance().getResourceManager());
        return sheet;
    }

    private static MaskSheet readMasks(ResourceManager manager) {
        try (InputStream input = manager.open(MASKS); NativeImage image = NativeImage.read(input)) {
            int width = image.getWidth();
            int height = image.getHeight();
            if (width < 4 || height < 8 || width % COLS != 0 || height % ROWS != 0) {
                throw new IllegalArgumentException("Invalid 2 x 4 crack mask sheet: " + MASKS);
            }

            byte[] alpha = new byte[width * height];
            for (int y = 0; y < height; y++) {
                for (int x = 0; x < width; x++) {
                    alpha[y * width + x] = (byte)(image.getPixelRGBA(x, y) >>> 24);
                }
            }
            return new MaskSheet(width, width / COLS, height / ROWS, alpha);
        } catch (IOException ex) {
            throw new UncheckedIOException(MASKS.toString(), ex);
        }
    }

    private record MaskSheet(int stride, int width, int height, byte[] alpha) {
        float sample(int variant, double x, double y) {
            if (x < 0 || y < 0 || x >= width - 1 || y >= height - 1) return 0f;
            int ix = (int)x;
            int iy = (int)y;
            int index = ((variant / COLS) * height + iy) * stride + (variant % COLS) * width + ix;
            float tx = (float)(x - ix);
            float ty = (float)(y - iy);
            float a = Mth.lerp(tx, alpha[index] & 255, alpha[index + 1] & 255);
            float b = Mth.lerp(tx, alpha[index + stride] & 255, alpha[index + stride + 1] & 255);
            return Mth.lerp(ty, a, b) / 255f;
        }
    }

    private static int rgb(int red, int green, int blue) {
        return 0xff000000 | blue << 16 | green << 8 | red;
    }

    private static int blend(int from, int to, float weight) {
        return rgb(
                Math.round(Mth.lerp(weight, from & 255, to & 255)),
                Math.round(Mth.lerp(weight, from >>> 8 & 255, to >>> 8 & 255)),
                Math.round(Mth.lerp(weight, from >>> 16 & 255, to >>> 16 & 255)));
    }

    private static void paint(NativeImage image, int band, long seed, int deep, MaskSheet masks) {
        float strength = (band - 1) / 15f;
        float deepT = deep / (float)DEEP_STEPS;
        int base = blend(rgb(181 - Math.round(22 * strength), 221 - Math.round(12 * strength), 250),
                rgb(86, 132, 196), deepT);
        int dark = blend(rgb(63 - Math.round(35 * strength), 114 - Math.round(55 * strength),
                161 - Math.round(48 * strength)), rgb(26, 45, 88), deepT);
        int edge = rgb(231, 249, 255);
        image.fillRect(0, 0, SIZE, SIZE, base);
        Random random = new Random(seed);

        for (int n = 0; n < 17 + 3 * band; n++) {
            int variant = random.nextInt(COLS * ROWS);
            int cx = random.nextInt(SIZE);
            int cy = random.nextInt(SIZE);
            double angle = random.nextDouble() * Math.PI * 2.0;
            double cos = Math.cos(angle);
            double sin = Math.sin(angle);
            double width = 105.0 + random.nextDouble() * 104.0;
            double height = width * (0.34 + random.nextDouble() * 0.19);
            double sx = masks.width / width;
            double sy = masks.height / height;
            int rx = (int)Math.ceil(0.5 * (Math.abs(cos) * width + Math.abs(sin) * height)) + 5;
            int ry = (int)Math.ceil(0.5 * (Math.abs(sin) * width + Math.abs(cos) * height)) + 5;

            for (int dy = -ry; dy <= ry; dy++) {
                for (int dx = -rx; dx <= rx; dx++) {
                    double u = (cos * dx + sin * dy) * sx + masks.width * 0.5;
                    double v = (-sin * dx + cos * dy) * sy + masks.height * 0.5;
                    float line = masks.sample(variant, u, v);
                    line = Math.max(line, 0.83f * masks.sample(variant, u + 1.05 * sx, v));
                    line = Math.max(line, 0.83f * masks.sample(variant, u, v - 1.20 * sy));
                    float rim = masks.sample(variant, u - 2.0 * sx, v - 2.4 * sy);
                    if (line + rim < 0.004f) continue;

                    int x = (cx + dx) & WRAP;
                    int y = (cy + dy) & WRAP;
                    int old = image.getPixelRGBA(x, y);
                    int color = blend(old, edge, rim * 0.88f);
                    color = blend(color, dark, Mth.clamp(line * 1.18f, 0f, 1f));
                    image.setPixelRGBA(x, y, color);
                }
            }
        }
    }
}
