package com.dsp2.genshinerc.client.render.entity.elereaction.overlay.shield;

import com.dsp2.genshinerc.client.render.hud.bar.ClientCombatBars;
import com.dsp2.genshinerc.client.render.hud.bar.config.BarConfig;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix4f;

@Mod.EventBusSubscriber(modid = "genshinerc", value = Dist.CLIENT)
public final class ElementShieldSphereRenderer {
    private static final int RINGS = 22;
    private static final int SIDES = 36;
    private static final float[][] NORMALS = normals();
    private static final RenderType SHELL = ShellType.createType();
    private static final MultiBufferSource.BufferSource BUFFER = MultiBufferSource.immediate(new BufferBuilder(65536));

    private ElementShieldSphereRenderer() {}

    private static final class ShellType extends RenderType {
        private ShellType() {
            super("genshinerc_shield_shards", DefaultVertexFormat.POSITION_COLOR, VertexFormat.Mode.QUADS,
                    65536, false, false, () -> {}, () -> {});
        }

        private static RenderType createType() {
            return RenderType.create("genshinerc_element_shield_water_safe", DefaultVertexFormat.POSITION_COLOR,
                    VertexFormat.Mode.QUADS, 65536, false, true, CompositeState.builder()
                            .setShaderState(new ShaderStateShard(GameRenderer::getPositionColorShader))
                            .setTransparencyState(TRANSLUCENT_TRANSPARENCY)
                            .setDepthTestState(LEQUAL_DEPTH_TEST)
                            .setWriteMaskState(COLOR_WRITE)
                            .setCullState(CULL)
                            .setOutputState(TRANSLUCENT_TARGET)
                            .createCompositeState(false));
        }
    }

    @SubscribeEvent
    public static void render(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;

        Vec3 camera = event.getCamera().getPosition();
        PoseStack pose = event.getPoseStack();
        long now = Util.getMillis();
        float partial = event.getPartialTick();
        BarConfig cfg = BarConfig.get();
        VertexConsumer vertices = null;

        try {
            for (Entity entity : mc.level.entitiesForRendering()) {
                if (!(entity instanceof LivingEntity living)
                        || living.isInvisible()
                        || (living == mc.getCameraEntity() && mc.options.getCameraType().isFirstPerson())) continue;
                var shield = ClientCombatBars.shield(living.getId());
                if (shield == null || (!living.isAlive() && shield.amount() > 0f)) continue;
                float fade = shield.shellFade(now);
                if (fade <= 0.004f) continue;

                double x = Mth.lerp(partial, living.xo, living.getX()) - camera.x;
                double y = Mth.lerp(partial, living.yo, living.getY()) - camera.y + living.getBbHeight() * 0.52;
                double z = Mth.lerp(partial, living.zo, living.getZ()) - camera.z;
                float radius = EleShieldSurface.shellRadius(living);
                boolean inside = x * x + y * y + z * z < radius * radius;
                int rgb = shield.color(cfg, living.getMaxHealth(), 0);
                float hit = shield.hitFlash(now);
                if (vertices == null) vertices = BUFFER.getBuffer(SHELL);

                pose.pushPose();
                try {
                    pose.translate(x, y, z);
                    drawSphere(vertices, pose.last().pose(), radius, (float) -x, (float) -y, (float) -z,
                            inside, rgb, fade, shield.shellStrength(), hit);
                } finally {
                    pose.popPose();
                }
            }
        } finally {
            if (vertices != null) BUFFER.endBatch(SHELL);
        }
    }

    private static float[][] normals() {
        float[][] normals = new float[(RINGS + 1) * SIDES][3];
        for (int ring = 0; ring <= RINGS; ring++) {
            double phi = Math.PI * (ring / (double) RINGS - 0.5);
            for (int side = 0; side < SIDES; side++) {
                double theta = 2.0 * Math.PI * side / SIDES;
                int i = ring * SIDES + side;
                normals[i][0] = (float) (Math.cos(phi) * Math.cos(theta));
                normals[i][1] = (float) Math.sin(phi);
                normals[i][2] = (float) (Math.cos(phi) * Math.sin(theta));
            }
        }
        return normals;
    }

    private static void drawSphere(VertexConsumer out, Matrix4f matrix, float radius, float vx, float vy, float vz,
                                   boolean inside, int rgb, float fade, float strength, float hit) {
        float[] colors = new float[NORMALS.length * 4];
        float red = ((rgb >>> 16) & 255) / 255f;
        float green = ((rgb >>> 8) & 255) / 255f;
        float blue = (rgb & 255) / 255f;
        for (int i = 0; i < NORMALS.length; i++) {
            float[] n = NORMALS[i];
            float dx = vx - n[0] * radius;
            float dy = vy - n[1] * radius;
            float dz = vz - n[2] * radius;
            float len = Math.max(0.0001f, Mth.sqrt(dx * dx + dy * dy + dz * dz));
            float facing = Mth.clamp(Math.abs((n[0] * dx + n[1] * dy + n[2] * dz) / len), 0f, 1f);
            float edge = 1f - facing;
            float rim = edge * edge * (3f - 2f * edge);
            float shade = 0.78f + 0.22f * rim;
            float whiteBase = (1f - (1f - rim * 0.30f) * (1f - hit * 0.94f)) * 0.5f;
            float whiteMix = whiteBase * fade;
            int base = i * 4;
            colors[base] = Mth.lerp(whiteMix, red * shade, 1f);
            colors[base + 1] = Mth.lerp(whiteMix, green * shade, 1f);
            colors[base + 2] = Mth.lerp(whiteMix, blue * shade, 1f);
            colors[base + 3] = fade * Mth.clamp(0.035f + strength * 0.035f
                    + rim * (0.26f + strength * 0.11f) + hit * (0.16f + rim * 0.09f), 0f, 0.78f);
        }

        for (int ring = 0; ring < RINGS; ring++) {
            for (int side = 0; side < SIDES; side++) {
                int next = (side + 1) % SIDES;
                int a = ring * SIDES + side;
                int b = (ring + 1) * SIDES + side;
                int c = (ring + 1) * SIDES + next;
                int d = ring * SIDES + next;
                emit(out, matrix, radius, colors, a);
                emit(out, matrix, radius, colors, inside ? d : b);
                emit(out, matrix, radius, colors, c);
                emit(out, matrix, radius, colors, inside ? b : d);
            }
        }
    }

    private static void emit(VertexConsumer out, Matrix4f matrix, float radius, float[] colors, int i) {
        float[] n = NORMALS[i];
        int base = i * 4;
        out.vertex(matrix, n[0] * radius, n[1] * radius, n[2] * radius)
                .color(colors[base], colors[base + 1], colors[base + 2], colors[base + 3]).endVertex();
    }
}