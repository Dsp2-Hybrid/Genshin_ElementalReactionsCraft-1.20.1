package com.dsp2.genshinerc.client.render.vfx.feature.light;

import com.dsp2.genshinerc.client.render.hud.bar.ClientCombatBars;
import com.dsp2.genshinerc.client.render.hud.bar.element.ElementHudRenderer;
import com.dsp2.genshinerc.client.render.vfx.config.VFXConfig;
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

    private static final Profile CORE = new Profile(0x72FF4D, 0.72f, 2.5f, 0f, 0f);
    private static final Profile MISSILE = new Profile(0xA5FF63, 1.08f, 3.05f, 0f, 0f);
    private static final Profile SHARD = new Profile(0xEBC865, 0.78f, 2.8f, 0f, 0f);
    private static final Profile SHIELD = new Profile(0xEBC865, 0.55f, 3.35f, 0f, 0f);
    private static final Profile ELECTRIC = new Profile(0xAB83FF, 0.78f, 4.6f, 0f, 0f);
    private static final Map<Kind, Profile> FLASHES = Map.of(
            Kind.OVERLOAD, new Profile(0xFF704A, 2.35f, 6.0f, 0.52f, 0.45f),
            Kind.SUPERCONDUCT, new Profile(0xA8CAFF, 1.85f, 4.7f, 0.42f, 0.36f),
            Kind.CRYSTALLIZE, new Profile(0xFFD587, 1.25f, 3.7f, 0.39f, 0.32f),
            Kind.BLOOM, new Profile(0xABFF62, 1.7f, 4.55f, 0.45f, 0.38f),
            Kind.BURGEON, new Profile(0xFF7631, 2.25f, 5.55f, 0.51f, 0.43f),
            Kind.HYPERBLOOM, new Profile(0xD1FF83, 2.5f, 5.2f, 0.46f, 0.40f),
            Kind.BLOCK, new Profile(0xF1D9A2, 0.9f, 2.65f, 0.21f, 0.18f),
            Kind.PARRY, new Profile(0xFFF0AA, 2.2f, 5.1f, 0.36f, 0.31f)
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
            AaapTransientLights.spawnCustom(flash.flashSpec(packet.color()), at.x, at.y, at.z,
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
        zone.radius = Mth.clamp(packet.radius(), 0.8f, 12f);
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
            if (zone.position.distanceToSqr(listener) <= 20.0 * 20.0) {
                zone.gain = (kind == Kind.ELECTRO_WATER ? 0.33f : 0.39f) * fade;
                zone.play(SoundEvents.BEEHIVE_WORK, 1.81f);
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
                add(lights, profile, at.add(0.0, core.visualHeight(partial), 0.0), 0, fade, 1f);
            } else if (entity instanceof ItemEntity shard && CrystallizeShardDrop.isShard(shard.getItem())) {
                float fade = CrystallizeShardDrop.lightFraction(shard, partial);
                add(lights, SHARD, at.add(0.0, CrystallizeShardDrop.visualCenter(shard, partial), 0.0),
                        CrystallizeShardDrop.color(shard.getItem()), fade, 1f);
            } else if (entity instanceof LivingEntity living && living.isAlive() && !living.isInvisible()) {
                var shield = ClientCombatBars.shield(entity.getId());
                if (shield == null) continue;
                double elapsed = shield.visualElapsed(now);
                for (var layer : shield.entries()) {
                    if (layer.amount() <= 0f) continue;
                    float fade = layer.ticksLeft() < 0 ? 1f : tail(
                            (float) ((layer.ticksLeft() - elapsed) / Math.max(1, layer.durationTicks())), 0.25f);
                    int color = layer.element() == null ? 0xE6D6B5 : ElementHudRenderer.elementColor(layer.element());
                    add(lights, SHIELD, at.add(0.0, living.getBbHeight() * 0.5, 0.0), color, fade,
                            Mth.clamp(living.getBbWidth(), 0.85f, 1.75f));
                }
            }
        }

        for (var entry : ZONES.entrySet()) {
            Ambient zone = entry.getValue();
            Kind kind = entry.getKey().kind();
            if (!zone.available(level, kind, level.getGameTime())) continue;
            add(lights, ELECTRIC, zone.at(level, partial), 0, zone.fade(now),
                    Mth.clamp(zone.radius / 3.2f, 0.75f, 1.8f));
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

    private static void add(List<AaapLightRegistry.Light> lights, Profile spec, Vec3 at, int override,
                            float fade, float radiusScale) {
        if (fade <= 0f) return;
        var config = VFXConfig.get();
        int rgb = override == 0 ? spec.color() : override;
        lights.add(new AaapLightRegistry.Light(at.x, at.y, at.z,
                spec.radius() * radiusScale * config.aaaLightRadiusScale, 0f,
                red(rgb), green(rgb), blue(rgb), spec.intensity() * fade * config.aaaLightIntensity));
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
    }

    private static void burst(ClientLevel level, Vec3 at, Kind kind) {
        var random = level.random;
        var foliage = new BlockParticleOption(ParticleTypes.BLOCK, Blocks.AZALEA_LEAVES.defaultBlockState());
        int base = kind == Kind.BURGEON ? 0xFF7332 : kind == Kind.HYPERBLOOM ? 0xC5FF79 : 0x82F13F;
        int accent = kind == Kind.BURGEON ? 0xFFD465 : kind == Kind.HYPERBLOOM ? 0xA981FF : 0xD6FF8A;
        var primaryDust = CrystallizeShardDrop.dust(base, 0.92f);
        var accentDust = CrystallizeShardDrop.dust(accent, 0.62f);
        int total = kind == Kind.HYPERBLOOM ? 52 : 48;

        for (int i = 0; i < total; i++) {
            double angle = random.nextDouble() * Math.PI * 2.0;
            double vertical = random.nextDouble() * 1.55 - 0.48;
            double horizontal = Math.sqrt(Math.max(0.0, 1.0 - vertical * vertical));
            Vec3 direction = new Vec3(Math.cos(angle) * horizontal, vertical, Math.sin(angle) * horizontal);
            Vec3 start = at.add(direction.scale(0.035 + random.nextDouble() * 0.14));
            double speed = 0.08 + 0.23 * random.nextDouble();
            ParticleOptions particle = switch (i % 6) {
                case 0, 1 -> switch (kind) {
                    case BURGEON -> ParticleTypes.FLAME;
                    case HYPERBLOOM -> ParticleTypes.ELECTRIC_SPARK;
                    default -> foliage;
                };
                case 2 -> kind == Kind.BURGEON ? ParticleTypes.SMOKE : ParticleTypes.END_ROD;
                case 3 -> accentDust;
                default -> primaryDust;
            };
            Vec3 velocity = direction.scale(speed).add(0.0, 0.045, 0.0);
            level.addParticle(particle, start.x, start.y, start.z, velocity.x, velocity.y, velocity.z);
        }
        if (kind != Kind.BLOOM) {
            level.addParticle(ParticleTypes.FLASH, at.x, at.y, at.z, 0.0, 0.0, 0.0);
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
