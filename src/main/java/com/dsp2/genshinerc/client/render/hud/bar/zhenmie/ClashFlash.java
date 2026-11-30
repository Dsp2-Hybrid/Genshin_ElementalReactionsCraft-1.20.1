package com.dsp2.genshinerc.client.render.hud.bar.zhenmie;

import com.dsp2.genshinerc.client.render.hud.bar.config.BarConfig;
import com.dsp2.genshinerc.common.core.combat.zhenmie.ClashResult;
import net.minecraft.util.Mth;
import org.jetbrains.annotations.Nullable;

public final class ClashFlash {
    @Nullable private ClashResult type;
    private float retreat;
    private float target;

    public void reset() {
        type = null;
        retreat = 0f;
        target = 0f;
    }

    public void start(ClashResult type, long ignored) {
        this.type = type;
        retreat = 0f;
    }

    public boolean active() {
        return type != null;
    }

    public float left() {
        return retreat * (1f - target);
    }

    public float fill(float mie) {
        return active() ? 1f - left() : mie;
    }

    public void position(float phase, float mie) {
        target = Mth.clamp(mie, 0f, 1f);
        float t = Mth.clamp((phase - 0.18f) / 0.82f, 0f, 1f);
        retreat = t * t * (3f - 2f * t);
    }

    public float pulse(long now, BarConfig config) {
        float hz = Mth.clamp(config.zhenMieClashHueHz, 0.3f, 6f);
        float wave = (float) (0.5 + 0.5 * Math.cos((now % 100000L) * hz * Math.PI / 500.0));
        return 0.42f + wave * 0.58f;
    }

    public int color(long now, int zhen, int mie, BarConfig config) {
        if (type == null) return 0xFFFFFF;
        return switch (type) {
            case CRUSH -> {
                double period = 1000.0 / Mth.clamp(config.zhenMieClashHueHz, 0.3f, 6f);
                yield Mth.hsvToRgb((float) ((now % period) / period), 0.82f, 1f);
            }
            case KNOCKDOWN -> (now / 105L & 1L) == 0L ? zhen : mie;
            default -> 0xFFFFFF;
        };
    }
}
