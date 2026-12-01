package com.dsp2.genshinerc.client.render.vfx.manager.handler;

import com.dsp2.genshinerc.client.render.vfx.feature.light.AaapEmitterLights;
import com.dsp2.genshinerc.client.render.vfx.trail.aaap.weapons.BladeSampler;
import com.dsp2.genshinerc.client.render.vfx.trail.aaap.weapons.BladeSegment;
import com.dsp2.genshinerc.client.render.vfx.trail.aaap.weapons.SwingFxProfile;
import com.dsp2.genshinerc.client.render.vfx.trail.aaap.weapons.SwingFxProfiles;
import mod.chloeprime.aaaparticles.api.common.AAALevel;
import mod.chloeprime.aaaparticles.api.common.ParticleEmitterInfo;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import yesman.epicfight.api.animation.Joint;
import yesman.epicfight.world.capabilities.entitypatch.LivingEntityPatch;

import java.util.Map;
import java.util.WeakHashMap;

public final class WeaponSwingFxHandler {
    private static final Map<LivingEntity, LastSample> LAST = new WeakHashMap<>();

    private record LastSample(BladeSegment blade, int tick) {}

    private WeaponSwingFxHandler() {}

    public static void tick(LivingEntityPatch<?> patch, ItemStack stack) {
        Object original = patch.getOriginal();
        if (!(original instanceof LivingEntity entity) || !entity.level().isClientSide()) return;

        if (!entity.isAlive() || !patch.getEntityState().attacking() || patch.getArmature() == null) {
            LAST.remove(entity);
            return;
        }

        SwingFxProfile profile = SwingFxProfiles.resolve(patch, stack);
        Joint joint = patch.getArmature().searchJointByName("Tool_R");
        if (profile == null || joint == null) {
            LAST.remove(entity);
            return;
        }

        BladeSegment current = BladeSampler.sample(patch, joint, profile.baseOffset(), profile.tipOffset(),
                Minecraft.getInstance().getPartialTick());
        if (current == null) {
            LAST.remove(entity);
            return;
        }

        LastSample previous = LAST.put(entity, new LastSample(current, entity.tickCount));
        if (previous == null || entity.tickCount - previous.tick() > 1) return;

        BladeSegment last = previous.blade();
        if (current.tip().subtract(last.tip()).lengthSqr() < (double) profile.minTipStep() * profile.minTipStep()) return;

        if (profile.sweptEffect() != null) {
            AaapEmitterLights.markSwingEffect(profile.sweptEffect());
            Vec3 midpoint = last.tip().add(current.tip()).scale(0.5);
            ParticleEmitterInfo info = ParticleEmitterInfo.create(entity.level(), profile.sweptEffect())
                    .position(midpoint.x, midpoint.y, midpoint.z);
            AAALevel.addParticle(entity.level(), true, info);
        }

        if (profile.followEffect() != null) {
            AaapEmitterLights.markSwingEffect(profile.followEffect());
            Vec3 anchor = current.at(profile.followAnchor());
            ParticleEmitterInfo info = ParticleEmitterInfo.create(entity.level(), profile.followEffect())
                    .position(anchor.x, anchor.y, anchor.z);
            AAALevel.addParticle(entity.level(), true, info);
        }
    }

    public static void clear() {
        LAST.clear();
    }
}
