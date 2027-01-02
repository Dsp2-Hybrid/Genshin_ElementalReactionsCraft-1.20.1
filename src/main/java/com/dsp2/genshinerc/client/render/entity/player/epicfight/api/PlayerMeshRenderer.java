package com.dsp2.genshinerc.client.render.entity.player.epicfight.api;

import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.renderer.GameRenderer;
import yesman.epicfight.api.client.model.Mesh.DrawingFunction;
import com.dsp2.genshinerc.patch.core.gui.render.GuiRenderContext;
import yesman.epicfight.api.client.model.SkinnedMesh;
import com.dsp2.genshinerc.GenshinERC;
import com.dsp2.genshinerc.client.render.entity.elereaction.overlay.FrozenMeshCapture;
import com.dsp2.genshinerc.client.render.entity.elereaction.overlay.FrozenEpicMesh;
import com.dsp2.genshinerc.client.render.entity.player.epicfight.api.EpicFightPlayerModelRegistry.Body;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.Vec3;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderArmEvent;
import net.minecraftforge.client.event.RenderPlayerEvent;
import net.minecraft.resources.ResourceLocation;
import yesman.epicfight.api.animation.Joint;
import yesman.epicfight.model.armature.HumanoidArmature;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import yesman.epicfight.api.animation.Pose;
import yesman.epicfight.api.model.Armature;
import yesman.epicfight.api.utils.math.MathUtils;
import yesman.epicfight.api.utils.math.OpenMatrix4f;
import yesman.epicfight.api.utils.math.Vec3f;
import yesman.epicfight.client.ClientEngine;
import yesman.epicfight.client.world.capabilites.entitypatch.player.LocalPlayerPatch;
import yesman.epicfight.gameasset.Armatures;

@Mod.EventBusSubscriber(modid = GenshinERC.MODID, value = Dist.CLIENT)
public final class PlayerMeshRenderer {
    private PlayerMeshRenderer() {}

    private static VanillaPose vanillaPose;
    private static final OpenMatrix4f rightGrip = new OpenMatrix4f(), leftGrip = new OpenMatrix4f();
    private static PlayerModel<?> gripModel;
    private static PoseStack gripStack;
    private static ResourceLocation gripSelection;
    private static int gripOwner;
    private static float gripPartial;

    // Scope the two socket copies to one player render, not an entire tick or screen frame.
    @SubscribeEvent
    public static void renderBoundary(RenderPlayerEvent event) {
        gripModel = null;
        gripStack = null;
    }

    private static final class VanillaPose {
        final HumanoidArmature source;
        final java.util.WeakHashMap<LivingEntity, Armature> legacyRigs = new java.util.WeakHashMap<>();
        final OpenMatrix4f[] rest, poses;
        final OpenMatrix4f torso = new OpenMatrix4f(), inverseRotation = new OpenMatrix4f();
        final OpenMatrix4f transform = new OpenMatrix4f(), rotation = new OpenMatrix4f();
        final Joint[] head, rightArm, leftArm, rightLeg, leftLeg, trunk;

        VanillaPose(HumanoidArmature source) {
            this.source = source;
            rest = source.getPoseAsTransformMatrix(new Pose(), false);
            poses = OpenMatrix4f.allocateMatrixArray(rest.length);
            head = new Joint[]{source.head};
            rightArm = new Joint[]{source.armR, source.handR, source.elbowR, source.toolR};
            leftArm = new Joint[]{source.armL, source.handL, source.elbowL, source.toolL};
            rightLeg = new Joint[]{source.thighR, source.legR, source.kneeR};
            leftLeg = new Joint[]{source.thighL, source.legL, source.kneeL};
            trunk = new Joint[]{source.torso, source.chest, source.shoulderR, source.shoulderL};
        }

        private OpenMatrix4f rotation(ModelPart part) {
            return rotation.setIdentity().rotate(part.zRot, Vec3f.Z_AXIS).rotate(-part.yRot, Vec3f.Y_AXIS)
                    .rotate(-part.xRot, Vec3f.X_AXIS);
        }

