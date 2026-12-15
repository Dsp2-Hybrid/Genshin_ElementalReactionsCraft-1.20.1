package com.dsp2.genshinerc.client.render.vfx.lumenfx.post;

import net.minecraft.resources.ResourceLocation;

import java.util.Objects;

public record GercNiagaraDrawProfile(
        boolean bloomEnabled,
        GercEffectPostProfiles.Profile bloom,
        GercNiagaraStyle.Profile style
) {

    public GercNiagaraDrawProfile {
        Objects.requireNonNull(bloom);
        Objects.requireNonNull(style);

        if (!bloomEnabled) {
            bloom = GercEffectPostProfiles.builtin();
        }
    }

    public static GercNiagaraDrawProfile resolve(
            ResourceLocation source
    ) {
        return resolve(
                source,
                GercNiagaraBloom.enabled(),
                GercEffectPostProfiles.manualDrawProfile()
        );
    }

    static GercNiagaraDrawProfile resolve(
            ResourceLocation source,
            boolean bloomEnabled,
            GercEffectPostProfiles.Profile manual
    ) {
        Objects.requireNonNull(source);

        GercEffectPostProfiles.Profile bloom =
                !bloomEnabled
                        ? GercEffectPostProfiles.builtin()
                        : manual != null
                        ? manual
                        : GercEffectPostProfiles.resolve(source);

        GercNiagaraStyle.Profile style =
                GercNiagaraStyle.resolveForDraw(source);

        return new GercNiagaraDrawProfile(
                bloomEnabled,
                bloom,
                style
        );
    }

    public boolean styleEnabled() {
        return !style.neutral();
    }

    public boolean requiresProcessing() {
        return bloomEnabled || styleEnabled();
    }

    public boolean compatibleWith(
            GercNiagaraDrawProfile other
    ) {
        return equals(other);
    }

    public String describe() {
        return "bloom=" + bloomEnabled
                + " style=" + styleEnabled()
                + " intensity=" + bloom.intensity()
                + " threshold=" + bloom.threshold()
                + " radius=" + bloom.radius();
    }
}