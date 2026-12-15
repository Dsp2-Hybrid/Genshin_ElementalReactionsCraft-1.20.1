package com.dsp2.genshinerc.client.render.vfx.lumenfx.water;

import com.dsp2.genshinerc.client.render.vfx.lumenfx.GercNiagaraRuntime;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

@Mod.EventBusSubscriber(
        modid = "genshinerc",
        value = Dist.CLIENT,
        bus = Mod.EventBusSubscriber.Bus.FORGE
)
public final class GercNiagaraWaterCache {

    public record Surface(
            int x,
            int y,
            int z,
            float height,
            boolean source,
            long sampledAt
    ) {
        public double surfaceY() {
            return y + height;
        }

        public double centerX() {
            return x + 0.5;
        }

        public double centerZ() {
            return z + 0.5;
        }

        public double distanceSquared(
                Vec3 position
        ) {
            double dx = centerX() - position.x;
            double dy = surfaceY() - position.y;
            double dz = centerZ() - position.z;

            return dx * dx + dy * dy + dz * dz;
        }
    }

    private static final int RADIUS = 5;

    private static final int UP = 2;

    private static final int DOWN = 6;

    private static final int SCAN_BUDGET = 512;

    private static final int MAX_QUEUED = 6144;

    private static final int MAX_SURFACES = 2048;

    private static final int MAX_CENTERS = 8;

    private static final int REFRESH_TICKS = 8;

    private static final int RETENTION_TICKS = 30;

    private static final double CAMERA_DISTANCE_SQUARED =
            48.0 * 48.0;

    private static final Map<Long, Surface> SURFACES =
            new LinkedHashMap<>();

    private static final Map<Long, Long> CENTERS =
            new LinkedHashMap<>();

    private static final ArrayDeque<Long> PENDING =
            new ArrayDeque<>();

    private static final Set<Long> QUEUED =
            new HashSet<>();

    private static ClientLevel world;

    private static boolean enabled;

    private static long scanned;
    private static long waterHits;
    private static long unloaded;
    private static long rejected;

    private GercNiagaraWaterCache() {
    }

    public static boolean enabled() {
        return enabled;
    }

    public static void setEnabled(boolean value) {
        enabled = value;

        if (!value) {
            clear();
        }
    }

    public static List<Surface> snapshot() {
        return List.copyOf(SURFACES.values());
    }

    public static List<Surface> nearby(
            Vec3 position,
            double radius
    ) {
        if (position == null
                || !Double.isFinite(radius)
                || radius <= 0.0) {
            return List.of();
        }

        double limit = radius * radius;

        List<Surface> result = new ArrayList<>();

        for (Surface surface : SURFACES.values()) {
            if (surface.distanceSquared(position) <= limit) {
                result.add(surface);
            }
        }

        return result;
    }

    private static void request(
            ClientLevel level,
            Vec3 position,
            long tick
    ) {
        BlockPos center = BlockPos.containing(position);

        long key = center.asLong();

        Long previous = CENTERS.get(key);

        if (previous != null
                && tick >= previous
                && tick - previous < REFRESH_TICKS) {
            return;
        }

        CENTERS.put(key, tick);

        int baseX = center.getX();
        int baseY = center.getY();
        int baseZ = center.getZ();

        for (int ring = 0; ring <= RADIUS; ring++) {
            for (int dx = -ring; dx <= ring; dx++) {
                for (int dz = -ring; dz <= ring; dz++) {
                    if (Math.max(
                            Math.abs(dx),
                            Math.abs(dz)
                    ) != ring) {
                        continue;
                    }

                    if (dx * dx + dz * dz > RADIUS * RADIUS) {
                        continue;
                    }

                    for (int dy = UP; dy >= -DOWN; dy--) {
                        int y = baseY + dy;

                        if (y < level.getMinBuildHeight()
                                || y >= level.getMaxBuildHeight() - 1) {
                            continue;
                        }

                        if (PENDING.size() >= MAX_QUEUED) {
                            rejected++;
                            return;
                        }

                        long packed = BlockPos.asLong(
                                baseX + dx,
                                y,
                                baseZ + dz
                        );

                        if (QUEUED.add(packed)) {
                            PENDING.addLast(packed);
                        }
                    }
                }
            }
        }
    }

