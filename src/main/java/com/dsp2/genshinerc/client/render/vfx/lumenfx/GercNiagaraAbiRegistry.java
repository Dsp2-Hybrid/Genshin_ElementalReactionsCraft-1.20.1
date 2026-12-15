package com.dsp2.genshinerc.client.render.vfx.lumenfx;

import com.kltyton.lumenfx.client.resource.shader.NiagaraEmitterShaderAbi;
import com.kltyton.lumenfx.client.resource.shader.PreparedNiagaraShaders;
import net.minecraft.resources.ResourceLocation;

import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Pattern;

@SuppressWarnings({"deprecation", "removal"})
public final class GercNiagaraAbiRegistry {

    public static final String UE55_HEAD =
            "1cb68541789532f7681c7a2497f3df40206d2992";

    public static final String UTILITY_HEAD =
            "2f66b3f91297f7ad9261f18a70c836fa5472d645";

    public static final String RUNTIME =
            "0.4.1+hotfix2";

    private static final Pattern PIPELINE =
            Pattern.compile("niagara_[0-9a-f]{64}");

    private static final Map<ResourceLocation, Bundle> BUNDLES =
            new LinkedHashMap<>();

    private static final Set<ResourceLocation> ALLOWED =
            new LinkedHashSet<>();

    public record Bundle(
            ResourceLocation source,
            boolean required,
            Set<ResourceLocation> pipelines
    ) {
        public Bundle {
            Objects.requireNonNull(source);
            pipelines = Set.copyOf(pipelines);

            if (pipelines.isEmpty()) {
                throw new IllegalArgumentException(
                        "Empty Niagara pipeline bundle"
                );
            }
        }
    }

    public record Audit(
            boolean accepted,
            String reason,
            int standard,
            int local,
            int bundles
    ) {
    }

    private static volatile Audit last =
            new Audit(false, "NOT_EVALUATED", 0, 0, 0);

    static {
        registerAudited(
                new ResourceLocation(
                        "genshinerc",
                        "effects/ns_slashtrail_electric_mc"
                ),
                true,
                "niagara_95f27aa3a3677235558a56e63d05990ffa8c04d67aecab6345ed99ad009827fe",
                "niagara_b8e7f04d5713826c969a706be9f978d8a4440ebf6706bf7e42db56e94c7fe660",
                "niagara_e3cf90e7ef1d5dc7cc18444e92c6be65441575db451f2c74fccdc09faf91e3c8"
        );

        GercNiagaraApprovedBundles.register();
    }

    private GercNiagaraAbiRegistry() {
    }

    public static synchronized void registerAudited(
            ResourceLocation source,
            boolean required,
            String... pipelines
    ) {
        Objects.requireNonNull(source);
        Objects.requireNonNull(pipelines);

        if (!"genshinerc".equals(source.getNamespace())) {
            throw new IllegalArgumentException(
                    "Unsupported source namespace: " + source
            );
        }

        Set<ResourceLocation> ids = new LinkedHashSet<>();

        for (String pipeline : pipelines) {
            if (pipeline == null
                    || !PIPELINE.matcher(pipeline).matches()) {
                throw new IllegalArgumentException(
                        "Invalid pipeline: " + pipeline
                );
            }

            ResourceLocation id = new ResourceLocation(
                    "genshinerc",
                    pipeline
            );

            if (!ids.add(id)) {
                throw new IllegalArgumentException(
                        "Duplicate pipeline: " + pipeline
                );
            }
        }

        Bundle bundle = new Bundle(
                source,
                required,
                ids
        );

        Bundle previous = BUNDLES.get(source);

        if (previous != null && !previous.equals(bundle)) {
            throw new IllegalStateException(
                    "Conflicting Niagara registration: " + source
            );
        }

        BUNDLES.put(source, bundle);
        ALLOWED.addAll(ids);
    }

    public static synchronized Map<ResourceLocation, Bundle> bundles() {
        return Map.copyOf(BUNDLES);
    }

    public static synchronized boolean knownPipeline(
            ResourceLocation id
    ) {
        return ALLOWED.contains(id);
    }

    public static synchronized Audit audit(
            Map<ResourceLocation, PreparedNiagaraShaders> prepared,
            String utilityHead
    ) {
        if (prepared == null || prepared.isEmpty()) {
            return result(false, "EMPTY_MAP", 0, 0, 0);
        }

        if (!UTILITY_HEAD.equals(utilityHead)) {
            return result(false, "UTILITY_MISMATCH", 0, 0, 0);
        }

        int standard = 0;

        Set<ResourceLocation> local = new LinkedHashSet<>();

        for (var entry : prepared.entrySet()) {
            ResourceLocation id = entry.getKey();
            PreparedNiagaraShaders shader = entry.getValue();

            if (id == null || shader == null) {
                return result(
                        false, "NULL_PIPELINE",
                        standard, local.size(), 0
                );
            }

            String head = shader.engineHead();

            if (head == null) {
                return result(
                        false, "MISSING_HEAD:" + id,
                        standard, local.size(), 0
                );
            }

            if (NiagaraEmitterShaderAbi.matchesUtility(
                    head,
                    utilityHead
            )) {
                standard++;
                continue;
            }

            if (!UE55_HEAD.equals(head)) {
                return result(
                        false, "UNSUPPORTED_HEAD:" + id,
                        standard, local.size(), 0
                );
            }

            if (!ALLOWED.contains(id)) {
                return result(
                        false, "UNREGISTERED:" + id,
                        standard, local.size(), 0
                );
            }

            local.add(id);
        }

        if (local.isEmpty()) {
            return result(
                    false, "NO_AUDITED_PIPELINES",
                    standard, 0, 0
            );
        }

        Set<ResourceLocation> covered =
                new LinkedHashSet<>();

        int complete = 0;

        for (Bundle bundle : BUNDLES.values()) {
            if (local.containsAll(bundle.pipelines())) {
                covered.addAll(bundle.pipelines());
                complete++;
            } else if (bundle.required()) {
                return result(
                        false,
                        "INCOMPLETE_REQUIRED:" + bundle.source(),
                        standard,
                        local.size(),
                        complete
                );
            }
        }

        if (!covered.containsAll(local)) {
            Set<ResourceLocation> orphan =
                    new LinkedHashSet<>(local);

            orphan.removeAll(covered);

            return result(
                    false,
                    "INCOMPLETE_OR_ORPHAN:" + orphan,
                    standard,
                    local.size(),
                    complete
            );
        }

        return result(
                true,
                "ACCEPTED",
                standard,
                local.size(),
                complete
        );
    }

    private static Audit result(
            boolean accepted,
            String reason,
            int standard,
            int local,
            int bundles
    ) {
        Audit audit = new Audit(
                accepted,
                reason,
                standard,
                local,
                bundles
        );

        last = audit;

        return audit;
    }

    public static Audit lastAudit() {
        return last;
    }

    public static synchronized String status() {
        Audit audit = last;

        return "registered=" + BUNDLES.size()
                + " pipelines=" + ALLOWED.size()
                + " accepted=" + audit.accepted()
                + " local=" + audit.local()
                + " standard=" + audit.standard()
                + " complete=" + audit.bundles()
                + " result=" + audit.reason();
    }
}