        private void chain(ModelPart part, boolean upper, Joint[] chain) {
            var pivot = rest[chain[0].getId()];
            transform.setIdentity().translate(pivot.m30, pivot.m31, pivot.m32);
            if (upper) transform.mulFront(torso).mulBack(inverseRotation);
            transform.mulBack(rotation(part)).translate(-pivot.m30, -pivot.m31, -pivot.m32);
            for (var joint : chain) poses[joint.getId()].mulFront(transform);
        }

        OpenMatrix4f[] sample(PlayerModel<?> model) {
            if (model == null) return rest;
            for (int i = 0; i < poses.length; i++) poses[i].load(rest[i]);
            var hip = rest[source.torso.getId()];
            torso.setIdentity().translate(hip.m30, hip.m31, hip.m32).mulBack(rotation(model.body))
                    .translate(-hip.m30, -hip.m31, -hip.m32);
            OpenMatrix4f.removeTranslation(torso, inverseRotation).invert();
            chain(model.head, true, head);
            chain(model.rightArm, true, rightArm);
            chain(model.leftArm, true, leftArm);
            chain(model.rightLeg, false, rightLeg);
            chain(model.leftLeg, false, leftLeg);
            for (var joint : trunk) poses[joint.getId()].mulFront(torso);
            if (model.crouching) {
                transform.setIdentity().translate(0, (12 - model.rightLeg.y) / 16, model.rightLeg.z / 16);
                for (var matrix : poses) matrix.mulFront(transform);
            }
            return poses;
        }
    }

    private static Body vanilla(LivingEntity entity, PlayerModel<?> model, float partial) {
        if (!EpicFightPlayerModelRegistry.active(entity)) return null;
        var source = Armatures.BIPED.get();
        if (vanillaPose == null || vanillaPose.source != source) vanillaPose = new VanillaPose(source);
        var poses = vanillaPose.sample(model);
        var body = model == null ? EpicFightPlayerModelRegistry.resolveArms(entity, source, poses, partial)
                : EpicFightPlayerModelRegistry.resolve(entity, source, poses, partial);
        if (body != null && body.armature() == source) {
            var copy = vanillaPose.legacyRigs.computeIfAbsent(entity, key -> source.deepCopy());
            for (int i = 0; i < poses.length; i++) copy.getPoseMatrices()[i].load(poses[i]);
            return new Body(body.mesh(), body.texture(), copy);
        }
        return body;
    }

    private static void modelSpace(PoseStack pose) {
        pose.translate(0, 1.501, 0);
        pose.scale(-16f / 15, -16f / 15, 16f / 15);
    }

    public static void drawGui(SkinnedMesh mesh, ResourceLocation texture, Armature visual, PoseStack pose) {
        RenderSystem.enableDepthTest();
        RenderSystem.setShader(GameRenderer::getPositionTexColorNormalShader);
        RenderSystem.setShaderTexture(0, texture);
        BufferBuilder builder = Tesselator.getInstance().getBuilder();
        builder.begin(VertexFormat.Mode.TRIANGLES, DefaultVertexFormat.POSITION_TEX_COLOR_NORMAL);
        mesh.drawPosed(pose, builder, DrawingFunction.POSITION_TEX_COLOR_NORMAL,
                -1, 0.9411f, 0.9411f, 0.9411f, 1f, OverlayTexture.NO_OVERLAY,
                visual, visual.getPoseMatrices());
        BufferUploader.drawWithShader(builder.end());
    }

