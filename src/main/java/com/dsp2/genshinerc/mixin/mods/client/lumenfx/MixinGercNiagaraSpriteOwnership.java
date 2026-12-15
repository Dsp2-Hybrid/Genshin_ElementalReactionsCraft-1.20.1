package com.dsp2.genshinerc.mixin.mods.client.lumenfx;

import com.dsp2.genshinerc.client.render.vfx.lumenfx.post.gpu.GercNiagaraGpuOwners;
import com.kltyton.lumenfx.client.render.niagara.gpu.NiagaraGpuSpriteCollector;
import com.kltyton.lumenfx.client.render.niagara.gpu.NiagaraGpuSpriteDraw;
import com.kltyton.lumenfx.client.render.niagara.gpu.NiagaraGpuSpriteFrame;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.List;

@Mixin(
        value = NiagaraGpuSpriteCollector.class,
        remap = false
)
public abstract class MixinGercNiagaraSpriteOwnership {

    @Unique
    private Object genshinerc$currentTask;

    @Inject(
            method = "prepare(Lcom/kltyton/lumenfx/gpu/LumenCommandEncoder;Ljava/util/List;)Ljava/util/List;",
            at = @At("HEAD"),
            require = 0,
            remap = false
    )
    private void genshinerc$beginCollection(
            CallbackInfoReturnable<List<?>> cir
    ) {
        genshinerc$currentTask = null;
    }

    @Redirect(
            method = "prepare(Lcom/kltyton/lumenfx/gpu/LumenCommandEncoder;Ljava/util/List;)Ljava/util/List;",
            at = @At(
                    value = "INVOKE",
                    target = "Lcom/kltyton/lumenfx/client/render/niagara/gpu/NiagaraGpuSpriteCollector$Task;draw()Lcom/kltyton/lumenfx/client/render/niagara/gpu/NiagaraGpuSpriteDraw;",
                    remap = false
            ),
            require = 0,
            remap = false
    )
    private NiagaraGpuSpriteDraw genshinerc$rememberTask(
            NiagaraGpuSpriteCollector.Task task
    ) {
        genshinerc$currentTask = task;

        return task.draw();
    }

    @Redirect(
            method = "prepare(Lcom/kltyton/lumenfx/gpu/LumenCommandEncoder;Ljava/util/List;)Ljava/util/List;",
            at = @At(
                    value = "INVOKE",
                    target = "Ljava/util/List;add(Ljava/lang/Object;)Z",
                    remap = false
            ),
            require = 0,
            remap = false
    )
    private boolean genshinerc$bindFinalFrame(
            List<Object> output,
            Object value
    ) {
        boolean added = output.add(value);

        if (value instanceof NiagaraGpuSpriteFrame) {
            Object task = genshinerc$currentTask;

            genshinerc$currentTask = null;

            if (added && task != null) {
                GercNiagaraGpuOwners.transfer(
                        task,
                        value
                );
            }
        }

        return added;
    }

    @Inject(
            method = "prepare(Lcom/kltyton/lumenfx/gpu/LumenCommandEncoder;Ljava/util/List;)Ljava/util/List;",
            at = @At("RETURN"),
            require = 0,
            remap = false
    )
    private void genshinerc$endCollection(
            CallbackInfoReturnable<List<?>> cir
    ) {
        genshinerc$currentTask = null;
    }
}
