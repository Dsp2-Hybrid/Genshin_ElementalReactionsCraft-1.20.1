package com.dsp2.genshinerc.common.core.element;

import com.dsp2.genshinerc.GenshinERC;
import com.dsp2.genshinerc.common.config.ServerConfig;
import com.dsp2.genshinerc.common.core.reaction.ElementReactions.NaturalSource;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.BushBlock;
import net.minecraft.world.level.block.GrowingPlantBlock;
import net.minecraft.world.level.block.SnowLayerBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraftforge.common.IPlantable;
import net.minecraftforge.event.entity.living.LivingEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.Map;
import java.util.WeakHashMap;

@Mod.EventBusSubscriber(modid = GenshinERC.MODID)
public final class NaturalPlantSnowExposure {
    private static final int READY = 200;
    private static final int GAIN = 2;
    private static final int LOSS = 5;
    private static final double EPSILON = 1.0e-5;

    private static final class Contact {
        int time;
        int pulseDelay;

        boolean tick(boolean touching) {
            if (!touching) {
                time = Math.max(0, time - LOSS);
                pulseDelay = 0;
                return false;
            }

            time = Math.min(READY, time + GAIN);
            if (time < READY) return false;
            if (pulseDelay > 0) {
                pulseDelay--;
                return false;
            }
            pulseDelay = 1;
            return true;
        }
    }

    private static final class Exposure {
        final Contact snow = new Contact();
        final Contact plant = new Contact();
    }

    private static final Map<LivingEntity, Exposure> CONTACTS = new WeakHashMap<>();

    private NaturalPlantSnowExposure() {}

    @SubscribeEvent
    public static void onLivingTick(LivingEvent.LivingTickEvent event) {
        LivingEntity entity = event.getEntity();
        if (entity.level().isClientSide()) return;
        if (!ServerConfig.NATURAL_ENABLED.get() || !entity.isAlive() || entity.isSpectator()) {
            CONTACTS.remove(entity);
            return;
        }

        boolean snow = entity.onGround() && standingOnSnow(entity);
        boolean plant = touchingPlant(entity);
        Exposure exposure = CONTACTS.get(entity);
        if (exposure == null) {
            if (!snow && !plant) return;
            exposure = new Exposure();
            CONTACTS.put(entity, exposure);
        }

        if (exposure.snow.tick(snow)) {
            NaturalExposure.supplyHalfWaterRate(entity, NaturalSource.SNOW_SUPPORT, ElementType.CRYO, 0.5f);
        }
        if (exposure.plant.tick(plant)) {
            NaturalExposure.supplyHalfWaterRate(entity, NaturalSource.PLANT, ElementType.DENDRO, 0.8f);
        }
        if (exposure.snow.time == 0 && exposure.plant.time == 0) CONTACTS.remove(entity);
    }

    @SubscribeEvent
    public static void onServerStopped(ServerStoppedEvent event) {
        CONTACTS.clear();
    }

    private static boolean standingOnSnow(LivingEntity entity) {
        Level level = entity.level();
        AABB box = entity.getBoundingBox();
        double feet = box.minY;
        BlockPos low = BlockPos.containing(box.minX + EPSILON, feet - 0.125, box.minZ + EPSILON);
        BlockPos high = BlockPos.containing(box.maxX - EPSILON, feet + EPSILON, box.maxZ - EPSILON);
        CollisionContext context = CollisionContext.of(entity);

        for (BlockPos pos : BlockPos.betweenClosed(low, high)) {
            BlockState state = level.getBlockState(pos);
            if (!state.is(Blocks.SNOW) && !state.is(Blocks.SNOW_BLOCK)) continue;

            var shape = state.getCollisionShape(level, pos, context);
            if (shape.isEmpty()) {
                if (state.is(Blocks.SNOW) && state.getValue(SnowLayerBlock.LAYERS) == 1
                        && Math.abs(feet - pos.getY()) <= 0.034) return true;
                continue;
            }

            for (AABB part : shape.toAabbs()) {
                AABB support = part.move(pos.getX(), pos.getY(), pos.getZ());
                if (Math.abs(feet - support.maxY) <= 0.034
                        && box.minX < support.maxX - EPSILON && box.maxX > support.minX + EPSILON
                        && box.minZ < support.maxZ - EPSILON && box.maxZ > support.minZ + EPSILON) {
                    return true;
                }
            }
        }
        return false;
    }

    private static boolean touchingPlant(LivingEntity entity) {
        Level level = entity.level();
        AABB box = entity.getBoundingBox().deflate(EPSILON);
        BlockPos low = BlockPos.containing(box.minX, box.minY, box.minZ);
        BlockPos high = BlockPos.containing(box.maxX, box.maxY, box.maxZ);

        for (BlockPos pos : BlockPos.betweenClosed(low, high)) {
            BlockState state = level.getBlockState(pos);
            if (!isPlant(state) || !state.getCollisionShape(level, pos).isEmpty()) continue;

            for (AABB part : state.getShape(level, pos).toAabbs()) {
                if (box.intersects(part.move(pos.getX(), pos.getY(), pos.getZ()))) return true;
            }
        }
        return false;
    }

    private static boolean isPlant(BlockState state) {
        var block = state.getBlock();
        return block instanceof IPlantable || block instanceof BushBlock || block instanceof GrowingPlantBlock
                || state.is(BlockTags.FLOWERS) || state.is(Blocks.SUGAR_CANE) || state.is(Blocks.VINE)
                || state.is(Blocks.COCOA) || state.is(Blocks.HANGING_ROOTS) || state.is(Blocks.GLOW_LICHEN)
                || state.is(Blocks.SPORE_BLOSSOM) || state.is(Blocks.PINK_PETALS)
                || state.is(Blocks.NETHER_SPROUTS) || state.is(Blocks.MANGROVE_PROPAGULE)
                || state.is(Blocks.BIG_DRIPLEAF_STEM) || state.is(Blocks.BAMBOO_SAPLING)
                || state.is(Blocks.SMALL_DRIPLEAF) || state.is(Blocks.NETHER_WART);
    }
}