    public static boolean drawBody(LivingEntity entity, PlayerModel<?> model, float partial, PoseStack pose,
                                   MultiBufferSource buffers, int light, int overlay, float alpha) {
        var body = vanilla(entity, model, partial);
        if (body == null) return false;
        gripModel = null;
        if (!FrozenMeshCapture.isActive(entity) && body.mesh().hasPart("leftArm") && body.mesh().hasPart("rightArm")) {
            rightGrip.load(socket(body, HumanoidArm.RIGHT));
            leftGrip.load(socket(body, HumanoidArm.LEFT));
            gripModel = model;
            gripStack = pose;
            gripOwner = entity.getId();
            gripSelection = EpicFightPlayerModelRegistry.selected(entity);
            gripPartial = partial;
        }
        pose.pushPose();
        try {
            modelSpace(pose);
            var type = body.material(entity.isInvisibleTo(Minecraft.getInstance().player), alpha);
            if (GuiRenderContext.isInGui() && alpha >= 1f && !type.isOutline()) {
                drawGui(body.mesh(), body.texture(), body.armature(), pose);
                return true;
            }
            FrozenEpicMesh.draw(body.mesh(), entity, pose, buffers, type, light, 1, 1, 1, alpha, overlay,
                    body.armature(), body.armature().getPoseMatrices());
        } finally {
            pose.popPose();
        }
        return true;
    }

    private static OpenMatrix4f socket(Body body, HumanoidArm arm) {
        var rig = body.armature();
        return rig.getPoseMatrices()[rig.searchJointByName(arm == HumanoidArm.RIGHT ? "Tool_R" : "Tool_L").getId()];
    }

    public static boolean translateToHand(LivingEntity entity, PlayerModel<?> model, HumanoidArm arm, PoseStack pose) {
        if (!EpicFightPlayerModelRegistry.active(entity)) return false;
        float partial = Minecraft.getInstance().getFrameTime();
        OpenMatrix4f grip;
        if (model == gripModel && pose == gripStack && partial == gripPartial && !FrozenMeshCapture.isActive(entity)
                && gripOwner == entity.getId() && gripSelection == EpicFightPlayerModelRegistry.selected(entity)) {
            grip = arm == HumanoidArm.RIGHT ? rightGrip : leftGrip;
        } else {
            var body = vanilla(entity, model, partial);
            if (body == null || !body.mesh().hasPart("leftArm") || !body.mesh().hasPart("rightArm")) return false;
            grip = socket(body, arm);
        }
        modelSpace(pose);
        MathUtils.mulStack(pose, grip);
        pose.scale(-1, -1, 1);
        // Undo ItemInHandLayer's fixed wrist offset; Tool is already at the grip.
        pose.translate(arm == HumanoidArm.RIGHT ? .0625 : -.0625, -.625, .125);
        return true;
    }

    private static final String[][] ARM_CHAINS = {
            {"Arm_R", "Hand_R", "Elbow_R", "Tool_R"}, {"Arm_L", "Hand_L", "Elbow_L", "Tool_L"}
    };
    private static final OpenMatrix4f armLift = new OpenMatrix4f();

    private static float length(OpenMatrix4f joint) {
        return Mth.sqrt(joint.m30 * joint.m30 + joint.m31 * joint.m31 + joint.m32 * joint.m32);
    }

    // Use bind length, not the changing shoulder-to-hand distance of a bent elbow.
    private static float viewDepth(Armature rig, String[] chain) {
        float reach = length(rig.searchJointByName(chain[1]).getLocalTransform())
                + length(rig.searchJointByName(chain[3]).getLocalTransform());
        return Mth.clamp(.60f + .60f * reach, .84f, 1.10f);
    }

    private static float viewSpread(float distance) {
        float focal = Math.abs(RenderSystem.getProjectionMatrix().m00());
        return Mth.clamp(.55f * distance / Math.max(.5f, focal), .35f, .85f);
    }

    private static float viewDrop(float distance) {
        float focal = Math.abs(RenderSystem.getProjectionMatrix().m11());
        return Mth.clamp(.61f * distance / Math.max(1f, focal), .29f, .53f);
    }

    private static Armature viewSource;
    private static OpenMatrix4f[] viewRest;

