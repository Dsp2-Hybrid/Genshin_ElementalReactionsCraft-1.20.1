package com.dsp2.genshinerc.client.render.vfx.lumenfx.post.gpu;

import com.kltyton.lumenfx.effect.render.TranslucencyPass;
import com.kltyton.lumenfx.gpu.texture.LumenRenderTarget;

public interface GercNiagaraLayerAccess {

    TranslucencyPass genshinerc$stageOf(
            LumenRenderTarget target
    );

    boolean genshinerc$transmissionClear();
}
