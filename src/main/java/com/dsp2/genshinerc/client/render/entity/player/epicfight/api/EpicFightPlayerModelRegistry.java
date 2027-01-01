package com.dsp2.genshinerc.client.render.entity.player.epicfight.api;

import com.dsp2.genshinerc.client.render.vfx.config.VFXConfig;
import com.mojang.logging.LogUtils;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;
import yesman.epicfight.api.client.model.Meshes;
import yesman.epicfight.api.client.model.SkinnedMesh;
import yesman.epicfight.api.model.Armature;
import yesman.epicfight.api.utils.math.OpenMatrix4f;

import javax.annotation.Nullable;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/** Client-thread registry of meshes bound to existing EF armatures. Never replaces the player's armature. */
public final class EpicFightPlayerModelRegistry {
    private static final Map<ResourceLocation, List<String>> SKELETONS = new HashMap<>();
    private static final Map<ResourceLocation, Model> MODELS = new HashMap<>();
    private static ResourceLocation selected;

    private EpicFightPlayerModelRegistry() {}

    private static final class Model {
        final List<String> joints;
        final Meshes.MeshAccessor<SkinnedMesh> mesh;
        final ResourceLocation texture;
        PlayerPoseRetargeter rig;

        Model(ResourceLocation meshId, List<String> joints) {
            this.joints = joints;
            texture = ResourceLocation.fromNamespaceAndPath(meshId.getNamespace(), "textures/" + meshId.getPath() + ".png");
            mesh = Meshes.MeshAccessor.create(meshId.getNamespace(), meshId.getPath(), loader -> {
                rig = loader.getRootJson().has("armature") ? new PlayerPoseRetargeter(loader, joints) : null;
                if (rig == null && (loader.getRootJson().has("gerc_secondary") || loader.getRootJson().has("gerc_layers") || loader.getRootJson().has("gerc_translation_only"))) {
                    throw new IllegalArgumentException("Secondary motion requires a target armature: " + meshId);
                }
                return checkedMesh(loader.loadSkinnedMesh(SkinnedMesh::new),
                        rig == null ? joints.size() : rig.jointCount(), texture);
            });
        }
    }

    public record Body(SkinnedMesh mesh, ResourceLocation texture, Armature armature) {
        // Armor uses the source bind pose. Only replace the two weapon sockets, in source ID space.
        public OpenMatrix4f[] layerPoses(Armature source, OpenMatrix4f[] original) {
            if (source == armature) return original;
            OpenMatrix4f[] layers = original.clone();
            for (String name : List.of("Tool_R", "Tool_L")) {
                if (source.hasJoint(name) && armature.hasJoint(name)) {
                    int target = armature.searchJointByName(name).getId();
                    layers[source.searchJointByName(name).getId()] = new OpenMatrix4f(armature.getPoseMatrices()[target]);
                }
            }
            return layers;
        }
    }

    /** Names must be in EF joint ID order, not hierarchy traversal order. */
    public static void registerSkeleton(ResourceLocation id, List<String> joints) {
        Objects.requireNonNull(id);
        var names = List.copyOf(joints);
        if (names.isEmpty() || names.stream().anyMatch(String::isBlank) || Set.copyOf(names).size() != names.size()) {
            throw new IllegalArgumentException("Invalid joint names for " + id);
        }
        if (SKELETONS.putIfAbsent(id, names) != null) throw new IllegalArgumentException("Duplicate skeleton: " + id);
    }

    /** ns:name resolves to ns:animmodels/entity/name.json and ns:textures/entity/name.png. */
    public static void registerModel(ResourceLocation id, ResourceLocation skeleton) {
        var joints = SKELETONS.get(skeleton);
        if (joints == null) throw new IllegalArgumentException("Unregistered skeleton: " + skeleton);
        String path = "entity/" + id.getPath();
        var meshId = ResourceLocation.fromNamespaceAndPath(id.getNamespace(), path);
        if (MODELS.containsKey(id) || Meshes.get(meshId) != null) {
            throw new IllegalArgumentException("Duplicate model or EF mesh: " + meshId);
        }
        MODELS.put(id, new Model(meshId, joints));
    }

    // Run once per EF load, not on every draw. A rejected mesh never enters EF's cache.
    private static SkinnedMesh checkedMesh(SkinnedMesh mesh, int jointCount, ResourceLocation texture) {
        try {
            if (Minecraft.getInstance().getResourceManager().getResource(texture).isEmpty()) {
                throw new IllegalStateException("Missing texture: " + texture);
            }
            int[][] joints = mesh.affectingJointIndices();
            int[][] weights = mesh.affectingWeightIndices();
            if (joints.length == 0 || joints.length * 3 != mesh.positions().length) {
                throw new IllegalArgumentException("Invalid vertex count for " + texture);
            }
            for (int i = 0; i < joints.length; i++) {
                float sum = 0;
                for (int k = 0; k < joints[i].length; k++) {
                    int joint = joints[i][k];
                    float weight = mesh.weights()[weights[i][k]];
                    if (joint < 0 || joint >= jointCount || !Float.isFinite(weight) || weight < 0) {
                        throw new IllegalArgumentException("Invalid influence at vertex " + i);
                    }
                    sum += weight;
                }
                if (Math.abs(sum - 1) > 0.001f) throw new IllegalArgumentException("Invalid weight sum at vertex " + i);
            }
            return mesh;
        } catch (RuntimeException ex) {
            mesh.destroy();
            throw ex;
        }
    }

    public static Set<ResourceLocation> modelIds() {
        return Collections.unmodifiableSet(MODELS.keySet());
    }

    @Nullable
    public static ResourceLocation selected() {
        return selected;
    }

    public static boolean select(@Nullable ResourceLocation id) {
        if (id != null && !MODELS.containsKey(id)) return false;
        selected = id;
        return true;
    }

    @Nullable
    public static Body resolve(LivingEntity entity, Armature armature) {
        return resolve(entity, armature, armature.getPoseMatrices(), Minecraft.getInstance().getFrameTime());
    }

    public static boolean active(LivingEntity entity) {
        return selected != null && entity == Minecraft.getInstance().player && !entity.isSpectator();
    }

    public static boolean hideArmor(LivingEntity entity) {
        return active(entity) && !VFXConfig.get().meshArmorEnabled;
    }

    /** Null keeps both the original mesh and its render material. */
    @Nullable
    public static Body resolve(LivingEntity entity, Armature armature, OpenMatrix4f[] poses, float partial) {
        if (!active(entity)) return null;
        Model model = MODELS.get(selected);
        try {
            for (int i = 0; i < model.joints.size(); i++) {
                var joint = armature.searchJointById(i);
                if (joint == null || !model.joints.get(i).equals(joint.getName())) {
                    throw new IllegalStateException("Expected joint " + i + ": " + model.joints.get(i));
                }
            }
            // EF destroys mesh buffers on reload; only the accessor survives.
            SkinnedMesh mesh = model.mesh.get();
            mesh.initialize();
            Armature target = model.rig == null ? armature
                    : model.rig.apply(armature, poses, entity, partial);
            return new Body(mesh, model.texture, target);
        } catch (RuntimeException ex) {
            LogUtils.getLogger().error("Cannot use EF player model {}; restoring original body", selected, ex);
            selected = null;
            entity.sendSystemMessage(Component.literal("模型或骨架不兼容，已恢复 EF 原模型，请检查客户端日志。"));
            return null;
        }
    }
}
