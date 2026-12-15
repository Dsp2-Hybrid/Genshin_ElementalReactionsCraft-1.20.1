package com.dsp2.genshinerc.client.render.vfx.lumenfx.water;

import com.dsp2.genshinerc.client.render.vfx.lumenfx.GercNiagaraRuntime;
import com.dsp2.genshinerc.client.render.vfx.lumenfx.post.GercNiagaraBloom;
import com.dsp2.genshinerc.client.render.vfx.lumenfx.post.GercNiagaraExecutionScope;
import com.dsp2.genshinerc.client.render.vfx.lumenfx.post.GercNiagaraScenePolicy;
import com.dsp2.genshinerc.client.render.vfx.lumenfx.post.GercShaderpackDetection;
import com.dsp2.genshinerc.client.render.vfx.lumenfx.post.gpu.GercNiagaraBatchRuns;
import com.dsp2.genshinerc.client.render.vfx.lumenfx.post.gpu.GercNiagaraGpuOwners;
import com.dsp2.genshinerc.client.render.vfx.lumenfx.post.gpu.GercNiagaraLayerTarget;
import com.kltyton.lumenfx.client.render.hdr.WorldHdrCapture;
import com.kltyton.lumenfx.gpu.texture.LumenRenderTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.logging.LogUtils;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.material.FogType;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix4f;

import java.util.List;

@Mod.EventBusSubscriber(
        modid = "genshinerc",
        value = Dist.CLIENT,
        bus = Mod.EventBusSubscriber.Bus.FORGE
)
public final class GercNiagaraWaterReflection {

    public record Frame(
            Matrix4f projection,
            Matrix4f inverse,
            Vec3 eye,
            Vec3 center,
            float gridX,
            float gridZ,
            float waterY,
            int[] rows,
            float strength,
            float wave,
            float roughness,
            float time,
            float tolerance,
            int debug
    ) {
    }

    private static boolean enabled;
    private static boolean failed;
    private static boolean ready;

    private static float strength = 0.24f;
    private static float distance = 24f;
    private static float wave = 0.012f;
    private static float roughness = 0.35f;
    private static float tolerance = 0.12f;

    private static int maximumPasses = 2;
    private static int passes;
    private static int debug;

    private static ClientLevel world;
    private static Vec3 eye = Vec3.ZERO;

    private static final Matrix4f VP = new Matrix4f();
    private static final Matrix4f INV = new Matrix4f();

    private static long submitted;
    private static long rejected;
    private static long failures;
    private static String state = "DISABLED";

    private GercNiagaraWaterReflection() {
    }

    public static boolean enabled() {
        return enabled;
    }

    public static boolean requested() {
        return enabled
                && !failed
                && ready
                && passes < maximumPasses
                && GercNiagaraWaterSettings.enabled()
                && GercNiagaraWaterCache.enabled()
                && !GercNiagaraWaterCache.snapshot().isEmpty();
    }

    public static void setEnabled(boolean value) {
        enabled = value;

        if (!value) {
            clearView();
            debug = 0;
        }

        state = value ? "ENABLED" : "DISABLED";
    }

    public static void set(String key, float value) {
        if (!Float.isFinite(value)) {
            return;
        }

        switch (key) {
            case "strength" -> strength = Mth.clamp(value, 0f, 2f);
            case "distance" -> distance = Mth.clamp(value, 4f, 48f);
            case "wave" -> wave = Mth.clamp(value, 0f, 0.12f);
            case "roughness" -> roughness = Mth.clamp(value, 0f, 1f);
            case "tolerance" -> tolerance = Mth.clamp(value, 0.01f, 0.4f);
            case "passes" -> maximumPasses = Mth.clamp(Math.round(value), 1, 4);
            case "debug" -> debug = Mth.clamp(Math.round(value), 0, 3);
            default -> throw new IllegalArgumentException(key);
        }
    }

    @SubscribeEvent
    public static void renderTick(TickEvent.RenderTickEvent event) {
        if (event.phase == TickEvent.Phase.START) {
            ready = false;
            passes = 0;
        }
    }

    @SubscribeEvent
    public static void capture(RenderLevelStageEvent event) {
        if (!enabled || failed) {
            return;
        }

        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_SKY
                && event.getStage() != RenderLevelStageEvent.Stage.AFTER_SOLID_BLOCKS
                && event.getStage() != RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS) {
            return;
        }

        Minecraft mc = Minecraft.getInstance();

        if (mc.level == null
                || event.getCamera().getFluidInCamera() != FogType.NONE
                || GercShaderpackDetection.shadowPass()
                || GercShaderpackDetection.inspect().shaderpack()) {
            ready = false;
            return;
        }

        VP.set(event.getProjectionMatrix())
                .mul(event.getPoseStack().last().pose());

        float determinant = VP.determinant();

        if (!Float.isFinite(determinant)
                || Math.abs(determinant) < 0.0000001f) {
            ready = false;
            return;
        }

        INV.set(VP).invert();

