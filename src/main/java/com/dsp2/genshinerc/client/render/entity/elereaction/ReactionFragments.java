package com.dsp2.genshinerc.client.render.entity.elereaction;

import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.MultiBufferSource;
import com.dsp2.genshinerc.common.core.reaction.CrystallizeShardDrop;
import com.dsp2.genshinerc.common.network.packet.reaction.ReactionVisualPacket.Kind;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;

@Mod.EventBusSubscriber(modid = "genshinerc", value = Dist.CLIENT)
public final class ReactionFragments {
    private static final MultiBufferSource.BufferSource BUFFER =
            MultiBufferSource.immediate(new BufferBuilder(65536));
    private static final ArrayDeque<Fragment> ACTIVE = new ArrayDeque<>();
    private static final int MAX = 480;
    private static ClientLevel world;

    private static final class Fragment {
        Vec3 previous;
        Vec3 position;
        Vec3 velocity;
        final Vector3f axis;
        final float phase, spin, size, shape;
        final int color, lifetime;
        final boolean crystal;
        int age, impacts;

        Fragment(Vec3 at, Vec3 velocity, RandomSource random, float size, int color, int lifetime, boolean crystal) {
            this.previous = at;
            this.position = at;
            this.velocity = velocity;
            this.axis = new Vector3f(random.nextFloat() - 0.5f, random.nextFloat() + 0.15f,
                    random.nextFloat() - 0.5f).normalize();
            this.phase = random.nextFloat() * Mth.TWO_PI;
            this.spin = (random.nextFloat() - 0.5f) * 0.75f;
            this.size = size;
            this.shape = 0.50f + random.nextFloat() * 0.67f;
            this.color = color;
            this.lifetime = lifetime;
            this.crystal = crystal;
        }
    }

    private ReactionFragments() {}

    public static void shield(ClientLevel level, Vec3 center, int rgb, float radius, long seed) {
        switchWorld(level);
        RandomSource random = RandomSource.create(seed);
        float shell = Mth.clamp(radius, 0.55f, 3.8f);
        int pieces = 54;
        for (int i = 0; i < pieces; i++) {
            double up = 1.0 - 2.0 * (i + 0.5) / pieces;
            double angle = i * 2.399963229728653 + random.nextFloat() * 0.23;
            double horizontal = Math.sqrt(Math.max(0.0, 1.0 - up * up));
            Vec3 normal = new Vec3(Math.cos(angle) * horizontal, up, Math.sin(angle) * horizontal);
            Vec3 at = center.add(normal.multiply(shell, shell * 0.96, shell));
            Vec3 drift = normal.scale(0.11 + random.nextDouble() * 0.25).add(0, 0.14, 0);
            float scale = (0.135f + random.nextFloat() * 0.19f) * (float) Math.sqrt(shell);
            int color = mix(rgb, i % 4 == 0 ? 0xFFF2C8 : 0xFFFFFF, 0.26f + random.nextFloat() * 0.36f);
            add(new Fragment(at, drift, random, scale, color, 29 + random.nextInt(16), true));
        }
        for (int i = 0; i < 16; i++) {
            double theta = (i + random.nextDouble() * 0.25) * Math.PI * 2.0 / 16.0;
            double x = Math.cos(theta), z = Math.sin(theta);
            int edge = mix(rgb, 0xFFFFFF, i % 3 == 0 ? 0.75f : 0.36f);
            level.addParticle(CrystallizeShardDrop.dust(edge, 1.12f),
                    center.x + x * shell, center.y + (random.nextDouble() - 0.5) * shell * 0.55,
                    center.z + z * shell, x * 0.23, 0.11, z * 0.23);
        }
    }

