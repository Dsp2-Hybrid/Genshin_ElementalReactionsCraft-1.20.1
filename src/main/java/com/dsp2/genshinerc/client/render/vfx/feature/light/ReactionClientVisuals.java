package com.dsp2.genshinerc.client.render.vfx.feature.light;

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
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Mod.EventBusSubscriber(modid = "genshinerc", value = Dist.CLIENT)
public final class ReactionClientVisuals {
    private record Profile(int color, float intensity, float radius, float seconds, float fade) {
        AaapTransientLights.Spec flashSpec(int override) {
            int rgb = override == 0 ? color : override;
            return new AaapTransientLights.Spec(red(rgb), green(rgb), blue(rgb), intensity, radius, false);
        }
    }

    private record ZoneKey(Kind kind, long id) {}

    private static final Profile CORE = new Profile(0x72FF4D, 0.55f, 1.25f, 0f, 0f);
    private static final Profile MISSILE = new Profile(0xA5FF63, 0.82f, 1.60f, 0f, 0f);
    private static final Profile SHARD = new Profile(0xEBC865, 0.60f, 1.35f, 0f, 0f);
    private static final Profile SHIELD = new Profile(0xEBC865, 0.47f, 1.75f, 0f, 0f);
    private static final Profile ELECTRIC = new Profile(0xAB83FF, 0.50f, 1.75f, 0f, 0f);
    private static final Map<Kind, Profile> FLASHES = Map.ofEntries(
            Map.entry(Kind.OVERLOAD, new Profile(0xFF704A, 2.05f, 4.55f, 0.54f, 0.47f)),
            Map.entry(Kind.SUPERCONDUCT, new Profile(0xA8CAFF, 1.65f, 3.9f, 0.44f, 0.38f)),
            Map.entry(Kind.CRYSTALLIZE, new Profile(0xFFD587, 1.10f, 2.8f, 0.38f, 0.33f)),
            Map.entry(Kind.BLOOM, new Profile(0xABFF62, 1.65f, 3.85f, 0.48f, 0.42f)),
            Map.entry(Kind.BURGEON, new Profile(0xFF7631, 1.98f, 4.35f, 0.55f, 0.47f)),
            Map.entry(Kind.HYPERBLOOM, new Profile(0xBAFF70, 1.85f, 3.85f, 0.43f, 0.38f)),
            Map.entry(Kind.BLOCK, new Profile(0xF1D9A2, 0.79f, 1.85f, 0.21f, 0.18f)),
            Map.entry(Kind.PARRY, new Profile(0xFFF0AA, 1.45f, 3.05f, 0.36f, 0.31f)),
            Map.entry(Kind.SWIRL, new Profile(0x66E0C8, 1.42f, 3.30f, 0.43f, 0.38f)),
            Map.entry(Kind.MELT, new Profile(0xFF8055, 1.27f, 2.85f, 0.37f, 0.33f)),
            Map.entry(Kind.VAPORIZE, new Profile(0x6ACFFF, 1.22f, 3.05f, 0.38f, 0.33f)),
            Map.entry(Kind.FREEZE, new Profile(0x9DE9FF, 1.28f, 2.90f, 0.38f, 0.33f)),
            Map.entry(Kind.SHATTER, new Profile(0xB8DCFF, 1.22f, 2.70f, 0.34f, 0.30f)),
            Map.entry(Kind.ELECTRO_PULSE, new Profile(0xAE77FF, 1.10f, 2.5f, 0.28f, 0.25f)),
            Map.entry(Kind.BURNING, new Profile(0xFF873D, 0.96f, 2.35f, 0.38f, 0.33f)),
            Map.entry(Kind.CATALYZE, new Profile(0xB0DF60, 1.14f, 2.75f, 0.35f, 0.31f)),
            Map.entry(Kind.AGGRAVATE, new Profile(0xCD88FF, 1.19f, 2.85f, 0.35f, 0.31f)),
            Map.entry(Kind.SPREAD, new Profile(0x80DF47, 1.16f, 2.8f, 0.38f, 0.32f)),
            Map.entry(Kind.BLOOM_START, new Profile(0x88E861, 0.98f, 2.40f, 0.35f, 0.30f)),
            Map.entry(Kind.SHIELD_HIT, new Profile(0xEBC865, 0.95f, 2.30f, 0.24f, 0.21f))
    );

