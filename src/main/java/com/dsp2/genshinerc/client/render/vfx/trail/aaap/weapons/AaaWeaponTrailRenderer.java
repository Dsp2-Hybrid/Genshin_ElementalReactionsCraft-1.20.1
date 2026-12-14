package com.dsp2.genshinerc.client.render.vfx.trail.aaap.weapons;

import com.dsp2.genshinerc.client.render.vfx.manager.layer.GercVfxLayers;

import com.dsp2.genshinerc.client.render.vfx.feature.light.AaapEmitterLights;
import com.dsp2.genshinerc.client.render.vfx.feature.light.AaapLightExtraBoost;
import com.dsp2.genshinerc.client.render.vfx.feature.light.AaapLightRegistry;
import com.dsp2.genshinerc.client.render.vfx.feature.light.AaapTransientLights;
import com.mojang.logging.LogUtils;
import mod.chloeprime.aaaparticles.api.client.EffectDefinition;
import mod.chloeprime.aaaparticles.api.client.EffectRegistry;
import mod.chloeprime.aaaparticles.api.client.effekseer.ParticleEmitter;
import mod.chloeprime.aaaparticles.client.installer.NativePlatform;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.slf4j.Logger;
import yesman.epicfight.api.animation.Joint;
import yesman.epicfight.world.capabilities.EpicFightCapabilities;
import yesman.epicfight.world.capabilities.entitypatch.LivingEntityPatch;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;

@Mod.EventBusSubscriber(modid = "genshinerc", bus = Mod.EventBusSubscriber.Bus.FORGE, value = Dist.CLIENT)
public final class AaaWeaponTrailRenderer {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final double MAX_DISTANCE_SQUARED = 64.0 * 64.0;
    private static final float LIGHT_ANCHOR = 0.5f;
    private static final Map<LivingEntity, SwingTracker> TRACKERS = new HashMap<>();
    private static final Map<LivingEntity, Alternate> ALTERNATE = new WeakHashMap<>();
    private static final Set<ResourceLocation> LOADING = new HashSet<>();
    private static final Set<ResourceLocation> WARNED = new HashSet<>();

    private static ClientLevel world;
    private static long frame;

    private record Alternate(SwingFxProfile profile, Joint joint) {}

    private AaaWeaponTrailRenderer() {}

    @SubscribeEvent
    public static void onRenderLevel(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES) return;

        if (!GercVfxLayers.aaaEnabled()) {
            if (!TRACKERS.isEmpty() || !ALTERNATE.isEmpty()) {
                TRACKERS.values().forEach(SwingTracker::endSwing);
                TRACKERS.clear();
                ALTERNATE.clear();
            }

            GercVfxLayers.recordAaaSuppressed();
            return;
        }

        Minecraft minecraft = Minecraft.getInstance();
        ClientLevel level = minecraft.level;
        useLevel(level);
        if (level == null || minecraft.isPaused() || NativePlatform.isRunningOnUnsupportedPlatform()) return;

        Vec3 eye = event.getCamera().getPosition();
        float partial = Mth.clamp(event.getPartialTick(), 0f, 1f);
        double time = level.getGameTime() + (double) partial;
        frame++;

        for (Entity entity : level.entitiesForRendering()) {
            if (!(entity instanceof LivingEntity actor) || !canRender(actor, level, eye)) continue;
            if (actor == minecraft.player && minecraft.options.getCameraType().isFirstPerson()) continue;

            LivingEntityPatch<?> patch = EpicFightCapabilities.getEntityPatch(actor, LivingEntityPatch.class);
            if (patch == null || patch.getArmature() == null || !patch.getEntityState().attacking()) continue;

            InteractionHand hand = patch.getAttackingHand();
            if (hand == null) hand = InteractionHand.MAIN_HAND;
            Joint joint = patch.getParentJointOfHand(hand);
            SwingFxProfile profile = SwingFxProfiles.resolve(patch, patch.getValidItemInHand(hand));
            if (profile == null || joint == null || joint == patch.getArmature().rootJoint) continue;

            SwingTracker tracker = TRACKERS.computeIfAbsent(actor, unused -> new SwingTracker());
            tracker.use(profile, joint, true);
            tracker.lastSeenFrame = frame;
            update(level, actor, patch, tracker, partial);
        }

        for (var iterator = ALTERNATE.entrySet().iterator(); iterator.hasNext();) {
            var entry = iterator.next();
            LivingEntity actor = entry.getKey();
            if (actor == null || !canRender(actor, level, eye)) {
                iterator.remove();
                continue;
            }

            LivingEntityPatch<?> patch = EpicFightCapabilities.getEntityPatch(actor, LivingEntityPatch.class);
            if (patch == null || patch.getArmature() == null || !patch.getEntityState().attacking()) {
                iterator.remove();
                continue;
            }

            SwingTracker tracker = TRACKERS.get(actor);
            if (tracker != null && tracker.lastSeenFrame == frame && tracker.lit) continue;

            Alternate alternate = entry.getValue();
            BladeSegment blade = sample(patch, alternate.profile(), alternate.joint(), partial);
            if (blade == null) continue;
            tracker = TRACKERS.computeIfAbsent(actor, unused -> new SwingTracker());
            tracker.use(alternate.profile(), alternate.joint(), false);
            tracker.lastSeenFrame = frame;
            publish(tracker, blade, 1f);
        }

