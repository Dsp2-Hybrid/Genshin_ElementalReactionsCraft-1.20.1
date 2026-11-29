package com.dsp2.genshinerc.client.render.vfx.feature.light;

import com.dsp2.genshinerc.common.core.reaction.CrystallizeShardDrop;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.entity.item.ItemEntity;

final class CrystallizeShardClientVisuals {
    private CrystallizeShardClientVisuals() {}

    static void particles(ClientLevel level, ItemEntity shard) {
        if (((level.getGameTime() + shard.getId()) & 1L) != 0) return;
        float fade = CrystallizeShardDrop.ambientFraction(shard);
        float life = CrystallizeShardDrop.life(shard, 0f);
        float scale = CrystallizeShardDrop.scale(shard, 0f);
        double centerY = shard.getY() + CrystallizeShardDrop.visualCenter(shard, 0f);
        float expected = (life > 0.5f ? 5f : 3f) * fade;
        int count = (int) expected;
        if (level.random.nextFloat() < expected - count) count++;
        int color = CrystallizeShardDrop.color(shard.getItem());
        var dust = CrystallizeShardDrop.dust(color, 0.5f * (0.90f + life * 0.48f) * scale);

        for (int i = 0; i < count; i++) {
            double angle = level.random.nextDouble() * Math.PI * 2.0;
            double radius = (0.23 + level.random.nextDouble() * 0.19) * scale;
            level.addParticle(dust,
                    shard.getX() + Math.cos(angle) * radius,
                    centerY + (level.random.nextDouble() - 0.5) * 0.84 * scale,
                    shard.getZ() + Math.sin(angle) * radius, 0.0, 0.025, 0.0);
        }

        if ((level.getGameTime() + shard.getId()) % 10L == 0L && level.random.nextFloat() < fade) {
            level.addParticle(CrystallizeShardDrop.dust(0xFFF4DA, 0.38f),
                    shard.getX() + (level.random.nextDouble() - 0.5) * 0.45 * scale,
                    centerY + 0.20 * scale,
                    shard.getZ() + (level.random.nextDouble() - 0.5) * 0.45 * scale, 0.0, 0.015, 0.0);
        }
    }
}
