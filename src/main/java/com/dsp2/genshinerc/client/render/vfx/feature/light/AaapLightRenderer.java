package com.dsp2.genshinerc.client.render.vfx.feature.light;

import com.dsp2.genshinerc.client.render.vfx.lumenfx.water.GercNiagaraWaterSettings;
import com.dsp2.genshinerc.client.render.vfx.lumenfx.water.GercNiagaraWaterSurfaceGeometry;
import com.dsp2.genshinerc.client.render.vfx.config.VFXConfig;
import com.dsp2.genshinerc.client.render.vfx.feature.light.apply.ReactionClientAaapLightVisuals;
import com.guhao.vix.client.compat.oculus.OculusShaderCompat;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.logging.LogUtils;
import it.unimi.dsi.fastutil.longs.Long2ByteOpenHashMap;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.lwjgl.opengl.ARBDrawBuffersBlend;
import org.lwjgl.opengl.GL;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;
import org.lwjgl.opengl.GL13;
import org.lwjgl.opengl.GL14;
import org.lwjgl.opengl.GL15;
import org.lwjgl.opengl.GL20;
import org.lwjgl.opengl.GL21;
import org.lwjgl.opengl.GL30;
import org.lwjgl.opengl.GL31;
import org.lwjgl.opengl.GL33;
import org.lwjgl.opengl.GL40;
import org.lwjgl.system.MemoryStack;

import java.io.IOException;
import java.lang.reflect.Method;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

@SuppressWarnings({"deprecation", "removal"})
public final class AaapLightRenderer {
    private static final int BATCH = 64;
    private static final int SHADER_PACK = 1;
    private static final int CLASSIC = 0;
    private static final int GRID_EDGE = 7;
    private static final int GRID_HALF = GRID_EDGE / 2;
    private static final int FIELD_WIDTH = GRID_EDGE * GRID_EDGE;
    private static final int FIELD_HEIGHT = GRID_EDGE * BATCH;
    private static final Matrix4f VIEW = new Matrix4f();
    private static final Matrix4f PROJECTION = new Matrix4f();
    private static final Long2ByteOpenHashMap BLOCK_CACHE = new Long2ByteOpenHashMap(4096);

    private static ClientLevel world;
    private static Vec3 camera = Vec3.ZERO;
    private static float partial;
    private static boolean captured;
    private static boolean shaderPack;
    private static int retry;
    private static int vao;
    private static int accumulationFbo;
    private static int sceneFbo;
    private static int outputFbo;
    private static int accumulationTex;
    private static int sceneTex;
    private static int blockLightTex;
    private static int bufferWidth;
    private static int bufferHeight;
    private static LightProgram light;
    private static CompositeProgram composite;

    private static int waterProgram;

    private static boolean waterProgramFailed;

    private static final int WATER_BATCH = 64;

    private static final int WATER_LIGHTS = 8;


    private record LightProgram(int id, int depth, int blockField, int inverseProjection, int inverseView,
                                int bounds, int position, int power, int core, int grid) {}
    private record CompositeProgram(int id, int accumulation, int scene, int mode) {}
    private record Sample(
            Vector3f at,
            Vec3 worldAt,
            float radius,
            float inner,
            float r,
            float g,
            float b,
            double importance,
            int[] bounds,
            float scattering,
            boolean niagara
    ) {
    }

    private AaapLightRenderer() {}

    public static boolean isActive() {
        try {
            if (OculusShaderCompat.isShadowPass()) return false;
        } catch (RuntimeException | LinkageError ignored) {
        }
        return !Iris.query(Iris.SHADOW);
    }

    private static boolean shaderPackActive() {
        try {
            if (OculusShaderCompat.isShaderPackActive()) return true;
        } catch (RuntimeException | LinkageError ignored) {
        }
        return Iris.query(Iris.PACK);
    }

    private static final class Iris {
        private record Api(Class<?> type, Object instance) {}

        private static final Api API = find();
        private static final Method SHADOW = method("isRenderingShadowPass");
        private static final Method PACK = method("isShaderPackInUse");

        private static Api find() {
            for (String name : new String[]{"net.irisshaders.iris.api.v0.IrisApi", "net.coderbot.iris.api.v0.IrisApi"}) {
                try {
                    Class<?> type = Class.forName(name);
                    Object instance = type.getMethod("getInstance").invoke(null);
                    if (instance != null) return new Api(type, instance);
                } catch (ReflectiveOperationException | RuntimeException | LinkageError ignored) {
                }
            }
            return null;
        }

        private static Method method(String name) {
            if (API == null) return null;
            try {
                return API.type().getMethod(name);
            } catch (ReflectiveOperationException | RuntimeException | LinkageError ignored) {
                return null;
            }
        }

        private static boolean query(Method method) {
            if (method == null) return false;
            try {
                return Boolean.TRUE.equals(method.invoke(API.instance()));
            } catch (ReflectiveOperationException | RuntimeException | LinkageError ignored) {
                return false;
            }
        }
    }

    public static void capture(PoseStack pose, Camera cam, Matrix4f projection) {
        capture(pose, cam, projection, Minecraft.getInstance().getFrameTime());
    }

    public static void capture(PoseStack pose, Camera cam, Matrix4f projection, float partialTick, LightTexture nativeLightmap) {
        capture(pose, cam, projection, partialTick);
    }

