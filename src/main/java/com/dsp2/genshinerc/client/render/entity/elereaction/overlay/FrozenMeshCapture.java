package com.dsp2.genshinerc.client.render.entity.elereaction.overlay;

import com.dsp2.genshinerc.patch.core.gui.render.GuiRenderContext;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.blaze3d.vertex.VertexSorting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderStateShard;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterShadersEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.util.ObfuscationReflectionHelper;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.lwjgl.opengl.GL11;

import java.io.IOException;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

@SuppressWarnings({"deprecation", "removal"})
public final class FrozenMeshCapture {
    private static final int STRIDE = 10;
    private static final int MAX_VERTICES = 360_000;
    private static final ResourceLocation SHADER_ID = new ResourceLocation("genshinerc", "entity.overlay.frozen_mesh");
    private static final BufferBuilder DRAW_BUFFER = new BufferBuilder(16384);
    private static final Map<LivingEntity, Hold> HOLDS = new IdentityHashMap<>();
    private static final List<Frame> PENDING = new ArrayList<>();
    private static final String NATIVE_YSM = "com.elfmcys.";
    private static final ClassValue<Boolean> YSM_RENDERER = new ClassValue<>() {
        @Override
        protected Boolean computeValue(Class<?> type) {
            for (Class<?> current = type; current != null; current = current.getSuperclass()) {
                if (current.getName().startsWith(NATIVE_YSM)) return true;
            }
            return false;
        }
    };

    private static boolean world;
    private static int entityPass;
    private static Frame active;
    private static ShaderInstance shader;

    private FrozenMeshCapture() {}

    public static void beginWorld() {
        PENDING.clear();
        active = null;
        entityPass = 0;
        world = true;
    }

    public static void enterEntityPass() {
        if (world) entityPass++;
    }

    public static void leaveEntityPass() {
        if (entityPass > 0) entityPass--;
    }

    public static void finishWorld() {
        world = false;
        entityPass = 0;
        active = null;
        try {
            if (shader != null && !PENDING.isEmpty()) drawPending();
        } finally {
            PENDING.clear();
        }
    }

    static void tick(Minecraft mc) {
        var iterator = HOLDS.entrySet().iterator();
        while (iterator.hasNext()) {
            var entry = iterator.next();
            LivingEntity entity = entry.getKey();
            if (entity.level() != mc.level || entity.isRemoved() || !entity.isAlive()) {
                iterator.remove();
            } else if (!FrozenSurface.frozen(entity)) {
                entry.getValue().thaw();
            }
        }
    }

    public static <E extends Entity> void render(EntityRenderer<E> renderer, E entity, float yaw, float partial,
                                                  PoseStack pose, MultiBufferSource buffers, int light) {
        Frame parent = active;
        Frame frame = null;
        Angles saved = null;
        MultiBufferSource output = buffers;
        float renderYaw = yaw;

        if (world && entity instanceof LivingEntity living && living.level() == Minecraft.getInstance().level
                && !GuiRenderContext.isInGui()) {
            Hold hold = HOLDS.computeIfAbsent(living, ignored -> new Hold());
            if (FrozenSurface.frozen(living)) {
                saved = Angles.raw(living);
                if (hold.facing == null) {
                    hold.facing = hold.lastFacing != null && living.tickCount - hold.lastTick <= 2
                            ? hold.lastFacing : Angles.interpolated(living, partial);
                }
                hold.facing.apply(living);
                renderYaw = hold.facing.yaw();
                boolean collecting = entityPass > 0 && shader != null;
                float opacity = collecting ? FrozenSurface.coatingAlpha(living, partial) : 0f;
                frame = new Frame(living, renderer, hold, pose.last(), opacity);
            } else {
                hold.thaw();
                if (entityPass > 0) {
                    hold.lastFacing = Angles.interpolated(living, partial);
                    hold.lastTick = living.tickCount;
                }
            }
        }

        active = frame;
        try {
            if (frame != null && (YSM_RENDERER.get(renderer.getClass())
                    || !(renderer instanceof LivingEntityRenderer<?, ?>))) {
                output = new ModelBuffers(buffers, frame, renderer.getTextureLocation(entity));
            }
            renderer.render(entity, renderYaw, partial, pose, output, light);
            if (frame != null && frame.opacity > 0f && !frame.batches.isEmpty()) PENDING.add(frame);
        } finally {
            try {
                if (frame != null) frame.restore();
                if (saved != null) saved.apply((LivingEntity)entity);
            } finally {
                active = parent;
            }
        }
    }

