package com.dsp2.genshinerc.mixin.client.render;

import com.dsp2.genshinerc.client.render.entity.elereaction.overlay.FrozenMeshCapture;
import com.dsp2.genshinerc.client.render.entity.elereaction.overlay.FrozenSurface;
import com.guhao.vix.client.compat.oculus.OculusShaderCompat;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.Tesselator;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.resources.ResourceLocation;
import org.lwjgl.opengl.GL;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL30;
import org.lwjgl.opengl.GL33;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.lang.reflect.Method;

@Mixin(LevelRenderer.class)
public abstract class MixinFrozenLevelEntities {
    @Shadow
    @Final
    private static ResourceLocation RAIN_LOCATION;

    @Unique
    private static boolean genshinerc$irisResolved;

    @Unique
    private static Object genshinerc$irisApi;

    @Unique
    private static Method genshinerc$irisShaderPackInUse;

    @Inject(method = "renderLevel", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/LevelRenderer;renderEntity(Lnet/minecraft/world/entity/Entity;DDDFLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;)V"))
    private void genshinerc$beginWorldEntity(CallbackInfo ci) {
        FrozenMeshCapture.enterEntityPass();
    }

    @Inject(method = "renderLevel", at = @At(value = "INVOKE", shift = At.Shift.AFTER,
            target = "Lnet/minecraft/client/renderer/LevelRenderer;renderEntity(Lnet/minecraft/world/entity/Entity;DDDFLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;)V"))
    private void genshinerc$endWorldEntity(CallbackInfo ci) {
        FrozenMeshCapture.leaveEntityPass();
    }

    @Redirect(
            method = "renderSnowAndRain(Lnet/minecraft/client/renderer/LightTexture;FDDD)V",
            at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/vertex/Tesselator;end()V"),
            require = 1
    )
    private void genshinerc$drawVanillaRainWithVerticalRepeat(Tesselator tesselator) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;

        if (player == null || player.level() != mc.level || mc.getCameraEntity() != player
                || !FrozenSurface.frozen(player)) {
            tesselator.end();
            return;
        }

        int diffuse = RenderSystem.getShaderTexture(0);
        AbstractTexture rain = mc.getTextureManager().getTexture(RAIN_LOCATION, null);

        if (diffuse <= 0 || rain == null || rain.getId() != diffuse || genshinerc$shaderPackActive()) {
            tesselator.end();
            return;
        }

        var capabilities = GL.getCapabilities();
        boolean samplerSupported = capabilities.OpenGL33 || capabilities.GL_ARB_sampler_objects;
        int previousSampler = samplerSupported ? GL30.glGetIntegeri(GL33.GL_SAMPLER_BINDING, 0) : 0;
        int previousWrap = genshinerc$setVerticalWrap(diffuse, GL11.GL_REPEAT);

        try {
            if (previousSampler != 0) {
                GL33.glBindSampler(0, 0);
            }
            tesselator.end();
        } finally {
            try {
                if (previousWrap != GL11.GL_REPEAT) {
                    genshinerc$setVerticalWrap(diffuse, previousWrap);
                }
            } finally {
                if (previousSampler != 0) {
                    GL33.glBindSampler(0, previousSampler);
                }
            }
        }
    }

    @Unique
    private static int genshinerc$setVerticalWrap(int texture, int wrap) {
        int previousBinding = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
        boolean rebound = previousBinding != texture;

        if (rebound) {
            GL11.glBindTexture(GL11.GL_TEXTURE_2D, texture);
        }

        try {
            int previousWrap = GL11.glGetTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_T);
            if (previousWrap != wrap) {
                GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_T, wrap);
            }
            return previousWrap;
        } finally {
            if (rebound) {
                GL11.glBindTexture(GL11.GL_TEXTURE_2D, previousBinding);
            }
        }
    }

    @Unique
    private static boolean genshinerc$shaderPackActive() {
        try {
            if (OculusShaderCompat.isShaderPackActive() || OculusShaderCompat.isShadowPass()) {
                return true;
            }
        } catch (RuntimeException | LinkageError ignored) {
        }

        if (!genshinerc$irisResolved) {
            genshinerc$irisResolved = true;
            for (String name : new String[]{
                    "net.irisshaders.iris.api.v0.IrisApi",
                    "net.coderbot.iris.api.v0.IrisApi"
            }) {
                try {
                    Class<?> type = Class.forName(name);
                    Object api = type.getMethod("getInstance").invoke(null);
                    if (api != null) {
                        genshinerc$irisShaderPackInUse = type.getMethod("isShaderPackInUse");
                        genshinerc$irisApi = api;
                        break;
                    }
                } catch (ReflectiveOperationException | RuntimeException | LinkageError ignored) {
                }
            }
        }

        if (genshinerc$irisShaderPackInUse == null) {
            return false;
        }

        try {
            return Boolean.TRUE.equals(genshinerc$irisShaderPackInUse.invoke(genshinerc$irisApi));
        } catch (ReflectiveOperationException | RuntimeException | LinkageError ignored) {
            return false;
        }
    }
}
