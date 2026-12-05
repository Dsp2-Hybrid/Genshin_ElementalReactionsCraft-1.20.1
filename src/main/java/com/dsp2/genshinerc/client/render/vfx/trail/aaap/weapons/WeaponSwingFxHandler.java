package com.dsp2.genshinerc.client.render.vfx.trail.aaap.weapons;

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
public final class WeaponSwingFxHandler {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final double MAX_DISTANCE_SQUARED = 64.0 * 64.0;
    private static final double SHOT_TICKS = 4.0;
    private static final float LIGHT_ANCHOR = 0.5f;
    private static final Map<LivingEntity, SwingTracker> TRACKERS = new HashMap<>();
    private static final Map<LivingEntity, Alternate> ALTERNATE = new WeakHashMap<>();
    private static final Set<ResourceLocation> LOADING = new HashSet<>();
    private static final Set<ResourceLocation> WARNED = new HashSet<>();

    private static ClientLevel world;
    private static long frame;

    private record Alternate(SwingFxProfile profile, Joint joint, SwingTracker.Shot shot) {}

    private WeaponSwingFxHandler() {}

    @SubscribeEvent
    public static void onRenderLevel(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES) return;

        Minecraft minecraft = Minecraft.getInstance();
        ClientLevel level = minecraft.level;
        useLevel(level);
        if (level == null || minecraft.isPaused() || NativePlatform.isRunningOnUnsupportedPlatform()) return;

        Vec3 eye = event.getCamera().getPosition();
        float partial = Mth.clamp(event.getPartialTick(), 0f, 1f);
        double time = level.getGameTime() + (double) partial;
        frame++;

        for (Entity entity : level.entitiesForRendering()) {
            if (!(entity instanceof LivingEntity actor) || !canRender(actor, eye)) continue;
            if (actor == minecraft.player && minecraft.options.getCameraType().isFirstPerson()) continue;

            LivingEntityPatch patch = EpicFightCapabilities.getEntityPatch(actor, LivingEntityPatch.class);
            if (patch == null || patch.getArmature() == null || !patch.getEntityState().attacking()) continue;

            InteractionHand hand = patch.getAttackingHand();
            if (hand == null) hand = InteractionHand.MAIN_HAND;

            Joint joint = patch.getParentJointOfHand(hand);
            SwingFxProfile profile = SwingFxProfiles.resolve(patch, patch.getValidItemInHand(hand));
            if (profile == null || joint == null || joint == patch.getArmature().rootJoint) continue;

            SwingTracker tracker = TRACKERS.computeIfAbsent(actor, unused -> new SwingTracker());
            tracker.use(profile, joint);
            tracker.lastSeenFrame = frame;
            update(level, actor, patch, tracker, partial, time);
        }

        for (var entry : ALTERNATE.entrySet()) {
            LivingEntity actor = entry.getKey();
            Alternate alternate = entry.getValue();
            if (actor == null || !canRender(actor, eye) || expired(alternate.shot(), time)) continue;
            SwingTracker tracker = TRACKERS.get(actor);
            if (tracker != null && tracker.lastSeenFrame == frame && AaapLightRegistry.containsSwing(tracker)) continue;

            LivingEntityPatch patch = EpicFightCapabilities.getEntityPatch(actor, LivingEntityPatch.class);
            if (patch != null) updateAlternate(actor, patch, alternate, partial, time);
        }

        TRACKERS.entrySet().removeIf(entry -> {
            SwingTracker tracker = entry.getValue();
            if (tracker.lastSeenFrame == frame) return false;
            tracker.endSwing();
            return true;
        });

