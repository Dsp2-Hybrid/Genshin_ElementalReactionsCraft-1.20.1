package com.dsp2.genshinerc.client.render.vfx.lumenfx;

import com.dsp2.genshinerc.client.render.vfx.lumenfx.mesh.GercSlashSheet;
import com.dsp2.genshinerc.client.render.vfx.lumenfx.post.GercNiagaraStyle;
import com.dsp2.genshinerc.client.render.vfx.lumenfx.mesh.GercSweptMaterial;
import com.dsp2.genshinerc.client.render.vfx.lumenfx.post.GercShaderpackDetection;
import com.dsp2.genshinerc.client.render.vfx.manager.layer.GercVfxLayers;
import com.mojang.brigadier.arguments.FloatArgumentType;
import com.dsp2.genshinerc.client.render.vfx.lumenfx.post.pipeline.api.GercNiagaraPostApi;
import net.minecraft.client.Minecraft;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.ResourceLocationArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterClientCommandsEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.HashMap;
import java.util.Map;
import java.util.Objects;

@SuppressWarnings({"deprecation", "removal"})
@Mod.EventBusSubscriber(modid = "genshinerc", value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class GercSlashTrails {
    public enum Palette {
        ASTRAL, VESPER, ICE, FIRE, VOID, JADE, BLOOD, SPECTRAL, MOON, VOLT;

        boolean volume() { return this == VESPER || this == VOLT; }

        String id() {
            return name().toLowerCase(java.util.Locale.ROOT);
        }

        GercSweptMaterial.Profile material() {
            return this == ASTRAL || volume() ? null : GercSweptMaterial.find(id());
        }
    }

    public record Sheet(float base, float tip, int tint, Palette palette) {
        public Sheet(float base, float tip, int tint) {
            this(base, tip, tint, Palette.ASTRAL);
        }

        public Sheet {
            Objects.requireNonNull(palette);
            if (!Float.isFinite(base) || !Float.isFinite(tip) || base < -1f || tip > 3f || tip <= base) {
                throw new IllegalArgumentException("Invalid blade range");
            }
        }
    }

    private static final Sheet DEFAULT = new Sheet(0f, 1f, 0xFFFFFF);
    private static final Map<ResourceLocation, Sheet> WEAPONS = new HashMap<>();
    private static boolean all;
    private static boolean nativeRibbon;

    static boolean nativeRibbon() {
        return nativeRibbon && accents && GercNiagaraRegistry.trailMode() != GercNiagaraRegistry.TrailMode.OFF
                && ready(GercNiagaraRegistry.ASTRAL_NATIVE);
    }
    private static boolean accents = true;
    private static GercSweptMesh.Mode previous = GercSweptMesh.Mode.OFF;

    private GercSlashTrails() {}

    public static void register(ResourceLocation item, Sheet sheet) {
        WEAPONS.put(Objects.requireNonNull(item), Objects.requireNonNull(sheet));
    }

    public static Sheet resolve(ItemStack stack) {
        if (stack.isEmpty()) return null;
        return all ? selected : WEAPONS.get(ForgeRegistries.ITEMS.getKey(stack.getItem()));
    }

    static boolean ready(GercNiagaraRegistry.Effect effect) {
        return GercNiagaraAbiRegistry.lastAudit().accepted()
                && GercNiagaraAbiRegistry.bundles().containsKey(effect.source())
                && GercNiagaraRuntime.registered(effect);
    }

    static GercNiagaraRegistry.WeaponProfile companion(Sheet sheet) {
        if (sheet.palette() == Palette.VOLT) {
            return accents && ready(GercNiagaraRegistry.ELECTRIC_TRAIL) ? new GercNiagaraRegistry.WeaponProfile(
                    GercNiagaraRegistry.ELECTRIC_TRAIL, sheet.base(), sheet.tip()) : null;
        }
        if (sheet.palette() == Palette.VESPER) {
            return accents && vesperView.accents() && vesperReady() ? new GercNiagaraRegistry.WeaponProfile(
                    GercNiagaraRegistry.VESPER_ORBIT, sheet.base(), sheet.tip()) : null;
        }
        if (!accents || sheet.palette() != Palette.ASTRAL) return null;
        var effect = nativeRibbon() ? GercNiagaraRegistry.ASTRAL_NATIVE : GercNiagaraRegistry.ASTRAL_ACCENTS;
        return ready(effect)
                ? new GercNiagaraRegistry.WeaponProfile(effect, sheet.base(), sheet.tip()) : null;
    }

    private record State(boolean ef, boolean aaa, GercSweptMesh.Mode mesh,
                         GercNiagaraRegistry.TrailMode ue, GercNiagaraRegistry.WeaponProfile debug,
                         boolean every, boolean useAccents, boolean useNative, Sheet sheet,
                         GercSweptMesh.Mode previousMesh) {
        static State capture() {
            return new State(GercVfxLayers.nativeEnabled(), GercVfxLayers.aaaEnabled(), GercSweptMesh.mode(),
                    GercNiagaraRegistry.trailMode(), GercNiagaraRegistry.debugProfile(), all, accents,
                    nativeRibbon, selected, previous);
        }

        void apply() {
            GercSweptMesh.previewSheet(null);
            GercNiagaraTrails.clear();
            GercVfxLayers.set(GercVfxLayers.Layer.NATIVE, ef);
            GercVfxLayers.set(GercVfxLayers.Layer.AAA, aaa);
            GercNiagaraRegistry.setDebugProfile(debug);
            GercNiagaraRegistry.setTrailMode(ue);
            all = every;
            accents = useAccents;
            nativeRibbon = useNative;
            selected = sheet;
            previous = previousMesh;
            GercSweptMesh.setMode(mesh);
        }
    }

    private static Sheet selected = DEFAULT;
    private static State saved;

    private static int tell(String text, int result) {
        var player = Minecraft.getInstance().player;
        if (player != null) player.displayClientMessage(Component.literal("[GERC] " + text), false);
        return result;
    }

    private static Boolean externalPost;
    static void configureAstralPost(boolean pack) {
        if (externalPost != null && externalPost == pack) return;
        var pearl = GercNiagaraStyle.builder().exposure(pack ? .12f : -.39f)
                .contrast(1.035f).vibrance(.18f).chromatic(.17f).pulse(.036f, 2.3f);
        var glints = GercNiagaraStyle.builder().exposure(pack ? .17f : -.16f)
                .contrast(1.09f).vibrance(.24f).chromatic(.42f).pulse(.115f, 4.1f);
        GercNiagaraStyle.register(GercNiagaraRegistry.ASTRAL_NATIVE.source(), pearl);
        GercNiagaraStyle.register(GercNiagaraRegistry.ASTRAL_ACCENTS.source(), glints);
        var blade = GercNiagaraPostApi.chain().style(pearl)
                .bloom(pack ? .39f : .34f, .73f, 1.36f).build();
        var stars = GercNiagaraPostApi.chain().style(glints)
                .bloom(pack ? .55f : .67f, .58f, 1.61f).build();
        GercNiagaraPostApi.bind(GercNiagaraRegistry.ASTRAL_NATIVE,blade);
        GercNiagaraPostApi.bind(GercNiagaraRegistry.ASTRAL_ACCENTS,stars);
        externalPost = pack;
    }

    static boolean vesperReady() {
        return ready(GercNiagaraRegistry.VESPER_ORBIT);
    }

    public enum VesperView {
        FULL, BASE, RAW, SURFACE;
        public boolean accents() { return this==FULL || this==RAW; }
        public boolean bloom() { return this==FULL || this==BASE; }
    }
    private static VesperView vesperView=VesperView.FULL;
    public static VesperView vesperView() { return vesperView; }

    private static Boolean vesperPack;
    static void configureVesperPost(boolean pack) {
        if (vesperPack != null && vesperPack == pack) return;
        var body = GercNiagaraRegistry.VESPER;
        var satellites = GercNiagaraRegistry.VESPER_ORBIT;
        var pearl = GercNiagaraStyle.builder().exposure(pack ? .09f : -.28f)
                .contrast(1.045f).vibrance(.19f).chromatic(.12f).pulse(.032f, 2.35f);
        var glints = GercNiagaraStyle.builder().exposure(pack ? .12f : -.19f)
                .contrast(1.06f).vibrance(.24f).chromatic(.29f).pulse(.09f, 4.1f);
        var mist = GercNiagaraStyle.builder().exposure(pack ? -.04f : -.33f)
                .temperature(-.12f).vibrance(.23f).wave(.22f, 1.8f);
        var comets = GercNiagaraStyle.builder().exposure(pack ? .08f : -.14f)
                .chromatic(.25f).pulse(.12f, 3.6f).contrast(1.045f);
        GercNiagaraStyle.register(body.source(), pearl);
        GercNiagaraStyle.register(satellites.source(), glints);
        var blade = GercNiagaraPostApi.chain().style(pearl).bloom(pack ? .33f : .39f, .56f, 1.43f).build();
        var stars = GercNiagaraPostApi.chain().style(glints).bloom(pack ? .53f : .67f, .46f, 1.81f).build();
        var dust = GercNiagaraPostApi.chain().style(mist).bloom(pack ? .27f : .34f, .38f, 2.32f).build();
        var streaks = GercNiagaraPostApi.chain().style(comets).bloom(pack ? .38f : .49f, .53f, 1.32f).build();
        GercNiagaraPostApi.bind(body, blade);
        GercNiagaraPostApi.bind(satellites, stars);
        // Renderer slots come from the two UE exports, not a global batch index.
        for (var fx : java.util.List.of(body, satellites)) {
            int first = fx == body ? 1 : 0;
            var chains = java.util.List.of(stars, dust, streaks);
            for (int i = 0; i < chains.size(); ++i) {
                var fragment = new ResourceLocation(fx.source().getNamespace(),
                        "lumenfx/" + fx.source().getPath() + "/material_" + (first + i));
                GercNiagaraPostApi.bindRenderer(fx.source(), fragment, chains.get(i));
            }
        }
        vesperPack = pack;
    }

    private static int select(String id, Palette palette) {
        boolean volume = palette != null && palette.volume();
        if (volume && !GercSlashSheet.vesperAvailable()) return tell("立体刀光材质未加载，保留当前样式", 0);
        boolean full = id.equals("full");
        boolean niagara = id.equals("niagara") || palette == Palette.ASTRAL;
        boolean electric = id.equals("electric") || palette == Palette.VOLT;
        boolean registered = id.equals("registered");
        boolean sheet = palette != null || full || niagara || registered;
        var effect = electric ? GercNiagaraRegistry.ELECTRIC_TRAIL
                : niagara ? GercNiagaraRegistry.ASTRAL_NATIVE : GercNiagaraRegistry.ASTRAL_ACCENTS;
        if ((electric || niagara || id.equals("full")) && !ready(effect)) {
            return tell(effect.source() + " loaded=" + GercNiagaraRuntime.registered(effect) + " bundle=" + GercNiagaraAbiRegistry.bundles().containsKey(effect.source()) + " ABI=" + GercNiagaraAbiRegistry.lastAudit().reason() + "，保留当前样式", 0);
        }
        boolean registeredVolume = registered && GercSlashSheet.vesperAvailable()
                && WEAPONS.values().stream().anyMatch(value -> value.palette().volume());
        if (sheet && !niagara && !volume && !registeredVolume && !GercSlashSheet.available()) {
            return tell("连续面 Shader 未就绪，保留当前样式。请检查资源重载日志。", 0);
        }
        if (!volume && palette != null && palette != Palette.ASTRAL && palette.material() == null) {
            return tell("缺少材质预设：" + id, 0);
        }
        if (saved == null) saved = State.capture();
        vesperView=VesperView.FULL;
        var ue = electric || full || niagara || volume || registered ? GercNiagaraRegistry.TrailMode.DEBUG : GercNiagaraRegistry.TrailMode.OFF;
        var mesh = sheet ? GercSweptMesh.Mode.SHEET : GercSweptMesh.Mode.OFF;
        var debug = electric ? GercNiagaraRegistry.WeaponProfile.of(effect) : saved.debug();
        var surface = palette == null ? DEFAULT : new Sheet(0f, 1f, 0xFFFFFF, palette);
        new State(id.equals("ef"), id.equals("aaa"), mesh, ue, debug, !registered, full || niagara || volume || registered,
                niagara || registered, surface, saved.mesh()).apply();
        if (palette == Palette.VESPER) {
            configureVesperPost(GercShaderpackDetection.inspect().shaderpack());
            return tell("Vesper | R6 | " + (vesperReady() ? "弧线重建 + Niagara 环绕" : "EF · UE 截面回放，原生 Niagara 未启用")
                    + " | /gerctrail restore 恢复", 1);
        }
        return tell("刀光：" + id + " | /gerctrail restore 恢复切换前的图层", 1);
    }

    private static int restore() {
        if (saved == null) return tell("没有待恢复的刀光设置。", 0);
        vesperView=VesperView.FULL;
        saved.apply();
        saved = null;
        return tell("已恢复刀光图层。", 1);
    }

    private static int bind(ResourceLocation item, Palette palette, float base, float tip) {
        if (!ForgeRegistries.ITEMS.containsKey(item) || tip <= base) {
            return tell("请使用已注册物品，刀尖比例须大于刀根。", 0);
        }
        if (palette.volume() ? !GercSlashSheet.vesperAvailable() : !GercSlashSheet.available())
            return tell(palette.id() + " Shader 未就绪。", 0);
        register(item, new Sheet(base, tip, 0xFFFFFF, palette));
        select("registered", null);
        return tell(item + " → " + palette.id() + " [" + base + ", " + tip + "]", 1);
    }

    private static void registerStyles(RegisterClientCommandsEvent event) {
        var root = Commands.literal("gerctrail").executes(c -> status());
        var preview = Commands.literal("preview").executes(c -> preview(Palette.ASTRAL));
        var item = Commands.argument("entity", ResourceLocationArgument.id());
        for (Palette palette : Palette.values()) {
            root.then(Commands.literal(palette.id()).executes(c -> select(palette.id(), palette)));
            preview.then(Commands.literal(palette.id()).executes(c -> preview(palette)));
            item.then(Commands.literal(palette.id())
                    .executes(c -> bind(ResourceLocationArgument.getId(c, "entity"), palette, 0f, 1f))
                    .then(Commands.argument("base", FloatArgumentType.floatArg(-1, 2))
                            .then(Commands.argument("tip", FloatArgumentType.floatArg(0, 3))
                                    .executes(c -> bind(ResourceLocationArgument.getId(c, "entity"), palette,
                                            FloatArgumentType.getFloat(c, "base"), FloatArgumentType.getFloat(c, "tip"))))));
        }
        for (String id : new String[]{"ef", "aaa", "electric", "full", "niagara", "registered", "off"}) {
            root.then(Commands.literal(id).executes(c -> select(id, null)));
        }
        root.then(preview);
        root.then(Commands.literal("bind").then(item));
        root.then(Commands.literal("unbind").then(Commands.argument("entity", ResourceLocationArgument.id()).executes(c -> {
            var key = ResourceLocationArgument.getId(c, "entity");
            if (WEAPONS.remove(key) == null) return tell("没有该物品绑定：" + key, 0);
            if (!all && GercSweptMesh.mode() == GercSweptMesh.Mode.SHEET) GercSweptMesh.setMode(GercSweptMesh.Mode.SHEET);
            return tell("已解除绑定：" + key, 1);
        })));
        var view = Commands.literal("view");
        for (var stage:VesperView.values()) {
            view.then(Commands.literal(stage.name().toLowerCase(java.util.Locale.ROOT)).executes(c -> {
                boolean reset=vesperView.accents()!=stage.accents();
                vesperView=stage;
                if (reset) GercNiagaraTrails.clearVesperOrbit();
                return tell("Vesper R6 | " + stage + " | EF Bloom="+stage.bloom()+" | accents="+stage.accents(),1);
            }));
        }
        root.then(view);
        root.then(Commands.literal("trace").executes(c -> {
            GercSweptMesh.armVesperTrace();
            return tell("请在 10 秒内挥一次 Vesper。仅在本地日志记录最多 12 帧相对刀轨、视角投影和窗口尺寸。", 1);
        }));
        root.then(Commands.literal("status").executes(c -> status()));
        root.then(Commands.literal("restore").executes(c -> restore()));
        event.getDispatcher().register(root);
    }

    private static int preview(Palette palette) {
        if (palette.volume() ? !GercSlashSheet.vesperAvailable() : !GercSlashSheet.available())
            return tell(palette.id() + " Shader 未就绪。", 0);
        GercSweptMesh.previewSheet(new Sheet(0f, 1f, 0xFFFFFF, palette));
        return tell("独立预览：" + palette.id() + "（3 秒）", 1);
    }

    @SubscribeEvent
    public static void onLogout(net.minecraftforge.client.event.ClientPlayerNetworkEvent.LoggingOut event) {
        vesperView=VesperView.FULL;
        if (saved != null) saved.apply();
        saved = null;
    }

    private static int status() {
        GercShaderpackDetection.inspect();
        tell(GercVfxLayers.status() + " | " + GercShaderpackDetection.status(), 1);
        tell("Niagara | " + com.dsp2.genshinerc.client.render.vfx.lumenfx.post.GercNiagaraScenePolicy.particleLayerStatus(), 1);
        String palette = GercSweptMesh.mode() != GercSweptMesh.Mode.SHEET ? "-"
                : all ? selected.palette().id() : "registered";
        var player = Minecraft.getInstance().player;
        if (player != null) player.displayClientMessage(Component.literal("palette=" + palette + " shader=" + GercSlashSheet.available()
                + " vesperShader=" + GercSlashSheet.vesperAvailable() + " vesperNiaReady=" + vesperReady()
                + " vesperNiaTracks=" + GercNiagaraTrails.activeVesper()
                + " astralReady=" + nativeRibbon() + " | " + GercSweptMesh.status()
                + " all=" + all + " items=" + WEAPONS.size() + " accents=" + accents
                + " approved+loaded=" + ready(GercNiagaraRegistry.ASTRAL_ACCENTS)
                + " native=" + ready(GercNiagaraRegistry.ASTRAL_NATIVE)), false);
        if (palette.equals("vesper") || palette.equals("volt") || palette.equals("registered")) {
            tell("R6 | " + vesperView + " | EF Glow | " + com.dsp2.genshinerc.client.render.vfx.lumenfx.mesh.GercSweptGlow.status(), 1);
            if (!palette.equals("volt")) tell(com.dsp2.genshinerc.client.render.vfx.lumenfx.post.gpu.GercNiagaraRenderReceipts.vesperStatus(), 1);
        }
        return 1;
    }

    private static int enable(boolean debug) {
        if (saved != null) {
            saved.apply();
            saved = null;
        }
        if (GercSweptMesh.mode() != GercSweptMesh.Mode.SHEET) previous = GercSweptMesh.mode();
        nativeRibbon = false;
        selected = DEFAULT;
        all = debug;
        GercSweptMesh.setMode(GercSweptMesh.Mode.SHEET);
        return status();
    }

    @SubscribeEvent
    public static void commands(RegisterClientCommandsEvent event) {
        registerStyles(event);
        configureAstralPost(GercShaderpackDetection.inspect().shaderpack());
        GercNiagaraPostApi.bind(GercNiagaraRegistry.ELECTRIC_TRAIL, GercNiagaraPostApi.chain()
                .exposure(-.18f).bloom(.68f,.33f,1.40f).build());
        var root = Commands.literal("gercastral").executes(c -> status());
        root.then(Commands.literal("all").executes(c -> enable(true)));
        root.then(Commands.literal("native").executes(c -> {
            if (!ready(GercNiagaraRegistry.ASTRAL_NATIVE)
                    || GercNiagaraRegistry.trailMode() == GercNiagaraRegistry.TrailMode.OFF) {
                status();
                return 0;
            }
            enable(true);
            accents = true;
            nativeRibbon = true;
            return status();
        }));
        root.then(Commands.literal("registered").executes(c -> enable(false)));
        root.then(Commands.literal("preview").executes(c -> {
            GercSweptMesh.previewSheet(DEFAULT);
            return status();
        }));
        root.then(Commands.literal("bind").then(Commands.argument("entity", ResourceLocationArgument.id())
                .then(Commands.argument("base", FloatArgumentType.floatArg(-1, 2))
                .then(Commands.argument("tip", FloatArgumentType.floatArg(0, 3)).executes(c -> {
                    var item = ResourceLocationArgument.getId(c, "entity");
                    float base = FloatArgumentType.getFloat(c, "base");
                    float tip = FloatArgumentType.getFloat(c, "tip");
                    if (!ForgeRegistries.ITEMS.containsKey(item) || tip <= base) return 0;
                    register(item, new Sheet(base, tip, 0xFFFFFF));
                    return enable(false);
                })))));
        root.then(Commands.literal("accents").then(Commands.argument("enabled",
                com.mojang.brigadier.arguments.BoolArgumentType.bool()).executes(c -> {
            accents = com.mojang.brigadier.arguments.BoolArgumentType.getBool(c, "enabled");
            if (!accents) nativeRibbon = false;
            if (GercSweptMesh.mode() == GercSweptMesh.Mode.SHEET) GercNiagaraTrails.clear();
            return status();
        })));
        root.then(Commands.literal("off").executes(c -> {
            if (saved != null) return restore();
            nativeRibbon = false;
            GercSweptMesh.previewSheet(null);
            if (GercSweptMesh.mode() == GercSweptMesh.Mode.SHEET) GercSweptMesh.setMode(previous);
            return status();
        }));
        event.getDispatcher().register(root);
    }
}
