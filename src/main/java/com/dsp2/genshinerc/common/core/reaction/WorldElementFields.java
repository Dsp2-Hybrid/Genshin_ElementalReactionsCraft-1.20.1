package com.dsp2.genshinerc.common.core.reaction;

import com.dsp2.genshinerc.common.config.ServerConfig;
import com.dsp2.genshinerc.common.core.damage.ElementalStats;
import com.dsp2.genshinerc.common.core.element.ElementAuraManager;
import com.dsp2.genshinerc.common.network.packet.reaction.ReactionVisualPacket;
import com.dsp2.genshinerc.common.network.packet.reaction.ReactionVisualPacket.Kind;
import com.dsp2.genshinerc.common.core.element.ElementType;
import net.minecraft.core.BlockPos;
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
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.util.Mth;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraftforge.server.ServerLifecycleHooks;
import java.util.*;
import java.util.function.Predicate;

public final class WorldElementFields {
    private static final String DATA_KEY = "genshinerc_electro_water";
    private static final int SLICES = 4;
    private static final int FULL_MASK = 0xFFFF;
    private static final int PERIOD = 20;

    private static final class WaterCell {
        @Nullable UUID owner;
        ElementalStats stats = ElementalStats.NONE;
        long expires;
        long nextPulse;
        int duration;
        int mask;
    }

    private record Visual(BlockPos pos, WaterCell cell, double height) {}

    private static final class WaterData extends SavedData {
        final Map<BlockPos, WaterCell> cells = new HashMap<>();
        final Map<BlockPos, Visual> visuals = new HashMap<>();

        static WaterData load(CompoundTag root) {
            WaterData data = new WaterData();
            ListTag list = root.getList("cells", Tag.TAG_COMPOUND);
            for (int i = 0; i < list.size(); i++) {
                CompoundTag row = list.getCompound(i);
                WaterCell cell = new WaterCell();
                cell.mask = row.getInt("mask") & FULL_MASK;
                if (cell.mask == 0) continue;
                cell.expires = row.getLong("expires");
                cell.nextPulse = row.getLong("pulse");
                cell.duration = Mth.clamp(row.getInt("duration"), 60, 240);
                if (row.hasUUID("owner")) cell.owner = row.getUUID("owner");
                double mastery = row.getDouble("mastery");
                cell.stats = new ElementalStats(Math.max(1, row.getInt("level")),
                        Double.isFinite(mastery) ? Math.max(0.0, mastery) : 0.0);
                data.cells.put(BlockPos.of(row.getLong("pos")), cell);
            }
            return data;
        }

        @Override
        public CompoundTag save(CompoundTag root) {
            ListTag list = new ListTag();
            cells.forEach((pos, cell) -> {
                CompoundTag row = new CompoundTag();
                row.putLong("pos", pos.asLong());
                row.putInt("mask", cell.mask);
                row.putLong("expires", cell.expires);
                row.putLong("pulse", cell.nextPulse);
                row.putInt("duration", cell.duration);
                row.putInt("level", cell.stats.level());
                row.putDouble("mastery", cell.stats.mastery());
                if (cell.owner != null) row.putUUID("owner", cell.owner);
                list.add(row);
            });
            root.put("cells", list);
            return root;
        }
    }

    private WorldElementFields() {}

    static void reset() {}

    private static WaterData data(ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(WaterData::load, WaterData::new, DATA_KEY);
    }

    static int waterMask(ServerLevel level, BlockPos pos, Predicate<AABB> intersects) {
        double height = waterHeight(level, pos);
        if (height <= 0.0) return 0;
        int mask = 0;
        for (int bit = 0; bit < SLICES * SLICES; bit++) {
            if (intersects.test(slice(pos, height, bit))) mask |= 1 << bit;
        }
        return mask;
    }

    private static AABB slice(BlockPos pos, double height, int bit) {
        double x = pos.getX() + (bit % SLICES) / (double) SLICES;
        double z = pos.getZ() + (bit / SLICES) / (double) SLICES;
        return new AABB(x, pos.getY(), z, x + 1.0 / SLICES, pos.getY() + height, z + 1.0 / SLICES);
    }

