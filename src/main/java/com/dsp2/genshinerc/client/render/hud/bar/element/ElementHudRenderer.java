package com.dsp2.genshinerc.client.render.hud.bar.element;

import com.dsp2.genshinerc.client.render.hud.HudDraw;
import com.dsp2.genshinerc.client.render.hud.HudRenderTypes;
import com.dsp2.genshinerc.client.render.hud.WhiteMaskTextures;
import com.dsp2.genshinerc.client.render.hud.bar.config.BarConfig;
import com.dsp2.genshinerc.client.render.vfx.config.VFXConfig;
import com.dsp2.genshinerc.client.render.world.component.damageindicator.config.DamageIndicatorConfig;
import com.dsp2.genshinerc.common.core.element.ElementGauge;
import com.dsp2.genshinerc.common.core.element.ElementType;
import com.dsp2.genshinerc.common.core.element.FrozenControl;
import com.mojang.blaze3d.vertex.VertexConsumer;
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
        EntityAuras auras = ClientAuraCache.get(entity.getId());
        if (auras == null) return;

        VFXConfig vfx = VFXConfig.get();
        long now = Util.getMillis();
        double ticks = ClientAura.nowTicks();
        List<ClientAura> visible = auras.layout(now, ticks, cfg);
        if (auras.isEmpty()) {
            ClientAuraCache.remove(entity.getId());
            return;
        }
        if (visible.isEmpty()) return;

        int offsetY = entity instanceof Player ? (int) cfg.playerElementOffsetY : cfg.elementOffsetY;
        float box = cfg.elementBoxSize / 100f * cfg.elementScale;
        float step = box + cfg.elementSpacing / 100f * cfg.elementScale;
        float rowX = hudX + cfg.elementOffsetX / 100f;
        float rowY = hudY + offsetY / 100f + box / 2f;
        float center = (auras.layoutCount() - 1f) / 2f;

        for (ClientAura aura : visible) {
            drawAura(matrix, buffers, cfg, vfx, aura, rowX + (aura.slot() - center) * step,
                    rowY, box, globalAlpha, ticks, now);
        }
    }

    private static void drawAura(Matrix4f m, MultiBufferSource buffers, BarConfig cfg, VFXConfig vfx,
                                 ClientAura aura, float cx, float cy, float box, float globalAlpha,
                                 double ticks, long now) {
        ElementType type = aura.type();
        boolean reaction = type == ElementType.FROZEN || type == ElementType.QUICKEN || type == ElementType.BURNING;
        float gauge = aura.display(ticks, now);
        float alpha = globalAlpha * aura.opacity(ticks, now, gauge, cfg, vfx);
        if (reaction) {
            alpha = globalAlpha * Mth.lerp(Mth.clamp(gauge, 0f, 1f), 0.8f, 1f);
        }
        if (alpha <= 0.004f) return;

        float white = aura.whiteness(now, cfg);
        float z = cfg.elementOffsetZ;
        float half = box * 0.5f;
        float width = box * cfg.elementGaugeWidth / 100f;
        float height = box * cfg.elementGaugeHeight / 100f;
        float y = cy + half + box * cfg.elementGaugeGap / 100f;
        float x = cx - width * 0.5f;
        float max = type == ElementType.FROZEN ? FrozenControl.MAX_GAUGE : ElementGauge.MAX_GAUGE;
        float fill = Mth.clamp(gauge / max, 0f, 1f);
        int normal = elementColor(type);
        int tint = reaction ? reactionColor(type, now) : normal;

        HudDraw.rect(m, buffers, x, y, x + width, y + height, z,
                HudDraw.scaleRgb(tint, cfg.elementGaugeBgBrightness), alpha * cfg.elementGaugeBgAlpha * 0.85f);
        float filled = width * fill;
        if (fill > 0.001f && filled > 0f && height > 0f) {
            if (reaction) {
                HudDraw.rect(m, buffers, x, y, x + filled, y + height, z,
                        HudDraw.lerpRgb(tint, 0xFFFFFF, white), alpha * 0.92f);
                sweep(m, buffers, x, y, filled, height, z, alpha, now);
            } else {
                HudDraw.rect(m, buffers, x, y, x + filled, y + height, z,
                        HudDraw.lerpRgb(tint, 0xFFFFFF, white), alpha * 0.7f);
            }
        }

        ResourceLocation icon = ElementTextures.currentFrame(type, now);
        HudDraw.quad(m, buffers, icon, cx - half, cy - half, cx + half, cy + half,
                0, 0, 1, 1, z, 0xFFFFFF, alpha);
        float iconWhite = type == ElementType.QUICKEN
                ? Math.max(white, (float) (0.5 + 0.5 * Math.sin(ticks * 0.36))) : white;
        if (iconWhite > 0.004f) {
            ResourceLocation mask = WhiteMaskTextures.get(icon);
            if (mask != null) {
                HudDraw.quad(m, buffers, mask, cx - half, cy - half, cx + half, cy + half,
                        0, 0, 1, 1, z, 0xFFFFFF, alpha * iconWhite);
            }
        }
    }

    private static int reactionColor(ElementType type, long now) {
        float mix = (float) (0.5 - 0.5 * Math.cos((now % 3400L) * Math.PI * 2.0 / 3400.0));
        return switch (type) {
            case FROZEN -> {
                int cryo = elementColor(ElementType.CRYO);
                yield HudDraw.lerpRgb(cryo, HudDraw.lerpRgb(cryo, 0x337AC4, 0.46f), mix);
            }
            case QUICKEN -> HudDraw.lerpRgb(elementColor(ElementType.DENDRO), elementColor(ElementType.ELECTRO), mix);
            case BURNING -> HudDraw.lerpRgb(elementColor(ElementType.DENDRO), elementColor(ElementType.PYRO), mix);
            default -> elementColor(type);
        };
    }

    private static void sweep(Matrix4f m, MultiBufferSource buffers, float left, float y, float width,
                              float height, float z, float alpha, long now) {
        float right = left + width;
        float half = width * 0.29f;
        float t = (now % 1550L) / 1550f;
        float center = Mth.lerp(t, left - half, right + half);
        float start = Math.max(left, center - half);
        float end = Math.min(right, center + half);
        if (end <= start) return;

        VertexConsumer out = buffers.getBuffer(HudRenderTypes.overlay(HudRenderTypes.whiteTexture()));
        for (int i = 0; i < 16; i++) {
            float x0 = Mth.lerp(i / 16f, start, end);
            float x1 = Mth.lerp((i + 1) / 16f, start, end);
            int a0 = shineAlpha(x0, center, half, alpha);
            int a1 = shineAlpha(x1, center, half, alpha);
            if ((a0 | a1) == 0) continue;
            out.vertex(m, x0, y, z).uv(0f, 1f).color(255, 255, 255, a0).endVertex();
            out.vertex(m, x1, y, z).uv(1f, 1f).color(255, 255, 255, a1).endVertex();
            out.vertex(m, x1, y + height, z).uv(1f, 0f).color(255, 255, 255, a1).endVertex();
            out.vertex(m, x0, y + height, z).uv(0f, 0f).color(255, 255, 255, a0).endVertex();
        }
    }

    private static int shineAlpha(float x, float center, float half, float alpha) {
        float t = Mth.clamp(1f - Math.abs(x - center) / half, 0f, 1f);
        float glow = (t * t * (3f - 2f * t)) * 0.78f + t * t * t * t * 0.22f;
        return Mth.clamp(Math.round(alpha * glow * 255f), 0, 255);
    }

    public static int elementColor(ElementType type) {
        return BarConfig.toAwt(DamageIndicatorConfig.get().colorFor(type.colorKey())).getRGB() & 0xFFFFFF;
    }
}
