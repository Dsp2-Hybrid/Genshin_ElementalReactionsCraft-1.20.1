package com.dsp2.genshinerc.mixin.client.render.vfx;

import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.texture.DynamicTexture;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(LightTexture.class)
public interface VanillaLightTextureAccess {
    @Accessor("lightTexture")
    DynamicTexture genshinerc$getLightmap();
}
