package com.dsp2.genshinerc.client.render.vfx.trail.aaap.weapons;

import com.dsp2.genshinerc.client.render.vfx.feature.light.AaapLightRegistry;
import mod.chloeprime.aaaparticles.api.client.effekseer.ParticleEmitter;
import yesman.epicfight.api.animation.Joint;

final class SwingTracker {
    private static final double RELEASE_TICKS = 5.0;

    SwingFxProfile profile;
    Joint joint;
    BladeSegment lastSegment;
    int lastTick = Integer.MIN_VALUE;
    float lastPartial;
    float spawnBudget;
    int spawnedThisFrame;
    long lastSeenFrame;
    ParticleEmitter follow;
    boolean primary;
    boolean lit;
    private double releasedAt = Double.POSITIVE_INFINITY;

    void use(SwingFxProfile profile, Joint joint, boolean primary) {
        if (this.profile != profile || this.joint != joint || this.primary != primary) {
            endSwing();
            this.profile = profile;
            this.joint = joint;
            this.primary = primary;
        }
        releasedAt = Double.POSITIVE_INFINITY;
    }

    void resetParticles() {
        ParticleEmitter previousFollow = follow;
        follow = null;
        if (previousFollow != null && previousFollow.exists()) previousFollow.stop();
        lastSegment = null;
        lastTick = Integer.MIN_VALUE;
        lastPartial = 0f;
        spawnBudget = 0f;
        spawnedThisFrame = 0;
    }

    float release(double time) {
        if (!Double.isFinite(releasedAt)) {
            releasedAt = time;
            resetParticles();
        }
        double remaining = 1.0 - Math.max(0.0, time - releasedAt) / RELEASE_TICKS;
        if (remaining <= 0.0) return 0f;
        return (float) (remaining * remaining * (3.0 - 2.0 * remaining));
    }

    void endSwing() {
        AaapLightRegistry.remove(this);
        resetParticles();
        profile = null;
        joint = null;
        primary = false;
        lit = false;
        releasedAt = Double.POSITIVE_INFINITY;
    }
}
