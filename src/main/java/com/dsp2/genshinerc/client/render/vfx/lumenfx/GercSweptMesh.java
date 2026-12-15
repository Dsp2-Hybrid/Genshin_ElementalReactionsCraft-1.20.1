package com.dsp2.genshinerc.client.render.vfx.lumenfx;

import com.dsp2.genshinerc.client.render.vfx.lumenfx.mesh.GercSweptGlow;
import com.dsp2.genshinerc.client.render.vfx.lumenfx.mesh.GercSweptMaterial;
import com.dsp2.genshinerc.client.render.vfx.lumenfx.mesh.GercSweptMaterialRegistry;
import com.dsp2.genshinerc.client.render.vfx.lumenfx.mesh.GercSweptRenderType;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.logging.LogUtils;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.slf4j.Logger;
import yesman.epicfight.api.client.animation.property.TrailInfo;
import yesman.epicfight.client.particle.AbstractTrailParticle.TrailEdge;

import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

@SuppressWarnings({"deprecation", "removal"})
@Mod.EventBusSubscriber(
        modid = "genshinerc",
        value = Dist.CLIENT,
        bus = Mod.EventBusSubscriber.Bus.FORGE
)
public final class GercSweptMesh {

    public enum Mode {
        OFF,
        SOLID,
        CHECKER,
        WIRE,
        RIBBON,
        RIBBON_ALT
    }

    private static final Logger LOGGER = LogUtils.getLogger();

    private static final Map<Object, Track> TRACKS =
            new IdentityHashMap<>();

    private static final int MAX_TRACKS = 32;
    private static final int MAX_EDGES = 512;
    private static final double MAX_DISTANCE_SQR = 48.0D * 48.0D;

    private static final ResourceLocation SOLID =
            texture("vfx/niagara/debug_solid.png");

    private static final ResourceLocation CHECKER =
            texture("vfx/niagara/debug_checker.png");

    private static final ResourceLocation WIRE =
            texture("vfx/niagara/debug_wire.png");

    private static final ResourceLocation RIBBON =
            texture("lumenfx/effects/ns_slashtrail_electric_mc/t_slash_ribbon.png");

    private static final ResourceLocation RIBBON_ALT =
            texture("lumenfx/effects/ns_slashtrail_electric_mc/t_slash_ribbon_01.png");

    private static final MultiBufferSource.BufferSource BUFFERS =
            MultiBufferSource.immediate(
                    new BufferBuilder(262144)
            );

    private static Mode mode = Mode.OFF;

    private static ClientLevel currentLevel;

    private static float opacity = 0.75F;
    private static float baseFraction = 0.0F;
    private static float tipFraction = 1.0F;

    private static int tint = 0xFFAC42;

    private static long clock;
    private static long captures;
    private static long renderedQuads;
    private static long rejectedSegments;

    private static int lastQuads;
    private static int lastTracks;

    private GercSweptMesh() {
    }

    private static final class Track {

        private final LivingEntity owner;
        private final TrailInfo info;
        private final List<TrailEdge> edges;

        private long updated;
        private float correction;

        private Track(
                LivingEntity owner,
                TrailInfo info,
                List<TrailEdge> edges
        ) {
            this.owner = owner;
            this.info = info;
            this.edges = edges;
        }
    }

    private static ResourceLocation texture(String path) {
        return new ResourceLocation(
                "genshinerc",
                "textures/" + path
        );
    }

    public static void capture(
            Object key,
            LivingEntity owner,
            TrailInfo info,
            List<TrailEdge> edges,
            float correction
    ) {
        if (mode == Mode.OFF
                || edges == null
                || edges.isEmpty()
                || owner == null
                || info == null) {
            return;
        }

        Minecraft minecraft = Minecraft.getInstance();

        if (minecraft.level == null
                || minecraft.player == null
                || owner.level() != minecraft.level
                || owner.isRemoved()
                || !owner.isAlive()
                || owner.distanceToSqr(minecraft.player) > MAX_DISTANCE_SQR) {
            return;
        }

        InteractionHand hand = info.hand() == null
                ? InteractionHand.MAIN_HAND
                : info.hand();

        if (owner.getItemInHand(hand).isEmpty()) {
            return;
        }

        if (currentLevel != minecraft.level) {
            TRACKS.clear();
            currentLevel = minecraft.level;
        }

        Track track = TRACKS.get(key);

        if (track == null) {
            if (TRACKS.size() >= MAX_TRACKS) {
                return;
            }

            track = new Track(owner, info, edges);

            TRACKS.put(key, track);
        }

        track.updated = clock;

        track.correction = Float.isFinite(correction)
                ? Math.max(0.0F, correction)
                : 0.0F;

        captures++;
    }

