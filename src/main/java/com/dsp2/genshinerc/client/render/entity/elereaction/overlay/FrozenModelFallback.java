package com.dsp2.genshinerc.client.render.entity.elereaction.overlay;

import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Vector3f;

import java.util.IdentityHashMap;
import java.util.Map;

@Mod.EventBusSubscriber(modid = "genshinerc", value = Dist.CLIENT)
public final class FrozenModelFallback {
    private static final int SIDES = 10;
    private static final float[] HEIGHTS = {0.04f, 0.22f, 0.57f, 0.86f, 1.02f};
    private static final float[] WIDTHS = {0.70f, 0.91f, 1.11f, 0.80f, 0.42f};
    private static final Map<LivingEntity, Float> PENDING = new IdentityHashMap<>();
    private static final MultiBufferSource.BufferSource BUFFER =
            MultiBufferSource.immediate(new BufferBuilder(8192));

    private FrozenModelFallback() {}

    public static void submit(LivingEntity entity, float alpha) {
        if (alpha > 0f) PENDING.put(entity, alpha);
    }

    @SubscribeEvent
    public static void draw(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES || PENDING.isEmpty()) return;
        var entries = PENDING.entrySet().stream().map(e -> Map.entry(e.getKey(), e.getValue())).toList();
        PENDING.clear();
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        Vec3 camera = event.getCamera().getPosition();
        var poses = event.getPoseStack();

        for (var entry : entries) {
            var entity = entry.getKey();
            if (entity.isRemoved() || entity.level() != mc.level) continue;
            Vec3 offset = entity.getPosition(event.getPartialTick()).subtract(camera);
            var layer = FrozenSurface.layer(entity, true);

            poses.pushPose();
            try {
                poses.translate(offset.x, offset.y, offset.z);
                VertexConsumer out = BUFFER.getBuffer(layer);
                PoseStack.Pose pose = poses.last();
                float width = entity.getBbWidth() * 0.73f;
                float height = entity.getBbHeight();
                int alpha = Math.round(255f * entry.getValue() * 0.58f);
                int light = mc.getEntityRenderDispatcher().getPackedLightCoords(entity, event.getPartialTick());
                for (int ring = 0; ring + 1 < HEIGHTS.length; ring++) {
                    for (int i = 0; i < SIDES; i++) {
                        Vector3f a = point(ring, i, width, height);
                        Vector3f b = point(ring, i + 1, width, height);
                        Vector3f c = point(ring + 1, i, width, height);
                        Vector3f d = point(ring + 1, i + 1, width, height);
                        float u = i / (float) SIDES;
                        float v = (i + 1) / (float) SIDES;
                        Vector3f normal = new Vector3f(c).sub(a).cross(new Vector3f(b).sub(a)).normalize();
                        vertex(out, pose, a, normal, u, HEIGHTS[ring], alpha, light);
                        vertex(out, pose, c, normal, u, HEIGHTS[ring + 1], alpha, light);
                        vertex(out, pose, b, normal, v, HEIGHTS[ring], alpha, light);
                        vertex(out, pose, b, normal, v, HEIGHTS[ring], alpha, light);
                        vertex(out, pose, c, normal, u, HEIGHTS[ring + 1], alpha, light);
                        vertex(out, pose, d, normal, v, HEIGHTS[ring + 1], alpha, light);
                    }
                }
            } finally {
                poses.popPose();
                BUFFER.endBatch(layer);
            }
        }
    }

    private static Vector3f point(int ring, int side, float width, float height) {
        double angle = 2.0 * Math.PI * side / SIDES;
        float radius = width * WIDTHS[ring];
        return new Vector3f((float) Math.cos(angle) * radius, height * HEIGHTS[ring],
                (float) Math.sin(angle) * radius);
    }

    private static void vertex(VertexConsumer out, PoseStack.Pose pose, Vector3f p, Vector3f normal,
                               float u, float v, int alpha, int light) {
        int block = Math.max(LightTexture.block(light), 5);
        int packed = LightTexture.pack(block, LightTexture.sky(light));
        out.vertex(pose.pose(), p.x, p.y, p.z).color(222, 244, 255, alpha).uv(u, v)
                .overlayCoords(OverlayTexture.NO_OVERLAY).uv2(packed)
                .normal(pose.normal(), normal.x, normal.y, normal.z).endVertex();
    }

    @SubscribeEvent
    public static void unload(LevelEvent.Unload event) {
        if (event.getLevel() instanceof ClientLevel) PENDING.clear();
    }
}
