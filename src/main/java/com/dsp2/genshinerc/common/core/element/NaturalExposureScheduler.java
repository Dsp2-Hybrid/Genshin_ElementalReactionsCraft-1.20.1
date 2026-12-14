package com.dsp2.genshinerc.common.core.element;

import com.dsp2.genshinerc.common.config.ServerConfig;
import com.dsp2.genshinerc.common.core.reaction.ElementReactions;
import com.dsp2.genshinerc.common.core.reaction.ElementReactions.NaturalSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraftforge.event.entity.living.LivingEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.EnumMap;
import java.util.Map;
import java.util.WeakHashMap;

@Mod.EventBusSubscriber(modid = "genshinerc")
public final class NaturalExposureScheduler {

    private static final int PULSE_INTERVAL = 80;

    private static final float MAX_PULSE_UNITS = 0.18F;

    private static final String PULSE_KEY =
            "GenshinERC_EnvironmentPulseReady";

    private static final Map<LivingEntity, State> STATES =
            new WeakHashMap<>();

    private static final class State {

        final EnumMap<NaturalSource, Input> sources =
                new EnumMap<>(NaturalSource.class);

        final EnumMap<ElementType, Input> selected =
                new EnumMap<>(ElementType.class);

        long lastFlush = Long.MIN_VALUE;

        long conflictStarted = Long.MIN_VALUE;

        ElementType previousPrimary;

        int cursor;
    }

    private static final class Input {

        NaturalSource source;
        ElementType type;

        float cap;
        float units;

        int interval;
        int priority;

        long lastSeen;
        long expires;

        float bank;
    }

    private NaturalExposureScheduler() {
    }

