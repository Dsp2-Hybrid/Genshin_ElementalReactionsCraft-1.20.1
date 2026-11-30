package com.dsp2.genshinerc.client.render.vfx.feature.light;

import com.dsp2.genshinerc.client.render.entity.elereaction.DendroCoreRenderer;
import com.dsp2.genshinerc.client.render.entity.elereaction.ReactionFragments;
import com.dsp2.genshinerc.client.render.hud.bar.ClientCombatBars;
import com.dsp2.genshinerc.client.render.hud.bar.element.ElementHudRenderer;
import com.dsp2.genshinerc.common.core.reaction.CrystallizeShardDrop;
import com.dsp2.genshinerc.common.core.reaction.DendroCoreEntity;
import com.dsp2.genshinerc.common.network.base.element.ReactionVisualPacket;
import com.dsp2.genshinerc.common.network.base.element.ReactionVisualPacket.Kind;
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
public final class ReactionClientVisuals {
    private record Profile(int color, float intensity, float radius, float duration, float fade) {}
    private record ZoneKey(Kind kind, long key) {}

    private static final Profile CORE = new Profile(0x82BA43, 0.55f, 1.62f, 0, 0), MISSILE = new Profile(0xB1D659, 0.81f, 2.05f, 0, 0), SHARD = new Profile(0xE0B966, 0.53f, 1.72f, 0, 0), SHIELD = new Profile(0xD6AF64, 0.43f, 1.86f, 0, 0), ELECTRIC = new Profile(0x9F75DB, 0.52f, 2.10f, 0, 0);
    private static final Map<Kind, Profile> FLASHES = Map.ofEntries(
            Map.entry(Kind.OVERLOAD, new Profile(0xFA8146, 1.52f, 3.75f, 0.38f, 0.34f)), Map.entry(Kind.SUPERCONDUCT, new Profile(0x94B4E8, 1.33f, 3.45f, 0.34f, 0.30f)), Map.entry(Kind.CRYSTALLIZE, new Profile(0xE6BA6D, 0.93f, 2.68f, 0.29f, 0.25f)), Map.entry(Kind.BLOOM, new Profile(0x9BCE46, 1.36f, 3.45f, 0.37f, 0.33f)), Map.entry(Kind.BURGEON, new Profile(0xEC8243, 1.51f, 3.82f, 0.40f, 0.35f)), Map.entry(Kind.HYPERBLOOM, new Profile(0xB7D957, 1.55f, 3.57f, 0.32f, 0.28f)), Map.entry(Kind.BLOCK, new Profile(0xCDA779, 0.60f, 1.66f, 0.17f, 0.15f)), Map.entry(Kind.PARRY, new Profile(0xF0C67A, 1.25f, 2.78f, 0.29f, 0.25f)),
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
    private static final Map<Integer, Ambient> SHARDS = new HashMap<>(); private static final Map<Integer, Long> BURST_CORES = new HashMap<>();
    private static ClientLevel world;

    private ReactionClientVisuals() {}

    public static void receive(ReactionVisualPacket packet) {
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null || !packet.dimension().equals(level.dimension().location())) return;
        useLevel(level);
        Vec3 at = packet.position();
        Profile flash = FLASHES.get(packet.kind());

        if (flash != null) {
            String key = "reaction." + packet.kind().name().toLowerCase(Locale.ROOT);
            var scale = AaapLightExtraBoost.scale(key);
            int rgb = packet.color() == 0 ? flash.color() : packet.color();
            if (packet.kind() == Kind.SWIRL) scale = AaapLightExtraBoost.scale(key + "." + swirlKey(rgb), scale);

            AaapTransientLights.spawnCustom(new AaapTransientLights.Spec(red(rgb), green(rgb), blue(rgb),
                    flash.intensity(), flash.radius(), false), scale, at.x, at.y, at.z, 1f, flash.duration(), flash.fade());

            switch (packet.kind()) {
                case BLOOM, BURGEON, HYPERBLOOM -> { DendroCoreEntity nearest = null; double distance = 0.85 * 0.85; for (Entity entity : level.entitiesForRendering()) { if (!(entity instanceof DendroCoreEntity core) || core.isRemoved() || core.isHoming() != (packet.kind() == Kind.HYPERBLOOM)) continue; double d = Math.min(core.position().distanceToSqr(at), core.position().add(0, core.visualHeight(0f), 0).distanceToSqr(at)); if (d <= distance) { distance = d; nearest = core; } } if (nearest != null) BURST_CORES.put(nearest.getId(), level.getGameTime() + 5L); ReactionFragments.bloom(level, at, packet.kind()); }
                case SHIELD_BREAK -> ReactionFragments.shield(level, at, rgb, packet.radius(), packet.key());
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
        if (ZONES.size() >= 192 && !ZONES.containsKey(key)) return;
        Ambient zone = ZONES.computeIfAbsent(key, ignored -> new Ambient());
        zone.position = at;
        zone.entityId = packet.entityId();
        zone.radius = Mth.clamp(packet.radius(), 0.35f, 12f);
        zone.expires = packet.expires();
        zone.duration = packet.duration();
    }

    @SubscribeEvent
    public static void tick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        Minecraft minecraft = Minecraft.getInstance();
        ClientLevel level = minecraft.level;
        useLevel(level);
        if (level == null || minecraft.player == null || minecraft.isPaused()) return;

        long now = level.getGameTime(); BURST_CORES.values().removeIf(end -> end <= now);
        Vec3 listener = minecraft.player.position();
        var audibleShards = new HashSet<Integer>();
        for (Entity entity : level.entitiesForRendering()) {
            if (entity.isRemoved() || entity.distanceToSqr(listener) > 38 * 38) continue;
            if (entity instanceof DendroCoreEntity core) {
                if (!BURST_CORES.containsKey(core.getId()) && core.remainingVisualTicks(0f) > 0f) coreParticles(level, core, now);
            } else if (entity instanceof ItemEntity shard && CrystallizeShardDrop.isShard(shard.getItem())
                    && !CrystallizeShardDrop.expired(shard)) {
                CrystallizeShardClientVisuals.particles(level, shard);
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
            if (distance <= 20 * 20) {
                float density = 0f;
                for (Ambient near : ZONES.values()) {
                    if (near != zone && near.expires > now && near.position.distanceToSqr(at) <= 25.0) density++;
                }
                zone.gain = fade * 0.36f / (float) Math.sqrt(1f + density * 0.85f); zone.play(SoundEvents.BEEHIVE_WORK, entry.getKey().kind() == Kind.ELECTRO_WATER ? 1.97f : 1.75f); if (zone.gain > 0.06f && Math.floorMod(now + entry.getKey().key(), 17L) == 0L) level.playLocalSound(at.x, at.y, at.z, SoundEvents.CONDUIT_AMBIENT_SHORT, SoundSource.BLOCKS, zone.gain * 0.60f, 1.70f + level.random.nextFloat() * 0.22f, false);
            } else {
                zone.stop();
            }

            if (distance < 34 * 34 && (now + entry.getKey().key()) % 3L == 0L) {
                electroParticles(level, at, zone.radius, fade, entry.getKey().kind() == Kind.ELECTRO_WATER);
            }
        }
    }

    public static void collect(List<AaapLightRegistry.Light> lights, ClientLevel level, Vec3 camera, float partial) {
        useLevel(level);
        if (level == null) return;
        double now = level.getGameTime() + partial;

        for (Entity entity : level.entitiesForRendering()) {
            if (entity.isRemoved() || entity.distanceToSqr(camera) > 44 * 44) continue;
            Vec3 at = entity.getPosition(partial);
            if (entity instanceof DendroCoreEntity core) {
                if (BURST_CORES.containsKey(core.getId()) || core.remainingVisualTicks(partial) <= 0f) continue; float fade = tail(core.lifeFraction(partial), 0.25f);
                add(lights, core.isHoming() ? "ambient.missile" : "ambient.core",
                        core.isHoming() ? MISSILE : CORE, at.add(0, core.visualHeight(partial), 0), 0, fade, 1f);
            } else if (entity instanceof ItemEntity shard && CrystallizeShardDrop.isShard(shard.getItem())
                    && !CrystallizeShardDrop.expired(shard)) {
                add(lights, "ambient.shard", SHARD, at.add(0, CrystallizeShardDrop.visualCenter(shard, partial), 0),
                        CrystallizeShardDrop.color(shard.getItem()), tail(CrystallizeShardDrop.life(shard, partial), 0.25f), 1f);
            } else if (entity instanceof LivingEntity living && living.isAlive() && !living.isInvisible()) {
                var shield = ClientCombatBars.shield(entity.getId());
                if (shield == null) continue;
                var layer = shield.entries().stream().filter(entry -> entry.amount() > 0f)
                        .max(java.util.Comparator.comparingDouble(entry -> entry.amount())).orElse(null);
                if (layer == null) continue;
                float fade = layer.ticksLeft() < 0 ? 1f : tail((float)
                        ((layer.ticksLeft() - shield.visualElapsed(now)) / Math.max(1, layer.durationTicks())), 0.25f);
                int color = layer.element() == null ? 0xE7D7AD : ElementHudRenderer.elementColor(layer.element());
                add(lights, "ambient.shield", SHIELD, at.add(0, living.getBbHeight() * 0.5, 0), color, fade,
                        Mth.clamp(living.getBbWidth(), 0.70f, 1.30f));
            }
        }
        for (var entry : ZONES.entrySet()) {
            Ambient zone = entry.getValue();
            Vec3 at = zone.at(level, partial);
            if (at == null) continue;
            boolean water = entry.getKey().kind() == Kind.ELECTRO_WATER;
            add(lights, water ? "ambient.electro_water" : "ambient.electro_entity", ELECTRIC, at,
                    0, zone.fade(now), Mth.clamp(zone.radius * (water ? 1.45f : 0.77f), 0.82f, 1.65f));
        }
    }

    private static void add(List<AaapLightRegistry.Light> lights, String key, Profile profile, Vec3 at,
                            int override, float fade, float radiusFactor) {
        if (!(fade > 0f)) return;
        var scale = AaapLightExtraBoost.scale(key);
        int rgb = override == 0 ? profile.color() : override;
        float radius = profile.radius() * radiusFactor * scale.radius() * AaapLightExtraBoost.worldRadius();
        float power = profile.intensity() * fade * scale.intensity() * AaapLightExtraBoost.worldIntensity();
        lights.add(new AaapLightRegistry.Light(at.x, at.y, at.z, radius, 0,
                red(rgb), green(rgb), blue(rgb), power));
    }

    private static void coreParticles(ClientLevel level, DendroCoreEntity core, long now) {
        boolean missile = core.isHoming();
        if (!missile && ((now + core.getId()) & 1L) != 0L) return;
        float fade = DendroCoreRenderer.ambientFraction(core, 0f);
        int count = count(level, (missile ? 8f : 6f) * fade);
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
        SHARDS.clear(); BURST_CORES.clear();
        if (world != null) {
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
            if (sound != null || gain <= 0.005f) return;
            sound = new AmbientSound(this, event, pitch);
            Minecraft.getInstance().getSoundManager().play(sound);
        }

        void stop() {
            if (sound == null) return;
            Minecraft.getInstance().getSoundManager().stop(sound);
            sound = null;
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