    public static void capture(PoseStack pose, Camera cam, Matrix4f projection, float partialTick) {
        if (!isActive()) return;

        world = Minecraft.getInstance().level;
        if (!captured || world == null) AaapEmitterLights.beginFrame(world);
        VIEW.set(pose.last().pose());
        PROJECTION.set(projection);
        camera = cam.getPosition();
        partial = Mth.clamp(partialTick, 0f, 1f);
        shaderPack = shaderPackActive();
        captured = world != null;
    }

    public static void invalidate() {
        AaapLightExtraBoost.reload();
        RenderSystem.recordRenderCall(() -> {
            captured = false;
            world = null;
            retry = 0;
            AaapEmitterLights.endFrame();
            release();
        });
    }

    public static void apply() {
        if (!captured || !isActive()) return;
        captured = false;
        try {
            render();
        } finally {
            AaapEmitterLights.endFrame();
        }
    }

    private static void render() {
        Minecraft minecraft = Minecraft.getInstance();
        ClientLevel level = minecraft.level;
        VFXConfig config = VFXConfig.get();
        if (level == null || level != world || !config.aaaLightEnabled) return;
        if (retry > 0) {
            retry--;
            return;
        }

        RenderTarget main = minecraft.getMainRenderTarget();
        int width = main.width;
        int height = main.height;
        int color = main.getColorTextureId();
        int depth = main.getDepthTextureId();
        int limit = Mth.clamp(config.aaaLightMaxCount, 0, 128);
        if (limit == 0 || width <= 0 || height <= 0 || color <= 0 || depth <= 0) return;

        List<Sample> lights = collect(level, width, height, limit);
        if (lights.isEmpty()) return;

        try (MemoryStack stack = MemoryStack.stackPush()) {
            GlState state = new GlState(stack);
            try {
                prepareState(width, height);
                ensureResources(width, height);
                GL30.glBindVertexArray(vao);
                GL30.glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, outputFbo);
                attach(color);
                try {
                    requireCompleteFramebuffer();
                    GL30.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, outputFbo);
                    GL30.glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, sceneFbo);
                    GL30.glBlitFramebuffer(0, 0, width, height, 0, 0, width, height,
                            GL11.GL_COLOR_BUFFER_BIT, GL11.GL_NEAREST);

                    GL30.glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, accumulationFbo);
                    GL30.glClearBufferfv(GL11.GL_COLOR, 0, stack.floats(0f, 0f, 0f, 0f));
                    GL30.glEnablei(GL11.GL_BLEND, 0);
                    state.setBlend(GL14.GL_FUNC_ADD, GL14.GL_MAX, GL11.GL_ONE, GL11.GL_ONE, GL11.GL_ONE, GL11.GL_ONE);
                    GL20.glUseProgram(light.id());
                    state.bind(0, depth);
                    state.bind(1, blockLightTex);
                    GL20.glUniform1i(light.depth(), 0);
                    GL20.glUniform1i(light.blockField(), 1);
                    GL20.glUniformMatrix4fv(light.inverseProjection(), false,
                            new Matrix4f(PROJECTION).invert().get(stack.mallocFloat(16)));
                    GL20.glUniformMatrix4fv(light.inverseView(), false,
                            new Matrix4f(VIEW).invert().get(stack.mallocFloat(16)));
                    drawLights(stack, level, lights, width, height);

                    if (GercNiagaraWaterSettings.enabled()
                            && !shaderPack
                            && !waterProgramFailed) {
                        try {
                            drawWater(
                                    stack,
                                    level,
                                    lights,
                                    depth,
                                    state
                            );
                        } catch (IOException | RuntimeException | LinkageError error) {
                            waterProgramFailed = true;

                            GercNiagaraWaterSettings.failed();

                            LogUtils.getLogger().error(
                                    "[GERC-Water] Local water reflection disabled",
                                    error
                            );
                        }
                    } else if (shaderPack) {
                        GercNiagaraWaterSettings.skipped(
                                "SHADERPACK_OWNER"
                        );
                    }


