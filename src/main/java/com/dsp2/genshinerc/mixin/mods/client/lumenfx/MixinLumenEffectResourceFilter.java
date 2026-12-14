package com.dsp2.genshinerc.mixin.mods.client.lumenfx;

import com.kltyton.lumenfx.client.resource.EffectResources;
import com.mojang.logging.LogUtils;
import net.minecraft.resources.FileToIdConverter;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import org.slf4j.Logger;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

@Mixin(value = EffectResources.class, remap = false)
public abstract class MixinLumenEffectResourceFilter {

    @Unique
    private static final Logger genshinerc$logger =
            LogUtils.getLogger();

    @Unique
    private static final Set<String> genshinerc$aaaOwned =
            Set.of(
                    "efn:effeks/breakout.efkefc",
                    "efn:effeks/breakout_b.efkefc",
                    "efn:effeks/charging.efkefc",
                    "efn:effeks/claw.efkefc",
                    "efn:effeks/dirt1.efkefc",
                    "efn:effeks/dirt2.efkefc",
                    "efn:effeks/disorder.efkefc",
                    "efn:effeks/dragon_flash.efkefc",
                    "efn:effeks/falchion.efkefc",
                    "efn:effeks/fireworks.efkefc",
                    "efn:effeks/fireworks2.efkefc",
                    "efn:effeks/flame.efkefc",
                    "efn:effeks/flame2.efkefc",
                    "efn:effeks/rock1.efkefc",
                    "efn:effeks/rock2.efkefc",
                    "efn:effeks/sculk.efkefc",
                    "genshinerc:effeks/hit_fire_c01.efkefc"
            );

    @Redirect(
            method = "prepare(Lnet/minecraft/server/packs/resources/ResourceManager;Lnet/minecraft/util/profiling/ProfilerFiller;)Lcom/kltyton/lumenfx/client/resource/EffectResources$Prepared;",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/resources/FileToIdConverter;listMatchingResources(Lnet/minecraft/server/packs/resources/ResourceManager;)Ljava/util/Map;",
                    ordinal = 2,
                    remap = false
            ),
            require = 0,
            remap = false
    )
    private Map<ResourceLocation, Resource> genshinerc$filterAaaResources(
            FileToIdConverter converter,
            ResourceManager manager
    ) {
        Map<ResourceLocation, Resource> original =
                converter.listMatchingResources(manager);

        if (original.isEmpty()) {
            return original;
        }

        Map<ResourceLocation, Resource> filtered = null;

        int removed = 0;

        for (ResourceLocation location : original.keySet()) {
            if (!genshinerc$aaaOwned.contains(
                    location.toString()
            )) {
                continue;
            }

            if (filtered == null) {
                filtered = new LinkedHashMap<>(original);
            }

            filtered.remove(location);

            removed++;
        }

        if (removed > 0) {
            genshinerc$logger.info(
                    "[GERC-LumenFX] Delegated {} known Effekseer resources exclusively to AAA Particles",
                    removed
            );
        }

        return filtered == null
                ? original
                : filtered;
    }
}
