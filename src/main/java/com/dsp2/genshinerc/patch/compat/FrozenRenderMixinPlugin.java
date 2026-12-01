package com.dsp2.genshinerc.patch.compat;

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
        if (target.startsWith("com.argorice.epicysm.") || target.startsWith("com.elfmcys.")
                || target.startsWith("software.bernie.geckolib.")) {
            if (!hasClass(target)) return false;
            if (mixin.endsWith(".MixinEpicYsmFrozenSurface") && !hasClass("com.elfmcys.yesstevemodel.YesSteveModel")) {
                return false;
            }
        }
        return delegate == null || delegate.shouldApplyMixin(target, mixin);
    }

    private static boolean hasClass(String name) {
        try {
            return MixinService.getService().getBytecodeProvider().getClassNode(name, false) != null;
        } catch (ClassNotFoundException | IOException | LinkageError ignored) {
            return false;
        }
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
