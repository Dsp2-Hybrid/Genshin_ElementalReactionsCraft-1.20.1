package com.dsp2.genshinerc.common.core.reaction;

import com.dsp2.genshinerc.common.config.ServerConfig;
import com.dsp2.genshinerc.common.core.damage.DamageKind;
import com.dsp2.genshinerc.common.core.damage.ElementalStats;
import com.dsp2.genshinerc.common.core.element.ElementAuraManager;
import com.dsp2.genshinerc.common.core.element.ElementType;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.decoration.ArmorStand;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;

final class ElectroChargedTracker {
    private static final float STEP = 0.4f;
    private static final int PERIOD = 20;

    private static final class State {
        UUID source;
        ElementalStats stats = ElementalStats.NONE;
        boolean natural = true;
        long nextTick;
        long nextVisual;
        int visualDuration;
    }

    private static final Map<LivingEntity, State> ACTIVE = new WeakHashMap<>();

    private ElectroChargedTracker() {}

    static void start(LivingEntity target, @Nullable Entity attacker, boolean natural) {
        if (!natural && !coexist(target)) return;
        boolean created = !ACTIVE.containsKey(target);
        State state = ACTIVE.computeIfAbsent(target, ignored -> new State());
        if (created) ReactionSoundEvents.playElectroChargedStart(target);
        if (!natural && attacker != null) {
            state.source = attacker.getUUID();
            state.stats = ElementalStats.of(attacker);
            state.natural = false;
        }
    }

    static void tick() {
        for (LivingEntity target : new ArrayList<>(ACTIVE.keySet())) {
            State state = ACTIVE.get(target);
            if (state == null) continue;
            if (!(target.level() instanceof ServerLevel level) || !target.isAlive()
                if (target.level() instanceof ServerLevel oldLevel && !target.isRemoved()) {
                    ReactionVfx.entityElectro(target, oldLevel.getGameTime(), 0, 0.0);
                }
                ACTIVE.remove(target);
                continue;
            }

            long now = level.getGameTime();
            if (now < state.nextTick) {
                sendVisual(target, state, now);
                continue;
            }
            state.nextTick = now + PERIOD;

            Entity owner = state.source == null ? null : level.getEntity(state.source);
            ElementalStats stats = owner == null ? state.stats : ElementalStats.of(owner);
            double radius = ServerConfig.EC_RADIUS.get();
            var center = target.getBoundingBox().getCenter();

            ElementAuraManager.consume(target, ElementType.HYDRO, STEP, false);
            ElementAuraManager.consume(target, ElementType.ELECTRO, STEP, false);
            sendVisual(target, state, now);
            ReactionDamage.dealElectroCharged(target, owner, stats, state.natural);

            if (radius <= 0.0) continue;
            for (LivingEntity near : level.getEntitiesOfClass(LivingEntity.class,
                    target.getBoundingBox().inflate(radius), entity -> entity != target
                            && entity.isAlive() && !entity.isSpectator() && !(entity instanceof ArmorStand)
                            && entity.getBoundingBox().getCenter().distanceToSqr(center) <= radius * radius
                            && ElementAuraManager.hasAura(entity, ElementType.HYDRO)
                            && !coexist(entity))) {
                ReactionParticles.spawnElectroCharged(near);
                ReactionDamage.dealElectroCharged(near, owner, stats, state.natural);
            }
        }
    }

    static void reset() { ACTIVE.clear(); }

    private static void sendVisual(LivingEntity target, State state, long now) {
        if (now < state.nextVisual || !coexist(target)) return;

        var auras = ElementAuraManager.getAuras(target);
        var hydro = auras.get(ElementType.HYDRO);
        var electro = auras.get(ElementType.ELECTRO);
        float hydroRate = Math.max(0f, hydro.decayPerTick());
        float electroRate = Math.max(0f, electro.decayPerTick());
        int next = (int) Math.max(1L, state.nextTick - now);
        int hydroRemaining = estimate(hydro.amount(), hydroRate, next);
        int electroRemaining = estimate(electro.amount(), electroRate, next);
        int remaining = Math.min(hydroRemaining, electroRemaining);
        state.visualDuration = Math.max(state.visualDuration, remaining);
        ReactionVfx.entityElectro(target, now + remaining, state.visualDuration, ServerConfig.EC_RADIUS.get());
        state.nextVisual = now + 5L;
    }

    private static int estimate(float gauge, float decay, int nextPulse) {
        int maxTicks = Math.min(240, nextPulse + PERIOD * (int) Math.ceil(gauge / STEP));
        for (int elapsed = 1; elapsed <= maxTicks; elapsed++) {
            int pulses = elapsed < nextPulse ? 0 : 1 + (elapsed - nextPulse) / PERIOD;
            if (gauge - decay * elapsed - pulses * STEP <= 0.0001f) return elapsed;
        }
        return maxTicks;
    }
    private static boolean coexist(LivingEntity t) {
        return ElementAuraManager.hasAura(t, ElementType.HYDRO) && ElementAuraManager.hasAura(t, ElementType.ELECTRO);
    }

}
