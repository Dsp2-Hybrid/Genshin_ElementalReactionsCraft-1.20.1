package com.dsp2.genshinerc.client.render.vfx.lumenfx.post.gpu;

import com.dsp2.genshinerc.client.render.vfx.lumenfx.GercNiagaraRuntime;
import com.dsp2.genshinerc.client.render.vfx.lumenfx.post.GercNiagaraDrawPlan;
import com.kltyton.lumenfx.api.client.EffectHandle;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.lang.ref.ReferenceQueue;
import java.lang.ref.WeakReference;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;

@Mod.EventBusSubscriber(
        modid = "genshinerc",
        value = Dist.CLIENT,
        bus = Mod.EventBusSubscriber.Bus.FORGE
)
public final class GercNiagaraGpuOwners {

    public record Owner(
            long instanceId,
            ResourceLocation source
    ) {
        public Owner {
            if (instanceId <= 0L) {
                throw new IllegalArgumentException(
                        "Invalid Niagara instance ID"
                );
            }

            Objects.requireNonNull(source);
        }

        public GercNiagaraDrawPlan.Entry resolve(
                GercNiagaraDrawPlan.Snapshot plan
        ) {
            GercNiagaraDrawPlan.Entry entry =
                    plan.instance(instanceId);

            if (entry == null
                    || !source.equals(entry.source())) {
                return null;
            }

            return entry;
        }
    }

    private static final class IdentityKey
            extends WeakReference<Object> {

        private final int hash;

        private IdentityKey(
                Object value,
                ReferenceQueue<Object> queue
        ) {
            super(value, queue);

            hash = System.identityHashCode(value);
        }

        private IdentityKey(Object value) {
            super(value);

            hash = System.identityHashCode(value);
        }

        @Override
        public int hashCode() {
            return hash;
        }

        @Override
        public boolean equals(Object other) {
            if (this == other) {
                return true;
            }

            if (!(other instanceof IdentityKey key)) {
                return false;
            }

            Object value = get();

            return value != null && value == key.get();
        }
    }

    private record Binding(
            Owner owner,
            boolean ambiguous
    ) {
    }

    private static final int MAX_BINDINGS = 32768;

    private static final Binding AMBIGUOUS =
            new Binding(null, true);

    private static final ReferenceQueue<Object> QUEUE =
            new ReferenceQueue<>();

    private static final Map<IdentityKey, Binding> OWNERS =
            new HashMap<>();

    private static long bindings;
    private static long transfers;
    private static long queries;
    private static long hits;
    private static long collisions;
    private static long reclaimed;
    private static long rejected;

    private GercNiagaraGpuOwners() {
    }

    public static Owner fromHandle(
            EffectHandle handle
    ) {
        GercNiagaraRuntime.Instance instance =
                GercNiagaraRuntime.findByHandle(handle);

        if (instance == null) {
            return GercNiagaraTailProfiles.owner(handle);
        }

        return new Owner(
                instance.id(),
                instance.definition().source()
        );
    }

    public static boolean bindHandle(
            Object object,
            EffectHandle handle
    ) {
        if (object == null || handle == null) {
            return false;
        }

        return bind(
                object,
                fromHandle(handle)
        );
    }

    public static synchronized boolean bind(
            Object object,
            Owner owner
    ) {
        if (object == null || owner == null) {
            return false;
        }

        drain(64);

        IdentityKey lookup = new IdentityKey(object);

        Binding previous = OWNERS.get(lookup);

        if (previous != null) {
            if (previous.ambiguous()) {
                return false;
            }

            if (owner.equals(previous.owner())) {
                return true;
            }

            OWNERS.put(lookup, AMBIGUOUS);
            collisions++;

            return false;
        }

        if (OWNERS.size() >= MAX_BINDINGS) {
            drain(Integer.MAX_VALUE);

            if (OWNERS.size() >= MAX_BINDINGS) {
                rejected++;
                return false;
            }
        }

        OWNERS.put(
                new IdentityKey(object, QUEUE),
                new Binding(owner, false)
        );

        bindings++;

        return true;
    }

    public static synchronized boolean transfer(
            Object source,
            Object destination
    ) {
        if (source == null || destination == null) {
            return false;
        }

        Binding binding = OWNERS.get(
                new IdentityKey(source)
        );

        if (binding == null || binding.ambiguous()) {
            return false;
        }

        boolean accepted = bind(
                destination,
                binding.owner()
        );

        if (accepted) {
            transfers++;
        }

        return accepted;
    }

    public static synchronized Owner lookup(
            Object object
    ) {
        if (object == null) {
            return null;
        }

        queries++;

        if ((queries & 63L) == 0L) {
            drain(64);
        }

        Binding binding = OWNERS.get(
                new IdentityKey(object)
        );

        if (binding == null || binding.ambiguous()) {
            return null;
        }

        hits++;

        return binding.owner();
    }

    public static GercNiagaraDrawPlan.Entry resolve(
            Object object,
            GercNiagaraDrawPlan.Snapshot plan
    ) {
        if (object == null) {
            return null;
        }

        Owner owner = lookup(object);

        if (owner == null) {
            return null;
        }

        if (plan != null) {
            GercNiagaraDrawPlan.Entry entry =
                    owner.resolve(plan);

            if (entry != null) {
                GercNiagaraRuntime.Instance instance =
                        GercNiagaraRuntime.get(
                                owner.instanceId()
                        );

                if (instance != null
                        && instance.alive()
                        && instance.level()
                        == net.minecraft.client.Minecraft.getInstance().level) {
                    return entry;
                }
            }
        }

        return GercNiagaraTailProfiles.resolve(
                owner.instanceId(),
                owner.source()
        );
    }

    public static synchronized void forget(
            Object object
    ) {
        if (object != null) {
            OWNERS.remove(
                    new IdentityKey(object)
            );
        }
    }

    public static synchronized int size() {
        drain(256);

        return OWNERS.size();
    }

    private static void drain(int limit) {
        for (int i = 0; i < limit; i++) {
            IdentityKey key =
                    (IdentityKey) QUEUE.poll();

            if (key == null) {
                break;
            }

            if (OWNERS.remove(key) != null) {
                reclaimed++;
            }
        }
    }

    public static synchronized void clear() {
        OWNERS.clear();

        while (QUEUE.poll() != null) {
        }
    }

    public static synchronized void resetStatistics() {
        bindings = 0L;
        transfers = 0L;
        queries = 0L;
        hits = 0L;
        collisions = 0L;
        reclaimed = 0L;
        rejected = 0L;
    }

    public static synchronized String status() {
        drain(256);

        return "handles="
                + GercNiagaraRuntime.indexedHandleCount()
                + " tracked=" + OWNERS.size()
                + " bindings=" + bindings
                + " transfers=" + transfers
                + " queries=" + queries
                + " hits=" + hits
                + " collisions=" + collisions
                + " reclaimed=" + reclaimed
                + " rejected=" + rejected;
    }

    @SubscribeEvent
    public static void logout(
            ClientPlayerNetworkEvent.LoggingOut event
    ) {
        clear();
        resetStatistics();
    }
}