    public static void bloom(ClientLevel level, Vec3 center, Kind kind) {
        switchWorld(level);
        RandomSource random = level.random;
        boolean fire = kind == Kind.BURGEON;
        boolean guided = kind == Kind.HYPERBLOOM;
        int base = fire ? 0xFF6927 : guided ? 0xA3F044 : 0x63D820;
        int bright = fire ? 0xFFB83F : guided ? 0xDDFF86 : 0xBAFF54;
        int total = fire ? 56 : 49;
        for (int i = 0; i < total; i++) {
            double a = random.nextDouble() * Math.PI * 2.0;
            double up = random.nextDouble() * 1.20 - 0.23;
            double horizontal = Math.sqrt(Math.max(0.0, 1.0 - up * up));
            Vec3 dir = new Vec3(Math.cos(a) * horizontal, up, Math.sin(a) * horizontal);
            Vec3 at = center.add(dir.scale(0.09 + random.nextDouble() * 0.31));
            Vec3 velocity = dir.scale(0.22 + random.nextDouble() * (fire ? 0.58 : 0.52)).add(0, 0.14, 0);
            int color = mix(base, bright, random.nextFloat());
            add(new Fragment(at, velocity, random, 0.105f + random.nextFloat() * 0.175f,
                    color, 22 + random.nextInt(21), i % 5 == 0));
            if (i % 2 == 0) {
                var particle = fire && i % 4 == 0 ? ParticleTypes.FLAME : CrystallizeShardDrop.dust(color, 1.48f);
                level.addParticle(particle, at.x, at.y, at.z, velocity.x * 0.60, velocity.y * 0.60, velocity.z * 0.60);
            }
        }
        for (int i = 0; i < 22; i++) {
            double a = i * Math.PI * 2.0 / 22.0;
            double x = Math.cos(a), z = Math.sin(a);
            level.addParticle(CrystallizeShardDrop.dust(i % 2 == 0 ? bright : base, 1.38f),
                    center.x + x * 0.78, center.y + 0.04, center.z + z * 0.78, x * 0.23, 0.075, z * 0.23);
        }
    }

    public static void sparkle(ClientLevel level, Vec3 center, int color) {
        switchWorld(level);
        var random = level.random;
        Vec3 at = center.add((random.nextDouble() - 0.5) * 0.46, 0.09, (random.nextDouble() - 0.5) * 0.46);
        add(new Fragment(at, new Vec3((random.nextDouble() - 0.5) * 0.09, 0.13,
                (random.nextDouble() - 0.5) * 0.09), random, 0.075f + random.nextFloat() * 0.055f,
                color, 14 + random.nextInt(8), true));
    }

    @SubscribeEvent
    public static void tick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        Minecraft minecraft = Minecraft.getInstance();
        ClientLevel level = minecraft.level;
        switchWorld(level);
        if (level == null || minecraft.isPaused()) return;

