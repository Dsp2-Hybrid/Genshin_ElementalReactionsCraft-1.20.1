package com.dsp2.genshinerc.client.render.vfx.lumenfx.post;

import com.dsp2.genshinerc.client.render.vfx.lumenfx.GercNiagaraRuntime;
import net.minecraft.resources.ResourceLocation;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

public final class GercNiagaraDrawPlan {

    public record Entry(
            long instanceId,
            ResourceLocation source,
            GercNiagaraDrawProfile profile
    ) {
        public Entry {
            Objects.requireNonNull(source);
            Objects.requireNonNull(profile);
        }
    }

    public record Group(
            GercNiagaraDrawProfile profile,
            List<Entry> instances
    ) {
        public Group {
            Objects.requireNonNull(profile);
            instances = List.copyOf(instances);
        }

        public int size() {
            return instances.size();
        }
    }

    public record Snapshot(
            long sequence,
            Map<Long, Entry> instances,
            Map<ResourceLocation, GercNiagaraDrawProfile> sources,
            List<Group> groups
    ) {
        public Snapshot {
            instances = Collections.unmodifiableMap(
                    new LinkedHashMap<>(instances)
            );

            sources = Collections.unmodifiableMap(
                    new LinkedHashMap<>(sources)
            );

            groups = List.copyOf(groups);
        }

        public boolean empty() {
            return instances.isEmpty();
        }

        public boolean mixed() {
            return groups.size() > 1;
        }

        public int instanceCount() {
            return instances.size();
        }

        public int sourceCount() {
            return sources.size();
        }

        public int profileCount() {
            return groups.size();
        }

        public Entry instance(long id) {
            return instances.get(id);
        }

        public GercNiagaraDrawProfile source(
                ResourceLocation id
        ) {
            return sources.get(id);
        }

        public GercNiagaraDrawProfile singleProfile() {
            return groups.size() == 1
                    ? groups.get(0).profile()
                    : null;
        }

        public GercEffectPostProfiles.Profile commonBloom() {
            GercEffectPostProfiles.Profile selected = null;

            for (Group group : groups) {
                GercEffectPostProfiles.Profile next =
                        group.profile().bloom();

                if (selected == null) {
                    selected = next;
                } else if (!selected.equals(next)) {
                    return null;
                }
            }

            return selected;
        }

        public boolean requiresProcessing() {
            for (Group group : groups) {
                if (group.profile().requiresProcessing()) {
                    return true;
                }
            }

            return false;
        }

        public int bloomGroups() {
            int count = 0;

            for (Group group : groups) {
                if (group.profile().bloomEnabled()) {
                    count++;
                }
            }

            return count;
        }

        public int styleGroups() {
            int count = 0;

            for (Group group : groups) {
                if (group.profile().styleEnabled()) {
                    count++;
                }
            }

            return count;
        }
    }

    private static final Snapshot EMPTY =
            new Snapshot(
                    0L,
                    Map.of(),
                    Map.of(),
                    List.of()
            );

    private static volatile Snapshot current = EMPTY;

    private static long sequence;

    private GercNiagaraDrawPlan() {
    }

    public static Snapshot current() {
        return current;
    }

    public static Snapshot refresh() {
        if (GercNiagaraRuntime.count() == 0) {
            clear();
            return EMPTY;
        }

        boolean bloomEnabled = GercNiagaraBloom.enabled();

        GercEffectPostProfiles.Profile manual =
                bloomEnabled
                        ? GercEffectPostProfiles.manualDrawProfile()
                        : null;

        Map<Long, Entry> instances = new LinkedHashMap<>();

        Map<ResourceLocation, GercNiagaraDrawProfile> sources =
                new LinkedHashMap<>();

        Map<GercNiagaraDrawProfile, List<Entry>> grouped =
                new LinkedHashMap<>();

        java.util.Set<ResourceLocation> ambiguousSources =
                new java.util.HashSet<>();
        for (var instance : GercNiagaraRuntime.instances()) {
            if (!instance.alive()) {
                continue;
            }

            ResourceLocation source =
                    instance.definition().source();

            if (source == null) {
                continue;
            }

            GercNiagaraDrawProfile profile =
                    GercNiagaraDrawProfile.resolve(
                            instance.definition().id(),
                            source,
                            bloomEnabled,
                            manual
                    );

            if (!ambiguousSources.contains(source)) {
                GercNiagaraDrawProfile known =
                        sources.putIfAbsent(source, profile);

                if (known != null && !known.equals(profile)) {
                    sources.remove(source);
                    ambiguousSources.add(source);
                }
            }
            Entry entry = new Entry(
                    instance.id(),
                    source,
                    profile
            );

            instances.put(entry.instanceId(), entry);

            grouped.computeIfAbsent(
                    profile,
                    ignored -> new ArrayList<>()
            ).add(entry);
        }

        if (instances.isEmpty()) {
            clear();
            return EMPTY;
        }

        Snapshot previous = current;

        if (previous.instances().equals(instances)) {
            return previous;
        }

        List<Group> groups = new ArrayList<>(grouped.size());

        for (var entry : grouped.entrySet()) {
            groups.add(
                    new Group(
                            entry.getKey(),
                            entry.getValue()
                    )
            );
        }

        Snapshot next = new Snapshot(
                ++sequence,
                instances,
                sources,
                groups
        );

        current = next;

        return next;
    }

    public static void clear() {
        current = EMPTY;
    }

    public static Entry instance(long id) {
        return current.instance(id);
    }

    public static GercNiagaraDrawProfile profile(
            ResourceLocation source
    ) {
        return current.source(source);
    }

    public static String status() {
        Snapshot plan = current;

        return "sequence=" + plan.sequence()
                + " instances=" + plan.instanceCount()
                + " sources=" + plan.sourceCount()
                + " profiles=" + plan.profileCount()
                + " bloomGroups=" + plan.bloomGroups()
                + " styleGroups=" + plan.styleGroups()
                + " mixed=" + plan.mixed();
    }
}
