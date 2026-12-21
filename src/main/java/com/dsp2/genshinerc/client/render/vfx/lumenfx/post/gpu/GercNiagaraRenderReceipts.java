package com.dsp2.genshinerc.client.render.vfx.lumenfx.post.gpu;

import com.dsp2.genshinerc.client.render.vfx.lumenfx.GercNiagaraRuntime;
import com.dsp2.genshinerc.client.render.vfx.lumenfx.post.GercNiagaraDrawPlan;
import com.dsp2.genshinerc.client.render.vfx.lumenfx.post.GercNiagaraDrawProfile;
import com.dsp2.genshinerc.client.render.vfx.lumenfx.post.GercNiagaraStyle;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Mod.EventBusSubscriber(
        modid = "genshinerc",
        value = Dist.CLIENT,
        bus = Mod.EventBusSubscriber.Bus.FORGE
)
public final class GercNiagaraRenderReceipts {

    public record Receipt(
            long instanceId,
            ResourceLocation source,
            GercNiagaraDrawProfile profile,
            long frameSequence,
            long completedAt,
            boolean styleApplied,
            boolean bloomApplied
    ) {
        public boolean recent(long now) {
            long elapsed = now - completedAt;

            return elapsed >= 0L
                    && elapsed <= 300_000_000L;
        }
    }

    private static final Map<Long, Receipt> RECEIPTS =
            new HashMap<>();

    private static long vesperStyles, vesperBlooms;
    private static long lastVesperStyle = Long.MIN_VALUE, lastVesperBloom = Long.MIN_VALUE;

    public static synchronized String vesperStatus() {
        return "Vesper GPU | styleFrames=" + vesperStyles + " bloomFrames=" + vesperBlooms;
    }

    private static long captures;
    private static long styleApplications;
    private static long bloomApplications;
    private static long expired;

    private static int cleanupTicks;

    private GercNiagaraRenderReceipts() {
    }

    public static synchronized void completed(
            List<?> batches,
            GercNiagaraDrawProfile profile,
            long frameSequence,
            boolean styleApplied,
            boolean bloomApplied
    ) {
        if (batches == null
                || batches.isEmpty()
                || profile == null
                || (!styleApplied && !bloomApplied)) {
            return;
        }

        GercNiagaraDrawPlan.Snapshot plan =
                GercNiagaraDrawPlan.current();

        if (plan.empty()) {
            return;
        }

        long now = System.nanoTime();

        for (Object batch : batches) {
            Object frame =
                    GercNiagaraBatchRuns.frame(batch);

            if (frame == null) {
                continue;
            }

            GercNiagaraDrawPlan.Entry entry =
                    GercNiagaraGpuOwners.resolve(
                            frame,
                            plan
                    );

            if (entry == null) continue;
            if (entry.source().equals(com.dsp2.genshinerc.client.render.vfx.lumenfx.GercNiagaraRegistry.VESPER_ORBIT.source())
                    && GercNiagaraBatchRuns.profile(entry, frame).equals(profile)) {
                if (styleApplied && lastVesperStyle != frameSequence) {
                    vesperStyles++;
                    lastVesperStyle = frameSequence;
                }
                if (bloomApplied && lastVesperBloom != frameSequence) {
                    vesperBlooms++;
                    lastVesperBloom = frameSequence;
                }
            }
            // Renderer overrides must not replace the owner's light colour receipt.
            if (!entry.profile().equals(profile)) continue;

            long id = entry.instanceId();

            Receipt previous = RECEIPTS.get(id);

            boolean sameFrame = previous != null
                    && previous.frameSequence() == frameSequence
                    && previous.profile().equals(profile)
                    && previous.source().equals(entry.source());

            boolean previousStyle =
                    sameFrame && previous.styleApplied();

            boolean previousBloom =
                    sameFrame && previous.bloomApplied();

            if (!sameFrame) {
                captures++;
            }

            if (styleApplied && !previousStyle) {
                styleApplications++;
            }

            if (bloomApplied && !previousBloom) {
                bloomApplications++;
            }

            RECEIPTS.put(
                    id,
                    new Receipt(
                            id,
                            entry.source(),
                            profile,
                            frameSequence,
                            now,
                            styleApplied || previousStyle,
                            bloomApplied || previousBloom
                    )
            );
        }
    }

    public static synchronized Receipt find(
            long instanceId,
            ResourceLocation source
    ) {
        if (instanceId <= 0L || source == null) {
            return null;
        }

        Receipt receipt = RECEIPTS.get(instanceId);

        if (receipt == null
                || !receipt.source().equals(source)) {
            return null;
        }

        if (!receipt.recent(System.nanoTime())) {
            RECEIPTS.remove(instanceId);
            expired++;

            return null;
        }

        return receipt;
    }

    public static GercNiagaraStyle.Profile appliedStyle(
            long instanceId,
            ResourceLocation source
    ) {
        if (!GercNiagaraStyle.available()
                || !GercNiagaraGroupRouter.enabled()) {
            return GercNiagaraStyle.builder();
        }

        Receipt receipt = find(
                instanceId,
                source
        );

        if (receipt == null || !receipt.styleApplied()) {
            return GercNiagaraStyle.builder();
        }

        GercNiagaraStyle.Profile expected =
                GercNiagaraStyle.resolveForDraw(source);

        GercNiagaraStyle.Profile applied =
                receipt.profile().style();

        return expected.equals(applied)
                ? applied
                : GercNiagaraStyle.builder();
    }

    public static synchronized void forget(
            long instanceId
    ) {
        RECEIPTS.remove(instanceId);
    }

    public static synchronized void clear() {
        RECEIPTS.clear();
    }

    public static synchronized String status() {
        return "tracked=" + RECEIPTS.size()
                + " captures=" + captures
                + " style=" + styleApplications
                + " bloom=" + bloomApplications
                + " expired=" + expired;
    }

    @SubscribeEvent
    public static void tick(
            TickEvent.ClientTickEvent event
    ) {
        if (event.phase != TickEvent.Phase.END) {
            return;
        }

        if (++cleanupTicks < 10) {
            return;
        }

        cleanupTicks = 0;

        long now = System.nanoTime();

        synchronized (GercNiagaraRenderReceipts.class) {
            RECEIPTS.entrySet().removeIf(entry ->
                    !entry.getValue().recent(now)
                            || GercNiagaraRuntime.get(
                                    entry.getKey()
                            ) == null
            );
        }
    }

    @SubscribeEvent
    public static void logout(
            ClientPlayerNetworkEvent.LoggingOut event
    ) {
        clear();
        cleanupTicks = 0;
    }
}