    @SubscribeEvent
    public static void tick(
            TickEvent.ClientTickEvent event
    ) {
        if (event.phase != TickEvent.Phase.END) {
            return;
        }

        Minecraft minecraft = Minecraft.getInstance();

        if (minecraft.level != currentLevel) {
            TRACKS.clear();
            currentLevel = minecraft.level;
        }

        if (minecraft.isPaused()) {
            return;
        }

        clock++;

        Iterator<Track> iterator =
                TRACKS.values().iterator();

        while (iterator.hasNext()) {
            Track track = iterator.next();

            long maximumAge = Math.max(
                    4L,
                    track.info.trailLifetime()
                            + track.info.updateInterval()
                            + 3L
            );

            if (track.owner.isRemoved()
                    || track.owner.level() != minecraft.level
                    || clock - track.updated > maximumAge
                    || track.edges.isEmpty()) {
                iterator.remove();
            }
        }
    }

    @SubscribeEvent
    public static void render(
            RenderLevelStageEvent event
    ) {
        if (event.getStage()
                != RenderLevelStageEvent.Stage.AFTER_PARTICLES) {
            return;
        }

        lastQuads = 0;
        lastTracks = 0;

        if (mode == Mode.OFF || TRACKS.isEmpty()) {
            return;
        }

        Minecraft minecraft = Minecraft.getInstance();

        if (minecraft.level == null
                || minecraft.player == null
                || minecraft.level != currentLevel) {
            return;
        }

        ResourceLocation texture = switch (mode) {
            case SOLID -> SOLID;
            case CHECKER -> CHECKER;
            case WIRE -> WIRE;
            case RIBBON -> RIBBON;
            case RIBBON_ALT -> RIBBON_ALT;
            default -> null;
        };

        if (texture == null) {
            return;
        }

        PoseStack poseStack = event.getPoseStack();

        Vec3 camera = event.getCamera().getPosition();

        float partial = Mth.clamp(
                event.getPartialTick(),
                0.0F,
                1.0F
        );

        boolean ribbon =
                mode == Mode.RIBBON
                        || mode == Mode.RIBBON_ALT;

        boolean custom =
                ribbon && GercSweptMaterial.active();

        poseStack.pushPose();

        try {
            PoseStack.Pose pose = poseStack.last();

            if (!custom) {
                drawBatch(
                        TRACKS.values(),
                        pose,
                        camera,
                        partial,
                        RenderType.entityTranslucentEmissive(
                                texture
                        )
                );
            } else {
                Map<GercSweptMaterial.Profile, List<Track>> groups =
                        new LinkedHashMap<>();

                for (Track track : TRACKS.values()) {
                    if (!visible(track, minecraft)) {
                        continue;
                    }

                    InteractionHand hand =
                            track.info.hand() == null
                                    ? InteractionHand.MAIN_HAND
                                    : track.info.hand();

                    var stack = track.owner.getItemInHand(hand);

                    GercSweptMaterial.Profile profile =
                            GercSweptMaterialRegistry.resolve(
                                    stack
                            );

                    if (profile == null) {
                        continue;
                    }

                    groups.computeIfAbsent(
                            profile,
                            ignored -> new ArrayList<>()
                    ).add(track);
                }

                ResourceLocation secondary =
                        mode == Mode.RIBBON
                                ? RIBBON_ALT
                                : RIBBON;

                RenderType materialType =
                        GercSweptRenderType.resolve(
                                texture,
                                secondary
                        );

                for (var entry : groups.entrySet()) {
                    boolean prepared =
                            GercSweptMaterial.prepare(
                                    entry.getKey()
                            );

                    RenderType selectedType =
                            prepared
                                    ? materialType
                                    : RenderType.entityTranslucentEmissive(
                                            texture
                                    );

                    drawBatch(
                            entry.getValue(),
                            pose,
                            camera,
                            partial,
                            selectedType
                    );
                }

                if (lastQuads > 0
                        && GercSweptGlow.enabled()
                        && GercSweptMaterial.active()) {

                    GercSweptGlow.render(() -> {
                        long savedRejected = rejectedSegments;

                        try {
                            for (var entry : groups.entrySet()) {
                                if (!GercSweptMaterial.prepare(
                                        entry.getKey()
                                )) {
                                    continue;
                                }

                                drawEmissionBatch(
                                        entry.getValue(),
                                        pose,
                                        camera,
                                        partial,
                                        materialType
                                );
                            }
                        } finally {
                            rejectedSegments = savedRejected;
                        }
                    });
                }
            }

            renderedQuads += lastQuads;

        } catch (RuntimeException | LinkageError error) {
            LOGGER.error(
                    "[GERC-SweptMesh] Render failed",
                    error
            );

            mode = Mode.OFF;
        } finally {
            poseStack.popPose();
        }
    }

