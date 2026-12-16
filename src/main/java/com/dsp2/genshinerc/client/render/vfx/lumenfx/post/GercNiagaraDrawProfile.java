package com.dsp2.genshinerc.client.render.vfx.lumenfx.post;

import com.dsp2.genshinerc.client.render.vfx.lumenfx.post.pipeline.api.GercNiagaraPostApi;
import com.dsp2.genshinerc.client.render.vfx.lumenfx.post.pipeline.api.GercNiagaraPostChain;
import net.minecraft.resources.ResourceLocation;

import java.util.Objects;

public record GercNiagaraDrawProfile(
        boolean bloomEnabled,
        GercEffectPostProfiles.Profile bloom,
        GercNiagaraStyle.Profile style,
        GercNiagaraPostChain chain
) {
    public GercNiagaraDrawProfile {
        Objects.requireNonNull(bloom);
        Objects.requireNonNull(style);

        if (!bloomEnabled) {
            bloom = GercEffectPostProfiles.builtin();
        }
    }

    public GercNiagaraDrawProfile(
            boolean bloomEnabled,
            GercEffectPostProfiles.Profile bloom,
            GercNiagaraStyle.Profile style
    ) {
        this(bloomEnabled, bloom, style, null);
    }

    public static GercNiagaraDrawProfile resolve(
            ResourceLocation source
    ) {
        return resolve(
                null,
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
        return resolve(null, source, bloomEnabled, manual);
    }

    static GercNiagaraDrawProfile resolve(
            ResourceLocation effect,
            ResourceLocation source,
            boolean bloomEnabled,
            GercEffectPostProfiles.Profile manual
    ) {
        Objects.requireNonNull(source);

        GercNiagaraPostChain chain =
                GercNiagaraPostApi.resolve(effect, source);

        if (chain != null) {
            var chainBloom = chain.bloomProfile();

            boolean useBloom = bloomEnabled
                    && chainBloom != null;

            var selectedBloom =
                    !useBloom
                            ? GercEffectPostProfiles.builtin()
                            : manual != null
                            ? manual
                            : chainBloom;

            return new GercNiagaraDrawProfile(
                    useBloom,
                    selectedBloom,
                    chain.firstStyle(),
                    chain
            );
        }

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
                style,
                null
        );
    }

    public boolean styleEnabled() {
        return chain != null
                ? chain.hasStyle() && GercNiagaraStyle.available()
                : !style.neutral();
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
                + " radius=" + bloom.radius()
                + " orderedPasses="
                + (chain == null ? 0 : chain.passes().size());
    }
}