    static boolean ownsClassicCoating(LivingEntity entity) {
        return active != null && active.entity == entity && active.explicit && active.opacity > 0f;
    }

    public static boolean isActive(LivingEntity entity) {
        return active != null && active.entity == entity;
    }

    public static boolean hasCoating(LivingEntity entity) {
        return isActive(entity) && active.opacity > 0f;
    }

    public static VertexConsumer classic(LivingEntity entity, ResourceLocation texture, VertexConsumer body) {
        Frame frame = active;
        if (frame == null || frame.entity != entity) return body;
        frame.explicit = true;
        if (frame.opacity <= 0f) return body;
        return new Recording(body, frame, new Key(VertexFormat.Mode.QUADS, texture, false), false);
    }

    public static VertexConsumer epic(LivingEntity entity, RenderType material) {
        Frame frame = active;
        if (frame == null || frame.entity != entity || frame.opacity <= 0f || material.isOutline()) return null;
        frame.explicit = true;
        return new Recording(null, frame, new Key(VertexFormat.Mode.TRIANGLES, texture(material), false), false);
    }

    public static <T> T freezePose(LivingEntity entity, Object key, T value, java.util.function.Function<T, T> copy) {
        if (!isActive(entity)) return value;
        @SuppressWarnings("unchecked")
        T snapshot = (T)active.hold.modelPoses.computeIfAbsent(key, ignored -> copy.apply(value));
        return snapshot;
    }

    public enum HeldSlot {
        EPIC_MAIN, EPIC_OFF, VANILLA_RIGHT, VANILLA_LEFT
    }

    public static void drawHeld(LivingEntity entity, HeldSlot slot, ItemStack stack, PoseStack pose,
                                MultiBufferSource buffers, java.util.function.Consumer<MultiBufferSource> draw) {
        Frame frame = active;
        if (frame == null || frame.entity != entity || stack.isEmpty() || entityPass <= 0) {
            draw.accept(buffers);
            return;
        }

        HeldPose held = freezePose(entity, slot, new HeldPose(), value -> value);
        if (!ItemStack.isSameItemSameTags(stack, held.item)) {
            held.item = stack.copy();
            held.mesh.clear();
        }

        if (held.transform == null) {
            float positionDet = frame.basis.determinant();
            float normalDet = frame.basisNormal.determinant();
            if (Float.isFinite(positionDet) && Math.abs(positionDet) > 1.0e-8f
                    && Float.isFinite(normalDet) && Math.abs(normalDet) > 1.0e-8f) {
                held.transform = new Matrix4f(frame.inverse).mul(pose.last().pose());
                held.normal = new Matrix3f(frame.inverseNormal).mul(pose.last().normal());
            }
        }

        HeldBuffers capture = new HeldBuffers(buffers, frame, held);
        pose.pushPose();
        try {
            if (held.transform != null) {
                pose.last().pose().set(frame.basis).mul(held.transform);
                pose.last().normal().set(frame.basisNormal).mul(held.normal);
            }
            draw.accept(capture);
            capture.finish();
        } finally {
            pose.popPose();
        }
    }

    public static boolean isHeldBuffer(MultiBufferSource buffers) {
        return buffers instanceof HeldBuffers held && held.frame == active;
    }

    private static final class HeldPose {
        ItemStack item = ItemStack.EMPTY;
        Matrix4f transform;
        Matrix3f normal;
        final Map<Key, Batch> mesh = new HashMap<>();
    }

    public static void restoreAfterRender(Runnable restore) {
        if (active != null) active.restores.push(restore);
    }

    public static boolean applyModelPart(ModelPart part, PoseStack pose) {
        Frame frame = active;
        if (frame == null) return false;

        Part frozen = frame.hold.parts.computeIfAbsent(part, Part::new);
        pose.translate(frozen.x() / 16f, frozen.y() / 16f, frozen.z() / 16f);
        if (frozen.rx() != 0f || frozen.ry() != 0f || frozen.rz() != 0f) {
            pose.mulPose(new Quaternionf().rotationZYX(frozen.rz(), frozen.ry(), frozen.rx()));
        }
        if (frozen.sx() != 1f || frozen.sy() != 1f || frozen.sz() != 1f) {
            pose.scale(frozen.sx(), frozen.sy(), frozen.sz());
        }
        return true;
    }

