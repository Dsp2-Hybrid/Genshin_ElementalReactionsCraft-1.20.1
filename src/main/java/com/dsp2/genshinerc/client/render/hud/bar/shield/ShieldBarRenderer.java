package com.dsp2.genshinerc.client.render.hud.bar.shield;

import com.dsp2.genshinerc.client.render.hud.HudDraw;
import com.dsp2.genshinerc.client.render.hud.bar.ClientCombatBars;
import com.dsp2.genshinerc.client.render.hud.bar.config.BarConfig;
import com.dsp2.genshinerc.client.render.hud.bar.layout.BarAnchor;
import com.dsp2.genshinerc.client.render.hud.bar.layout.BarTextureInfo;
import com.dsp2.genshinerc.client.render.hud.bar.layout.BarTextures;
import com.dsp2.genshinerc.client.render.hud.bar.layout.SlicedBar;
import com.dsp2.genshinerc.common.core.combat.shield.ShieldKind;
import net.minecraft.Util;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.entity.LivingEntity;
import org.joml.Matrix4f;

public final class ShieldBarRenderer {
    private ShieldBarRenderer() {}

    public static void render(LivingEntity entity, Matrix4f matrix, MultiBufferSource buffers,
                              BarConfig cfg, BarAnchor anchor, float alpha) {
        ClientShieldState state = ClientCombatBars.shield(entity.getId());
        if (state == null) return;

        long now = Util.getMillis();
        float hp = entity.getMaxHealth();
        if (hp <= 0f || !state.barVisible(now)) return;
        ShieldBarMotion.Frame frame = state.frame(now, hp, cfg);
        float opacity = alpha * state.warningAlpha(now);
        if (opacity <= 0.004f) return;

        float width = anchor.width();
        float x = anchor.centerX() - width / 2f;
        float y = anchor.top() + anchor.height() * cfg.subBarGap / 100f;
        float height = anchor.height() * cfg.shieldBarHeight / 100f;
        BarTextureInfo fill = BarTextureInfo.get(BarTextures.FILL);
        float[] quad = fill.quadForVisible(x, y, x + width, y + height);
        int[] colors = {state.color(cfg, hp, 0), state.color(cfg, hp, 1), state.color(cfg, hp, 2)};
        int background = state.kind() == ShieldKind.ELEMENTAL ? HudDraw.scaleRgb(colors[0], 0.3f) : 0x404040;

        frame.paint(background, colors, state.hitFlash(now) * 0.65f,
                (lo, hi, rgb) -> SlicedBar.draw(matrix, buffers, BarTextures.FILL, fill, quad,
                        x + width * lo, x + width * hi, anchor.z(), rgb, opacity));
    }
}
