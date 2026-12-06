package com.dsp2.genshinerc.common.core.reaction;

import com.dsp2.genshinerc.common.config.ServerConfig;
import com.dsp2.genshinerc.common.core.element.ElementAuraManager;
import com.dsp2.genshinerc.common.core.element.ElementType;
import com.dsp2.genshinerc.common.network.GenshinercNetwork;
import com.dsp2.genshinerc.common.network.packet.reaction.ReactionTextPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.network.PacketDistributor;
import org.jetbrains.annotations.Nullable;

import java.util.EnumSet;
import java.util.HashMap;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.function.Supplier;

public final class ReactionText {
    public static final class Scope {
        private final EnumSet<Reaction> emitted = EnumSet.noneOf(Reaction.class);
    }

    private record Key(Reaction reaction, @Nullable ElementType partner) {}

    private static final ThreadLocal<Scope> CURRENT = new ThreadLocal<>();
    private static final Map<LivingEntity, Map<Key, Long>> ACTIVE = new WeakHashMap<>();
    private static final long RESET_TICKS = 20L;

    private ReactionText() {}

    public static <T> T within(Scope scope, Supplier<T> operation) {
        if (CURRENT.get() != null) return operation.get();
        CURRENT.set(scope);
        try {
            return operation.get();
        } finally {
            CURRENT.remove();
        }
    }

    static void send(LivingEntity target, Reaction reaction, @Nullable ElementType a, @Nullable ElementType b) {
        send(target, reaction, a, b, false);
    }

    static void send(LivingEntity target, Reaction reaction, @Nullable ElementType a, @Nullable ElementType b, boolean force) {
        if (!ServerConfig.ENABLED.get() || target.isRemoved()
                || !(target.level() instanceof ServerLevel level)) return;
        ElementType first = a != null ? a : reaction.first();
        ElementType second = b != null ? b : reaction.second();
        Scope scope = CURRENT.get();
        if (scope != null) {
            if (!scope.emitted.add(reaction)) return;
            Vec3 at = target.position().add(0.0, target.getBbHeight() + 0.28, 0.0);
            sendNear(level, at, new ReactionTextPacket(target.getId(), reaction, first, second, at));
            return;
        }

        ElementType partner = reaction == Reaction.SWIRL || reaction == Reaction.CRYSTALLIZE
                ? (second == ElementType.FROZEN ? ElementType.CRYO : second) : null;
        Key key = new Key(reaction, partner);
        var active = ACTIVE.computeIfAbsent(target, ignored -> new HashMap<>());
        long now = level.getGameTime();
        Long previous = active.get(key);
        if (reaction == Reaction.FREEZE || previous == null || now < previous
                || (force && now - previous >= 5L)) {
            active.put(key, now);
            Vec3 at = target.position().add(0.0, target.getBbHeight() + 0.28, 0.0);
            GenshinercNetwork.CHANNEL.send(PacketDistributor.TRACKING_ENTITY_AND_SELF.with(() -> target),
                    new ReactionTextPacket(target.getId(), reaction, first, second, at));
        }
    }

    static void at(ServerLevel level, Vec3 position, Reaction reaction, @Nullable ElementType a, @Nullable ElementType b) {
        if (!ServerConfig.ENABLED.get()) return;
        Scope scope = CURRENT.get();
        if (scope != null && !scope.emitted.add(reaction)) return;
        Vec3 at = position.add(0.0, 0.64, 0.0);
        sendNear(level, at, new ReactionTextPacket(-1, reaction, a != null ? a : reaction.first(),
                b != null ? b : reaction.second(), at));
    }

    private static void sendNear(ServerLevel level, Vec3 at, ReactionTextPacket packet) {
        GenshinercNetwork.CHANNEL.send(PacketDistributor.NEAR.with(
                () -> new PacketDistributor.TargetPoint(at.x, at.y, at.z, 48.0, level.dimension())), packet);
    }

    static void tick() {
        ACTIVE.entrySet().removeIf(entry -> {
            LivingEntity entity = entry.getKey();
            if (entity.isRemoved() || !entity.isAlive() || !(entity.level() instanceof ServerLevel level)) return true;
            long now = level.getGameTime();
            var active = entry.getValue();
            active.entrySet().removeIf(text -> {
                Key key = text.getKey();
                ElementType first = key.reaction().first();
                ElementType second = key.partner() == null ? key.reaction().second() : key.partner();
                boolean firstPresent = first == null || ElementAuraManager.amount(entity, first) > 0.001f;
                boolean secondPresent = second == null || ElementAuraManager.amount(entity, second) > 0.001f;
                if (firstPresent && secondPresent) {
                    text.setValue(now);
                    return false;
                }
                return now - text.getValue() >= RESET_TICKS;
            });
            return active.isEmpty();
        });
    }

    static void reset() {
        ACTIVE.clear();
        CURRENT.remove();
    }
}
