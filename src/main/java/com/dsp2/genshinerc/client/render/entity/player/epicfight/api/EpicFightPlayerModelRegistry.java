package com.dsp2.genshinerc.client.render.entity.player.epicfight.api;

import com.dsp2.genshinerc.client.render.vfx.config.VFXConfig;
import com.dsp2.genshinerc.common.network.GenshinercNetwork;
import com.dsp2.genshinerc.common.network.sync.packet.PlayerModelPacket;
import com.dsp2.genshinerc.client.render.vfx.lumenfx.post.GercShaderpackDetection;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import yesman.epicfight.client.renderer.EpicFightRenderTypes;
import com.mojang.logging.LogUtils;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import org.joml.Vector3f;
import org.joml.Vector4f;
import yesman.epicfight.api.client.model.Mesh;
import yesman.epicfight.api.client.model.MeshPartDefinition;
import yesman.epicfight.api.client.model.VertexBuilder;
import yesman.epicfight.api.client.model.transformer.VanillaModelTransformer.VanillaMeshPartDefinition;
import yesman.epicfight.client.renderer.shader.compute.ComputeShaderSetup;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.RemotePlayer;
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
import java.util.UUID;
import java.util.WeakHashMap;

/** Client-thread registry of meshes bound to existing EF armatures. Never replaces the player's armature. */
public final class EpicFightPlayerModelRegistry {
    private static final Map<ResourceLocation, List<String>> SKELETONS = new HashMap<>();
    private static final Map<ResourceLocation, Model> MODELS = new HashMap<>();
    private static final Map<UUID, ResourceLocation> REMOTE = new HashMap<>();
    private static ResourceLocation selected;

    private EpicFightPlayerModelRegistry() {}

    // Per CPU draw: -2 means unseen, otherwise the last normal at this position.
    private static final class PlayerMesh extends SkinnedMesh {
        private final ResourceLocation texture;
        private final boolean sharedSpace;
        private final Vector4f position = new Vector4f();
        private final Vector3f normal = new Vector3f();
        private int[] normalKeys;
        private float[] skinnedNormals;
        private float[] skinned;

        PlayerMesh(ResourceLocation texture, Map<String, Number[]> arrays, Map<MeshPartDefinition, List<VertexBuilder>> parts,
                   SkinnedMesh parent, Mesh.RenderProperties properties) {
            super(arrays, parts, parent, properties);
            this.texture = texture;
            sharedSpace = parent == null && parts != null && parts.keySet().stream()
                    .allMatch(key -> key instanceof VanillaMeshPartDefinition part && part.root() == null);
        }

        @Override
        public void draw(PoseStack stack, MultiBufferSource buffers, RenderType type, Mesh.DrawingFunction draw,
                         int light, float r, float g, float b, float alpha, int overlay, Armature rig, OpenMatrix4f[] poses) {
            if (alpha >= 1f && !type.isOutline() && GercShaderpackDetection.shadowPass()) {
                // Let the pack consume skinned triangles in its own shadow program, not EF's compute pass.
                var cutout = RenderType.entityCutoutNoCull(texture);
                drawPosed(stack, buffers.getBuffer(EpicFightRenderTypes.getTriangulated(cutout)), draw,
                        light, r, g, b, alpha, overlay, rig, poses);
                return;
            }
            super.draw(stack, buffers, type, draw, light, r, g, b, alpha, overlay, rig, poses);
        }

        @Override
        public void drawPosed(PoseStack stack, VertexConsumer buffer, Mesh.DrawingFunction draw, int light,
                               float r, float g, float b, float alpha, int overlay, Armature rig, OpenMatrix4f[] poses) {
            if (!sharedSpace || canStartSoftBodySimulation()) {
                super.drawPosed(stack, buffer, draw, light, r, g, b, alpha, overlay, rig, poses);
                return;
            }
            if (normalKeys == null) {
                normalKeys = new int[positions.length / 3];
                skinned = new float[positions.length];
                skinnedNormals = new float[positions.length];
            }
            java.util.Arrays.fill(normalKeys, -2);
            // All parts share one bind space. Build the palette once, not once per visible part.
            var joints = ComputeShaderSetup.TOTAL_POSES;
            var directions = ComputeShaderSetup.TOTAL_NORMALS;
            for (int i = 0; i < poses.length; i++) {
                joints[i].load(poses[i]);
                if (rig != null) joints[i].mulBack(rig.searchJointById(i).getToOrigin());
                OpenMatrix4f.removeTranslation(joints[i], directions[i]);
            }
            var view = stack.last();
            for (var part : getAllParts()) {
                if (part.isHidden()) continue;
                assert part.getVanillaPartTransform() == null;
                for (var v : part.getVertices()) {
                    int index = v.position, offset = index * 3;
                    if (normalKeys[index] == -2) {
                        super.getVertexPosition(index, position, joints);
                        position.mul(view.pose());
                        skinned[offset] = position.x;
                        skinned[offset + 1] = position.y;
                        skinned[offset + 2] = position.z;
                    }
                    if (normalKeys[index] != v.normal) {
                        super.getVertexNormal(index, v.normal, normal, directions);
                        normal.mul(view.normal());
                        skinnedNormals[offset] = normal.x;
                        skinnedNormals[offset + 1] = normal.y;
                        skinnedNormals[offset + 2] = normal.z;
                        normalKeys[index] = v.normal;
                    }
                    draw.draw(buffer, skinned[offset], skinned[offset + 1], skinned[offset + 2],
                            skinnedNormals[offset], skinnedNormals[offset + 1], skinnedNormals[offset + 2],
                            light, r, g, b, alpha, uvs[v.uv * 2], uvs[v.uv * 2 + 1], overlay);
                }
            }
        }
    }

