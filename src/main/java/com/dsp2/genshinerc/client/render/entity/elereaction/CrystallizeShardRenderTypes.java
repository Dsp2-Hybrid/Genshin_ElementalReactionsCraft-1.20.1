package com.dsp2.genshinerc.client.render.entity.elereaction;

import com.dsp2.genshinerc.GenshinERC;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.RenderStateShard;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterShadersEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.io.IOException;

@SuppressWarnings({"deprecation", "removal"})
@Mod.EventBusSubscriber(modid = GenshinERC.MODID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.MOD)
public final class CrystallizeShardRenderTypes extends RenderStateShard {
    private static ShaderInstance shader, coreBody, coreGlaze; private static final ShaderStateShard SEED = new ShaderStateShard(() -> coreBody == null ? GameRenderer.getPositionColorShader() : coreBody), GLAZE = new ShaderStateShard(() -> coreGlaze == null ? GameRenderer.getPositionColorShader() : coreGlaze); public static final RenderType CORE_SOLID = core("seed_body",SEED,true), CORE_SOFT = core("seed_soft",SEED,false), CORE_GLAZE = core("seed_glaze",GLAZE,false); private static RenderType core(String id,ShaderStateShard material,boolean solid){return RenderType.create(id,DefaultVertexFormat.POSITION_COLOR,VertexFormat.Mode.TRIANGLES,1024,false,false,RenderType.CompositeState.builder().setShaderState(material).setTransparencyState(TRANSLUCENT_TRANSPARENCY).setCullState(CULL).setDepthTestState(LEQUAL_DEPTH_TEST).setWriteMaskState(solid?COLOR_DEPTH_WRITE:COLOR_WRITE).createCompositeState(false));}

    private static final ShaderStateShard MATERIAL = new ShaderStateShard(
            () -> shader == null ? GameRenderer.getPositionColorShader() : shader);

    public static final RenderType BODY = RenderType.create("genshinerc_crystallize_body",
            DefaultVertexFormat.POSITION_COLOR, VertexFormat.Mode.TRIANGLES, 512, false, false,
            RenderType.CompositeState.builder().setShaderState(MATERIAL)
                    .setTransparencyState(TRANSLUCENT_TRANSPARENCY).setCullState(CULL)
                    .setDepthTestState(LEQUAL_DEPTH_TEST).setWriteMaskState(COLOR_WRITE)
                    .createCompositeState(false));

    public static final RenderType EDGE = RenderType.create("genshinerc_crystallize_edge",
            DefaultVertexFormat.POSITION_COLOR, VertexFormat.Mode.TRIANGLES, 512, false, false,
            RenderType.CompositeState.builder().setShaderState(MATERIAL)
                    .setTransparencyState(TRANSLUCENT_TRANSPARENCY).setCullState(NO_CULL)
                    .setDepthTestState(LEQUAL_DEPTH_TEST).setWriteMaskState(COLOR_WRITE)
                    .createCompositeState(false));

    private CrystallizeShardRenderTypes() {
        super("genshinerc_crystallize", () -> {}, () -> {});
    }

    @SubscribeEvent
    public static void register(RegisterShadersEvent event) throws IOException {
        event.registerShader(new ShaderInstance(event.getResourceProvider(),
                        new ResourceLocation(GenshinERC.MODID, "entity/drops/shard_alpha"), DefaultVertexFormat.POSITION_COLOR),
                loaded -> shader = loaded); event.registerShader(new ShaderInstance(event.getResourceProvider(),new ResourceLocation(GenshinERC.MODID,"entity/drops/dendro_body"),DefaultVertexFormat.POSITION_COLOR),loaded->coreBody=loaded); event.registerShader(new ShaderInstance(event.getResourceProvider(),new ResourceLocation(GenshinERC.MODID,"entity/drops/dendro_glaze"),DefaultVertexFormat.POSITION_COLOR),loaded->coreGlaze=loaded);
    }
}
