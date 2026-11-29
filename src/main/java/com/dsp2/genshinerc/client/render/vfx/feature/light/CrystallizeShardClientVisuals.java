package com.dsp2.genshinerc.client.render.vfx.feature.light;

import com.dsp2.genshinerc.common.core.reaction.CrystallizeShardDrop;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

@Mod.EventBusSubscriber(modid = "genshinerc", value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class CrystallizeShardClientVisuals {
    private static final Map<UUID, AaapTransientLights.Handle> LIGHTS = new HashMap<>();

    private CrystallizeShardClientVisuals() {}

    @SubscribeEvent
    public static void tick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        Minecraft minecraft = Minecraft.getInstance();
        ClientLevel level = minecraft.level;
        if (level == null) {
            releaseAll();
            return;
        }
        if (minecraft.isPaused()) return;

        Set<UUID> visible = new HashSet<>();
        for (Entity entity : level.entitiesForRendering()) {
            if (!(entity instanceof ItemEntity item) || item.isRemoved()
                    || !CrystallizeShardDrop.isShard(item.getItem())) continue;

            if (CrystallizeShardDrop.expired(item)) continue;
            UUID id = item.getUUID();
            int rgb = CrystallizeShardDrop.color(item.getItem());
            float life = CrystallizeShardDrop.life(item, 0f);
            float scale = CrystallizeShardDrop.scale(item, 0f);
            double centerY = item.getY() + CrystallizeShardDrop.visualCenter(item, 0f);
            float brightness = (0.20f + 0.80f * life) * CrystallizeShardDrop.opacity(item, 0f);
            float particleFraction = CrystallizeShardDrop.ambientFraction(item);
            visible.add(id);

            AaapTransientLights.Handle handle = LIGHTS.get(id);
            if ((handle == null || !handle.alive()) && brightness > 0.003f) {
                handle = AaapTransientLights.attach(lightSpec(rgb, 1f),
                        item.getX(), centerY, item.getZ(), (0.85f + scale * 0.72f) * brightness);
                if (handle != null) LIGHTS.put(id, handle);
            } else if (handle != null && handle.alive()) {
                handle.moveTo(item.getX(), centerY, item.getZ());
                handle.setSize((0.85f + scale * 0.72f) * brightness);
            }

            long tick = level.getGameTime() + item.getId();
            if ((tick & 1L) != 0L) continue;

            var dust = CrystallizeShardDrop.dust(rgb, (0.90f + life * 0.48f) * scale);
            float expected = (life > 0.5f ? 5f : 3f) * particleFraction;
            int count = (int) expected;
            if (level.random.nextFloat() < expected - count) count++;
            for (int i = 0; i < count; i++) {
                double angle = level.random.nextDouble() * Math.PI * 2.0;
                double radius = (0.23 + level.random.nextDouble() * 0.19) * scale;
                level.addParticle(dust,
                        item.getX() + Math.cos(angle) * radius,
                        centerY + (level.random.nextDouble() - 0.5) * 0.84 * scale,
                        item.getZ() + Math.sin(angle) * radius,
                        Math.cos(angle) * 0.008, 0.012 + life * 0.026, Math.sin(angle) * 0.008);
            }
            if (tick % 10L == 0L && level.random.nextFloat() < particleFraction) {
                level.addParticle(ParticleTypes.END_ROD, item.getX() + (level.random.nextDouble() - 0.5) * 0.45 * scale,
                        centerY + 0.20 * scale, item.getZ() + (level.random.nextDouble() - 0.5) * 0.45 * scale,
                        0.0, 0.015, 0.0);
            }
        }

        LIGHTS.entrySet().removeIf(entry -> {
            if (visible.contains(entry.getKey())) return false;
            entry.getValue().release(0.35f);
            return true;
        });
    }

    @SubscribeEvent
    public static void onUnload(LevelEvent.Unload event) {
        if (event.getLevel().isClientSide()) releaseAll();
    }

    private static AaapTransientLights.Spec lightSpec(int rgb, float brightness) {
        return new AaapTransientLights.Spec(
                ((rgb >> 16) & 255) / 255f,
                ((rgb >> 8) & 255) / 255f,
                (rgb & 255) / 255f,
                0.72f * brightness, 1.9f, false);
    }

    private static void releaseAll() {
        for (AaapTransientLights.Handle handle : LIGHTS.values()) handle.release(0.25f);
        LIGHTS.clear();
    }
}
