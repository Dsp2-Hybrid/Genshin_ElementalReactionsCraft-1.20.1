package com.dsp2.genshinerc.mixin.core.reaction;

import com.dsp2.genshinerc.common.core.reaction.DendroCoreEntity;
import com.dsp2.genshinerc.common.network.packet.reaction.ReactionVisualPacket;
import com.dsp2.genshinerc.common.network.packet.reaction.ReactionVisualPacket.Kind;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(value = DendroCoreEntity.class, remap = false)
public abstract class MixinDendroCoreLightLifecycle {
    @WrapOperation(method = "*", remap = false, require = 0, at = @At(value = "INVOKE",
            target = "Lcom/dsp2/genshinerc/common/core/reaction/ReactionVFX;flash(Lnet/minecraft/server/level/ServerLevel;Lcom/dsp2/genshinerc/common/network/handler/reaction/ReactionVisualPacket$Kind;Lnet/minecraft/world/phys/Vec3;I)V",
            remap = false))
    private void genshinerc$addCoreIdToReaction(ServerLevel level, Kind kind, Vec3 at, int color, Operation<Void> original) {
        genshinerc$sendCoreFlash(level, kind, at, color, original);
    }

    @WrapOperation(method = "*", remap = false, require = 0, at = @At(value = "INVOKE",
            target = "Lcom/dsp2/genshinerc/common/network/handler/reaction/ReactionVisualPacket;flash(Lnet/minecraft/server/level/ServerLevel;Lcom/dsp2/genshinerc/common/network/handler/reaction/ReactionVisualPacket$Kind;Lnet/minecraft/world/phys/Vec3;I)V",
            remap = false))
    private void genshinerc$addCoreIdToPacket(ServerLevel level, Kind kind, Vec3 at, int color, Operation<Void> original) {
        genshinerc$sendCoreFlash(level, kind, at, color, original);
    }

    @Unique
    private void genshinerc$sendCoreFlash(ServerLevel level, Kind kind, Vec3 at, int color, Operation<Void> original) {
        if (kind == Kind.BLOOM || kind == Kind.BURGEON || kind == Kind.HYPERBLOOM) {
            DendroCoreEntity core = (DendroCoreEntity) (Object) this;
            ReactionVisualPacket.flashFromCore(level, kind, at, color, core.getId());
        } else {
            original.call(level, kind, at, color);
        }
    }
}
