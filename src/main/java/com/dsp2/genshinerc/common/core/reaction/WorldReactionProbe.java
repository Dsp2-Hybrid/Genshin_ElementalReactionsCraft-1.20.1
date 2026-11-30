package com.dsp2.genshinerc.common.core.reaction;

import com.dsp2.genshinerc.common.config.ServerConfig;
import com.dsp2.genshinerc.common.core.element.ElementType;
import com.dsp2.genshinerc.common.world.block.EleIceBlock;
import com.dsp2.genshinerc.mixin.core.reaction.CreeperPoweredAccessor;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.PrimedTnt;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseFireBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.BushBlock;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.FireBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.ForgeEventFactory;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Predicate;

public final class WorldReactionProbe {
    public static final float PYRO_BURST_UNITS = 6.7f;

    private static final int MAX_IGNITIONS = 8;
    private static final int MAX_CHAIN_DEPTH = 12;
    private static final ThreadLocal<Integer> CHAIN_DEPTH = ThreadLocal.withInitial(() -> 0);

    public static final class State {
        private int ignited;
        private boolean steam;
        private boolean freeze;
        private boolean crystallize;
        private boolean superconduct;
        private boolean overload;
        private final Set<ElementType> swirled = new HashSet<>();
        private final java.util.Map<BlockPos, Integer> wetSlices = new java.util.HashMap<>();
        private final ReactionText.Scope text;

        public State() {
            this(new ReactionText.Scope());
        }

        public State(ReactionText.Scope text) {
            this.text = java.util.Objects.requireNonNull(text);
        }
    }

    private WorldReactionProbe() {}

    public static void sphere(ServerLevel level, Vec3 center, double radius,
                              @Nullable Entity attacker, ElementType element, float units) {
        if (!Double.isFinite(radius) || radius <= 0.0) return;
        double reach = Math.min(32.0, radius);
        AABB bounds = new AABB(center, center).inflate(reach);
        apply(level, attacker, element, units, bounds, box -> intersectsSphere(box, center, reach), new State());
    }

    public static boolean intersectsSphere(AABB box, Vec3 center, double radius) {
        double x = Mth.clamp(center.x, box.minX, box.maxX) - center.x;
        double y = Mth.clamp(center.y, box.minY, box.maxY) - center.y;
        double z = Mth.clamp(center.z, box.minZ, box.maxZ) - center.z;
        return x * x + y * y + z * z <= radius * radius;
    }

    public static boolean canModify(ServerLevel level, @Nullable Entity attacker) {
        if (attacker == null || attacker.level() != level) {
            return level.getGameRules().getBoolean(GameRules.RULE_MOBGRIEFING);
        }
        return attacker instanceof Player || ForgeEventFactory.getMobGriefingEvent(level, attacker);
    }

    static boolean applyBlock(ServerLevel level, BlockPos pos, @Nullable Entity attacker,
                              ElementType element, float units) {
        if (!level.isLoaded(pos) || !valid(element, units)) return false;
        AABB block = new AABB(pos);
        return apply(level, attacker, element, units, block, block::intersects, new State());
    }

    public static boolean apply(ServerLevel level, @Nullable Entity attacker, ElementType element, float units,
                                AABB bounds, Predicate<AABB> intersects, State effect) {
        if (!valid(element, units)) return false;
        int depth = CHAIN_DEPTH.get();
        if (depth >= MAX_CHAIN_DEPTH) return false;

        CHAIN_DEPTH.set(depth + 1);
        try {
            return ReactionText.within(effect.text, () -> applyVolume(level, attacker, element, units, bounds, intersects, effect));
        } finally {
            if (depth == 0) CHAIN_DEPTH.remove();
            else CHAIN_DEPTH.set(depth);
        }
    }

    private static boolean valid(ElementType element, float units) {
        return element != null && Float.isFinite(units) && units > 0f;
    }

