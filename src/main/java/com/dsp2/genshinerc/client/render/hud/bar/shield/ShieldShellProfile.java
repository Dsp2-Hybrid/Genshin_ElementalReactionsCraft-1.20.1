package com.dsp2.genshinerc.client.render.hud.bar.shield;

import com.dsp2.genshinerc.common.core.combat.shield.ShieldKind;
import com.dsp2.genshinerc.common.core.element.ElementType;

public enum ShieldShellProfile {
    STANDARD,
    HYDRO;

    public static ShieldShellProfile of(ClientShieldState state) {
        return state.kind() == ShieldKind.ELEMENTAL && state.element == ElementType.HYDRO ? HYDRO : STANDARD;
    }

    public float overlayOpacity(float alpha) {
        return this == HYDRO ? alpha * 0.52f : alpha;
    }

    public float shellOpacity(boolean seam, float rim) {
        if (this == HYDRO) {
            float gradient = rim * (0.74f + 0.26f * rim);
            return seam ? 0.060f + 0.120f * gradient : 0.037f + 0.103f * gradient;
        }
        return seam ? 0.105f + 0.265f * rim : 0.066f + 0.259f * rim;
    }
}