        var camera = minecraft.getCameraEntity();
        for (var iterator = ACTIVE.iterator(); iterator.hasNext();) {
            Fragment fragment = iterator.next();
            if (++fragment.age >= fragment.lifetime) {
                iterator.remove();
                continue;
            }

            fragment.previous = fragment.position;
            Vec3 motion = fragment.velocity.add(0, fragment.crystal ? -0.039 : -0.028, 0);
            Vec3 next = fragment.position.add(motion);
            if (camera != null && fragment.impacts < 2 && motion.lengthSqr() > 0.001
                    && camera.distanceToSqr(fragment.position) < 36.0 * 36.0) {
                var hit = level.clip(new ClipContext(fragment.position, next,
                        ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, camera));
                if (hit.getType() != HitResult.Type.MISS) {
                    Vec3 normal = Vec3.atLowerCornerOf(hit.getDirection().getNormal());
                    double normalSpeed = motion.dot(normal);
                    if (normalSpeed < 0) motion = motion.subtract(normal.scale(normalSpeed * 1.47)).scale(0.67);
                    next = hit.getLocation().add(normal.scale(0.024));
                    fragment.impacts++;
                }
            }
            fragment.position = next;
            fragment.velocity = motion.scale(fragment.impacts >= 2 ? 0.86 : 0.947);
        }
    }

    @SubscribeEvent
    public static void render(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES || ACTIVE.isEmpty()) return;
        var minecraft = Minecraft.getInstance();
        if (minecraft.level != world) return;
        Vec3 camera = event.getCamera().getPosition();
        float partial = event.getPartialTick();
        var sorted = new ArrayList<>(ACTIVE);
        sorted.sort(Comparator.<Fragment>comparingDouble(f -> f.position.distanceToSqr(camera)).reversed());
        var type = CrystallizeShardRenderTypes.FRAGMENTS;
        var vertices = BUFFER.getBuffer(type);
        Matrix4f matrix = event.getPoseStack().last().pose();
        try {
            for (Fragment fragment : sorted) {
                if (fragment.position.distanceToSqr(camera) > 56.0 * 56.0) continue;
                float age = fragment.age + partial;
                float remaining = fragment.lifetime - age;
                float life = Mth.clamp(remaining / (fragment.lifetime * 0.58f), 0f, 1f);
                float fade = life * life * (3f - 2f * life);
                int alpha = Math.round(fade * (fragment.crystal ? 255 : 233));
                if (alpha < 4) continue;

                Vec3 position = fragment.previous.lerp(fragment.position, partial).subtract(camera);
                Quaternionf rotation = new Quaternionf().rotateAxis(fragment.phase + age * fragment.spin,
                        fragment.axis.x, fragment.axis.y, fragment.axis.z);
                float size = fragment.size * (0.74f + 0.26f * fade);
                Vector3f p = point(-0.88f, -0.34f, 0f, size, rotation, position);
                Vector3f q = point(0.77f, -0.54f, 0f, size, rotation, position);
                Vector3f r = point(0.29f, fragment.shape, 0f, size, rotation, position);
                Vector3f top = point(0.08f, -0.02f, fragment.crystal ? 0.39f : 0.23f, size, rotation, position);
                Vector3f back = point(-0.04f, 0.03f, fragment.crystal ? -0.29f : -0.15f, size, rotation, position);
                float flash = fragment.crystal ? Mth.clamp(1f - age / 10f, 0f, 1f) : 0f;
                int lit = mix(fragment.color, 0xFFFFFF, (fragment.crystal ? 0.40f : 0.18f) + flash * 0.28f);
                int dark = mix(fragment.color, 0x221A29, fragment.crystal ? 0.46f : 0.28f);
                facet(vertices, matrix, p, q, top, fragment.color, lit, lit, alpha);
                facet(vertices, matrix, q, r, top, lit, fragment.color, dark, alpha);
                facet(vertices, matrix, r, p, top, lit, dark, lit, alpha);
                if (fragment.crystal) {
                    facet(vertices, matrix, q, p, back, lit, fragment.color, dark, alpha);
                    facet(vertices, matrix, r, q, back, fragment.color, lit, lit, alpha);
                    facet(vertices, matrix, p, r, back, dark, lit, fragment.color, alpha);
                }
            }
        } finally {
            BUFFER.endBatch(type);
        }
    }

    private static void facet(VertexConsumer out, Matrix4f matrix, Vector3f a, Vector3f b, Vector3f c,
                              int ca, int cb, int cc, int alpha) {
        Vector3f normal = new Vector3f(b).sub(a).cross(new Vector3f(c).sub(a));
        matrix.transformDirection(normal).normalize();
        CrystallizeShardRenderTypes.vertex(out, matrix, a, normal, ca, alpha);
        CrystallizeShardRenderTypes.vertex(out, matrix, b, normal, cb, alpha);
        CrystallizeShardRenderTypes.vertex(out, matrix, c, normal, cc, alpha);
    }

    private static Vector3f point(float x, float y, float z, float size, Quaternionf rotation, Vec3 position) {
        return new Vector3f(x, y, z).mul(size).rotate(rotation)
                .add((float) position.x, (float) position.y, (float) position.z);
    }

    static int mix(int first, int second, float t) {
        int red = Math.round(Mth.lerp(t, (first >>> 16) & 255, (second >>> 16) & 255));
        int green = Math.round(Mth.lerp(t, (first >>> 8) & 255, (second >>> 8) & 255));
        int blue = Math.round(Mth.lerp(t, first & 255, second & 255));
        return (red << 16) | (green << 8) | blue;
    }

    private static void add(Fragment fragment) {
        if (ACTIVE.size() >= MAX) ACTIVE.removeFirst();
        ACTIVE.addLast(fragment);
    }

    private static void switchWorld(ClientLevel level) {
        if (world == level) return;
        ACTIVE.clear();
        world = level;
    }

    @SubscribeEvent
    public static void unload(LevelEvent.Unload event) {
        if (event.getLevel() == world) switchWorld(null);
    }
}
