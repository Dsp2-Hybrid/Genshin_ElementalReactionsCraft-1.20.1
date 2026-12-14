package com.dsp2.genshinerc.common.core.element;

import com.dsp2.genshinerc.GenshinERC;
import com.dsp2.genshinerc.common.config.ServerConfig;
import com.dsp2.genshinerc.common.core.reaction.ElementReactions;
import com.dsp2.genshinerc.common.core.reaction.ElementReactions.NaturalSource;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.WaterAnimal;
import net.minecraft.world.entity.monster.Drowned;
import net.minecraft.world.entity.monster.Guardian;
import net.minecraft.world.entity.monster.MagmaCube;
import net.minecraft.world.entity.monster.Slime;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraftforge.event.entity.living.LivingEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid = GenshinERC.MODID)
public final class NaturalExposure {
    private static final int SWAMP_CHECK_INTERVAL = 40;
    private static final float WATER_CAP = 2.0f;

    private NaturalExposure() {}

    @SubscribeEvent
    public static void onTick(LivingEvent.LivingTickEvent event) {
        LivingEntity entity = event.getEntity();
        if (entity.level().isClientSide() || !entity.isAlive() || entity.isSpectator()) return;

        if (!(entity instanceof Player) && entity.isInLava() && !entity.fireImmune()
                && !entity.isOnFire() && !entity.isInWater()) {
            entity.setSecondsOnFire(15);
        }

        if (!ServerConfig.NATURAL_ENABLED.get()) return;

        int phase = entity.tickCount + entity.getId();
        if (entity instanceof Slime && phase % Math.max(1, ServerConfig.PERIODIC_INTERVAL_TICKS.get()) == 0) {
            periodic(entity);
        }

        Level level = entity.level();
        BlockPos feet = entity.blockPosition();
        BlockPos eye = BlockPos.containing(entity.getEyePosition());
        boolean inWater = entity.isInWater();
        boolean inLava = entity.isInLava();

        if (inWater) {
            supply(
                    entity,
                    NaturalSource.WATER,
                    ElementType.HYDRO,
                    WATER_CAP,
                    ServerConfig.WATER_SECONDS.get(),
                    1
            );

            if (isSwamp(level, feet)) {
                supply(
                        entity,
                        NaturalSource.SWAMP_WATER,
                        ElementType.DENDRO,
                        1f,
                        ServerConfig.SWAMP_WATER_SECONDS.get(),
                        1
                );
            }
        } else if (level.isRainingAt(eye)) {
            supply(entity, NaturalSource.RAIN, ElementType.HYDRO, 1f, ServerConfig.RAIN_SECONDS.get(), 1);
        } else if (snowingAt(level, eye)) {
            supply(entity, NaturalSource.SNOWFALL, ElementType.CRYO, 1f, ServerConfig.SNOW_SECONDS.get(), 1);
        }

        AABB bounds = entity.getBoundingBox().deflate(1.0e-5);
        int contact = blockContact(level, bounds, inLava);
        if ((contact & 1) != 0) {
            supply(entity, NaturalSource.POWDER_SNOW, ElementType.CRYO, 2f,
                    ServerConfig.POWDER_SNOW_SECONDS.get(), 1);
        }
        if (inLava) {
            supply(entity, NaturalSource.LAVA, ElementType.PYRO, 2f, ServerConfig.LAVA_SECONDS.get(), 1);
        } else if ((contact & 4) != 0) {
            supply(entity, NaturalSource.SOUL_FIRE, ElementType.PYRO, 2f,
                    ServerConfig.SOUL_FIRE_SECONDS.get(), 1);
        } else if ((contact & 2) != 0) {
            supply(entity, NaturalSource.FIRE, ElementType.PYRO, 1f, ServerConfig.FIRE_SECONDS.get(), 1);
        }

        if (!inWater && phase % SWAMP_CHECK_INTERVAL == 0) nearSwamp(entity);
    }

    static void supplyHalfWaterRate(LivingEntity entity, NaturalSource source, ElementType type, float cap) {
        if (immune(entity, type)) return;
        float units = WATER_CAP / ticksFor(ServerConfig.WATER_SECONDS.get());
        hold(entity, source, type, cap, units, 2);
    }

