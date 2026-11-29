package com.dsp2.genshinerc.common.core.element;

import com.dsp2.genshinerc.GenshinERC;
import com.dsp2.genshinerc.common.config.ServerConfig;
import com.dsp2.genshinerc.common.core.reaction.ElementReactions.NaturalSource;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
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
    private static final int PERSIST_INTERVAL = 20;
    private static final String NBT_KEY = "GenshinPlantSnowContact";

    private static final class Contact {
        int time;
        int pulseDelay;
        int persistCounter;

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
            Exposure cached = CONTACTS.remove(entity);
            if (cached != null) saveExposure(entity, cached);
            return;
        }

        boolean snow = entity.onGround() && standingOnSnow(entity);
        boolean plant = touchingPlant(entity);
        Exposure exposure = CONTACTS.get(entity);
        if (exposure == null) {
            if (!snow && !plant) return;
            exposure = loadExposure(entity);
            CONTACTS.put(entity, exposure);
        }

        if (exposure.snow.tick(snow)) {
            NaturalExposure.supplyHalfWaterRate(entity, NaturalSource.SNOW_SUPPORT, ElementType.CRYO, 1.0f);
        }
        if (exposure.plant.tick(plant)) {
            NaturalExposure.supplyHalfWaterRate(entity, NaturalSource.PLANT, ElementType.DENDRO, 1.0f);
        }

        persistIfNeeded(entity, exposure);

        if (exposure.snow.time == 0 && exposure.plant.time == 0) {
            CONTACTS.remove(entity);
            clearNbt(entity);
        }
    }

    @SubscribeEvent
    public static void onServerStopped(ServerStoppedEvent event) {
        for (Map.Entry<LivingEntity, Exposure> entry : CONTACTS.entrySet()) {
            saveExposure(entry.getKey(), entry.getValue());
        }
        CONTACTS.clear();
    }

    private static Exposure loadExposure(LivingEntity entity) {
        Exposure exposure = new Exposure();
        CompoundTag root = entity.getPersistentData();
        if (root.contains(NBT_KEY)) {
            CompoundTag tag = root.getCompound(NBT_KEY);
            readContact(tag, "snow", exposure.snow);
            readContact(tag, "plant", exposure.plant);
        }
        return exposure;
    }

    private static void readContact(CompoundTag root, String name, Contact contact) {
        if (!root.contains(name)) return;
        CompoundTag c = root.getCompound(name);
        contact.time = c.getInt("time");
        contact.pulseDelay = c.getInt("pulseDelay");
        if (contact.time < 0) contact.time = 0;
        if (contact.time > READY) contact.time = READY;
        if (contact.pulseDelay < 0) contact.pulseDelay = 0;
    }

    private static void persistIfNeeded(LivingEntity entity, Exposure exposure) {
        exposure.snow.persistCounter++;
        exposure.plant.persistCounter++;
        if (exposure.snow.persistCounter >= PERSIST_INTERVAL || exposure.plant.persistCounter >= PERSIST_INTERVAL) {
            if (exposure.snow.persistCounter >= PERSIST_INTERVAL) exposure.snow.persistCounter = 0;
            if (exposure.plant.persistCounter >= PERSIST_INTERVAL) exposure.plant.persistCounter = 0;
            saveExposure(entity, exposure);
        }
    }

    private static void saveExposure(LivingEntity entity, Exposure exposure) {
        if (entity.isRemoved()) return;
        CompoundTag root = entity.getPersistentData();
        CompoundTag tag = new CompoundTag();
        writeContact(tag, "snow", exposure.snow);
        writeContact(tag, "plant", exposure.plant);
        root.put(NBT_KEY, tag);
    }

    private static void writeContact(CompoundTag root, String name, Contact contact) {
        CompoundTag c = new CompoundTag();
        c.putInt("time", contact.time);
        c.putInt("pulseDelay", contact.pulseDelay);
        root.put(name, c);
    }

    private static void clearNbt(LivingEntity entity) {
        entity.getPersistentData().remove(NBT_KEY);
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