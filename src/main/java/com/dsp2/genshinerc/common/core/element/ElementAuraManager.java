package com.dsp2.genshinerc.common.core.element;

import com.dsp2.genshinerc.common.config.ServerConfig;
import com.dsp2.genshinerc.common.network.GenshinercNetwork;
import com.dsp2.genshinerc.common.network.packet.reaction.SyncAuraPacket;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraftforge.network.PacketDistributor;
import org.jetbrains.annotations.Nullable;
import java.util.*;

public final class ElementAuraManager {
    private static final float QUICKEN_DECAY = 0.08f / 20f;
    private static final float EPSILON = 1.0e-4f;
    private static final String FREEZE_AGE = "GenshinERC_LastFreezeAge";
    private static final String FREEZE_END = "GenshinERC_LastFreezeEnd";
    private static final String FREEZE_START = "GenshinERC_FreezeStart";
    private static final String FREEZE_RESIST = "GenshinERC_FreezeAdaptation";
    private static final String FREEZE_CHARGE = "GenshinERC_FreezeCharge";
    private static final String FREEZE_CHARGE_TICK = "GenshinERC_FreezeChargeTick";
    private static final String FREEZE_CHARGE_ORIGIN = "GenshinERC_FreezeChargeOrigin";
    private static final int RESIST_TICKS = 40;
    private static final int MAX_FREEZE_AGE = 240;
    private static final int MIN_FREEZE_TICKS = 8;
    private static final int NATURAL_FLASH_PERIOD = 8;

    private static final Map<LivingEntity, EnumMap<ElementType, Long>> NATURAL_FLASH = new WeakHashMap<>();
    public static final class Aura {
        private float amount;
        private float decayPerTick;
        private int age;
        private float holdCap;
        private float holdBase;
        private boolean holdActive;
        private long holdUntil;
        private float peak;
        private final EnumMap<com.dsp2.genshinerc.common.core.reaction.ElementReactions.NaturalSource, Float> deposits = new EnumMap<>(com.dsp2.genshinerc.common.core.reaction.ElementReactions.NaturalSource.class);
        private Aura(float amount, float decayPerTick) { this.amount = amount; this.decayPerTick = decayPerTick; }
        public float amount() { return amount; }
        public float decayPerTick() { return decayPerTick; }
    }
    private static final Map<LivingEntity, LinkedHashMap<ElementType, Aura>> AURAS = new WeakHashMap<>();
    private static final Map<LivingEntity, EnumSet<ElementType>> DIRTY = new LinkedHashMap<>();
    private ElementAuraManager() {}
    public static void applyUnits(LivingEntity entity, ElementType type, float units) { apply(entity, type, ElementGauge.gaugeFromUnits(units), ElementGauge.durationTicksFromUnits(units)); }
    public static void apply(LivingEntity entity, ElementType type, float gauge, int durationTicks) {
        if (entity.level().isClientSide() || !Float.isFinite(gauge) || gauge <= 0f || durationTicks <= 0) return;
        if (type == ElementType.FROZEN) { addFreeze(entity, gauge, false); return; }
        float clamped = Math.min(ElementGauge.MAX_GAUGE, gauge);
        raise(entity, type, clamped, clamped / durationTicks, 0);
    }
    public static void freeze(LivingEntity entity, float amount) {
        addFreeze(entity, amount, false);
    }

