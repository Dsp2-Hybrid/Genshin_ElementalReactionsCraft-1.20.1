package com.dsp2.genshinerc.common.core.reaction;

import com.dsp2.genshinerc.common.config.ServerConfig;
import com.dsp2.genshinerc.common.core.damage.ElementalStats;
import com.dsp2.genshinerc.common.core.element.ElementAuraManager;
import com.dsp2.genshinerc.common.network.base.element.ReactionVisualPacket;
import com.dsp2.genshinerc.common.network.base.element.ReactionVisualPacket.Kind;
import com.dsp2.genshinerc.common.core.element.ElementType;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3f;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;

public final class WorldElementFields {
    private static final double WATER_RADIUS = 2.5;
    private static final long WATER_DURATION = 60L;
    private static final long WATER_PERIOD = 20L;
    private static final Map<ServerLevel, Map<BlockPos, WaterCell>> WATER = new WeakHashMap<>();
    private static final class WaterCell {
        @Nullable UUID owner;
        ElementalStats stats = ElementalStats.NONE;
        long expires;
        long nextPulse;
        long lastSeed = Long.MIN_VALUE;
        boolean visualSeed;
        long nextVisual;
    }

    private WorldElementFields() {}

    static void reset() {
        WATER.clear();
    }

    public static void startElectroWaterZone(ServerLevel level, BlockPos pos, @Nullable Entity attacker) {
        if (!hasWater(level, pos)) return;
        long now = level.getGameTime();
        BlockPos seed = pos.immutable();
        Map<BlockPos, WaterCell> cells = WATER.computeIfAbsent(level, ignored -> new HashMap<>());
        WaterCell existing = cells.get(seed);
        if (existing != null && existing.lastSeed + 5L > now) return;
        UUID owner = attacker == null ? null : attacker.getUUID();
        ElementalStats stats = ElementalStats.of(attacker);
        ArrayDeque<BlockPos> open = new ArrayDeque<>();
        Set<BlockPos> seen = new HashSet<>();
        open.add(seed);
        seen.add(seed);

        while (!open.isEmpty()) {
            BlockPos at = open.removeFirst();
            WaterCell cell = cells.computeIfAbsent(at, ignored -> new WaterCell());
            boolean live = cell.expires > now;
            if (!live) cell.nextPulse = now;
            if (owner != null || !live) {
                cell.owner = owner;
                cell.stats = stats;
            }
            cell.expires = now + WATER_DURATION;
            if (at.equals(seed)) cell.lastSeed = now;

            for (Direction direction : Direction.values()) {
                BlockPos next = at.relative(direction);
                if (seed.distSqr(next) <= WATER_RADIUS * WATER_RADIUS && seen.add(next) && hasWater(level, next)) {
                    open.addLast(next);
                }
            }
        }

        WaterCell primary = cells.get(seed);
        if (!primary.visualSeed) {
            boolean sharesSource = cells.entrySet().stream().anyMatch(entry -> entry.getValue().visualSeed
                    && entry.getValue().expires > now && seed.distSqr(entry.getKey()) <= 6.25);
            if (!sharesSource) primary.visualSeed = true;
        }
        if (primary.visualSeed && now >= primary.nextVisual) {
            syncVisual(level, seed, primary, primary.expires);
            primary.nextVisual = now + 10L;
        }
    }

    public static void tick() {
        for (var world : new ArrayList<>(WATER.entrySet())) {
            ServerLevel level = world.getKey();
            if (level == null) continue;
            Map<BlockPos, WaterCell> cells = world.getValue();
            long now = level.getGameTime();
            Set<LivingEntity> hitThisTick = new HashSet<>();

            for (var entry : new ArrayList<>(cells.entrySet())) {
                BlockPos pos = entry.getKey();
                WaterCell cell = entry.getValue();
                if (now >= cell.expires || !hasWater(level, pos)) {
                    if (cell.visualSeed && now < cell.expires) syncVisual(level, pos, cell, now);
                    cells.remove(pos, cell);
                    continue;
                }

                double height = level.getFluidState(pos).getHeight(level, pos);
                if (height <= 0.0) continue;
                if (cell.visualSeed && now >= cell.nextVisual) {
                    syncVisual(level, pos, cell, cell.expires);
                    cell.nextVisual = now + 10L;
                }
                if (((now + pos.asLong()) & 3L) == 0L) emit(level, pos, height, cell.expires - now);
                if (now < cell.nextPulse) continue;
                cell.nextPulse = now + WATER_PERIOD;

                AABB contact = new AABB(pos.getX(), pos.getY(), pos.getZ(),
                        pos.getX() + 1.0, pos.getY() + height, pos.getZ() + 1.0).inflate(0.025, 0.085, 0.025);
                AABB nearby = contact.inflate(0.45, 0.30, 0.45);
                Entity owner = cell.owner == null ? null : level.getEntity(cell.owner);
                for (LivingEntity target : level.getEntitiesOfClass(LivingEntity.class, nearby,
                        entity -> entity.isAlive() && !entity.isSpectator()
                                && (contact.intersects(entity.getBoundingBox())
                                    || ElementAuraManager.hasAura(entity, ElementType.HYDRO)))) {
                    if (!hitThisTick.add(target)) continue;
                    ReactionDamage.dealElectroCharged(target, owner, cell.stats, cell.owner == null);
                }
            }

            if (cells.isEmpty()) WATER.remove(level, cells);
        }
    }

    private static boolean hasWater(ServerLevel level, BlockPos pos) {
        return !level.isOutsideBuildHeight(pos) && level.isLoaded(pos)
                && level.getFluidState(pos).is(FluidTags.WATER);
    }