    private static boolean visible(
            Track track,
            Minecraft minecraft
    ) {
        return minecraft.player != null
                && !track.owner.isRemoved()
                && track.owner.level() == minecraft.level
                && track.owner.distanceToSqr(
                        minecraft.player
                ) <= MAX_DISTANCE_SQR;
    }

    private static void drawBatch(
            Iterable<Track> tracks,
            PoseStack.Pose pose,
            Vec3 camera,
            float partial,
            RenderType type
    ) {
        Minecraft minecraft = Minecraft.getInstance();

        VertexConsumer consumer = BUFFERS.getBuffer(type);

        try {
            for (Track track : tracks) {
                if (!visible(track, minecraft)) {
                    continue;
                }

                int count = drawTrack(
                        track,
                        pose,
                        consumer,
                        camera,
                        partial
                );

                if (count > 0) {
                    lastTracks++;
                    lastQuads += count;
                }
            }
        } finally {
            BUFFERS.endBatch(type);
        }
    }

    private static void drawEmissionBatch(
            Iterable<Track> tracks,
            PoseStack.Pose pose,
            Vec3 camera,
            float partial,
            RenderType type
    ) {
        Minecraft minecraft = Minecraft.getInstance();

        VertexConsumer consumer = BUFFERS.getBuffer(type);

        try {
            for (Track track : tracks) {
                if (!visible(track, minecraft)) {
                    continue;
                }

                drawTrack(
                        track,
                        pose,
                        consumer,
                        camera,
                        partial
                );
            }
        } finally {
            BUFFERS.endBatch(type);
        }
    }

    private static int drawTrack(
            Track track,
            PoseStack.Pose pose,
            VertexConsumer consumer,
            Vec3 camera,
            float partial
    ) {
        List<TrailEdge> edges = track.edges;

        int size = edges.size();

        if (size < 2 || size > MAX_EDGES) {
            return 0;
        }

        int last = size - 1;

        int interpolation = Math.max(
                1,
                track.info.interpolateCount()
        );

        int lifetime = Math.max(
                1,
                track.info.trailLifetime()
        );

        boolean fadingStart =
                edges.get(0).lifetime == 1;

        boolean growingEnd =
                edges.get(last).lifetime == lifetime;

        float start = track.correction;

        if (fadingStart) {
            start += interpolation * 2.0F * partial;
        }

        float end = last;

        if (growingEnd) {
            end -= interpolation * 2.0F * (1.0F - partial);
        }

        start = Mth.clamp(start, 0.0F, last);
        end = Mth.clamp(end, 0.0F, last);

        if (end - start < 0.001F) {
            return 0;
        }

        int firstSegment = (int) Math.floor(start);
        int finalSegment = Math.min(
                last - 1,
                (int) Math.ceil(end) - 1
        );

        float fade = 1.0F;

        long sinceUpdate = clock - track.updated;

        int interval = Math.max(
                1,
                track.info.updateInterval()
        );

        if (sinceUpdate > interval) {
            fade = Mth.clamp(
                    1.0F - (
                            sinceUpdate - interval + partial
                    ) / lifetime,
                    0.0F,
                    1.0F
            );
        }

        if (fade <= 0.001F) {
            return 0;
        }

        boolean diagnostic =
                mode == Mode.SOLID
                        || mode == Mode.CHECKER
                        || mode == Mode.WIRE;

        int rgb = diagnostic
                ? 0xFFFFFF
                : tint;

        float red = ((rgb >> 16) & 255) / 255.0F;
        float green = ((rgb >> 8) & 255) / 255.0F;
        float blue = (rgb & 255) / 255.0F;

        int count = 0;

        var iterator = edges.listIterator(firstSegment);

        TrailEdge previous = iterator.next();

        for (int i = firstSegment;
             i <= finalSegment && iterator.hasNext();
             i++) {

            TrailEdge next = iterator.next();

            if (!valid(previous, next)) {
                rejectedSegments++;
                previous = next;
                continue;
            }

            double left = Math.max(
                    0.0D,
                    start - i
            );

            double right = Math.min(
                    1.0D,
                    end - i
            );

            if (right <= left) {
                previous = next;
                continue;
            }

            Vec3 base0 = previous.start.lerp(
                    next.start,
                    left
            );

            Vec3 tip0 = previous.end.lerp(
                    next.end,
                    left
            );

            Vec3 base1 = previous.start.lerp(
                    next.start,
                    right
            );

            Vec3 tip1 = previous.end.lerp(
                    next.end,
                    right
            );

            Vec3 p0 = base0.lerp(
                    tip0,
                    baseFraction
            );

            Vec3 p1 = base0.lerp(
                    tip0,
                    tipFraction
            );

            Vec3 p2 = base1.lerp(
                    tip1,
                    tipFraction
            );

            Vec3 p3 = base1.lerp(
                    tip1,
                    baseFraction
            );

            float u0 = Mth.clamp(
                    (float) ((i + left - start) / (end - start)),
                    0.0F,
                    1.0F
            );

            float u1 = Mth.clamp(
                    (float) ((i + right - start) / (end - start)),
                    0.0F,
                    1.0F
            );

            float alpha0 = opacity * fade;
            float alpha1 = opacity * fade;

            if (!diagnostic) {
                alpha0 *= smooth(u0);
                alpha1 *= smooth(u1);
            }

            if (mode == Mode.WIRE) {
                u0 = 0.0F;
                u1 = 1.0F;
            }

            vertex(
                    consumer, pose, camera,
                    p0, u0, 1.0F,
                    red, green, blue, alpha0
            );

            vertex(
                    consumer, pose, camera,
                    p1, u0, 0.0F,
                    red, green, blue, alpha0
            );

            vertex(
                    consumer, pose, camera,
                    p2, u1, 0.0F,
                    red, green, blue, alpha1
            );

            vertex(
                    consumer, pose, camera,
                    p3, u1, 1.0F,
                    red, green, blue, alpha1
            );

            count++;
            previous = next;
        }

        return count;
    }

