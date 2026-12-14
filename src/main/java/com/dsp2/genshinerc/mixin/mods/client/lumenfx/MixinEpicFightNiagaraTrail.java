package com.dsp2.genshinerc.mixin.mods.client.lumenfx;

import com.dsp2.genshinerc.client.render.vfx.lumenfx.GercNiagaraTrails;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import yesman.epicfight.api.client.animation.property.TrailInfo;
import yesman.epicfight.client.particle.AbstractTrailParticle;
import yesman.epicfight.world.capabilities.entitypatch.EntityPatch;

import java.util.List;

@Mixin(value = AbstractTrailParticle.class, remap = false)
public abstract class MixinEpicFightNiagaraTrail {

    @Shadow
    @Final
    protected EntityPatch<?> owner;

    @Shadow
    @Final
    protected TrailInfo trailInfo;

    @Shadow
    @Final
    protected List<?> trailEdges;

    @Shadow
    protected float startEdgeCorrection;

    @Shadow
    protected boolean shouldRemove;

    @Inject(
            method = "makeTrailEdges(Ljava/util/List;Ljava/util/List;Ljava/util/List;)V",
            at = @At("HEAD"),
            require = 1,
            remap = false
    )
    private void genshinerc$niagaraCurve(
            List<Vec3> startPositions,
            List<Vec3> endPositions,
            List<?> destination,
            CallbackInfo ci
    ) {
        if (destination != this.trailEdges || this.shouldRemove) {
            return;
        }

        if (this.owner == null || this.trailInfo == null) {
            return;
        }

        if (!(this.owner.getOriginal() instanceof LivingEntity living)) {
            return;
        }

        GercNiagaraTrails.acceptCurve(
                this,
                living,
                this.trailInfo,
                startPositions,
                endPositions,
                this.startEdgeCorrection,
                this.trailEdges.isEmpty()
        );
    }

    @Inject(
            method = "tick",
            at = @At("RETURN"),
            require = 0,
            remap = false
    )
    private void genshinerc$finishNiagaraTrail(
            CallbackInfo ci
    ) {
        if (this.shouldRemove) {
            GercNiagaraTrails.finish(this);
        }
    }
}