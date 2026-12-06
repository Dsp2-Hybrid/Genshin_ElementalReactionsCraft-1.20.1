package com.dsp2.genshinerc.common.core.combat.epicfight;

import com.dsp2.genshinerc.common.core.reaction.ReactionVFX;
import com.dsp2.genshinerc.common.network.packet.reaction.ReactionVisualPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import yesman.epicfight.api.utils.AttackResult;
import yesman.epicfight.world.entity.eventlistener.TakeDamageEvent;

import java.util.Collections;
import java.util.Set;
import java.util.WeakHashMap;

public final class GuardLightEvents {
    private static final WeakHashMap<LivingEntity, Long> BROKEN = new WeakHashMap<>();
    private static final Set<TakeDamageEvent.Attack> SENT = Collections.newSetFromMap(new WeakHashMap<>());

    private GuardLightEvents() {}

    public static synchronized void begin(LivingEntity defender) {
        BROKEN.remove(defender);
    }

    public static synchronized void breakMotion(LivingEntity defender) {
        if (defender.level() instanceof ServerLevel level) BROKEN.put(defender, level.getGameTime());
    }

    public static synchronized void emit(LivingEntity defender, TakeDamageEvent.Attack event) {
        if (!(defender.level() instanceof ServerLevel level)
                || event.getResult() != AttackResult.ResultType.BLOCKED) return;
        Long brokenAt = BROKEN.remove(defender);
        if (!SENT.add(event)) return;
        boolean parry = event.isParried();
        if (!parry && brokenAt != null && brokenAt == level.getGameTime()) return;

        Vec3 at = defender.getEyePosition().add(defender.getLookAngle().scale(2.0));
        ReactionVisualPacket.Kind kind = parry ? ReactionVisualPacket.Kind.PARRY : ReactionVisualPacket.Kind.BLOCK;
        ReactionVisualPacket.flashFromCore(level, kind, at, ReactionVFX.guardLightColor(parry), defender.getId());
    }
}