    private static boolean applyVolume(ServerLevel level, @Nullable Entity attacker, ElementType element, float units,
                                       AABB bounds, Predicate<AABB> intersects, State effect) {
        boolean grief = canModify(level, attacker);
        boolean handled = false;
        Vec3 fireBlast = null;
        Vec3 lavaBlast = null;
        List<BlockPos> tnt = new ArrayList<>();
        if (element == ElementType.PYRO) {
            for (net.minecraft.server.level.ServerPlayer player : level.getEntitiesOfClass(
                    net.minecraft.server.level.ServerPlayer.class, bounds,
                    target -> target != attacker && com.dsp2.genshinerc.common.core.element.FrozenControl.active(target))) {
                if (intersects.test(player.getBoundingBox())) {
                    handled |= com.dsp2.genshinerc.common.core.element.FrozenEscape.thaw(player, true);
                }
            }
        }

        BlockPos min = BlockPos.containing(bounds.minX, Math.max(bounds.minY, level.getMinBuildHeight()), bounds.minZ);
        BlockPos max = BlockPos.containing(bounds.maxX, Math.min(bounds.maxY, level.getMaxBuildHeight() - 1), bounds.maxZ);

        if (max.getY() >= min.getY()) {
            for (BlockPos pos : BlockPos.betweenClosed(min, max)) {
                if (!level.isLoaded(pos)) continue;
                BlockState state = level.getBlockState(pos);
                if (state.isAir()) continue;

                boolean fire = state.is(BlockTags.FIRE);
                boolean loose = state.is(Blocks.SNOW) || state.is(Blocks.SNOW_BLOCK);
                boolean powder = state.is(Blocks.POWDER_SNOW);
                var fluid = state.getFluidState();
                boolean water = fluid.is(FluidTags.WATER);
                boolean lava = fluid.is(FluidTags.LAVA);
                boolean fluidTouch = (water || lava) && touchesFluid(level, pos, state, intersects);
                boolean blockTouch = !(state.is(Blocks.WATER) || state.is(Blocks.LAVA))
                        && intersects.test(new AABB(pos));

                if (!fluidTouch && !blockTouch) continue;

                switch (element) {
                    case CRYO, FROZEN -> {
                        if (!grief) break;
                        if (fire && blockTouch && level.removeBlock(pos, false)) {
                            extinguish(level, pos, true);
                            handled = true;
                        } else if (water && fluidTouch && state.is(Blocks.WATER)
                                && ServerConfig.CRYO_FREEZE_BLOCKS.get()) {
                            EleIceBlock.freeze(level, pos, fluid.isSource(), units);
                            if (!effect.freeze) {
                                effect.freeze = true;
                                level.playSound(null, pos, SoundEvents.GLASS_PLACE, SoundSource.BLOCKS,
                                        0.8f, 1.1f + level.random.nextFloat() * 0.2f);
                                ReactionParticles.spawnFreeze(level, Vec3.atCenterOf(pos));
                            }
                            handled = true;
                        }
                    }
                    case PYRO -> {
                        if (water && fluidTouch && attacker instanceof LivingEntity living && living.isUnderWater()) {
                            if (!effect.steam) {
                                effect.steam = true;
                                steam(level, pos);
                            }
                            handled = true;
                            break;
                        }
                        if (!grief || !blockTouch) break;
                        if (loose || powder || vanillaIce(state)) {
                            if (loose || level.dimensionType().ultraWarm()) level.removeBlock(pos, false);
                            else level.setBlockAndUpdate(pos, Blocks.WATER.defaultBlockState());
                            steam(level, pos);
                            handled = true;
                        } else if (state.is(Blocks.TNT)) {
                            if (level.removeBlock(pos, false)) {
                                tnt.add(pos.immutable());
                                handled = true;
                            }
                        } else if (state.getBlock() instanceof EleIceBlock) {
                            EleIceBlock.melt(level, pos);
                            handled = true;
                        } else if (effect.ignited < MAX_IGNITIONS && ignite(level, pos, state, units)) {
                            effect.ignited++;
                            handled = true;
                        }
                    }
                    case HYDRO -> {
                        if (grief && fire && blockTouch && level.removeBlock(pos, false)) {
                            extinguish(level, pos, false);
                            handled = true;
                        }
                    }
                    case ELECTRO -> {
                        if (blockTouch && grief && (loose || powder)) {
                            if (!effect.superconduct) {
                                effect.superconduct = true;
                                ElementReactions.probeSuperconduct(level, attacker, Vec3.atCenterOf(pos));
                            }
                            if (loose) level.removeBlock(pos, false);
                            Vec3 at = Vec3.atCenterOf(pos);
                            level.sendParticles(ParticleTypes.ELECTRIC_SPARK, at.x, at.y, at.z,
                                    14, 0.3, 0.28, 0.3, 0.08);
                            level.playSound(null, pos, SoundEvents.POWDER_SNOW_BREAK, SoundSource.PLAYERS, 0.4f, 0.7f);
                            handled = true;
                        }
                        if (water && fluidTouch) {
                            int mask = WorldElementFields.waterMask(level, pos, intersects);
                            if (mask != 0) {
                                int previous = effect.wetSlices.getOrDefault(pos, 0);
                                int fresh = mask & ~previous;
                                if (fresh != 0) {
                                    effect.wetSlices.put(pos.immutable(), previous | fresh);
                                    WorldElementFields.startElectroWaterZone(level, pos, attacker, units, fresh);
                                }
                                handled = true;
                            }
                        }
                        if (fire && blockTouch) {
                            if (grief) level.removeBlock(pos, false);
                            if (fireBlast == null) fireBlast = Vec3.atCenterOf(pos);
                            handled = true;
                        } else if (lava && fluidTouch) {
                            if (lavaBlast == null) lavaBlast = Vec3.atCenterOf(pos);
                            handled = true;
                        }
                    }
                    case DENDRO -> {
                        if (grief && blockTouch && state.getBlock() instanceof CropBlock crop) {
                            crop.randomTick(state, level, pos, level.random);
                            level.sendParticles(ParticleTypes.HAPPY_VILLAGER,
                                    pos.getX() + 0.5, pos.getY() + 0.6, pos.getZ() + 0.5,
                                    2, 0.2, 0.2, 0.2, 0.01);
                            handled = true;
                        }
                    }
                    case GEO -> {
                        if (grief && blockTouch && (fire || loose) && level.removeBlock(pos, false)) {
                            ElementReactions.probeCrystallize(level, attacker instanceof LivingEntity living ? living : null,
                                    Vec3.atCenterOf(pos), fire ? ElementType.PYRO : ElementType.CRYO);
                            if (fire) extinguish(level, pos, false);
                            if (!effect.crystallize) {
                                effect.crystallize = true;
                                level.sendParticles(ParticleTypes.END_ROD,
                                        pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5,
                                        8, 0.25, 0.25, 0.25, 0.03);
                            }
                            handled = true;
                        }
                    }
                    case ANEMO -> {
                        ElementType source = WorldElementFields.sourceElement(state);
                        if (source != null && ((water || lava) ? fluidTouch : blockTouch)
                                && effect.swirled.add(source)) {
                            handled |= WorldElementFields.swirlBlock(level, pos.immutable(), state, attacker, units);
                        }
                    }
                    default -> {}
                }
            }
        }

        for (BlockPos pos : tnt) {
            double x = pos.getX() + 0.5;
            double y = pos.getY();
            double z = pos.getZ() + 0.5;
            PrimedTnt charge = new PrimedTnt(level, x, y, z, attacker instanceof LivingEntity living ? living : null);
            level.explode(charge, x, y + charge.getBbHeight() * 0.0625, z, 4.0f, Level.ExplosionInteraction.TNT);
        }

        Vec3 blast = fireBlast == null ? lavaBlast : fireBlast;
        if (blast != null && !effect.overload) {
            effect.overload = true;
            ElementReactions.overloadAt(level, attacker instanceof LivingEntity living ? living : null, blast);
        }

        if (element == ElementType.ELECTRO) {
            for (Creeper creeper : level.getEntitiesOfClass(Creeper.class, bounds,
                    entity -> entity != attacker && entity.isAlive() && !entity.isPowered())) {
                if (!intersects.test(creeper.getBoundingBox())) continue;
                chargeCreeper(level, creeper);
                handled = true;
            }
        }

        if (element == ElementType.ELECTRO || element == ElementType.PYRO) {
            Reaction trigger = element == ElementType.ELECTRO ? Reaction.HYPERBLOOM : Reaction.BURGEON;
            AABB candidates = bounds.inflate(0.025);
            for (DendroCoreEntity core : level.getEntitiesOfClass(DendroCoreEntity.class, candidates,
                    entity -> entity != attacker && entity.canTrigger())) {
                if (!intersects.test(core.getBoundingBox().inflate(0.025))) continue;
                core.detonate(trigger, attacker);
                handled = true;
            }
        }
        return handled;
    }

