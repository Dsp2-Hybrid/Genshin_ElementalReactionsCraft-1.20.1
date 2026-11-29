package com.dsp2.genshinerc.client.render.hud.gui.rpg.layer;

import com.dsp2.genshinerc.client.render.hud.bar.ClientCombatBars;
import com.dsp2.genshinerc.client.render.hud.bar.shield.AdaptiveColor;
import com.dsp2.genshinerc.client.render.hud.bar.shield.ShieldBarMotion;
import com.dsp2.genshinerc.client.render.hud.bar.shield.ShieldNumberFormatter;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.util.Mth;

public final class ShieldOverlay {
    private final ShieldBarMotion motion = new ShieldBarMotion();
    private float target;
    private float maxCapacity;

    public void updateValue(float newTarget, long now) {
        target = Math.max(0f, newTarget);
        motion.set(target, Util.getMillis());
    }

    public void setMaxCapacity(float maxCapacity) {
        this.maxCapacity = maxCapacity;
    }

    public void render(GuiGraphics g, int x, int y, int width, int height, int fill, float alpha) {
        Minecraft mc = Minecraft.getInstance();
        long now = Util.getMillis();
        var state = mc.player == null ? null : ClientCombatBars.shield(mc.player.getId());
        float opacity = alpha * (state == null ? 1f : state.barWarningAlpha(now));
        int transparent = Mth.clamp(Math.round(opacity * 255f), 0, 255) << 24;
        if (transparent == 0 || maxCapacity <= 0f) return;

        var frame = motion.sample(now, maxCapacity, 1);
        frame.paint(0x404040, new int[]{fill & 0xFFFFFF}, state == null ? 0f : state.hitFlash(now) * 0.65f,
                (lo, hi, color) -> {
                    int left = x + Math.round(width * lo);
                    int right = x + Math.round(width * hi);
                    if (right > left) g.fill(left, y, right, y + height, transparent | color);
                });

        int textColor = AdaptiveColor.contrastAgainst(frame.solid() >= 0.5f ? fill : 0x404040) & 0xFFFFFF;
        String text = ShieldNumberFormatter.format(target);
        var font = mc.font;
        if ((transparent >>> 24) >= 5) {
            g.drawString(font, text, x + (width - font.width(text)) / 2, y + (height - font.lineHeight) / 2,
                    transparent | textColor, false);
        }
    }
}
