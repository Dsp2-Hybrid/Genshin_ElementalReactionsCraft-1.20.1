package com.dsp2.genshinerc.client.render.vfx.lumenfx.post.gpu;

import com.dsp2.genshinerc.client.render.vfx.lumenfx.GercNiagaraRuntime;
import com.dsp2.genshinerc.client.render.vfx.lumenfx.post.GercNiagaraDrawPlan;
import com.dsp2.genshinerc.client.render.vfx.lumenfx.post.GercNiagaraDrawProfile;
import com.kltyton.lumenfx.effect.render.TranslucencyPass;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.function.Predicate;

public final class GercNiagaraSectionPlanner {

    public record Section(
            int first,
            int end,
            GercNiagaraDrawProfile profile
    ) {
        public Section {
            if (first < 0 || end <= first) {
                throw new IllegalArgumentException(
                        "Invalid Niagara section"
                );
            }
        }

        public boolean process() {
            return profile != null;
        }

        public int size() {
            return end - first;
        }

        public <T> List<T> slice(
                List<T> batches
        ) {
            return batches.subList(
                    first,
                    end
            );
        }
    }

    public record Plan(
            List<Section> sections,
            int total,
            int managed,
            int unknown,
            int unsupported,
            int unmanaged,
            int tailBatches,
            int requestedRuns,
            int scheduledRuns,
            int skippedRuns
    ) {
        public Plan {
            sections = List.copyOf(sections);

            int cursor = 0;

            for (Section section : sections) {
                if (section.first() != cursor) {
                    throw new IllegalArgumentException(
                            "Niagara section ordering mismatch"
                    );
                }

                cursor = section.end();
            }

            if (cursor != total) {
                throw new IllegalArgumentException(
                        "Niagara section coverage mismatch"
                );
            }
        }

        public boolean actionable() {
            return scheduledRuns > 0;
        }

        public boolean partial() {
            return unknown > 0
                    || unsupported > 0
                    || unmanaged > 0
                    || skippedRuns > 0;
        }
    }

    private static final int MAX_SECTIONS = 128;

    private GercNiagaraSectionPlanner() {
    }

    private static GercNiagaraDrawProfile eligibleProfile(
            GercNiagaraDrawPlan.Entry entry, Object frame,
            boolean styleOnly
    ) {
        if (entry == null) {
            return null;
        }

        GercNiagaraDrawProfile profile =
                GercNiagaraBatchRuns.profile(entry, frame);

        if (styleOnly) {
            return profile.styleEnabled()
                    ? profile
                    : null;
        }

        return profile.requiresProcessing()
                ? profile
                : null;
    }

    private static void append(
            List<Section> sections,
            int first,
            int end,
            GercNiagaraDrawProfile profile
    ) {
        if (end <= first) {
            return;
        }

        if (!sections.isEmpty()) {
            int lastIndex = sections.size() - 1;

            Section previous = sections.get(
                    lastIndex
            );

            if (previous.end() == first
                    && Objects.equals(
                            previous.profile(),
                            profile
                    )) {
                sections.set(
                        lastIndex,
                        new Section(
                                previous.first(),
                                end,
                                profile
                        )
                );

                return;
            }
        }

        sections.add(
                new Section(
                        first,
                        end,
                        profile
                )
        );
    }

    public static Plan create(
            List<?> batches,
            GercNiagaraDrawPlan.Snapshot snapshot,
            boolean linear,
            boolean styleOnly,
            TranslucencyPass stage,
            int remaining,
            Predicate<Object> linearSupport
    ) {
        Objects.requireNonNull(batches);
        Objects.requireNonNull(snapshot);
        Objects.requireNonNull(linearSupport);

        int total = batches.size();

        if (total == 0) {
            return new Plan(
                    List.of(),
                    0, 0, 0, 0, 0,
                    0, 0, 0, 0
            );
        }

        List<Section> raw =
                new ArrayList<>();

        int managed = 0;
        int unknown = 0;
        int unsupported = 0;
        int unmanaged = 0;
        int tails = 0;

        int first = 0;

        GercNiagaraDrawProfile previous = null;

        for (int i = 0; i < total; i++) {
            Object batch = batches.get(i);

            Object frame =
                    GercNiagaraBatchRuns.frame(batch);

            GercNiagaraDrawProfile profile = null;

            if (frame == null) {
                unmanaged++;
            } else {
                GercNiagaraDrawPlan.Entry entry =
                        GercNiagaraGpuOwners.resolve(
                                frame,
                                snapshot
                        );

                if (entry == null) {
                    unknown++;
                } else {
                    managed++;

                    if (GercNiagaraRuntime.get(
                            entry.instanceId()
                    ) == null) {
                        tails++;
                    }

                    profile = eligibleProfile(
                            entry, frame,
                            styleOnly
                    );

                    if (profile != null) {
                        boolean supported = linear
                                ? linearSupport.test(batch)
                                : GercNiagaraTransmissionRenderer.supported(
                                        List.of(batch),
                                        stage
                                );

                        if (!supported) {
                            unsupported++;
                            profile = null;
                        }
                    }
                }
            }

            if (i == 0) {
                previous = profile;

                continue;
            }

            if (Objects.equals(
                    previous,
                    profile
            )) {
                continue;
            }

            append(
                    raw,
                    first,
                    i,
                    previous
            );

            first = i;
            previous = profile;
        }

        append(
                raw,
                first,
                total,
                previous
        );

        int requested = 0;
        int scheduled = 0;
        int skipped = 0;

        List<Section> result =
                new ArrayList<>();

        int budget = Math.max(
                0,
                remaining
        );

        for (Section section : raw) {
            GercNiagaraDrawProfile profile =
                    section.profile();

            if (profile != null) {
                requested++;

                if (scheduled >= budget
                        || result.size() >= MAX_SECTIONS - 1) {
                    skipped++;
                    profile = null;
                } else {
                    scheduled++;
                }
            }

            append(
                    result,
                    section.first(),
                    section.end(),
                    profile
            );
        }

        return new Plan(
                result,
                total,
                managed,
                unknown,
                unsupported,
                unmanaged,
                tails,
                requested,
                scheduled,
                skipped
        );
    }
}
