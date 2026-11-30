package com.dsp2.genshinerc.common.core.reaction;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LightningBolt;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.event.entity.living.LivingAttackEvent;
import net.minecraftforge.event.level.ExplosionEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import com.dsp2.genshinerc.common.core.element.ElementType;
@Mod.EventBusSubscriber(modid = "genshinerc")
public final class ElementalProbeEvents {
    private static final float EXPLOSION_UNITS = 1.5f;
    private static final double LIGHTNING_RADIUS = 2.5;
    private static final double LIGHTNING_BLOCK_RADIUS = 3.0;
    private static final float LIGHTNING_CENTER_UNITS = 1.0f;
    private static final float LIGHTNING_NEAR_UNITS = 0.6f;

    private ElementalProbeEvents() {}

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onExplosion(ExplosionEvent.Detonate event) {
        if (!(event.getLevel() instanceof ServerLevel level)) return;
        Entity owner = event.getExplosion().getIndirectSourceEntity();
        ReactionText.within(new ReactionText.Scope(), () -> {
            for (Entity entity : java.util.List.copyOf(event.getAffectedEntities())) {
                if (entity instanceof DendroCoreEntity core && core.canTrigger()) {
                    core.detonate(Reaction.BURGEON, owner);
                } else if (entity instanceof LivingEntity living && living.isAlive() && !living.isSpectator()) {
                    ElementReactions.triggerProbe(living, owner, ElementType.PYRO, EXPLOSION_UNITS);
                }
            }
            return null;
        });
    }

    @SubscribeEvent
    public static void onLightningJoin(EntityJoinLevelEvent event) {
        if (!(event.getEntity() instanceof LightningBolt bolt) || !(event.getLevel() instanceof ServerLevel level)) return;
        WorldElementFields.applyLightningToWorld(level, bolt.position(), LIGHTNING_BLOCK_RADIUS, bolt.getCause());
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onLightning(LivingAttackEvent event) {
        if (!(event.getSource().getDirectEntity() instanceof LightningBolt bolt)) return;
        if (!(event.getEntity().level() instanceof ServerLevel)) return;

        LivingEntity target = event.getEntity();
        Entity owner = bolt.getCause();
        ReactionText.within(new ReactionText.Scope(), () -> {
        ElementReactions.triggerProbe(target, owner, ElementType.ELECTRO, LIGHTNING_CENTER_UNITS);

        Vec3 center = target.getBoundingBox().getCenter();
        for (LivingEntity nearby : target.level().getEntitiesOfClass(
                LivingEntity.class,
                target.getBoundingBox().inflate(LIGHTNING_RADIUS),
                entity -> entity != target
                        && entity.isAlive()
                        && !entity.isSpectator()
                        && entity.getBoundingBox().getCenter().distanceToSqr(center)
                        <= LIGHTNING_RADIUS * LIGHTNING_RADIUS)) {
            ElementReactions.triggerProbe(nearby, owner, ElementType.ELECTRO, LIGHTNING_NEAR_UNITS);
        }
            return null;
        });
    }
}
