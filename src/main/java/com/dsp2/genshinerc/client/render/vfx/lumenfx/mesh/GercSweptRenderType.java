package com.dsp2.genshinerc.client.render.vfx.lumenfx.mesh;

import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;

import java.util.HashMap;
import java.util.Map;

public final class GercSweptRenderType extends RenderType {

    private record Textures(
            ResourceLocation first,
            ResourceLocation second
    ) {
    }

    private static final Map<Textures, RenderType> TYPES =
            new HashMap<>();

    private GercSweptRenderType(
            String name,
            VertexFormat format,
            VertexFormat.Mode mode,
            int size,
            boolean crumbling,
            boolean sorting,
            Runnable setup,
            Runnable clear
    ) {
        super(
                name,
                format,
                mode,
                size,
                crumbling,
                sorting,
                setup,
                clear
        );
    }

    public static RenderType resolve(
            ResourceLocation first,
            ResourceLocation second
    ) {
        Textures key = new Textures(first, second);

        return TYPES.computeIfAbsent(
                key,
                GercSweptRenderType::createMaterial
        );
    }

    private static RenderType createMaterial(
            Textures textures
    ) {
        return RenderType.create(
                "gerc_swept_material",
                DefaultVertexFormat.NEW_ENTITY,
                VertexFormat.Mode.QUADS,
                262144,
                false,
                true,
                CompositeState.builder()
                        .setShaderState(
                                new ShaderStateShard(
                                        GercSweptMaterial::shader
                                )
                        )
                        .setTextureState(
                                MultiTextureStateShard.builder()
                                        .add(
                                                textures.first(),
                                                false,
                                                false
                                        )
                                        .add(
                                                textures.second(),
                                                false,
                                                false
                                        )
                                        .build()
                        )
                        .setTransparencyState(
                                TRANSLUCENT_TRANSPARENCY
                        )
                        .setDepthTestState(
                                LEQUAL_DEPTH_TEST
                        )
                        .setCullState(
                                NO_CULL
                        )
                        .setWriteMaskState(
                                COLOR_WRITE
                        )
                        .setLightmapState(
                                NO_LIGHTMAP
                        )
                        .setOverlayState(
                                NO_OVERLAY
                        )
                        .createCompositeState(false)
        );
    }
}
