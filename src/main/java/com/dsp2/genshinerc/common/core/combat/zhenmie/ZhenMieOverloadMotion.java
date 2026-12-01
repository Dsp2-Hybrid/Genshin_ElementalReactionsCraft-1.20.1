package com.dsp2.genshinerc.common.core.combat.zhenmie;

import com.dsp2.genshinerc.common.core.combat.shield.ShieldManager;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.ArrayList;
import java.util.Map;
import java.util.WeakHashMap;

@Mod.EventBusSubscriber(modid = "genshinerc")
public final class ZhenMieOverloadMotion {
    private record Hit(Vec3 away, Vec3 before, float ratio) {}
    private static final Map<LivingEntity, Hit> PENDING = new WeakHashMap<>();
    private static final Map<LivingEntity, Long> APPLIED = new WeakHashMap<>();

    private ZhenMieOverloadMotion() {}

    public static void recordDamage(LivingEntity victim, DamageSource source, float damage) {
        if (!ZhenMieManager.hasParalysisSequence(victim) || !ZhenMieImpactAPI.canLaunch(victim)) return;
        long now = victim.level().getGameTime();
        Long applied = APPLIED.get(victim);
        if (applied != null && applied == now) return;
        Vec3 origin = source.getSourcePosition();
        Vec3 away = origin == null ? victim.getLookAngle().scale(-1.0) : victim.position().subtract(origin);
        if (away.horizontalDistanceSqr() < 1.0e-6) away = victim.getLookAngle().scale(-1.0);
        float ratio = Mth.clamp(damage / Math.max(1f, victim.getMaxHealth()) * 2f, 0f, 1f);
        PENDING.put(victim, new Hit(away, victim.getDeltaMovement(), ratio));
    }

    public static void applyReactionVelocity(LivingEntity victim, double x, double y, double z) {
        if (ZhenMieManager.hasParalysisSequence(victim)) {
            if (ShieldManager.protectsFromImpact(victim) || ZhenMieImpactAPI.isImmune(victim)) return;
            PENDING.remove(victim);
            APPLIED.put(victim, victim.level().getGameTime());
        }
        victim.setDeltaMovement(x, y, z);
    }

    @SubscribeEvent
    public static void finishTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || PENDING.isEmpty()) return;
        var hits = new ArrayList<>(PENDING.entrySet().stream().map(e -> Map.entry(e.getKey(), e.getValue())).toList());
        PENDING.clear();

        for (var entry : hits) {
            LivingEntity victim = entry.getKey();
            Hit hit = entry.getValue();
            if (!ZhenMieManager.hasParalysisSequence(victim) || !ZhenMieImpactAPI.canLaunch(victim)) continue;
            Vec3 now = victim.getDeltaMovement();
            if (now.y >= Math.max(0.10, hit.before().y + 0.08)) continue;
            if (ZhenMieImpactAPI.applyExternalLaunch(victim, Mth.lerp(hit.ratio(), 0.36f, 0.69f),
                    Mth.lerp(hit.ratio(), 0.25f, 0.58f), hit.away())) {
                APPLIED.put(victim, victim.level().getGameTime());
            }
        }
    }

    public static void clear() {
        PENDING.clear();
        APPLIED.clear();
    }
}