    // The walking arm swings through the camera plane. Frame the bind chain, not its instantaneous pitch.
    public static void liftRestingArms(Body body, PoseStack pose, LivingEntity player, float partial) {
        var rig = body.armature();
        if (viewSource != rig) {
            viewRest = rig.getPoseAsTransformMatrix(new Pose(), false);
            viewSource = rig;
        }
        var camera = pose.last().pose();
        var out = rig.getPoseMatrices();
        float stride = Mth.clamp(player.walkAnimation.speed(partial), 0f, 1f);
        float phase = player.walkAnimation.position(partial) * .6662f;
        float breath = .006f * Mth.sin((player.tickCount + partial) * .095f);
        float shiftY = 0, shiftZ = 0;
        for (int side = 0; side < ARM_CHAINS.length; side++) {
            String[] chain = ARM_CHAINS[side];
            int armId = rig.searchJointByName(chain[0]).getId();
            int forearmId = rig.searchJointByName(chain[1]).getId();
            int elbowId = rig.searchJointByName(chain[2]).getId();
            int gripId = rig.searchJointByName(chain[3]).getId();
            var grip = viewRest[gripId];
            var elbow = viewRest[forearmId];
            var shoulder = viewRest[armId];
            float sign = side == 0 ? 1 : -1;
            float distance = viewDepth(rig, chain);
            boolean loaded = !(side == 0 ? player.getMainHandItem() : player.getOffhandItem()).isEmpty();
            float amplitude = stride * (loaded ? .68f : 1f);
            float swing = sign * amplitude * Mth.sin(phase);
            float follow = sign * amplitude * Mth.sin(phase - .55f);
            float x = sign * (.94f * viewSpread(distance) - .042f * swing);
            float y = -camera.m31() - .92f * viewDrop(distance) + breath + .063f * follow
                    + .014f * stride * Mth.cos(2 * phase);
            float z = -camera.m32() - distance - .095f * swing;
            float pitch = (float)Math.atan2(grip.m32 - elbow.m32, Math.hypot(elbow.m31 - grip.m31, grip.m30 - elbow.m30));
            float spread = (float)Math.atan2(grip.m30 - elbow.m30, elbow.m31 - grip.m31);
            // Neutralize the bind splay before aiming the forearm inward; keep the item on the same pivot.
            var lift = armLift.setIdentity().translate(x, y, z)
                    .rotateDeg(sign * (loaded ? 13 : 19) + 5 * follow, Vec3f.Y_AXIS)
                    .rotate(pitch + 2.02f + .15f * follow, Vec3f.X_AXIS)
                    .rotate(-spread, Vec3f.Z_AXIS).translate(-grip.m30, -grip.m31, -grip.m32);
            OpenMatrix4f.mul(lift, grip, out[gripId]);
            OpenMatrix4f.mul(lift, elbow, out[forearmId]);
            OpenMatrix4f.mul(lift, viewRest[elbowId], out[elbowId]);
            assert Math.abs(out[gripId].m30 - x) + Math.abs(out[gripId].m31 - y) + Math.abs(out[gripId].m32 - z) < 1e-4f;

            // Bend the upper sleeve around the shared elbow, with a smaller, leading swing.
            var pivot = out[forearmId];
            lift.setIdentity().translate(pivot.m30, pivot.m31, pivot.m32)
                    .rotateDeg(sign * 24, Vec3f.Y_AXIS).rotate(1.70f + .21f * swing, Vec3f.X_AXIS)
                    .rotate(-spread, Vec3f.Z_AXIS).translate(-elbow.m30, -elbow.m31, -elbow.m32);
            OpenMatrix4f.mul(lift, shoulder, out[armId]);
            shiftY += (out[armId].m31 - shoulder.m31) * .5f;
            shiftZ += (out[armId].m32 - shoulder.m32) * .5f;
        }
        // Chest-weighted sleeve caps must end below the frustum, not bridge the bottom of the view.
        int chest = rig.searchJointByName("Chest").getId();
        out[chest].load(viewRest[chest]);
        out[chest].m31 += shiftY - .22f;
        out[chest].m32 += shiftZ;
    }