    private static void periodic(LivingEntity entity) {
        ElementType element = entity instanceof MagmaCube ? ElementType.PYRO : ElementType.DENDRO;
        if (ElementAuraManager.hasAura(entity, element)) return;
        float rest = ElementReactions.natural(entity, element, GaugeTier.WEAK.units());
        if (rest > 0f) ElementAuraManager.apply(entity, element, rest, ElementGauge.durationTicksFromUnits(rest));
    }

    private static void supply(LivingEntity entity, NaturalSource source, ElementType type, float cap,
                               double seconds, int interval) {
        if (immune(entity, type)) return;
        float units = cap * interval / Math.max(interval, ticksFor(seconds));
        hold(entity, source, type, cap, units, interval);
    }

    private static void hold(
            LivingEntity entity,
            NaturalSource source,
            ElementType type,
            float cap,
            float units,
            int interval
    ) {
        NaturalExposureScheduler.submit(
                entity,
                source,
                type,
                cap,
                units,
                interval
        );
    }

    private static int ticksFor(double seconds) {
        return (int) Math.max(1L, Math.min(Integer.MAX_VALUE, Math.round(seconds * 20.0)));
    }

    private static int blockContact(Level level, AABB bounds, boolean inLava) {
        int mask = 0;
        BlockPos low = BlockPos.containing(bounds.minX, bounds.minY, bounds.minZ);
        BlockPos high = BlockPos.containing(bounds.maxX, bounds.maxY, bounds.maxZ);
        for (BlockPos pos : BlockPos.betweenClosed(low, high)) {
            var state = level.getBlockState(pos);
            if (state.is(Blocks.POWDER_SNOW)) {
                mask |= 1;
            } else if (!inLava && state.is(BlockTags.FIRE)) {
                mask |= state.is(Blocks.SOUL_FIRE) ? 4 : 2;
            }
        }
        return mask;
    }

    private static void nearSwamp(LivingEntity entity) {
        Level level = entity.level();
        double radius = ServerConfig.SWAMP_RADIUS.get();
        double distance = nearestSwamp(level, entity.blockPosition(), radius);
        if (distance < 0.0) return;
        double minimum = ServerConfig.SWAMP_NEAR_MIN_SECONDS.get();
        double maximum = ServerConfig.SWAMP_NEAR_MAX_SECONDS.get();
        double fraction = radius > 0.0 ? Mth.clamp(distance / radius, 0.0, 1.0) : 0.0;
        supply(entity, NaturalSource.NEAR_SWAMP, ElementType.DENDRO, 1f,
                minimum + (maximum - minimum) * fraction, SWAMP_CHECK_INTERVAL);
    }

    private static double nearestSwamp(Level level, BlockPos origin, double radius) {
        if (isSwamp(level, origin)) return 0.0;
        if (radius <= 0.0) return -1.0;
        for (int ring = 1; ring <= 4; ring++) {
            double distance = radius * ring / 4.0;
            for (int i = 0; i < 8; i++) {
                double angle = i * Math.PI / 4.0;
                BlockPos sample = origin.offset((int) Math.round(Math.cos(angle) * distance), 0,
                        (int) Math.round(Math.sin(angle) * distance));
                if (isSwamp(level, sample)) return distance;
            }
        }
        return -1.0;
    }

    private static boolean isSwamp(Level level, BlockPos pos) {
        var biome = level.getBiome(pos);
        return biome.is(Biomes.SWAMP) || biome.is(Biomes.MANGROVE_SWAMP);
    }

    private static boolean snowingAt(Level level, BlockPos pos) {
        return level.isRaining() && level.canSeeSky(pos)
                && level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING, pos).getY() <= pos.getY()
                && level.getBiome(pos).value().getPrecipitationAt(pos) == Biome.Precipitation.SNOW;
    }

    private static boolean immune(LivingEntity entity, ElementType type) {
        return (type == ElementType.PYRO && entity instanceof MagmaCube)
                || (type == ElementType.DENDRO && entity instanceof Slime && !(entity instanceof MagmaCube));
    }
}