    public static void startElectroWaterZone(ServerLevel level, BlockPos pos, @Nullable Entity attacker) {
        startElectroWaterZone(level, pos, attacker, 1f, FULL_MASK);
    }

    static void startElectroWaterZone(ServerLevel level, BlockPos pos, @Nullable Entity attacker, float units, int mask) {
        if (mask == 0 || !Float.isFinite(units) || units <= 0f || waterHeight(level, pos) <= 0.0) return;

        long now = level.getGameTime();
        WaterData data = data(level);
        WaterCell cell = data.cells.computeIfAbsent(pos.immutable(), ignored -> new WaterCell());
        boolean live = cell.expires > now;
        int duration = electroDuration(units);
        if (!live) {
            cell.mask = 0;
            cell.nextPulse = now;
        }
        if (!live || now + duration >= cell.expires) {
            cell.owner = attacker == null ? null : attacker.getUUID();
            cell.stats = ElementalStats.of(attacker);
            cell.expires = now + duration;
            cell.duration = duration;
        }
        cell.mask |= mask;
        data.setDirty();
    }

    static int electroDuration(float units) {
        float t = Mth.clamp((units - 1f) / 7f, 0f, 1f);
        return 60 + Math.round(180f * (float) Math.pow(t, 0.72));
    }

    public static void tick() {
        var server = ServerLifecycleHooks.getCurrentServer();
        if (server == null) return;
        for (ServerLevel level : server.getAllLevels()) tick(level, data(level));
    }

    private static void tick(ServerLevel level, WaterData data) {
        long now = level.getGameTime();
        boolean syncVisuals = now % 8L == 0L;
        Map<BlockPos, Visual> visual = syncVisuals ? new HashMap<>() : null;
        Set<LivingEntity> hit = new HashSet<>();
        for (Iterator<Map.Entry<BlockPos, WaterCell>> it = data.cells.entrySet().iterator(); it.hasNext();) {
            var entry = it.next();
            BlockPos pos = entry.getKey();
            WaterCell cell = entry.getValue();
            if (now >= cell.expires) {
                it.remove();
                data.setDirty();
                continue;
            }
            if (!level.isLoaded(pos)) continue;
            double height = waterHeight(level, pos);
            if (height <= 0.0) {
                it.remove();
                data.setDirty();
                continue;
            }

            if (visual != null) {
                BlockPos group = new BlockPos(Math.floorDiv(pos.getX(), 3),
                        Math.floorDiv(pos.getY(), 2), Math.floorDiv(pos.getZ(), 3));
                Visual old = visual.get(group);
                if (old == null || cell.expires > old.cell().expires
                        || (cell.expires == old.cell().expires && pos.asLong() < old.pos().asLong())) {
                    visual.put(group, new Visual(pos, cell, height));
                }
            }
            if (((now + pos.asLong()) & 3L) == 0L) emit(level, pos, height, cell, now);
            if (now < cell.nextPulse) continue;

            cell.nextPulse = now + PERIOD;
            data.setDirty();
            Entity owner = cell.owner == null ? null : level.getEntity(cell.owner);
            AABB broad = new AABB(pos.getX(), pos.getY(), pos.getZ(),
                    pos.getX() + 1.0, pos.getY() + height + 0.085, pos.getZ() + 1.0);
            for (LivingEntity target : level.getEntitiesOfClass(LivingEntity.class, broad,
                    entity -> entity.isAlive() && !entity.isSpectator()
                            && !(entity instanceof net.minecraft.world.entity.decoration.ArmorStand)
                            && (entity instanceof net.minecraft.world.entity.player.Player || ReactionTargets.isEnemy(owner, entity)))) {
                AABB body = target.getBoundingBox();
                boolean contact = hitsSlice(body, pos, height, cell.mask);
                if (!contact && target instanceof net.minecraft.world.entity.player.Player && target.isInWater()
                        && body.minY < pos.getY() + height
                        && body.maxY >= pos.getY() - 0.12) {
                    contact = hitsSlice(body.expandTowards(0, Math.max(0, pos.getY() + height + 0.025 - body.maxY), 0), pos, height, cell.mask);
                }
                if (!contact || !hit.add(target)) continue;
                ReactionDamage.dealWaterField(target);
            }
        }

        if (visual != null) {
            for (var old : data.visuals.entrySet()) {
                if (!visual.containsKey(old.getKey())) syncVisual(level, old.getKey(), old.getValue(), now, 0);
            }
            for (var entry : visual.entrySet()) {
                Visual point = entry.getValue();
                syncVisual(level, entry.getKey(), point, point.cell().expires, point.cell().duration);
            }
            data.visuals.clear();
            data.visuals.putAll(visual);
        }
    }

