package com.dsp2.genshinerc.client.render.vfx.lumenfx.post.gpu;

import com.dsp2.genshinerc.client.render.vfx.lumenfx.post.GercNiagaraDrawPlan;
import com.dsp2.genshinerc.client.render.vfx.lumenfx.post.GercNiagaraDrawProfile;
import com.dsp2.genshinerc.mixin.mods.client.lumenfx.AccessorGercNiagaraGpuBatch;
import com.kltyton.lumenfx.client.render.niagara.gpu.NiagaraGpuMeshFrame;
import com.kltyton.lumenfx.client.render.niagara.gpu.NiagaraGpuRibbonFrame;
import com.kltyton.lumenfx.client.render.niagara.gpu.NiagaraGpuSpriteFrame;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

public final class GercNiagaraBatchRuns {

    public enum Kind {
        SPRITE,
        RIBBON,
        MESH,
        OTHER
    }

    public record Run(
            int first,
            int end,
            GercNiagaraDrawProfile profile
    ) {
        public Run {
            if (first < 0 || end <= first) {
                throw new IllegalArgumentException(
                        "Invalid Niagara draw interval"
                );
            }
        }

        public int size() {
            return end - first;
        }

        public boolean owned() {
            return profile != null;
        }

        public boolean requiresProcessing() {
            return profile != null
                    && profile.requiresProcessing();
        }

        public <T> List<T> slice(List<T> original) {
            if (end > original.size()) {
                throw new IllegalArgumentException(
                        "Niagara draw interval exceeds batch count"
                );
            }

            return original.subList(first, end);
        }
    }

    public record Result(
            List<Run> runs,
            int batchCount,
            int ownedCount,
            int unknownCount,
            int passThroughCount,
            int spriteCount,
            int ribbonCount,
            int meshCount,
            boolean budgetExceeded
    ) {
        public Result {
            runs = List.copyOf(runs);
        }

        public boolean empty() {
            return batchCount == 0;
        }

        public boolean hasOwnedBatches() {
            return ownedCount > 0;
        }

        public boolean completeOwnership() {
            return ownedCount > 0
                    && unknownCount == 0
                    && passThroughCount == 0;
        }

        public boolean hasMultipleRuns() {
            return runs.size() > 1;
        }

        public int processingRuns() {
            int result = 0;

            for (Run run : runs) {
                if (run.requiresProcessing()) {
                    result++;
                }
            }

            return result;
        }

        public boolean routingCandidate() {
            return !budgetExceeded
                    && ownedCount > 0
                    && processingRuns() > 0;
        }
    }

    private static final Result EMPTY =
            new Result(
                    List.of(),
                    0,
                    0,
                    0,
                    0,
                    0,
                    0,
                    0,
                    false
            );

    private GercNiagaraBatchRuns() {
    }

    public static Object frame(Object batch) {
        if (!(batch instanceof AccessorGercNiagaraGpuBatch access)) {
            return null;
        }

        NiagaraGpuSpriteFrame sprite =
                access.genshinerc$getGpuSprite();

        NiagaraGpuRibbonFrame ribbon =
                access.genshinerc$getGpuRibbon();

        NiagaraGpuMeshFrame mesh =
                access.genshinerc$getGpuMesh();

        int present = 0;

        if (sprite != null) present++;
        if (ribbon != null) present++;
        if (mesh != null) present++;

        if (present != 1) {
            return null;
        }

        if (sprite != null) {
            return sprite;
        }

        if (ribbon != null) {
            return ribbon;
        }

        return mesh;
    }

    public static Kind kind(Object frame) {
        if (frame instanceof NiagaraGpuSpriteFrame) {
            return Kind.SPRITE;
        }

        if (frame instanceof NiagaraGpuRibbonFrame) {
            return Kind.RIBBON;
        }

        if (frame instanceof NiagaraGpuMeshFrame) {
            return Kind.MESH;
        }

        return Kind.OTHER;
    }

    static GercNiagaraDrawProfile profile(GercNiagaraDrawPlan.Entry owner, Object frame) {
        var material = GercNiagaraGroupRouter.material(frame);
        return material == null ? owner.profile()
                : owner.profile().forRenderer(owner.source(), material.fragmentShader());
    }

    public static Result create(
            List<?> batches,
            GercNiagaraDrawPlan.Snapshot plan,
            int maximumProcessingRuns
    ) {
        Objects.requireNonNull(batches);
        Objects.requireNonNull(plan);

        if (maximumProcessingRuns < 0) {
            throw new IllegalArgumentException(
                    "Negative Niagara draw run budget"
            );
        }

        int count = batches.size();

        if (count == 0) {
            return EMPTY;
        }

        if (plan.empty()
                && !GercNiagaraTailProfiles.hasTails()) {
            return new Result(
                    List.of(
                            new Run(
                                    0,
                                    count,
                                    null
                            )
                    ),
                    count,
                    0,
                    0,
                    count,
                    0,
                    0,
                    0,
                    false
            );
        }

        List<Run> runs = new ArrayList<>();

        int first = 0;
        int owned = 0;
        int unknown = 0;
        int passThrough = 0;
        int sprites = 0;
        int ribbons = 0;
        int meshes = 0;
        int processing = 0;

        GercNiagaraDrawProfile previous = null;

        for (int i = 0; i < count; i++) {
            Object batch = batches.get(i);
            Object frame = frame(batch);

            GercNiagaraDrawProfile profile = null;

            switch (kind(frame)) {
                case SPRITE -> sprites++;
                case RIBBON -> ribbons++;
                case MESH -> meshes++;
                case OTHER -> passThrough++;
            }

            if (frame != null) {
                GercNiagaraDrawPlan.Entry entry =
                        GercNiagaraGpuOwners.resolve(
                                frame,
                                plan
                        );

                if (entry != null) {
                    owned++;
                    profile = profile(entry, frame);
                } else {
                    unknown++;
                }
            }

            if (i == 0) {
                previous = profile;
                continue;
            }

            if (Objects.equals(previous, profile)) {
                continue;
            }

            Run run = new Run(
                    first,
                    i,
                    previous
            );

            runs.add(run);

            if (run.requiresProcessing()) {
                processing++;
            }

            first = i;
            previous = profile;
        }

        Run last = new Run(
                first,
                count,
                previous
        );

        runs.add(last);

        if (last.requiresProcessing()) {
            processing++;
        }

        return new Result(
                runs,
                count,
                owned,
                unknown,
                passThrough,
                sprites,
                ribbons,
                meshes,
                processing > maximumProcessingRuns
        );
    }
}