    public static void enterGeo(Object renderer, Object animatable, Object bone, boolean rerender, RenderType type) {
        Frame frame = active;
        if (frame == null) return;
        boolean matches = animatable == frame.entity || renderer == frame.renderer;
        float[] saved = null;
        Field[] fields = null;

        if (matches && !rerender) {
            fields = GEO_POSE.get(bone.getClass());
            if (fields.length != 0) {
                saved = readBone(fields, bone);
                if (saved != null) {
                    float[] snapshot = frame.hold.bones.get(bone);
                    if (snapshot == null) frame.hold.bones.put(bone, saved);
                    else writeBone(fields, bone, snapshot);
                }
            }
        }
        frame.geo.push(new GeoPass(renderer, bone, type, matches && !rerender, fields, saved));
    }

    public static void leaveGeo(Object renderer) {
        Frame frame = active;
        if (frame == null || frame.geo.isEmpty() || frame.geo.peek().renderer() != renderer) return;
        restoreGeo(frame.geo.pop());
    }

    public static VertexConsumer geo(Object renderer, VertexConsumer body) {
        Frame frame = active;
        if (frame == null || frame.geo.isEmpty() || body == null) return body;
        GeoPass pass = frame.geo.peek();
        RenderType type = pass.material();
        if (pass.renderer() != renderer || !pass.body() || type == null || type.isOutline()) return body;

        frame.explicit = true;
        if (frame.opacity <= 0f) return body;

        ResourceLocation material = fieldValue(GEO_TEXTURE.get(renderer.getClass()).orElse(null),
                renderer, ResourceLocation.class);
        if (material == null) material = texture(type);
        return new Recording(body, frame, new Key(VertexFormat.Mode.QUADS, material, false), false);
    }

    private static void restoreGeo(GeoPass pass) {
        if (pass.saved() != null) writeBone(pass.fields(), pass.bone(), pass.saved());
    }

    private record GeoPass(Object renderer, Object bone, RenderType material, boolean body, Field[] fields,
                           float[] saved) {}

    private static final ClassValue<Field[]> GEO_POSE = new ClassValue<>() {
        @Override
        protected Field[] computeValue(Class<?> type) {
            String[] names = {"positionX", "positionY", "positionZ", "rotX", "rotY", "rotZ",
                    "scaleX", "scaleY", "scaleZ", "pivotX", "pivotY", "pivotZ"};
            Field[] fields = new Field[names.length];
            for (int i = 0; i < names.length; i++) {
                fields[i] = findField(type, float.class, names[i]);
                if (fields[i] == null) return new Field[0];
            }
            return fields;
        }
    };

    private static float[] readBone(Field[] fields, Object bone) {
        float[] values = new float[fields.length];
        try {
            for (int i = 0; i < fields.length; i++) values[i] = fields[i].getFloat(bone);
            return values;
        } catch (IllegalAccessException ignored) {
            return null;
        }
    }

    private static void writeBone(Field[] fields, Object bone, float[] values) {
        try {
            for (int i = 0; i < fields.length; i++) fields[i].setFloat(bone, values[i]);
        } catch (IllegalAccessException ignored) {
        }
    }

