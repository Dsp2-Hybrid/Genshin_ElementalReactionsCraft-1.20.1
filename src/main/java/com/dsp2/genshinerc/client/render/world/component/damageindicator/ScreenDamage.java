package com.dsp2.genshinerc.client.render.world.component.damageindicator;

import com.dsp2.genshinerc.client.render.world.component.damageindicator.config.DamageIndicatorConfig;
import com.dsp2.genshinerc.client.render.world.component.damageindicator.event.DamageTracker;
import com.mojang.blaze3d.vertex.Tesselator;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderGuiEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix4f;
import org.joml.Vector4f;

import java.util.ArrayList;
import java.util.List;

@Mod.EventBusSubscriber(modid = "genshinerc", value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class ScreenDamage {
    private static final int LIMIT = 128;
    private static final int CROWDED_COUNT = 7;
    private static final long BURST_MS = 600L;

    private record Frame(Matrix4f matrix, Vec3 eye, float partial) {}
    private record Point(float x, float y) {}
    private record Bounds(float x, float y, float halfWidth, float halfHeight) {
        float overlap(Bounds b) {
            float w = Math.min(x + halfWidth, b.x + b.halfWidth) - Math.max(x - halfWidth, b.x - b.halfWidth);
            float h = Math.min(y + halfHeight, b.y + b.halfHeight) - Math.max(y - halfHeight, b.y - b.halfHeight);
            return w <= 0f || h <= 0f ? 0f : w * h;
        }
    }

    private static final class Popup {
        final TextParticle particle;
        final boolean reaction;
        final long born;
        final Vec3 origin;
        Bounds bounds;

        Popup(TextParticle particle, boolean reaction) {
            this.particle = particle;
            this.reaction = reaction;
            this.born = Util.getMillis();
            this.origin = particle.position(1f);
        }
    }

    private static final List<Popup> POPUPS = new ArrayList<>();
    private static ClientLevel level;
    private static Frame frame;
    private static boolean mode;

    private ScreenDamage() {}

    public static boolean enabled() {
        ClientLevel current = Minecraft.getInstance().level;
        DamageIndicatorConfig cfg = DamageIndicatorConfig.get();
        boolean next = cfg.serverEnabled && cfg.indicatorEnabled && cfg.screenDamageEnabled;
        if (level != current || mode != next) {
            level = current;
            mode = next;
            POPUPS.clear();
            frame = null;
            DamageTracker.clearParticles();
        }
        return mode;
    }

    public static void add(TextParticle particle) {
        add(particle, false);
    }

    public static void add(TextParticle particle, boolean reaction) {
        if (!enabled() || level == null) return;
        if (POPUPS.size() >= LIMIT) {
            int discard = 0;
            while (discard < POPUPS.size() && POPUPS.get(discard).reaction) discard++;
            if (discard == POPUPS.size() && !reaction) return;
            POPUPS.remove(discard == POPUPS.size() ? 0 : discard);
        }
        POPUPS.add(new Popup(particle, reaction));
    }

    @SubscribeEvent
    public static void tick(TickEvent.ClientTickEvent event) {
        if (event.phase == TickEvent.Phase.END && enabled() && !Minecraft.getInstance().isPaused()) {
            POPUPS.removeIf(popup -> popup.particle.tick());
        }
    }

    @SubscribeEvent
    public static void capture(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES || !enabled()) return;
        frame = POPUPS.isEmpty() ? null : new Frame(
                new Matrix4f(event.getProjectionMatrix()).mul(event.getPoseStack().last().pose()),
                event.getCamera().getPosition(), event.getPartialTick());
    }

    @SubscribeEvent
    public static void draw(RenderGuiEvent.Post event) {
        Frame captured = frame;
        frame = null;
        Minecraft mc = Minecraft.getInstance();
        if (!enabled() || captured == null || mc.level != level || mc.options.hideGui) return;

        var gui = event.getGuiGraphics();
        int width = gui.guiWidth();
        int height = gui.guiHeight();
        long now = Util.getMillis();
        List<Popup> placed = new ArrayList<>(POPUPS.size());
        for (Popup popup : POPUPS) {
            if (popup.bounds != null) placed.add(popup);
        }
        for (int pass = 0; pass < 2; pass++) {
            boolean reaction = pass == 0;
            for (Popup popup : POPUPS) {
                if (popup.reaction != reaction || popup.bounds != null) continue;
                Point home = project(captured, popup.origin, width, height);
                if (home == null) continue;
                popup.bounds = place(popup, home, mc.font, width, height, now, placed);
                if (popup.bounds != null) placed.add(popup);
            }
        }
        if (placed.isEmpty()) return;

        gui.flush();
        var buffers = MultiBufferSource.immediate(Tesselator.getInstance().getBuilder());
        for (int pass = 0; pass < 2; pass++) {
            boolean reaction = pass == 1;
            for (Popup popup : POPUPS) {
                if (popup.bounds == null || popup.reaction != reaction) continue;
                popup.particle.renderScreen(gui.pose(), buffers, captured.partial(), popup.bounds.x(), popup.bounds.y());
            }
            buffers.endBatch();
        }
    }

    private static Point project(Frame frame, Vec3 origin, int width, int height) {
        Vec3 delta = origin.subtract(frame.eye());
        Vector4f clip = frame.matrix().transform(new Vector4f((float) delta.x, (float) delta.y, (float) delta.z, 1f));
        if (!(clip.w > 0.001f) || Math.abs(clip.z) > clip.w
                || Math.abs(clip.x) > clip.w || Math.abs(clip.y) > clip.w) return null;
        float x = (0.5f + 0.5f * clip.x / clip.w) * width;
        float y = (0.5f - 0.5f * clip.y / clip.w) * height;
        return Float.isFinite(x) && Float.isFinite(y) ? new Point(x, y) : null;
    }

    private static Bounds place(Popup popup, Point home, Font font, int width, int height, long now, List<Popup> placed) {
        float[] footprint = popup.particle.screenFootprint(font);
        float hw = footprint[0];
        float hh = footprint[1];
        if (!Float.isFinite(hw) || !Float.isFinite(hh)) return null;
        float xMin = Math.min(hw + 2f, width * 0.5f);
        float yMin = Math.min(hh + 2f, height * 0.5f);
        float xMax = width - xMin;
        float yMax = height - yMin;
        float x = Mth.clamp(home.x(), xMin, xMax);
        float y = Mth.clamp(home.y() + (popup.reaction ? -hh * 0.55f : 0f), yMin, yMax);
        float stepX = Math.max(12f, Math.min(25f, hw * 0.55f));
        float stepY = Math.max(8f, Math.min(19f, hh * 0.86f));
        Bounds best = null;
        float bestScore = Float.POSITIVE_INFINITY;
        int nearby = 0;
        for (Popup other : placed) {
            Bounds b = other.bounds;
            if (now - other.born <= BURST_MS && Math.abs(b.x() - x) <= 95f + hw
                    && Math.abs(b.y() - y) <= 62f + hh) nearby++;
        }

        for (int ring = 0; ring <= 7; ring++) {
            int slots = ring == 0 ? 1 : 12;
            Bounds free = null;
            float freeDistance = Float.POSITIVE_INFINITY;
            for (int slot = 0; slot < slots; slot++) {
                double angle = slot * Math.PI * 2.0 / slots;
                float tx = Mth.clamp(x + (float) Math.sin(angle) * ring * stepX, xMin, xMax);
                float ty = Mth.clamp(y - (float) Math.cos(angle) * ring * stepY, yMin, yMax);
                Bounds b = new Bounds(tx, ty, hw, hh);
                float score = collision(b, placed, popup.reaction);
                float dx = (tx - x) * 1.12f;
                float dy = ty - y;
                float distance = dx * dx + dy * dy;
                if (score == 0f && distance < freeDistance) {
                    free = b;
                    freeDistance = distance;
                }
                if (score > 0f && score + distance * 0.06f < bestScore) {
                    bestScore = score + distance * 0.06f;
                    best = b;
                }
            }
            if (free != null) return free;
        }

        int stride = Math.max(5, Math.round(Math.max(width, height) / 125f));
        Bounds free = null;
        float freeDistance = Float.POSITIVE_INFINITY;
        for (float sy = yMin; ; sy = Math.min(yMax, sy + stride)) {
            for (float sx = xMin; ; sx = Math.min(xMax, sx + stride)) {
                float dx = (sx - x) * 1.12f;
                float dy = sy - y;
                float distance = dx * dx + dy * dy;
                if (distance < freeDistance) {
                    Bounds b = new Bounds(sx, sy, hw, hh);
                    if (collision(b, placed, popup.reaction) == 0f) {
                        free = b;
                        freeDistance = distance;
                    }
                }
                if (sx >= xMax) break;
            }
            if (sy >= yMax) break;
        }
        if (free != null && (nearby < CROWDED_COUNT || freeDistance < 180f * 180f || best == null)) return free;
        return nearby >= CROWDED_COUNT ? best : null;
    }

    private static float collision(Bounds candidate, List<Popup> placed, boolean reaction) {
        float score = 0f;
        for (Popup popup : placed) {
            float overlap = candidate.overlap(popup.bounds);
            if (overlap <= 0f) continue;
            if (reaction && popup.reaction) return Float.POSITIVE_INFINITY;
            score += overlap * (popup.reaction ? 6f : 1f);
        }
        return score;
    }
}