    private static boolean hitsSlice(AABB target, BlockPos pos, double height, int mask) {
        for (int bit = 0; bit < SLICES * SLICES; bit++) {
            if ((mask & (1 << bit)) != 0 && target.intersects(slice(pos, height, bit).inflate(0.0, 0.085, 0.0))) {
                return true;
            }
        }
        return false;
    }

    private static double waterHeight(ServerLevel level, BlockPos pos) {
        if (level.isOutsideBuildHeight(pos) || !level.isLoaded(pos)) return 0.0;
        var fluid = level.getFluidState(pos);
        return fluid.is(FluidTags.WATER) ? fluid.getHeight(level, pos) : 0.0;
    }

    private static void syncVisual(ServerLevel level, BlockPos group, Visual point, long expires, int duration) {
        int bit = Integer.numberOfTrailingZeros(point.cell().mask);
        AABB patch = slice(point.pos(), point.height(), bit);
        Vec3 at = new Vec3((patch.minX + patch.maxX) * 0.5, patch.maxY + 0.035, (patch.minZ + patch.maxZ) * 0.5);
        float radius = 0.55f + 0.12f * (float) Math.sqrt(Integer.bitCount(point.cell().mask));
        ReactionVisualPacket.ambient(level, Kind.ELECTRO_WATER, at, -1, group.asLong(), expires, duration, radius);
    }

    private static void emit(ServerLevel level, BlockPos pos, double height, WaterCell cell, long now) {
        float life = Mth.clamp((cell.expires - now) / (cell.duration * 0.30f), 0f, 1f);
        float fade = life * life * (3f - 2f * life);
        if (level.random.nextFloat() >= fade) return;
        int selection = level.random.nextInt(Integer.bitCount(cell.mask));
        int bits = cell.mask;
        while (selection-- > 0) bits &= bits - 1;
        AABB patch = slice(pos, height, Integer.numberOfTrailingZeros(bits));
        double x = Mth.lerp(level.random.nextDouble(), patch.minX, patch.maxX);
        double y = patch.maxY + 0.04;
        double z = Mth.lerp(level.random.nextDouble(), patch.minZ, patch.maxZ);
        float size = 0.48f + 0.42f * fade;
        level.sendParticles(dust(level.random.nextBoolean() ? 0xBD76FF : 0x51DBFF, size),
                x, y, z, 1, 0.03, 0.02, 0.03, 0.012);
        if (level.random.nextFloat() < 0.27f * fade) {
            level.sendParticles(ParticleTypes.ELECTRIC_SPARK, x, y + 0.02, z, 1, 0.04, 0.02, 0.04, 0.035);
            level.sendParticles(new net.minecraft.core.particles.BlockParticleOption(
                    ParticleTypes.BLOCK, Blocks.AMETHYST_BLOCK.defaultBlockState()),
                    x, y, z, 0, (level.random.nextDouble() - 0.5) * 0.12, 0.10,
                    (level.random.nextDouble() - 0.5) * 0.12, 1.0);
            level.sendParticles(dust(0xE5BFFF, size * 0.70f), x, y + 0.06, z, 1, 0.02, 0.02, 0.02, 0.006);
        }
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
        ReactionText.at(level, at, Reaction.SWIRL, ElementType.ANEMO, swirled);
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
