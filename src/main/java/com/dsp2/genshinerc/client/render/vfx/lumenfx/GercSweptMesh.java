package com.dsp2.genshinerc.client.render.vfx.lumenfx;

import com.dsp2.genshinerc.client.render.vfx.lumenfx.mesh.GercSweptGlow;
import com.dsp2.genshinerc.client.render.vfx.lumenfx.mesh.GercSweptMaterial;
import com.dsp2.genshinerc.client.render.vfx.lumenfx.mesh.GercSweptMaterialRegistry;
import com.dsp2.genshinerc.client.render.vfx.lumenfx.mesh.GercSweptRenderType;
import com.dsp2.genshinerc.client.render.vfx.lumenfx.mesh.GercSlashSheet;
import com.dsp2.genshinerc.client.render.vfx.lumenfx.post.GercShaderpackDetection;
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
        RIBBON_ALT,
        SHEET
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

    // Opt-in: record one local swing for an exact replay of the EF edge window, not a circular stand-in.
    private static long traceUntil;
    private static int traceFrames;
    private static double nextTraceSample;
    private static Track traced;
    private static Vec3 traceOrigin;

    static void armVesperTrace() {
        traced = null;
        traceOrigin = null;
        traceUntil = clock + 200;
        traceFrames = 12;
        nextTraceSample = Double.NEGATIVE_INFINITY;
    }

    private static void trace(Track track, float start, float end, float fade, float partial,
                              PoseStack.Pose pose, Vec3 camera) {
        // Do not exhaust all 12 samples at the start of the swing on high-FPS clients.
        double time=clock+(double)partial;
        if (time<nextTraceSample) return;
        if (traceFrames == 0 || track.info == null || track.owner != Minecraft.getInstance().player
                || track.edges.size() > 512 || (traced != null && traced != track)) return;
        if (traced == null) {
            traced = track;
            traceOrigin = track.edges.get(0).start;
        }
        if (traceOrigin == null) return;
        var data = new StringBuilder();
        for (var edge : track.edges) {
            if (edge == null || !finite(edge.start) || !finite(edge.end)) return;
            for (var p : new Vec3[]{edge.start,edge.end}) {
                data.append(Math.round((p.x-traceOrigin.x)*4096)).append(',')
                        .append(Math.round((p.y-traceOrigin.y)*4096)).append(',')
                        .append(Math.round((p.z-traceOrigin.z)*4096)).append(',');
            }
        }
        // Input to the vertex shader is pose * (position - camera). Fold the relative
        // trace origin into the transform; no absolute camera or player position is logged.
        Vec3 offset=traceOrigin.subtract(camera);
        var clip=new org.joml.Matrix4f(com.mojang.blaze3d.systems.RenderSystem.getProjectionMatrix())
                .mul(com.mojang.blaze3d.systems.RenderSystem.getModelViewMatrix()).mul(pose.pose())
                .translate((float)offset.x,(float)offset.y,(float)offset.z);
        var matrix=new StringBuilder();
        for (float value:clip.get(new float[16])) matrix.append(value).append(',');
        var window=Minecraft.getInstance().getWindow();
        LOGGER.info("[VesperTrace] frame={} t={} start={} end={} fade={} range={},{} origin={} pack={} "
                        + "rev=R6 strokes={} viewport={},{} clip={} edges4096={}",
                12-traceFrames,time,start,end,fade,track.sheet.base(),track.sheet.tip(),
                track.anchor.offset(track.edges.get(0)),shaderpackReplay(),track.geometry.size(),
                window.getWidth(),window.getHeight(),matrix,data);
        nextTraceSample=time+.5;
        traceFrames--;
    }

    private static int lastQuads;
    private static int lastTracks;

    private GercSweptMesh() {
    }

    private static final class Track {

        private final LivingEntity owner;
        private final TrailInfo info;
        private final List<TrailEdge> edges;

        private GercSlashTrails.Sheet sheet;
        private GercBladePath.Anchor anchor;
        private GercVesperEmitters emitters;
        private List<GercBladePath.Stroke> geometry;
        private List<GercVesperSweep.Geometry> surface;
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

        var binding = mode == Mode.SHEET ? GercSlashTrails.resolve(owner.getItemInHand(hand)) : null;
        if (mode == Mode.SHEET && (binding == null)) {
            TRACKS.remove(key);
            return;
        }
        Track track = TRACKS.get(key);
        if (track != null && (track.owner != owner || track.edges != edges || track.info != info
                || !java.util.Objects.equals(track.sheet, binding))) {
            TRACKS.remove(key);
            track = null;
        }

        if (track == null) {
            if (TRACKS.size() >= MAX_TRACKS) {
                return;
            }

            track = new Track(owner, info, edges);

            track.sheet = binding;
            if (binding != null) track.anchor = new GercBladePath.Anchor();
            TRACKS.put(key, track);
        }

        if (track.anchor != null) track.anchor.capture(edges, track.sheet.base(), track.sheet.tip());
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
        if (previewLevel != null && previewLevel != minecraft.level) previewSheet(null);

        if (minecraft.isPaused()) {
            return;
        }

        clock++;
        if (clock > traceUntil || traceFrames == 0) {
            traceFrames = 0;
            traced = null;
            traceOrigin = null;
        }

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
        var stage = event.getStage();
        if (stage != RenderLevelStageEvent.Stage.AFTER_PARTICLES && stage != RenderLevelStageEvent.Stage.AFTER_LEVEL) return;
        if (stage == RenderLevelStageEvent.Stage.AFTER_LEVEL && worldFrame == null) return;
        if (GercShaderpackDetection.shadowPass()) return;
        // Vanilla clouds run after particles too; replay before the hand depth clear.
        boolean late = mode == Mode.SHEET || preview != null;
        if (stage == RenderLevelStageEvent.Stage.AFTER_PARTICLES) {
            worldFrame = null;
            if (preview == null && (mode == Mode.OFF || TRACKS.isEmpty())) {
                lastQuads = lastTracks = 0;
                return;
            }
            if (late) {
                var snapshot = new PoseStack();
                snapshot.last().pose().set(event.getPoseStack().last().pose());
                snapshot.last().normal().set(event.getPoseStack().last().normal());
                worldFrame = new WorldFrame(snapshot.last(),event.getCamera().getPosition(),
                        new org.joml.Matrix4f(event.getProjectionMatrix()),
                        new org.joml.Matrix4f(com.mojang.blaze3d.systems.RenderSystem.getModelViewMatrix()),
                        GercShaderpackDetection.inspect().shaderpack());
                return;
            }
        } else if (!late) {
            worldFrame = null;
            return;
        }
        try { drawFrame(event); } finally { worldFrame=null; }
    }

    private record WorldFrame(PoseStack.Pose pose,Vec3 camera,org.joml.Matrix4f projection,org.joml.Matrix4f modelView, boolean shaderpack) {}
    private static boolean shaderpackReplay() { return worldFrame != null && worldFrame.shaderpack(); }
    private static WorldFrame worldFrame;
    private static void drawFrame(RenderLevelStageEvent event) {
        lastQuads = 0;
        lastTracks = 0;

        if (preview != null) renderPreview(event);
        if (mode == Mode.OFF || TRACKS.isEmpty()) {
            return;
        }

        Minecraft minecraft = Minecraft.getInstance();

        if (minecraft.level == null
                || minecraft.player == null
                || minecraft.level != currentLevel) {
            return;
        }

        if (mode == Mode.SHEET) {
            renderSheet(event, TRACKS.values());
            renderedQuads += lastQuads;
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

    private static GercSlashTrails.Sheet preview;
    private static long previewStart;
    private static GercVesperEmitters previewEmitters;
    private static ClientLevel previewLevel;

    public static void previewSheet(GercSlashTrails.Sheet style) {
        preview = style;
        previewEmitters = null;
        previewStart = clock;
        previewLevel = style == null ? null : Minecraft.getInstance().level;
    }

    private static void renderPreview(RenderLevelStageEvent event) {
        var mc = Minecraft.getInstance();
        double age = clock - previewStart + event.getPartialTick();
        if (mc.level != previewLevel || mc.player == null || age >= 60) {
            previewSheet(null);
            return;
        }
        var camera = event.getCamera();
        Vec3 center = camera.getPosition().add(new Vec3(camera.getLookVector()).scale(3)).add(0, -0.65, 0);
        Vec3 right = new Vec3(camera.getLeftVector()).scale(-1);
        Vec3 up = new Vec3(camera.getUpVector());
        double progress = age % 20 / 14.0;
        double start = Math.max(0, progress - 0.62);
        double end = Math.min(1, progress);
        List<TrailEdge> edges = new ArrayList<>(49);
        for (int i = 0; i <= 48; i++) {
            double angle = -1.32 + 2.64 * (start + (end - start) * i / 48.0);
            Vec3 axis = right.scale(Math.sin(angle)).add(up.scale(Math.cos(angle)));
            edges.add(new TrailEdge(center.add(axis.scale(0.52)), center.add(axis.scale(1.63)), 2));
        }
        Track track = new Track(mc.player, null, edges);
        track.sheet = preview;
        if (preview.palette() == GercSlashTrails.Palette.VESPER) {
            if (previewEmitters == null) previewEmitters = new GercVesperEmitters();
            track.emitters = previewEmitters;
        }
        track.updated = clock;
        renderSheet(event, List.of(track));
    }

    private static void renderSheet(RenderLevelStageEvent event, Iterable<Track> tracks) {
        float partial = Mth.clamp(event.getPartialTick(), 0f, 1f);
        RenderType type = GercSlashSheet.prepare(partial);
        var pose = worldFrame == null ? event.getPoseStack().last() : worldFrame.pose();
        var camera = worldFrame == null ? event.getCamera().getPosition() : worldFrame.camera();
        int before = lastQuads;
        Map<GercSlashTrails.Palette, List<Track>> groups = new LinkedHashMap<>();
        for (Track track : tracks) {
            // Built once in the colour pass and replayed unchanged into the matching emission target.
            track.geometry = null;
            track.surface = null;
            groups.computeIfAbsent(track.sheet.palette(), ignored -> new ArrayList<>()).add(track);
        }
        boolean hasVolume = groups.containsKey(GercSlashTrails.Palette.VESPER)
                || groups.containsKey(GercSlashTrails.Palette.VOLT);
        RenderType vesperType = hasVolume ? GercSlashSheet.vesper(partial, shaderpackReplay()) : null;
        if (type == null && vesperType == null) return;
        var mv = com.mojang.blaze3d.systems.RenderSystem.getModelViewStack();
        var sort = com.mojang.blaze3d.systems.RenderSystem.getVertexSorting();
        var projection = new org.joml.Matrix4f(com.mojang.blaze3d.systems.RenderSystem.getProjectionMatrix());
        if (worldFrame != null) {
            mv.pushPose();
            mv.last().pose().set(worldFrame.modelView());
            com.mojang.blaze3d.systems.RenderSystem.applyModelViewMatrix();
            com.mojang.blaze3d.systems.RenderSystem.setProjectionMatrix(worldFrame.projection(),sort);
        }
        boolean autoHalo = !GercSweptGlow.enabled()
                && (vesperType != null || (!shaderpackReplay() && groups.containsKey(GercSlashTrails.Palette.ASTRAL)));
        var savedHalo = GercSweptGlow.current();
        try {
            for (var entry : groups.entrySet()) {
                GercSlashSheet.palette(entry.getKey().material());
                var pass = entry.getKey().volume() ? vesperType : type;
                if (pass != null) drawBatch(entry.getValue(), pose, camera, partial, pass);
            }
            if (lastQuads > before) {
                if (!autoHalo && GercSweptGlow.enabled()) {
                    // Keep an explicitly selected profile and draw it once for the entire frame.
                    sheetGlow(groups, pose, camera, partial, type, vesperType, null);
                } else if (autoHalo) {
                    if (!shaderpackReplay() && groups.containsKey(GercSlashTrails.Palette.ASTRAL)) {
                        GercSweptGlow.use(GercSweptGlow.builder().intensity(.56f).radius(1.45f).threshold(.46f));
                        sheetGlow(groups, pose, camera, partial, type, null, GercSlashTrails.Palette.ASTRAL);
                    }
                    if (vesperType != null && groups.containsKey(GercSlashTrails.Palette.VOLT)) {
                        GercSweptGlow.use(GercSweptGlow.builder().intensity(!shaderpackReplay() ? .42f : .25f)
                                .radius(1.45f).threshold(.42f).tint(1f,.82f,.62f)
                                .with(GercSweptGlow.Param.HALO,.51f).with(GercSweptGlow.Param.PROTECTION,1.14f));
                        sheetGlow(groups,pose,camera,partial,type,vesperType,GercSlashTrails.Palette.VOLT);
                    }
                    if (vesperType != null && groups.containsKey(GercSlashTrails.Palette.VESPER)
                            && GercSlashTrails.vesperView().bloom()) {
                        // The existing glow API rejects external FBOs and mismatched depth targets.
                        // Never redirect a shaderpack's pass. Replay already has its own visible material.
                        GercSweptGlow.use(GercVesperMaterial.bloom(shaderpackReplay()));
                        sheetGlow(groups, pose, camera, partial, type, vesperType, GercSlashTrails.Palette.VESPER);
                    }
                }
            }
        } catch (RuntimeException | LinkageError error) {
            LOGGER.error("[GERC] Slash sheet failed", error);
            previewSheet(null);
            if (mode == Mode.SHEET) setMode(Mode.OFF);
        } finally {
            if (worldFrame != null) {
                mv.popPose();
                com.mojang.blaze3d.systems.RenderSystem.applyModelViewMatrix();
                com.mojang.blaze3d.systems.RenderSystem.setProjectionMatrix(projection,sort);
            }
            // No geometry retained between frames or reused with a different eye position.
            for(var track:tracks) { track.surface=null; track.geometry=null; }
            if (autoHalo) { GercSweptGlow.use(savedHalo); GercSweptGlow.setEnabled(false); }
            GercSlashSheet.palette(null);
        }
    }

    private static void sheetGlow(Map<GercSlashTrails.Palette, List<Track>> groups, PoseStack.Pose pose,
                                  Vec3 camera, float partial, RenderType type, RenderType vesperType,
                                  GercSlashTrails.Palette only) {
        GercSweptGlow.render(() -> {
            long savedRejected = rejectedSegments;
            try {
                if (vesperType != null) GercSlashSheet.emission(true);
                for (var entry : groups.entrySet()) {
                    if (only != null && entry.getKey() != only) continue;
                    if (entry.getKey()==GercSlashTrails.Palette.VESPER && !GercSlashTrails.vesperView().bloom()) continue;
                    GercSlashSheet.palette(entry.getKey().material());
                    var pass = entry.getKey().volume() ? vesperType : type;
                    if (pass != null) drawEmissionBatch(entry.getValue(), pose, camera, partial, pass);
                }
            } finally {
                if (vesperType != null) GercSlashSheet.emission(false);
                rejectedSegments = savedRejected;
            }
        });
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

    // Independent world-space links and flares. Never span the blade root and tip with a quad.
    private static int constellation(List<TrailEdge> edges, float start, float end, float fade,
                                     GercSlashTrails.Sheet sheet, PoseStack.Pose pose, VertexConsumer out, Vec3 eye, double time) {
        var path = edges instanceof java.util.RandomAccess ? edges : new java.util.ArrayList<>(edges);
        var camera = Minecraft.getInstance().gameRenderer.getMainCamera();
        Vec3 right = new Vec3(camera.getLeftVector()).scale(-1);
        Vec3 up = new Vec3(camera.getUpVector());
        Vec3 previous=null, star=null, oldSide=null;
        int count=0;
        double arc=0, next=.12;
        int node=0;
        int steps=Mth.clamp((int)Math.ceil((end-start)*3),10,144);
        for(int i=0;i<=steps;i++) {
            float u=(float)i/steps;
            double x=start+(end-start)*u;
            int l=Math.min(path.size()-2,(int)x);
            TrailEdge a=path.get(l), b=path.get(l+1);
            if(!valid(a,b)||!continuous(a,b)) { previous=null; star=null; oldSide=null; continue; }
            Vec3 root=a.start.lerp(b.start,x-l), tip=a.end.lerp(b.end,x-l);
            Vec3 shaft=tip.subtract(root).scale(sheet.tip()-sheet.base());
            double length=shaft.length();
            if(length<.01) continue;
            Vec3 center=root.lerp(tip,sheet.base()).add(shaft.scale(.79+.026*Math.sin(6*u)));
            if(previous!=null) {
                Vec3 velocity=center.subtract(previous);
                double distance=velocity.length();
                if(distance<.0001) continue;
                if(distance>.48*length+.15) { previous=center; oldSide=null; star=null; continue; }
                arc+=distance/length;
                Vec3 side=velocity.cross(eye.subtract(center)).normalize();
                if(oldSide!=null && oldSide.dot(side)<0) side=side.scale(-1);
                double w=Math.min(.194,length*.112);
                Vec3 r=side.scale(w),q=oldSide==null?r:oldSide.scale(w);
                float alpha=fade*(float)Math.sin(Math.PI*u);
                if(shaderpackReplay()) {
                    float a0=fade*(float)Math.sin(Math.PI*(i-1)/steps);
                    float along=6f+(float)(i-1)/steps;
                    vertex(out,pose,eye,previous.subtract(q),along,0,1,1,1,a0);
                    vertex(out,pose,eye,previous.add(q),along,1,1,1,1,a0);
                    vertex(out,pose,eye,center.add(r),6f+u,1,1,1,1,alpha);
                    vertex(out,pose,eye,center.subtract(r),6f+u,0,1,1,1,alpha);
                    count++;
                }
                oldSide=side;
                if(arc>=next && node<14) {
                    Vec3 normal=shaft.cross(velocity).normalize();
                    double lift = .11+.07*Math.sin(node*4.1);
                    double height = Math.min(.24,length*.14);
                    Vec3 p=center.add(shaft.scale(lift)).add(normal.scale(height*Math.cos(node*2.15)));
                    if(star!=null && node%4!=0 && star.distanceTo(p)<length*.72) {
                        Vec3 v=p.subtract(star).cross(eye.subtract(p)).normalize().scale(.011);
                        vertex(out,pose,eye,star.subtract(v),3,0,1,1,1,alpha);
                        vertex(out,pose,eye,star.add(v),3,1,1,1,1,alpha);
                        vertex(out,pose,eye,p.add(v),3,1,1,1,1,alpha);
                        vertex(out,pose,eye,p.subtract(v),3,0,1,1,1,alpha);
                        count++;
                    }
                    // Faceted satellites revolve in the local swing frame, not in UV space.
                    if (node%3==1 && normal.lengthSqr()>.2) {
                        double angle=time*.16+u*3.2+node*2.4;
                        Vec3 radial=normal.scale(Math.cos(angle)).add(velocity.normalize().scale(Math.sin(angle)));
                        Vec3 gem=p.add(radial.scale(Math.min(.22,length*.125)));
                        Vec3 pole=shaft.normalize().scale(Math.min(.073,length*.043));
                        Vec3 axis=velocity.normalize().scale(.019), wing=normal.scale(.017);
                        Vec3[] ring={axis,wing,axis.scale(-1),wing.scale(-1)};
                        for (int face=0;face<4;face++) {
                            Vec3 lobe=gem.add(ring[face]), other=gem.add(ring[(face+1)%4]);
                            float light=(float)(.65+.3*Math.cos(angle+face*1.57));
                            vertex(out,pose,eye,gem.add(pole),8,0,1,.92f,.85f,alpha);
                            vertex(out,pose,eye,lobe,8,.5f,light,.72f,1,alpha);
                            vertex(out,pose,eye,gem.subtract(pole),8,1,.46f,.48f,.94f,alpha);
                            vertex(out,pose,eye,other,8,.5f,.77f,light,1,alpha);
                            count++;
                        }
                    }
                    double size=Math.min(.14,length*.085)*(.72+.28*Math.sin(node*2.7+time*.31));
                    Vec3 h=right.scale(size),v=up.scale(size);
                    vertex(out,pose,eye,p.subtract(h).subtract(v),4,0,1,1,1,alpha);
                    vertex(out,pose,eye,p.subtract(h).add(v),4,1,1,1,1,alpha);
                    vertex(out,pose,eye,p.add(h).add(v),5,1,1,1,1,alpha);
                    vertex(out,pose,eye,p.add(h).subtract(v),5,0,1,1,1,alpha);
                    count++;star=p;next=arc+.23+.115*Math.sin(node*3.86);node++;
                }
            }
            previous=center;
        }
        return count;
    }

    private static int drawSmoothedSheet(Track track, float fade, PoseStack.Pose pose, VertexConsumer out, Vec3 eye) {
        var sheet=track.sheet;
        boolean astral=sheet.palette()==GercSlashTrails.Palette.ASTRAL;
        float red=((sheet.tint()>>16)&255)/255f, green=((sheet.tint()>>8)&255)/255f, blue=(sheet.tint()&255)/255f;
        int count=0;
        for (var stroke:track.geometry) {
            var points=stroke.points();
            if (astral && GercSlashTrails.nativeRibbon()) {
                var edges=new ArrayList<TrailEdge>(points.size());
                for (var p:points) edges.add(new TrailEdge(p.root(),p.at(1),1));
                count+=constellation(edges,0,edges.size()-1,fade,new GercSlashTrails.Sheet(0,1,sheet.tint(),sheet.palette()),pose,out,eye,clock);
                continue;
            }
            double length=points.get(points.size()-1).distance();
            int lanes=astral?6:2;
            for (int i=1;i<points.size();i++) {
                var a=points.get(i-1);var b=points.get(i);
                float u=(float)(a.distance()/length),v=(float)(b.distance()/length);
                for(int k=0;k<lanes;k++) {
                    float low=(float)k/lanes,high=(float)(k+1)/lanes;
                    vertex(out,pose,eye,a.at(1-high),u,high,red,green,blue,fade);
                    vertex(out,pose,eye,a.at(1-low),u,low,red,green,blue,fade);
                    vertex(out,pose,eye,b.at(1-low),v,low,red,green,blue,fade);
                    vertex(out,pose,eye,b.at(1-high),v,high,red,green,blue,fade);
                    count++;
                }
            }
        }
        return count;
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

        if (size < 2 || size > MAX_EDGES || edges.get(0) == null || edges.get(size-1) == null) {
            return 0;
        }

        int last = size - 1;

        int interpolation = Math.max(
                1,
                track.info == null ? 1 : track.info.interpolateCount()
        );

        int lifetime = Math.max(
                1,
                track.info == null ? 3 : track.info.trailLifetime()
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
                track.info == null ? 1 : track.info.updateInterval()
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

        if (track.sheet != null) {
            if (track.geometry == null) {
                track.geometry = GercBladePath.build(edges, start, end, track.sheet.base(), track.sheet.tip(), track.anchor);
                if (track.sheet.palette().volume())
                    track.surface = GercVesperSweep.prepare(track.geometry,camera,clock+partial);
                if (track.sheet.palette()==GercSlashTrails.Palette.VESPER) {
                    if (track.emitters == null) track.emitters = new GercVesperEmitters();
                    track.emitters.advance(track.geometry,clock+partial);
                    if (traceFrames>0) trace(track,start,end,fade,partial,pose,camera);
                }
            }
            if (track.sheet.palette().volume()) {
                boolean volt=track.sheet.palette()==GercSlashTrails.Palette.VOLT;
                boolean accents=!volt && GercSlashTrails.vesperView().accents();
                int quads=GercVesperSweep.draw(track.surface,fade,pose,consumer,camera,clock+partial,volt,accents);
                return accents ? quads+track.emitters.draw(pose,consumer,camera,clock+partial,fade) : quads;
            }
            return drawSmoothedSheet(track,fade,pose,consumer,camera);
        }
        boolean diagnostic =
                mode == Mode.SOLID
                        || mode == Mode.CHECKER
                        || mode == Mode.WIRE;

        int rgb = diagnostic ? 0xFFFFFF : tint;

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

    static boolean continuous(TrailEdge a, TrailEdge b) {
        return GercBladePath.connected(a,b);
    }

    static boolean valid(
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

    static void vertex(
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
        if (mode == Mode.SHEET || value == Mode.SHEET) GercNiagaraTrails.clear();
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
        traceFrames = 0;
        traced = null;
        traceOrigin = null;
        previewSheet(null);
    }
}