        eye = event.getCamera().getPosition();
        world = mc.level;
        ready = true;
    }

    private static GercNiagaraRuntime.Instance owner(List<?> section) {
        long id = -1L;

        for (Object batch : section) {
            Object gpuFrame = GercNiagaraBatchRuns.frame(batch);

            if (gpuFrame == null) {
                return null;
            }

            var owner = GercNiagaraGpuOwners.lookup(gpuFrame);

            if (owner == null) {
                return null;
            }

            if (id < 0L) {
                id = owner.instanceId();
            } else if (id != owner.instanceId()) {
                return null;
            }
        }

        return id < 0L ? null : GercNiagaraRuntime.get(id);
    }

    private static Frame prepare(
            ClientLevel level,
            Vec3 center
    ) {
        List<GercNiagaraWaterCache.Surface> surfaces =
                GercNiagaraWaterCache.nearby(center, 7.5);

        GercNiagaraWaterCache.Surface selected = null;

        double nearest = Double.POSITIVE_INFINITY;

        for (var surface : surfaces) {
            double y = surface.surfaceY();

            if (eye.y <= y + 0.05
                    || center.y <= y + 0.02
                    || center.y - y > 6.5) {
                continue;
            }

            double score = surface.distanceSquared(center);

            if (score < nearest) {
                selected = surface;
                nearest = score;
            }
        }

        if (selected == null) {
            state = "NO_WATER";
            return null;
        }

        int ox = Mth.floor(center.x) - 5;
        int oz = Mth.floor(center.z) - 5;

        double plane = selected.surfaceY();

        int[] rows = new int[11];

        boolean found = false;

        for (var surface : surfaces) {
            int x = surface.x() - ox;
            int z = surface.z() - oz;

            if (x < 0 || x >= 11
                    || z < 0 || z >= 11
                    || Math.abs(surface.surfaceY() - plane) > 0.075) {
                continue;
            }

            BlockPos pos = new BlockPos(
                    surface.x(),
                    surface.y(),
                    surface.z()
            );

            if (!level.hasChunkAt(pos)) {
                continue;
            }

            var block = level.getBlockState(pos);

            if (!(block.getBlock() instanceof LiquidBlock)
                    || !block.getFluidState().is(FluidTags.WATER)) {
                continue;
            }

            var above = level.getBlockState(pos.above());

            if (above.canOcclude()
                    || !above.getFluidState().isEmpty()) {
                continue;
            }

            double actualY = pos.getY()
                    + block.getFluidState().getHeight(level, pos);

            if (Math.abs(actualY - plane) > 0.075) {
                continue;
            }

            rows[z] |= 1 << x;
            found = true;
        }

        if (!found) {
            state = "EMPTY_MASK";
            return null;
        }

        float time = (
                level.getGameTime() % 72000L
                        + Minecraft.getInstance().getFrameTime()
        ) / 20f;

        return new Frame(
                new Matrix4f(VP),
                new Matrix4f(INV),
                eye,
                center,
                (float) (ox - eye.x),
                (float) (oz - eye.z),
                (float) (plane - eye.y),
                rows,
                strength,
                wave,
                roughness,
                time,
                tolerance,
                debug
        );
    }

    public static void submit(
            GercNiagaraLayerTarget layer,
            LumenRenderTarget destination,
            List<?> section
    ) {
        if (!enabled
                || failed
                || !ready
                || !RenderSystem.isOnRenderThread()
                || !GercNiagaraWaterSettings.enabled()
                || passes >= maximumPasses
                || GercNiagaraExecutionScope.styleOnly()) {
            return;
        }

        try {
            Minecraft mc = Minecraft.getInstance();

            if (mc.level == null
                    || world != mc.level
                    || mc.player == null
                    || !GercNiagaraScenePolicy.nativePostAllowed(
                            WorldHdrCapture.INSTANCE
                    )) {
                return;
            }

            if (mc.gameRenderer.getMainCamera()
                    .getPosition().distanceToSqr(eye) > 0.25) {
                state = "STALE_CAMERA";
                return;
            }

            var instance = owner(section);

            if (instance == null
                    || !instance.alive()
                    || instance.level() != world) {
                rejected++;
                state = "NO_SINGLE_OWNER";
                return;
            }

            Vec3 position = instance.position();

            if (position == null
                    || !Double.isFinite(position.x)
                    || !Double.isFinite(position.y)
                    || !Double.isFinite(position.z)
                    || eye.distanceToSqr(position) > distance * distance) {
                state = "DISTANCE";
                return;
            }

            Frame frame = prepare(world, position);

            if (frame == null) {
                return;
            }

            passes++;

            if (GercNiagaraBloom.reflectWaterLayer(
                    layer,
                    destination,
                    frame
            )) {
                submitted++;
                state = "SUBMITTED";
            } else {
                rejected++;
                state = "TARGET_REJECTED";
            }
        } catch (Exception | LinkageError error) {
            failed = true;
            failures++;
            state = "FAILED";

            LogUtils.getLogger().error(
                    "[GERC-Reflection] Reflection disabled",
                    error
            );
        }
    }

    public static void clearView() {
        ready = false;
        world = null;
        eye = Vec3.ZERO;
        passes = 0;
    }

    public static void reset() {
        clearView();

        strength = 0.24f;
        distance = 24f;
        wave = 0.012f;
        roughness = 0.35f;
        tolerance = 0.12f;

        maximumPasses = 2;
        debug = 0;
        failed = false;
        state = "RESET";
    }

    public static String status() {
        return "enabled=" + enabled
                + " state=" + state
                + " submitted=" + submitted
                + " rejected=" + rejected
                + " failures=" + failures
                + " passes=" + passes + "/" + maximumPasses
                + " strength=" + strength
                + " wave=" + wave
                + " roughness=" + roughness
                + " debug=" + debug;
    }

    @SubscribeEvent
    public static void logout(
            ClientPlayerNetworkEvent.LoggingOut event
    ) {
        clearView();
    }
}
