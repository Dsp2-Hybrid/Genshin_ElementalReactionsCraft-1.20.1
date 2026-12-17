package com.dsp2.genshinerc.client.render.vfx.feature.light;

import it.unimi.dsi.fastutil.longs.Long2ByteOpenHashMap;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL11;

import java.nio.ByteBuffer;

public final class GercPointLightOcclusion {

    public static final int MAX_RADIUS = 24;
    public static final int MAX_EDGE = MAX_RADIUS * 2 + 1;
    public static final int WIDTH = MAX_EDGE * MAX_EDGE;
    public static final int OFFSET_Y = 7 * 64;
    public static final int HEIGHT = OFFSET_Y + MAX_EDGE * 64;

    private static final ByteBuffer DATA =
            BufferUtils.createByteBuffer(
                    MAX_EDGE * MAX_EDGE * MAX_EDGE
            );

    private static final Long2ByteOpenHashMap CACHE =
            new Long2ByteOpenHashMap(8192);

    private static final BlockPos.MutableBlockPos POS =
            new BlockPos.MutableBlockPos();

    private static long samples;
    private static long cacheHits;
    private static long uploads;
    private static long occupied;

    private GercPointLightOcclusion() {
    }

    public static void beginFrame() {
        CACHE.clear();
        CACHE.defaultReturnValue((byte) -1);
        samples = 0L;
        cacheHits = 0L;
        uploads = 0L;
        occupied = 0L;
    }

    public static void upload(
            ClientLevel level,
            Vec3 position,
            float radius,
            int index
    ) {
        int half = Mth.clamp(
                Mth.ceil(radius),
                1,
                MAX_RADIUS
        );

        int edge = half * 2 + 1;

        int centerX = Mth.floor(position.x);
        int centerY = Mth.floor(position.y);
        int centerZ = Mth.floor(position.z);

        int minX = centerX - half;
        int minY = centerY - half;
        int minZ = centerZ - half;

        double limit = radius + 1.733D;
        double limitSquared = limit * limit;

        DATA.clear();

        for (int y = 0; y < edge; y++) {
            int by = minY + y;

            double dy = by + 0.5D - position.y;

            for (int z = 0; z < edge; z++) {
                int bz = minZ + z;

                double dz = bz + 0.5D - position.z;

                double yz = dy * dy + dz * dz;

                for (int x = 0; x < edge; x++) {
                    int bx = minX + x;

                    double dx = bx + 0.5D - position.x;

                    if (dx * dx + yz > limitSquared) {
                        DATA.put((byte) 0);
                        continue;
                    }

                    long key = BlockPos.asLong(bx, by, bz);

                    byte value = CACHE.get(key);

                    if (value < 0) {
                        POS.set(bx, by, bz);

                        var state = level.getBlockState(POS);

                        boolean solid =
                                !state.isAir()
                                        && state.canOcclude()
                                        && state.isSolidRender(level, POS);

                        value = (byte) (solid ? 1 : 0);

                        CACHE.put(key, value);

                        samples++;
                    } else {
                        cacheHits++;
                    }

                    if (value != 0) {
                        occupied++;
                    }

                    DATA.put(
                            value == 0
                                    ? (byte) 0
                                    : (byte) 255
                    );
                }
            }
        }

        DATA.flip();

        GL11.glTexSubImage2D(
                GL11.GL_TEXTURE_2D,
                0,
                0,
                OFFSET_Y + index * MAX_EDGE,
                edge * edge,
                edge,
                GL11.GL_RED,
                GL11.GL_UNSIGNED_BYTE,
                DATA
        );

        uploads++;
    }

    public static String status() {
        return "samples=" + samples
                + " cacheHits=" + cacheHits
                + " uploads=" + uploads
                + " occupied=" + occupied;
    }
}
