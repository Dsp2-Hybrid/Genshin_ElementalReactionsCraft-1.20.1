package com.dsp2.genshinerc.client.render.vfx.lumenfx.post;

public final class GercNiagaraSpatialContext
        implements AutoCloseable {

    private static final ThreadLocal<GercNiagaraSpatialContext> CURRENT =
            new ThreadLocal<>();

    private final GercNiagaraSpatialContext previous;

    private final Thread thread;

    private final boolean transmission;

    private boolean closed;

    private GercNiagaraSpatialContext(
            boolean transmission
    ) {
        this.previous = CURRENT.get();
        this.thread = Thread.currentThread();
        this.transmission = transmission;

        CURRENT.set(this);
    }

    public static GercNiagaraSpatialContext transmission() {
        return new GercNiagaraSpatialContext(true);
    }

    public static boolean transmissionActive() {
        GercNiagaraSpatialContext context = CURRENT.get();

        return context != null
                && context.transmission;
    }

    @Override
    public void close() {
        if (closed) {
            return;
        }

        if (Thread.currentThread() != thread) {
            throw new IllegalStateException(
                    "Niagara spatial context thread mismatch"
            );
        }

        if (CURRENT.get() != this) {
            throw new IllegalStateException(
                    "Niagara spatial context order mismatch"
            );
        }

        closed = true;

        if (previous == null) {
            CURRENT.remove();
        } else {
            CURRENT.set(previous);
        }
    }
}
