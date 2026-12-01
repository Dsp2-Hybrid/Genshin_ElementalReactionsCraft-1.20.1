package com.dsp2.genshinerc.common.core.combat.epicfight;

import com.dsp2.genshinerc.common.core.combat.zhenmie.ZhenMieManager;
import com.mojang.datafixers.util.Pair;
import net.minecraft.world.entity.LivingEntity;
import yesman.epicfight.api.animation.property.AnimationProperty.StaticAnimationProperty;
import yesman.epicfight.api.animation.types.DynamicAnimation;
import yesman.epicfight.api.animation.types.KnockdownAnimation;

import java.util.Collections;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.function.ToIntFunction;

public final class ZhenMieClip {
    private static final Set<DynamicAnimation> INSTALLED = Collections.newSetFromMap(new WeakHashMap<>());
    private static volatile ToIntFunction<LivingEntity> clientClock = e -> 0;

    private ZhenMieClip() {
    }

    public static void setClientClock(ToIntFunction<LivingEntity> clock) {
        clientClock = clock;
    }

    public static synchronized void install(DynamicAnimation raw) {
        if (!(raw instanceof KnockdownAnimation clip) || !INSTALLED.add(raw)) {
            return;
        }

        var previous = clip.getProperty(StaticAnimationProperty.ELAPSED_TIME_MODIFIER).orElse(null);
        clip.addProperty(StaticAnimationProperty.ELAPSED_TIME_MODIFIER, (self, patch, speed, prev, elapsed) -> {
            Pair<Float, Float> natural = previous == null
                    ? Pair.of(prev, elapsed)
                    : previous.modify(self, patch, speed, prev, elapsed);

            if (self != clip || !(patch.getOriginal() instanceof LivingEntity)) return natural;
            LivingEntity e = (LivingEntity) patch.getOriginal();


            int ticks = e.level().isClientSide()
                    ? clientClock.applyAsInt(e)
                    : ZhenMieManager.paralysisTicksRemaining(e);

            if (ticks <= 0) {
                return natural;
            }

            float length = clip.getTotalTime();
            if (!Float.isFinite(length) || length < 0.30f) {
                return natural;
            }

            float down = length * 0.495f;
            float from = Math.max(0f, natural.getFirst());
            float last = length - 0.0005f;
            float to;

            if (from < down) {
                int entryTicks = Math.max(1, Math.min(6, ticks / 4));
                float minimumStep = down / entryTicks;
                to = Math.min(down, Math.max(natural.getSecond(), from + minimumStep));
            } else if (ticks > 6) {
                to = Math.max(down, from);
            } else {
                float rising = 1f - ticks / 6f;
                to = Math.max(from, down + (last - down) * rising);
            }
            return Pair.of(Math.min(from, last), Math.min(last, to));
        });
    }
}