    private static void drawPending() {
        Minecraft mc = Minecraft.getInstance();
        var camera = mc.gameRenderer.getMainCamera().getPosition();
        PENDING.sort(Comparator.comparingDouble((Frame frame) -> frame.entity.distanceToSqr(camera)).reversed());

        ShaderInstance previous = RenderSystem.getShader();
        int iceTexture = RenderSystem.getShaderTexture(0);
        int maskTexture = RenderSystem.getShaderTexture(1);
        int lightTexture = RenderSystem.getShaderTexture(2);
        float[] color = RenderSystem.getShaderColor().clone();
        boolean blend = GL11.glIsEnabled(GL11.GL_BLEND);
        boolean depth = GL11.glIsEnabled(GL11.GL_DEPTH_TEST);
        boolean cull = GL11.glIsEnabled(GL11.GL_CULL_FACE);
        boolean offset = GL11.glIsEnabled(GL11.GL_POLYGON_OFFSET_FILL);
        boolean depthWrite = GL11.glGetBoolean(GL11.GL_DEPTH_WRITEMASK);
        int depthFunc = GL11.glGetInteger(GL11.GL_DEPTH_FUNC);
        float offsetFactor = GL11.glGetFloat(GL11.GL_POLYGON_OFFSET_FACTOR);
        float offsetUnits = GL11.glGetFloat(GL11.GL_POLYGON_OFFSET_UNITS);

        mc.getMainRenderTarget().bindWrite(true);
        RenderSystem.enableDepthTest();
        RenderSystem.depthFunc(GL11.GL_LEQUAL);
        RenderSystem.depthMask(false);
        RenderSystem.disableCull();
        RenderSystem.polygonOffset(-1f, -4f);
        RenderSystem.enablePolygonOffset();
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.setShaderColor(1f, 1f, 1f, 1f);
        RenderSystem.setShader(() -> shader);
        mc.gameRenderer.lightTexture().turnOnLightLayer();

        try {
            for (Frame frame : PENDING) {
                if (frame.entity.isRemoved() || frame.entity.level() != mc.level) continue;
                ResourceLocation ice = FrozenSurface.coatingTexture(frame.entity);
                for (var entry : frame.batches.entrySet()) {
                    Key key = entry.getKey();
                    if (frame.explicit && key.fallback()) continue;
                    draw(frame, key, entry.getValue(), ice);
                }
            }
        } finally {
            RenderSystem.setShaderTexture(0, iceTexture);
            RenderSystem.setShaderTexture(1, maskTexture);
            RenderSystem.setShaderTexture(2, lightTexture);
            RenderSystem.setShaderColor(color[0], color[1], color[2], color[3]);
            RenderSystem.setShader(() -> previous);
            RenderSystem.polygonOffset(offsetFactor, offsetUnits);
            if (!offset) RenderSystem.disablePolygonOffset();
            RenderSystem.depthMask(depthWrite);
            RenderSystem.depthFunc(depthFunc);
            if (!depth) RenderSystem.disableDepthTest();
            if (cull) RenderSystem.enableCull();
            if (!blend) RenderSystem.disableBlend();
        }
    }

    private static void draw(Frame frame, Key key, Batch batch, ResourceLocation ice) {
        boolean quads = key.mode() == VertexFormat.Mode.QUADS;
        int primitive = quads ? 4 : 3;
        int vertices = batch.size / primitive * primitive;
        if (vertices == 0) return;

        RenderSystem.setShaderTexture(0, ice);
        RenderSystem.setShaderTexture(1, key.texture() == null ? ice : key.texture());
        shader.safeGetUniform("UseBodyMask").set(key.texture() == null ? 0 : 1);
        shader.safeGetUniform("IceHeight").set(Math.max(0.2f, frame.entity.getBbHeight()));
        shader.getUniform("CoatingProjection").set(frame.projection);
        shader.getUniform("CoatingModelView").set(frame.modelView);
        shader.getUniform("EntityInverse").set(frame.inverse);
        shader.safeGetUniform("CoatingFog").set(frame.fogStart, frame.fogEnd);
        shader.safeGetUniform("CoatingFogColor").set(frame.fogColor[0], frame.fogColor[1], frame.fogColor[2],
                frame.fogColor[3]);

        DRAW_BUFFER.begin(key.mode(), DefaultVertexFormat.NEW_ENTITY);
        for (int vertex = 0; vertex < vertices; vertex++) {
            int i = vertex * STRIDE;
            float[] v = batch.values;
            DRAW_BUFFER.vertex(v[i], v[i + 1], v[i + 2], 1f, 1f, 1f, v[i + 8],
                    v[i + 3], v[i + 4], OverlayTexture.NO_OVERLAY, (int)v[i + 9],
                    v[i + 5], v[i + 6], v[i + 7]);
        }
        if (quads) DRAW_BUFFER.setQuadSorting(VertexSorting.DISTANCE_TO_ORIGIN);
        BufferUploader.drawWithShader(DRAW_BUFFER.end());
    }

