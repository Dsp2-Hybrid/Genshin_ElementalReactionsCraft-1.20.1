package com.dsp2.genshinerc.common.core.reaction;

import com.dsp2.genshinerc.common.core.element.ElementType;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

public final class ElementBlockProbe {
    private ElementBlockProbe() {}

    public static boolean apply(ServerLevel level, BlockPos pos, BlockState state,
                                @Nullable Entity attacker, ElementType element, float units) {
        return WorldReactionProbe.applyBlock(level, pos, attacker, element, units);
    }
}
