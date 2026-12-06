package com.dsp2.genshinerc.client.render.hud.bar.shield;

import com.dsp2.genshinerc.client.render.hud.HudDraw;
import com.dsp2.genshinerc.client.render.hud.bar.anim.AnimatedBarValue;
import com.dsp2.genshinerc.client.render.hud.bar.config.BarConfig;
import com.dsp2.genshinerc.client.render.hud.bar.element.ElementHudRenderer;
import com.dsp2.genshinerc.common.core.combat.shield.ShieldKind;
import com.dsp2.genshinerc.common.core.element.ElementType;
import com.dsp2.genshinerc.common.network.packet.combat.SyncShieldPacket;
import net.minecraft.util.Mth;
import org.jetbrains.annotations.Nullable;

import java.util.List;

public final class ClientShieldState {
    private static final long PERMANENT = Long.MAX_VALUE;
    private static final long WARNING_MS = 4000L;
    private static final double START_HZ = 0.80;
    private static final double END_HZ = 3.30;
    private static final long HIT_HOLD_MS = 55L;
    private static final long HIT_FALL_MS = 300L;
    private static final long BREAK_MS = 260L;

    public final AnimatedBarValue bar = new AnimatedBarValue();
    private final ShieldBarMotion motion = new ShieldBarMotion();

    float max;
    ShieldKind kind = ShieldKind.SPECIAL;
    @Nullable ElementType element;
    List<SyncShieldPacket.Entry> entries = List.of();
    private float amount;
    private float shellBreakRatio;
    private long warningEnd = PERMANENT;
    private long lastSync = -1L;
    private int lastTicks = -1;
    private int lastDuration;
    private long flashAt = -1L;
    private long breakAt = -1L;
    private long visualSyncTick;

    public void apply(SyncShieldPacket msg, long now, BarConfig cfg) {
        var level = net.minecraft.client.Minecraft.getInstance().level;
        visualSyncTick = level == null ? 0L : level.getGameTime();
        entries = List.copyOf(msg.shields());
        SyncShieldPacket.Entry top = null;
        for (SyncShieldPacket.Entry entry : entries) {
            if (entry.amount() > 0f && (top == null || entry.amount() > top.amount())) top = entry;
        }

        float previousAmount = amount;
        boolean hadShield = amount > 0f;
        boolean expired = hadShield && warningEnd != PERMANENT && warningEnd - now <= 300L;
        if (top != null) {
            boolean different = !hadShield || kind != top.kind() || element != top.element();
            updateDeadline(top, now, different);
            kind = top.kind();
            element = top.element();
            max = top.max();
            amount = top.amount();
            breakAt = -1L;
            motion.set(amount, now);
        } else {
            if (hadShield && msg.hit()) {
                shellBreakRatio = Mth.clamp(amount / Math.max(max, 0.001f), 0f, 1f);
                breakAt = now;
            }
            amount = 0f;
            warningEnd = PERMANENT;
            lastTicks = -1;
            lastDuration = 0;
            lastSync = -1L;
            if (expired && !msg.hit()) motion.snap(0f, now);
            else motion.set(0f, now);
        }

        bar.set(amount, now, cfg.subBarWhiteHoldTime, true);
        boolean lostAmount = hadShield && !expired && (top == null || amount + 0.001f < previousAmount);
        if (msg.hit() || lostAmount) {
            flashAt = now;
            bar.flash(now);
        }
    }

    private void updateDeadline(SyncShieldPacket.Entry top, long now, boolean different) {
        int ticks = top.ticksLeft();
        int duration = top.durationTicks();
        if (ticks < 0) {
            warningEnd = PERMANENT;
        } else {
            long nextEnd = now + ticks * 50L;
            boolean refreshed = lastTicks >= 0 && (ticks > lastTicks
                    || (ticks == lastTicks && now - lastSync >= 100L && nextEnd - warningEnd > 120L));
            if (different || warningEnd == PERMANENT || refreshed || duration != lastDuration) {
                warningEnd = nextEnd;
            } else {
                long error = nextEnd - warningEnd;
                if (Math.abs(error) >= 100L) {
                    long correction = Math.min(Math.abs(error) - 90L, Math.max(1L, (now - lastSync) / 6L));
                    warningEnd += error < 0L ? -correction : correction;
                }
            }
        }
        lastTicks = ticks;
        lastDuration = duration;
        lastSync = now;
    }