        for (var iterator = TRACKERS.entrySet().iterator(); iterator.hasNext();) {
            var entry = iterator.next();
            LivingEntity actor = entry.getKey();
            SwingTracker tracker = entry.getValue();
            if (tracker.lastSeenFrame == frame) continue;

            if (tracker.lit && canRender(actor, level, eye)) {
                LivingEntityPatch<?> patch = EpicFightCapabilities.getEntityPatch(actor, LivingEntityPatch.class);
                if (patch != null && !patch.getEntityState().attacking()) {
                    float weight = tracker.release(time);
                    if (weight > 0f) {
                        BladeSegment blade = sample(patch, tracker.profile, tracker.joint, partial);
                        if (blade != null && publish(tracker, blade, weight)) continue;
                    }
                }
            }

            tracker.endSwing();
            iterator.remove();
        }
    }

    private static boolean canRender(LivingEntity actor, ClientLevel level, Vec3 eye) {
        return actor.level() == level && actor.isAlive() && !actor.isRemoved()
                && !actor.isInvisible() && actor.distanceToSqr(eye) <= MAX_DISTANCE_SQUARED;
    }

    private static BladeSegment sample(LivingEntityPatch<?> patch, SwingFxProfile profile, Joint joint, float partial) {
        if (profile == null || joint == null || patch.getArmature() == null
                || joint == patch.getArmature().rootJoint) return null;
        return BladeSampler.sample(patch, joint, profile.baseOffset(), profile.tipOffset(), partial);
    }

    private static void update(ClientLevel level, LivingEntity actor, LivingEntityPatch<?> patch,
                               SwingTracker tracker, float partial) {
        SwingFxProfile profile = tracker.profile;
        Joint joint = tracker.joint;
        BladeSegment current = sample(patch, profile, joint, partial);
        if (current == null) {
            tracker.resetParticles();
            tracker.lit = false;
            AaapLightRegistry.remove(tracker);
            return;
        }

        publish(tracker, current, 1f);
        updateFollow(level, actor, patch, tracker, current);
        tracker.spawnedThisFrame = 0;

        int tick = actor.tickCount;
        boolean continuous = tracker.lastSegment != null
                && (tick == tracker.lastTick && partial >= tracker.lastPartial || tick == tracker.lastTick + 1);

        if (!continuous) {
            tracker.spawnBudget = 0f;
        } else if (tick != tracker.lastTick || partial - tracker.lastPartial >= 0.0001f) {
            EffectDefinition swept = ready(profile.sweptEffect());
            if (swept != null) {
                float start = tick == tracker.lastTick ? tracker.lastPartial : 0f;
                int count = Mth.clamp(profile.subSamples(), 1, 16);
                BladeSegment previous = tracker.lastSegment;
                for (int i = 1; i <= count; i++) {
                    float sampleTime = Mth.lerp(i / (float) count, start, partial);
                    BladeSegment segment = i == count ? current : sample(patch, profile, joint, sampleTime);
                    if (segment == null) continue;
                    spawnInSweep(level, tracker, swept, previous, segment);
                    previous = segment;
                }
            }
        }

        tracker.lastSegment = current;
        tracker.lastTick = tick;
        tracker.lastPartial = partial;
    }

    private static boolean publish(SwingTracker tracker, BladeSegment blade, float life) {
        SwingFxProfile profile = tracker.profile;
        boolean follow = profile.followEffect() != null
                && Float.isFinite(profile.followScale()) && profile.followScale() > 0f;
        ResourceLocation id = follow ? profile.followEffect() : profile.sweptEffect();
        float scale = follow ? profile.followScale() : profile.sweptScale();
        Vec3 position = blade.at(LIGHT_ANCHOR);
        if (id == null || !finite(position) || !Float.isFinite(scale) || scale <= 0f || life <= 0f) {
            tracker.lit = false;
            AaapLightRegistry.remove(tracker);
            return false;
        }

        var light = AaapLightExtraBoost.weaponTrail(id, position.x, position.y, position.z, life, scale);
        if (!Float.isFinite(light.radius()) || !Float.isFinite(light.intensity())
                || light.radius() <= 0.05f || light.intensity() <= 0.0001f) {
            tracker.lit = false;
            AaapLightRegistry.remove(tracker);
            return false;
        }

        AaapLightRegistry.put(tracker, light);
        tracker.lit = true;
        return true;
    }

    private static boolean finite(Vec3 position) {
        return position != null && Double.isFinite(position.x)
                && Double.isFinite(position.y) && Double.isFinite(position.z);
    }

    private static void spawnInSweep(ClientLevel level, SwingTracker tracker, EffectDefinition effect,
                                     BladeSegment previous, BladeSegment current) {
        SwingFxProfile profile = tracker.profile;
        Vec3 direction = current.tip().subtract(previous.tip());
        double minStep = Math.max(0.0001, profile.minTipStep());
        if (direction.lengthSqr() < minStep * minStep) return;

        tracker.spawnBudget += (float) (SweptArea.area(previous, current) * profile.sweptDensity());
        int wanted = (int) tracker.spawnBudget;
        tracker.spawnBudget -= wanted;
        int count = Math.min(wanted, profile.maxSweptPerFrame() - tracker.spawnedThisFrame);
        if (count <= 0) return;

        ResourceLocation id = profile.sweptEffect();
        float size = profile.sweptScale();
        RandomSource random = level.random;
        float[] rotation = AaaRotation.fromForward(direction);

        for (int i = 0; i < count; i++) {
            Vec3 point = i == 0 ? current.at(LIGHT_ANCHOR)
                    : SweptArea.point(previous, current, Math.sqrt(random.nextDouble()), random.nextDouble());
            ParticleEmitter emitter = play(effect, id, point, size);
            if (emitter == null) continue;
            emitter.setRotation(rotation[0], rotation[1], random.nextFloat() * Mth.TWO_PI);
            tracker.spawnedThisFrame++;
        }
    }

    private static void updateFollow(ClientLevel level, LivingEntity actor, LivingEntityPatch<?> patch,
                                     SwingTracker tracker, BladeSegment blade) {
        ResourceLocation id = tracker.profile.followEffect();
        if (id == null) return;

        ParticleEmitter emitter = tracker.follow;
        if (emitter != null && emitter.exists()) {
            setFollowPose(emitter, tracker.profile, blade);
            return;
        }

        tracker.follow = null;
        EffectDefinition effect = ready(id);
        if (effect == null) return;

        SwingFxProfile profile = tracker.profile;
        Joint joint = tracker.joint;
        emitter = play(effect, id, blade.at(profile.followAnchor()), profile.followScale());
        if (emitter == null) return;

        tracker.follow = emitter;
        setFollowPose(emitter, profile, blade);
        emitter.addPreDrawCallback((particle, partial) -> {
            if (!particle.exists()) return;
            if (tracker.follow != particle || Minecraft.getInstance().level != level || !actor.isAlive()
                    || actor.isInvisible() || !patch.getEntityState().attacking()) {
                particle.stop();
                return;
            }

            BladeSegment current = sample(patch, profile, joint, partial);
            if (current != null) setFollowPose(particle, profile, current);
        });
    }

    private static void setFollowPose(ParticleEmitter emitter, SwingFxProfile profile, BladeSegment blade) {
        Vec3 anchor = blade.at(profile.followAnchor());
        float[] rotation = AaaRotation.fromForward(blade.direction());
        emitter.setPosition((float) anchor.x, (float) anchor.y, (float) anchor.z);
        emitter.setRotation(rotation[0], rotation[1], 0f);
    }

    public static void playAlternate(LivingEntity actor, SwingFxProfile profile, Joint joint, ResourceLocation id,
                                     Vec3 point, boolean followsBlade) {
        if (!GercVfxLayers.aaaEnabled()) {
            GercVfxLayers.recordAlternateSuppressed();
            return;
        }

        ClientLevel level = Minecraft.getInstance().level;
        if (level == null || actor.level() != level || !actor.isAlive() || actor.isInvisible()
                || profile == null || joint == null || id == null
                || NativePlatform.isRunningOnUnsupportedPlatform()) return;

        useLevel(level);
        ALTERNATE.put(actor, new Alternate(profile, joint));
        EffectDefinition effect = ready(id);
        if (effect != null) play(effect, id, point, 1f);
    }

    private static ParticleEmitter play(EffectDefinition effect, ResourceLocation id, Vec3 point, float size) {
        if (!finite(point) || !Float.isFinite(size) || size <= 0f) return null;

        ParticleEmitter emitter = effect.play();
        if (emitter == null || emitter == ParticleEmitter.dummy(emitter.type)) return null;

        AaapEmitterLights.bindSwing(emitter, effect, id);
        emitter.setPosition((float) point.x, (float) point.y, (float) point.z);
        emitter.setScale(size, size, size);
        return emitter;
    }

    private static EffectDefinition ready(ResourceLocation id) {
        if (id == null) return null;

        var holder = EffectRegistry.get(id);
        if (holder != null) {
            EffectDefinition loaded = holder.lazyGet().orElse(null);
            if (loaded != null) return loaded;
        }

        if (!WARNED.contains(id) && LOADING.add(id)) {
            EffectRegistry.load(id).whenCompleteAsync((loaded, error) -> {
                LOADING.remove(id);
                if (error != null && WARNED.add(id)) LOGGER.warn("Could not load AAA swing effect {}", id, error);
            }, Minecraft.getInstance());
        }
        return null;
    }

    private static void useLevel(ClientLevel level) {
        if (world == level) return;

        TRACKERS.values().forEach(SwingTracker::endSwing);
        TRACKERS.clear();
        ALTERNATE.clear();
        world = level;
    }

    @SubscribeEvent
    public static void onLevelUnload(LevelEvent.Unload event) {
        if (!event.getLevel().isClientSide()) return;

        useLevel(null);
        AaapEmitterLights.clear();
        AaapTransientLights.clear();
    }
}
