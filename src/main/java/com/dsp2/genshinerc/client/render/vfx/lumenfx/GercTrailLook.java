package com.dsp2.genshinerc.client.render.vfx.lumenfx;

/** fire001 sprite gain, electric masked coverage, empty003 ribbon gain and shading. */
public record GercTrailLook(float sparks, float arcs, float ribbon, boolean astral) {
    public static final GercTrailLook ASTRAL = new GercTrailLook(.24f, 0f, 1f, true);
    public static final GercTrailLook ELECTRIC = new GercTrailLook(1f, 1f, 1f, false);
    public GercTrailLook {
        if (!(sparks >= 0 && sparks <= 4 && arcs >= 0 && arcs <= 2 && ribbon >= 0 && ribbon <= 4))
            throw new IllegalArgumentException("Expected sparks 0..4, arcs 0..2 and ribbon 0..4");
    }
}