    public static boolean drawArms(Body body, boolean left, boolean right, PoseStack pose, MultiBufferSource buffers, int light) {
        if (body == null || !body.mesh().hasPart("leftArm") || !body.mesh().hasPart("rightArm")) return false;
        try {
            for (var entry : body.mesh().getPartEntry()) {
                entry.getValue().setHidden(switch (entry.getKey()) {
                    case "leftArm" -> !left;
                    case "rightArm" -> !right;
                    default -> true;
                });
            }
            body.mesh().draw(pose, buffers, RenderType.entityCutoutNoCull(body.texture()), light, 1, 1, 1, 1,
                    OverlayTexture.NO_OVERLAY, body.armature(), body.armature().getPoseMatrices());
        } finally {
            body.mesh().initialize();
        }
        return true;
    }

    @SubscribeEvent
    public static void renderArm(RenderArmEvent event) {
        if (drawHand(event.getPlayer(), event.getArm(), event.getPoseStack(), event.getMultiBufferSource(),
                event.getPackedLight(), Minecraft.getInstance().getFrameTime(), ItemStack.EMPTY)) event.setCanceled(true);
    }

    private static SkinnedMesh palmMesh;
    private static final Vec3[] palmOffsets = new Vec3[2];

    // Estimate the palm once in Tool bind space, not from the camera-dependent screen silhouette.
    private static Vec3 palmOffset(Body body, boolean right) {
        var mesh = body.mesh();
        if (mesh != palmMesh) {
            palmMesh = mesh;
            palmOffsets[0] = palmOffsets[1] = null;
        }
        int side = right ? 0 : 1;
        if (palmOffsets[side] != null) return palmOffsets[side];
        var rig = body.armature();
        var hand = rig.searchJointByName(ARM_CHAINS[side][1]);
        var tool = rig.searchJointByName(ARM_CHAINS[side][3]);
        var elbow = new OpenMatrix4f(hand.getToOrigin()).invert();
        Vec3 origin = OpenMatrix4f.transform(tool.getToOrigin(), new Vec3(elbow.m30, elbow.m31, elbow.m32));
        double reach = origin.length();
        if (reach < 1e-5) return palmOffsets[side] = Vec3.ZERO;
        Vec3 axis = origin.scale(-1 / reach);
        var points = new java.util.ArrayList<Vec3>();
        var seen = new java.util.BitSet();
        var positions = mesh.positions();
        for (var corner : mesh.getPart(right ? "rightArm" : "leftArm").getVertices()) {
            int i = corner.position;
            if (seen.get(i)) continue;
            seen.set(i);
            int[] joints = mesh.affectingJointIndices()[i];
            float influence = 0;
            for (int k = 0; k < joints.length; k++) {
                if (joints[k] == hand.getId() || joints[k] == tool.getId()) {
                    influence += mesh.weights()[mesh.affectingWeightIndices()[i][k]];
                }
            }
            if (influence < .5f) continue;
            int j = i * 3;
            var local = OpenMatrix4f.transform(tool.getToOrigin(),
                    new Vec3(positions[j], positions[j + 1], positions[j + 2]));
            double along = local.dot(axis);
            if (along > -.45 * reach && along < .65 * reach
                    && local.lengthSqr() - along * along < .16 * reach * reach) points.add(local);
        }
        if (points.size() < 4) return palmOffsets[side] = Vec3.ZERO;
        // Work back from the fingertip envelope so a dense cuff cannot pull the grip up the arm.
        points.sort(java.util.Comparator.comparingDouble(axis::dot));
        double tip = points.get((points.size() - 1) * 98 / 100).dot(axis);
        double center = tip - .20 * reach;
        Vec3 sum = Vec3.ZERO;
        double total = 0;
        for (var point : points) {
            double weight = 1 - Math.abs(point.dot(axis) - center) / (.20 * reach);
            if (weight <= 0) continue;
            sum = sum.add(point.scale(weight));
            total += weight;
        }
        return palmOffsets[side] = total > 0 ? sum.scale(1 / total) : Vec3.ZERO;
    }

