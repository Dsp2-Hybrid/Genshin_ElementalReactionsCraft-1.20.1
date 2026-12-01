package com.dsp2.genshinerc.client.render.entity.elereaction;

import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import org.joml.Matrix4f;
import org.joml.Vector3f;

@SuppressWarnings({"deprecation", "removal"})
public final class CrystallizeShardRenderTypes extends RenderType {
    private static final ResourceLocation WHITE =
            new ResourceLocation("genshinerc", "textures/effect/world_effect_white.png");

    public static final RenderType BODY = material("crystallize_body", true, false);
    public static final RenderType EDGE = material("crystallize_edge", false, false);
    public static final RenderType CORE_SOLID = material("dendro_body", true, true);
    public static final RenderType CORE_SOFT = material("dendro_soft", true, false);
    public static final RenderType CORE_GLAZE = material("dendro_glaze", true, false);
    public static final RenderType SHIELD = material("shield_tiles", true, false);
    public static final RenderType FRAGMENTS = material("reaction_fragments", false, false);

    private CrystallizeShardRenderTypes() {
        super("genshinerc_world_effect", DefaultVertexFormat.NEW_ENTITY, VertexFormat.Mode.TRIANGLES,
                256, false, false, () -> {}, () -> {});
    }

    private static RenderType material(String name, boolean cull, boolean depthWrite) {
        return RenderType.create("genshinerc_" + name, DefaultVertexFormat.NEW_ENTITY,
                VertexFormat.Mode.TRIANGLES, 16384, false, false, CompositeState.builder()
                        .setShaderState(RENDERTYPE_ENTITY_TRANSLUCENT_EMISSIVE_SHADER)
                        .setTextureState(new TextureStateShard(WHITE, false, false))
                        .setTransparencyState(TRANSLUCENT_TRANSPARENCY)
                        .setDepthTestState(LEQUAL_DEPTH_TEST)
                        .setWriteMaskState(depthWrite ? COLOR_DEPTH_WRITE : COLOR_WRITE)
                        .setCullState(cull ? CULL : NO_CULL)
                        .setLightmapState(LIGHTMAP)
                        .setOverlayState(OVERLAY)
                        .createCompositeState(false));
    }

    public static void vertex(VertexConsumer out, Matrix4f model, Vector3f p, Vector3f normal,
                              int rgb, int alpha) {
        out.vertex(model, p.x, p.y, p.z)
                .color((rgb >>> 16) & 255, (rgb >>> 8) & 255, rgb & 255, alpha)
                .uv(0.5f, 0.5f)
                .overlayCoords(OverlayTexture.NO_OVERLAY)
                .uv2(LightTexture.FULL_BRIGHT)
                .normal(normal.x, normal.y, normal.z)
                .endVertex();
    }
}
