package com.dsp2.genshinerc.client.render.world.component.damageindicator.event;

import com.dsp2.genshinerc.client.render.vfx.aura.element.ElementReactionDim;
import com.dsp2.genshinerc.client.render.world.component.damageindicator.config.DamageIndicatorConfig;
import com.dsp2.genshinerc.common.core.element.ElementType;
import com.dsp2.genshinerc.common.core.reaction.Reaction;
import com.dsp2.genshinerc.common.core.reaction.ReactionColors;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.LivingEntity;
import org.jetbrains.annotations.Nullable;

import net.minecraft.world.phys.Vec3;

import java.util.Locale;

public final class ReactionTextTracker {
    private ReactionTextTracker() {}

    public static void add(int entityId, Reaction reaction, @Nullable ElementType first, @Nullable ElementType second) {
        add(entityId, reaction, first, second, null);
    }

    public static void add(int entityId, Reaction reaction, @Nullable ElementType first,
                           @Nullable ElementType second, @Nullable Vec3 position) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) return;
        DamageIndicatorConfig cfg = DamageIndicatorConfig.get();
        var entity = entityId < 0 ? null : mc.level.getEntity(entityId);
        if (entity instanceof LivingEntity target) ElementReactionDim.mark(entityId);
        if (!cfg.reactionTextEnabled) return;

        String name = Component.translatable("genshinerc.reaction." + reaction.name().toLowerCase(Locale.ROOT)).getString();
        ReactionColors.Ends ends = reaction == Reaction.FREEZE
                ? new ReactionColors.Ends(cfg.colorHydro, cfg.colorCryo)
                : ReactionColors.ends(reaction, first, second);
        float scale = (float) (cfg.normalSize * cfg.reactionTextScale);
        if (entity instanceof LivingEntity target) {
            DamageTracker.addCustomText(target, name, ends.a(), ends.b(), scale);
        } else if (position != null) {
            DamageTracker.addCustomText(position, name, ends.a(), ends.b(), scale);
        }
    }

    public static void tick() {}
    public static void render(PoseStack ps, MultiBufferSource buf, Camera cam, float partialTick) {}
}