    private static final class Model {
        final List<String> joints;
        final Meshes.MeshAccessor<SkinnedMesh> mesh;
        final ResourceLocation texture;
        PlayerPoseRetargeter rig;
        final Set<Armature> validated = Collections.newSetFromMap(new WeakHashMap<>());

        Model(ResourceLocation meshId, List<String> joints) {
            this.joints = joints;
            texture = ResourceLocation.fromNamespaceAndPath(meshId.getNamespace(), "textures/" + meshId.getPath() + ".png");
            mesh = Meshes.MeshAccessor.create(meshId.getNamespace(), meshId.getPath(), loader -> {
                rig = loader.getRootJson().has("armature") ? new PlayerPoseRetargeter(loader, joints) : null;
                if (rig == null && (loader.getRootJson().has("gerc_secondary") || loader.getRootJson().has("gerc_layers") || loader.getRootJson().has("gerc_translation_only"))) {
                    throw new IllegalArgumentException("Secondary motion requires a target armature: " + meshId);
                }
                validated.clear();
                return checkedMesh(loader.<SkinnedMesh>loadSkinnedMesh((arrays, parts, parent, properties) ->
                                new PlayerMesh(texture, arrays, parts, parent, properties)),
                        rig == null ? joints.size() : rig.jointCount(), texture, rig);
            });
        }
    }

    public record Body(SkinnedMesh mesh, ResourceLocation texture, Armature armature) {
        public RenderType material(boolean outline, float alpha) {
            if (outline) return RenderType.outline(texture);
            return alpha < 1f ? RenderType.entityTranslucent(texture) : RenderType.entityCutoutNoCull(texture);
        }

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
    private static SkinnedMesh checkedMesh(SkinnedMesh mesh, int jointCount, ResourceLocation texture, PlayerPoseRetargeter rig) {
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
            if (rig != null) rig.indexArms(mesh);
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
        if (Objects.equals(selected, id)) return true;
        selected = id;
        if (Minecraft.getInstance().getConnection() != null) {
            GenshinercNetwork.CHANNEL.sendToServer(new PlayerModelPacket.Select(PlayerModelPacket.Model.of(id)));
        }
        return true;
    }

    public static void receive(UUID player, @Nullable ResourceLocation id) {
        if (id != null && MODELS.containsKey(id)) REMOTE.put(player, id);
        else REMOTE.remove(player);
    }

    public static void disconnect() {
        REMOTE.clear();
        selected = null;
    }

    @Nullable
    static ResourceLocation selected(LivingEntity entity) {
        if (entity == Minecraft.getInstance().player) return selected;
        return entity instanceof RemotePlayer ? REMOTE.get(entity.getUUID()) : null;
    }

    @Nullable
    public static Body resolve(LivingEntity entity, Armature armature) {
        return resolve(entity, armature, armature.getPoseMatrices(), Minecraft.getInstance().getFrameTime());
    }

    public static boolean active(LivingEntity entity) {
        return selected(entity) != null && !entity.isSpectator();
    }

    public static boolean hideArmor(LivingEntity entity) {
        return active(entity) && !VFXConfig.get().meshArmorEnabled;
    }

    /** Null keeps both the original mesh and its render material. */
    @Nullable
    public static Body resolve(LivingEntity entity, Armature armature, OpenMatrix4f[] poses, float partial) {
        return resolve(entity, armature, poses, partial, false);
    }

    @Nullable
    public static Body resolveArms(LivingEntity entity, Armature armature, OpenMatrix4f[] poses, float partial) {
        return entity == Minecraft.getInstance().player ? resolve(entity, armature, poses, partial, true) : null;
    }

    @Nullable
    private static Body resolve(LivingEntity entity, Armature armature, OpenMatrix4f[] poses, float partial, boolean armsOnly) {
        ResourceLocation id = selected(entity);
        if (id == null || entity.isSpectator()) return null;
        Model model = MODELS.get(id);
        try {
            // EF destroys mesh buffers on reload; only the accessor survives.
            SkinnedMesh mesh = model.mesh.get();
            if (!model.validated.contains(armature)) {
                for (int i = 0; i < model.joints.size(); i++) {
                    var joint = armature.searchJointById(i);
                    if (joint == null || !model.joints.get(i).equals(joint.getName())) {
                        throw new IllegalStateException("Expected joint " + i + ": " + model.joints.get(i));
                    }
                }
                model.validated.add(armature);
            }
            mesh.initialize();
            Armature target = model.rig == null ? armature
                    : model.rig.apply(armature, poses, entity, partial, armsOnly);
            return new Body(mesh, model.texture, target);
        } catch (RuntimeException ex) {
            LogUtils.getLogger().error("Cannot use EF model {} for {}; restoring original body", id, entity.getUUID(), ex);
            if (entity == Minecraft.getInstance().player) {
                select(null);
                entity.sendSystemMessage(Component.literal("模型或骨架不兼容，已恢复 EF 原模型，请检查客户端日志。"));
            } else REMOTE.remove(entity.getUUID());
            return null;
        }
    }
}
