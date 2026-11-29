package com.dsp2.genshinerc.common.core.reaction;

import com.dsp2.genshinerc.common.core.element.ElementType;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;

public final class CrystallizeShardPickup {
    private CrystallizeShardPickup() {}

    public static void spawn(Player owner, ElementType element, float amount, int ticks) {
        if (owner.level() instanceof ServerLevel level) {
            CrystallizeShardDrop.spawnAt(level, owner.position().add(0.0, 0.25, 0.0), element, amount, ticks);
        }
    }
}
