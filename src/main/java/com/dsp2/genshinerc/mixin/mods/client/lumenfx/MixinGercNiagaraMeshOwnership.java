package com.dsp2.genshinerc.mixin.mods.client.lumenfx;

import com.dsp2.genshinerc.client.render.vfx.lumenfx.post.gpu.GercNiagaraGpuOwners;
import com.kltyton.lumenfx.client.render.niagara.gpu.NiagaraGpuMeshCollector;
import com.kltyton.lumenfx.client.render.niagara.gpu.NiagaraGpuMeshDraw;
import com.kltyton.lumenfx.client.render.niagara.gpu.NiagaraGpuMeshFrame;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.List;

@Mixin(
        value = NiagaraGpuMeshCollector.class,
        remap = false
)
public abstract class MixinGercNiagaraMeshOwnership {

    @Unique
    private Object genshinerc$currentTask;

    @Inject(
            method = "prepare(Lcom/kltyton/lumenfx/gpu/LumenCommandEncoder;Ljava/util/List;Lcom/kltyton/lumenfx/client/render/mesh/scene/MeshScenePrograms;Lcom/kltyton/lumenfx/client/render/mesh/scene/MeshSceneView;Lcom/kltyton/lumenfx/client/render/niagara/gpu/NiagaraGpuView;)Ljava/util/List;",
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
            method = "prepare(Lcom/kltyton/lumenfx/gpu/LumenCommandEncoder;Ljava/util/List;Lcom/kltyton/lumenfx/client/render/mesh/scene/MeshScenePrograms;Lcom/kltyton/lumenfx/client/render/mesh/scene/MeshSceneView;Lcom/kltyton/lumenfx/client/render/niagara/gpu/NiagaraGpuView;)Ljava/util/List;",
            at = @At(
                    value = "INVOKE",
                    target = "Lcom/kltyton/lumenfx/client/render/niagara/gpu/NiagaraGpuMeshCollector$Task;draw()Lcom/kltyton/lumenfx/client/render/niagara/gpu/NiagaraGpuMeshDraw;",
                    remap = false
            ),
            require = 0,
            remap = false
    )
    private NiagaraGpuMeshDraw genshinerc$rememberTask(
            NiagaraGpuMeshCollector.Task task
    ) {
        genshinerc$currentTask = task;

        return task.draw();
    }

    @Redirect(
            method = "prepare(Lcom/kltyton/lumenfx/gpu/LumenCommandEncoder;Ljava/util/List;Lcom/kltyton/lumenfx/client/render/mesh/scene/MeshScenePrograms;Lcom/kltyton/lumenfx/client/render/mesh/scene/MeshSceneView;Lcom/kltyton/lumenfx/client/render/niagara/gpu/NiagaraGpuView;)Ljava/util/List;",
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

        if (value instanceof NiagaraGpuMeshFrame) {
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
            method = "prepare(Lcom/kltyton/lumenfx/gpu/LumenCommandEncoder;Ljava/util/List;Lcom/kltyton/lumenfx/client/render/mesh/scene/MeshScenePrograms;Lcom/kltyton/lumenfx/client/render/mesh/scene/MeshSceneView;Lcom/kltyton/lumenfx/client/render/niagara/gpu/NiagaraGpuView;)Ljava/util/List;",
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
