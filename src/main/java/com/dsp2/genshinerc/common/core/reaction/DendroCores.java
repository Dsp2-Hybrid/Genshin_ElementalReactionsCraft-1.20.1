package com.dsp2.genshinerc.common.core.reaction;

import com.dsp2.genshinerc.common.config.ServerConfig;
import com.dsp2.genshinerc.common.core.damage.ElementalStats;
import com.dsp2.genshinerc.common.core.element.ElementType;
import com.dsp2.genshinerc.common.registry.ModEntities;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

public final class DendroCores {
    private static final Comparator<DendroCoreEntity> OLDEST_FIRST =
            Comparator.comparingLong(DendroCoreEntity::birthTick).thenComparingInt(Entity::getId);

    private DendroCores() {}

    static boolean spawn(LivingEntity target, @Nullable Entity owner, ElementalStats stats) {
        if (!(target.level() instanceof ServerLevel level)) return false;
        DendroCoreEntity core = new DendroCoreEntity(ModEntities.DENDRO_CORE.get(), level);
        core.setPos(target.getX() + (level.random.nextDouble() - 0.5) * 0.60,
                target.getY() + Math.min(0.65, target.getBbHeight() * 0.5),
                target.getZ() + (level.random.nextDouble() - 0.5) * 0.60);
        core.setOwner(owner == null ? null : owner.getUUID(), stats);
        core.arm();
        if (!level.addFreshEntity(core)) return false;

        var near = new ArrayList<>(nearby(level, core.position(), ServerConfig.CORE_LIMIT_RADIUS.get()));
        near.sort(OLDEST_FIRST);
        int excess = near.size() - Math.max(1, ServerConfig.CORE_MAX.get());
        for (DendroCoreEntity candidate : near) {
            if (excess <= 0) break;
            if (!candidate.isSeed()) continue;
            candidate.detonate(Reaction.BLOOM, null);
            if (!candidate.isSeed()) excess--;
        }
        return true;
    }

    static void detonateNear(LivingEntity target, @Nullable Entity attacker, ElementType element) {
        if (!(target.level() instanceof ServerLevel level)) return;
        Reaction reaction = element == ElementType.ELECTRO ? Reaction.HYPERBLOOM : Reaction.BURGEON;
        for (DendroCoreEntity core : nearby(level, target.position(), ServerConfig.CORE_TRIGGER_RADIUS.get())) {
            core.detonate(reaction, attacker);
        }
    }

    private static List<DendroCoreEntity> nearby(ServerLevel level, Vec3 position, double radius) {
        double radiusSquared = radius * radius;
        return level.getEntitiesOfClass(DendroCoreEntity.class, new AABB(position, position).inflate(radius),
                core -> core.isSeed() && core.position().distanceToSqr(position) <= radiusSquared);
    }
}
