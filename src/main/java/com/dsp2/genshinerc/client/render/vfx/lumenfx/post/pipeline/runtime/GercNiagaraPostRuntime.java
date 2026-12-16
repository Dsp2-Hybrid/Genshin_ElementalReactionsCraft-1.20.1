package com.dsp2.genshinerc.client.render.vfx.lumenfx.post.pipeline.runtime;

import com.dsp2.genshinerc.client.render.vfx.lumenfx.post.GercEffectPostProfiles;
import com.dsp2.genshinerc.client.render.vfx.lumenfx.post.GercNiagaraDrawProfile;
import com.dsp2.genshinerc.client.render.vfx.lumenfx.post.GercNiagaraPostScope;
import com.dsp2.genshinerc.client.render.vfx.lumenfx.post.GercNiagaraStyle;
import com.dsp2.genshinerc.client.render.vfx.lumenfx.post.pipeline.api.GercNiagaraPostChain;
import com.mojang.logging.LogUtils;
import org.slf4j.Logger;

public final class GercNiagaraPostRuntime {
    private static final Logger LOGGER = LogUtils.getLogger();

    private static long executions;
    private static long stylePasses;
    private static long bloomPasses;
    private static long failures;
    private static long restrictedBlooms;
    private static String last = "IDLE";

    private GercNiagaraPostRuntime() {
    }

    public static boolean execute(
            GercNiagaraDrawProfile draw,
            int before,
            int scene,
            int width,
            int height,
            boolean allowStyle,
            boolean allowBloom,
            Runnable bloom
    ) {
        if (draw == null || draw.chain() == null) {
            return false;
        }

        boolean submitted = false;
        StringBuilder order = new StringBuilder();

        try {
            for (var pass : draw.chain().passes()) {
                if (pass.kind() == GercNiagaraPostChain.Kind.BLOOM) {
                    if (!allowBloom || !draw.bloomEnabled()) {
                        restrictedBlooms++;
                        order.append("B- ");
                        continue;
                    }

                    bloom.run();

                    submitted = true;
                    bloomPasses++;
                    order.append("B ");

                    continue;
                }

                if (!allowStyle || pass.style().neutral()) {
                    order.append("S- ");
                    continue;
                }

                long previous = GercNiagaraStyle.completedFrames();

                GercNiagaraDrawProfile local =
                        new GercNiagaraDrawProfile(
                                false,
                                GercEffectPostProfiles.builtin(),
                                pass.style(),
                                null
                        );

                try (GercNiagaraPostScope ignored =
                             GercNiagaraPostScope.open(local, null)) {

                    GercNiagaraStyle.process(
                            before,
                            scene,
                            width,
                            height
                    );
                }

                if (GercNiagaraStyle.completedFrames() != previous) {
                    submitted = true;
                    stylePasses++;
                    order.append("S ");
                } else {
                    order.append("S! ");

                    if (GercNiagaraStyle.processingFailed()) {
                        failures++;
                        break;
                    }
                }
            }

            executions++;
            last = order.toString().trim();

            return submitted;
        } catch (RuntimeException | LinkageError error) {
            failures++;
            last = "FAILED";

            if (failures <= 3L) {
                LOGGER.error(
                        "[GERC-Niagara-Pipeline] Ordered execution failed",
                        error
                );
            }

            return submitted;
        }
    }

    public static String status() {
        return "executions=" + executions
                + " styles=" + stylePasses
                + " blooms=" + bloomPasses
                + " restrictedBlooms=" + restrictedBlooms
                + " failures=" + failures
                + " last=[" + last + "]";
    }
}
