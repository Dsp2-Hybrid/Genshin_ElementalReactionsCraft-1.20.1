package com.dsp2.genshinerc.common.core.reaction;

import com.dsp2.genshinerc.common.config.ServerConfig;
import com.dsp2.genshinerc.common.core.damage.ElementalStats;
import com.dsp2.genshinerc.common.core.element.ElementAuraManager;
import com.dsp2.genshinerc.common.core.element.ElementType;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraftforge.event.entity.living.LivingEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;

@Mod.EventBusSubscriber(modid = "genshinerc")
public final class ElectroChargedTracker {
    private static final String KEY = "GenshinERC_ElectroCharged";
    private static final float STEP = 0.4f;
    private static final int PERIOD = 20;
    private static final Map<LivingEntity, State> ACTIVE = new WeakHashMap<>();

    private static final class State {
        @Nullable UUID source;
        ElementalStats stats = ElementalStats.NONE;
        boolean natural;
        long fieldUntil;
        long nextTick;
        long nextVisual;
        int visualDuration;
    }

    private ElectroChargedTracker() {}

    static void start(LivingEntity target, @Nullable Entity attacker, boolean natural) {
        if (!coexist(target) || !(target.level() instanceof ServerLevel level)) return;
        State state = state(target, level.getGameTime());
        if (!natural && attacker != null) {
            state.source = attacker.getUUID();
            state.stats = ElementalStats.of(attacker);
            state.natural = false;
        } else if (state.source == null) {
            state.natural = natural;
        }
        write(target, state);
    }

    static void startNatural(LivingEntity target, float amount) {
        if (!(target.level() instanceof ServerLevel level) || amount <= 0f || !Float.isFinite(amount)) return;
        long now = level.getGameTime();
        State state = state(target, now);
        int duration = WorldElementFields.electroDuration(amount);
        state.fieldUntil = Math.max(state.fieldUntil, now + duration);
        state.visualDuration = Math.max(state.visualDuration, duration);
        if (state.source == null) state.natural = true;
        write(target, state);
    }

    private static State state(LivingEntity target, long now) {
        State active = ACTIVE.get(target);
        if (active != null) return active;
        State state = new State();
        state.nextTick = now;
        ACTIVE.put(target, state);
        ReactionSoundEvents.playElectroChargedStart(target);
        return state;
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void restore(LivingEvent.LivingTickEvent event) {
        LivingEntity target = event.getEntity();
        if (!(target.level() instanceof ServerLevel level) || !target.isAlive() || ACTIVE.containsKey(target)
                || !target.getPersistentData().contains(KEY)) return;
        var data = target.getPersistentData().getCompound(KEY);
        long now = level.getGameTime();
        State state = new State();
        state.natural = data.getBoolean("natural");
        state.fieldUntil = Math.min(now + 240L, data.getLong("fieldUntil"));
        state.nextTick = Math.max(now, Math.min(now + PERIOD, data.getLong("nextTick")));
        state.visualDuration = Math.max(0, Math.min(240, data.getInt("duration")));
        if (data.hasUUID("source")) state.source = data.getUUID("source");
        double mastery = data.getDouble("mastery");
        state.stats = new ElementalStats(Math.max(1, data.getInt("level")),
                Double.isFinite(mastery) ? Math.max(0.0, mastery) : 0.0);
        if (state.fieldUntil > now || coexist(target)) ACTIVE.put(target, state);
        else target.getPersistentData().remove(KEY);
    }

    static void tick() {
        for (LivingEntity target : new ArrayList<>(ACTIVE.keySet())) {
            State state = ACTIVE.get(target);
            if (state == null) continue;
            if (target.isRemoved() || !(target.level() instanceof ServerLevel level)) {
                ACTIVE.remove(target);
                continue;
            }
            long now = level.getGameTime();
            boolean coexist = coexist(target);
            if (!target.isAlive() || target.isSpectator() || (!coexist && now >= state.fieldUntil)) {
                ReactionVFX.entityElectro(target, now, 0, 0.0);
                ACTIVE.remove(target);
                target.getPersistentData().remove(KEY);
                continue;
            }

            double radius = ServerConfig.EC_RADIUS.get();
            if (now >= state.nextTick) {
                state.nextTick = now + PERIOD;
                Entity owner = state.source == null ? null : level.getEntity(state.source);
                boolean environmental = state.natural || state.source == null;
                if (coexist) {
                    ElementAuraManager.consume(target, ElementType.HYDRO, STEP, false);
                    ElementAuraManager.consume(target, ElementType.ELECTRO, STEP, false);
                }
                ReactionDamage.dealElectroCharged(target, owner, state.stats, environmental);
                if (coexist && radius > 0.0) {
                    var center = target.getBoundingBox().getCenter();
                    for (LivingEntity near : level.getEntitiesOfClass(LivingEntity.class,
                            target.getBoundingBox().inflate(radius), entity -> entity != target
                                    && entity.isAlive() && !entity.isSpectator() && !(entity instanceof ArmorStand)
                                    && ReactionTargets.isEnemy(owner, entity)
                                    && entity.getBoundingBox().getCenter().distanceToSqr(center) <= radius * radius
                                    && ElementAuraManager.hasAura(entity, ElementType.HYDRO)
                                    && !coexist(entity))) {
                        ReactionParticles.spawnElectroCharged(near);
                        ReactionDamage.dealElectroCharged(near, owner, state.stats, environmental);
                    }
                }
            }
            if (now >= state.nextVisual) {
                int remaining = (int) Math.max(0L, state.fieldUntil - now);
                if (coexist(target)) {
                    var auras = ElementAuraManager.getAuras(target);
                    var hydro = auras.get(ElementType.HYDRO);
                    var electro = auras.get(ElementType.ELECTRO);
                    int pulse = (int) Math.max(1L, state.nextTick - now);
                    remaining = Math.max(remaining, Math.min(estimate(hydro, pulse), estimate(electro, pulse)));
                }
                state.visualDuration = Math.max(state.visualDuration, remaining);
                ReactionVFX.entityElectro(target, now + remaining, remaining == 0 ? 0 : state.visualDuration, radius);
                state.nextVisual = now + 5L;
            }
            write(target, state);
        }
    }

    private static int estimate(ElementAuraManager.Aura aura, int nextPulse) {
        float decay = Math.max(0f, aura.decayPerTick());
        int cap = Math.min(240, nextPulse + PERIOD * (int) Math.ceil(aura.amount() / STEP));
        for (int t = 1; t <= cap; t++) {
            int pulses = t < nextPulse ? 0 : 1 + (t - nextPulse) / PERIOD;
            if (aura.amount() - decay * t - pulses * STEP <= 0.0001f) return t;
        }
        return cap;
    }

    private static boolean coexist(LivingEntity entity) {
        return ElementAuraManager.hasAura(entity, ElementType.HYDRO)
                && ElementAuraManager.hasAura(entity, ElementType.ELECTRO);
    }

    private static void write(LivingEntity target, State state) {
        CompoundTag data = new CompoundTag();
        data.putBoolean("natural", state.natural);
        data.putLong("fieldUntil", state.fieldUntil);
        data.putLong("nextTick", state.nextTick);
        data.putInt("duration", state.visualDuration);
        data.putInt("level", state.stats.level());
        data.putDouble("mastery", state.stats.mastery());
        if (state.source != null) data.putUUID("source", state.source);
        target.getPersistentData().put(KEY, data);
    }

    static void reset() {
        ACTIVE.clear();
    }
}