    private static ResourceLocation texture(RenderType material) {
        RenderType current = material;
        for (int i = 0; i < 8 && current != null; i++) {
            TextureFields fields = MATERIAL_FIELDS.get(current.getClass());
            RenderType.CompositeState state = fieldValue(fields.composite(), current, RenderType.CompositeState.class);
            if (state != null) {
                RenderStateShard.EmptyTextureStateShard shard = fieldValue(TextureAccess.TEXTURE, state,
                        RenderStateShard.EmptyTextureStateShard.class);
                if (shard == null || TextureAccess.CUTOUT == null) return null;
                try {
                    Object result = TextureAccess.CUTOUT.invoke(shard);
                    if (result instanceof Optional<?> value && value.orElse(null) instanceof ResourceLocation id) {
                        return id;
                    }
                } catch (ReflectiveOperationException ignored) {
                }
                return null;
            }
            RenderType inner = fieldValue(fields.wrapped(), current, RenderType.class);
            if (inner == current) return null;
            current = inner;
        }
        return null;
    }

    private record TextureFields(Field composite, Field wrapped) {}

    private static final ClassValue<TextureFields> MATERIAL_FIELDS = new ClassValue<>() {
        @Override
        protected TextureFields computeValue(Class<?> type) {
            return new TextureFields(findField(type, RenderType.CompositeState.class, null),
                    findField(type, RenderType.class, null));
        }
    };

    private static final ClassValue<Optional<Field>> GEO_TEXTURE = new ClassValue<>() {
        @Override
        protected Optional<Field> computeValue(Class<?> type) {
            return Optional.ofNullable(findField(type, ResourceLocation.class, "textureOverride"));
        }
    };

    private static Field findField(Class<?> owner, Class<?> type, String name) {
        for (Class<?> current = owner; current != null; current = current.getSuperclass()) {
            for (Field field : current.getDeclaredFields()) {
                if (!Modifier.isStatic(field.getModifiers()) && type.isAssignableFrom(field.getType())
                        && (name == null || name.equals(field.getName())) && field.trySetAccessible()) return field;
            }
        }
        return null;
    }

    private static <T> T fieldValue(Field field, Object target, Class<T> type) {
        if (field == null) return null;
        try {
            return type.cast(field.get(target));
        } catch (IllegalAccessException ignored) {
            return null;
        }
    }

    private static final class TextureAccess {
        static final Field TEXTURE = findField(RenderType.CompositeState.class,
                RenderStateShard.EmptyTextureStateShard.class, null);
        static final Method CUTOUT = findCutout();

        private static Method findCutout() {
            Class<?> owner = RenderStateShard.EmptyTextureStateShard.class;
            try {
                Method method = owner.getDeclaredMethod("cutoutTexture");
                return method.trySetAccessible() ? method : null;
            } catch (NoSuchMethodException ignored) {
                try {
                    return ObfuscationReflectionHelper.findMethod(owner, "m_142706_");
                } catch (RuntimeException unavailable) {
                    return null;
                }
            }
        }
    }

    private record Key(VertexFormat.Mode mode, ResourceLocation texture, boolean fallback) {}

    private record Part(float x, float y, float z, float rx, float ry, float rz, float sx, float sy, float sz) {
        Part(ModelPart part) {
            this(part.x, part.y, part.z, part.xRot, part.yRot, part.zRot, part.xScale, part.yScale, part.zScale);
        }
    }

    private record Angles(float yaw, float oldYaw, float pitch, float oldPitch, float body, float oldBody,
                          float head, float oldHead) {
        static Angles raw(LivingEntity entity) {
            return new Angles(entity.getYRot(), entity.yRotO, entity.getXRot(), entity.xRotO, entity.yBodyRot,
                    entity.yBodyRotO, entity.yHeadRot, entity.yHeadRotO);
        }

        static Angles interpolated(LivingEntity entity, float partial) {
            float yaw = Mth.rotLerp(partial, entity.yRotO, entity.getYRot());
            float pitch = Mth.lerp(partial, entity.xRotO, entity.getXRot());
            float body = Mth.rotLerp(partial, entity.yBodyRotO, entity.yBodyRot);
            float head = Mth.rotLerp(partial, entity.yHeadRotO, entity.yHeadRot);
            return new Angles(yaw, yaw, pitch, pitch, body, body, head, head);
        }

        void apply(LivingEntity entity) {
            entity.setYRot(yaw);
            entity.yRotO = oldYaw;
            entity.setXRot(pitch);
            entity.xRotO = oldPitch;
            entity.yBodyRot = body;
            entity.yBodyRotO = oldBody;
            entity.yHeadRot = head;
            entity.yHeadRotO = oldHead;
        }
    }

