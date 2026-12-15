package com.dsp2.genshinerc.client.render.vfx.lumenfx.water;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Mod.EventBusSubscriber(
        modid = "genshinerc",
        value = Dist.CLIENT,
        bus = Mod.EventBusSubscriber.Bus.FORGE
)
public final class GercNiagaraWaterSurfaceGeometry {

    public record Patch(
            int x,
            int y,
            int z,
            float h00,
            float h10,
            float h01,
            float h11,
            boolean source
    ) {

        public double centerY() {
            return y
                    + (h00 + h10 + h01 + h11)
                    * 0.25;
        }

        public double distanceSquared(Vec3 camera) {
            double dx = x + 0.5 - camera.x;
            double dy = centerY() - camera.y;
            double dz = z + 0.5 - camera.z;

            return dx * dx + dy * dy + dz * dz;
        }

        public boolean affected(
                Vec3 position,
                double radius
        ) {
            double dx = Math.max(
                    0.0,
                    Math.abs(position.x - (x + 0.5)) - 0.5
            );

            double dz = Math.max(
                    0.0,
                    Math.abs(position.z - (z + 0.5)) - 0.5
            );

            double dy = position.y - centerY();

            return dy > 0.015
                    && dx * dx + dy * dy + dz * dz
                    <= radius * radius;
        }
    }

    public record LightBounds(
            Vec3 position,
            float radius
    ) {
    }

    private static final Map<Long, GercNiagaraWaterCache.Surface> INDEX =
            new HashMap<>();

    private static final Map<Long, Float> CORNERS =
            new HashMap<>();

    private static List<Patch> cached = List.of();

    private static ClientLevel cachedWorld;

    private static long cachedTick = Long.MIN_VALUE;

    private GercNiagaraWaterSurfaceGeometry() {
    }

    private static float corner(
            int x,
            int y,
            int z
    ) {
        long key = BlockPos.asLong(
                x,
                y,
                z
        );

        Float known = CORNERS.get(key);

        if (known != null) {
            return known;
        }

        float total = 0f;
        float weight = 0f;

        for (int dx = -1; dx <= 0; dx++) {
            for (int dz = -1; dz <= 0; dz++) {
                var surface = INDEX.get(
                        BlockPos.asLong(
                                x + dx,
                                y,
                                z + dz
                        )
                );

                if (surface == null) {
                    continue;
                }

                float h = surface.height();

                if (h >= 0.999f) {
                    CORNERS.put(key, 1f);
                    return 1f;
                }

                float w = h >= 0.8f
                        ? 10f
                        : 1f;

                total += h * w;
                weight += w;
            }
        }

        float result = weight > 0f
                ? total / weight
                : 0f;

        CORNERS.put(
                key,
                result
        );

        return result;
    }

    private static void rebuild(ClientLevel level) {
        long tick = level.getGameTime();

        if (cachedWorld == level
                && cachedTick == tick) {
            return;
        }

        INDEX.clear();
        CORNERS.clear();

        cachedWorld = level;
        cachedTick = tick;

        for (var surface : GercNiagaraWaterCache.snapshot()) {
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
                    || !block.getFluidState().is(
                            FluidTags.WATER
                    )) {
                continue;
            }

            var above = level.getBlockState(
                    pos.above()
            );

            if (!above.getFluidState().isEmpty()
                    || above.canOcclude()) {
                continue;
            }

            INDEX.put(
                    pos.asLong(),
                    surface
            );
        }

        List<Patch> result =
                new ArrayList<>(INDEX.size());

        for (var surface : INDEX.values()) {
            int x = surface.x();
            int y = surface.y();
            int z = surface.z();

            result.add(
                    new Patch(
                            x,
                            y,
                            z,
                            corner(x, y, z),
                            corner(x + 1, y, z),
                            corner(x, y, z + 1),
                            corner(x + 1, y, z + 1),
                            surface.source()
                    )
            );
        }

        cached = List.copyOf(result);
    }

    public static List<Patch> collect(
            ClientLevel level,
            Vec3 camera,
            List<LightBounds> lights
    ) {
        if (!GercNiagaraWaterSettings.enabled()
                || !GercNiagaraWaterCache.enabled()
                || level == null
                || lights == null
                || lights.isEmpty()) {
            return List.of();
        }

        rebuild(level);

        if (cached.isEmpty()) {
            return List.of();
        }

        double distance =
                GercNiagaraWaterSettings.distance();

        double limit = distance * distance;

        List<Patch> result = new ArrayList<>();

        for (Patch patch : cached) {
            if (patch.distanceSquared(camera) > limit) {
                continue;
            }

            if (camera.y <= patch.centerY() + 0.025) {
                continue;
            }

            for (LightBounds light : lights) {
                if (patch.affected(
                        light.position(),
                        light.radius()
                )) {
                    result.add(patch);
                    break;
                }
            }
        }

        int maximum =
                GercNiagaraWaterSettings.maximumSurfaces();

        if (result.size() > maximum) {
            result.sort(
                    Comparator.comparingDouble(
                            patch -> patch.distanceSquared(
                                    camera
                            )
                    )
            );

            return result.subList(
                    0,
                    maximum
            );
        }

        return result;
    }

    public static void clear() {
        INDEX.clear();
        CORNERS.clear();

        cached = List.of();

        cachedWorld = null;
        cachedTick = Long.MIN_VALUE;
    }

    @SubscribeEvent
    public static void tick(
            TickEvent.ClientTickEvent event
    ) {
        if (event.phase != TickEvent.Phase.START) {
            return;
        }

        boolean requested =
                GercNiagaraWaterSettings.enabled();

        if (GercNiagaraWaterCache.enabled() != requested) {
            GercNiagaraWaterCache.setEnabled(requested);
        }

        if (!requested && cachedWorld != null) {
            clear();
        }
    }

    @SubscribeEvent
    public static void logout(
            ClientPlayerNetworkEvent.LoggingOut event
    ) {
        clear();
    }
}
