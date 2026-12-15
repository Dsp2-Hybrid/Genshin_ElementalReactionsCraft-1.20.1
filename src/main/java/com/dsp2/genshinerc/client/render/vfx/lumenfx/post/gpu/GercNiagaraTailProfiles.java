package com.dsp2.genshinerc.client.render.vfx.lumenfx.post.gpu;

import com.dsp2.genshinerc.client.render.vfx.lumenfx.GercNiagaraRuntime;
import com.dsp2.genshinerc.client.render.vfx.lumenfx.post.GercNiagaraDrawPlan;
import com.dsp2.genshinerc.client.render.vfx.lumenfx.post.GercNiagaraDrawProfile;
import com.kltyton.lumenfx.api.client.EffectHandle;
import com.mojang.logging.LogUtils;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.lang.ref.WeakReference;
import java.util.LinkedHashMap;
import java.util.Map;

@Mod.EventBusSubscriber(
        modid = "genshinerc",
        value = Dist.CLIENT,
        bus = Mod.EventBusSubscriber.Bus.FORGE
)
public final class GercNiagaraTailProfiles {

    public record Tail(
            GercNiagaraDrawPlan.Entry entry,
            WeakReference<EffectHandle> handle,
            WeakReference<ClientLevel> world,
            long createdAt,
            long lifetime
    ) {
        public boolean valid(
                ClientLevel level,
                long now
        ) {
            long elapsed = now - createdAt;

            return level != null
                    && world.get() == level
                    && elapsed >= 0L
                    && elapsed < lifetime;
        }
    }

    private static final int MAX_TAILS = 128;

    private static final Map<Long, Tail> TAILS =
            new LinkedHashMap<>();

    private static boolean enabled = true;

    private static int holdMilliseconds = 1000;

    private static long retained;
    private static long resolved;
    private static long handleHits;
    private static long expired;
    private static long evicted;
    private static long failures;

    private GercNiagaraTailProfiles() {
    }

    public static synchronized void setEnabled(
            boolean value
    ) {
        enabled = value;

        if (!value) {
            clear();
        }
    }

    public static synchronized boolean enabled() {
        return enabled;
    }

    public static synchronized void setHoldMilliseconds(
            int milliseconds
    ) {
        holdMilliseconds = Math.max(
                0,
                Math.min(
                        1000,
                        milliseconds
                )
        );

        if (holdMilliseconds == 0) {
            clear();
        }
    }

    private static boolean eligible(
            GercNiagaraRuntime.EndReason reason
    ) {
        if (reason == null) {
            return false;
        }

        return switch (reason) {
            case USER,
                    TIMEOUT,
                    HANDLE_STOPPING,
                    ENTITY_REMOVED,
                    ATTACK_FINISHED,
                    REPLACED -> true;

            case WORLD_CHANGE,
                    HANDLE_INVALID,
                    UPDATE_FAILED,
                    LOGOUT,
                    RESOURCE_RELOAD -> false;
        };
    }

    public static synchronized void retain(
            GercNiagaraRuntime.Instance instance,
            GercNiagaraRuntime.EndReason reason
    ) {
        if (!enabled
                || holdMilliseconds <= 0
                || instance == null
                || !eligible(reason)) {
            return;
        }

        try {
            ClientLevel level =
                    Minecraft.getInstance().level;

            if (level == null
                    || level != instance.level()) {
                return;
            }

            long id = instance.id();

            ResourceLocation source =
                    instance.definition().source();

            GercNiagaraDrawPlan.Entry entry =
                    GercNiagaraDrawPlan.instance(id);

            if (entry == null
                    || !entry.source().equals(source)) {
                entry = new GercNiagaraDrawPlan.Entry(
                        id,
                        source,
                        GercNiagaraDrawProfile.resolve(
                                source
                        )
                );
            }

            if (!entry.profile().requiresProcessing()) {
                return;
            }

            long now = System.nanoTime();

            prune(level, now);

            if (!TAILS.containsKey(id)
                    && TAILS.size() >= MAX_TAILS) {
                var iterator = TAILS.entrySet().iterator();

                if (iterator.hasNext()) {
                    iterator.next();
                    iterator.remove();
                    evicted++;
                }
            }

            TAILS.put(
                    id,
                    new Tail(
                            entry,
                            new WeakReference<>(
                                    instance.effectHandle()
                            ),
                            new WeakReference<>(
                                    level
                            ),
                            now,
                            holdMilliseconds * 1_000_000L
                    )
            );

            retained++;
        } catch (RuntimeException | LinkageError error) {
            failures++;

            if (failures <= 3) {
                LogUtils.getLogger().warn(
                        "[GERC-Niagara-Tail] Cannot retain stopped profile",
                        error
                );
            }
        }
    }

