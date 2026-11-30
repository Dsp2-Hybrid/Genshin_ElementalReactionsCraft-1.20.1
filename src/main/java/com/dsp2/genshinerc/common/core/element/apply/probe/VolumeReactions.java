package com.dsp2.genshinerc.common.core.element.apply.probe;

import com.dsp2.genshinerc.common.core.element.FrozenControl;

import com.dsp2.genshinerc.GenshinERC;
import com.dsp2.genshinerc.common.config.ServerConfig;
import com.dsp2.genshinerc.common.core.reaction.WorldReactionProbe;
import com.dsp2.genshinerc.common.core.element.ElementType;
import net.minecraft.world.phys.AABB;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import com.dsp2.genshinerc.mixin.core.reaction.CreeperPoweredAccessor;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraftforge.event.entity.living.LivingEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import yesman.epicfight.world.capabilities.EpicFightCapabilities;
import yesman.epicfight.world.capabilities.entitypatch.LivingEntityPatch;

import java.util.Optional;
import java.util.WeakHashMap;

@Mod.EventBusSubscriber(modid = GenshinERC.MODID)
public final class VolumeReactions {
    private static final WeakHashMap<LivingEntity, SweepState> SWEEPS = new WeakHashMap<>();

    private static final class SweepState {
        Object animation;
        float phase;
        float elapsed;
        long tick = Long.MIN_VALUE;
        WorldReactionProbe.State probe;
    }

    private VolumeReactions() {}

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onTick(LivingEvent.LivingTickEvent event) {
        LivingEntity attacker = event.getEntity();
        if (attacker.level().isClientSide() || !attacker.isAlive()) return;
        if (FrozenControl.locked(attacker)) {
            SWEEPS.remove(attacker);
            return;
        }
        ElementImbue.State imbue = ElementImbue.get(attacker);
        if (imbue == null || !Float.isFinite(imbue.units()) || imbue.units() <= 0f
                || (imbue.element() != ElementType.CRYO && imbue.element() != ElementType.PYRO
                && imbue.element() != ElementType.ELECTRO && imbue.element() != ElementType.HYDRO
                && imbue.element() != ElementType.ANEMO && imbue.element() != ElementType.GEO
                && imbue.element() != ElementType.DENDRO)) {
            SWEEPS.remove(attacker);
            return;
        }
        Optional<?> found = EpicFightCapabilities.getUnparameterizedEntityPatch(attacker, LivingEntityPatch.class);
        if (found == null || found.isEmpty()) return;
        SwingVolumeSampler.SwingSample sample = SwingVolumeSampler.sample((LivingEntityPatch<?>) found.get());
        if (sample.volumes().isEmpty() || !(attacker.level() instanceof ServerLevel level)) {
            SWEEPS.remove(attacker);
            return;
        }
        SweepState state = SWEEPS.computeIfAbsent(attacker, ignored -> new SweepState());
        long now = level.getGameTime();
        if (state.animation != sample.animation() || state.phase != sample.phaseStart()
                || sample.elapsed() < state.elapsed || state.tick < now - 1 || state.tick > now) {
            state.animation = sample.animation();
            state.phase = sample.phaseStart();
            state.probe = new WorldReactionProbe.State(
                    com.dsp2.genshinerc.common.core.combat.epicfight.EfElementalHit.sweepText(
                            attacker, sample.animation(), sample.phaseStart(), sample.elapsed()));
        }

        state.elapsed = sample.elapsed();
        state.tick = now;
        var volumes = sample.volumes();
        AABB bounds = volumes.get(0).bounds();
        for (int i = 1; i < volumes.size(); i++) {
            bounds = bounds.minmax(volumes.get(i).bounds());
        }

        WorldReactionProbe.apply(level, attacker, imbue.element(), imbue.units(), bounds,
                box -> {
                    for (SwingVolume volume : volumes) {
                        if (volume.intersects(box)) return true;
                    }
                    return false;
                }, state.probe);
    }

    @SubscribeEvent
    public static void onEpicFightContact(net.minecraftforge.event.entity.living.LivingAttackEvent event) {
        if (!(event.getEntity() instanceof Creeper creeper) || !(creeper.level() instanceof ServerLevel level)
                || !(event.getSource() instanceof yesman.epicfight.world.damagesource.EpicFightDamageSource source)
                || !(source.getEntity() instanceof LivingEntity attacker) || attacker == creeper
                || source.getDirectEntity() != attacker || FrozenControl.locked(attacker)
                || source.getAnimation() == null
                || !(source.getAnimation().get() instanceof yesman.epicfight.api.animation.types.AttackAnimation)) return;
        ElementImbue.State imbue = ElementImbue.get(attacker);
        if (imbue != null && imbue.element() == ElementType.ELECTRO
                && Float.isFinite(imbue.units()) && imbue.units() > 0f) {
            WorldReactionProbe.chargeCreeper(level, creeper);
        }
    }
}