    private static final class Hold {
        Angles lastFacing;
        Angles facing;
        int lastTick;
        final Map<Object, Object> modelPoses = new IdentityHashMap<>();
        final Map<ModelPart, Part> parts = new IdentityHashMap<>();
        final Map<Object, float[]> bones = new IdentityHashMap<>();
        final Map<Key, Batch> nativePoses = new HashMap<>();

        void thaw() {
            if (facing == null) return;
            facing = null;
            modelPoses.clear();
            parts.clear();
            bones.clear();
            nativePoses.clear();
        }
    }

    private static final class Frame {
        final LivingEntity entity;
        final EntityRenderer<?> renderer;
        final Hold hold;
        final float opacity;
        final Matrix4f basis;
        final Matrix4f inverse;
        final Matrix3f basisNormal;
        final Matrix3f inverseNormal;
        final Matrix4f projection;
        final Matrix4f modelView;
        final float fogStart;
        final float fogEnd;
        final float[] fogColor;
        final Map<Key, Batch> batches = new LinkedHashMap<>();
        final Map<Key, Batch> newNativePoses = new HashMap<>();
        final Map<Key, Integer> offsets = new HashMap<>();
        final ArrayDeque<Runnable> restores = new ArrayDeque<>();
        final ArrayDeque<GeoPass> geo = new ArrayDeque<>();
        boolean explicit;

        Frame(LivingEntity entity, EntityRenderer<?> renderer, Hold hold, PoseStack.Pose root, float opacity) {
            this.entity = entity;
            this.renderer = renderer;
            this.hold = hold;
            this.opacity = opacity;
            basis = new Matrix4f(root.pose());
            inverse = new Matrix4f(basis).invert();
            basisNormal = new Matrix3f(root.normal());
            inverseNormal = new Matrix3f(basisNormal).invert();
            projection = opacity > 0f ? new Matrix4f(RenderSystem.getProjectionMatrix()) : null;
            modelView = opacity > 0f ? new Matrix4f(RenderSystem.getModelViewMatrix()) : null;
            fogStart = RenderSystem.getShaderFogStart();
            fogEnd = RenderSystem.getShaderFogEnd();
            fogColor = RenderSystem.getShaderFogColor().clone();
        }

        void restore() {
            while (!geo.isEmpty()) restoreGeo(geo.pop());
            while (!restores.isEmpty()) restores.pop().run();
            if (!explicit && entityPass > 0) {
                newNativePoses.forEach((key, pose) -> {
                    int primitive = key.mode() == VertexFormat.Mode.QUADS ? 4 : 3;
                    if (pose.size > 0 && pose.size <= MAX_VERTICES && pose.size % primitive == 0) {
                        hold.nativePoses.put(key, pose);
                    }
                });
            }
        }
    }

    private static final class Batch {
        float[] values = new float[256 * STRIDE];
        int size;

        void add(float x, float y, float z, float u, float v, float nx, float ny, float nz, float alpha, int light) {
            if (size >= MAX_VERTICES) return;
            int i = size++ * STRIDE;
            if (i == values.length) values = Arrays.copyOf(values, Math.min(values.length * 2, MAX_VERTICES * STRIDE));
            values[i] = x;
            values[i + 1] = y;
            values[i + 2] = z;
            values[i + 3] = u;
            values[i + 4] = v;
            values[i + 5] = nx;
            values[i + 6] = ny;
            values[i + 7] = nz;
            values[i + 8] = alpha;
            values[i + 9] = light;
        }
    }

    private static final class ModelBuffers extends MultiBufferSource.BufferSource {
        private static final BufferBuilder UNUSED = new BufferBuilder(256);
        private final MultiBufferSource delegate;
        private final Frame frame;
        private final ResourceLocation body;

        ModelBuffers(MultiBufferSource delegate, Frame frame, ResourceLocation body) {
            super(UNUSED, Map.of());
            this.delegate = delegate;
            this.frame = frame;
            this.body = body;
        }

