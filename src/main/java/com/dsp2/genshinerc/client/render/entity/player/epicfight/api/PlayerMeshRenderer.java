package com.dsp2.genshinerc.client.render.entity.player.epicfight.api;

import com.dsp2.genshinerc.GenshinERC;
import com.dsp2.genshinerc.client.render.entity.elereaction.overlay.FrozenEpicMesh;
import com.dsp2.genshinerc.client.render.entity.player.epicfight.api.EpicFightPlayerModelRegistry.Body;
import com.mojang.blaze3d.vertex.PoseStack;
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
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import yesman.epicfight.api.animation.Pose;
import yesman.epicfight.api.model.Armature;
import yesman.epicfight.api.utils.math.MathUtils;
import yesman.epicfight.api.utils.math.OpenMatrix4f;
import yesman.epicfight.api.utils.math.Vec3f;
import yesman.epicfight.gameasset.Armatures;

@Mod.EventBusSubscriber(modid = GenshinERC.MODID, value = Dist.CLIENT)
public final class PlayerMeshRenderer {
    private PlayerMeshRenderer() {}

    private static OpenMatrix4f rotation(ModelPart part) {
        return new OpenMatrix4f().rotate(part.zRot, Vec3f.Z_AXIS).rotate(-part.yRot, Vec3f.Y_AXIS)
                .rotate(-part.xRot, Vec3f.X_AXIS);
    }

    // Vanilla parts have absolute angles. Rotate each chain once around its source pivot.
    private static void chain(Armature source, OpenMatrix4f[] poses, ModelPart part, OpenMatrix4f torso, String... names) {
        var pivot = poses[source.searchJointByName(names[0]).getId()];
        var transform = new OpenMatrix4f().translate(pivot.m30, pivot.m31, pivot.m32);
        if (torso != null) transform.mulFront(torso).mulBack(torso.removeTranslation().invert());
        transform.mulBack(rotation(part)).translate(-pivot.m30, -pivot.m31, -pivot.m32);
        for (String name : names) poses[source.searchJointByName(name).getId()].mulFront(transform);
    }

    private static Body vanilla(LivingEntity entity, PlayerModel<?> model, float partial) {
        if (!EpicFightPlayerModelRegistry.active(entity)) return null;
        var source = Armatures.BIPED.get();
        var poses = source.getPoseAsTransformMatrix(new Pose(), false);
        if (model != null) {
            var hip = poses[source.searchJointByName("Torso").getId()];
            var torso = new OpenMatrix4f().translate(hip.m30, hip.m31, hip.m32).mulBack(rotation(model.body))
                    .translate(-hip.m30, -hip.m31, -hip.m32);
            chain(source, poses, model.head, torso, "Head");
            chain(source, poses, model.rightArm, torso, "Arm_R", "Hand_R", "Elbow_R", "Tool_R");
            chain(source, poses, model.leftArm, torso, "Arm_L", "Hand_L", "Elbow_L", "Tool_L");
            chain(source, poses, model.rightLeg, null, "Thigh_R", "Leg_R", "Knee_R");
            chain(source, poses, model.leftLeg, null, "Thigh_L", "Leg_L", "Knee_L");
            for (String name : new String[]{"Torso", "Chest", "Shoulder_R", "Shoulder_L"}) {
                poses[source.searchJointByName(name).getId()].mulFront(torso);
            }
            if (model.crouching) {
                var offset = new OpenMatrix4f().translate(0, (12 - model.rightLeg.y) / 16, model.rightLeg.z / 16);
                for (var matrix : poses) matrix.mulFront(offset);
            }
        }
        var body = EpicFightPlayerModelRegistry.resolve(entity, source, poses, partial);
        if (body != null && body.armature() == source) {
            // Legacy meshes have no private rig. Never copy vanilla poses into the shared EF asset.
            var copy = source.deepCopy();
            System.arraycopy(poses, 0, copy.getPoseMatrices(), 0, poses.length);
            return new Body(body.mesh(), body.texture(), copy);
        }
        return body;
    }