                    GL30.glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, outputFbo);
                    GL30.glDisablei(GL11.GL_BLEND, 0);
                    GL30.glColorMaski(0, true, true, true, false);
                    GL20.glUseProgram(composite.id());
                    state.bind(0, accumulationTex);
                    state.bind(1, sceneTex);
                    GL20.glUniform1i(composite.accumulation(), 0);
                    GL20.glUniform1i(composite.scene(), 1);
                    GL20.glUniform1i(composite.mode(), shaderPack ? SHADER_PACK : CLASSIC);
                    GL11.glDrawArrays(GL11.GL_TRIANGLES, 0, 3);
                } finally {
                    GL30.glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, outputFbo);
                    attach(0);
                }
            } finally {
                state.restore();
            }
        } catch (IOException | RuntimeException ex) {
            LogUtils.getLogger().warn("GenshinERC scene point light pass failed", ex);
            release();
            retry = 200;
        }
    }

    private static void prepareState(int width, int height) {
        GL11.glViewport(0, 0, width, height);
        GL11.glDisable(GL11.GL_DEPTH_TEST);
        GL11.glDisable(GL11.GL_STENCIL_TEST);
        GL11.glDisable(GL11.GL_SCISSOR_TEST);
        GL11.glDisable(GL11.GL_CULL_FACE);
        GL11.glDisable(GL30.GL_FRAMEBUFFER_SRGB);
        GL30.glColorMaski(0, true, true, true, true);
        GL15.glBindBuffer(GL21.GL_PIXEL_UNPACK_BUFFER, 0);
        GL11.glPixelStorei(GL11.GL_UNPACK_ALIGNMENT, 1);
        GL11.glPixelStorei(GL11.GL_UNPACK_ROW_LENGTH, 0);
        GL11.glPixelStorei(GL11.GL_UNPACK_SKIP_ROWS, 0);
        GL11.glPixelStorei(GL11.GL_UNPACK_SKIP_PIXELS, 0);
    }

    private static List<Sample> collect(ClientLevel level, int width, int height, int limit) {
        var sources = new ArrayList<AaapLightRegistry.Light>();
        ReactionClientAaapLightVisuals.collect(sources, level, camera, partial);
        AaapEmitterLights.collect(level, camera, partial, sources);
        java.util.Set<AaapLightRegistry.Light> dynamic =
                java.util.Collections.newSetFromMap(
                        new java.util.IdentityHashMap<>()
                );

        AaapTransientLights.collect(
                level,
                partial,
                sources,
                dynamic
        );
        sources.addAll(AaapLightRegistry.all());

        float daylight = daylight(level);
        var block = new BlockPos.MutableBlockPos();
        var result = new ArrayList<Sample>(sources.size());
        for (var source : sources) {
            if (!Float.isFinite(source.intensity()) || source.intensity() <= 0.0001f
                    || !Float.isFinite(source.radius()) || source.radius() <= 0.05f
                    || !Float.isFinite(source.r()) || !Float.isFinite(source.g()) || !Float.isFinite(source.b())) continue;

            double x = source.x() - camera.x;
            double y = source.y() - camera.y;
            double z = source.z() - camera.z;
            double distanceSquared = x * x + y * y + z * z;
            if (!Double.isFinite(distanceSquared) || distanceSquared > 112 * 112) continue;

            float radius = Math.min(24f, source.radius());
            var view = VIEW.transformPosition((float) x, (float) y, (float) z, new Vector3f());
            int[] bounds = screenBounds(view, radius, width, height);
            if (bounds == null) continue;

            float r = Mth.clamp(source.r(), 0f, 1f);
            float g = Mth.clamp(source.g(), 0f, 1f);
            float b = Mth.clamp(source.b(), 0f, 1f);
            if (Math.max(r, Math.max(g, b)) <= 0.0001f) continue;

            float ambient = skyEnvironment(level, source, daylight, block);
            float intensity = source.intensity() * Mth.lerp(ambient, 1.00f, 0.54f);
            float inner = Float.isFinite(source.innerRadius())
                    ? Mth.clamp(source.innerRadius(), 0f, radius * 0.40f) : 0f;
            double importance = Math.log1p(intensity) * radius * radius / Math.max(distanceSquared, 1.0);
            float scattering =
                    dynamic.contains(source)
                            ? GercLocalAirScattering.evaluate(
                                    shaderPack,
                                    distanceSquared,
                                    ambient,
                                    level.getRainLevel(partial)
                            )
                            : 0f;

            result.add(
                    new Sample(
                            view,
                            new Vec3(
                                    source.x(),
                                    source.y(),
                                    source.z()
                            ),
                            radius,
                            inner,
                            r * intensity,
                            g * intensity,
                            b * intensity,
                            importance,
                            bounds,
                            scattering,
                            dynamic.contains(source)
                    )
            );
        }

        if (result.size() <= limit) return result;
        result.sort(Comparator.comparingDouble(Sample::importance).reversed()
                .thenComparingDouble(sample -> sample.at().x)
                .thenComparingDouble(sample -> sample.at().y)
                .thenComparingDouble(sample -> sample.at().z));
        return result.subList(0, limit);
    }

    private static float daylight(ClientLevel level) {
        if (!level.dimensionType().hasSkyLight()) return 0f;
        float sun = Mth.cos(level.getTimeOfDay(partial) * 6.2831855f);
        float time = Mth.clamp(sun * 1.25f + 0.34f, 0f, 1f);
        float daylight = 0.055f + 0.945f * time * time * (3f - 2f * time);
        return daylight * (1f - 0.37f * level.getRainLevel(partial))
                * (1f - 0.20f * level.getThunderLevel(partial));
    }

    private static float skyEnvironment(ClientLevel level, AaapLightRegistry.Light light, float daylight,
                                        BlockPos.MutableBlockPos block) {
        if (daylight <= 0f) return 0f;
        double x = light.x() - 0.5;
        double y = light.y() - 0.5;
        double z = light.z() - 0.5;
        int ix = Mth.floor(x);
        int iy = Mth.floor(y);
        int iz = Mth.floor(z);
        float fx = (float) (x - ix);
        float fy = (float) (y - iy);
        float fz = (float) (z - iz);
        float ambient = 0f;

        for (int i = 0; i < 8; i++) {
            int dx = i & 1;
            int dy = i >> 1 & 1;
            int dz = i >> 2 & 1;
            block.set(ix + dx, iy + dy, iz + dz);
            float sky = level.getBrightness(LightLayer.SKY, block) / 15f;
            ambient += sky * sky * (dx == 0 ? 1f - fx : fx) * (dy == 0 ? 1f - fy : fy)
                    * (dz == 0 ? 1f - fz : fz);
        }
        return Mth.clamp(ambient * daylight, 0f, 1f);
    }

    private static int[] screenBounds(Vector3f position, float radius, int width, int height) {
        float depth = -position.z;
        if (depth + radius <= 0.025f) return null;

        float near = depth - radius;
        if (near <= 0.10f) return new int[]{0, 0, width, height};

        float centerX = PROJECTION.m00() * position.x / depth - PROJECTION.m20();
        float centerY = PROJECTION.m11() * position.y / depth - PROJECTION.m21();
        float extentX = Math.abs(PROJECTION.m00()) * radius / near * (1f + Math.abs(position.x) / depth);
        float extentY = Math.abs(PROJECTION.m11()) * radius / near * (1f + Math.abs(position.y) / depth);

        int left = Math.max(0, (int) Math.floor((centerX - extentX + 1f) * width * 0.5f) - 2);
        int right = Math.min(width, (int) Math.ceil((centerX + extentX + 1f) * width * 0.5f) + 2);
        int bottom = Math.max(0, (int) Math.floor((centerY - extentY + 1f) * height * 0.5f) - 2);
        int top = Math.min(height, (int) Math.ceil((centerY + extentY + 1f) * height * 0.5f) + 2);
        return right > left && top > bottom ? new int[]{left, bottom, right, top} : null;
    }

    private static void drawLights(
            MemoryStack stack,
            ClientLevel level,
            List<Sample> lights,
            int width,
            int height
    ) {
        var bounds = stack.mallocFloat(BATCH * 4);
        var positions = stack.mallocFloat(BATCH * 4);
        var powers = stack.mallocFloat(BATCH * 4);
        var cores = stack.mallocFloat(BATCH);
        var grids = stack.mallocFloat(BATCH * 4);
        var field = stack.malloc(FIELD_WIDTH * FIELD_HEIGHT);

        var block = new BlockPos.MutableBlockPos();

        BLOCK_CACHE.clear();
        BLOCK_CACHE.defaultReturnValue((byte) -1);

        GercPointLightOcclusion.beginFrame();

        GL13.glActiveTexture(GL13.GL_TEXTURE1);
        GL11.glBindTexture(GL11.GL_TEXTURE_2D, blockLightTex);

        float pixelX = 2f / width;
        float pixelY = 2f / height;

        for (int start = 0; start < lights.size(); start += BATCH) {
            int count = Math.min(
                    BATCH,
                    lights.size() - start
            );

            bounds.clear();
            positions.clear();
            powers.clear();
            cores.clear();
            grids.clear();
            field.clear();

            for (int i = 0; i < count; i++) {
                Sample sample = lights.get(start + i);

                int[] box = sample.bounds();

                bounds.put(box[0] * pixelX - 1f)
                        .put(box[1] * pixelY - 1f)
                        .put(box[2] * pixelX - 1f)
                        .put(box[3] * pixelY - 1f);

                positions.put(sample.at().x)
                        .put(sample.at().y)
                        .put(sample.at().z)
                        .put(sample.radius());

                powers.put(sample.r())
                        .put(sample.g())
                        .put(sample.b())
                        .put(sample.scattering());

                cores.put(sample.inner());

                Vec3 at = sample.worldAt();

                int step = Math.max(
                        1,
                        Mth.ceil(
                                (sample.radius() + 0.5f) / GRID_HALF
                        )
                );

                int baseX = Mth.floor(at.x) - GRID_HALF * step;
                int baseY = Mth.floor(at.y) - GRID_HALF * step;
                int baseZ = Mth.floor(at.z) - GRID_HALF * step;

                writeBlockField(
                        level,
                        field,
                        block,
                        baseX,
                        baseY,
                        baseZ,
                        step
                );

                float inverseStep = 1f / step;

                grids.put((float) (at.x - baseX - 0.5) * inverseStep)
                        .put((float) (at.y - baseY - 0.5) * inverseStep)
                        .put((float) (at.z - baseZ - 0.5) * inverseStep)
                        .put(inverseStep);

                GercPointLightOcclusion.upload(
                        level,
                        at,
                        sample.radius(),
                        i
                );
            }

            GL11.glTexSubImage2D(
                    GL11.GL_TEXTURE_2D,
                    0,
                    0,
                    0,
                    FIELD_WIDTH,
                    count * GRID_EDGE,
                    GL11.GL_RED,
                    GL11.GL_UNSIGNED_BYTE,
                    field.flip()
            );

            GL20.glUniform4fv(light.bounds(), bounds.flip());
            GL20.glUniform4fv(light.position(), positions.flip());
            GL20.glUniform4fv(light.power(), powers.flip());
            GL20.glUniform1fv(light.core(), cores.flip());
            GL20.glUniform4fv(light.grid(), grids.flip());

            GL31.glDrawArraysInstanced(
                    GL11.GL_TRIANGLE_STRIP,
                    0,
                    4,
                    count
            );
        }
    }

    private static boolean writeBlockField(ClientLevel level, ByteBuffer field, BlockPos.MutableBlockPos block,
                                           int baseX, int baseY, int baseZ, int step) {
        boolean lit = false;
        for (int y = 0; y < GRID_EDGE; y++) {
            int by = baseY + y * step;
            for (int z = 0; z < GRID_EDGE; z++) {
                int bz = baseZ + z * step;
                for (int x = 0; x < GRID_EDGE; x++) {
                    int bx = baseX + x * step;
                    long key = BlockPos.asLong(bx, by, bz);
                    byte value = BLOCK_CACHE.get(key);
                    if (value < 0) {
                        block.set(bx, by, bz);
                        value = (byte) level.getBrightness(LightLayer.BLOCK, block);
                        BLOCK_CACHE.put(key, value);
                    }
                    lit |= value > 0;
                    field.put((byte) (value * 17));
                }
            }
        }
        return lit;
    }

    private static void ensureResources(int width, int height) throws IOException {
        if (light == null) {
            int id = program("bounds.vsh", "irradiance.fsh");
            light = new LightProgram(id, uniform(id, "DepthSampler"), uniform(id, "BlockLightField"),
                    uniform(id, "InverseProjection"), uniform(id, "InverseView"), uniform(id, "LightBounds[0]"),
                    uniform(id, "LightPosition[0]"), uniform(id, "LightPower[0]"), uniform(id, "InnerRadius[0]"),
                    uniform(id, "BlockGrid[0]"));
        }

        if (composite == null) {
            int id = program("screen.vsh", "composite.fsh");
            composite = new CompositeProgram(id, uniform(id, "LightSampler"), uniform(id, "SceneSampler"),
                    uniform(id, "Mode"));
        }

        if (vao == 0) vao = GL30.glGenVertexArrays();
        if (accumulationFbo == 0) accumulationFbo = GL30.glGenFramebuffers();
        if (sceneFbo == 0) sceneFbo = GL30.glGenFramebuffers();
        if (outputFbo == 0) outputFbo = GL30.glGenFramebuffers();
        if (accumulationTex == 0) accumulationTex = GL11.glGenTextures();
        if (sceneTex == 0) sceneTex = GL11.glGenTextures();

        GL13.glActiveTexture(GL13.GL_TEXTURE0);
        if (blockLightTex == 0) {
            blockLightTex = GL11.glGenTextures();

            bindTextureForAllocation(
                    blockLightTex,
                    GL11.GL_LINEAR
            );

            GL11.glTexImage2D(
                    GL11.GL_TEXTURE_2D,
                    0,
                    GL30.GL_R8,
                    GercPointLightOcclusion.WIDTH,
                    GercPointLightOcclusion.HEIGHT,
                    0,
                    GL11.GL_RED,
                    GL11.GL_UNSIGNED_BYTE,
                    (ByteBuffer) null
            );
        }
        if (width == bufferWidth && height == bufferHeight) return;

        allocateTarget(accumulationFbo, accumulationTex, width, height);
        allocateTarget(sceneFbo, sceneTex, width, height);
        bufferWidth = width;
        bufferHeight = height;
    }

    private static void bindTextureForAllocation(int texture, int filter) {
        GL11.glBindTexture(GL11.GL_TEXTURE_2D, texture);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, filter);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, filter);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_S, GL12.GL_CLAMP_TO_EDGE);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_T, GL12.GL_CLAMP_TO_EDGE);
    }

    private static void allocateTarget(int framebuffer, int texture, int width, int height) {
        bindTextureForAllocation(texture, GL11.GL_NEAREST);
        GL11.glTexImage2D(GL11.GL_TEXTURE_2D, 0, GL30.GL_RGBA16F, width, height, 0,
                GL11.GL_RGBA, GL11.GL_FLOAT, (ByteBuffer) null);
        GL30.glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, framebuffer);
        attach(texture);
        requireCompleteFramebuffer();
    }

    private static void attach(int texture) {
        GL30.glFramebufferTexture2D(GL30.GL_DRAW_FRAMEBUFFER, GL30.GL_COLOR_ATTACHMENT0,
                GL11.GL_TEXTURE_2D, texture, 0);
    }

    private static void requireCompleteFramebuffer() {
        int status = GL30.glCheckFramebufferStatus(GL30.GL_DRAW_FRAMEBUFFER);
        if (status != GL30.GL_FRAMEBUFFER_COMPLETE) throw new IllegalStateException("Framebuffer status " + status);
    }

    private static int uniform(int id, String name) {
        return GL20.glGetUniformLocation(id, name);
    }

    private static int program(String vertexFile, String fragmentFile) throws IOException {
        String vertexSource = source(vertexFile);
        String fragmentSource = source(fragmentFile);
        int vertex = 0;
        int fragment = 0;
        int program = 0;
        boolean linked = false;

        try {
            vertex = compile(GL20.GL_VERTEX_SHADER, vertexSource);
            fragment = compile(GL20.GL_FRAGMENT_SHADER, fragmentSource);
            program = GL20.glCreateProgram();
            GL20.glAttachShader(program, vertex);
            GL20.glAttachShader(program, fragment);
            GL30.glBindFragDataLocation(program, 0, "fragmentColor");
            GL20.glLinkProgram(program);
            if (GL20.glGetProgrami(program, GL20.GL_LINK_STATUS) == GL11.GL_FALSE) {
                throw new IllegalStateException(vertexFile + " / " + fragmentFile + "\n" + GL20.glGetProgramInfoLog(program));
            }
            linked = true;
            return program;
        } finally {
            if (vertex != 0) GL20.glDeleteShader(vertex);
            if (fragment != 0) GL20.glDeleteShader(fragment);
            if (!linked && program != 0) GL20.glDeleteProgram(program);
        }
    }

    private static String source(String name) throws IOException {
        var id = new ResourceLocation("genshinerc", "shaders/gerc_point_light/" + name);
        try (var stream = Minecraft.getInstance().getResourceManager().getResourceOrThrow(id).open()) {
            return new String(stream.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    private static int compile(int type, String source) {
        int id = GL20.glCreateShader(type);
        GL20.glShaderSource(id, source);
        GL20.glCompileShader(id);
        if (GL20.glGetShaderi(id, GL20.GL_COMPILE_STATUS) == GL11.GL_FALSE) {
            String message = GL20.glGetShaderInfoLog(id);
            GL20.glDeleteShader(id);
            throw new IllegalStateException(message);
        }
        return id;
    }

    private static void drawWater(
            MemoryStack stack,
            ClientLevel level,
            List<Sample> lights,
            int depth,
            GlState state
    ) throws IOException {
        Minecraft mc = Minecraft.getInstance();

        if (mc.player == null
                || mc.gameRenderer.getMainCamera().getFluidInCamera()
                != net.minecraft.world.level.material.FogType.NONE) {
            GercNiagaraWaterSettings.skipped(
                    "CAMERA_SUBMERGED"
            );

            return;
        }

        List<Sample> selected = new ArrayList<>();

        for (Sample sample : lights) {
            if (sample.niagara()
                    && sample.radius() > 0.05f) {
                selected.add(sample);
            }
        }

        if (selected.isEmpty()) {
            GercNiagaraWaterSettings.skipped(
                    "NO_NIAGARA_LIGHT"
            );

            return;
        }

        selected.sort(
                Comparator.comparingDouble(
                        Sample::importance
                ).reversed()
        );

        int maximum = Math.min(
                WATER_LIGHTS,
                GercNiagaraWaterSettings.maximumLights()
        );

        if (selected.size() > maximum) {
            selected = selected.subList(
                    0,
                    maximum
            );
        }

        List<GercNiagaraWaterSurfaceGeometry.LightBounds> bounds =
                new ArrayList<>(selected.size());

        for (Sample sample : selected) {
            bounds.add(
                    new GercNiagaraWaterSurfaceGeometry.LightBounds(
                            sample.worldAt(),
                            sample.radius()
                    )
            );
        }

        var patches =
                GercNiagaraWaterSurfaceGeometry.collect(
                        level,
                        camera,
                        bounds
                );

        if (patches.isEmpty()) {
            GercNiagaraWaterSettings.skipped(
                    "NO_WATER_SURFACE"
            );

            return;
        }

        if (waterProgram == 0) {
            waterProgram = program(
                    "water_receiver.vsh",
                    "water_reflection.fsh"
            );
        }

        GL20.glUseProgram(waterProgram);

        state.bind(
                0,
                depth
        );

        GL20.glUniform1i(
                uniform(waterProgram, "DepthSampler"),
                0
        );

        GL20.glUniformMatrix4fv(
                uniform(waterProgram, "WaterView"),
                false,
                VIEW.get(
                        stack.mallocFloat(16)
                )
        );

        GL20.glUniformMatrix4fv(
                uniform(waterProgram, "WaterProjection"),
                false,
                PROJECTION.get(
                        stack.mallocFloat(16)
                )
        );

        GL20.glUniformMatrix4fv(
                uniform(waterProgram, "InverseProjection"),
                false,
                new Matrix4f(PROJECTION)
                        .invert()
                        .get(stack.mallocFloat(16))
        );

        GL20.glUniform3f(
                uniform(waterProgram, "CameraPhase"),
                (float) (camera.x % 4096.0),
                (float) (camera.y % 4096.0),
                (float) (camera.z % 4096.0)
        );

        float time = (
                level.getGameTime() % 72000L
                        + partial
        ) / 20f;

        GL20.glUniform1f(
                uniform(waterProgram, "WaterTime"),
                time
        );

        GL20.glUniform1f(
                uniform(waterProgram, "Rain"),
                level.getRainLevel(partial)
        );

        GL20.glUniform1f(
                uniform(waterProgram, "SpecularStrength"),
                GercNiagaraWaterSettings.strength()
        );

        GL20.glUniform1f(
                uniform(waterProgram, "ReflectionStrength"),
                GercNiagaraWaterSettings.reflectionStrength()
        );

        GL20.glUniform1f(
                uniform(waterProgram, "Roughness"),
                GercNiagaraWaterSettings.roughness()
        );

        GL20.glUniform1f(
                uniform(waterProgram, "WaveAmplitude"),
                GercNiagaraWaterSettings.waveAmplitude()
        );

        GL20.glUniform1f(
                uniform(waterProgram, "WaveSpeed"),
                GercNiagaraWaterSettings.waveSpeed()
        );

        GL20.glUniform1f(
                uniform(waterProgram, "DepthTolerance"),
                GercNiagaraWaterSettings.depthTolerance()
        );

        GL20.glUniform1f(
                uniform(waterProgram, "MaximumDistance"),
                GercNiagaraWaterSettings.distance()
        );

        GL20.glUniform1i(
                uniform(waterProgram, "DebugMode"),
                GercNiagaraWaterSettings.debugMode()
        );

        GL20.glUniform1i(
                uniform(waterProgram, "WaterLightCount"),
                selected.size()
        );

        var positions =
                stack.mallocFloat(WATER_LIGHTS * 4);

        var powers =
                stack.mallocFloat(WATER_LIGHTS * 4);

        for (Sample sample : selected) {
            positions.put(sample.at().x)
                    .put(sample.at().y)
                    .put(sample.at().z)
                    .put(sample.radius());

            float sourceRadius = Mth.clamp(
                    sample.radius() * 0.07f,
                    0.055f,
                    0.45f
            );

            powers.put(sample.r())
                    .put(sample.g())
                    .put(sample.b())
                    .put(sourceRadius);
        }

        GL20.glUniform4fv(
                uniform(waterProgram, "WaterLightPosition[0]"),
                positions.flip()
        );

        GL20.glUniform4fv(
                uniform(waterProgram, "WaterLightPower[0]"),
                powers.flip()
        );

        var blocks =
                stack.mallocFloat(WATER_BATCH * 4);

        var heights =
                stack.mallocFloat(WATER_BATCH * 4);

        int drawCount = 0;

        for (int start = 0;
             start < patches.size();
             start += WATER_BATCH) {
            int count = Math.min(
                    WATER_BATCH,
                    patches.size() - start
            );

            blocks.clear();
            heights.clear();

            for (int i = 0; i < count; i++) {
                var patch = patches.get(
                        start + i
                );

                blocks.put(
                                (float) (patch.x() - camera.x)
                        )
                        .put(
                                (float) (patch.y() - camera.y)
                        )
                        .put(
                                (float) (patch.z() - camera.z)
                        )
                        .put(
                                patch.source() ? 1f : 0f
                        );

                heights.put(patch.h00())
                        .put(patch.h10())
                        .put(patch.h01())
                        .put(patch.h11());
            }

            GL20.glUniform4fv(
                    uniform(waterProgram, "WaterBlocks[0]"),
                    blocks.flip()
            );

            GL20.glUniform4fv(
                    uniform(waterProgram, "WaterHeights[0]"),
                    heights.flip()
            );

            GL31.glDrawArraysInstanced(
                    GL11.GL_TRIANGLES,
                    0,
                    6,
                    count
            );

            drawCount++;
        }

        GercNiagaraWaterSettings.rendered(
                selected.size(),
                patches.size(),
                drawCount
        );
    }

    public static void resetWaterProgram() {
        if (!RenderSystem.isOnRenderThread()) {
            RenderSystem.recordRenderCall(
                    AaapLightRenderer::resetWaterProgram
            );

            return;
        }

        if (waterProgram != 0) {
            GL20.glDeleteProgram(waterProgram);
            waterProgram = 0;
        }

        waterProgramFailed = false;
    }

    private static void release() {
        resetWaterProgram();
        if (light != null) GL20.glDeleteProgram(light.id());
        if (composite != null) GL20.glDeleteProgram(composite.id());
        if (vao != 0) GL30.glDeleteVertexArrays(vao);
        if (accumulationFbo != 0) GL30.glDeleteFramebuffers(accumulationFbo);
        if (sceneFbo != 0) GL30.glDeleteFramebuffers(sceneFbo);
        if (outputFbo != 0) GL30.glDeleteFramebuffers(outputFbo);
        if (accumulationTex != 0) GL11.glDeleteTextures(accumulationTex);
        if (sceneTex != 0) GL11.glDeleteTextures(sceneTex);
        if (blockLightTex != 0) GL11.glDeleteTextures(blockLightTex);

        light = null;
        composite = null;
        vao = accumulationFbo = sceneFbo = outputFbo = accumulationTex = sceneTex = blockLightTex = 0;
        bufferWidth = bufferHeight = 0;
        BLOCK_CACHE.clear();
    }

    private static final class GlState {
        private static final int[] CAPS = {
                GL11.GL_DEPTH_TEST, GL11.GL_STENCIL_TEST, GL11.GL_SCISSOR_TEST, GL11.GL_CULL_FACE, GL30.GL_FRAMEBUFFER_SRGB
        };

        private final boolean[] capabilities = new boolean[CAPS.length];
        private final int[] viewport = new int[4];
        private final boolean[] mask = new boolean[4];
        private final int[] textures = new int[2];
        private final int[] samplers = new int[2];
        private final int draw = GL11.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING);
        private final int read = GL11.glGetInteger(GL30.GL_READ_FRAMEBUFFER_BINDING);
        private final int program = GL11.glGetInteger(GL20.GL_CURRENT_PROGRAM);
        private final int vao = GL11.glGetInteger(GL30.GL_VERTEX_ARRAY_BINDING);
        private final int unit = GL11.glGetInteger(GL13.GL_ACTIVE_TEXTURE);
        private final int unpackBuffer = GL11.glGetInteger(GL21.GL_PIXEL_UNPACK_BUFFER_BINDING);
        private final int unpackAlignment = GL11.glGetInteger(GL11.GL_UNPACK_ALIGNMENT);
        private final int unpackRowLength = GL11.glGetInteger(GL11.GL_UNPACK_ROW_LENGTH);
        private final int unpackSkipRows = GL11.glGetInteger(GL11.GL_UNPACK_SKIP_ROWS);
        private final int unpackSkipPixels = GL11.glGetInteger(GL11.GL_UNPACK_SKIP_PIXELS);
        private final boolean blend = GL30.glIsEnabledi(GL11.GL_BLEND, 0);
        private final boolean blendCore = GL.getCapabilities().OpenGL40;
        private final boolean blendArb = GL.getCapabilities().GL_ARB_draw_buffers_blend;
        private final boolean samplerObjects = GL.getCapabilities().OpenGL33 || GL.getCapabilities().GL_ARB_sampler_objects;
        private final int srcRgb = readBlend(GL14.GL_BLEND_SRC_RGB);
        private final int dstRgb = readBlend(GL14.GL_BLEND_DST_RGB);
        private final int srcAlpha = readBlend(GL14.GL_BLEND_SRC_ALPHA);
        private final int dstAlpha = readBlend(GL14.GL_BLEND_DST_ALPHA);
        private final int equationRgb = readBlend(GL20.GL_BLEND_EQUATION_RGB);
        private final int equationAlpha = readBlend(GL20.GL_BLEND_EQUATION_ALPHA);

        GlState(MemoryStack stack) {
            for (int i = 0; i < CAPS.length; i++) capabilities[i] = GL11.glIsEnabled(CAPS[i]);
            var rect = stack.mallocInt(4);
            var flags = stack.malloc(4);
            GL11.glGetIntegerv(GL11.GL_VIEWPORT, rect);
            GL11.glGetBooleanv(GL11.GL_COLOR_WRITEMASK, flags);
            for (int i = 0; i < 4; i++) {
                viewport[i] = rect.get(i);
                mask[i] = flags.get(i) != 0;
            }
            for (int i = 0; i < textures.length; i++) {
                GL13.glActiveTexture(GL13.GL_TEXTURE0 + i);
                textures[i] = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
                if (samplerObjects) samplers[i] = GL11.glGetInteger(GL33.GL_SAMPLER_BINDING);
            }
            GL13.glActiveTexture(unit);
        }

        private int readBlend(int name) {
            return blendCore || blendArb ? GL30.glGetIntegeri(name, 0) : GL11.glGetInteger(name);
        }

        void setBlend(int rgb, int alpha, int sourceRgb, int destinationRgb, int sourceAlpha, int destinationAlpha) {
            if (blendCore) {
                GL40.glBlendEquationSeparatei(0, rgb, alpha);
                GL40.glBlendFuncSeparatei(0, sourceRgb, destinationRgb, sourceAlpha, destinationAlpha);
            } else if (blendArb) {
                ARBDrawBuffersBlend.glBlendEquationSeparateiARB(0, rgb, alpha);
                ARBDrawBuffersBlend.glBlendFuncSeparateiARB(0, sourceRgb, destinationRgb, sourceAlpha, destinationAlpha);
            } else {
                GL20.glBlendEquationSeparate(rgb, alpha);
                GL14.glBlendFuncSeparate(sourceRgb, destinationRgb, sourceAlpha, destinationAlpha);
            }
        }

        void bind(int slot, int texture) {
            GL13.glActiveTexture(GL13.GL_TEXTURE0 + slot);
            if (samplerObjects) GL33.glBindSampler(slot, 0);
            GL11.glBindTexture(GL11.GL_TEXTURE_2D, texture);
        }

        void restore() {
            for (int i = 0; i < textures.length; i++) {
                GL13.glActiveTexture(GL13.GL_TEXTURE0 + i);
                GL11.glBindTexture(GL11.GL_TEXTURE_2D, textures[i]);
                if (samplerObjects) GL33.glBindSampler(i, samplers[i]);
            }
            GL13.glActiveTexture(unit);
            GL15.glBindBuffer(GL21.GL_PIXEL_UNPACK_BUFFER, unpackBuffer);
            GL11.glPixelStorei(GL11.GL_UNPACK_ALIGNMENT, unpackAlignment);
            GL11.glPixelStorei(GL11.GL_UNPACK_ROW_LENGTH, unpackRowLength);
            GL11.glPixelStorei(GL11.GL_UNPACK_SKIP_ROWS, unpackSkipRows);
            GL11.glPixelStorei(GL11.GL_UNPACK_SKIP_PIXELS, unpackSkipPixels);
            GL30.glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, draw);
            GL30.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, read);
            GL20.glUseProgram(program);
            GL30.glBindVertexArray(vao);
            GL11.glViewport(viewport[0], viewport[1], viewport[2], viewport[3]);
            GL30.glColorMaski(0, mask[0], mask[1], mask[2], mask[3]);
            setBlend(equationRgb, equationAlpha, srcRgb, dstRgb, srcAlpha, dstAlpha);
            if (blend) GL30.glEnablei(GL11.GL_BLEND, 0);
            else GL30.glDisablei(GL11.GL_BLEND, 0);
            for (int i = 0; i < CAPS.length; i++) {
                if (capabilities[i]) GL11.glEnable(CAPS[i]);
                else GL11.glDisable(CAPS[i]);
            }
        }
    }
}
