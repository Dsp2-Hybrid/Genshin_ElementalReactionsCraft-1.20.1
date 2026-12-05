package com.dsp2.genshinerc.client.render.vfx.trail.shaders.weapons.test;

import com.guhao.vix.util.RenderUtils;
import com.mojang.blaze3d.platform.GlStateManager.DestFactor;
import com.mojang.blaze3d.platform.GlStateManager.SourceFactor;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.blaze3d.vertex.VertexSorting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.particle.ParticleRenderType;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.client.renderer.texture.TextureManager;
import net.minecraft.resources.ResourceLocation;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;

public class WeaponEffectRenderType implements ParticleRenderType {
    private static final Set<String> SCREEN_PARAMS = Set.of("glow", "distort", "distortFreq");

    private static final WeaponEffectPipeline PPL = new WeaponEffectPipeline(
            ResourceLocation.fromNamespaceAndPath("genshinerc", "weapon_effect"));
    private record Key(WeaponShaderMode mode, ResourceLocation texture) {}
    private static final Map<Key, WeaponEffectRenderType> CACHE = new HashMap<>();

    private final ResourceLocation texture;
    private final WeaponShaderMode mode;

    private WeaponEffectRenderType(ResourceLocation texture, WeaponShaderMode mode) {
        this.texture = texture;
        this.mode = mode;
    }

    public static WeaponEffectRenderType get(ResourceLocation texture, WeaponShaderMode mode) {
        return CACHE.computeIfAbsent(new Key(mode, texture), k -> new WeaponEffectRenderType(texture, mode));
    }

    @Override
    public void begin(BufferBuilder builder, TextureManager manager) {
        RenderSystem.enableBlend();
        RenderSystem.disableCull();
        RenderSystem.blendFuncSeparate(SourceFactor.ONE, DestFactor.ONE, SourceFactor.ONE, DestFactor.ONE);
        RenderSystem.disableDepthTest();
        RenderSystem.depthMask(false);

        PPL.start();

        ShaderInstance found = WeaponShaderManager.getShader(mode);
        final ShaderInstance shader = found != null ? found : GameRenderer.getPositionTexColorShader();
        RenderSystem.setShader(() -> shader);

        if (shader != null) {
            var time = shader.safeGetUniform("Time");
            if (time != null) time.set((System.currentTimeMillis() % 100000L) / 1000f);
            var size = shader.safeGetUniform("OutSize");
            if (size != null) size.set((float) Minecraft.getInstance().getWindow().getWidth(), (float) Minecraft.getInstance().getWindow().getHeight());

            for (ParamSpec spec : mode.params) {
                if (SCREEN_PARAMS.contains(spec.name())) continue;
                var u = shader.safeGetUniform(spec.uniformName());
                if (u != null) u.set(WeaponShaderParams.get(mode, spec.name()));
            }
        }

        if (this.texture != null) RenderUtils.GLSetTexture(this.texture);

        builder.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX_COLOR);
    }

    @Override
    public void end(Tesselator tesselator) {
        tesselator.getBuilder().setQuadSorting(VertexSorting.DISTANCE_TO_ORIGIN);
        tesselator.end();

        PPL.call();
        PPL.suspend();

        RenderSystem.depthMask(true);
        RenderSystem.enableDepthTest();
        RenderSystem.disableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.enableCull();
    }

    @Override
    public String toString() {
        return "genshinerc:weapon_effect_" + mode.name().toLowerCase();
    }
}