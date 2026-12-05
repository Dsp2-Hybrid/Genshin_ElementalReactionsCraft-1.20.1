package com.dsp2.genshinerc.client.render.entity.elereaction.overlay.shield;

import com.dsp2.genshinerc.client.render.hud.HudDraw;
import com.dsp2.genshinerc.client.render.hud.bar.ClientCombatBars;
import com.dsp2.genshinerc.client.render.hud.bar.config.BarConfig;
import com.dsp2.genshinerc.client.render.hud.bar.shield.ShieldShellProfile;
import net.minecraft.Util;
import net.minecraft.world.entity.LivingEntity;

public final class EleShieldSurface {
    public record Overlay(float red, float green, float blue, float alpha) {}

    private static final Overlay EMPTY = new Overlay(0f, 0f, 0f, 0f);

    private EleShieldSurface() {}

    public static Overlay sample(LivingEntity entity) {
        var state = ClientCombatBars.shield(entity.getId());
        if (state == null) return EMPTY;
        long now = Util.getMillis();
        float fade = state.shellFade(now);
        if (fade <= 0f) return EMPTY;
        float hit = state.hitFlash(now);
        int rgb = HudDraw.lerpRgb(state.color(BarConfig.get(), entity.getMaxHealth(), 0), 0xFFFFFF, hit * 0.9f);
        float alpha = ShieldShellProfile.of(state).overlayOpacity(
                fade * (0.07f + 0.05f * state.shellStrength() + 0.26f * hit));
        return new Overlay(((rgb >>> 16) & 255) / 255f, ((rgb >>> 8) & 255) / 255f, (rgb & 255) / 255f, alpha);
    }

    public static float shellRadius(LivingEntity entity) {
        float width = entity.getBbWidth();
        float height = entity.getBbHeight();
        float scaled = 1.15f * Math.max(0.45f, Math.max(width * 0.88f, height * 0.48f));
        float corner = (float) Math.sqrt(width * width * 0.5f + height * height * 0.52f * 0.52f);
        return Math.max(scaled, corner + 0.10f);
    }

    public static float shellAlpha(LivingEntity entity) {
        return sample(entity).alpha();
    }

    public static int shellColor(LivingEntity entity) {
        Overlay value = sample(entity);
        return Math.round(value.red() * 255f) << 16 | Math.round(value.green() * 255f) << 8
                | Math.round(value.blue() * 255f);
    }
}
