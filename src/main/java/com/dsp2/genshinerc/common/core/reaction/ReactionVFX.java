package com.dsp2.genshinerc.common.core.reaction;

import com.dsp2.genshinerc.common.network.packet.reaction.ReactionVisualPacket;
import com.dsp2.genshinerc.common.network.packet.reaction.ReactionVisualPacket.Kind;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

import java.util.WeakHashMap;

public final class ReactionVFX {
    private static final int BLOCK_LIGHT = 0xFFAE56;
    private static final int PARRY_LIGHT = 0xFFC856;
    private static final WeakHashMap<LivingEntity, Long> LAST_GUARD = new WeakHashMap<>();

    private ReactionVFX() {}

    public static int guardLightColor(boolean parry) {
        return parry ? PARRY_LIGHT : BLOCK_LIGHT;
    }

    public static void flash(ServerLevel level, Kind kind, Vec3 position, int color) {
        ReactionVisualPacket.flash(level, kind, position, color);
    }

    public static void guard(LivingEntity defender, LivingEntity attacker, boolean parry) {
        if (!(defender.level() instanceof ServerLevel level)) return;
        long now = level.getGameTime();
        if (LAST_GUARD.getOrDefault(defender, Long.MIN_VALUE) == now) return;
        LAST_GUARD.put(defender, now);
        Vec3 origin = defender.getBoundingBox().getCenter().add(0.0, 0.22, 0.0);
        Vec3 direction = attacker == null ? defender.getLookAngle() : attacker.position().subtract(defender.position());
        Vec3 forward = new Vec3(direction.x, 0.0, direction.z).normalize();
        flash(level, parry ? Kind.PARRY : Kind.BLOCK, origin.add(forward.scale(0.52)), guardLightColor(parry));
    }

    static void entityElectro(LivingEntity target, long expires, int duration, double radius) {
        if (!(target.level() instanceof ServerLevel level)) return;
        ReactionVisualPacket.ambient(level, Kind.ELECTRO_ENTITY, target.getBoundingBox().getCenter(),
                target.getId(), target.getId(), expires, duration, (float) radius);
    }
}
