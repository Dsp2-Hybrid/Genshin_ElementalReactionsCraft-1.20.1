package com.dsp2.genshinerc.client.render.vfx.trail.aaap.weapons;

import com.dsp2.genshinerc.client.render.vfx.manager.layer.GercVfxLayers;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import yesman.epicfight.api.animation.Joint;
import yesman.epicfight.world.capabilities.entitypatch.LivingEntityPatch;

import java.util.Map;
import java.util.WeakHashMap;

@Mod.EventBusSubscriber(
        modid = "genshinerc",
        value = Dist.CLIENT,
        bus = Mod.EventBusSubscriber.Bus.FORGE
)
public final class AaaWeaponTrailTickBridge {

    private static final Map<LivingEntity, LastSample> LAST =
            new WeakHashMap<>();

    private record LastSample(
            BladeSegment blade,
            int tick,
            SwingFxProfile profile,
            Joint joint
    ) {
    }

    private AaaWeaponTrailTickBridge() {
    }

    public static void tick(
            LivingEntityPatch<?> patch,
            ItemStack stack
    ) {
        if (!GercVfxLayers.aaaEnabled()) {
            LAST.clear();
            return;
        }

        if (patch == null || stack == null) {
            return;
        }

        Object original = patch.getOriginal();

        if (!(original instanceof LivingEntity entity)
                || !entity.level().isClientSide()) {
            return;
        }

        if (!entity.isAlive()
                || entity.isRemoved()
                || !patch.getEntityState().attacking()
                || patch.getArmature() == null) {
            LAST.remove(entity);
            return;
        }

        SwingFxProfile profile =
                SwingFxProfiles.resolve(patch, stack);

        Joint joint =
                patch.getArmature().searchJointByName("Tool_R");

        if (profile == null || joint == null) {
            LAST.remove(entity);
            return;
        }

        BladeSegment current = BladeSampler.sample(
                patch,
                joint,
                profile.baseOffset(),
                profile.tipOffset(),
                Minecraft.getInstance().getFrameTime()
        );

        if (current == null) {
            LAST.remove(entity);
            return;
        }

        LastSample previous = LAST.put(
                entity,
                new LastSample(
                        current,
                        entity.tickCount,
                        profile,
                        joint
                )
        );

        if (previous == null
                || previous.profile() != profile
                || previous.joint() != joint
                || entity.tickCount - previous.tick() != 1) {
            return;
        }

        BladeSegment last = previous.blade();

        double minStep = Math.max(
                0.0001D,
                profile.minTipStep()
        );

        if (current.tip().distanceToSqr(last.tip())
                < minStep * minStep) {
            return;
        }

        if (profile.sweptEffect() != null) {
            Vec3 position = last.tip().lerp(
                    current.tip(),
                    0.5D
            );

            AaaWeaponTrailRenderer.playAlternate(
                    entity,
                    profile,
                    joint,
                    profile.sweptEffect(),
                    position,
                    false
            );
        }

        if (profile.followEffect() != null) {
            Vec3 position = current.at(
                    profile.followAnchor()
            );

            AaaWeaponTrailRenderer.playAlternate(
                    entity,
                    profile,
                    joint,
                    profile.followEffect(),
                    position,
                    true
            );
        }
    }

    public static void clear() {
        LAST.clear();
    }

    @SubscribeEvent
    public static void onLevelUnload(
            LevelEvent.Unload event
    ) {
        if (event.getLevel().isClientSide()) {
            clear();
        }
    }
}