    public static boolean addFreeze(LivingEntity entity, float amount, boolean gradual) {
        if (entity.level().isClientSide() || !entity.isAlive() || entity.isSpectator()
                || !Float.isFinite(amount) || amount <= EPSILON) return false;
        double protection = FrozenControl.resistance(entity);
        if (protection >= 1.0) return false;
        long now = entity.level().getGameTime();
        var auras = AURAS.get(entity);
        Aura current = auras == null ? null : auras.get(ElementType.FROZEN);
        CompoundTag data = entity.getPersistentData();
        long elapsed = data.contains(FREEZE_END) ? now - data.getLong(FREEZE_END) : Long.MAX_VALUE;
        int rememberedAge = Math.max(0, Math.min(MAX_FREEZE_AGE, data.getInt(FREEZE_AGE)));
        double ageMemory = memory(elapsed, ServerConfig.FREEZE_MEMORY_TICKS.get());
        int age = current != null ? current.age : (int)Math.round(rememberedAge * ageMemory * 0.55);
        float adaptation = (float)(bounded(data.getFloat(FREEZE_RESIST), 0f, 0.66f)
                * (current == null ? memory(elapsed, RESIST_TICKS) : 1.0));
        float raw = Math.min(FrozenControl.MAX_GAUGE, amount);
        float effective = raw * (1f - 0.65f * adaptation);
        float rate = frozenRate(entity, age);

        boolean playerTarget = entity instanceof ServerPlayer;
        if (current != null) {
            float refill;
            float cap;
            if (playerTarget && gradual) {
                float refillFactor = Math.max(0f, 1f - age / 64f);
                refill = effective * refillFactor;
                cap = FrozenControl.MAX_GAUGE;
            } else {
                refill = effective * (gradual ? 0.20f : 0.54f);
                cap = Math.min(FrozenControl.MAX_GAUGE, current.peak * (gradual ? 0.64f : 1.22f));
            }
            float candidate = Math.min(cap, current.amount + refill);
            if (candidate > current.amount + EPSILON) raise(entity, ElementType.FROZEN, candidate, rate, age);
            return false;
        }

        float charge = effective;
        if (gradual) {
            long quiet = data.contains(FREEZE_CHARGE_TICK) ? now - data.getLong(FREEZE_CHARGE_TICK) : Long.MAX_VALUE;
            boolean continuous = quiet >= 0L && quiet <= 16L;
            float bank = continuous ? bounded(data.getFloat(FREEZE_CHARGE), 0f, FrozenControl.MAX_GAUGE) : 0f;
            if (continuous) bank = Math.max(0f, bank - Math.max(0L, quiet - 4L) * 0.008f);
            charge = Math.min(FrozenControl.MAX_GAUGE, bank + effective);
            data.putFloat(FREEZE_CHARGE, charge);
            data.putLong(FREEZE_CHARGE_TICK, now);
            if (charge < 0.115f + 0.105f * adaptation) return false;
        }

        int baseTicks = (int)Math.ceil((39f - 24f * adaptation) * (1.0 - protection));
        if (playerTarget) baseTicks = Math.max(MIN_FREEZE_TICKS, baseTicks);
        float minimum = 0f;
        for (int tick = 0; tick < baseTicks; tick++) minimum += frozenRate(entity, age + tick);
        float initialGauge = playerTarget
                ? minimum + 1.12f * charge
                : Math.max(minimum, charge) + 0.28f * charge;
        float candidate = Math.min(FrozenControl.MAX_GAUGE, initialGauge);
        if (candidate < rate * 2f) return false;

        data.remove(FREEZE_CHARGE);
        data.remove(FREEZE_CHARGE_TICK);
        data.remove(FREEZE_CHARGE_ORIGIN);
        data.putLong(FREEZE_START, now);
        data.putFloat(FREEZE_RESIST, Math.min(0.66f, 0.24f + adaptation * 0.74f));
        if (entity instanceof ServerPlayer player) FrozenEscape.reset(player, true);
        raise(entity, ElementType.FROZEN, candidate, rate, age);
        save(entity);
        return true;
    }

    static boolean escapeArmed(ServerPlayer player) {
        if (!hasAura(player, ElementType.FROZEN)) return false;
        CompoundTag data = player.getPersistentData();
        if (!data.contains(FREEZE_START)) return true;
        double protection = FrozenControl.resistance(player);
        float adaptation = bounded(data.getFloat(FREEZE_RESIST), 0f, 0.66f);
        int delay = Math.max(3, (int)Math.round((20.0 - 12.0 * adaptation) * (1.0 - protection)));
        return player.level().getGameTime() - data.getLong(FREEZE_START) >= delay;
    }

    private static double memory(long elapsed, int window) {
        if (elapsed < 0L || window <= 0 || elapsed >= window) return 0.0;
        double t = 1.0 - elapsed / (double) window;
        return t * t * (3.0 - 2.0 * t);
    }

    private static float bounded(float value, float low, float high) {
        return Float.isFinite(value) ? Math.max(low, Math.min(high, value)) : low;
    }

