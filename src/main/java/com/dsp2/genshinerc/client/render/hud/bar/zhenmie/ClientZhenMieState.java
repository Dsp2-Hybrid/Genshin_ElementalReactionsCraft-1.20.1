package com.dsp2.genshinerc.client.render.hud.bar.zhenmie;

import com.dsp2.genshinerc.client.render.hud.bar.anim.AnimatedBarValue;
import com.dsp2.genshinerc.client.render.hud.bar.config.BarConfig;
import com.dsp2.genshinerc.common.core.combat.zhenmie.ClashResult;
import com.dsp2.genshinerc.common.network.packet.combat.SyncZhenMiePacket;
import net.minecraft.util.Mth;
import org.jetbrains.annotations.Nullable;

public final class ClientZhenMieState {
    final AnimatedBarValue zhen = new AnimatedBarValue();
    final AnimatedBarValue mie = new AnimatedBarValue();
    private final ClashFlash flash = new ClashFlash();
    boolean zhenBuff, mieBuff;
    float breakPower;
    float crushPower;
    float resolve;
    float breakResistance;
    float crushResistance;
    float critForce;
    @Nullable ClashResult clash;
    long clashStartMs;
    long staggerEndMs;
    float clashPoint;

    float zhenTarget, mieTarget;
    boolean decaying;
    private long controlStart;
    private long controlEnd;
    private boolean awaitingLanding;

    public boolean awaitingLanding() { return awaitingLanding; }
    private float downYaw = Float.NaN;
    public float downYaw() { return downYaw; }
    public int controlTicks() {
        var level = net.minecraft.client.Minecraft.getInstance().level;
        return level == null ? 0 : (int) Math.max(0L, controlEnd - level.getGameTime());
    }

    public int paralysisTicks() {
        return clash != null && clash != ClashResult.LONG_STAGGER ? controlTicks() : 0;
    }

    public int hitStaggerTicks() {
        return paralysisTicks() == 0 ? controlTicks() : 0;
    }
    public void apply(SyncZhenMiePacket msg, long nowMs, BarConfig cfg) {
                boolean trail = !msg.decaying();
        zhenTarget = (float) msg.zhen();
        mieTarget = (float) msg.mie();
        decaying = msg.decaying();

        zhen.set(msg.zhen(), nowMs, cfg.subBarWhiteHoldTime, trail);
        mie.set(msg.mie(), nowMs, cfg.subBarWhiteHoldTime, trail);
        zhenBuff = msg.zhenBuff();
        mieBuff = msg.mieBuff();
        breakPower = msg.breakPower();
        crushPower = msg.crushPower();
        resolve = msg.resolve();
        breakResistance = msg.breakResistance();
        crushResistance = msg.crushResistance();
        critForce = msg.critForce();
        awaitingLanding = msg.staggerTicks() < 0;
        if (msg.staggerTicks() <= 0) {
            clash = null;
            controlStart = controlEnd = 0L; downYaw = Float.NaN;
            staggerEndMs = nowMs;
            flash.reset();
            return;
        }

        var level = net.minecraft.client.Minecraft.getInstance().level;
        long now = level == null ? 0L : level.getGameTime();
        long end = msg.paralysisEnd() > 0L ? msg.paralysisEnd() : now + msg.staggerTicks();
        long start = msg.paralysisEnd() > 0L ? Math.min(msg.paralysisStart(), end - 1L) : now;
        if (msg.clash() != null && (clash != msg.clash() || controlEnd != end)) {
            if (clash == null || start != controlStart) {
                clashStartMs = nowMs;
                zhen.flash(nowMs);
                mie.flash(nowMs);
                flash.start(msg.clash(), nowMs);
            }
        }
        if (msg.clash() == null) flash.reset();
        clash = msg.clash();
        clashPoint = msg.clashPoint();
        controlStart = start;
        controlEnd = end; downYaw = Float.isFinite(msg.modelYaw()) ? Mth.wrapDegrees(msg.modelYaw()) : Float.NaN;
        update(nowMs, cfg);
    }

    public float zhen() { return zhen.main(); }
    public float mie()  { return mie.main(); }

    void update(long nowMs, BarConfig cfg) {
        zhen.update(nowMs, cfg.subBarFillSpeed, cfg.subBarWhiteDrainSpeed);
        mie.update(nowMs, cfg.subBarFillSpeed, cfg.subBarWhiteDrainSpeed);
        if (clash != null && controlTicks() <= 0) {
            clash = null;
            controlStart = controlEnd = 0L;
            downYaw = Float.NaN;
            staggerEndMs = nowMs;
            flash.reset();
            return;
        }
        if (!flash.active()) return;
        float phase = controlPhase();
        flash.position(phase, mie.main());
        staggerEndMs = nowMs + Math.round(controlRemaining() * 50f);
    }

    public float controlPhase() {
        if (clash == null) return 1f;
        float duration = Math.max(1L, controlEnd - controlStart);
        return Mth.clamp(1f - controlRemaining() / duration, 0f, 1f);
    }

    public float controlRemaining() {
        if (clash == null) return 0f;
        var mc = net.minecraft.client.Minecraft.getInstance();
        if (mc.level == null) return 0f;
        return Math.max(0f, (float) (controlEnd - mc.level.getGameTime()) - mc.getFrameTime());
    }

    public float stance() {
        if (clash == null) return 0f;
        float elapsed = Math.max(0f, controlEnd - controlStart - controlRemaining());
        float lower = Mth.clamp(elapsed / 6f, 0f, 1f);
        float rise = Mth.clamp(controlRemaining() / 18f, 0f, 1f);
        return (lower * lower * (3f - 2f * lower)) * (rise * rise * (3f - 2f * rise));
    }

    boolean isIdle(long nowMs, BarConfig cfg) {
        return !awaitingLanding && controlTicks() <= 0 && clash == null && !flash.active()
                && !zhen.isIdle(nowMs, cfg.subBarFlashTime) == false
                && mie.isIdle(nowMs, cfg.subBarFlashTime);
    }

    public float zhenTrail() { return zhen.trail(); }
    public float mieTrail()  { return mie.trail(); }
    public float zhenWhite(long nowMs, BarConfig cfg) { return zhen.whiteness(nowMs, cfg.subBarFlashTime); }
    public float mieWhite(long nowMs, BarConfig cfg)  { return mie.whiteness(nowMs, cfg.subBarFlashTime); }
    public boolean zhenBuff() { return zhenBuff; }
    public boolean mieBuff()  { return mieBuff; }

    public float zhenTarget() { return zhenTarget; }
    public float mieTarget()  { return mieTarget; }
    public boolean decaying() { return decaying; }

    public ClashFlash flash() { return flash; }

    @Nullable public ClashResult clash() { return clash; }
    public long clashStartMs() { return clashStartMs; }
    public float clashPoint()  { return clashPoint; }
    public void tick(long nowMs, BarConfig cfg) { update(nowMs, cfg); }
    public boolean idle(long nowMs, BarConfig cfg) { return isIdle(nowMs, cfg); }
}