    private static void syncVisual(ServerLevel level, BlockPos pos, WaterCell cell, long expires) {
        double height = level.getFluidState(pos).getHeight(level, pos);
        double aboveSurface = Math.max(0.06, height + 0.035);
        Vec3 at = Vec3.atBottomCenterOf(pos).add(0.0, aboveSurface, 0.0);
        ReactionVisualPacket.ambient(level, Kind.ELECTRO_WATER, at, -1, pos.asLong(),
                expires, (int) WATER_DURATION, (float) WATER_RADIUS);
    }

    private static void emit(ServerLevel level, BlockPos pos, double height, long remaining) {
        float life = Math.max(0f, Math.min(1f, remaining / (WATER_DURATION * 0.30f)));
        float fade = life * life * (3f - 2f * life);
        if (level.random.nextFloat() >= fade) return;
        float size = 0.5f + 0.5f * fade;
        double x = pos.getX() + 0.13 + level.random.nextDouble() * 0.74;
        double y = pos.getY() + height + 0.025;
        double z = pos.getZ() + 0.13 + level.random.nextDouble() * 0.74;
        boolean electro = level.random.nextBoolean();
        level.sendParticles(dust(electro ? 0xCC66FF : 0x27C8FF, (electro ? 0.83f : 0.70f) * size),
                x, y, z, 1 + (level.random.nextFloat() < fade ? 1 : 0), 0.08, 0.025, 0.08, 0.012);
    }
    public static void applySwirlToWorld(LivingEntity center, @Nullable Entity attacker,
                                         ElementType element, float units, double radius) {
        if (!(center.level() instanceof ServerLevel level)) return;
        swirlProbe(level, center.getBoundingBox().getCenter(), radius, attacker, element, units);
    }

    private static void swirlProbe(ServerLevel level, Vec3 center, double radius, @Nullable Entity attacker,
                                   ElementType element, float units) {
        float environmentUnits = element == ElementType.PYRO
                ? Math.max(WorldReactionProbe.PYRO_BURST_UNITS, units) : Math.max(0.1f, units);
        WorldReactionProbe.sphere(level, center, radius, attacker, element, environmentUnits);
    }

    public static void applyProbeToBlock(ServerLevel level, BlockPos pos, @Nullable Entity attacker,
                                         ElementType element, float units) {
        WorldReactionProbe.applyBlock(level, pos, attacker, element, units);
    }

    public static void applyLightningToWorld(ServerLevel level, Vec3 at, double radius, @Nullable Entity cause) {
        WorldReactionProbe.sphere(level, at, radius, cause, ElementType.ELECTRO, 1.0f);
    }

    @Nullable
    static ElementType sourceElement(BlockState state) {
        if (state.is(BlockTags.FIRE) || state.getFluidState().is(FluidTags.LAVA)) return ElementType.PYRO;
        if (state.getFluidState().is(FluidTags.WATER)) return ElementType.HYDRO;
        if (state.is(Blocks.POWDER_SNOW) || state.is(Blocks.SNOW) || state.is(Blocks.SNOW_BLOCK)) {
            return ElementType.CRYO;
        }
        return null;
    }

    static boolean swirlBlock(ServerLevel level, BlockPos pos, BlockState state,
                              @Nullable Entity attacker, float units) {
        ElementType swirled = sourceElement(state);
        if (swirled == null) return false;
        if (WorldReactionProbe.canModify(level, attacker)
                && (state.is(BlockTags.FIRE) || state.is(Blocks.SNOW) || state.is(Blocks.SNOW_BLOCK))) {
            level.removeBlock(pos, false);
        }

        double radius = Math.min(3.0, ServerConfig.SWIRL_RADIUS.get());
        float spread = Math.max(0.5f, Math.min(ServerConfig.SWIRL_SPREAD_UNITS.get().floatValue(), units));
        Vec3 at = Vec3.atCenterOf(pos);
        ReactionSoundEvents.playSwirl(level, pos, swirled);
        ReactionParticles.spawnSwirlAt(level, at, swirled, radius);

        swirlProbe(level, at, radius, attacker, swirled, spread);
        double radiusSq = radius * radius;
        for (LivingEntity target : level.getEntitiesOfClass(LivingEntity.class,
                new AABB(at, at).inflate(radius),
                e -> e.isAlive() && !e.isSpectator()
                        && e.getBoundingBox().getCenter().distanceToSqr(at) <= radiusSq)) {
            boolean isAttacker = target == attacker;
            if (!isAttacker && !ReactionTargets.isEnemy(attacker, target)) continue;
            double distance = target.getBoundingBox().getCenter().distanceTo(at);
            float falloff = (float) Math.max(0.5, 1.0 - 0.5 * Math.min(1.0, distance / Math.max(0.01, radius)));
            float appliedUnits = spread * falloff;
            if (isAttacker) {
                ElementAuraManager.applyUnits(target, swirled, appliedUnits * 0.5f);
                ReactionParticles.spawnSwirl(target, swirled, Math.min(1.0, radius * 0.35));
                continue;
            }
            ElementReactions.triggerProbeFalloff(target, attacker, swirled, appliedUnits, falloff);
        }
        return true;
    }
    private static DustParticleOptions dust(int rgb, float scale) {
        return new DustParticleOptions(new Vector3f(
                ((rgb >>> 16) & 255) / 255f,
                ((rgb >>> 8) & 255) / 255f,
                (rgb & 255) / 255f), scale);
    }
}
