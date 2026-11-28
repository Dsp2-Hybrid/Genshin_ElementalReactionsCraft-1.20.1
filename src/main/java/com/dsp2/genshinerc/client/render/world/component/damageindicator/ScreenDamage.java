package com.dsp2.genshinerc.client.render.world.component.damageindicator;

import com.dsp2.genshinerc.client.render.world.component.damageindicator.config.DamageIndicatorConfig;
import com.dsp2.genshinerc.client.render.world.component.damageindicator.event.DamageTracker;
import com.mojang.blaze3d.vertex.Tesselator;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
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
    private static final int LIMIT = 192;
    private static final int REACTION_RESERVE = 16;
    private static final int CROWDED_COUNT = 7;
    private static final long BURST_MS = 600L;
    private static final long BIRTH_RESERVATION_MS = 450L;

    private record Frame(Matrix4f matrix, Vec3 eye, float partial) {}

    private record Point(float x, float y) {
        boolean onScreen(int width, int height) {
            return x >= 0f && x <= width && y >= 0f && y <= height;
        }
    }

    private record Bounds(float x, float y, float hw, float hh) {
        float overlap(Bounds other) {
            if (other == null) return 0f;
            float w = Math.min(x + hw, other.x + other.hw) - Math.max(x - hw, other.x - other.hw);
            float h = Math.min(y + hh, other.y + other.hh) - Math.max(y - hh, other.y - other.hh);
            return w > 0f && h > 0f ? w * h : 0f;
        }

        boolean near(Bounds other) {
            return other != null && Math.abs(x - other.x) <= Math.max(94f, hw + other.hw + 38f)
                    && Math.abs(y - other.y) <= Math.max(64f, hh + other.hh + 32f);
        }

        boolean visible(int width, int height) {
            return x + hw >= 0f && x - hw <= width && y + hh >= 0f && y - hh <= height;
        }
    }

    private static final class Popup {
        final TextParticle particle;
        final boolean reaction;
        final long born;
        final Vec3 origin;
        boolean assigned;
        float dx;
        float dy;
        float hw;
        float hh;

        Popup(TextParticle particle, boolean reaction) {
            this.particle = particle;
            this.reaction = reaction;
            born = Util.getMillis();
            origin = particle.position(1f);
        }
    }

    private static final class Projected {
        final Popup popup;
        final Point current;
        final Point birth;
        Bounds live;
        Bounds reserved;
        boolean raised;

        Projected(Popup popup, Point current, Point birth) {
            this.popup = popup;
            this.current = current;
            this.birth = birth;
            if (popup.assigned) updateBounds();
        }

        void updateBounds() {
            live = bounds(current, popup.dx, popup.dy);
            reserved = bounds(birth, popup.dx, popup.dy);
        }

        Bounds bounds(Point point, float dx, float dy) {
            return point == null ? null : new Bounds(point.x() + dx, point.y() + dy, popup.hw, popup.hh);
        }
    }

    private record Offset(float x, float y) {}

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
        if (POPUPS.size() >= (reaction ? LIMIT : LIMIT - REACTION_RESERVE)) return;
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
        List<Projected> projected = new ArrayList<>(POPUPS.size());
        List<Projected> occupied = new ArrayList<>(POPUPS.size());
        for (Popup popup : POPUPS) {
            Point current = project(captured, popup.particle.position(captured.partial()), width, height);
            Point birth = now - popup.born <= BIRTH_RESERVATION_MS
                    ? project(captured, popup.origin, width, height) : null;
            Projected item = new Projected(popup, current, birth);
            projected.add(item);
            if (popup.assigned && (item.live != null || item.reserved != null)) occupied.add(item);
        }

        List<Projected> visible = new ArrayList<>(projected.size());
        for (Projected item : projected) {
            Popup popup = item.popup;
            if (!popup.assigned && item.current != null && item.current.onScreen(width, height)) {
                float[] footprint = popup.particle.screenFootprint(mc.font);
                if (Float.isFinite(footprint[0]) && Float.isFinite(footprint[1])) {
                    popup.hw = footprint[0];
                    popup.hh = footprint[1];
                    Offset offset = findOffset(item, occupied, width, height, now);
                    popup.dx = offset.x();
                    popup.dy = offset.y();
                    popup.assigned = true;
                    item.updateBounds();
                    occupied.add(item);
                }
            }
            if (item.live != null && item.live.visible(width, height)) visible.add(item);
        }
        if (visible.isEmpty()) return;

        boolean hasRaised = markCrowdedReactions(visible, now);
        gui.flush();
        var buffers = MultiBufferSource.immediate(Tesselator.getInstance().getBuilder());
        for (Projected item : visible) {
            if (!item.raised) {
                item.popup.particle.renderScreen(gui.pose(), buffers, captured.partial(), item.live.x(), item.live.y());
            }
        }
        buffers.endBatch();
        if (hasRaised) {
            for (Projected item : visible) {
                if (item.raised) {
                    item.popup.particle.renderScreen(gui.pose(), buffers, captured.partial(), item.live.x(), item.live.y());
                }
            }
            buffers.endBatch();
        }
    }

    private static Point project(Frame frame, Vec3 position, int width, int height) {
        Vec3 delta = position.subtract(frame.eye());
        Vector4f clip = frame.matrix().transform(new Vector4f((float) delta.x, (float) delta.y, (float) delta.z, 1f));
        if (!(clip.w > 0.001f) || Math.abs(clip.z) > clip.w) return null;
        float x = (0.5f + 0.5f * clip.x / clip.w) * width;
        float y = (0.5f - 0.5f * clip.y / clip.w) * height;
        return Float.isFinite(x) && Float.isFinite(y) ? new Point(x, y) : null;
    }

    private static Offset findOffset(Projected item, List<Projected> occupied, int width, int height, long now) {
        Bounds live = item.bounds(item.current, 0f, 0f);
        Bounds birth = item.bounds(item.birth, 0f, 0f);
        float padX = Math.min(live.hw() + 1f, width * 0.5f);
        float padY = Math.min(live.hh() + 1f, height * 0.5f);
        Search search = new Search(item, occupied, padX - live.x(), width - padX - live.x(),
                padY - live.y(), height - padY - live.y());
        search.tryAt(0f, 0f);
        if (search.free != null) return search.free;

        int nearby = 0;
        for (Projected other : occupied) {
            if (now - other.popup.born <= BURST_MS
                    && (live.near(other.live) || (birth != null && birth.near(other.reserved)))) nearby++;
        }
        boolean crowded = nearby >= CROWDED_COUNT;
        float centerX = Mth.clamp(0f, search.minX, search.maxX);
        float centerY = Mth.clamp(0f, search.minY, search.maxY);
        float stepX = Mth.clamp(live.hw() * 0.45f, 6f, 12f);
        float stepY = Mth.clamp(live.hh() * 0.65f, 4f, 8f);

        for (int ring = 1; ring <= (crowded ? 3 : 6); ring++) {
            for (int slot = 0; slot < 16; slot++) {
                double angle = slot * Math.PI / 8.0;
                search.tryAt(centerX + (float) Math.sin(angle) * ring * stepX,
                        centerY - (float) Math.cos(angle) * ring * stepY);
            }
            if (search.free != null) return search.free;
        }

        if (!crowded && occupied.size() <= 16) {
            List<Float> xs = new ArrayList<>();
            List<Float> ys = new ArrayList<>();
            xs.add(centerX);
            xs.add(search.minX);
            xs.add(search.maxX);
            ys.add(centerY);
            ys.add(search.minY);
            ys.add(search.maxY);
            for (Projected other : occupied) {
                addEdges(xs, ys, live, other.live);
                addEdges(xs, ys, birth, other.reserved);
            }
            for (float y : ys) {
                for (float x : xs) search.tryAt(x, y);
            }
        }
        return search.free != null ? search.free : search.best;
    }

    private static void addEdges(List<Float> xs, List<Float> ys, Bounds from, Bounds other) {
        if (from == null || other == null) return;
        float dx = other.x() - from.x();
        float dy = other.y() - from.y();
        float hw = from.hw() + other.hw() + 0.05f;
        float hh = from.hh() + other.hh() + 0.05f;
        xs.add(dx - hw);
        xs.add(dx + hw);
        ys.add(dy - hh);
        ys.add(dy + hh);
    }

    private static final class Search {
        final Projected item;
        final List<Projected> occupied;
        final float minX;
        final float maxX;
        final float minY;
        final float maxY;
        Offset free;
        Offset best;
        double freeDistance = Double.POSITIVE_INFINITY;
        double bestScore = Double.POSITIVE_INFINITY;

        Search(Projected item, List<Projected> occupied, float minX, float maxX, float minY, float maxY) {
            this.item = item;
            this.occupied = occupied;
            this.minX = minX;
            this.maxX = maxX;
            this.minY = minY;
            this.maxY = maxY;
            best = new Offset(Mth.clamp(0f, minX, maxX), Mth.clamp(0f, minY, maxY));
        }

        void tryAt(float dx, float dy) {
            dx = Mth.clamp(dx, minX, maxX);
            dy = Mth.clamp(dy, minY, maxY);
            double distance = (double) dx * dx * 1.15 + (double) dy * dy;
            if (distance >= freeDistance) return;

            Bounds live = item.bounds(item.current, dx, dy);
            Bounds birth = item.bounds(item.birth, dx, dy);
            double cost = 0.0;
            for (Projected other : occupied) {
                float currentOverlap = live.overlap(other.live);
                float birthOverlap = birth == null ? 0f : birth.overlap(other.reserved);
                cost += (currentOverlap + birthOverlap * 0.65) * (other.popup.reaction ? 2.5 : 1.0);
            }

            if (cost == 0.0) {
                free = new Offset(dx, dy);
                freeDistance = distance;
            } else {
                double score = cost + distance * 0.035;
                if (score < bestScore) {
                    best = new Offset(dx, dy);
                    bestScore = score;
                }
            }
        }
    }

    private static boolean markCrowdedReactions(List<Projected> visible, long now) {
        if (visible.size() <= CROWDED_COUNT) return false;
        boolean raised = false;
        for (Projected item : visible) {
            if (!item.popup.reaction) continue;
            int nearby = 0;
            boolean intersectsNumber = false;
            for (Projected other : visible) {
                if (other == item || !item.live.near(other.live)) continue;
                if (now - other.popup.born <= BURST_MS) nearby++;
                if (!other.popup.reaction && item.live.overlap(other.live) > 0f) intersectsNumber = true;
            }
            if (nearby >= CROWDED_COUNT && intersectsNumber) {
                item.raised = true;
                raised = true;
            }
        }
        return raised;
    }
}
