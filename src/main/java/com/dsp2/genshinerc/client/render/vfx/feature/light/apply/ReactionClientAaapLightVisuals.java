package com.dsp2.genshinerc.client.render.vfx.feature.light.apply;

import com.dsp2.genshinerc.client.render.entity.elereaction.DendroCoreRenderer;
import com.dsp2.genshinerc.client.render.entity.elereaction.ReactionFragments;
import com.dsp2.genshinerc.client.render.hud.bar.ClientCombatBars;
import com.dsp2.genshinerc.client.render.hud.bar.element.ElementHudRenderer;
import com.dsp2.genshinerc.client.render.vfx.feature.light.AaapEmitterLights;
import com.dsp2.genshinerc.client.render.vfx.feature.light.AaapLightExtraBoost;
import com.dsp2.genshinerc.client.render.vfx.feature.light.AaapLightRegistry;
import com.dsp2.genshinerc.client.render.vfx.feature.light.AaapTransientLights;
import com.dsp2.genshinerc.client.render.vfx.particle.vanilla.reaction.CrystallizeShardParticleClientVisuals;
import com.dsp2.genshinerc.common.core.reaction.CrystallizeShardDrop;
import com.dsp2.genshinerc.common.core.reaction.DendroCoreEntity;
import com.dsp2.genshinerc.common.network.packet.reaction.ReactionVisualPacket;
import com.dsp2.genshinerc.common.network.packet.reaction.ReactionVisualPacket.Kind;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;

@Mod.EventBusSubscriber(modid = "genshinerc", value = Dist.CLIENT)
public final class ReactionClientAaapLightVisuals {
    private record Profile(int color, float intensity, float radius, float duration, float fade) {}
    private record ZoneKey(Kind kind, long key) {}
    private static final Profile CORE = new Profile(0x79E637, 1.04f, 2.45f, 0, 0);
    private static final Profile MISSILE = new Profile(0xA9EF49, 1.36f, 2.72f, 0, 0);
    private static final Profile SHARD = new Profile(0xFFC867, 0.96f, 2.24f, 0, 0);
    private static final Profile SHIELD = new Profile(0xFFD583, 0.84f, 2.40f, 0, 0);
    private static final Profile ELECTRIC = new Profile(0xA367FF, 1.03f, 2.70f, 0, 0);
    private static final Profile ELECTRIC_WATER = new Profile(0x8C86FF, 1.00f, 2.84f, 0, 0);
    private static final Map<Kind, Profile> FLASHES = Map.ofEntries(
            Map.entry(Kind.OVERLOAD, new Profile(0xFF7045, 2.38f, 4.65f, 0.48f, 0.42f)),
            Map.entry(Kind.SUPERCONDUCT, new Profile(0x82B5FF, 2.02f, 4.35f, 0.44f, 0.39f)),
            Map.entry(Kind.CRYSTALLIZE, new Profile(0xFFCA67, 1.52f, 3.45f, 0.34f, 0.29f)),
            Map.entry(Kind.BLOOM, new Profile(0x8AF343, 2.38f, 4.65f, 0.48f, 0.41f)),
            Map.entry(Kind.BURGEON, new Profile(0xFF8642, 2.46f, 4.80f, 0.50f, 0.44f)),
            Map.entry(Kind.HYPERBLOOM, new Profile(0xBCF64C, 2.50f, 4.65f, 0.43f, 0.37f)),
            Map.entry(Kind.BLOCK, new Profile(0xFFB864, 0.98f, 2.25f, 0.20f, 0.17f)),
            Map.entry(Kind.PARRY, new Profile(0xFFDB88, 2.15f, 3.85f, 0.36f, 0.31f)),
            Map.entry(Kind.SWIRL, new Profile(0x68E2C9, 1.95f, 3.7f, 0.43f, 0.37f)),
            Map.entry(Kind.MELT, new Profile(0xFF8657, 1.76f, 3.3f, 0.39f, 0.33f)),
            Map.entry(Kind.VAPORIZE, new Profile(0x6FCBFF, 1.74f, 3.45f, 0.38f, 0.33f)),
            Map.entry(Kind.FREEZE, new Profile(0x9DE9FF, 1.72f, 3.35f, 0.39f, 0.34f)),
            Map.entry(Kind.SHATTER, new Profile(0xB5D8FC, 1.78f, 3.15f, 0.38f, 0.33f)),
            Map.entry(Kind.ELECTRO_PULSE, new Profile(0xAD78FF, 1.61f, 3.35f, 0.28f, 0.24f)),
            Map.entry(Kind.BURNING, new Profile(0xFF8C46, 1.35f, 2.8f, 0.34f, 0.29f)),
            Map.entry(Kind.CATALYZE, new Profile(0xB7E45F, 1.63f, 3.2f, 0.36f, 0.30f)),
            Map.entry(Kind.AGGRAVATE, new Profile(0xCD88FF, 1.67f, 3.2f, 0.36f, 0.31f)),
            Map.entry(Kind.SPREAD, new Profile(0x85E650, 1.65f, 3.2f, 0.38f, 0.32f)),
            Map.entry(Kind.BLOOM_START, new Profile(0x89E85A, 1.23f, 2.9f, 0.35f, 0.29f)),
            Map.entry(Kind.SHIELD_HIT, new Profile(0xEAC96C, 1.2f, 2.65f, 0.25f, 0.21f)),
            Map.entry(Kind.SHIELD_BREAK, new Profile(0xEAC96C, 2.12f, 3.8f, 0.48f, 0.42f))
    );