    public double visualElapsed(double gameTick) {
        return Math.max(0.0, gameTick - visualSyncTick);
    }

    public float barWarningAlpha(long now) {
        float byLife = warningAlpha(now);
        if (amount <= 0f || max <= 0f) return byLife;
        float ratio = amount / max;
        float urgency = smooth(Mth.clamp((0.24f - ratio) / 0.24f, 0f, 1f));
        if (urgency <= 0f) return byLife;
        float period = Mth.lerp(urgency, 1080f, 570f);
        float wave = (float) (0.5 + 0.5 * Math.cos(now / period * Math.PI * 2.0));
        return Math.min(byLife, 1f - urgency * 0.66f * (1f - wave));
    }
    public List<SyncShieldPacket.Entry> entries() { return entries; }
    public float largestAmount() { return amount; }
    public float maxAmount() { return amount > 0f ? max : 0f; }
    public ShieldKind kind() { return kind; }
    public float amount() { return amount; }
    public float initial() { return maxAmount(); }

    public int color(BarConfig cfg, float hpMax, int layer) {
        if (kind == ShieldKind.ELEMENTAL && element != null) {
            int base = ElementHudRenderer.elementColor(element);
            if (layer <= 0) return base;
            return HudDraw.lerpRgb(base, 0xFFFFFF, layer == 1 ? cfg.shieldLayer2WhiteMix : cfg.shieldLayer3WhiteMix);
        }
        return switch (layer) {
            case 0 -> 0x969696;
            case 1 -> 0xB4B4B4;
            default -> 0xD2D2D2;
        };
    }

    public ShieldBarMotion.Frame frame(long now, float hpMax, BarConfig cfg) {
        bar.update(now, cfg.subBarFillSpeed, cfg.subBarWhiteDrainSpeed);
        return motion.sample(now, hpMax, 3);
    }

    public boolean barVisible(long now) {
        return amount > 0f || motion.busy(now);
    }

    public boolean discardable(long now) {
        return !barVisible(now) && shellFade(now) <= 0f && hitFlash(now) <= 0f;
    }

    public float warningProgress(long now) {
        if (warningEnd == PERMANENT) return 0f;
        return Mth.clamp((WARNING_MS - (warningEnd - now)) / (float) WARNING_MS, 0f, 1f);
    }

    public float warningAlpha(long now) {
        if (warningEnd == PERMANENT) return 1f;
        long remaining = warningEnd - now;
        if (remaining >= WARNING_MS) return 1f;
        if (remaining <= 0L) return 0f;

        double elapsed = (WARNING_MS - remaining) / 1000.0;
        double progress = (WARNING_MS - remaining) / (double) WARNING_MS;
        double cycles = elapsed * (START_HZ + (END_HZ - START_HZ) * progress * 0.5);
        float wave = (float) (0.5 + 0.5 * Math.cos(cycles * Math.PI * 2.0));
        float envelope = 1f - 0.75f * smooth((float) progress);
        float tail = smooth(Mth.clamp(remaining / 180f, 0f, 1f));
        return envelope * wave * tail;
    }

    public float hitFlash(long now) {
        if (flashAt < 0L) return 0f;
        long elapsed = Math.max(0L, now - flashAt);
        if (elapsed <= HIT_HOLD_MS) return 1f;
        float decay = Mth.clamp((elapsed - HIT_HOLD_MS) / (float) HIT_FALL_MS, 0f, 1f);
        return 1f - smooth(decay);
    }

    public float shellFade(long now) {
        if (amount > 0f) return warningAlpha(now);
        if (breakAt < 0L) return 0f;
        return 1f - smooth(Mth.clamp((now - breakAt) / (float) BREAK_MS, 0f, 1f));
    }

    public float shellStrength() {
        return amount > 0f ? Mth.clamp(amount / Math.max(max, 0.001f), 0f, 1f) : shellBreakRatio;
    }

    private static float smooth(float t) {
        return t * t * (3f - 2f * t);
    }
}