        ALTERNATE.entrySet().removeIf(entry -> entry.getKey() == null || !entry.getKey().isAlive()
                || expired(entry.getValue().shot(), time));
    }

    private static boolean canRender(LivingEntity actor, Vec3 eye) {
        return actor.isAlive() && !actor.isInvisible() && actor.distanceToSqr(eye) <= MAX_DISTANCE_SQUARED;
    }

    private static void update(ClientLevel level, LivingEntity actor, LivingEntityPatch patch,
                               SwingTracker tracker, float partial, double time) {
        SwingFxProfile profile = tracker.profile;
        Joint joint = tracker.joint;
        BladeSegment current = BladeSampler.sample(patch, joint, profile.baseOffset(), profile.tipOffset(), partial);
        if (current == null) {
            AaapLightRegistry.remove(tracker);
            tracker.lastSegment = null;
            tracker.shot = null;
            return;
        }

        updateFollow(level, actor, patch, tracker, current);
        tracker.spawnedThisFrame = 0;

        int tick = actor.tickCount;
        boolean continuous = tracker.lastSegment != null
                && (tick == tracker.lastTick && partial >= tracker.lastPartial || tick == tracker.lastTick + 1);

        if (!continuous) {
            tracker.spawnBudget = 0f;
            tracker.shot = null;
        } else if (tick != tracker.lastTick || partial - tracker.lastPartial >= 0.0001f) {
            EffectDefinition swept = ready(profile.sweptEffect());
            if (swept != null) {
                float start = tick == tracker.lastTick ? tracker.lastPartial : 0f;
                int count = Mth.clamp(profile.subSamples(), 1, 16);
                BladeSegment previous = tracker.lastSegment;
                for (int i = 1; i <= count; i++) {
                    float sampleTime = Mth.lerp(i / (float) count, start, partial);
                    BladeSegment segment = i == count ? current : BladeSampler.sample(
                            patch, joint, profile.baseOffset(), profile.tipOffset(), sampleTime);
                    if (segment == null) continue;
                    spawnInSweep(level, tracker, swept, previous, segment, time);
                    previous = segment;
                }
            }
        }

        tracker.lastSegment = current;
        tracker.lastTick = tick;
        tracker.lastPartial = partial;

        if (publish(tracker, tracker.follow, profile.followEffect(), current.at(profile.followAnchor()), 1f)) return;
        SwingTracker.Shot shot = tracker.shot;
        if (shot != null && publishShot(tracker, shot, current, profile, time)) return;

        tracker.shot = null;
        Alternate alternate = ALTERNATE.get(actor);
        if (alternate != null && alternate.profile() == profile
                && publishShot(tracker, alternate.shot(), current, profile, time)) return;
        AaapLightRegistry.remove(tracker);
    }

    private static void updateAlternate(LivingEntity actor, LivingEntityPatch patch, Alternate alternate,
                                        float partial, double time) {
        SwingTracker tracker = TRACKERS.computeIfAbsent(actor, unused -> new SwingTracker());
        SwingFxProfile profile = alternate.profile();
        tracker.use(profile, alternate.joint());
        tracker.lastSeenFrame = frame;
        BladeSegment blade = patch.getArmature() == null || alternate.joint() == null ? null
                : BladeSampler.sample(patch, alternate.joint(), profile.baseOffset(), profile.tipOffset(), partial);
        if (!publishShot(tracker, alternate.shot(), blade, profile, time)) AaapLightRegistry.remove(tracker);
    }

    private static boolean expired(SwingTracker.Shot shot, double time) {
        return time - shot.createdAt() >= SHOT_TICKS || !shot.emitter().exists();
    }

    private static boolean publishShot(SwingTracker tracker, SwingTracker.Shot shot, BladeSegment blade,
                                       SwingFxProfile profile, double time) {
        if (expired(shot, time)) return false;

        Vec3 position = blade == null || shot.frame() >= frame ? shot.position()
                : blade.at(shot.followsBlade() ? profile.followAnchor() : LIGHT_ANCHOR);
        float remaining = (float) (SHOT_TICKS - Math.max(0.0, time - shot.createdAt()));
        float life = Mth.clamp(remaining, 0f, 1f);
        life = life * life * (3f - 2f * life);
        return publish(tracker, shot.emitter(), shot.id(), position, life);
    }

    private static boolean publish(SwingTracker tracker, ParticleEmitter emitter, ResourceLocation id,
                                   Vec3 position, float life) {
        if (emitter == null || !emitter.exists() || id == null || !finite(position) || life <= 0f) return false;
        return AaapLightRegistry.putSwing(tracker, emitter,
                AaapLightExtraBoost.weaponTrail(id, position.x, position.y, position.z, life));
    }

    private static boolean finite(Vec3 position) {
        return position != null && Double.isFinite(position.x) && Double.isFinite(position.y) && Double.isFinite(position.z);
    }

    private static void spawnInSweep(ClientLevel level, SwingTracker tracker, EffectDefinition effect,
                                     BladeSegment previous, BladeSegment current, double time) {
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
        boolean picked = false;

        for (int i = 0; i < count; i++) {
            Vec3 point = i == 0 ? current.at(LIGHT_ANCHOR)
                    : SweptArea.point(previous, current, Math.sqrt(random.nextDouble()), random.nextDouble());
            ParticleEmitter emitter = play(effect, id, point, size);
            if (emitter == null) continue;

            emitter.setRotation(rotation[0], rotation[1], random.nextFloat() * Mth.TWO_PI);
            tracker.spawnedThisFrame++;
            if (!picked) {
                tracker.shot = new SwingTracker.Shot(emitter, id, current.at(LIGHT_ANCHOR), size, frame, time, false);
                picked = true;
            }
        }
    }

    private static void updateFollow(ClientLevel level, LivingEntity actor, LivingEntityPatch patch,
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

            BladeSegment current = BladeSampler.sample(patch, joint, profile.baseOffset(), profile.tipOffset(), partial);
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
        Minecraft minecraft = Minecraft.getInstance();
        ClientLevel level = minecraft.level;
        if (level == null || actor.level() != level || actor.isInvisible()
                || NativePlatform.isRunningOnUnsupportedPlatform()) return;

        useLevel(level);
        EffectDefinition effect = ready(id);
        if (effect == null) return;

        ParticleEmitter emitter = play(effect, id, point, 1f);
        if (emitter == null) return;

        float size = followsBlade ? profile.followScale() : profile.sweptScale();
        double time = level.getGameTime() + (double) Mth.clamp(minecraft.getFrameTime(), 0f, 1f);
        ALTERNATE.put(actor, new Alternate(profile, joint,
                new SwingTracker.Shot(emitter, id, point, size, frame + 1, time, followsBlade)));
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
        com.dsp2.genshinerc.client.render.vfx.manager.handler.WeaponSwingFxHandler.clear();
    }
}
