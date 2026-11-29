package com.dsp2.genshinerc.common.core.reaction;

import com.dsp2.genshinerc.common.config.ServerConfig;
import com.dsp2.genshinerc.common.core.damage.DamageKind;
import com.dsp2.genshinerc.common.core.damage.ElementalStats;
import com.dsp2.genshinerc.common.core.element.ElementType;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.DustParticleOptions;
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
    private static final DustParticleOptions TRAIL = new DustParticleOptions(new Vector3f(0.34f, 0.95f, 0.22f), 0.95f);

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
        noPhysics = true;
        setNoGravity(true);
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
        if (entity != null) return entity;
        return server.getServer().getPlayerList().getPlayer(owner);
    }

    public boolean isHoming() {
        return entityData.get(HOMING);
    }

    public int triggerCount() {
        return triggerCount;
    }

    public boolean canTrigger() {
        return !isRemoved() && !exploded && !isHoming()
                && level().getGameTime() != lastTriggerTick && triggerCount < 3;
    }

    @Override
    protected void defineSynchedData() {
        entityData.define(HOMING, false);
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
        exploded = !homing && tag.getBoolean("Exploded");
        triggerCount = Math.max(0, tag.getInt("TriggerCount"));
        lastTriggerTick = tag.contains("LastTriggerTick") ? tag.getLong("LastTriggerTick") : Long.MIN_VALUE;
        randomSeed = tag.getInt("RandomSeed");
        flightAge = Math.max(0, tag.getInt("FlightAge"));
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
        if (isHoming()) {
            tickHoming(server);
            return;
        }

        var at = server.getBlockState(blockPosition());
        var below = server.getBlockState(blockPosition().below());
        if (at.is(BlockTags.FIRE) || below.is(BlockTags.FIRE)
                || at.getFluidState().is(FluidTags.LAVA) || below.getFluidState().is(FluidTags.LAVA)) {
            detonate(Reaction.BURGEON, null);
            return;
        }
        if (tickCount >= ServerConfig.CORE_FUSE_TICKS.get()) detonate(Reaction.BLOOM, null);
    }

    private void clientTick() {
        if (!isHoming()) return;

        Vec3 oldCenter = center();
        if (interpolationTicks > 0) {
            Vec3 position = position().lerp(interpolationTarget, 1.0 / interpolationTicks);
            setPos(position.x, position.y, position.z);
            interpolationTicks--;
        }
        Vec3 newCenter = center();
        for (int i = 0; i < 7; i++) {
            Vec3 point = oldCenter.lerp(newCenter, (i + 1.0) / 7.0);
            level().addParticle(TRAIL,
                    point.x + (random.nextDouble() - 0.5) * 0.13,
                    point.y + (random.nextDouble() - 0.5) * 0.13,
                    point.z + (random.nextDouble() - 0.5) * 0.13,
                    0.0, 0.0, 0.0);
        }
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
        if (flightAge >= FLIGHT_TICKS) {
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
        ElementalStats stats = new ElementalStats(ownerLevel, ownerMastery);
        AABB bounds = new AABB(point, point).inflate(IMPACT_RADIUS);

        for (BlockPos pos : BlockPos.betweenClosed(
                BlockPos.containing(bounds.minX, bounds.minY, bounds.minZ),
                BlockPos.containing(bounds.maxX, bounds.maxY, bounds.maxZ))) {
            if (!server.hasChunkAt(pos) || !intersectsSphere(new AABB(pos), point, IMPACT_RADIUS)) continue;
            var state = server.getBlockState(pos);
            if (!state.isAir()) ElementBlockProbe.apply(server, pos, state, attacker, ElementType.DENDRO, IMPACT_UNITS);
        }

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
        discard();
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
            setOwner(detonator == null ? null : detonator.getUUID(), ElementalStats.of(detonator));
            entityData.set(HOMING, true);
            flightAge = 0;
            flight = new HyperbloomFlight(randomSeed, center());
            setDeltaMovement(Vec3.ZERO);
            hasImpulse = true;
            ReactionSoundEvents.playHyperbloomTrigger(server, blockPosition());
            ReactionParticles.spawnHyperbloomTrigger(server, center());
            return;
        }

        exploded = true;
        Entity attacker = reaction == Reaction.BLOOM ? getOwner() : detonator;
        ElementalStats stats = reaction == Reaction.BLOOM
                ? new ElementalStats(ownerLevel, ownerMastery) : ElementalStats.of(detonator);
        double radius = ServerConfig.CORE_BLAST_RADIUS.get();
        List<LivingEntity> targets = new ArrayList<>(ReactionTargets.nearbyEnemies(this, attacker, radius));
        if (attacker instanceof Player player && player.level() == server && player.distanceToSqr(this) <= radius * radius
                && !targets.contains(player)) {
            targets.add(player);
        }

        for (LivingEntity target : targets) {
            ReactionDamage.deal(target, attacker, DamageKind.DENDRO, reaction, stats);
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
        discard();
    }
}