        @Override
        public VertexConsumer getBuffer(RenderType type) {
            VertexConsumer original = delegate.getBuffer(type);
            if (active != frame || frame.explicit || type.isOutline()
                    || type.format() != DefaultVertexFormat.NEW_ENTITY) return original;
            VertexFormat.Mode mode = type.mode();
            if (mode != VertexFormat.Mode.QUADS && mode != VertexFormat.Mode.TRIANGLES) return original;

            ResourceLocation material = texture(type);
            if (material == null || (!material.equals(body)
                    && !(YSM_RENDERER.get(frame.renderer.getClass())
                    && ("yes_steve_model".equals(material.getNamespace()) || "yesstevemodel".equals(material.getNamespace()))))) {
                return original;
            }
            return new Recording(original, frame, new Key(mode, material, true), true);
        }

        @Override
        public void endLastBatch() {
            if (delegate instanceof MultiBufferSource.BufferSource source) source.endLastBatch();
        }

        @Override
        public void endBatch() {
            if (delegate instanceof MultiBufferSource.BufferSource source) source.endBatch();
        }

        @Override
        public void endBatch(RenderType type) {
            if (delegate instanceof MultiBufferSource.BufferSource source) source.endBatch(type);
        }
    }

    private static final class HeldBuffers extends MultiBufferSource.BufferSource {
        private static final BufferBuilder UNUSED = new BufferBuilder(256);
        final MultiBufferSource delegate;
        final Frame frame;
        final HeldPose held;
        final Map<Key, Batch> learning = new HashMap<>();
        final Map<Key, Integer> offsets = new HashMap<>();

        HeldBuffers(MultiBufferSource delegate, Frame frame, HeldPose held) {
            super(UNUSED, Map.of());
            this.delegate = delegate instanceof ModelBuffers model && model.frame == frame
                    ? model.delegate : delegate;
            this.frame = frame;
            this.held = held;
        }

        @Override
        public VertexConsumer getBuffer(RenderType type) {
            VertexConsumer original = delegate.getBuffer(type);
            if (active != frame || type.isOutline() || type.format() != DefaultVertexFormat.NEW_ENTITY) return original;
            VertexFormat.Mode mode = type.mode();
            if (mode != VertexFormat.Mode.QUADS && mode != VertexFormat.Mode.TRIANGLES) return original;
            ResourceLocation material = texture(type);
            if (material != null && material.getPath().contains("glint")) return original;
            return new Recording(original, frame, new Key(mode, material, false), held.mesh, learning, offsets);
        }

        void finish() {
            learning.forEach((key, batch) -> {
                int primitive = key.mode() == VertexFormat.Mode.QUADS ? 4 : 3;
                if (batch.size > 0 && batch.size < MAX_VERTICES && batch.size % primitive == 0) {
                    held.mesh.putIfAbsent(key, batch);
                }
            });
        }

        @Override
        public void endLastBatch() {
            if (delegate instanceof MultiBufferSource.BufferSource source) source.endLastBatch();
        }

        @Override
        public void endBatch() {
            if (delegate instanceof MultiBufferSource.BufferSource source) source.endBatch();
        }

        @Override
        public void endBatch(RenderType type) {
            if (delegate instanceof MultiBufferSource.BufferSource source) source.endBatch(type);
        }
    }

    private static final class Recording implements VertexConsumer {
        private final VertexConsumer delegate;
        private final Frame frame;
        private final Key key;
        private final Batch coating;
        private final Batch snapshot;
        private final Batch learning;
        private final Vector3f position = new Vector3f();
        private final Vector3f normal = new Vector3f();
        private final Map<Key, Integer> streamOffsets;

        private int index;
        private int colorDefault = -1;
        private boolean fixedColor;
        private double x;
        private double y;
        private double z;
        private float u;
        private float v;
        private float nx;
        private float ny;
        private float nz;
        private int color;
        private int overlay;
        private int light;

        Recording(VertexConsumer delegate, Frame frame, Key key, boolean nativePose) {
            this(delegate, frame, key, nativePose ? frame.hold.nativePoses : null,
                    nativePose && entityPass > 0 ? frame.newNativePoses : null,
                    nativePose ? frame.offsets : null);
        }

        Recording(VertexConsumer delegate, Frame frame, Key key, Map<Key, Batch> saved,
                  Map<Key, Batch> learns, Map<Key, Integer> streamOffsets) {
            this.delegate = delegate;
            this.frame = frame;
            this.key = key;
            this.streamOffsets = streamOffsets;
            coating = frame.opacity > 0f ? frame.batches.computeIfAbsent(key, ignored -> new Batch()) : null;
            snapshot = saved == null ? null : saved.get(key);
            learning = learns != null && snapshot == null ? learns.computeIfAbsent(key, ignored -> new Batch()) : null;
            index = streamOffsets == null ? 0 : streamOffsets.getOrDefault(key, 0);
        }

