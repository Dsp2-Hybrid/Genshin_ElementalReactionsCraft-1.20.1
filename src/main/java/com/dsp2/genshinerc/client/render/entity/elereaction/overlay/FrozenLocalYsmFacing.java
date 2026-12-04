package com.dsp2.genshinerc.client.render.entity.elereaction.overlay;

import com.dsp2.genshinerc.patch.core.gui.render.GuiRenderContext;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix3f;
import org.joml.Matrix4f;

import java.util.IdentityHashMap;
import java.util.Map;

@Mod.EventBusSubscriber(modid = "genshinerc", value = Dist.CLIENT)
public final class FrozenLocalYsmFacing {
    private static final ThreadLocal<WorldScope> WORLD_SCOPE = new ThreadLocal<>();
    private static final ThreadLocal<RenderScope> SCOPED = new ThreadLocal<>();
    private static final Map<Object, RootPose> ROOT_POSES = new IdentityHashMap<>();

    private static LocalPlayer owner;
    private static Facing lastFacing;
    private static Facing frozenFacing;
    private static int lastFacingTick;

    private FrozenLocalYsmFacing() {}

    public static void withWorldFacing(Camera camera, float partialTick, Runnable draw) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (WORLD_SCOPE.get() != null || !canUseFacing(mc, player)
                || camera != mc.gameRenderer.getMainCamera() || camera.getEntity() != player) {
            draw.run();
            return;
        }

        Facing facing = resolveFacing(player, camera, partialTick);
        if (facing == null) {
            draw.run();
            return;
        }

