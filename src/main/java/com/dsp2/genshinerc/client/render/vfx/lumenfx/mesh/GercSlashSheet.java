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
        return new ResourceLocation("genshinerc", "textures/vfx/slashtrail/auric_rift/" + name + ".png");
    }

    @SubscribeEvent
    public static void register(RegisterShadersEvent event) {
        shader = null;
        try {
            event.registerShader(new ShaderInstance(event.getResourceProvider(),
                    new ResourceLocation("genshinerc", "gerc_slash_sheet"), DefaultVertexFormat.NEW_ENTITY),
                    loaded -> shader = loaded);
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