    private static float smooth(float value) {
        float x = Mth.clamp(value, 0.0F, 1.0F);

        return x * x * (3.0F - 2.0F * x);
    }

    private static boolean valid(
            TrailEdge first,
            TrailEdge second
    ) {
        return finite(first.start)
                && finite(first.end)
                && finite(second.start)
                && finite(second.end)
                && first.start.distanceToSqr(first.end) <= 256.0D
                && second.start.distanceToSqr(second.end) <= 256.0D
                && first.start.distanceToSqr(second.start) <= 64.0D
                && first.end.distanceToSqr(second.end) <= 64.0D;
    }

    private static boolean finite(Vec3 value) {
        return value != null
                && Double.isFinite(value.x)
                && Double.isFinite(value.y)
                && Double.isFinite(value.z);
    }

    private static void vertex(
            VertexConsumer consumer,
            PoseStack.Pose pose,
            Vec3 camera,
            Vec3 position,
            float u,
            float v,
            float r,
            float g,
            float b,
            float a
    ) {
        consumer.vertex(
                        pose.pose(),
                        (float) (position.x - camera.x),
                        (float) (position.y - camera.y),
                        (float) (position.z - camera.z)
                )
                .color(r, g, b, a)
                .uv(u, v)
                .overlayCoords(OverlayTexture.NO_OVERLAY)
                .uv2(LightTexture.FULL_BRIGHT)
                .normal(
                        pose.normal(),
                        0.0F,
                        1.0F,
                        0.0F
                )
                .endVertex();
    }

    public static void setMode(Mode value) {
        TRACKS.clear();
        mode = value;
    }

    public static Mode mode() {
        return mode;
    }

    public static void setOpacity(float value) {
        opacity = Mth.clamp(value, 0.0F, 1.0F);
    }

    public static void setRange(float base, float tip) {
        if (Float.isFinite(base)
                && Float.isFinite(tip)
                && tip > base) {
            baseFraction = base;
            tipFraction = tip;
        }
    }

    public static void setTint(int value) {
        tint = value & 0xFFFFFF;
    }

    public static String status() {
        return "mode=" + mode
                + " active=" + TRACKS.size()
                + " drawn=" + lastTracks
                + " quads=" + lastQuads
                + " totalQuads=" + renderedQuads
                + " captures=" + captures
                + " rejected=" + rejectedSegments
                + " opacity=" + opacity
                + " range=" + baseFraction + ".." + tipFraction;
    }

    @SubscribeEvent
    public static void logout(
            ClientPlayerNetworkEvent.LoggingOut event
    ) {
        TRACKS.clear();
        currentLevel = null;
    }
}