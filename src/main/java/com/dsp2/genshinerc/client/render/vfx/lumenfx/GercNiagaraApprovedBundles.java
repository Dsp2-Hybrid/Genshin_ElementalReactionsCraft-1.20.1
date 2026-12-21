package com.dsp2.genshinerc.client.render.vfx.lumenfx;

@SuppressWarnings({"deprecation", "removal"})
public final class GercNiagaraApprovedBundles {

    public static final String GENERATOR = "GERC_APPROVED_BUNDLES_V1";

    private GercNiagaraApprovedBundles() {
    }

    public static void register() {
        GercNiagaraAbiRegistry.registerAudited(
                new net.minecraft.resources.ResourceLocation("genshinerc", "effects/ns_gerc_astral_accents_mc"),
                false,
                "niagara_64fa4732c30ff126899147948c7844f2e9ec6bc642314f31b597f326fa643a41",
                "niagara_cff9276d03251c17f6a86f6fb03616729079d2b2c1565d55c3d27505e410d533",
                "niagara_dc91500670058582891f0fbee8d0cb7c132469ee2a7570e7953f597823aee0a9"
        );
        GercNiagaraAbiRegistry.registerAudited(
                new net.minecraft.resources.ResourceLocation("genshinerc", "effects/ns_gerc_astral_mc"),
                false,
                "niagara_1535e3d8007498e9cd646f3441d909cd7d8132af9827ebdcc5766ace1db67b65",
                "niagara_20a4ad9b8683203b2a80da3e0c74fef7ae2e4d9a37b8b5ec6ae780d132820274",
                "niagara_592ce149bcc52f1335f8c08f1a3c469857770d4a0cf7d55e072524fba96c5ab2"
        );
        GercNiagaraAbiRegistry.registerAudited(
                new net.minecraft.resources.ResourceLocation("genshinerc", "effects/ns_gerc_vesperbloom_accents_mc"),
                false,
                "niagara_1409bc2152c5e9ab2dc5930ff36b0fa0866944fdb9e78f79325075c5df2eb7f1",
                "niagara_141b8e0f3b576ccd6b9d4f255003d03bdd0b063bd130ce67627c81e2775ded37",
                "niagara_b2961691a85a0eea8715b382cd370b6c21576e9d5f427a7a26598bc4fbd258d9"
        );
        GercNiagaraAbiRegistry.registerAudited(
                new net.minecraft.resources.ResourceLocation("genshinerc", "effects/ns_gerc_vesperbloom_mc"),
                false,
                "niagara_2ca3226510d34b5be0d748e44ff08dbcccd79a9dc185ee7b8fede95a12946282",
                "niagara_ddcda8336bc607b635a66c418bf7b1ec6c39fb715b9e5d4370b10d0b5983204d",
                "niagara_f5cc4be192c315e8a9e1b2d104b70a5764e1b6a0281707f0c4cd985136236b9c"
        );
    }
}