    static void copyFreezeHistory(LivingEntity old, LivingEntity copy) {
        for (String key : new String[]{FREEZE_AGE, FREEZE_END, FREEZE_START, FREEZE_RESIST,
                FREEZE_CHARGE, FREEZE_CHARGE_TICK, FREEZE_CHARGE_ORIGIN}) {
            Tag value = old.getPersistentData().get(key);
            if (value != null) copy.getPersistentData().put(key, value.copy());
        }
    }

    public static void quicken(LivingEntity entity, float amount) {
        if (entity.level().isClientSide() || amount <= 0f) return;
        raise(entity, ElementType.QUICKEN, Math.min(ElementGauge.MAX_GAUGE, amount), QUICKEN_DECAY, 0);
    }
    public static void startBurning(LivingEntity entity) {
        if (entity.level().isClientSide() || hasAura(entity, ElementType.BURNING)) return;
        raise(entity, ElementType.BURNING, 2f, 0f, 0);
    }
    public static void hold(LivingEntity entity, ElementType type, float add, float cap, int step) {
        if (entity.level().isClientSide() || cap <= 0f || type == ElementType.FROZEN) return;
        long now = entity.level().getGameTime();
        LinkedHashMap<ElementType, Aura> auras = AURAS.computeIfAbsent(entity, k -> new LinkedHashMap<>());
        Aura a = auras.get(type); float before = a == null ? 0f : a.amount;
        if (a == null) {
            if (add <= 0f) { if (auras.isEmpty()) AURAS.remove(entity); return; }
            a = new Aura(Math.min(add, cap), 0f);
            a.holdBase = cap / ElementGauge.durationTicksFromUnits(cap / ElementGauge.AURA_TAX);
            auras.put(type, a);
            naturalFlash(entity, type, true);
        } else {
            if (!a.holdActive) a.holdBase = a.decayPerTick > 0f ? a.decayPerTick : a.holdBase;
            if (a.amount < cap - EPSILON && add > 0f) {
                a.amount = Math.min(cap, a.amount + add);
                a.decayPerTick = 0f;
                naturalFlash(entity, type, false);
            }
        }
        var deposit = EnvironmentPressure.take(entity, type);
        if (deposit != null && a.amount > before) a.deposits.merge(deposit, a.amount - before, Float::sum);
        a.holdActive = true;
        a.holdCap = cap;
        a.holdUntil = now + 2L * step + 1L;
        if (type == ElementType.CRYO) FrozenControl.refresh(entity);
    }
    public static float consumeNatural(LivingEntity entity, ElementType type, float amount) {
        float used = consume(entity, type, amount, false);
        if (used > EPSILON) naturalFlash(entity, type, !hasAura(entity, type));
        return used;
    }

