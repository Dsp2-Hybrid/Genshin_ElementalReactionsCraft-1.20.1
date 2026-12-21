package com.dsp2.genshinerc.client.render.vfx.lumenfx.post.pipeline.api;

import com.dsp2.genshinerc.client.render.vfx.lumenfx.GercNiagaraRegistry;
import com.dsp2.genshinerc.client.render.vfx.lumenfx.post.pipeline.resource.GercNiagaraPostLibrary;
import net.minecraft.resources.ResourceLocation;

import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;

public final class GercNiagaraPostApi {
    private static final Map<ResourceLocation, Binding> EFFECTS =
            new ConcurrentHashMap<>();

    private static final Map<ResourceLocation, Binding> SOURCES =
            new ConcurrentHashMap<>();

    private static final Map<ResourceLocation, GercNiagaraPostChain> PREVIEWS =
            new ConcurrentHashMap<>();

    // A Niagara renderer can carry its own post chain. The source disambiguates shared materials.
    private record RendererKey(ResourceLocation source, ResourceLocation fragment) {}
    private static final Map<RendererKey, GercNiagaraPostChain> RENDERERS = new ConcurrentHashMap<>();

    public static void bindRenderer(ResourceLocation source, ResourceLocation fragment, GercNiagaraPostChain chain) {
        RENDERERS.put(new RendererKey(Objects.requireNonNull(source), Objects.requireNonNull(fragment)),
                Objects.requireNonNull(chain));
    }

    public static void unbindRenderer(ResourceLocation source, ResourceLocation fragment) {
        RENDERERS.remove(new RendererKey(source, fragment));
    }

    /** Null keeps the owner (including its retained tail) unchanged. Preview has higher priority. */
    public static GercNiagaraPostChain renderer(ResourceLocation source, ResourceLocation fragment) {
        if (RENDERERS.isEmpty() || fragment == null || PREVIEWS.containsKey(source)) return null;
        return RENDERERS.get(new RendererKey(source, fragment));
    }

    private record Binding(
            ResourceLocation reference,
            GercNiagaraPostChain direct
    ) {
        GercNiagaraPostChain resolve() {
            return direct != null
                    ? direct
                    : GercNiagaraPostLibrary.chain(reference);
        }
    }

    private GercNiagaraPostApi() {
    }

    public static GercNiagaraPostChain.Builder chain() {
        return GercNiagaraPostChain.builder();
    }

    public static void bind(
            GercNiagaraRegistry.Effect effect,
            GercNiagaraPostChain chain
    ) {
        bindEffect(
                Objects.requireNonNull(effect).id(),
                chain
        );
    }

    public static void bind(
            GercNiagaraRegistry.Effect effect,
            ResourceLocation chainId
    ) {
        bindEffect(
                Objects.requireNonNull(effect).id(),
                chainId
        );
    }

    public static void bindEffect(
            ResourceLocation effect,
            GercNiagaraPostChain chain
    ) {
        EFFECTS.put(
                Objects.requireNonNull(effect),
                new Binding(null, Objects.requireNonNull(chain))
        );
    }

    public static void bindEffect(
            ResourceLocation effect,
            ResourceLocation chainId
    ) {
        EFFECTS.put(
                Objects.requireNonNull(effect),
                new Binding(Objects.requireNonNull(chainId), null)
        );
    }

    public static void bindSource(
            ResourceLocation source,
            GercNiagaraPostChain chain
    ) {
        SOURCES.put(
                Objects.requireNonNull(source),
                new Binding(null, Objects.requireNonNull(chain))
        );
    }

    public static void bindSource(
            ResourceLocation source,
            ResourceLocation chainId
    ) {
        SOURCES.put(
                Objects.requireNonNull(source),
                new Binding(Objects.requireNonNull(chainId), null)
        );
    }

    public static void unbindEffect(ResourceLocation effect) {
        EFFECTS.remove(effect);
    }

    public static void unbindSource(ResourceLocation source) {
        SOURCES.remove(source);
    }

    public static void preview(
            ResourceLocation source,
            GercNiagaraPostChain chain
    ) {
        PREVIEWS.put(
                Objects.requireNonNull(source),
                Objects.requireNonNull(chain)
        );
    }

    public static void clearPreview(ResourceLocation source) {
        PREVIEWS.remove(source);
    }

    public static void clearPreviews() {
        PREVIEWS.clear();
    }

    public static GercNiagaraPostChain resolve(
            ResourceLocation effect,
            ResourceLocation source
    ) {
        Objects.requireNonNull(source);

        GercNiagaraPostChain preview = PREVIEWS.get(source);

        if (preview != null) {
            return preview;
        }

        if (effect != null) {
            Binding binding = EFFECTS.get(effect);

            if (binding != null) {
                return binding.resolve();
            }

            GercNiagaraPostChain resource =
                    GercNiagaraPostLibrary.effect(effect);

            if (resource != null) {
                return resource;
            }
        }

        Binding sourceBinding = SOURCES.get(source);

        if (sourceBinding != null) {
            return sourceBinding.resolve();
        }

        return GercNiagaraPostLibrary.source(source);
    }

    public static String status() {
        return "javaEffects=" + EFFECTS.size()
                + " javaSources=" + SOURCES.size()
                + " renderers=" + RENDERERS.size()
                + " previews=" + PREVIEWS.size()
                + " " + GercNiagaraPostLibrary.status();
    }
}