    private static void modelSpace(PoseStack pose) {
        pose.translate(0, 1.501, 0);
        pose.scale(-16f / 15, -16f / 15, 16f / 15);
    }

    public static boolean drawBody(LivingEntity entity, PlayerModel<?> model, float partial, PoseStack pose,
                                   MultiBufferSource buffers, int light, int overlay, float alpha) {
        var body = vanilla(entity, model, partial);
        if (body == null) return false;
        pose.pushPose();
        try {
            modelSpace(pose);
            var type = entity.isInvisibleTo(Minecraft.getInstance().player) ? RenderType.outline(body.texture())
                    : RenderType.entityTranslucent(body.texture());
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
        var body = vanilla(entity, model, Minecraft.getInstance().getFrameTime());
        if (body == null || !body.mesh().hasPart("leftArm") || !body.mesh().hasPart("rightArm")) return false;
        modelSpace(pose);
        MathUtils.mulStack(pose, socket(body, arm));
        pose.scale(-1, -1, 1);
        // Undo ItemInHandLayer's fixed wrist offset; Tool is already at the grip.
        pose.translate(arm == HumanoidArm.RIGHT ? .0625 : -.0625, -.625, .125);
        return true;
    }

    // EF's third-person idle leaves the hands below the camera when no POV clip is supplied.
    public static void liftRestingArms(Body body) {
        var rig = body.armature();
        for (String side : new String[]{"_R", "_L"}) {
            var shoulder = rig.getPoseMatrices()[rig.searchJointByName("Arm" + side).getId()];
            var grip = rig.getPoseMatrices()[rig.searchJointByName("Tool" + side).getId()];
            float drop = shoulder.m31 - grip.m31, depth = grip.m32 - shoulder.m32;
            if (drop <= .15f || depth <= -.35f) continue;
            float weight = Math.min(1, Math.min((drop - .15f) / .22f, (depth + .35f) / .25f));
            float angle = (float) (Math.atan2(depth, drop) + Math.toRadians(88)) * weight;
            var lift = new OpenMatrix4f().translate(0, shoulder.m31, shoulder.m32 - .10f * weight)
                    .rotate(angle, Vec3f.X_AXIS).translate(0, -shoulder.m31, -shoulder.m32);
            for (String joint : new String[]{"Arm", "Hand", "Elbow", "Tool"}) {
                rig.getPoseMatrices()[rig.searchJointByName(joint + side).getId()].mulFront(lift);
            }
        }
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
                event.getPackedLight(), Minecraft.getInstance().getFrameTime(), false)) event.setCanceled(true);
    }

    public static boolean drawHand(LivingEntity entity, HumanoidArm arm, PoseStack pose, MultiBufferSource buffers,
                                   int light, float partial, boolean held) {
        if (entity.isInvisible()) return false;
        var body = vanilla(entity, null, partial);
        if (body == null) return false;
        boolean right = arm == HumanoidArm.RIGHT;
        var grip = socket(body, arm);
        pose.pushPose();
        try {
            if (held) {
                // At 70 degrees the stock item origin (-.52, -.72) is below the viewport.
                pose.translate(right ? -.08 : .08, .16, -.04);
                pose.mulPose(Axis.XP.rotationDegrees(115));
                pose.mulPose(Axis.ZP.rotationDegrees(right ? -30 : 30));
            } else {
                pose.translate(right ? -.375 : .375, .75, 0);
                pose.scale(-1, -1, 1);
                pose.mulPose(Axis.ZP.rotationDegrees(right ? -25 : 25));
            }
            pose.translate(-grip.m30, -grip.m31, -grip.m32);
            return drawArms(body, !right, right, pose, buffers, light);
        } finally {
            pose.popPose();
        }
    }
}