    private static final Map<ZoneKey, Ambient> ZONES = new HashMap<>();
    private static final Map<Integer, Ambient> SHARDS = new HashMap<>();
    private static final java.util.Set<DendroCoreEntity> BURST_CORES =
            java.util.Collections.newSetFromMap(new java.util.WeakHashMap<>());
    private static final Map<Integer, Long> BURST_IDS = new HashMap<>();
    private static ClientLevel world;

    private ReactionClientAaapLightVisuals() {}

    public static void receive(ReactionVisualPacket packet) {
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null || !packet.dimension().equals(level.dimension().location())) return;
        useLevel(level);
        Vec3 at = packet.position();
        Profile flash = FLASHES.get(packet.kind());

        if (flash != null) {
            String key = "reaction." + packet.kind().name().toLowerCase(Locale.ROOT);
            var scale = AaapLightExtraBoost.scale(key);
            int suppliedColor = packet.color() & 0xFFFFFF;
            int rgb = switch (packet.kind()) {
                case BLOOM, BURGEON, HYPERBLOOM, BLOCK, PARRY -> flash.color();
                default -> suppliedColor == 0 || suppliedColor == 0xFFFFFF ? flash.color() : suppliedColor;
            };
            if (packet.kind() == Kind.SWIRL) {
                String variant = key + "." + swirlKey(rgb);
                scale = AaapLightExtraBoost.scale(variant, scale);
                rgb = AaapLightExtraBoost.color(variant, AaapLightExtraBoost.color(key, rgb));
            } else {
                rgb = AaapLightExtraBoost.color(key, rgb);
            }

            var spec = new AaapTransientLights.Spec(red(rgb), green(rgb), blue(rgb),
                    flash.intensity(), flash.radius(), false);
            if (packet.kind() == Kind.BLOCK || packet.kind() == Kind.PARRY) {
                AaapTransientLights.guard(packet.entityId(), packet.kind() == Kind.PARRY, spec, scale, at,
                        flash.duration(), flash.fade());
            } else {
                AaapTransientLights.spawnCustom(spec, scale, at.x, at.y, at.z, 1f, flash.duration(), flash.fade());
            }

            switch (packet.kind()) {
                case BLOOM, BURGEON, HYPERBLOOM -> {
                    suppressSpentCore(level, packet, at);
                    ReactionFragments.bloom(level, at, packet.kind());
                }
                case SHIELD_BREAK -> {
                    ReactionFragments.shield(level, at, rgb, packet.radius(), packet.key());
                    level.playLocalSound(at.x, at.y, at.z, SoundEvents.AMETHYST_BLOCK_CHIME,
                            SoundSource.PLAYERS, 0.88f, 1.49f + level.random.nextFloat() * 0.12f, false);
                }
                default -> {}
            }
            return;
        }

