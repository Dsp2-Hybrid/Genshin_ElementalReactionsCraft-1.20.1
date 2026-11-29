package com.dsp2.genshinerc.mixin.core.reaction;

import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(Entity.class)
public interface EntityFireFlagAccessor {
    @Invoker("setSharedFlag")
    void genshinerc$setFireFlag(int flag, boolean enabled);
}