    private static boolean touchesFluid(ServerLevel level, BlockPos pos, BlockState state, Predicate<AABB> intersects) {
        double height = state.getFluidState().getHeight(level, pos);
        if (height <= 0.0) return false;
        return intersects.test(new AABB(pos.getX(), pos.getY(), pos.getZ(),
                pos.getX() + 1.0, pos.getY() + height, pos.getZ() + 1.0));
    }

    public static void chargeCreeper(ServerLevel level, Creeper creeper) {
        if (!creeper.isAlive() || creeper.isPowered()) return;
        creeper.getEntityData().set(CreeperPoweredAccessor.genshinerc$poweredData(), true);
        Vec3 center = creeper.getBoundingBox().getCenter();
        level.sendParticles(ParticleTypes.ELECTRIC_SPARK, center.x, center.y, center.z,
                20, 0.35, 0.45, 0.35, 0.11);
    }

    private static boolean vanillaIce(BlockState state) {
        return state.is(Blocks.ICE) || state.is(Blocks.FROSTED_ICE)
                || state.is(Blocks.PACKED_ICE) || state.is(Blocks.BLUE_ICE);
    }

    private static void steam(ServerLevel level, BlockPos pos) {
        Vec3 at = Vec3.atCenterOf(pos);
        level.playSound(null, pos, SoundEvents.FIRE_EXTINGUISH, SoundSource.BLOCKS, 0.85f, 1.35f);
        level.sendParticles(ParticleTypes.CLOUD, at.x, at.y, at.z, 14, 0.30, 0.25, 0.30, 0.03);
        level.sendParticles(ParticleTypes.SPLASH, at.x, at.y, at.z, 10, 0.24, 0.20, 0.24, 0.03);
    }

