package com.dsp2.genshinerc.client.render.vfx.particle.vanilla.reaction;

import com.dsp2.genshinerc.common.core.reaction.CrystallizeShardDrop;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.entity.item.ItemEntity;

public final class CrystallizeShardParticleClientVisuals {
    private CrystallizeShardParticleClientVisuals() {}

    public static void particles(ClientLevel level, ItemEntity shard) {
        if (((level.getGameTime() + shard.getId()) & 1L) != 0L) return;
        float fade = CrystallizeShardDrop.ambientFraction(shard);
        float life = CrystallizeShardDrop.life(shard, 0f);
        float scale = CrystallizeShardDrop.scale(shard, 0f);
        double y = shard.getY() + CrystallizeShardDrop.visualCenter(shard, 0f);
        var dust = CrystallizeShardDrop.dust(CrystallizeShardDrop.color(shard.getItem()), 0.63f * scale);
        int count = (int) ((life > 0.50f ? 5f : 3f) * fade + level.random.nextFloat());
        for (int i = 0; i < count; i++) {
            double a = level.random.nextDouble() * Math.PI * 2.0;
            double r = (0.20 + level.random.nextDouble() * 0.25) * scale;
            level.addParticle(dust, shard.getX() + Math.cos(a) * r,
                    y + (level.random.nextDouble() - 0.5) * 0.80 * scale, shard.getZ() + Math.sin(a) * r,
                    0, 0.027, 0);
        }
    }
}