    private static final Map<ZoneKey, Ambient> ZONES = new HashMap<>();
    private static final Map<UUID, Ambient> SHARD_SOUNDS = new HashMap<>();
    private static final List<Entity> TRACKED = new ArrayList<>();
    private static ClientLevel world;

    private ReactionClientVisuals() {}

    public static void receive(ReactionVisualPacket packet) {
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null || !packet.dimension().equals(level.dimension().location())) return;
        useLevel(level);
        Vec3 at = packet.position();
        Profile flash = FLASHES.get(packet.kind());
        if (flash != null) {
            String key = "reaction." + packet.kind().name().toLowerCase(java.util.Locale.ROOT);
            var scale = AaapLightExtraBoost.scale(key);
            if (packet.kind() == Kind.SWIRL && packet.color() != 0) {
                scale = AaapLightExtraBoost.scale(key + "." + swirlColorKey(packet.color()), scale);
            }
            AaapTransientLights.spawnCustom(flash.flashSpec(packet.color()), scale, at.x, at.y, at.z,
                    1f, flash.seconds(), flash.fade());
            if (packet.kind() == Kind.BLOOM || packet.kind() == Kind.BURGEON || packet.kind() == Kind.HYPERBLOOM) {
                burst(level, at, packet.kind());
            }
            return;
        }