    private static void scan(
            ClientLevel level,
            long tick
    ) {
        for (int i = 0; i < SCAN_BUDGET; i++) {
            Long packed = PENDING.pollFirst();

            if (packed == null) {
                break;
            }

            QUEUED.remove(packed);

            BlockPos position = BlockPos.of(packed);

            scanned++;

            if (!level.hasChunkAt(position)) {
                SURFACES.remove(packed);
                unloaded++;

                continue;
            }

            var block = level.getBlockState(position);

            if (!(block.getBlock() instanceof LiquidBlock)) {
                SURFACES.remove(packed);
                continue;
            }

            FluidState fluid = block.getFluidState();

            if (fluid.isEmpty()
                    || !fluid.is(FluidTags.WATER)) {
                SURFACES.remove(packed);
                continue;
            }

            BlockPos above = position.above();

            var upper = level.getBlockState(above);

            if (!upper.getFluidState().isEmpty()
                    || upper.canOcclude()) {
                SURFACES.remove(packed);
                continue;
            }

            float height = fluid.getHeight(
                    level,
                    position
            );

            if (!Float.isFinite(height)
                    || height <= 0f
                    || height > 1f) {
                SURFACES.remove(packed);
                continue;
            }

            if (!SURFACES.containsKey(packed)
                    && SURFACES.size() >= MAX_SURFACES) {
                var iterator =
                        SURFACES.entrySet().iterator();

                if (iterator.hasNext()) {
                    iterator.next();
                    iterator.remove();
                }
            }

            SURFACES.put(
                    packed,
                    new Surface(
                            position.getX(),
                            position.getY(),
                            position.getZ(),
                            height,
                            fluid.isSource(),
                            tick
                    )
            );

            waterHits++;
        }
    }

    private static void prune(
            ClientLevel level,
            Vec3 camera,
            long tick
    ) {
        SURFACES.entrySet().removeIf(entry -> {
            Surface surface = entry.getValue();

            return tick < surface.sampledAt()
                    || tick - surface.sampledAt() > RETENTION_TICKS
                    || surface.distanceSquared(camera)
                    > CAMERA_DISTANCE_SQUARED
                    || !level.hasChunkAt(
                            BlockPos.of(entry.getKey())
                    );
        });

        CENTERS.entrySet().removeIf(entry ->
                tick < entry.getValue()
                        || tick - entry.getValue() > RETENTION_TICKS
        );
    }

    @SubscribeEvent
    public static void tick(
            TickEvent.ClientTickEvent event
    ) {
        if (event.phase != TickEvent.Phase.END
                || !enabled) {
            return;
        }

        Minecraft minecraft = Minecraft.getInstance();

        ClientLevel level = minecraft.level;

        if (level == null || minecraft.player == null) {
            clear();
            return;
        }

        if (world != level) {
            clear();
            world = level;
        }

        long tick = level.getGameTime();

        Vec3 camera = minecraft.gameRenderer
                .getMainCamera()
                .getPosition();

        int centers = 0;

        if (GercNiagaraRuntime.count() > 0) {
            Set<Long> seen = new HashSet<>();

            for (var instance : GercNiagaraRuntime.instances()) {
                if (!instance.alive()) {
                    continue;
                }

                Vec3 position = instance.position();

                if (position == null
                        || !Double.isFinite(position.x)
                        || !Double.isFinite(position.y)
                        || !Double.isFinite(position.z)
                        || camera.distanceToSqr(position)
                        > CAMERA_DISTANCE_SQUARED) {
                    continue;
                }

                long key = BlockPos.containing(
                        position
                ).asLong();

                if (!seen.add(key)) {
                    continue;
                }

                request(
                        level,
                        position,
                        tick
                );

                centers++;

                if (centers >= MAX_CENTERS) {
                    break;
                }
            }
        }

        scan(level, tick);

        if ((tick & 3L) == 0L) {
            prune(
                    level,
                    camera,
                    tick
            );
        }
    }

    public static void clear() {
        SURFACES.clear();
        CENTERS.clear();
        PENDING.clear();
        QUEUED.clear();

        world = null;
    }

    public static String status() {
        return "enabled=" + enabled
                + " surfaces=" + SURFACES.size()
                + " pending=" + PENDING.size()
                + " centers=" + CENTERS.size()
                + " scanned=" + scanned
                + " hits=" + waterHits
                + " unloaded=" + unloaded
                + " rejected=" + rejected;
    }

    @SubscribeEvent
    public static void logout(
            ClientPlayerNetworkEvent.LoggingOut event
    ) {
        clear();
    }
}