    public static synchronized void onSpawn(
            EffectHandle handle
    ) {
        if (handle == null || TAILS.isEmpty()) {
            return;
        }

        TAILS.entrySet().removeIf(
                item -> item.getValue()
                        .handle()
                        .get() == handle
        );
    }

    public static synchronized GercNiagaraGpuOwners.Owner owner(
            EffectHandle handle
    ) {
        if (!enabled
                || handle == null
                || TAILS.isEmpty()) {
            return null;
        }

        ClientLevel level =
                Minecraft.getInstance().level;

        long now = System.nanoTime();

        for (Tail tail : TAILS.values()) {
            if (tail.handle().get() != handle) {
                continue;
            }

            if (!tail.valid(level, now)) {
                return null;
            }

            handleHits++;

            return new GercNiagaraGpuOwners.Owner(
                    tail.entry().instanceId(),
                    tail.entry().source()
            );
        }

        return null;
    }

    public static synchronized GercNiagaraDrawPlan.Entry resolve(
            long id,
            ResourceLocation source
    ) {
        if (!enabled
                || id <= 0L
                || source == null) {
            return null;
        }

        Tail tail = TAILS.get(id);

        if (tail == null) {
            return null;
        }

        if (!tail.valid(
                Minecraft.getInstance().level,
                System.nanoTime()
        )) {
            TAILS.remove(id);
            expired++;

            return null;
        }

        if (!tail.entry().source().equals(source)) {
            return null;
        }

        resolved++;

        return tail.entry();
    }

    public static synchronized boolean hasTails() {
        if (!enabled || TAILS.isEmpty()) {
            return false;
        }

        prune(
                Minecraft.getInstance().level,
                System.nanoTime()
        );

        return !TAILS.isEmpty();
    }

    public static synchronized int size() {
        return TAILS.size();
    }

    private static void prune(
            ClientLevel level,
            long now
    ) {
        var iterator = TAILS.entrySet().iterator();

        while (iterator.hasNext()) {
            Tail tail = iterator.next().getValue();

            if (!tail.valid(level, now)) {
                iterator.remove();
                expired++;
            }
        }
    }

    public static synchronized void clear() {
        TAILS.clear();
    }

    public static synchronized void reset() {
        clear();

        enabled = true;
        holdMilliseconds = 1000;

        retained = 0L;
        resolved = 0L;
        handleHits = 0L;
        expired = 0L;
        evicted = 0L;
        failures = 0L;
    }

    public static synchronized String status() {
        return "enabled=" + enabled
                + " holdMs=" + holdMilliseconds
                + " active=" + TAILS.size()
                + "/" + MAX_TAILS
                + " retained=" + retained
                + " resolved=" + resolved
                + " handleHits=" + handleHits
                + " expired=" + expired
                + " evicted=" + evicted
                + " failures=" + failures;
    }

    @SubscribeEvent
    public static void tick(
            TickEvent.ClientTickEvent event
    ) {
        if (event.phase != TickEvent.Phase.END) {
            return;
        }

        synchronized (GercNiagaraTailProfiles.class) {
            if (!TAILS.isEmpty()) {
                prune(
                        Minecraft.getInstance().level,
                        System.nanoTime()
                );
            }
        }
    }

    @SubscribeEvent
    public static void logout(
            ClientPlayerNetworkEvent.LoggingOut event
    ) {
        clear();
    }
}
