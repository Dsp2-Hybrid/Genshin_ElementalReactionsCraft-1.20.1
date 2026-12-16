package com.dsp2.genshinerc.mixin.mods.client.lumenfx;

import com.mojang.logging.LogUtils;
import net.minecraft.resources.FileToIdConverter;
import org.slf4j.Logger;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

import java.util.List;

@Pseudo
@Mixin(
        targets = "com.kltyton.lumenfx.client.resource.EffectResources",
        remap = false
)
public abstract class MixinLumenEffectResourceFilter {

    @Shadow(remap = false)
    @Final
    private static FileToIdConverter LUMEN_EFKEFC_FILES;

    @Shadow(remap = false)
    @Final
    private static FileToIdConverter AAA_EFKEFC_FILES;

    @Shadow(remap = false)
    @Final
    private static FileToIdConverter LUMEN_EFK_FILES;

    @Shadow(remap = false)
    @Final
    private static FileToIdConverter AAA_EFK_FILES;

    @Unique
    private static final Logger genshinerc$resourceFilterLogger = LogUtils.getLogger();

    @Redirect(
            method = "prepare(Lnet/minecraft/server/packs/resources/ResourceManager;Lnet/minecraft/util/profiling/ProfilerFiller;)Lcom/kltyton/lumenfx/client/resource/EffectResources$Prepared;",
            at = @At(
                    value = "INVOKE",
                    target = "Ljava/util/List;of(Ljava/lang/Object;Ljava/lang/Object;Ljava/lang/Object;Ljava/lang/Object;)Ljava/util/List;",
                    remap = false
            ),
            require = 1,
            remap = false
    )
    private List<?> genshinerc$isolateAaaEffekseerSources(
            Object first,
            Object second,
            Object third,
            Object fourth
    ) {
        if (first == LUMEN_EFKEFC_FILES
                && second == AAA_EFKEFC_FILES
                && third == LUMEN_EFK_FILES
                && fourth == AAA_EFK_FILES) {

            genshinerc$resourceFilterLogger.info(
                    "[GERC-LumenFX] AAA resource isolation active: excluded effeks/*.efkefc and effeks/*.efk from LumenFX discovery"
            );

            return List.of(first, third);
        }

        return List.of(first, second, third, fourth);
    }
}
