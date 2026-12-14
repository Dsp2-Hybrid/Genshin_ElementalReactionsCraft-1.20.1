package com.dsp2.genshinerc.mixin.mods.client.lumenfx;

import com.kltyton.lumenfx.client.resource.shader.NiagaraEmitterShaderAbi;
import com.kltyton.lumenfx.client.resource.shader.PreparedNiagaraDrawShaders;
import com.kltyton.lumenfx.client.resource.shader.PreparedNiagaraGaussianSplatShaders;
import com.kltyton.lumenfx.client.resource.shader.PreparedNiagaraIdShaders;
import com.kltyton.lumenfx.client.resource.shader.PreparedNiagaraShaders;
import com.kltyton.lumenfx.client.resource.shader.PreparedNiagaraSortShaders;
import com.kltyton.lumenfx.client.resource.shader.PreparedNiagaraStatelessShaders;
import com.mojang.logging.LogUtils;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.loading.FMLEnvironment;
import net.minecraftforge.fml.loading.FMLPaths;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

@Pseudo
@Mixin(
        targets = "com.kltyton.lumenfx.client.render.niagara.gpu.NiagaraGpuPrograms",
        remap = false
)
public abstract class MixinNiagaraGpuPrograms {
    @Unique
    private static final String genshinerc$ue55Head =
            "1cb68541789532f7681c7a2497f3df40206d2992";

    @Unique
    private static final String genshinerc$utilityHead =
            "2f66b3f91297f7ad9261f18a70c836fa5472d645";

    @Unique
    private static final String genshinerc$electric =
            "niagara_95f27aa3a3677235558a56e63d05990ffa8c04d67aecab6345ed99ad009827fe";

    @Unique
    private static final String genshinerc$fire =
            "niagara_b8e7f04d5713826c969a706be9f978d8a4440ebf6706bf7e42db56e94c7fe660";

    @Unique
    private static final String genshinerc$ribbon =
            "niagara_e3cf90e7ef1d5dc7cc18444e92c6be65441575db451f2c74fccdc09faf91e3c8";

    @Unique
    private static boolean genshinerc$deny(String reason) {
        LogUtils.getLogger().warn(
                "[GERC-LFX-ABI-V3] REJECTED: {}",
                reason
        );

        return false;
    }

    @Unique
    private static boolean genshinerc$knownEmitter(
            ResourceLocation id
    ) {
        if (id == null) {
            return false;
        }

        if (!"genshinerc".equals(id.getNamespace())) {
            return false;
        }

        String path = id.getPath();

        return genshinerc$electric.equals(path) ||
                genshinerc$fire.equals(path) ||
                genshinerc$ribbon.equals(path);
    }

    @Unique
    private static boolean genshinerc$verifyEmitterSet(
            Map<ResourceLocation, PreparedNiagaraShaders> prepared,
            String utilityHead
    ) {
        if (prepared == null || prepared.isEmpty()) {
            return genshinerc$deny(
                    "Prepared emitter map is empty"
            );
        }

        int localCount = 0;

        boolean electric = false;
        boolean fire = false;
        boolean ribbon = false;

        for (Map.Entry<ResourceLocation, PreparedNiagaraShaders> entry :
                prepared.entrySet()) {
            ResourceLocation id = entry.getKey();

            PreparedNiagaraShaders shader = entry.getValue();

            if (id == null || shader == null) {
                return genshinerc$deny(
                        "Null emitter key or prepared shader"
                );
            }

            String head = shader.engineHead();

            LogUtils.getLogger().info(
                    "[GERC-LFX-ABI-V3] Pipeline={} HEAD={}",
                    id,
                    head
            );

            if (head == null) {
                return genshinerc$deny(
                        "Missing engine HEAD for " + id
                );
            }

            if (NiagaraEmitterShaderAbi.matchesUtility(
                    head,
                    utilityHead
            )) {
                continue;
            }

            if (!genshinerc$ue55Head.equals(head)) {
                return genshinerc$deny(
                        "Unknown nonstandard emitter revision: " +
                                id + " / " + head
                );
            }

            if (!genshinerc$knownEmitter(id)) {
                return genshinerc$deny(
                        "Emitter not in the audited compatibility allowlist: " + id
                );
            }

            localCount++;

            String path = id.getPath();

            if (genshinerc$electric.equals(path)) {
                electric = true;
            }

            if (genshinerc$fire.equals(path)) {
                fire = true;
            }

            if (genshinerc$ribbon.equals(path)) {
                ribbon = true;
            }
        }

        LogUtils.getLogger().info(
                "[GERC-LFX-ABI-V3] LocalCount={} Electric={} Fire={} Ribbon={}",
                localCount,
                electric,
                fire,
                ribbon
        );

        if (localCount != 3 ||
                !electric ||
                !fire ||
                !ribbon) {
            return genshinerc$deny(
                    "Expected all three audited Niagara emitters"
            );
        }

        return true;
    }