        ZoneKey key = new ZoneKey(packet.kind(), packet.key());
        if (packet.expires() <= level.getGameTime() || packet.duration() <= 0) {
            removeZone(key);
            return;
        }
        if (ZONES.size() >= 192 && !ZONES.containsKey(key)) {
            ZoneKey oldest = ZONES.entrySet().stream().min(
                    java.util.Comparator.comparingLong(entry -> entry.getValue().expires)).orElseThrow().getKey();
            removeZone(oldest);
        }
        Ambient zone = ZONES.computeIfAbsent(key, ignored -> new Ambient());
        zone.position = at;
        zone.entityId = packet.entityId();
        zone.expires = packet.expires();
        zone.duration = packet.duration();
        zone.radius = Mth.clamp(packet.radius(), 0.25f, 12f);
    }

    @SubscribeEvent
    public static void tick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        Minecraft minecraft = Minecraft.getInstance();
        ClientLevel level = minecraft.level;
        useLevel(level);
        if (level == null || minecraft.player == null || minecraft.isPaused()) return;

        Vec3 listener = minecraft.player.position();
        long now = level.getGameTime();
        TRACKED.clear();
        var audibleShards = new HashSet<UUID>();
        for (Entity entity : level.entitiesForRendering()) {
            if (entity.isRemoved() || entity.distanceToSqr(listener) > 64.0 * 64.0) continue;
            if (entity instanceof DendroCoreEntity core) {
                TRACKED.add(core);
                coreParticles(level, core, now);
            } else if (entity instanceof ItemEntity shard
                    && CrystallizeShardDrop.isShard(shard.getItem()) && !CrystallizeShardDrop.expired(shard)) {
                TRACKED.add(shard);
                if (entity.distanceToSqr(listener) <= 32.0 * 32.0) {
                    CrystallizeShardClientVisuals.particles(level, shard);
                }
                if (entity.distanceToSqr(listener) <= 18.0 * 18.0) {
                    UUID id = shard.getUUID();
                    audibleShards.add(id);
                    Ambient ambience = SHARD_SOUNDS.computeIfAbsent(id, ignored -> new Ambient());
                    ambience.position = shard.position().add(0.0, CrystallizeShardDrop.visualCenter(shard, 0f), 0.0);
                    ambience.gain = 0.22f * CrystallizeShardDrop.ambientFraction(shard);
                    ambience.play(SoundEvents.AMETHYST_BLOCK_RESONATE, 1.28f);
                }
            } else if (entity instanceof LivingEntity living && living.isAlive()
                    && ClientCombatBars.shield(living.getId()) != null) {
                TRACKED.add(living);
            }
        }

        SHARD_SOUNDS.entrySet().removeIf(entry -> {
            if (audibleShards.contains(entry.getKey())) return false;
            entry.getValue().stop();
            return true;
        });

        Iterator<Map.Entry<ZoneKey, Ambient>> iter = ZONES.entrySet().iterator();
        while (iter.hasNext()) {
            var entry = iter.next();
            Ambient zone = entry.getValue();
            Kind kind = entry.getKey().kind();
            if (!zone.available(level, kind, now)) {
                zone.stop();
                iter.remove();
                continue;
            }
            zone.position = zone.at(level, 1f);
            float fade = zone.fade(now);
            if (zone.position.distanceToSqr(listener) <= 18.0 * 18.0) {
                float crowd = nearbySoundDensity(zone, now);
                zone.gain = (kind == Kind.ELECTRO_WATER ? 0.92f : 0.75f) * fade / crowd;
                zone.play(SoundEvents.FURNACE_FIRE_CRACKLE, kind == Kind.ELECTRO_WATER ? 1.41f : 1.72f);
            } else {
                zone.stop();
            }
            if (kind == Kind.ELECTRO_ENTITY && (now + entry.getKey().id()) % 3L == 0L
                    && zone.position.distanceToSqr(listener) < 32.0 * 32.0) {
                electroParticles(level, zone.position, zone.radius, fade);
            }
        }
    }

    public static void collect(List<AaapLightRegistry.Light> lights, ClientLevel level, Vec3 camera, float partial) {
        if (level != world) return;
        double now = level.getGameTime() + partial;
        for (Entity entity : TRACKED) {
            if (entity.isRemoved() || entity.distanceToSqr(camera) > 64.0 * 64.0) continue;
            Vec3 at = interpolate(entity, partial);
            if (entity instanceof DendroCoreEntity core) {
                Profile profile = core.isHoming() ? MISSILE : CORE;
                float fade = tail(core.lifeFraction(partial), core.isHoming() ? 0.30f : 0.25f);
                add(lights, core.isHoming() ? "ambient.missile" : "ambient.core",
                        profile, at.add(0.0, core.visualHeight(partial), 0.0), 0, fade, 1f);
            } else if (entity instanceof ItemEntity shard && CrystallizeShardDrop.isShard(shard.getItem())) {
                float fade = CrystallizeShardDrop.lightFraction(shard, partial);
                add(lights, "ambient.shard", SHARD, at.add(0.0, CrystallizeShardDrop.visualCenter(shard, partial), 0.0),
                        CrystallizeShardDrop.color(shard.getItem()), fade, 1f);
            } else if (entity instanceof LivingEntity living && living.isAlive() && !living.isInvisible()) {
                var shield = ClientCombatBars.shield(entity.getId());
                if (shield == null) continue;
                var layer = shield.entries().stream()
                        .filter(entry -> entry.amount() > 0f)
                        .max(java.util.Comparator.comparingDouble(entry -> entry.amount()))
                        .orElse(null);
                if (layer != null) {
                    double elapsed = shield.visualElapsed(now);
                    float fade = layer.ticksLeft() < 0 ? 1f : tail(
                            (float) ((layer.ticksLeft() - elapsed) / Math.max(1, layer.durationTicks())), 0.25f);
                    int color = layer.element() == null ? 0xE6D6B5 : ElementHudRenderer.elementColor(layer.element());
                    add(lights, "ambient.shield", SHIELD, at.add(0.0, living.getBbHeight() * 0.5, 0.0), color, fade,
                            Mth.clamp(living.getBbWidth(), 0.65f, 1.30f));
                }
            }
        }

        for (var entry : ZONES.entrySet()) {
            Ambient zone = entry.getValue();
            Kind kind = entry.getKey().kind();
            if (!zone.available(level, kind, level.getGameTime())) continue;
            boolean water = kind == Kind.ELECTRO_WATER;
            add(lights, water ? "ambient.electro_water" : "ambient.electro_entity",
                    ELECTRIC, zone.at(level, partial), 0, zone.fade(now),
                    water ? Mth.clamp(zone.radius / 1.9f, 0.45f, 1.05f) : 0.85f);
        }
    }

    @SubscribeEvent
    public static void unload(LevelEvent.Unload event) {
        if (event.getLevel() == world) useLevel(null);
    }

    private static void useLevel(ClientLevel level) {
        if (level == world) return;
        ZONES.values().forEach(Ambient::stop);
        SHARD_SOUNDS.values().forEach(Ambient::stop);
        ZONES.clear();
        SHARD_SOUNDS.clear();
        TRACKED.clear();
        AaapTransientLights.clear();
        AaapLightRegistry.clear();
        world = level;
    }

    private static void removeZone(ZoneKey key) {
        Ambient removed = ZONES.remove(key);
        if (removed != null) removed.stop();
    }

    private static void add(List<AaapLightRegistry.Light> lights, String key, Profile spec, Vec3 at,
                            int override, float fade, float radiusScale) {
        if (fade <= 0f) return;
        var scale = AaapLightExtraBoost.scale(key);
        int rgb = override == 0 ? spec.color() : override;
        lights.add(new AaapLightRegistry.Light(at.x, at.y, at.z,
                spec.radius() * radiusScale * AaapLightExtraBoost.worldRadius() * scale.radius()
                        * (0.70f + 0.30f * fade), 0f,
                red(rgb), green(rgb), blue(rgb), spec.intensity() * fade
                        * AaapLightExtraBoost.worldIntensity() * scale.intensity()));
    }

    private static float nearbySoundDensity(Ambient zone, long now) {
        float neighbors = 0f;
        for (Ambient other : ZONES.values()) {
            if (other == zone || other.expires <= now) continue;
            double distance = other.position.distanceToSqr(zone.position);
            if (distance < 36.0) neighbors += (float) (1.0 - distance / 36.0) * other.fade(now);
        }
        return (float) Math.sqrt(1f + neighbors);
    }

    private static String swirlColorKey(int rgb) {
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

    private static Vec3 interpolate(Entity entity, float partial) {
        return new Vec3(Mth.lerp(partial, entity.xo, entity.getX()),
                Mth.lerp(partial, entity.yo, entity.getY()), Mth.lerp(partial, entity.zo, entity.getZ()));
    }

    private static float tail(float remaining, float threshold) {
        float t = Mth.clamp(remaining / threshold, 0f, 1f);
        return t * t * (3f - 2f * t);
    }

    private static int count(ClientLevel level, float average) {
        int base = (int) average;
        return base + (level.random.nextFloat() < average - base ? 1 : 0);
    }

    private static float red(int rgb) { return ((rgb >>> 16) & 255) / 255f; }
    private static float green(int rgb) { return ((rgb >>> 8) & 255) / 255f; }
    private static float blue(int rgb) { return (rgb & 255) / 255f; }

    private static void coreParticles(ClientLevel level, DendroCoreEntity core, long now) {
        boolean homing = core.isHoming();
        if (!homing && ((now + core.getId()) & 1L) != 0) return;
        float fade = tail(core.lifeFraction(0f), 0.30f);
        int count = count(level, (homing ? 6f : 3f) * fade);
        Vec3 center = core.position().add(0.0, core.visualHeight(0f), 0.0);
        Vec3 previous = interpolate(core, 0f).add(0.0, core.visualHeight(0f), 0.0);
        if (previous.distanceToSqr(center) > 4.0) previous = center;
        float size = (homing ? 0.80f : 0.71f) * (0.5f + 0.5f * fade);
        var green = CrystallizeShardDrop.dust(homing ? 0x8EFF4D : 0x61CC26, size);
        var gold = CrystallizeShardDrop.dust(homing ? 0xE1FF9C : 0xC8FE76, size * 0.78f);

        for (int i = 0; i < count; i++) {
            Vec3 point = homing ? previous.lerp(center, (i + 1.0) / count) : center;
            double angle = level.random.nextDouble() * Math.PI * 2.0;
            double radius = homing ? 0.085 : 0.20 + level.random.nextDouble() * 0.19;
            level.addParticle(i % 3 == 0 ? gold : green, point.x + Math.cos(angle) * radius,
                    point.y + (level.random.nextDouble() - 0.5) * 0.22,
                    point.z + Math.sin(angle) * radius, 0.0, 0.016, 0.0);
        }
    }

    private static void electroParticles(ClientLevel level, Vec3 center, float radius, float fade) {
        int count = count(level, 7f * fade);
        float size = 0.86f * (0.5f + 0.5f * fade);
        var purple = CrystallizeShardDrop.dust(0xB88BFF, size);
        var cyan = CrystallizeShardDrop.dust(0x63DFFF, size * 0.86f);
        double reach = Math.min(4.5, radius * 0.63);
        for (int i = 0; i < count; i++) {
            double angle = level.random.nextDouble() * Math.PI * 2.0;
            double r = reach * Math.sqrt(level.random.nextDouble());
            level.addParticle((i & 1) == 0 ? purple : cyan, center.x + Math.cos(angle) * r,
                    center.y + (level.random.nextDouble() - 0.5) * 0.7,
                    center.z + Math.sin(angle) * r, 0.0, 0.022, 0.0);
        }
        if (level.random.nextFloat() < 0.52f * fade) {
            level.addParticle(new BlockParticleOption(ParticleTypes.BLOCK, Blocks.AMETHYST_BLOCK.defaultBlockState()),
                    center.x, center.y + 0.12, center.z,
                    (level.random.nextDouble() - 0.5) * 0.13, 0.12, (level.random.nextDouble() - 0.5) * 0.13);
            level.addParticle(CrystallizeShardDrop.dust(0xE3BEFF, 0.63f),
                    center.x, center.y + 0.17, center.z, 0, 0.02, 0);
        }
    }

    private static void burst(ClientLevel level, Vec3 at, Kind kind) {
        var random = level.random;
        var foliage = new BlockParticleOption(ParticleTypes.BLOCK, Blocks.AZALEA_LEAVES.defaultBlockState());
        var ember = new BlockParticleOption(ParticleTypes.BLOCK, Blocks.MAGMA_BLOCK.defaultBlockState());
        boolean fire = kind == Kind.BURGEON;
        boolean homing = kind == Kind.HYPERBLOOM;
        int base = fire ? 0xFF672B : homing ? 0xC0F76A : 0x78EA2C;
        int accent = fire ? 0xFFB542 : homing ? 0xA981FF : 0xC6FF64;
        var dust = CrystallizeShardDrop.dust(base, 0.85f);
        var highlight = CrystallizeShardDrop.dust(accent, 0.60f);
        int total = fire ? 49 : 44;

        for (int i = 0; i < total; i++) {
            double angle = random.nextDouble() * Math.PI * 2.0;
            double vertical = random.nextDouble() * 1.2 - 0.23;
            double horizontal = Math.sqrt(Math.max(0.0, 1.0 - vertical * vertical));
            Vec3 direction = new Vec3(Math.cos(angle) * horizontal, vertical, Math.sin(angle) * horizontal);
            Vec3 start = at.add(direction.scale(0.08 + random.nextDouble() * 0.24));
            Vec3 velocity = direction.scale(0.12 + random.nextDouble() * 0.28).add(0.0, 0.07, 0.0);
            ParticleOptions particle = switch (i % 5) {
                case 0, 1 -> fire ? ember : foliage;
                case 2 -> fire ? ParticleTypes.FLAME : homing ? ParticleTypes.ELECTRIC_SPARK : ParticleTypes.COMPOSTER;
                case 3 -> highlight;
                default -> dust;
            };
            level.addParticle(particle, start.x, start.y, start.z, velocity.x, velocity.y, velocity.z);
        }

        for (int i = 0; i < 15; i++) {
            double angle = i * Math.PI * 2.0 / 15.0;
            double x = Math.cos(angle);
            double z = Math.sin(angle);
            level.addParticle(highlight, at.x + x * 0.32, at.y + 0.03, at.z + z * 0.32,
                    x * 0.12, 0.025, z * 0.12);
        }
    }

    private static final class Ambient {
        Vec3 position = Vec3.ZERO;
        int entityId = -1;
        long expires;
        int duration;
        float radius;
        float gain;
        private AmbientSound sound;

        float fade(double now) {
            return tail((float) ((expires - now) / Math.max(1, duration)), 0.30f);
        }

        boolean available(ClientLevel level, Kind kind, long now) {
            if (now >= expires) return false;
            if (kind == Kind.ELECTRO_ENTITY) {
                Entity entity = level.getEntity(entityId);
                return entity instanceof LivingEntity living && living.isAlive() && !living.isRemoved();
            }
            BlockPos cell = BlockPos.containing(position.x, position.y - 0.08, position.z);
            return level.hasChunkAt(cell) && level.getFluidState(cell).is(FluidTags.WATER);
        }

        Vec3 at(ClientLevel level, float partial) {
            Entity entity = entityId < 0 ? null : level.getEntity(entityId);
            return entity == null ? position : interpolate(entity, partial).add(0.0, entity.getBbHeight() * 0.5, 0.0);
        }

        void play(SoundEvent event, float pitch) {
            if (sound != null || gain < 0.005f) return;
            sound = new AmbientSound(this, event, pitch);
            Minecraft.getInstance().getSoundManager().play(sound);
        }

        void stop() {
            if (sound == null) return;
            Minecraft.getInstance().getSoundManager().stop(sound);
            sound = null;
            gain = 0f;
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
