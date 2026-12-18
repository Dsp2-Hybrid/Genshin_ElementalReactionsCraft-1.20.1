package com.dsp2.genshinerc.client.render.vfx.lumenfx;

public final class GercNiagaraApprovedBundles {

    public static final String GENERATOR =
            "GERC_APPROVED_BUNDLES_V1";

    private GercNiagaraApprovedBundles() {
    }

    public static void register() {
        GercNiagaraAbiRegistry.registerAudited(
                new net.minecraft.resources.ResourceLocation("genshinerc", "effects/ns_gerc_astral_accents_mc"), false,
                "niagara_64fa4732c30ff126899147948c7844f2e9ec6bc642314f31b597f326fa643a41",
                "niagara_cff9276d03251c17f6a86f6fb03616729079d2b2c1565d55c3d27505e410d533",
                "niagara_dc91500670058582891f0fbee8d0cb7c132469ee2a7570e7953f597823aee0a9");
        GercNiagaraAbiRegistry.registerAudited(
                new net.minecraft.resources.ResourceLocation("genshinerc", "effects/ns_gerc_astral_mc"), false,
                "niagara_1535e3d8007498e9cd646f3441d909cd7d8132af9827ebdcc5766ace1db67b65",
                "niagara_20a4ad9b8683203b2a80da3e0c74fef7ae2e4d9a37b8b5ec6ae780d132820274",
                "niagara_592ce149bcc52f1335f8c08f1a3c469857770d4a0cf7d55e072524fba96c5ab2");
    }
}