    @Redirect(
            method = "<init>(" +
                    "Ljava/util/Map;" +
                    "Lcom/kltyton/lumenfx/client/resource/shader/PreparedNiagaraDrawShaders;" +
                    "Lcom/kltyton/lumenfx/client/resource/shader/PreparedNiagaraSortShaders;" +
                    "Lcom/kltyton/lumenfx/client/resource/shader/PreparedNiagaraIdShaders;" +
                    "Lcom/kltyton/lumenfx/client/resource/shader/PreparedNiagaraStatelessShaders;" +
                    "Lcom/kltyton/lumenfx/client/resource/shader/PreparedNiagaraGaussianSplatShaders;" +
                    ")V",
            at = @At(
                    value = "INVOKE",
                    target = "Lcom/kltyton/lumenfx/client/resource/shader/NiagaraEmitterShaderAbi;matchesUtility(Ljava/lang/String;Ljava/lang/String;)Z",
                    ordinal = 1,
                    remap = false
            ),
            require = 1,
            expect = 1,
            allow = 1,
            remap = false
    )
    private boolean genshinerc$verifyUe55ShaderCompatibility(
            String emitterHead,
            String utilityHead,
            Map<ResourceLocation, PreparedNiagaraShaders> prepared,
            PreparedNiagaraDrawShaders drawShaders,
            PreparedNiagaraSortShaders sortShaders,
            PreparedNiagaraIdShaders idShaders,
            PreparedNiagaraStatelessShaders statelessShaders,
            PreparedNiagaraGaussianSplatShaders gaussianSplatShaders
    ) {
        LogUtils.getLogger().info(
                "[GERC-LFX-ABI-V3] INTERCEPTED emitter={} utility={} mapSize={} production={}",
                emitterHead,
                utilityHead,
                prepared == null ? -1 : prepared.size(),
                FMLEnvironment.production
        );

        boolean original = NiagaraEmitterShaderAbi.matchesUtility(
                emitterHead,
                utilityHead
        );

        if (original) {
            LogUtils.getLogger().info(
                    "[GERC-LFX-ABI-V3] Original ABI accepted"
            );

            return true;
        }

        if (FMLEnvironment.production) {
            LogUtils.getLogger().info(
                    "[GERC-LFX-ABI-V3] Production compatibility evaluation"
            );
        } else {
            LogUtils.getLogger().info(
                    "[GERC-LFX-ABI-V3] Development compatibility evaluation"
            );
        }

        if (!genshinerc$ue55Head.equals(emitterHead)) {
            return genshinerc$deny(
                    "Unexpected emitter revision: " + emitterHead
            );
        }

        if (!genshinerc$utilityHead.equals(utilityHead)) {
            return genshinerc$deny(
                    "Unexpected utility revision: " + utilityHead
            );
        }

        if (drawShaders == null ||
                sortShaders == null ||
                idShaders == null) {
            return genshinerc$deny(
                    "Required utility shader bundles are missing"
            );
        }

        if (!utilityHead.equals(drawShaders.engineHead()) ||
                !utilityHead.equals(sortShaders.engineHead()) ||
                !utilityHead.equals(idShaders.engineHead())) {
            return genshinerc$deny(
                    "Utility shader bundles do not share one revision"
            );
        }

        var container = ModList.get()
                .getModContainerById("lumenfx");

        if (container.isEmpty()) {
            return genshinerc$deny(
                    "LumenFX is not loaded"
            );
        }

        String version = container.get()
                .getModInfo()
                .getVersion()
                .toString();

        LogUtils.getLogger().info(
                "[GERC-LFX-ABI-V3] Actual LumenFX version={}",
                version
        );

        if (!"0.4.1+hotfix2".equals(version)) {
            return genshinerc$deny(
                    "Unexpected LumenFX version: " + version
            );
        }

        if (!FMLEnvironment.production) {
            Path marker = FMLPaths.CONFIGDIR.get()
                    .resolve("genshinerc-lumenfx-ue55-preview.enabled")
                    .toAbsolutePath()
                    .normalize();

            LogUtils.getLogger().info(
                    "[GERC-LFX-ABI-V3] Development marker={} exists={}",
                    marker,
                    Files.isRegularFile(marker)
            );

            try {
                if (!Files.isRegularFile(marker)) {
                    return genshinerc$deny(
                            "Preview marker missing"
                    );
                }

                String value = Files.readString(marker).trim();

                if (!genshinerc$ue55Head.equals(value)) {
                    return genshinerc$deny(
                            "Preview marker does not match the audited revision"
                    );
                }
            } catch (Exception error) {
                return genshinerc$deny(
                        "Cannot read preview marker: " + error
                );
            }
        } else {
            LogUtils.getLogger().info(
                    "[GERC-LFX-ABI-V3] Using restricted production emitter allowlist"
            );
        }

        if (!genshinerc$verifyEmitterSet(
                prepared,
                utilityHead
        )) {
            return false;
        }

        LogUtils.getLogger().warn(
                "[GERC-LFX-ABI-V3] AUDITED UE55 COMPATIBILITY ACCEPTED emitter={} utility={}",
                emitterHead,
                utilityHead
        );

        return true;
    }
}
