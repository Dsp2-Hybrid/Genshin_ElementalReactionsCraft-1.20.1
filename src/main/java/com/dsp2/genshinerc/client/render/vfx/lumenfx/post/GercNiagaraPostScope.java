package com.dsp2.genshinerc.client.render.vfx.lumenfx.post;

import com.mojang.blaze3d.systems.RenderSystem;

import java.util.Objects;

public final class GercNiagaraPostScope implements AutoCloseable {

    private static final ThreadLocal<GercNiagaraPostScope> CURRENT =
            new ThreadLocal<>();

    private final GercNiagaraDrawProfile profile;
    private final GercNiagaraPostScope previous;
    private final GercEffectPostProfiles.Profile previousBloom;
    private final Thread ownerThread;

    private boolean closed;

    private GercNiagaraPostScope(
            GercNiagaraDrawProfile profile,
            GercEffectPostProfiles.Profile previousBloom
    ) {
        this.profile = Objects.requireNonNull(profile);
        this.previous = CURRENT.get();
        this.previousBloom = previousBloom;
        this.ownerThread = Thread.currentThread();
    }

    public static GercNiagaraPostScope open(
            GercNiagaraDrawProfile profile,
            GercEffectPostProfiles.Profile previousBloom
    ) {
        if (!RenderSystem.isOnRenderThread()) {
            throw new IllegalStateException(
                    "Niagara post scope requires the render thread"
            );
        }

        GercNiagaraPostScope scope =
                new GercNiagaraPostScope(
                        profile,
                        previousBloom
                );

        CURRENT.set(scope);

        try {
            if (profile.bloomEnabled()
                    && previousBloom != null
                    && !profile.bloom().equals(previousBloom)) {
                profile.bloom().apply();
            }

            return scope;
        } catch (RuntimeException | LinkageError error) {
            scope.close();
            throw error;
        }
    }

    public static GercNiagaraDrawProfile current() {
        GercNiagaraPostScope scope = CURRENT.get();

        return scope == null
                ? null
                : scope.profile;
    }

    public static boolean active() {
        return CURRENT.get() != null;
    }

    @Override
    public void close() {
        if (closed) {
            return;
        }

        if (ownerThread != Thread.currentThread()) {
            throw new IllegalStateException(
                    "Niagara post scope closed from another thread"
            );
        }

        if (CURRENT.get() != this) {
            throw new IllegalStateException(
                    "Niagara post scope closed out of order"
            );
        }

        closed = true;

        try {
            if (profile.bloomEnabled()
                    && previousBloom != null
                    && !profile.bloom().equals(previousBloom)) {
                previousBloom.apply();
            }
        } finally {
            if (previous == null) {
                CURRENT.remove();
            } else {
                CURRENT.set(previous);
            }
        }
    }
}
