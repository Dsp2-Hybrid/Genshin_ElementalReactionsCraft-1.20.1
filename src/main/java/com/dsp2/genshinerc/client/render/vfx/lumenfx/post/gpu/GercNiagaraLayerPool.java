package com.dsp2.genshinerc.client.render.vfx.lumenfx.post.gpu;

import com.kltyton.lumenfx.gpu.LumenGpuBootstrap;
import com.kltyton.lumenfx.gpu.gl.DirectGlTextureView;
import com.kltyton.lumenfx.gpu.texture.LumenGpuTextureView;
import com.kltyton.lumenfx.gpu.texture.LumenRenderTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.logging.LogUtils;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL30;
import org.slf4j.Logger;

public final class GercNiagaraLayerPool {

    private static final Logger LOGGER =
            LogUtils.getLogger();

    private static final long DEFAULT_BUDGET =
            96L * 1024L * 1024L;

    private static GercNiagaraLayerTarget target;

    private static boolean leased;

    private static long budgetBytes = DEFAULT_BUDGET;

    private static long allocations;
    private static long reuses;
    private static long releases;
    private static long rejected;

    private GercNiagaraLayerPool() {
    }

    public static GercNiagaraLayerTarget acquire(
            LumenRenderTarget original,
            LumenGpuTextureView readOnlyDepth
    ) {
        if (!RenderSystem.isOnRenderThread()
                || leased
                || original == null) {
            return null;
        }

        if (!(original.getColorTextureView()
                instanceof DirectGlTextureView view)) {
            return null;
        }

        if (view.isClosed()
                || view.glHandle() <= 0
                || view.glFboMipLevel() != 0
                || view.baseMipLevel() != 0
                || view.samplesImageArray()
                || view.isSrgbAlias()
                || view.glTexture().glTarget()
                != GL11.GL_TEXTURE_2D) {
            return null;
        }

        int width = view.getWidth(0);
        int height = view.getHeight(0);

        if (width < 2
                || height < 2
                || width != original.width
                || height != original.height) {
            return null;
        }

        long required = (long) width * height * 8L;

        if (required > budgetBytes) {
            rejected++;
            return null;
        }

        var format = view.glTexture().getFormat();

        if (format.glInternalFormat()
                != GL30.GL_RGBA16F) {
            rejected++;
            return null;
        }

        int usage = view.glTexture().usage();

        if (target == null
                || !target.compatible(
                        width,
                        height,
                        format,
                        usage
                )) {
            if (target != null && !releaseNow()) {
                rejected++;
                return null;
            }

            target = new GercNiagaraLayerTarget(
                    width,
                    height,
                    format,
                    usage
            );

            allocations++;
        } else {
            reuses++;
        }

        if (target.colorHandle() == view.glHandle()) {
            rejected++;
            return null;
        }

        try {
            target.borrowDepth(
                    original,
                    readOnlyDepth
            );

            leased = true;

            return target;
        } catch (RuntimeException | LinkageError error) {
            target.detachDepth();
            rejected++;

            return null;
        }
    }

    public static void finish(
            GercNiagaraLayerTarget layer
    ) {
        if (layer == null
                || layer != target
                || !leased) {
            return;
        }

        layer.detachDepth();

        leased = false;
    }

    public static long allocatedBytes() {
        return target == null
                ? 0L
                : target.colorBytes();
    }

    public static void setBudgetMiB(int value) {
        if (value < 8 || value > 512) {
            throw new IllegalArgumentException(
                    "Layer budget must be 8 to 512 MiB"
            );
        }

        budgetBytes =
                (long) value * 1024L * 1024L;
    }

    private static boolean releaseNow() {
        if (leased) {
            return false;
        }

        if (target == null) {
            return true;
        }

        try {
            var backend =
                    LumenGpuBootstrap.directBackend();

            if (backend == null) {
                return false;
            }

            backend.directDevice()
                    .invalidateFramebuffers();

            target.destroyBuffers();

            target = null;

            releases++;

            return true;
        } catch (RuntimeException | LinkageError error) {
            LOGGER.error(
                    "[GERC-Niagara-Layer] Cannot release HDR layer",
                    error
            );

            return false;
        }
    }

    public static void release() {
        if (!RenderSystem.isOnRenderThread()) {
            RenderSystem.recordRenderCall(
                    GercNiagaraLayerPool::release
            );

            return;
        }

        releaseNow();
    }

    public static String status() {
        return "allocatedBytes=" + allocatedBytes()
                + " budgetBytes=" + budgetBytes
                + " leased=" + leased
                + " allocations=" + allocations
                + " reuses=" + reuses
                + " releases=" + releases
                + " rejected=" + rejected;
    }
}
