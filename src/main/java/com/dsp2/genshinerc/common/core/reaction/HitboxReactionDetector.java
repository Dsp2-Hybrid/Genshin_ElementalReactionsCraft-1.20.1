package com.dsp2.genshinerc.common.core.reaction;

import com.dsp2.genshinerc.common.core.element.ElementType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import java.util.List;
import java.util.WeakHashMap;

public final class HitboxReactionDetector {
    private HitboxReactionDetector() {}
    private static final WeakHashMap<LivingEntity, ElementType> SWING = new WeakHashMap<>();
    public static void tagNextSwing(LivingEntity a, ElementType e) { if (a != null && e != null) SWING.put(a, e); }
    public static void detectHitbox(LivingEntity attacker, Vec3 start, Vec3 end, double radius) {
        ElementType element = SWING.get(attacker);
        if (!(attacker.level() instanceof net.minecraft.server.level.ServerLevel level)
                || element == null || !Double.isFinite(radius) || radius <= 0.0) return;
        AABB bounds = new AABB(start, end).inflate(radius);
        ReactionText.within(new ReactionText.Scope(), () -> {
            for (LivingEntity target : level.getEntitiesOfClass(LivingEntity.class, bounds,
                    entity -> entity != attacker && entity.isAlive() && !entity.isSpectator())) {
                Vec3 center = target.getBoundingBox().getCenter();
                double reach = radius + 0.5 * Math.max(target.getBbWidth(), target.getBbHeight());
                if (center.distanceToSqr(closest(center, start, end)) <= reach * reach) {
                    ElementReactions.trigger(target, attacker, element, 2.0f);
                }
            }
            return null;
        });
    }

    private static Vec3 closest(Vec3 position, Vec3 start, Vec3 end) {
        Vec3 segment = end.subtract(start);
        double length = segment.lengthSqr();
        if (length <= 1.0e-8) return start;
        double t = Math.max(0.0, Math.min(1.0, position.subtract(start).dot(segment) / length));
        return start.add(segment.scale(t));
    }
    public static void clearSwing(LivingEntity a) { SWING.remove(a); }
    public static ElementType current(LivingEntity a) { return a == null ? null : SWING.get(a); }

}
