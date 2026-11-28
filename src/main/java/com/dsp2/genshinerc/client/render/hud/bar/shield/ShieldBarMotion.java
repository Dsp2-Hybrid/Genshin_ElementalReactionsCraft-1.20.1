package com.dsp2.genshinerc.client.render.hud.bar.shield;

import com.dsp2.genshinerc.client.render.hud.HudDraw;
import net.minecraft.util.Mth;

import java.util.Arrays;

public final class ShieldBarMotion {
    private static final float EPS = 0.0001f;
    private static final long LEAD_MS = 225L;
    private static final long DELAY_MS = 145L;
    private static final long FOLLOW_MS = 550L;

    public interface Sink {
        void draw(float left, float right, int color);
    }

    private float target;
    private float fromLead;
    private float fromFollow;
    private long start;
    private long followStart;
    private int direction;

    public void snap(float value, long now) {
        target = fromLead = fromFollow = Math.max(0f, value);
        direction = 0;
        start = followStart = now;
    }

    public void set(float value, long now) {
        value = Math.max(0f, value);
        if (Math.abs(value - target) < EPS) return;
        boolean moving = busy(now);
        float lead = moving ? rawLead(now) : target;
        float follow = moving ? rawFollow(now) : target;
        float solid = direction < 0 ? lead : follow;
        int next = value > solid ? 1 : -1;
        boolean continuing = moving && direction == next;
        if (Math.abs(value - solid) < EPS && !continuing) {
            snap(value, now);
            return;
        }
        long oldFollowStart = followStart;
        fromLead = continuing ? Mth.clamp(lead, Math.min(solid, value), Math.max(solid, value)) : solid;
        fromFollow = continuing ? Mth.clamp(follow, Math.min(solid, value), Math.max(solid, value)) : solid;
        direction = next;
        target = value;
        start = now;
        followStart = continuing ? Math.max(now, oldFollowStart) : now + DELAY_MS;
    }

    public boolean busy(long now) {
        return direction != 0 && now < followStart + FOLLOW_MS;
    }

    private float leadProgress(long now) {
        float t = Mth.clamp((now - start) / (float) LEAD_MS, 0f, 1f);
        float left = 1f - t;
        return 1f - left * left * left;
    }

    private float followProgress(long now) {
        float t = Mth.clamp((now - followStart) / (float) FOLLOW_MS, 0f, 1f);
        return t * t * (3f - 2f * t);
    }

    private float rawLead(long now) {
        return Mth.lerp(leadProgress(now), fromLead, target);
    }

    private float rawFollow(long now) {
        return Mth.lerp(followProgress(now), fromFollow, target);
    }

    public Frame sample(long now, float layerCapacity, int layers) {
        float capacity = Math.max(EPS, layerCapacity);
        float end = Mth.clamp(target / capacity, 0f, layers);
        if (!busy(now)) return new Frame(end, end, end, 0f);
        float lead = Mth.lerp(leadProgress(now), Mth.clamp(fromLead / capacity, 0f, layers), end);
        float follow = Mth.lerp(followProgress(now), Mth.clamp(fromFollow / capacity, 0f, layers), end);
        float solid = direction < 0 ? lead : follow;
        return new Frame(solid, Math.min(lead, follow), Math.max(lead, follow),
                0.98f - 0.24f * followProgress(now));
    }

    public record Frame(float solid, float whiteLeft, float whiteRight, float whiteness) {
        public void paint(int background, int[] colors, float hit, Sink sink) {
            float[] cuts = new float[2 + colors.length * 3];
            cuts[0] = 0f;
            cuts[1] = 1f;
            int next = 2;
            for (int layer = 0; layer < colors.length; layer++) {
                cuts[next++] = inLayer(solid, layer);
                cuts[next++] = inLayer(whiteLeft, layer);
                cuts[next++] = inLayer(whiteRight, layer);
            }
            Arrays.sort(cuts);
            float left = 0f;
            for (float right : cuts) {
                if (right - left <= EPS) continue;
                float mid = (left + right) * 0.5f;
                int color = background;
                for (int layer = 0; layer < colors.length; layer++) {
                    float point = layer + mid;
                    if (point < solid) color = HudDraw.lerpRgb(colors[layer], 0xFFFFFF, hit);
                    if (point > whiteLeft && point < whiteRight) {
                        color = HudDraw.lerpRgb(color, 0xFFFFFF, whiteness);
                    }
                }
                sink.draw(left, right, color);
                left = right;
            }
        }

        private static float inLayer(float amount, int layer) {
            return Mth.clamp(amount - layer, 0f, 1f);
        }
    }
}