    private static final BakedModel[] heldModels = new BakedModel[2];
    private static final Vec3[] handles = new Vec3[2];
    private static final Vec3 DEFAULT_HANDLE = new Vec3(0, -.13, 0);

    private static Vec3 handle(LivingEntity entity, ItemStack stack, boolean right) {
        int side = right ? 0 : 1;
        var model = Minecraft.getInstance().getItemRenderer().getModel(stack, entity.level(), entity,
                entity.getId() + side);
        if (heldModels[side] != model) {
            handles[side] = findHandle(model, right);
            heldModels[side] = model;
        }
        return handles[side];
    }

    // shortcut: infer a grip only for extruded sprites with a distinct guard; custom 3D models keep EF's socket.
    private static Vec3 findHandle(BakedModel model, boolean right) {
        if (model.isCustomRenderer() || model.isGui3d()) return DEFAULT_HANDLE;
        var context = right ? ItemDisplayContext.THIRD_PERSON_RIGHT_HAND : ItemDisplayContext.THIRD_PERSON_LEFT_HAND;
        var display = new PoseStack();
        model.getTransforms().getTransform(context).apply(!right, display);
        display.translate(-.5, -.5, -.5);
        var matrix = display.last().pose();
        // Generated front/back quads cover transparent texels. Only side walls trace the silhouette.
        var edge = new java.util.ArrayList<Vec3>();
        for (var quad : model.getQuads(null, null, RandomSource.create(42))) {
            if (quad.getDirection().getAxis() == Direction.Axis.Z) continue;
            int[] data = quad.getVertices();
            int stride = data.length / 4;
            if (stride < 3) return DEFAULT_HANDLE;
            for (int i = 0; i < 4; i++) {
                int j = i * stride;
                var v = matrix.transformPosition(Float.intBitsToFloat(data[j]), Float.intBitsToFloat(data[j + 1]),
                        Float.intBitsToFloat(data[j + 2]), new org.joml.Vector3f());
                edge.add(new Vec3(v.x, v.y, v.z));
            }
        }
        if (edge.size() < 16) return DEFAULT_HANDLE;
        edge.sort(java.util.Comparator.comparingDouble(Vec3::y));
        double bottom = edge.get(0).y, span = edge.get(edge.size() - 1).y - bottom;
        if (span < 1e-5) return DEFAULT_HANDLE;
        // Find the widest transverse pair in the lower half, then sample the shaft below it.
        double guard = 0, width = 0;
        for (int i = 0; i < edge.size(); i++) {
            Vec3 a = edge.get(i);
            if (a.y > bottom + span * .48) break;
            if (a.y < bottom + span * .17) continue;
            for (int j = i + 1; j < edge.size(); j++) {
                Vec3 b = edge.get(j);
                if (b.y - a.y > span * .10) break;
                double across = Math.hypot(b.x - a.x, b.z - a.z);
                if (across > width) {
                    width = across;
                    guard = (a.y + b.y) * .5;
                }
            }
        }
        if (width < span * .22) return DEFAULT_HANDLE;
        double mid = (bottom + guard) * .5;
        Vec3 sum = Vec3.ZERO;
        int n = 0;
        for (Vec3 v : edge) {
            if (Math.abs(v.y - mid) > (guard - bottom) * .24) continue;
            sum = sum.add(v);
            n++;
        }
        if (n < 4) return DEFAULT_HANDLE;
        Vec3 grip = sum.scale(1.0 / n);
        for (Vec3 v : edge) {
            if (Math.abs(v.y - mid) <= (guard - bottom) * .24
                    && Math.hypot(v.x - grip.x, v.z - grip.z) > width * .35) return DEFAULT_HANDLE;
        }
        assert grip.y > bottom && grip.y < guard;
        return grip;
    }

