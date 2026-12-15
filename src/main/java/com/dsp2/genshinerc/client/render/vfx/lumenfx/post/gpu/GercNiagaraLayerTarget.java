package com.dsp2.genshinerc.client.render.vfx.lumenfx.post.gpu;

import com.kltyton.lumenfx.gpu.gl.DirectGlTexture;
import com.kltyton.lumenfx.gpu.gl.DirectGlTextureView;
import com.kltyton.lumenfx.gpu.texture.LumenGpuFormat;
import com.kltyton.lumenfx.gpu.texture.LumenGpuTexture;
import com.kltyton.lumenfx.gpu.texture.LumenGpuTextureView;
import com.kltyton.lumenfx.gpu.texture.LumenRenderTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL30;

public final class GercNiagaraLayerTarget
        extends LumenRenderTarget {

    private final LumenGpuFormat format;

    private final int usage;

    private DirectGlTexture color;

    private DirectGlTextureView colorView;

    private LumenGpuTexture borrowedDepth;

    private LumenGpuTextureView borrowedDepthView;

    private boolean closed;

    public GercNiagaraLayerTarget(
            int width,
            int height,
            LumenGpuFormat format,
            int usage
    ) {
        super(width, height, true);

        if (format == null
                || format.glInternalFormat() != GL30.GL_RGBA16F) {
            throw new IllegalArgumentException(
                    "Niagara layer requires RGBA16F"
            );
        }

        this.format = format;
        this.usage = usage;

        createBuffers(width, height);
    }

    public boolean compatible(
            int width,
            int height,
            LumenGpuFormat format,
            int usage
    ) {
        return !closed
                && this.width == width
                && this.height == height
                && this.format == format
                && this.usage == usage
                && color != null
                && colorView != null
                && !color.isClosed()
                && !colorView.isClosed();
    }

    public void borrowDepth(
            LumenRenderTarget original,
            LumenGpuTextureView readOnlyDepth
    ) {
        requireThread();

        if (closed || original == null) {
            throw new IllegalStateException(
                    "Niagara layer is unavailable"
            );
        }

        if (original.width != width
                || original.height != height) {
            throw new IllegalArgumentException(
                    "Niagara layer size mismatch"
            );
        }

        LumenGpuTextureView selected =
                readOnlyDepth != null
                        ? readOnlyDepth
                        : original.getDepthTextureView();

        if (selected == null) {
            detachDepth();
            return;
        }

        if (!(selected instanceof DirectGlTextureView view)
                || view.isClosed()
                || view.glHandle() <= 0
                || view.getWidth(0) != width
                || view.getHeight(0) != height
                || view.glTexture().glTarget()
                != GL11.GL_TEXTURE_2D) {
            throw new IllegalArgumentException(
                    "Incompatible Niagara depth attachment"
            );
        }

        borrowedDepth = view.texture();
        borrowedDepthView = view;
    }

    public void detachDepth() {
        borrowedDepth = null;
        borrowedDepthView = null;
    }

    public long colorBytes() {
        return color == null
                ? 0L
                : (long) width * height * 8L;
    }

    public int colorHandle() {
        return color == null
                ? 0
                : color.glHandle();
    }

    @Override
    public void resize(
            int width,
            int height
    ) {
        requireThread();

        if (closed) {
            throw new IllegalStateException(
                    "Closed Niagara layer"
            );
        }

        if (this.width == width
                && this.height == height
                && color != null) {
            return;
        }

        if (color != null || colorView != null) {
            throw new IllegalStateException(
                    "Replace the Niagara layer through its owner"
            );
        }

        createBuffers(width, height);
    }

    @Override
    public void createBuffers(
            int width,
            int height
    ) {
        requireThread();

        if (closed) {
            throw new IllegalStateException(
                    "Closed Niagara layer"
            );
        }

        if (width < 2 || height < 2) {
            throw new IllegalArgumentException(
                    "Invalid Niagara layer size"
            );
        }

        if (color != null || colorView != null) {
            throw new IllegalStateException(
                    "Niagara layer already allocated"
            );
        }

        DirectGlTexture next =
                DirectGlTexture.createOwned(
                        "GERC Niagara Independent HDR Layer",
                        usage,
                        format,
                        width,
                        height,
                        1,
                        1
                );

        try {
            DirectGlTextureView view =
                    new DirectGlTextureView(
                            next,
                            0,
                            1
                    );

            if (view.glHandle() <= 0
                    || next.isClosed()
                    || !GL11.glIsTexture(view.glHandle())) {
                view.close();

                throw new IllegalStateException(
                        "Failed to allocate Niagara HDR layer"
                );
            }

            color = next;
            colorView = view;

            this.width = width;
            this.height = height;
        } catch (RuntimeException | LinkageError error) {
            next.close();
            throw error;
        }
    }

    @Override
    public void destroyBuffers() {
        requireThread();

        if (closed) {
            return;
        }

        closed = true;

        detachDepth();

        if (colorView != null) {
            colorView.close();
            colorView = null;
        }

        if (color != null) {
            color.close();
            color = null;
        }
    }

    @Override
    public void copyDepthFrom(
            LumenRenderTarget other
    ) {
        throw new UnsupportedOperationException(
                "Niagara layer borrows depth"
        );
    }

    @Override
    public void blitAndBlendToTexture(
            LumenGpuTextureView destinationColor,
            LumenGpuTextureView destinationDepth
    ) {
        throw new UnsupportedOperationException(
                "Niagara layers require explicit HDR composition"
        );
    }

    @Override
    public LumenGpuTexture getColorTexture() {
        return color;
    }

    @Override
    public LumenGpuTextureView getColorTextureView() {
        return colorView;
    }

    @Override
    public LumenGpuTexture getDepthTexture() {
        return borrowedDepth;
    }

    @Override
    public LumenGpuTextureView getDepthTextureView() {
        return borrowedDepthView;
    }

    private static void requireThread() {
        if (!RenderSystem.isOnRenderThread()) {
            throw new IllegalStateException(
                    "Niagara layer requires the render thread"
            );
        }
    }
}