        Angles live = Angles.read(player);
        WORLD_SCOPE.set(new WorldScope(player, camera, facing));
        try {
            facing.entityAngles().apply(player);
            draw.run();
        } finally {
            try {
                live.apply(player);
            } finally {
                WORLD_SCOPE.remove();
            }
        }
    }

    public static <E extends Entity> void render(EntityRenderer<E> renderer, E entity, float yaw,
                                                  float partialTick, PoseStack pose,
                                                  MultiBufferSource buffers, int light) {
        RenderScope outer = SCOPED.get();
        if (outer != null) {
            if (outer.player() == entity && !GuiRenderContext.isInGui()) {
                FrozenMeshCapture.render(renderer, entity, outer.facing().entityAngles().yaw(),
                        partialTick, pose, buffers, light);
                return;
            }

            SCOPED.remove();
            try {
                FrozenMeshCapture.render(renderer, entity, yaw, partialTick, pose, buffers, light);
            } finally {
                SCOPED.set(outer);
            }
            return;
        }

        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (entity != player || !canUseFacing(mc, player)) {
            FrozenMeshCapture.render(renderer, entity, yaw, partialTick, pose, buffers, light);
            return;
        }

        WorldScope world = WORLD_SCOPE.get();
        Camera camera = mc.gameRenderer.getMainCamera();
        Facing facing = world != null && world.player() == player && world.camera() == camera
                ? world.facing()
                : resolveFacing(player, camera, partialTick);

        if (facing == null) {
            FrozenMeshCapture.render(renderer, entity, yaw, partialTick, pose, buffers, light);
            return;
        }

        Angles live = Angles.read(player);
        Angles held = facing.entityAngles();
        PoseStack.Pose base = pose.last();
        SCOPED.set(new RenderScope(player, camera, facing,
                new Matrix4f(base.pose()), new Matrix3f(base.normal())));

        try {
            held.apply(player);
            FrozenMeshCapture.render(renderer, entity, held.yaw(), partialTick, pose, buffers, light);
        } finally {
            try {
                live.apply(player);
            } finally {
                SCOPED.remove();
            }
        }
    }

    private static boolean canUseFacing(Minecraft mc, LocalPlayer player) {
        return player != null && player.level() == mc.level && mc.getCameraEntity() == player
                && !mc.options.getCameraType().isFirstPerson() && !player.isSpectator()
                && !player.isSleeping() && !GuiRenderContext.isInGui() && YsmPresence.LOADED;
    }

    private static Facing resolveFacing(LocalPlayer player, Camera camera, float partialTick) {
        updateOwner(player);
        if (!FrozenSurface.frozen(player)) {
            clearFreeze();
            lastFacing = Facing.capture(player, camera, partialTick);
            lastFacingTick = player.tickCount;
            return null;
        }

        if (frozenFacing == null) {
            int age = player.tickCount - lastFacingTick;
            frozenFacing = lastFacing != null && age >= 0 && age <= 2
                    ? lastFacing
                    : Facing.capture(player, camera, partialTick);
        }

        return frozenFacing;
    }

    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) {
            return;
        }

        Minecraft mc = Minecraft.getInstance();
        updateOwner(mc.player);
        if (owner == null || owner.level() != mc.level || !FrozenSurface.frozen(owner)) {
            clearFreeze();
        }
    }

    private static void updateOwner(LocalPlayer player) {
        if (owner == player) {
            return;
        }

        owner = player;
        lastFacing = null;
        clearFreeze();
    }

    private static void clearFreeze() {
        if (frozenFacing != null) {
            frozenFacing = null;
            ROOT_POSES.clear();
        }
    }

    public static Float cameraYaw(Camera camera) {
        RenderScope scope = SCOPED.get();
        return scope != null && scope.camera() == camera && !GuiRenderContext.isInGui()
                ? scope.facing().cameraYaw()
                : null;
    }

    public static Float cameraPitch(Camera camera) {
        RenderScope scope = SCOPED.get();
        return scope != null && scope.camera() == camera && !GuiRenderContext.isInGui()
                ? scope.facing().cameraPitch()
                : null;
    }

    public static Float playerYaw() {
        Angles angles = scopedAngles(null);
        return angles == null ? null : angles.yaw();
    }

    public static Float playerPitch() {
        Angles angles = scopedAngles(null);
        return angles == null ? null : angles.pitch();
    }

    public static Float playerHeadYaw(Player player) {
        if (player == null) {
            return null;
        }

        Angles angles = scopedAngles(player);
        return angles == null ? null : angles.head();
    }

    private static Angles scopedAngles(Player player) {
        if (GuiRenderContext.isInGui()) {
            return null;
        }

        RenderScope render = SCOPED.get();
        if (render != null && (player == null || render.player() == player)) {
            return render.facing().entityAngles();
        }

        WorldScope world = WORLD_SCOPE.get();
        if (world != null && (player == null || world.player() == player)) {
            return world.facing().entityAngles();
        }

        return null;
    }

    public static boolean pushFrozenRoot(Entity entity, Object model, PoseStack pose) {
        RenderScope scope = SCOPED.get();
        if (scope == null || scope.player() != entity || GuiRenderContext.isInGui()) {
            return false;
        }

        PoseStack.Pose current = pose.last();
        RootPose held = ROOT_POSES.get(model);
        if (held == null) {
            float determinant = scope.root().determinant();
            float normalDeterminant = scope.rootNormal().determinant();
            if (!Float.isFinite(determinant) || Math.abs(determinant) < 1.0e-8f
                    || !Float.isFinite(normalDeterminant) || Math.abs(normalDeterminant) < 1.0e-8f) {
                return false;
            }

            Matrix4f relative = new Matrix4f(scope.root()).invert().mul(current.pose());
            Matrix3f relativeNormal = new Matrix3f(scope.rootNormal()).invert().mul(current.normal());
            ROOT_POSES.put(model, new RootPose(relative, relativeNormal));
            return false;
        }

        pose.pushPose();
        PoseStack.Pose next = pose.last();
        next.pose().set(scope.root()).mul(held.transform());
        next.normal().set(scope.rootNormal()).mul(held.normal());
        return true;
    }

    private record WorldScope(LocalPlayer player, Camera camera, Facing facing) {}

    private record RenderScope(LocalPlayer player, Camera camera, Facing facing, Matrix4f root,
                               Matrix3f rootNormal) {}

    private record RootPose(Matrix4f transform, Matrix3f normal) {}

    private record Facing(Angles entityAngles, float cameraYaw, float cameraPitch) {
        static Facing capture(LocalPlayer player, Camera camera, float partialTick) {
            return new Facing(Angles.read(player).interpolate(partialTick), camera.getYRot(), camera.getXRot());
        }
    }

    private record Angles(float yaw, float oldYaw, float pitch, float oldPitch, float body, float oldBody,
                          float head, float oldHead) {
        static Angles read(LocalPlayer player) {
            return new Angles(player.getYRot(), player.yRotO, player.getXRot(), player.xRotO,
                    player.yBodyRot, player.yBodyRotO, player.yHeadRot, player.yHeadRotO);
        }

        Angles interpolate(float partialTick) {
            float t = Mth.clamp(partialTick, 0f, 1f);
            float y = Mth.rotLerp(t, oldYaw, yaw);
            float x = Mth.lerp(t, oldPitch, pitch);
            float b = Mth.rotLerp(t, oldBody, body);
            float h = Mth.rotLerp(t, oldHead, head);
            return new Angles(y, y, x, x, b, b, h, h);
        }

        void apply(LocalPlayer player) {
            player.setYRot(yaw);
            player.yRotO = oldYaw;
            player.setXRot(pitch);
            player.xRotO = oldPitch;
            player.yBodyRot = body;
            player.yBodyRotO = oldBody;
            player.yHeadRot = head;
            player.yHeadRotO = oldHead;
        }
    }

    private static final class YsmPresence {
        private static final boolean LOADED = ModList.get().isLoaded("yes_steve_model")
                || ModList.get().isLoaded("yesstevemodel");
    }
}