    public static void alignEpicGrip(Body body, LocalPlayerPatch patch, OpenMatrix4f[] layers, InteractionHand hand) {
        var player = patch.getOriginal();
        var stack = player.getItemInHand(hand);
        boolean right = hand == InteractionHand.MAIN_HAND;
        if (stack.isEmpty() || (!right && !patch.isOffhandItemValid())) return;
        var tool = patch.getParentJointOfHand(hand);
        String name = right ? "Tool_R" : "Tool_L";
        // EF can reparent weapons to the back or chest during an animation.
        if (!name.equals(tool.getName()) || !body.armature().hasJoint(name)) return;
        var anchor = handle(player, stack, right);
        var socket = layers[tool.getId()];
        var palm = OpenMatrix4f.transform(socket, palmOffset(body, right));
        Vec3 current;
        if (anchor == DEFAULT_HANDLE) {
            // Retain custom item corrections when there is no reliable handle silhouette.
            current = new Vec3(socket.m30, socket.m31, socket.m32);
        } else {
            var renderer = ClientEngine.getInstance().renderEngine.getItemRenderer(stack);
            current = OpenMatrix4f.transform(renderer.getCorrectionMatrix(patch, hand, layers), anchor);
        }
        var delta = palm.subtract(current);
        var aligned = new OpenMatrix4f(socket);
        aligned.m30 += (float) delta.x;
        aligned.m31 += (float) delta.y;
        aligned.m32 += (float) delta.z;
        layers[tool.getId()] = aligned;
        assert current.add(aligned.m30 - socket.m30, aligned.m31 - socket.m31, aligned.m32 - socket.m32)
                .distanceToSqr(palm) < 1e-8;
    }

    public static boolean drawHand(LivingEntity entity, HumanoidArm arm, PoseStack pose, MultiBufferSource buffers,
                                   int light, float partial, ItemStack stack) {
        boolean held = !stack.isEmpty();
        if (entity.isInvisible()) return false;
        var body = vanilla(entity, null, partial);
        if (body == null || !body.mesh().hasPart("leftArm") || !body.mesh().hasPart("rightArm")) return false;
        boolean right = arm == HumanoidArm.RIGHT;
        var grip = socket(body, arm);
        float sign = right ? 1 : -1;
        float distance = viewDepth(body.armature(), ARM_CHAINS[right ? 0 : 1]);
        if (held && !entity.isUsingItem()) {
            pose.last().pose().translateLocal(sign * (viewSpread(distance) - .48f), .36f - viewDrop(distance), .76f - distance);
        }
        if (held) {
            // Keep vanilla swing/equip, but attach the item to the same Tool frame used by EF.
            pose.mulPose(Axis.XP.rotationDegrees(115));
            pose.mulPose(Axis.ZP.rotationDegrees(right ? -30 : 30));
            pose.translate(-grip.m30, -grip.m31, -grip.m32);
            boolean drawn = drawArms(body, !right, right, pose, buffers, light);
            assert drawn;
            MathUtils.mulStack(pose, grip);
            var palm = palmOffset(body, right);
            pose.translate(palm.x, palm.y, palm.z);
            pose.mulPose(Axis.XN.rotationDegrees(90));
            var anchor = handle(entity, stack, right);
            pose.translate(-anchor.x, -anchor.y, -anchor.z);
            return drawn;
        }
        pose.pushPose();
        try {
            if (!entity.getMainHandItem().is(Items.FILLED_MAP) && !entity.getOffhandItem().is(Items.FILLED_MAP)) {
                float extra = distance - .76f;
                pose.last().pose().translateLocal(sign * (extra * .72f + .035f), -.06f, -extra);
            }
            pose.translate(right ? -.375 : .375, .75, 0);
            pose.scale(-1, -1, 1);
            pose.mulPose(Axis.ZP.rotationDegrees(right ? -25 : 25));
            pose.translate(-grip.m30, -grip.m31, -grip.m32);
            return drawArms(body, !right, right, pose, buffers, light);
        } finally {
            pose.popPose();
        }
    }
}
