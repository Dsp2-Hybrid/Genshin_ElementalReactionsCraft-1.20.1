package com.dsp2.genshinerc.common.core.combat.zhenmie;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid = "genshinerc")
public final class ZhenMieParalysisMemory {

    private static final String KEY =
            "GenshinERC_ParalysisAdaptation";

    private static final int MAX_STACKS = 5;

    private static final long RECOVERY_STEP = 120L;

    private static final float[] INHERITANCE = {
            0.40F,
            0.28F,
            0.18F,
            0.12F,
            0.08F
    };

    private static final float[] RECOVERY_CAP = {
            0.85F,
            0.76F,
            0.67F,
            0.60F,
            0.55F
    };

    private ZhenMieParalysisMemory() {
    }

    public static int stacks(LivingEntity entity, long now) {
        CompoundTag root = entity.getPersistentData();

        if (!root.contains(KEY, 10)) {
            return 0;
        }

        CompoundTag data = root.getCompound(KEY);

        int stacks = Mth.clamp(
                data.getInt("Stacks"),
                0,
                MAX_STACKS
        );

        long end = data.getLong("RecoveryStart");

        if (end < 0L || end > now + 24000L) {
            root.remove(KEY);
            return 0;
        }

        if (now <= end) {
            return stacks;
        }

        long recovered = (now - end) / RECOVERY_STEP;

        if (recovered >= stacks) {
            root.remove(KEY);
            return 0;
        }

        return stacks - (int) recovered;
    }

    public static float inheritance(
            LivingEntity entity,
            long now
    ) {
        int index = Math.min(
                MAX_STACKS - 1,
                stacks(entity, now)
        );

        return INHERITANCE[index];
    }

    public static float recoveryCap(
            LivingEntity entity,
            long now
    ) {
        int count = stacks(entity, now);

        return RECOVERY_CAP[
                Mth.clamp(count - 1, 0, MAX_STACKS - 1)
        ];
    }

    public static void record(
            LivingEntity entity,
            long now,
            long expectedEnd
    ) {
        int next = Math.min(
                MAX_STACKS,
                stacks(entity, now) + 1
        );

        CompoundTag data = new CompoundTag();

        data.putInt("Stacks", next);

        data.putLong(
                "RecoveryStart",
                Math.max(now, expectedEnd)
        );

        entity.getPersistentData().put(KEY, data);
    }

    public static void updateDeadline(
            LivingEntity entity,
            long end
    ) {
        CompoundTag root = entity.getPersistentData();

        if (!root.contains(KEY, 10)) {
            return;
        }

        root.getCompound(KEY).putLong(
                "RecoveryStart",
                end
        );
    }

    public static float overloadMie(
            LivingEntity entity,
            float oldMie,
            float capacity,
            float falloff,
            long now
    ) {
        float keep = inheritance(entity, now);

        float adaptive = keep / INHERITANCE[0];

        float extra = capacity
                * (0.12F + 0.14F * falloff)
                * adaptive;

        float ceiling = capacity
                * Math.max(
                        0.10F,
                        0.42F * adaptive
                );

        return Mth.clamp(
                oldMie * keep + extra,
                0F,
                ceiling
        );
    }

    @SubscribeEvent
    public static void clonePlayer(
            PlayerEvent.Clone event
    ) {
        if (event.getEntity().level().isClientSide()) {
            return;
        }

        CompoundTag target =
                event.getEntity().getPersistentData();

        if (event.isWasDeath()) {
            target.remove(KEY);
            return;
        }

        CompoundTag original =
                event.getOriginal().getPersistentData();

        if (original.contains(KEY, 10)) {
            target.put(
                    KEY,
                    original.getCompound(KEY).copy()
            );
        }
    }
}
