package com.dsp2.genshinerc.patch.compat;

import net.minecraftforge.fml.loading.FMLLoader;
import net.minecraftforge.fml.loading.LoadingModList;
import org.objectweb.asm.tree.ClassNode;
import org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;
import org.spongepowered.asm.service.MixinService;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Set;

public final class FrozenRenderMixinPlugin implements IMixinConfigPlugin {
    private IMixinConfigPlugin delegate;

    @Override
    public void onLoad(String mixinPackage) {
        try (var stream = getClass().getResourceAsStream("/genshinerc-frozen-mixin-delegate.txt")) {
            if (stream == null) return;
            String name = new String(stream.readAllBytes(), StandardCharsets.UTF_8).trim();
            if (name.isEmpty()) return;

            Class<?> type = MixinService.getService().getClassProvider().findClass(name, true);
            delegate = type.asSubclass(IMixinConfigPlugin.class).getDeclaredConstructor().newInstance();
            delegate.onLoad(mixinPackage);
        } catch (ReflectiveOperationException | IOException error) {
            throw new IllegalStateException("Cannot initialize the original genshinerc mixin plugin", error);
        }
    }

    @Override
    public boolean shouldApplyMixin(String target, String mixin) {
        if (target.startsWith("com.argorice.epicysm.")
                || target.startsWith("com.elfmcys.")
                || target.startsWith("software.bernie.geckolib.")) {
            if (!hasClassResource(target)) return false;
            if (mixin.endsWith(".MixinEpicYsmFrozenSurface") && !hasYsm()) return false;
        }
        return delegate == null || delegate.shouldApplyMixin(target, mixin);
    }

    private static boolean hasYsm() {
        LoadingModList mods = FMLLoader.getLoadingModList();
        if (mods != null && (mods.getModFileById("yes_steve_model") != null
                || mods.getModFileById("yesstevemodel") != null)) {
            return true;
        }
        return hasClassResource("com.elfmcys.yesstevemodel.YesSteveModel");
    }

    private static boolean hasClassResource(String binaryName) {
        String path = binaryName.replace('.', '/') + ".class";

        LoadingModList mods = FMLLoader.getLoadingModList();
        if (mods != null && mods.findResource(path) != null) return true;

        ClassLoader contextLoader = Thread.currentThread().getContextClassLoader();
        if (contextLoader != null && contextLoader.getResource(path) != null) return true;

        ClassLoader ownLoader = FrozenRenderMixinPlugin.class.getClassLoader();
        return ownLoader != null && ownLoader != contextLoader && ownLoader.getResource(path) != null;
    }

    @Override
    public String getRefMapperConfig() {
        return delegate == null ? null : delegate.getRefMapperConfig();
    }

    @Override
    public List<String> getMixins() {
        return delegate == null ? null : delegate.getMixins();
    }

    @Override
    public void acceptTargets(Set<String> ownTargets, Set<String> otherTargets) {
        if (delegate != null) delegate.acceptTargets(ownTargets, otherTargets);
    }

    @Override
    public void preApply(String target, ClassNode node, String mixin, IMixinInfo info) {
        if (delegate != null) delegate.preApply(target, node, mixin, info);
    }

    @Override
    public void postApply(String target, ClassNode node, String mixin, IMixinInfo info) {
        if (delegate != null) delegate.postApply(target, node, mixin, info);
    }
}