        ZoneKey key = new ZoneKey(packet.kind(), packet.key());
        if (packet.expires() <= level.getGameTime() || packet.duration() <= 0) {
            Ambient old = ZONES.remove(key);
            if (old != null) old.stop();
            return;
        }
        Ambient zone = ZONES.computeIfAbsent(key, ignored -> new Ambient());
        zone.position = at;
        zone.entityId = packet.entityId();
        zone.radius = Mth.clamp(packet.radius(), 0.35f, 12f);
        zone.expires = packet.expires();
        zone.duration = packet.duration();
    }

    private static void suppressSpentCore(ClientLevel level, ReactionVisualPacket packet, Vec3 at) {
        if (packet.entityId() < 0) return;
        BURST_IDS.put(packet.entityId(), level.getGameTime() + 40L);
        if (level.getEntity(packet.entityId()) instanceof DendroCoreEntity core) {
            BURST_CORES.add(core);
            AaapLightRegistry.remove(core);
        }
    }

    static boolean coreEnded(DendroCoreEntity core) {
        if (core.isRemoved() || BURST_CORES.contains(core)) return true;
        Long until = BURST_IDS.get(core.getId());
        return core.level() == world && until != null && until > core.level().getGameTime();
    }

    @SubscribeEvent
    public static void tick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        Minecraft minecraft = Minecraft.getInstance();
        ClientLevel level = minecraft.level;
        useLevel(level);
        if (level == null || minecraft.player == null || minecraft.isPaused()) return;

        long now = level.getGameTime();
        BURST_CORES.removeIf(Entity::isRemoved);
        BURST_IDS.values().removeIf(until -> until <= now);
        Vec3 listener = minecraft.player.position();
        var audibleShards = new HashSet<Integer>();
        for (Entity entity : level.entitiesForRendering()) {
            if (entity.isRemoved() || entity.distanceToSqr(listener) > 38 * 38) continue;
            if (entity instanceof DendroCoreEntity core) {
                if (!coreEnded(core) && core.remainingVisualTicks(0f) > 0f) coreParticles(level, core, now);
            } else if (entity instanceof ItemEntity shard && CrystallizeShardDrop.isShard(shard.getItem())
                    && !CrystallizeShardDrop.expired(shard)) {
                CrystallizeShardParticleClientVisuals.particles(level, shard);
                if (entity.distanceToSqr(listener) > 17 * 17) continue;
                int id = shard.getId();
                audibleShards.add(id);
                Ambient ambience = SHARDS.computeIfAbsent(id, ignored -> new Ambient());
                ambience.position = shard.position().add(0, CrystallizeShardDrop.visualCenter(shard, 0f), 0);
                ambience.gain = 0.22f * CrystallizeShardDrop.ambientFraction(shard);
                ambience.play(SoundEvents.AMETHYST_BLOCK_RESONATE, 1.28f);
            }
        }
        SHARDS.entrySet().removeIf(entry -> {
            if (audibleShards.contains(entry.getKey())) return false;
            entry.getValue().stop();
            return true;
        });

        for (Iterator<Map.Entry<ZoneKey, Ambient>> it = ZONES.entrySet().iterator(); it.hasNext();) {
            var entry = it.next();
            var zone = entry.getValue();
            Vec3 at = zone.at(level, 1f);
            if (now >= zone.expires || at == null) {
                zone.stop();
                it.remove();
                continue;
            }
            zone.position = at;
            float fade = zone.fade(now);
            double distance = at.distanceToSqr(listener);
            boolean water = entry.getKey().kind() == Kind.ELECTRO_WATER;
            if (distance < 34 * 34 && Math.floorMod(now + entry.getKey().key(), 3L) == 0L)
                electroParticles(level, at, zone.radius, fade, water);
        }
        Ambient waterZone = null;
        Ambient entityZone = null;
        double waterDistance = 18 * 18;
        double entityDistance = 13 * 13;
        for (var entry : ZONES.entrySet()) {
            var zone = entry.getValue();
            double d = zone.position.distanceToSqr(listener);
            if (entry.getKey().kind() == Kind.ELECTRO_WATER) {
                if (d < waterDistance) { waterZone = zone; waterDistance = d; }
            } else if (d < entityDistance) {
                entityZone = zone;
                entityDistance = d;
            }
        }
        for (var zone : ZONES.values()) {
            if (zone != waterZone && zone != entityZone) zone.stop();
        }
        if (waterZone != null) waterZone.electric(level, now, 0.92f, 1.52f);
        if (entityZone != null) entityZone.electric(level, now, waterZone == null ? 0.68f : 0.40f, 1.69f);
    }

    public static void collect(List<AaapLightRegistry.Light> lights, ClientLevel level, Vec3 camera, float partial) {
        useLevel(level);
        if (level == null) return;
        double now = level.getGameTime() + Mth.clamp(partial, 0f, 1f);

        for (Entity entity : level.entitiesForRendering()) {
            if (entity.isRemoved() || entity.distanceToSqr(camera) > 64 * 64) continue;
            Vec3 at = entity.getPosition(partial);
            if (entity instanceof DendroCoreEntity core) {
                if (coreEnded(core) || core.remainingVisualTicks(partial) <= 0f) continue;
                boolean missile = core.isHoming();
                add(lights, missile ? "ambient.missile" : "ambient.core", missile ? MISSILE : CORE,
                        at.add(0, core.visualHeight(partial), 0), 0, tail(core.lifeFraction(partial), 0.25f), 1f);
            } else if (entity instanceof ItemEntity shard && CrystallizeShardDrop.isShard(shard.getItem())
                    && !CrystallizeShardDrop.expired(shard)) {
                add(lights, "ambient.shard", SHARD, at.add(0, CrystallizeShardDrop.visualCenter(shard, partial), 0),
                        CrystallizeShardDrop.color(shard.getItem()),
                        tail(CrystallizeShardDrop.life(shard, partial), 0.25f), 1f);
            } else if (entity instanceof LivingEntity living && living.isAlive() && !living.isInvisible()) {
                shieldLights(lights, living, at, now);
            }
        }

        for (var entry : ZONES.entrySet()) {
            Ambient zone = entry.getValue();
            Vec3 at = zone.at(level, partial);
            if (at == null || at.distanceToSqr(camera) > 64 * 64) continue;
            boolean water = entry.getKey().kind() == Kind.ELECTRO_WATER;
            add(lights, water ? "ambient.electro_water" : "ambient.electro_entity",
                    water ? ELECTRIC_WATER : ELECTRIC, at, 0, zone.fade(now),
                    Mth.clamp(zone.radius * (water ? 1.45f : 0.80f), 0.85f, 2.45f));
        }
    }

    private static void shieldLights(List<AaapLightRegistry.Light> lights, LivingEntity living, Vec3 at, double now) {
        var shield = ClientCombatBars.shield(living.getId());
        if (shield == null) return;

        double elapsed = shield.visualElapsed(now);
        var entries = shield.entries();
        double totalWeight = 0.0;
        for (var entry : entries) {
            if (!Float.isFinite(entry.amount()) || !(entry.amount() > 0f)
                    || entry.ticksLeft() >= 0 && entry.ticksLeft() <= elapsed) continue;
            totalWeight += Math.sqrt(entry.amount()) * (entry.element() != null ? 1.0 : 0.42);
        }
        if (!(totalWeight > 0.0)) return;

        Vec3 center = at.add(0, living.getBbHeight() * 0.52, 0);
        float size = Mth.clamp(0.77f + living.getBbWidth() * 0.31f + living.getBbHeight() * 0.08f, 1f, 1.65f);
        for (var entry : entries) {
            if (!Float.isFinite(entry.amount()) || !(entry.amount() > 0f)) continue;
            int ticks = entry.ticksLeft();
            if (ticks >= 0 && ticks <= elapsed) continue;
            int duration = entry.durationTicks() > 0 ? entry.durationTicks() : Math.max(1, ticks);
            float fade = ticks < 0 ? 1f : tail((float) ((ticks - elapsed) / duration), 0.25f);
            boolean elemental = entry.element() != null;
            int rgb = elemental ? ElementHudRenderer.elementColor(entry.element()) : 0xE7D7AD;
            double weight = Math.sqrt(entry.amount()) * (elemental ? 1.0 : 0.42);
            float strength = (float) (weight / totalWeight) * (elemental ? 1.35f : 0.85f);
            add(lights, "ambient.shield", SHIELD, center, rgb, fade * strength, size);
        }
    }

    private static void add(List<AaapLightRegistry.Light> lights, String key, Profile profile, Vec3 at,
                            int override, float fade, float radiusFactor) {
        if (!(fade > 0f)) return;
        var scale = AaapLightExtraBoost.scale(key);
        int rgb = AaapLightExtraBoost.color(key, override == 0 ? profile.color() : override);
        float radius = profile.radius() * radiusFactor * scale.radius() * AaapLightExtraBoost.worldRadius();
        float power = profile.intensity() * fade * scale.intensity() * AaapLightExtraBoost.worldIntensity();
        lights.add(new AaapLightRegistry.Light(at.x, at.y, at.z, radius, 0,
                red(rgb), green(rgb), blue(rgb), power));
    }

    private static void coreParticles(ClientLevel level, DendroCoreEntity core, long now) {
        boolean missile = core.isHoming();
        if (!missile && ((now + core.getId()) & 1L) != 0L) return;
        float fade;

        if (missile) {
            fade = DendroCoreRenderer.ambientFraction(core, 0f);
        } else {
            float remaining = core.remainingVisualTicks(0f);
            float lifetime = Math.max(1f, core.initialVisualTicks());

            float quiet = Math.min(
                    8f,
                    Math.max(1f, lifetime * 0.075f)
            );

            if (remaining <= quiet) return;

            float window = Math.max(
                    1f,
                    lifetime * 0.50f - quiet
            );

            float progress = Mth.clamp(
                    (remaining - quiet) / window,
                    0f,
                    1f
            );

            fade = progress * progress
                    * (3f - 2f * progress);
        }

        if (fade <= 0.001f) return;

        int count = count(
                level,
                (missile ? 8f : 6f) * fade
        );

        if (count <= 0) return;
        Vec3 at = core.position().add(0, core.visualHeight(0f), 0);
        Vec3 previous = core.getPosition(0f).add(0, core.visualHeight(0f), 0);
        if (previous.distanceToSqr(at) > 4.0) previous = at;
        var dominant = CrystallizeShardDrop.dust(0x7BEA3A, 1.05f * (0.64f + fade * 0.36f));
        var accent = CrystallizeShardDrop.dust(0xD7FF76, 0.83f);
        for (int i = 0; i < count; i++) {
            double angle = level.random.nextDouble() * Math.PI * 2.0;
            double radius = missile ? 0.14 : 0.18 + level.random.nextDouble() * 0.27;
            Vec3 point = missile ? previous.lerp(at, (i + 1.0) / count) : at;
            double x = Math.cos(angle), z = Math.sin(angle);
            level.addParticle(i % 3 == 0 ? accent : dominant,
                    point.x + x * radius, point.y + (level.random.nextDouble() - 0.5) * 0.48, point.z + z * radius,
                    x * 0.018, 0.032, z * 0.018);
        }
    }

    private static void electroParticles(ClientLevel level, Vec3 at, float radius, float fade, boolean water) {
        double reach = water ? Mth.clamp(radius * 1.40, 0.75, 1.65) : Mth.clamp(radius * 0.82, 0.8, 5.5);
        int count = count(level, (water ? 7f : 11f) * fade);
        var violet = CrystallizeShardDrop.dust(0xBE80FF, 1.02f);
        var cyan = CrystallizeShardDrop.dust(0x65DFFF, 0.92f);
        for (int i = 0; i < count; i++) {
            double angle = level.random.nextDouble() * Math.PI * 2.0;
            double r = reach * Math.sqrt(level.random.nextDouble());
            double x = at.x + Math.cos(angle) * r, z = at.z + Math.sin(angle) * r;
            double y = at.y + (water ? level.random.nextDouble() * 0.17 : (level.random.nextDouble() - 0.5) * 0.86);
            level.addParticle(i % 2 == 0 ? violet : cyan, x, y, z, 0, 0.035, 0);
            if (i % 4 == 0) {
                level.addParticle(ParticleTypes.ELECTRIC_SPARK, x, y + 0.08, z,
                        (level.random.nextDouble() - 0.5) * 0.27, 0.093, (level.random.nextDouble() - 0.5) * 0.27);
            }
        }
        if (level.random.nextFloat() < fade * 0.48f) ReactionFragments.sparkle(level, at, 0xC5ADFF);
    }

    private static int count(ClientLevel level, float value) {
        int base = (int) value;
        return base + (level.random.nextFloat() < value - base ? 1 : 0);
    }

    private static float tail(float value, float threshold) {
        float t = Mth.clamp(value / threshold, 0f, 1f);
        return t * t * (3f - 2f * t);
    }

    private static float red(int rgb) { return ((rgb >>> 16) & 255) / 255f; }
    private static float green(int rgb) { return ((rgb >>> 8) & 255) / 255f; }
    private static float blue(int rgb) { return (rgb & 255) / 255f; }

    private static String swirlKey(int rgb) {
        return switch (rgb) {
            case 0xFF6936 -> "pyro";
            case 0x27C8FF -> "hydro";
            case 0xCC66FF -> "electro";
            case 0xB4FFFE -> "cryo";
            case 0x66FF55 -> "dendro";
            case 0xE8B84A -> "geo";
            default -> "anemo";
        };
    }

    @SubscribeEvent
    public static void unload(LevelEvent.Unload event) {
        if (event.getLevel() == world) useLevel(null);
    }

    private static void useLevel(ClientLevel level) {
        if (world == level) return;
        ZONES.values().forEach(Ambient::stop);
        SHARDS.values().forEach(Ambient::stop);
        ZONES.clear();
        SHARDS.clear();
        BURST_CORES.clear();
        BURST_IDS.clear();
        if (world != null) {
            AaapEmitterLights.clear();
            AaapTransientLights.clear();
            AaapLightRegistry.clear();
        }
        world = level;
    }

    private static final class Ambient {
        Vec3 position = Vec3.ZERO;
        int entityId = -1;
        long expires;
        int duration;
        float radius;
        float gain;
        AmbientSound sound;
        long retrySoundAt;
        long nextZap;

        void electric(ClientLevel level, long now, float volume, float pitch) {
            gain = volume * fade(now);
            play(SoundEvents.AMETHYST_BLOCK_RESONATE, pitch);
            if (gain > 0.05f && now >= nextZap) {
                nextZap = now + 10 + level.random.nextInt(8);
                level.playLocalSound(position.x, position.y, position.z, SoundEvents.CONDUIT_AMBIENT_SHORT,
                        SoundSource.BLOCKS, gain * 0.55f, 1.57f + level.random.nextFloat() * 0.25f, false);
            }
        }

        float fade(double now) {
            return tail((float) ((expires - now) / Math.max(1, duration)), 0.30f);
        }

        Vec3 at(ClientLevel level, float partial) {
            if (entityId < 0) return position;
            Entity entity = level.getEntity(entityId);
            return entity instanceof LivingEntity living && living.isAlive()
                    ? living.getPosition(partial).add(0, living.getBbHeight() * 0.5, 0) : null;
        }

        void play(SoundEvent event, float pitch) {
            if (gain <= 0.005f) { stop(); return; }
            var manager = Minecraft.getInstance().getSoundManager();
            var level = Minecraft.getInstance().level;
            if (level == null) return;
            long now = level.getGameTime();
            if (sound != null && (now < retrySoundAt || manager.isActive(sound))) return;
            if (sound != null) manager.stop(sound);
            retrySoundAt = now + 20L;
            sound = new AmbientSound(this, event, pitch);
            manager.play(sound);
        }

        void stop() {
            if (sound == null) return;
            Minecraft.getInstance().getSoundManager().stop(sound);
            sound = null;
            retrySoundAt = 0L;
        }
    }

    private static final class AmbientSound extends AbstractTickableSoundInstance {
        private final Ambient source;

        AmbientSound(Ambient source, SoundEvent event, float pitch) {
            super(event, SoundSource.BLOCKS, SoundInstance.createUnseededRandom());
            this.source = source;
            this.pitch = pitch;
            this.looping = true;
            this.delay = 0;
            this.attenuation = Attenuation.LINEAR;
            tick();
        }

        @Override
        public void tick() {
            x = source.position.x;
            y = source.position.y;
            z = source.position.z;
            volume = source.gain;
        }
    }
}