        @Override
        public VertexConsumer vertex(double x, double y, double z) {
            this.x = x;
            this.y = y;
            this.z = z;
            u = v = nx = ny = nz = 0f;
            overlay = OverlayTexture.NO_OVERLAY;
            light = 0;
            color = colorDefault;
            return this;
        }

        @Override
        public VertexConsumer color(int red, int green, int blue, int alpha) {
            color = (alpha & 255) << 24 | (red & 255) << 16 | (green & 255) << 8 | blue & 255;
            return this;
        }

        @Override
        public VertexConsumer uv(float u, float v) {
            this.u = u;
            this.v = v;
            return this;
        }

        @Override
        public VertexConsumer overlayCoords(int u, int v) {
            overlay = (u & 65535) | (v & 65535) << 16;
            return this;
        }

        @Override
        public VertexConsumer uv2(int u, int v) {
            light = (u & 65535) | (v & 65535) << 16;
            return this;
        }

        @Override
        public VertexConsumer normal(float x, float y, float z) {
            nx = x;
            ny = y;
            nz = z;
            return this;
        }

        @Override
        public void endVertex() {
            emit((float)x, (float)y, (float)z, (color >>> 16 & 255) / 255f, (color >>> 8 & 255) / 255f,
                    (color & 255) / 255f, (color >>> 24) / 255f, u, v, overlay, light, nx, ny, nz);
        }

        @Override
        public void defaultColor(int red, int green, int blue, int alpha) {
            if (delegate != null) delegate.defaultColor(red, green, blue, alpha);
            colorDefault = (alpha & 255) << 24 | (red & 255) << 16 | (green & 255) << 8 | blue & 255;
            fixedColor = true;
        }

        @Override
        public void unsetDefaultColor() {
            if (delegate != null) delegate.unsetDefaultColor();
            colorDefault = -1;
            fixedColor = false;
        }

        @Override
        public void vertex(float x, float y, float z, float red, float green, float blue, float alpha,
                           float u, float v, int overlay, int light, float nx, float ny, float nz) {
            emit(x, y, z, red, green, blue, alpha, u, v, overlay, light, nx, ny, nz);
        }

        private void emit(float x, float y, float z, float red, float green, float blue, float alpha,
                          float u, float v, int overlay, int light, float nx, float ny, float nz) {
            if (snapshot != null && index < snapshot.size) {
                int i = index * STRIDE;
                float[] old = snapshot.values;
                if (Math.abs(u - old[i + 3]) < 0.0001f && Math.abs(v - old[i + 4]) < 0.0001f) {
                    frame.basis.transformPosition(position.set(old[i], old[i + 1], old[i + 2]));
                    frame.basisNormal.transform(normal.set(old[i + 5], old[i + 6], old[i + 7]));
                    x = position.x;
                    y = position.y;
                    z = position.z;
                    nx = normal.x;
                    ny = normal.y;
                    nz = normal.z;
                }
            } else if (learning != null) {
                frame.inverse.transformPosition(position.set(x, y, z));
                frame.inverseNormal.transform(normal.set(nx, ny, nz));
                learning.add(position.x, position.y, position.z, u, v, normal.x, normal.y, normal.z, 0f, 0);
            }

            if (streamOffsets != null) streamOffsets.put(key, ++index);

            if (delegate != null) {
                if (fixedColor) {
                    delegate.vertex(x, y, z).uv(u, v).overlayCoords(overlay).uv2(light).normal(nx, ny, nz).endVertex();
                } else {
                    delegate.vertex(x, y, z, red, green, blue, alpha, u, v, overlay, light, nx, ny, nz);
                }
            }

            if (coating != null) {
                coating.add(x, y, z, u, v, nx, ny, nz, frame.opacity * alpha, light);
            }
        }
    }

    @Mod.EventBusSubscriber(modid = "genshinerc", value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.MOD)
    public static final class ShaderRegistration {
        @SubscribeEvent
        public static void register(RegisterShadersEvent event) throws IOException {
            event.registerShader(new ShaderInstance(event.getResourceProvider(), SHADER_ID,
                    DefaultVertexFormat.NEW_ENTITY), registered -> shader = registered);
        }
    }
}
