package com.dsp2.genshinerc.client.render.vfx.lumenfx.post.pipeline.api;

import com.dsp2.genshinerc.client.render.vfx.lumenfx.post.GercEffectPostProfiles;
import com.dsp2.genshinerc.client.render.vfx.lumenfx.post.GercNiagaraStyle;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

public record GercNiagaraPostChain(
        List<Pass> passes
) {
    public static final int MAX_PASSES = 8;

    public enum Kind {
        STYLE,
        BLOOM
    }

    public record Pass(
            Kind kind,
            GercNiagaraStyle.Profile style,
            GercEffectPostProfiles.Profile bloom
    ) {
        public Pass {
            Objects.requireNonNull(kind);

            if (kind == Kind.STYLE) {
                Objects.requireNonNull(style);

                if (bloom != null) {
                    throw new IllegalArgumentException("Unexpected Bloom profile");
                }
            } else {
                Objects.requireNonNull(bloom);

                if (style != null) {
                    throw new IllegalArgumentException("Unexpected Style profile");
                }
            }
        }
    }

    public GercNiagaraPostChain {
        passes = List.copyOf(passes);

        if (passes.size() > MAX_PASSES) {
            throw new IllegalArgumentException("Too many Niagara post passes");
        }

        int blooms = 0;

        for (Pass pass : passes) {
            if (pass.kind() == Kind.BLOOM) {
                blooms++;
            }
        }

        if (blooms > 1) {
            throw new IllegalArgumentException("V1 supports one Bloom pass");
        }
    }

    public boolean hasStyle() {
        for (Pass pass : passes) {
            if (pass.kind() == Kind.STYLE
                    && !pass.style().neutral()) {
                return true;
            }
        }

        return false;
    }

    public GercNiagaraStyle.Profile firstStyle() {
        for (Pass pass : passes) {
            if (pass.kind() == Kind.STYLE
                    && !pass.style().neutral()) {
                return pass.style();
            }
        }

        return GercNiagaraStyle.builder();
    }

    public GercEffectPostProfiles.Profile bloomProfile() {
        for (Pass pass : passes) {
            if (pass.kind() == Kind.BLOOM) {
                return pass.bloom();
            }
        }

        return null;
    }

    public static Builder builder() {
        return new Builder();
    }

    public static final class Builder {
        private final List<Pass> passes = new ArrayList<>();

        public Builder style(GercNiagaraStyle.Profile profile) {
            Objects.requireNonNull(profile);

            if (!profile.neutral()) {
                add(new Pass(Kind.STYLE, profile, null));
            }

            return this;
        }

        private void add(Pass pass) {
            if (passes.size() >= MAX_PASSES) {
                throw new IllegalArgumentException("Niagara chain is full");
            }

            passes.add(pass);
        }

        public Builder parameter(
                GercNiagaraStyle.Param parameter,
                float value
        ) {
            return style(
                    GercNiagaraStyle.builder().with(parameter, value)
            );
        }

        public Builder exposure(float ev) {
            return parameter(GercNiagaraStyle.Param.EXPOSURE, ev);
        }

        public Builder hue(float degrees) {
            return parameter(GercNiagaraStyle.Param.HUE, degrees);
        }

        public Builder contrast(float value) {
            return parameter(GercNiagaraStyle.Param.CONTRAST, value);
        }

        public Builder gamma(float value) {
            return parameter(GercNiagaraStyle.Param.GAMMA, value);
        }

        public Builder vibrance(float value) {
            return parameter(GercNiagaraStyle.Param.VIBRANCE, value);
        }

        public Builder temperature(float value) {
            return parameter(GercNiagaraStyle.Param.TEMPERATURE, value);
        }

        public Builder tint(float value) {
            return parameter(GercNiagaraStyle.Param.TINT, value);
        }

        public Builder monochrome(float value) {
            return parameter(GercNiagaraStyle.Param.MONO, value);
        }

        public Builder chromaticAberration(float pixels) {
            return parameter(GercNiagaraStyle.Param.RGB_SPLIT, pixels);
        }

        public Builder glitch(float pixels, float speed) {
            return style(
                    GercNiagaraStyle.builder().glitch(pixels, speed)
            );
        }

        public Builder wave(float pixels, float speed) {
            return style(
                    GercNiagaraStyle.builder().wave(pixels, speed)
            );
        }

        public Builder pulse(float amplitude, float speed) {
            return style(
                    GercNiagaraStyle.builder().pulse(amplitude, speed)
            );
        }

        public Builder grain(float strength) {
            return parameter(GercNiagaraStyle.Param.GRAIN, strength);
        }

        public Builder scanline(float strength) {
            return parameter(GercNiagaraStyle.Param.SCANLINE, strength);
        }

        public Builder pixelate(float pixels) {
            return parameter(GercNiagaraStyle.Param.PIXEL_SIZE, pixels);
        }

        public Builder dissolve(float value) {
            return parameter(GercNiagaraStyle.Param.DISSOLVE, value);
        }

        public Builder edge(float strength) {
            return parameter(GercNiagaraStyle.Param.EDGE, strength);
        }

        public Builder ghost(float strength) {
            return parameter(GercNiagaraStyle.Param.GHOST, strength);
        }

        public Builder cutoff(float value) {
            return parameter(GercNiagaraStyle.Param.CUTOFF, value);
        }

        public Builder bloom(
                GercEffectPostProfiles.Profile profile
        ) {
            add(new Pass(
                    Kind.BLOOM,
                    null,
                    Objects.requireNonNull(profile)
            ));

            return this;
        }

        public Builder bloom(
                float intensity,
                float threshold,
                float radius
        ) {
            return bloom(
                    GercEffectPostProfiles.builtin()
                            .bloom(intensity, threshold, radius)
            );
        }

        public GercNiagaraPostChain build() {
            return new GercNiagaraPostChain(passes);
        }
    }
}
