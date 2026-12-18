package com.dsp2.genshinerc.client.render.vfx.lumenfx.mesh;

import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.logging.LogUtils;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterShadersEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.io.IOException;

@SuppressWarnings({"deprecation", "removal"})
@Mod.EventBusSubscriber(modid = "genshinerc", value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.MOD)
public final class GercSlashSheet extends RenderType {
    private static ShaderInstance shader;
    private static final String[] KEYS = {"Root", "Tip", "Core", "Intensity", "Speed", "Edge", "Detail"};
    private static final float[][] DEFAULTS = new float[KEYS.length][];
    private static GercSweptMaterial.Profile applied;

    private static void loaded(ShaderInstance instance) {
        applied = null;
        for (int i = 0; i < KEYS.length; i++) {
            var uniform = instance.getUniform(KEYS[i]);
            if (uniform == null || uniform.getFloatBuffer() == null || uniform.getCount() != (i < 3 ? 3 : 1)) {
                LogUtils.getLogger().error("[GERC] Invalid slash sheet uniform: {}", KEYS[i]);
                shader = null;
                return;
            }
            float[] data = new float[uniform.getCount()];
            uniform.getFloatBuffer().get(0, data);
            DEFAULTS[i] = data;
        }
        shader = instance;
    }

    public static boolean available() {
        return shader != null;
    }

    private static void color(String key, int rgb) {
        shader.getUniform(key).set(((rgb >>> 16) & 255) / 255f, ((rgb >>> 8) & 255) / 255f, (rgb & 255) / 255f);
    }

    public static void palette(GercSweptMaterial.Profile profile) {
        if (shader == null || applied == profile) return;
        shader.safeGetUniform("AstralMode").set(profile == null ? 1f : 0f);
        if (profile == null) {
            for (int i = 0; i < KEYS.length; i++) shader.getUniform(KEYS[i]).set(DEFAULTS[i]);
        } else {
            color("Root", profile.root());
            color("Tip", profile.tip());
            color("Core", profile.core());
            shader.getUniform("Intensity").set(profile.get(GercSweptMaterial.Param.INTENSITY));
            shader.getUniform("Speed").set(profile.get(GercSweptMaterial.Param.FLOW_A));
            shader.getUniform("Edge").set(profile.get(GercSweptMaterial.Param.EDGE));
            shader.getUniform("Detail").set(profile.get(GercSweptMaterial.Param.DETAIL));
        }
        applied = profile;
    }
    private static final RenderType TYPE = RenderType.create(
            "gerc_slash_sheet", DefaultVertexFormat.NEW_ENTITY, VertexFormat.Mode.QUADS,
            262144, false, true, CompositeState.builder()
                    .setShaderState(new ShaderStateShard(() -> shader))
                    .setTextureState(MultiTextureStateShard.builder()
                            .add(texture("base"), true, false)
                            .add(texture("flow"), true, false).build())
                    .setTransparencyState(TRANSLUCENT_TRANSPARENCY)
                    .setDepthTestState(LEQUAL_DEPTH_TEST)
                    .setCullState(NO_CULL).setWriteMaskState(COLOR_WRITE)
                    .setLightmapState(NO_LIGHTMAP).setOverlayState(NO_OVERLAY)
                    .createCompositeState(false));

    private GercSlashSheet(String name, VertexFormat format, VertexFormat.Mode mode, int size,
                           boolean crumbling, boolean sorting, Runnable setup, Runnable clear) {
        super(name, format, mode, size, crumbling, sorting, setup, clear);
    }

    private static ResourceLocation texture(String name) {
        return new ResourceLocation("genshinerc", "textures/vfx/slashtrail/astral/" + name + ".png");
    }

    @SubscribeEvent
    public static void register(RegisterShadersEvent event) {
        shader = null;
        try {
            event.registerShader(new ShaderInstance(event.getResourceProvider(),
                    new ResourceLocation("genshinerc", "gerc_slash_sheet"), DefaultVertexFormat.NEW_ENTITY),
                    GercSlashSheet::loaded);
        } catch (IOException | RuntimeException error) {
            LogUtils.getLogger().error("[GERC] Slash sheet unavailable", error);
        }
    }

    public static RenderType prepare(float partial) {
        var level = Minecraft.getInstance().level;
        if (shader == null || level == null) return null;
        var time = shader.getUniform("GercTime");
        if (time != null) time.set((level.getGameTime() % 72000L + partial) / 20f);
        return TYPE;
    }
}

