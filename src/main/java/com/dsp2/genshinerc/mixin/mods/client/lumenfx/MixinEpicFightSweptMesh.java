package com.dsp2.genshinerc.mixin.mods.client.lumenfx;

import com.dsp2.genshinerc.client.render.vfx.lumenfx.GercSweptMesh;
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
public abstract class MixinEpicFightSweptMesh {

    @Shadow
    @Final
    protected EntityPatch<?> owner;

    @Shadow
    @Final
    protected TrailInfo trailInfo;

    @Shadow
    @Final
    protected List<AbstractTrailParticle.TrailEdge> trailEdges;

    @Shadow
    protected boolean shouldRemove;

    @Shadow
    protected float startEdgeCorrection;

    @Inject(
            method = "makeTrailEdges(Ljava/util/List;Ljava/util/List;Ljava/util/List;)V",
            at = @At("RETURN"),
            require = 1,
            remap = false
    )
    private void genshinerc$captureSweptMesh(
            List<Vec3> starts,
            List<Vec3> ends,
            List<?> destination,
            CallbackInfo ci
    ) {
        if (this.shouldRemove
                || destination != this.trailEdges
                || this.trailInfo == null
                || this.owner == null) {
            return;
        }

        if (!(this.owner.getOriginal() instanceof LivingEntity living)) {
            return;
        }

        GercSweptMesh.capture(
                this,
                living,
                this.trailInfo,
                this.trailEdges,
                this.startEdgeCorrection
        );
    }
}