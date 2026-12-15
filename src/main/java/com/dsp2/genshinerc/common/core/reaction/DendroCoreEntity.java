package com.dsp2.genshinerc.common.core.reaction;

import com.dsp2.genshinerc.common.config.ServerConfig;
import com.dsp2.genshinerc.common.core.damage.DamageKind;
import com.dsp2.genshinerc.common.core.damage.ElementalStats;
import com.dsp2.genshinerc.common.core.element.ElementType;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.TraceableEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.network.NetworkHooks;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3f;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

public class DendroCoreEntity extends Entity implements TraceableEntity {
    static final int FLIGHT_TICKS = 80;
    static final double CENTER_HEIGHT = 0.20;
    private static final double IMPACT_RADIUS = 1.25;
    private static final float IMPACT_UNITS = 1.0f;
    private static final EntityDataAccessor<Boolean> HOMING =
            SynchedEntityData.defineId(DendroCoreEntity.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Long> DEADLINE =
            SynchedEntityData.defineId(DendroCoreEntity.class, EntityDataSerializers.LONG);
    private static final EntityDataAccessor<Integer> LIFE_TICKS =
            SynchedEntityData.defineId(DendroCoreEntity.class, EntityDataSerializers.INT);
    private static final long UNARMED = Long.MIN_VALUE;
    private long birth = UNARMED;
    @Nullable private UUID owner;
    private int ownerLevel = 1;
    private double ownerMastery;
    private boolean exploded;
    private int triggerCount;
    private long lastTriggerTick = Long.MIN_VALUE;
    private int randomSeed;
    private int flightAge;
    private int interpolationTicks;
    private Vec3 interpolationTarget = Vec3.ZERO;
    @Nullable private HyperbloomFlight flight;

    public DendroCoreEntity(EntityType<? extends DendroCoreEntity> type, Level level) {
        super(type, level);
        noPhysics = false;
        setNoGravity(false);
    }

    public void setOwner(@Nullable UUID owner, ElementalStats stats) {
        this.owner = owner;
        ownerLevel = Math.max(1, stats.level());
        ownerMastery = Double.isFinite(stats.mastery()) ? Math.max(0.0, stats.mastery()) : 0.0;
        randomSeed = level().random.nextInt();
    }

    @Override
    @Nullable
    public Entity getOwner() {
        if (owner == null || !(level() instanceof ServerLevel server)) return null;
        Entity entity = server.getEntity(owner);
        if (entity == null) entity = server.getServer().getPlayerList().getPlayer(owner);
        return entity != null && entity.level() == server && !entity.isRemoved() ? entity : null;
    }

    public boolean isHoming() {
        return entityData.get(HOMING);
    }

    public int triggerCount() {
        return triggerCount;
    }

    void arm() {
        if (entityData.get(DEADLINE) != UNARMED) return;
        birth = level().getGameTime();
        int duration = Math.max(1, ServerConfig.CORE_FUSE_TICKS.get());
        entityData.set(LIFE_TICKS, duration);
        entityData.set(DEADLINE, birth + duration);
    }

    long birthTick() {
        return birth;
    }

    boolean isSeed() {
        return !isRemoved() && !exploded && !isHoming();
    }

    public float remainingVisualTicks(float partialTick) {
        long deadline = entityData.get(DEADLINE);
        return deadline == UNARMED ? Float.POSITIVE_INFINITY
                : Math.max(0f, (float) (deadline - level().getGameTime()) - partialTick);
    }

    public int initialVisualTicks() {
        return Math.max(1, entityData.get(LIFE_TICKS));
    }

    public float lifeFraction(float partialTick) {
        long deadline = entityData.get(DEADLINE);
        if (deadline == UNARMED) return 1f;
        float left = (float) (deadline - level().getGameTime()) - partialTick;
        return Mth.clamp(left / Math.max(1, entityData.get(LIFE_TICKS)), 0f, 1f);
    }

    public double visualHeight(float partialTick) {
        return CENTER_HEIGHT + 0.05 * Mth.sin((tickCount + partialTick) * 0.2f);
    }

    @Override
    public boolean isPushable() {
        return false;
    }

    @Override
    public boolean canBeCollidedWith() {
        return false;
    }
    public boolean canTrigger() {
        return !isRemoved() && !exploded && !isHoming()
                && level().getGameTime() != lastTriggerTick && triggerCount < 3;
    }

    @Override
    protected void defineSynchedData() {
        entityData.define(HOMING, false);
        entityData.define(DEADLINE, UNARMED);
        entityData.define(LIFE_TICKS, 1);
    }

    @Override
    public Packet<ClientGamePacketListener> getAddEntityPacket() {
        return NetworkHooks.getEntitySpawningPacket(this);
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {
        owner = tag.hasUUID("Owner") ? tag.getUUID("Owner") : null;
        ownerLevel = Math.max(1, tag.getInt("OwnerLevel"));
        double mastery = tag.getDouble("OwnerMastery");
        ownerMastery = Double.isFinite(mastery) ? Math.max(0.0, mastery) : 0.0;
        boolean homing = tag.getBoolean("Homing");
        entityData.set(HOMING, homing);
        noPhysics = homing;
        setNoGravity(homing);
        exploded = !homing && tag.getBoolean("Exploded");
        triggerCount = Math.max(0, tag.getInt("TriggerCount"));
        lastTriggerTick = tag.contains("LastTriggerTick") ? tag.getLong("LastTriggerTick") : Long.MIN_VALUE;
        randomSeed = tag.getInt("RandomSeed");
        int duration = Math.max(1, tag.getInt("LifeTicks"));
        long now = level().getGameTime();
        if (tag.contains("ExpireTick")) {
            birth = tag.getLong("BornTick");
            entityData.set(LIFE_TICKS, duration);
            entityData.set(DEADLINE, tag.getLong("ExpireTick"));
        } else if (homing) {
            birth = now - flightAge;
            entityData.set(LIFE_TICKS, FLIGHT_TICKS);
            entityData.set(DEADLINE, now + Math.max(0, FLIGHT_TICKS - flightAge));
        }
        flight = null;
    }

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {
        if (owner != null) tag.putUUID("Owner", owner);
        tag.putInt("OwnerLevel", ownerLevel);
        tag.putDouble("OwnerMastery", ownerMastery);
        tag.putBoolean("Exploded", exploded);
        tag.putBoolean("Homing", isHoming());
        tag.putInt("TriggerCount", triggerCount);
        tag.putLong("LastTriggerTick", lastTriggerTick);
        tag.putInt("RandomSeed", randomSeed);
        tag.putInt("FlightAge", flightAge);
        if (entityData.get(DEADLINE) != UNARMED) {
            tag.putLong("BornTick", birth);
            tag.putLong("ExpireTick", entityData.get(DEADLINE));
            tag.putInt("LifeTicks", entityData.get(LIFE_TICKS));
        }
    }

    @Override
    public boolean isPickable() {
        return false;
    }

    @Override
    public void lerpTo(double x, double y, double z, float yaw, float pitch, int steps, boolean teleport) {
        if (!level().isClientSide() || teleport || !isHoming()) {
            interpolationTicks = 0;
            super.lerpTo(x, y, z, yaw, pitch, steps, teleport);
            return;
        }
        interpolationTarget = new Vec3(x, y, z);
        interpolationTicks = 2;
    }

    @Override
    public void tick() {
        super.tick();

        if (level().isClientSide()) {
            clientTick();
            return;
        }
        if (exploded) {
            discard();
            return;
        }
        if (!(level() instanceof ServerLevel server)) return;
        arm();
        if (isHoming()) {
            tickHoming(server);
            return;
        }

        if (touchesFire(server)) {
            detonate(Reaction.BURGEON, null);
            return;
        }
        if (server.getGameTime() >= entityData.get(DEADLINE)) {
            detonate(Reaction.BLOOM, null);
            return;
        }

        tickCorePhysics(server);
    }

    private boolean touchesFire(ServerLevel level) {
        AABB box = getBoundingBox().inflate(0.035, 0.08, 0.035);
        BlockPos first = BlockPos.containing(box.minX, box.minY, box.minZ);
        BlockPos last = BlockPos.containing(box.maxX, box.maxY, box.maxZ);
        for (BlockPos pos : BlockPos.betweenClosed(first, last)) {
            if (!level.isLoaded(pos)) continue;
            var state = level.getBlockState(pos);
            if (state.is(BlockTags.FIRE) && box.intersects(new AABB(pos))) return true;
            FluidState fluid = state.getFluidState();
            if (!fluid.is(FluidTags.LAVA)) continue;
            double top = pos.getY() + fluid.getHeight(level, pos);
            if (box.intersects(pos.getX(), pos.getY(), pos.getZ(), pos.getX() + 1.0, top, pos.getZ() + 1.0)) {
                return true;
            }
        }
        return false;
    }

    private static final double CORE_GRAVITY = 0.04D;

    private static final double CORE_AIR_DRAG = 0.98D;

    private static final double CORE_TERMINAL_SPEED = 0.98D;

    private static final double CORE_WATER_OFFSET = 0.035D;

    private static final double CORE_WATER_RISE = 0.22D;

    private static final double CORE_WATER_SEARCH = 0.08D;

    private static final double CORE_WATER_EPSILON = 0.002D;

    private static final double CORE_STOP_EPSILON = 0.0001D;

    private void tickCorePhysics(ServerLevel server) {
        if (isRemoved() || exploded || isHoming()) {
            return;
        }

        if (noPhysics) {
            noPhysics = false;
        }

        if (isNoGravity()) {
            setNoGravity(false);
        }

        Vec3 velocity = getDeltaMovement();

        if (!Double.isFinite(velocity.x)
                || !Double.isFinite(velocity.y)
                || !Double.isFinite(velocity.z)) {
            velocity = Vec3.ZERO;
            setDeltaMovement(velocity);
            hasImpulse = true;
        }

        double vx = velocity.x;
        double vy = velocity.y;
        double vz = velocity.z;

        double waterTarget = findCoreWaterTarget(
                server,
                getY() - CORE_WATER_SEARCH,
                getY() + getBbHeight() - 0.001D
        );

        boolean floating = Double.isFinite(waterTarget);

        if (floating) {
            double difference = waterTarget - getY();

            if (Math.abs(difference) <= CORE_WATER_EPSILON) {
                vy = 0.0D;
            } else {
                vy = Mth.clamp(
                        difference * 0.65D,
                        -0.13D,
                        CORE_WATER_RISE
                );
            }

            vx *= 0.78D;
            vz *= 0.78D;

            fallDistance = 0.0F;
        } else {
            vy = Math.max(
                    vy - CORE_GRAVITY,
                    -CORE_TERMINAL_SPEED
            );

            if (vy < 0.0D) {
                double crossingTarget = findCoreWaterTarget(
                        server,
                        getY() + vy - CORE_WATER_SEARCH,
                        getY()
                );

                if (Double.isFinite(crossingTarget)
                        && crossingTarget <= getY()
                        && crossingTarget >= getY() + vy) {
                    vy = crossingTarget - getY();

                    floating = true;
                    fallDistance = 0.0F;

                    vx *= 0.78D;
                    vz *= 0.78D;
                }
            }
        }

        if (Math.abs(vx) < CORE_STOP_EPSILON) {
            vx = 0.0D;
        }

        if (Math.abs(vz) < CORE_STOP_EPSILON) {
            vz = 0.0D;
        }

        double oldX = getX();
        double oldY = getY();
        double oldZ = getZ();

        setDeltaMovement(
                vx,
                vy,
                vz
        );

        move(
                net.minecraft.world.entity.MoverType.SELF,
                getDeltaMovement()
        );

        if (isRemoved() || exploded || isHoming()) {
            return;
        }

        double movedX = getX() - oldX;
        double movedY = getY() - oldY;
        double movedZ = getZ() - oldZ;

        boolean blockedX = Math.abs(
                movedX - vx
        ) > 0.000001D;

        boolean blockedY = Math.abs(
                movedY - vy
        ) > 0.000001D;

        boolean blockedZ = Math.abs(
                movedZ - vz
        ) > 0.000001D;

        double nextX = blockedX ? 0.0D : vx;
        double nextZ = blockedZ ? 0.0D : vz;

        double nextY;

        if (floating) {
            nextY = 0.0D;

            fallDistance = 0.0F;
        } else if (blockedY || onGround()) {
            nextY = 0.0D;

            fallDistance = 0.0F;
        } else {
            nextY = vy * CORE_AIR_DRAG;
        }

        if (onGround() && !floating) {
            nextX = 0.0D;
            nextZ = 0.0D;
        } else if (!floating) {
            nextX *= CORE_AIR_DRAG;
            nextZ *= CORE_AIR_DRAG;
        }

        if (Math.abs(nextX) < CORE_STOP_EPSILON) {
            nextX = 0.0D;
        }

        if (Math.abs(nextY) < CORE_STOP_EPSILON) {
            nextY = 0.0D;
        }

        if (Math.abs(nextZ) < CORE_STOP_EPSILON) {
            nextZ = 0.0D;
        }

        setDeltaMovement(
                nextX,
                nextY,
                nextZ
        );

        if (Math.abs(movedX) > CORE_STOP_EPSILON
                || Math.abs(movedY) > CORE_STOP_EPSILON
                || Math.abs(movedZ) > CORE_STOP_EPSILON
                || Math.abs(velocity.y - nextY) > 0.01D) {
            hasImpulse = true;
        }
    }

    private double findCoreWaterTarget(
            ServerLevel server,
            double bottom,
            double top
    ) {
        AABB box = getBoundingBox();

        int minX = Mth.floor(box.minX + 0.001D);
        int maxX = Mth.floor(box.maxX - 0.001D);

        int minZ = Mth.floor(box.minZ + 0.001D);
        int maxZ = Mth.floor(box.maxZ - 0.001D);

        int minY = Math.max(
                server.getMinBuildHeight(),
                Mth.floor(bottom)
        );

        int maxY = Math.min(
                server.getMaxBuildHeight() - 1,
                Mth.floor(top)
        );

        if (minY > maxY) {
            return Double.NaN;
        }

        double highest = Double.NEGATIVE_INFINITY;

        BlockPos.MutableBlockPos cursor =
                new BlockPos.MutableBlockPos();

        for (int y = minY; y <= maxY; y++) {
            for (int x = minX; x <= maxX; x++) {
                for (int z = minZ; z <= maxZ; z++) {
                    cursor.set(x, y, z);

                    if (!server.isLoaded(cursor)) {
                        continue;
                    }

                    FluidState fluid =
                            server.getFluidState(cursor);

                    if (!fluid.is(FluidTags.WATER)) {
                        continue;
                    }

                    double fluidTop =
                            y + fluid.getHeight(
                                    server,
                                    cursor
                            );

                    if (fluidTop <= bottom + 0.000001D) {
                        continue;
                    }

                    double target =
                            fluidTop + CORE_WATER_OFFSET;

                    if (target > highest) {
                        highest = target;
                    }
                }
            }
        }

        return highest == Double.NEGATIVE_INFINITY
                ? Double.NaN
                : highest;
    }

    private void clientTick() {
        if (!isHoming() || interpolationTicks <= 0) return;
        Vec3 position = position().lerp(interpolationTarget, 1.0 / interpolationTicks);
        setPos(position.x, position.y, position.z);
        interpolationTicks--;
    }

    private Vec3 center() {
        return position().add(0.0, CENTER_HEIGHT, 0.0);
    }

    private void setCenter(Vec3 point) {
        setPos(point.x, point.y - CENTER_HEIGHT, point.z);
    }

    private void tickHoming(ServerLevel server) {
        Vec3 origin = center();
        Entity attacker = getOwner();
        if (flightAge >= FLIGHT_TICKS || server.getGameTime() >= entityData.get(DEADLINE)) {
            impact(server, origin, attacker);
            return;
        }

        if (flight == null) flight = new HyperbloomFlight(randomSeed, origin);
        Vec3 destination = flight.next(server, origin, attacker, owner, flightAge,
                ServerConfig.HYPERBLOOM_RANGE.get());
        HyperbloomFlight.Hit hit = HyperbloomFlight.firstHit(server, origin, destination, attacker, owner);
        if (hit != null) {
            setCenter(hit.location());
            impact(server, hit.location(), attacker);
            return;
        }

        setDeltaMovement(destination.subtract(origin));
        setCenter(destination);
        hasImpulse = true;

        flightAge++;
        if (flightAge >= FLIGHT_TICKS) impact(server, destination, attacker);
    }

    private void impact(ServerLevel server, Vec3 point, @Nullable Entity attacker) {
        if (exploded || isRemoved()) return;
        exploded = true;
        discard();
        ElementalStats stats = new ElementalStats(ownerLevel, ownerMastery);
        AABB bounds = new AABB(point, point).inflate(IMPACT_RADIUS);

        WorldReactionProbe.sphere(server, point, IMPACT_RADIUS, attacker, ElementType.DENDRO, IMPACT_UNITS);

        for (LivingEntity target : server.getEntitiesOfClass(LivingEntity.class, bounds,
                entity -> HyperbloomFlight.validTarget(entity, attacker, owner)
                        && intersectsSphere(entity.getBoundingBox(), point, IMPACT_RADIUS))) {
            Vec3 closest = closestPoint(target.getBoundingBox(), point);
            if (!HyperbloomFlight.clearSight(server, this, point, closest)) continue;

            ElementReactions.triggerProbe(target, attacker, ElementType.DENDRO, IMPACT_UNITS);
            if (target.isAlive()) ReactionDamage.dealHyperbloom(target, attacker, this, stats);
            ReactionText.send(target, Reaction.HYPERBLOOM, ElementType.ELECTRO, ElementType.DENDRO);
        }

        ReactionParticles.spawnHyperbloomImpact(server, point);
        ReactionSoundEvents.playHyperbloomImpact(server, BlockPos.containing(point));
    }

    private static boolean intersectsSphere(AABB box, Vec3 point, double radius) {
        return closestPoint(box, point).distanceToSqr(point) <= radius * radius;
    }

    private static Vec3 closestPoint(AABB box, Vec3 point) {
        return new Vec3(
                Math.max(box.minX, Math.min(box.maxX, point.x)),
                Math.max(box.minY, Math.min(box.maxY, point.y)),
                Math.max(box.minZ, Math.min(box.maxZ, point.z)));
    }

    public void detonate(Reaction reaction, @Nullable Entity detonator) {
        if (exploded || isHoming() || isRemoved() || !(level() instanceof ServerLevel server)) return;
        if (reaction == Reaction.HYPERBLOOM || reaction == Reaction.BURGEON) {
            if (!canTrigger()) return;
            triggerCount++;
            lastTriggerTick = level().getGameTime();
        }

        if (reaction == Reaction.HYPERBLOOM) {
            if (detonator != null) setOwner(detonator.getUUID(), ElementalStats.of(detonator));
            entityData.set(HOMING, true);
            noPhysics = true;
            setNoGravity(true);
            setOnGround(false);
            fallDistance = 0.0F;
            flightAge = 0;
            entityData.set(LIFE_TICKS, FLIGHT_TICKS);
            entityData.set(DEADLINE, server.getGameTime() + FLIGHT_TICKS);
            flight = new HyperbloomFlight(randomSeed, center());
            setDeltaMovement(Vec3.ZERO);
            hasImpulse = true;
            ReactionSoundEvents.playHyperbloomTrigger(server, blockPosition());
            ReactionParticles.spawnHyperbloomTrigger(server, center());
            return;
        }

        exploded = true;
        Entity attacker = detonator == null ? getOwner() : detonator;
        ElementalStats stats = detonator == null
                ? new ElementalStats(ownerLevel, ownerMastery) : ElementalStats.of(detonator);
        discard();
        double radius = ServerConfig.CORE_BLAST_RADIUS.get();
        ElementType probeElement = reaction == Reaction.BURGEON ? ElementType.PYRO : ElementType.DENDRO;
        float probeUnits = reaction == Reaction.BURGEON ? WorldReactionProbe.PYRO_BURST_UNITS : IMPACT_UNITS;
        List<LivingEntity> targets = new ArrayList<>(ReactionTargets.nearbyEnemies(this, attacker, radius));
        if (attacker instanceof Player player && player.level() == server && player.distanceToSqr(this) <= radius * radius
                && !targets.contains(player)) {
            targets.add(player);
        }

        for (LivingEntity target : targets) {
            ReactionDamage.dealCore(target, attacker, this, reaction, stats);
            if (reaction == Reaction.BURGEON) ReactionText.send(target, reaction, ElementType.PYRO, ElementType.DENDRO);
        }

        if (reaction == Reaction.BURGEON) {
            ReactionSoundEvents.playBurgeonTrigger(server, blockPosition());
            ReactionParticles.spawnBurgeonTrigger(server, position());
            ReactionSoundEvents.playBurgeonBurst(server, blockPosition());
            ReactionParticles.spawnBurgeonBurst(server, position());
        } else {
            ReactionSoundEvents.playBloomBurst(server, blockPosition());
            ReactionParticles.spawnBloomBurst(server, position());
        }
        WorldReactionProbe.sphere(server, center(), radius, attacker, probeElement, probeUnits);
    }
}
