package com.dsp2.genshinerc.client.render.vfx.trail.aaap.weapons;

import com.dsp2.genshinerc.client.render.vfx.feature.light.AaapLightRegistry;
import mod.chloeprime.aaaparticles.api.client.effekseer.ParticleEmitter;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import yesman.epicfight.api.animation.Joint;

final class SwingTracker {
    record Shot(ParticleEmitter emitter, ResourceLocation id, Vec3 position, float size,
                long frame, double createdAt, boolean followsBlade) {}

    SwingFxProfile profile;
    Joint joint;
    BladeSegment lastSegment;
    int lastTick = Integer.MIN_VALUE;
    float lastPartial;
    float spawnBudget;
    int spawnedThisFrame;
    long lastSeenFrame;
    ParticleEmitter follow;
    Shot shot;

    void use(SwingFxProfile profile, Joint joint) {
        if (this.profile == profile && this.joint == joint) return;
        endSwing();
        this.profile = profile;
        this.joint = joint;
    }

    void endSwing() {
        AaapLightRegistry.remove(this);

        ParticleEmitter previousFollow = follow;
        follow = null;
        if (previousFollow != null && previousFollow.exists()) previousFollow.stop();

        profile = null;
        joint = null;
        lastSegment = null;
        lastTick = Integer.MIN_VALUE;
        lastPartial = 0f;
        spawnBudget = 0f;
        spawnedThisFrame = 0;
        shot = null;
    }
}
