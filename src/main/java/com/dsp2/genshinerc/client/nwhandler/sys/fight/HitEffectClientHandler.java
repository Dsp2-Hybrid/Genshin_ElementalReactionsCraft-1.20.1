package com.dsp2.genshinerc.client.nwhandler.sys.fight;

import com.dsp2.genshinerc.client.render.vfx.feature.light.AaapEmitterLights;
import com.mojang.logging.LogUtils;
import mod.chloeprime.aaaparticles.api.client.EffectRegistry;
import mod.chloeprime.aaaparticles.api.client.effekseer.ParticleEmitter;
import mod.chloeprime.aaaparticles.client.installer.NativePlatform;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;

public final class HitEffectClientHandler {
    private HitEffectClientHandler() {}

    public static void spawn(double x, double y, double z, ResourceLocation effectId, float scale,
                             float lightSec, float fadeSec) {
        if (effectId == null || !Double.isFinite(x) || !Double.isFinite(y) || !Double.isFinite(z)) return;
        Minecraft mc = Minecraft.getInstance();
        mc.execute(() -> {
            var level = mc.level;
            if (level == null || NativePlatform.isRunningOnUnsupportedPlatform()) return;

            EffectRegistry.load(effectId).thenAcceptAsync(definition -> {
                if (mc.level != level) return;
                ParticleEmitter emitter = definition.play();
                if (emitter == ParticleEmitter.dummy(emitter.type)) return;

                float size = Float.isFinite(scale) && scale > 0f ? Math.min(scale, 8f) : 1f;
                emitter.setPosition((float) x, (float) y, (float) z);
                emitter.setScale(size, size, size);
                AaapEmitterLights.position(emitter, x, y, z);
                AaapEmitterLights.size(emitter, size, size, size);
                AaapEmitterLights.bindHit(emitter, definition, effectId, lightSec, fadeSec);
            }, mc).exceptionally(error -> {
                LogUtils.getLogger().warn("Could not play AAA hit effect {}", effectId, error);
                return null;
            });
        });
    }
}
