package com.dsp2.genshinerc.client.render.vfx.lumenfx.post;

import com.mojang.blaze3d.systems.RenderSystem;

import java.util.Objects;

public final class GercNiagaraExecutionScope implements AutoCloseable {

    private static final ThreadLocal<GercNiagaraExecutionScope> CURRENT =
            new ThreadLocal<>();

    private final GercNiagaraScenePolicy.Execution execution;

    private final GercNiagaraExecutionScope previous;

    private final Thread ownerThread;

    private boolean closed;

    private GercNiagaraExecutionScope(
            GercNiagaraScenePolicy.Execution execution
    ) {
        this.execution = Objects.requireNonNull(execution);

        this.previous = CURRENT.get();
        this.ownerThread = Thread.currentThread();

        CURRENT.set(this);
    }

    public static GercNiagaraExecutionScope open(
            GercNiagaraScenePolicy.Execution execution
    ) {
        if (!RenderSystem.isOnRenderThread()) {
            throw new IllegalStateException(
                    "Niagara execution requires the render thread"
            );
        }

        return new GercNiagaraExecutionScope(execution);
    }

    public static GercNiagaraScenePolicy.Execution current() {
        GercNiagaraExecutionScope scope = CURRENT.get();

        return scope == null
                ? GercNiagaraScenePolicy.Execution.STYLE_AND_BLOOM
                : scope.execution;
    }

    public static boolean bloomAllowed() {
        return current()
                == GercNiagaraScenePolicy.Execution.STYLE_AND_BLOOM;
    }

    public static boolean styleAllowed() {
        return current()
                != GercNiagaraScenePolicy.Execution.NONE;
    }

    public static boolean styleOnly() {
        return current()
                == GercNiagaraScenePolicy.Execution.STYLE_ONLY;
    }

    @Override
    public void close() {
        if (closed) {
            return;
        }

        if (Thread.currentThread() != ownerThread) {
            throw new IllegalStateException(
                    "Niagara execution thread mismatch"
            );
        }

        if (CURRENT.get() != this) {
            throw new IllegalStateException(
                    "Niagara execution scope order mismatch"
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
