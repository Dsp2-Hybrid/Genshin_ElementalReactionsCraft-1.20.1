package com.dsp2.genshinerc.client.render.hud.gui.rpg.anim;

import com.dsp2.genshinerc.client.render.hud.bar.config.BarConfig;
import net.minecraft.util.Mth;

public final class WhiteOverlay {
    private static final float OLD_FADE_MS = 150f;
    private static final float EXTEND_MS = 300f;

    public interface Sink {
        void seg(float lo, float hi, float alpha);
    }

    private boolean active;
    private boolean healing;
    private boolean extending;
    private boolean shrinking;
    private float start;
    private float end;
    private float maxWidth;
    private float base;
    private float alpha = 1f;
    private long animStart;

    private boolean oldActive;
    private float oldStart;
    private float oldEnd;
    private float oldAlpha = 1f;
    private long oldAnimStart;

    public void reset() {
        active = false;
        oldActive = false;
        extending = false;
        shrinking = false;
    }

    public boolean busy() {
        return active || oldActive;
    }

    private void interrupt(long now) {
        if (!active) {
            return;
        }
        oldStart = Math.min(start, end);
        oldEnd = Math.max(start, end);
        oldActive = true;
        oldAlpha = 1f;
        oldAnimStart = now;
        active = false;
    }

    public void trigger(float oldValue, float newValue, long now) {
        interrupt(now);
        maxWidth = Math.abs(newValue - oldValue);
        if (maxWidth <= 0.001f) {
            return;
        }

        healing = newValue > oldValue;
        base = oldValue;
        if (healing) {
            start = base;
            end = base;
        } else {
            start = newValue;
            end = base;
        }

        animStart = now;
        active = true;
        extending = true;
        shrinking = false;
        alpha = 1f;
    }

    public void update(long now, float visual, BarConfig cfg) {
        if (oldActive) {
            long elapsedOld = now - oldAnimStart;
            if (elapsedOld >= OLD_FADE_MS) {
                oldActive = false;
            } else {
                float progressOld = Math.min(1f, elapsedOld / OLD_FADE_MS);
                oldAlpha = 1f - progressOld;
                oldStart = Mth.lerp(progressOld, oldStart, visual);
                oldEnd = Mth.lerp(progressOld, oldEnd, visual);
            }
        }
        if (!active) {
            return;
        }

        long elapsed = now - animStart;
        if (extending) {
            float progress = Math.min(1f, elapsed / EXTEND_MS);
            float eased = BarConfig.interpolate(progress, cfg.whiteEasing);
            if (healing) {
                start = base;
                end = base + maxWidth * eased;
            } else {
                start = base - maxWidth * eased;
                end = base;
            }
            if (progress >= 1f) {
                if (healing) {
                    start = base;
                    end = base + maxWidth;
                } else {
                    start = base - maxWidth;
                    end = base;
                }
                extending = false;
                shrinking = true;
                animStart = now;
            }
            return;
        }

        if (shrinking) {
            float duration = Math.max(300f, maxWidth * 700f);
            float progress = Math.min(1f, elapsed / duration);
            float eased = BarConfig.interpolate(progress, cfg.whiteEasing);
            if (healing) {
                start = base + maxWidth * eased;
                end = base + maxWidth;
            } else {
                start = base - maxWidth;
                end = base - maxWidth * eased;
            }
            alpha = 1f - 0.7f * eased;
            if (progress >= 1f) {
                active = false;
                shrinking = false;
            }
        }
    }

    public void emit(Sink sink) {
        if (oldActive && oldAlpha > 0.01f) {
            float lo = Math.min(oldStart, oldEnd);
            float hi = Math.max(oldStart, oldEnd);
            if (hi - lo > 0.001f) {
                sink.seg(lo, hi, oldAlpha);
            }
        }
        if (active && alpha > 0.01f) {
            float lo = Math.min(start, end);
            float hi = Math.max(start, end);
            if (hi - lo > 0.001f) {
                sink.seg(lo, hi, alpha);
            }
        }
    }
}