    private static void extinguish(ServerLevel level, BlockPos pos, boolean cryo) {
        Vec3 at = Vec3.atCenterOf(pos);
        level.playSound(null, pos, SoundEvents.FIRE_EXTINGUISH, SoundSource.BLOCKS, 0.55f, 1.25f);
        level.sendParticles(ParticleTypes.CLOUD, at.x, at.y, at.z, 8, 0.22, 0.18, 0.22, 0.025);
        level.sendParticles(cryo ? ParticleTypes.SNOWFLAKE : ParticleTypes.SPLASH,
                at.x, at.y, at.z, 8, 0.25, 0.18, 0.25, 0.03);
    }

    private static boolean ignite(ServerLevel level, BlockPos pos, BlockState state, float units) {
        if (!level.getGameRules().getBoolean(GameRules.RULE_DOFIRETICK)) return false;
        int burnOdds = ((FireBlock) Blocks.FIRE).getBurnOdds(state);
        if (burnOdds <= 0) return false;
        float required = 3.5f - burnOdds * 0.025f;
        if (units + 1.0e-4f < required) return false;
        float chance = Mth.clamp(0.2f + (units - required) / 4f, 0.2f, 1f);
        if (chance < 1f && level.random.nextFloat() >= chance) return false;

        if (state.getBlock() instanceof BushBlock
                || (state.canBeReplaced() && !(state.getBlock() instanceof BaseFireBlock))) {
            BlockState fire = BaseFireBlock.getState(level, pos);
            if (fire.canSurvive(level, pos)) return level.setBlockAndUpdate(pos, fire);
        }
        BlockPos above = pos.above();
        if (level.isLoaded(above) && level.getBlockState(above).isAir()
                && BaseFireBlock.canBePlacedAt(level, above, Direction.UP)) {
            return level.setBlockAndUpdate(above, BaseFireBlock.getState(level, above));
        }
        return false;
    }
}
