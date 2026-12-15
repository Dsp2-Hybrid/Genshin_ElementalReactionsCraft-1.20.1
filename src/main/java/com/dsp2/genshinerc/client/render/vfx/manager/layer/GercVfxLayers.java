package com.dsp2.genshinerc.client.render.vfx.manager.layer;

import com.dsp2.genshinerc.client.render.vfx.lumenfx.GercNiagaraLights;
import com.dsp2.genshinerc.client.render.vfx.lumenfx.GercNiagaraRegistry;
import com.dsp2.genshinerc.client.render.vfx.lumenfx.GercNiagaraRuntime;
import com.dsp2.genshinerc.client.render.vfx.lumenfx.GercNiagaraTrails;
import com.dsp2.genshinerc.client.render.vfx.lumenfx.GercSweptMesh;

import java.util.Locale;

public final class GercVfxLayers {

    public enum Layer {
        NATIVE,
        AAA,
        UE,
        MESH
    }

    private static boolean nativeEnabled = true;
    private static boolean aaaEnabled = true;

    private static GercNiagaraRegistry.TrailMode previousTrail =
            GercNiagaraRegistry.TrailMode.DEBUG;

    private static GercSweptMesh.Mode previousMesh =
            GercSweptMesh.Mode.RIBBON;

    private static long nativeSuppressed;
    private static long aaaSuppressed;
    private static long alternateSuppressed;

    private GercVfxLayers() {
    }

    public static boolean nativeEnabled() {
        return nativeEnabled;
    }

    public static boolean aaaEnabled() {
        return aaaEnabled;
    }

    public static boolean ueEnabled() {
        return GercNiagaraRegistry.trailMode()
                != GercNiagaraRegistry.TrailMode.OFF;
    }

    public static boolean meshEnabled() {
        return GercSweptMesh.mode()
                != GercSweptMesh.Mode.OFF;
    }

    public static boolean enabled(Layer layer) {
        return switch (layer) {
            case NATIVE -> nativeEnabled();
            case AAA -> aaaEnabled();
            case UE -> ueEnabled();
            case MESH -> meshEnabled();
        };
    }

    public static void set(Layer layer, boolean enabled) {
        switch (layer) {
            case NATIVE -> nativeEnabled = enabled;
            case AAA -> aaaEnabled = enabled;
            case UE -> setUe(enabled);
            case MESH -> setMesh(enabled);
        }
    }

    public static void toggle(Layer layer) {
        set(layer, !enabled(layer));
    }

    private static void setUe(boolean enabled) {
        var current = GercNiagaraRegistry.trailMode();

        if (!enabled) {
            if (current != GercNiagaraRegistry.TrailMode.OFF) {
                previousTrail = current;
            }

            GercNiagaraRegistry.setTrailMode(
                    GercNiagaraRegistry.TrailMode.OFF
            );

            GercNiagaraTrails.clear();

            GercNiagaraRuntime.stopChannel(
                    GercNiagaraRuntime.Channel.COMBAT,
                    GercNiagaraRuntime.EndReason.USER
            );

            return;
        }

        if (current == GercNiagaraRegistry.TrailMode.OFF) {
            GercNiagaraRegistry.setTrailMode(previousTrail);
        }

        com.dsp2.genshinerc.client.render.vfx.lumenfx.post.gpu.GercNiagaraSceneDelta.synchronizeCombatDisplay();
    }

    private static void setMesh(boolean enabled) {
        var current = GercSweptMesh.mode();

        if (!enabled) {
            if (current != GercSweptMesh.Mode.OFF) {
                previousMesh = current;

                GercSweptMesh.setMode(
                        GercSweptMesh.Mode.OFF
                );
            }

            return;
        }

        if (current == GercSweptMesh.Mode.OFF) {
            GercSweptMesh.setMode(previousMesh);
        }
    }

    public static void solo(Layer selected) {
        for (Layer layer : Layer.values()) {
            set(layer, layer == selected);
        }
    }

    public static void all() {
        for (Layer layer : Layer.values()) {
            set(layer, true);
        }
    }

    public static void none() {
        for (Layer layer : Layer.values()) {
            set(layer, false);
        }
    }

    public static void classic() {
        set(Layer.NATIVE, true);
        set(Layer.AAA, true);
        set(Layer.UE, false);
        set(Layer.MESH, false);
    }

    public static void hybrid() {
        set(Layer.NATIVE, false);
        set(Layer.AAA, false);
        set(Layer.UE, true);
        set(Layer.MESH, true);
    }

    public static void reset() {
        nativeEnabled = true;
        aaaEnabled = true;

        previousTrail = GercNiagaraRegistry.TrailMode.DEBUG;
        previousMesh = GercSweptMesh.Mode.RIBBON;

        GercNiagaraTrails.clear();

        GercNiagaraRegistry.setTrailMode(
                GercNiagaraRegistry.TrailMode.DEBUG
        );

        GercSweptMesh.setMode(
                GercSweptMesh.Mode.OFF
        );
    }

    public static void recordNativeSuppressed() {
        nativeSuppressed++;
    }

    public static void recordAaaSuppressed() {
        aaaSuppressed++;
    }

    public static void recordAlternateSuppressed() {
        alternateSuppressed++;
    }

    public static String status() {
        return "native=" + nativeEnabled()
                + " aaa=" + aaaEnabled()
                + " ue=" + ueEnabled()
                + " mesh=" + meshEnabled();
    }

    public static String modes() {
        return "UE=" + GercNiagaraRegistry.trailMode()
                + " mesh=" + GercSweptMesh.mode()
                + " light=" + GercNiagaraLights.enabled();
    }

    public static String statistics() {
        return "nativeSkipped=" + nativeSuppressed
                + " aaaFramesSkipped=" + aaaSuppressed
                + " alternateSkipped=" + alternateSuppressed;
    }

    public static String name(Layer layer) {
        return layer.name().toLowerCase(Locale.ROOT);
    }
}