    private static void naturalFlash(LivingEntity entity, ElementType type, boolean force) {
        long now = entity.level().getGameTime();
        var last = NATURAL_FLASH.computeIfAbsent(entity, ignored -> new EnumMap<>(ElementType.class));
        Long previous = last.get(type);
        if (force || previous == null || now < previous || now - previous >= NATURAL_FLASH_PERIOD) {
            last.put(type, now);
            markDirty(entity, type);
        } else {
            markDirty(entity, null);
        }
    }
    public static float consume(LivingEntity entity, ElementType type, float amount, boolean flash) {
        if (entity.level().isClientSide()) return 0f;
        LinkedHashMap<ElementType, Aura> auras = AURAS.get(entity);
        Aura aura = auras == null ? null : auras.get(type);
        if (aura == null) return 0f;
        float used = Math.min(aura.amount, Math.max(0f, amount));
        adjustDeposits(entity, aura, used, true); aura.amount -= used;
        if (aura.amount <= 1.0e-4f) drop(entity, type, flash); else markDirty(entity, flash ? type : null);
        return used;
    }
    public static void remove(LivingEntity entity, ElementType type, boolean flash) { if (!entity.level().isClientSide()) drop(entity, type, flash); }
    public static void flash(LivingEntity entity, ElementType type) { if (!entity.level().isClientSide() && hasAura(entity, type)) markDirty(entity, type); }
    public static void clear(LivingEntity entity) {
        if (entity.level().isClientSide()) return;
        LinkedHashMap<ElementType, Aura> auras = AURAS.remove(entity);
        if (auras == null) return;
        Aura frozen = auras.get(ElementType.FROZEN);
        if (frozen != null) rememberFrozen(entity, frozen);
        FrozenControl.refresh(entity);
        markDirty(entity, null);
    }
    public static boolean hasAura(LivingEntity entity, ElementType type) {
        LinkedHashMap<ElementType, Aura> auras = AURAS.get(entity);
        return auras != null && auras.containsKey(type);
    }
    public static float amount(LivingEntity entity, ElementType type) {
        LinkedHashMap<ElementType, Aura> auras = AURAS.get(entity);
        Aura aura = auras == null ? null : auras.get(type);
        return aura == null ? 0f : aura.amount;
    }
    public static Map<ElementType, Aura> getAuras(LivingEntity entity) {
        LinkedHashMap<ElementType, Aura> auras = AURAS.get(entity);
        return auras == null ? Map.of() : Collections.unmodifiableMap(new LinkedHashMap<>(auras));
    }
    static void tick() {
        Iterator<Map.Entry<LivingEntity, LinkedHashMap<ElementType, Aura>>> it = AURAS.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<LivingEntity, LinkedHashMap<ElementType, Aura>> entry = it.next();
            LivingEntity entity = entry.getKey();
            LinkedHashMap<ElementType, Aura> auras = entry.getValue();
            if (entity.isRemoved() || !entity.isAlive()) {
                if (!entity.isRemoved()) {
                    Aura frozen = auras.get(ElementType.FROZEN);
                    if (frozen != null) rememberFrozen(entity, frozen);
                    entity.getPersistentData().remove("GenshinAuras");
                }
                it.remove();
                FrozenControl.refresh(entity);
                if (!entity.isRemoved()) markDirty(entity, null);
                continue;
            }
            long now = entity.level().getGameTime();
            boolean changed = false;
            Iterator<Map.Entry<ElementType, Aura>> auraIt = auras.entrySet().iterator();
            while (auraIt.hasNext()) {
                Map.Entry<ElementType, Aura> ae = auraIt.next();
                Aura aura = ae.getValue();
                if (aura.holdCap > 0f) {
                    boolean expired = now > aura.holdUntil;
                    if (!expired) {
                        if (aura.amount > aura.holdCap + 1.0e-4f) { if (aura.decayPerTick <= 0f) aura.decayPerTick = aura.holdBase; }
                        else if (aura.decayPerTick != 0f) { aura.decayPerTick = 0f; changed = true; }
                    } else {
                        aura.holdCap = 0f; aura.holdActive = false;
                        if (aura.decayPerTick <= 0f) { aura.decayPerTick = aura.holdBase > 0f ? aura.holdBase : 0f; changed = true; }
                    }
                }
                boolean frozen = ae.getKey() == ElementType.FROZEN;
                if (frozen) {
                    if (FrozenControl.resistance(entity) >= 1.0) aura.amount = 0f;
                    else {
                        aura.decayPerTick = frozenRate(entity, aura.age);
                        if (aura.age % 5 == 0) changed = true;
                    }
                }
                if (!frozen || aura.age < MAX_FREEZE_AGE) aura.age++;
                adjustDeposits(entity, aura, aura.decayPerTick, false); aura.amount -= aura.decayPerTick;
                if (aura.amount <= 1.0e-4f) {
                    if (frozen) rememberFrozen(entity, aura);
                    auraIt.remove();
                    changed = true;
                }
            }
            if (changed) markDirty(entity, null);
            if (changed) FrozenControl.refresh(entity);
            if (auras.containsKey(ElementType.FROZEN) || entity.getPersistentData().contains("GenshinERC_ElectroCharged")) {
                save(entity);
            }
            if (auras.isEmpty()) it.remove();
        }
        flush();
    }
    static void sendTo(ServerPlayer player, LivingEntity entity) {
        if (!AURAS.containsKey(entity)) return;
        GenshinercNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), snapshot(entity, EnumSet.noneOf(ElementType.class)));
    }
    static void reset() {
        AURAS.clear();
        DIRTY.clear();
        NATURAL_FLASH.clear();
    }
    private static void raise(LivingEntity entity, ElementType type, float amount, float decay, int startAge) {
        LinkedHashMap<ElementType, Aura> auras = AURAS.computeIfAbsent(entity, k -> new LinkedHashMap<>());
        Aura existing = auras.get(type);
        if (existing == null) {
            Aura created = new Aura(amount, decay);
            created.age = startAge;
            created.peak = amount;
            auras.put(type, created);
        } else if (amount > existing.amount) {
            existing.amount = amount;
            existing.peak = Math.max(existing.peak, amount);
        } else return;
        if (type == ElementType.CRYO || type == ElementType.FROZEN) FrozenControl.refresh(entity);
        markDirty(entity, null);
    }
    private static void drop(LivingEntity entity, ElementType type, boolean flash) {
        LinkedHashMap<ElementType, Aura> auras = AURAS.get(entity);
        if (auras == null) return;
        Aura removed = auras.remove(type);
        if (removed == null) return;
        if (type == ElementType.FROZEN) rememberFrozen(entity, removed);
        if (type == ElementType.FROZEN || type == ElementType.CRYO) FrozenControl.refresh(entity);
        if (auras.isEmpty()) AURAS.remove(entity);
        markDirty(entity, flash ? type : null);
    }
    private static float frozenRate(LivingEntity entity, int age) {
        double susceptible = Math.max(0.04, 1.0 - FrozenControl.resistance(entity));
        double fatigue = 1.0 - Math.exp(-Math.min(MAX_FREEZE_AGE, Math.max(0, age)) / 102.0);
        float rate = (float)((0.0165 + 0.037 * fatigue) / susceptible);
        return entity instanceof ServerPlayer
                ? Math.min(rate, FrozenControl.MAX_GAUGE / MIN_FREEZE_TICKS)
                : rate;
    }

    private static void rememberFrozen(LivingEntity entity, Aura aura) {
        var data = entity.getPersistentData();
        long now = entity.level().getGameTime();
        long elapsed = data.contains(FREEZE_START) ? Math.max(0L, now - data.getLong(FREEZE_START)) : aura.age;
        data.putInt(FREEZE_AGE, Math.min(MAX_FREEZE_AGE, aura.age));
        data.putLong(FREEZE_END, now);
        data.putFloat(FREEZE_RESIST, bounded(data.getFloat(FREEZE_RESIST) + Math.min(80L, elapsed) * 0.00045f, 0f, 0.66f));
        data.remove(FREEZE_START);
        data.remove(FREEZE_CHARGE);
        data.remove(FREEZE_CHARGE_TICK);
        data.remove(FREEZE_CHARGE_ORIGIN);
    }
    private static void markDirty(LivingEntity entity, @Nullable ElementType flashed) {
        EnumSet<ElementType> set = DIRTY.computeIfAbsent(entity, k -> EnumSet.noneOf(ElementType.class));
        if (flashed != null) set.add(flashed);
    }
    private static void flush() {
        if (DIRTY.isEmpty()) return;
        for (Map.Entry<LivingEntity, EnumSet<ElementType>> entry : DIRTY.entrySet()) {
            LivingEntity entity = entry.getKey();
            if (entity.isRemoved()) continue;
            save(entity);
            GenshinercNetwork.CHANNEL.send(PacketDistributor.TRACKING_ENTITY_AND_SELF.with(() -> entity), snapshot(entity, entry.getValue()));
        }
        DIRTY.clear();
    }
    public static void save(LivingEntity entity) {
        LinkedHashMap<ElementType, Aura> auras = AURAS.get(entity);
        CompoundTag nbt = entity.getPersistentData();
        if (auras == null || auras.isEmpty()) { nbt.remove("GenshinAuras"); return; }
        ListTag list = new ListTag();
        auras.forEach((type, a) -> {
            if (a.amount <= 1.0e-4f) return;
            CompoundTag t = new CompoundTag();
            t.putString("type", type.name());
            t.putFloat("amount", a.amount);
            t.putFloat("decay", a.decayPerTick);
            t.putFloat("holdBase", a.holdBase);
            t.putInt("age", a.age);
            if (type == ElementType.FROZEN) t.putFloat("peak", Math.max(a.amount, a.peak));
            if (!a.deposits.isEmpty()) { CompoundTag origin = new CompoundTag(); a.deposits.forEach((source, portion) -> origin.putFloat(source.name(), portion)); t.put("naturalOrigin", origin); }
            list.add(t);
        });
        CompoundTag tag = new CompoundTag();
        tag.put("auras", list);
        nbt.put("GenshinAuras", tag);
    }
    public static void load(LivingEntity entity) {
        CompoundTag nbt = entity.getPersistentData();
        if (!nbt.contains("GenshinAuras")) return;
        ListTag list = nbt.getCompound("GenshinAuras").getList("auras", Tag.TAG_COMPOUND);
        LinkedHashMap<ElementType, Aura> auras = AURAS.computeIfAbsent(entity, k -> new LinkedHashMap<>());
        if (!auras.isEmpty()) return;
        for (int i = 0; i < list.size(); i++) {
            CompoundTag t = list.getCompound(i);
            ElementType type;
            try { type = ElementType.valueOf(t.getString("type")); } catch (IllegalArgumentException e) { continue; }
            float base = t.getFloat("holdBase");
            float decay = t.getFloat("decay");
            float value = bounded(t.getFloat("amount"), 0f, type == ElementType.FROZEN ? FrozenControl.MAX_GAUGE : ElementGauge.MAX_GAUGE);
            if (value <= EPSILON) continue;
            Aura a = new Aura(value, Float.isFinite(decay) && decay > 0f ? decay : Math.max(0f, base));
            a.holdBase = base;
            a.age = Math.max(0, t.getInt("age"));
            if (type == ElementType.FROZEN) { if (FrozenControl.resistance(entity) >= 1.0) continue; a.age = Math.min(MAX_FREEZE_AGE, a.age);
                a.decayPerTick = frozenRate(entity, a.age);
                if (!nbt.contains(FREEZE_START)) nbt.putLong(FREEZE_START, entity.level().getGameTime());
            }
            a.peak = Math.max(a.amount, t.getFloat("peak"));
            var origin = t.getCompound("naturalOrigin");
            float available = value;
            for (var source : com.dsp2.genshinerc.common.core.reaction.ElementReactions.NaturalSource.values()) {
                float part = bounded(origin.getFloat(source.name()), 0f, available);
                if (part > EPSILON) { a.deposits.put(source, part); available -= part; }
            }
            auras.put(type, a);
        }
        FrozenControl.refresh(entity);
        markDirty(entity, null);
    }
    private static SyncAuraPacket snapshot(LivingEntity entity, EnumSet<ElementType> flashed) {
        List<SyncAuraPacket.Entry> entries = new ArrayList<>();
        LinkedHashMap<ElementType, Aura> auras = AURAS.get(entity);
        if (auras != null) auras.forEach((type, a) ->
                entries.add(new SyncAuraPacket.Entry(type, a.amount, a.decayPerTick, a.peak)));
        return new SyncAuraPacket(entity.getId(), entries, EnumSet.copyOf(flashed));
    }
    private static void adjustDeposits(LivingEntity entity, Aura aura, float amount, boolean reacted) {
        if (!(amount > EPSILON) || aura.deposits.isEmpty()) return;
        float fraction = Math.min(1f, amount / Math.max(EPSILON, aura.amount));
        boolean fire = false;
        var it = aura.deposits.entrySet().iterator();
        while (it.hasNext()) {
            var entry = it.next();
            float used = entry.getValue() * fraction;
            if (reacted && used > EPSILON) {
                EnvironmentPressure.consumed(entity, entry.getKey(), used);
                if (entry.getKey() == com.dsp2.genshinerc.common.core.reaction.ElementReactions.NaturalSource.IGNITION) fire = true;
            }
            float remaining = entry.getValue() - used;
            if (remaining <= EPSILON) it.remove(); else entry.setValue(remaining);
        }
        if (fire) com.dsp2.genshinerc.common.core.damage.PlayerEnvironmentalFire.spendReactionFire(entity, 1);
    }
}
