package com.dsp2.genshinerc.client.render.hud.bar.element;

import com.dsp2.genshinerc.client.render.hud.bar.config.BarConfig;
import com.dsp2.genshinerc.client.render.vfx.config.VFXConfig;
import com.dsp2.genshinerc.client.render.world.component.damageindicator.config.DamageIndicatorConfig;
import com.dsp2.genshinerc.client.render.hud.HudDraw;
import com.dsp2.genshinerc.client.render.hud.WhiteMaskTextures;
import com.dsp2.genshinerc.common.core.element.ElementGauge;
import com.dsp2.genshinerc.common.core.element.ElementType;
import net.minecraft.Util;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import org.joml.Matrix4f;

import java.util.List;

public final class ElementHudRenderer {
    private ElementHudRenderer() {}

    public static void render(LivingEntity entity, Matrix4f matrix, MultiBufferSource buffers,
                              BarConfig cfg, float hudX, float hudY, float globalAlpha) {

        VFXConfig vfx = VFXConfig.get();
        EntityAuras auras = ClientAuraCache.get(entity.getId());
        if (auras == null) return;

        long nowMs = Util.getMillis();
        double nowTicks = ClientAura.nowTicks();
        List<ClientAura> visible = auras.layout(nowMs, nowTicks, cfg);
        if (auras.isEmpty()) {
            ClientAuraCache.remove(entity.getId());
            return;
        }
        if (visible.isEmpty()) return;

        boolean isPlayer = entity instanceof Player;
        int baseElementY = isPlayer ? (int)cfg.playerElementOffsetY : cfg.elementOffsetY;
        int gaugeYOffset = 0;

        float box = (cfg.elementBoxSize / 100f) * cfg.elementScale;
        float step = box + (cfg.elementSpacing / 100f) * cfg.elementScale;
        float rowCenterX = hudX + cfg.elementOffsetX / 100f;
        float centerY = hudY + baseElementY / 100f  + box / 2f;
        float centerSlot = (auras.layoutCount() - 1f) / 2f;

        for (ClientAura aura : visible) {
            float cx = rowCenterX + (aura.slot() - centerSlot) * step;
            drawAura(matrix, buffers, cfg, vfx, aura, cx, centerY, box, globalAlpha, nowTicks, nowMs, gaugeYOffset);
        }
    }

    private static void drawAura(Matrix4f m, MultiBufferSource buffers, BarConfig cfg, VFXConfig vfx, ClientAura aura,
                                 float cx, float cy, float box, float globalAlpha, double nowTicks, long nowMs, int gaugeYOffset) {
        float gauge = aura.display(nowTicks, nowMs);
        float white = aura.whiteness(nowMs, cfg);
        float alpha = globalAlpha * aura.opacity(nowTicks, nowMs, gauge, cfg, vfx);

        boolean middleAura = aura.type() == ElementType.FROZEN
                || aura.type() == ElementType.QUICKEN
                || aura.type() == ElementType.BURNING;
        if (middleAura) {
            alpha = globalAlpha * (gauge >= 1f ? 1f : 0.8f + 0.2f * Mth.clamp(gauge, 0f, 1f));
        }

        if (aura.type() == ElementType.QUICKEN) {
            white = Math.max(white, (float) (0.5 + 0.5 * Math.sin(nowTicks * 0.36)));
        }
        if (alpha <= 0.004f) return;

        float z = cfg.elementOffsetZ;
        float half = box / 2f;
        int color = elementColor(aura.type());

        float barW = box * cfg.elementGaugeWidth / 100f;
        float barH = box * cfg.elementGaugeHeight / 100f;
        float barBottom = cy + half + box * cfg.elementGaugeGap / 100f + gaugeYOffset / 100f;
        float bx1 = cx - barW / 2f;
        HudDraw.rect(m, buffers, bx1, barBottom, bx1 + barW, barBottom + barH, z,
                HudDraw.scaleRgb(color, cfg.elementGaugeBgBrightness), alpha * cfg.elementGaugeBgAlpha * 0.85f);
        float fill = Mth.clamp(gauge / ElementGauge.MAX_GAUGE, 0f, 1f);
        if (fill > 0.001f) {
            if (middleAura) {
                float filledWidth = barW * fill;
                float baseColorPhase = (float) (0.5 - 0.5 * Math.cos(nowTicks * 0.12));
                int baseColor = middleAuraBaseColor(aura.type(), baseColorPhase);
                HudDraw.rect(m, buffers, bx1, barBottom, bx1 + filledWidth, barBottom + barH, z,
                        baseColor, alpha * 0.88f);
                float shineWidth = Math.min(filledWidth * 0.34f, Math.max(barW * 0.12f, 0.001f));
                float travel = (float) ((nowTicks * 0.035) % 1.0);
                float shineCenter = -shineWidth + (filledWidth + shineWidth * 2f) * travel;
                int segments = 12;
                for (int i = 0; i < segments; i++) {
                    float t = (i + 0.5f) / segments;
                    float x0 = Math.max(bx1, shineCenter - shineWidth + 2f * shineWidth * i / segments);
                    float x1 = Math.min(bx1 + filledWidth, shineCenter - shineWidth + 2f * shineWidth * (i + 1) / segments);
                    if (x1 <= x0) continue;
                    float intensity = 1f - Math.abs(t * 2f - 1f);
                    float shineAlpha = 0.24f + 0.58f * intensity;
                    HudDraw.rect(m, buffers, x0, barBottom, x1, barBottom + barH, z + 0.001f,
                            0xFFFFFF, alpha * shineAlpha);
                }
            } else {
                HudDraw.rect(m, buffers, bx1, barBottom, bx1 + barW * fill, barBottom + barH, z,
                        HudDraw.lerpRgb(color, 0xFFFFFF, white), alpha * 0.7f);
            }
        }

        ResourceLocation icon = ElementTextures.currentFrame(aura.type(), nowMs);
        HudDraw.quad(m, buffers, icon, cx - half, cy - half, cx + half, cy + half, 0, 0, 1, 1, z, 0xFFFFFF, alpha);
        if (white > 0.004f) {
            ResourceLocation mask = WhiteMaskTextures.get(icon);
            if (mask != null) {
                HudDraw.quad(m, buffers, mask, cx - half, cy - half, cx + half, cy + half, 0, 0, 1, 1, z, 0xFFFFFF, alpha * white);
            }
        }
    }

    private static int middleAuraBaseColor(ElementType type, float phase) {
        int first;
        int second;
        if (type == ElementType.FROZEN) {
            first = 0x82DFFF;
            second = 0x347FCB;
        } else if (type == ElementType.QUICKEN) {
            first = 0x75C94A;
            second = 0x8267D8;
        } else {
            first = 0x75C94A;
            second = 0xEF6738;
        }
        float smooth = phase * phase * (3f - 2f * phase);
        return HudDraw.lerpRgb(first, second, smooth);
    }

    private static int interpolateColor(int first, int second, float amount) {
        float t = Mth.clamp(amount, 0f, 1f);
        int red = Mth.lerpInt(t, (first >> 16) & 255, (second >> 16) & 255);
        int green = Mth.lerpInt(t, (first >> 8) & 255, (second >> 8) & 255);
        int blue = Mth.lerpInt(t, first & 255, second & 255);
        return (red << 16) | (green << 8) | blue;
    }
    public static int elementColor(ElementType type) {
        return BarConfig.toAwt(DamageIndicatorConfig.get().colorFor(type.colorKey())).getRGB() & 0xFFFFFF;
    }
}
