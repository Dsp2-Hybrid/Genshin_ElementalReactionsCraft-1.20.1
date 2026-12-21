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
            return fromChain(chain, bloomEnabled, manual);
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

    private static GercNiagaraDrawProfile fromChain(GercNiagaraPostChain chain, boolean enabled,
                                                     GercEffectPostProfiles.Profile manual) {
        var requested = chain.bloomProfile();
        boolean useBloom = enabled && requested != null;
        var profile = !useBloom ? GercEffectPostProfiles.builtin() : manual != null ? manual : requested;
        return new GercNiagaraDrawProfile(useBloom, profile, chain.firstStyle(), chain);
    }

    public GercNiagaraDrawProfile forRenderer(ResourceLocation source, ResourceLocation fragment) {
        var override = GercNiagaraPostApi.renderer(source, fragment);
        if (override == null || override == chain) return this;
        return fromChain(override, GercNiagaraBloom.enabled(), GercEffectPostProfiles.manualDrawProfile());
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