    static void submit(
            LivingEntity entity,
            NaturalSource source,
            ElementType type,
            float cap,
            float units,
            int interval
    ) {
        if (entity.level().isClientSide()
                || !entity.isAlive()
                || !Float.isFinite(units)
                || !Float.isFinite(cap)
                || units <= 0f
                || cap <= 0f) {
            return;
        }

        long now = entity.level().getGameTime();

        State state = STATES.computeIfAbsent(
                entity,
                ignored -> new State()
        );

        Input input = state.sources.computeIfAbsent(
                source,
                ignored -> new Input()
        );

        if (input.expires + 1L < now || input.type != type) {
            input.bank = 0f;
        }

        input.source = source;
        input.type = type;

        input.cap = cap;

        input.units = units;

        input.interval = Math.max(1, interval);

        input.lastSeen = now;
        input.expires = now + input.interval - 1L;

        input.priority = priority(source);
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void settle(
            LivingEvent.LivingTickEvent event
    ) {
        LivingEntity entity = event.getEntity();

        if (entity.level().isClientSide()) return;

        State state = STATES.get(entity);

        if (state == null) return;

        if (!ServerConfig.NATURAL_ENABLED.get()
                || !entity.isAlive()
                || entity.isRemoved()
                || entity.isSpectator()) {
            STATES.remove(entity);
            return;
        }

        long now = entity.level().getGameTime();

        if (state.lastFlush == now) return;

        state.lastFlush = now;

        state.sources.values().removeIf(input ->
                input.expires < now
                        || input.lastSeen > now
                        || (entity.isInWater()
                        && input.source == NaturalSource.NEAR_SWAMP)
        );

        if (state.sources.isEmpty()) {
            STATES.remove(entity);
            return;
        }

        state.selected.clear();

        Input primary = null;

        for (Input input : state.sources.values()) {
            Input other = state.selected.get(input.type);

            if (other == null || stronger(input, other)) {
                state.selected.put(input.type, input);
            }
        }

        for (Input input : state.selected.values()) {
            if (primary == null || stronger(input, primary)) {
                primary = input;
            }
        }

        if (primary == null) return;

        supplyContinuous(entity, primary, now);

        if (!entity.isAlive()) return;

        boolean conflict = false;

        for (Input input : state.selected.values()) {
            if (input == primary) continue;

            if (!reacts(primary.type, input.type)) {
                supplyContinuous(entity, input, now);
                continue;
            }

            conflict = true;

            if (input.lastSeen == now) {
                input.bank = Math.min(
                        MAX_PULSE_UNITS,
                        input.bank + input.units
                );
            }
        }

        if (!conflict) {
            state.conflictStarted = Long.MIN_VALUE;
            state.previousPrimary = primary.type;
            return;
        }

        if (state.conflictStarted == Long.MIN_VALUE
                || state.previousPrimary != primary.type) {
            state.conflictStarted = now;
            state.previousPrimary = primary.type;
        }

        if (now - state.conflictStarted < PULSE_INTERVAL) {
            return;
        }

        long ready = entity.getPersistentData().getLong(
                PULSE_KEY
        );

        if (ready > now && ready - now <= PULSE_INTERVAL) {
            return;
        }

        float available = ElementAuraManager.amount(
                entity,
                primary.type
        );

        if (available < 0.10F) return;

        Input[] candidates = state.selected.values()
                .toArray(Input[]::new);

        for (int offset = 0; offset < candidates.length; offset++) {
            int index = Math.floorMod(
                    state.cursor + offset,
                    candidates.length
            );

            Input input = candidates[index];

            if (input == primary
                    || !reacts(primary.type, input.type)
                    || input.bank < 0.025F) {
                continue;
            }

            float ratio = consumptionRatio(
                    input.type,
                    primary.type
            );

            float pulse = Math.min(
                    input.bank,
                    Math.min(
                            MAX_PULSE_UNITS,
                            available * 0.25F / ratio
                    )
            );

            if (pulse < 0.0125F) continue;

            entity.getPersistentData().putLong(
                    PULSE_KEY,
                    now + PULSE_INTERVAL
            );

            input.bank = Math.max(
                    0f,
                    input.bank - pulse
            );

            state.cursor = index + 1;

            ElementReactions.naturalSupply(
                    entity,
                    input.source,
                    input.type,
                    pulse,
                    PULSE_INTERVAL
            );

            EnvironmentPressure.take(
                    entity,
                    input.type
            );

            break;
        }
    }

    private static void supplyContinuous(
            LivingEntity entity,
            Input input,
            long now
    ) {
        input.bank = 0f;

        if (input.lastSeen != now) return;

        float rest = ElementReactions.naturalSupply(
                entity,
                input.source,
                input.type,
                input.units,
                input.interval
        );

        if (rest > 1.0E-4F) {
            ElementAuraManager.hold(
                    entity,
                    input.type,
                    rest,
                    input.cap,
                    input.interval
            );
        }
    }

    private static boolean stronger(Input a, Input b) {
        if (a.priority != b.priority) {
            return a.priority > b.priority;
        }

        return a.units / a.interval
                > b.units / b.interval;
    }

    private static int priority(NaturalSource source) {
        return switch (source) {
            case LAVA -> 120;
            case WATER -> 110;
            case SOUL_FIRE -> 105;
            case FIRE -> 100;
            case POWDER_SNOW -> 95;
            case IGNITION -> 90;
            case RAIN -> 80;
            case SNOWFALL -> 75;
            case SWAMP_WATER -> 65;
            case SNOW_SUPPORT -> 50;
            case PLANT -> 45;
            case NEAR_SWAMP -> 40;
        };
    }

    private static boolean reacts(
            ElementType first,
            ElementType second
    ) {
        if (first == second) return false;

        if (first == ElementType.PYRO) {
            return second == ElementType.HYDRO
                    || second == ElementType.CRYO
                    || second == ElementType.DENDRO;
        }

        if (second == ElementType.PYRO) {
            return first == ElementType.HYDRO
                    || first == ElementType.CRYO
                    || first == ElementType.DENDRO;
        }

        if (first == ElementType.HYDRO) {
            return second == ElementType.CRYO
                    || second == ElementType.DENDRO;
        }

        if (second == ElementType.HYDRO) {
            return first == ElementType.CRYO
                    || first == ElementType.DENDRO;
        }

        return false;
    }

    private static float consumptionRatio(
            ElementType trigger,
            ElementType aura
    ) {
        if (trigger == ElementType.DENDRO
                && aura == ElementType.HYDRO) {
            return 2f;
        }

        if (trigger == ElementType.HYDRO
                && aura == ElementType.PYRO) {
            return 2f;
        }

        if (trigger == ElementType.PYRO
                && aura == ElementType.HYDRO) {
            return 1.5f;
        }

        if (trigger == ElementType.PYRO
                && aura == ElementType.CRYO) {
            return 2f;
        }

        if (trigger == ElementType.CRYO
                && aura == ElementType.PYRO) {
            return 0.5f;
        }

        if (trigger == ElementType.HYDRO
                && aura == ElementType.DENDRO) {
            return 0.5f;
        }

        return 1f;
    }

    @SubscribeEvent
    public static void stopped(ServerStoppedEvent event) {
        STATES.clear();
    }
}
