package com.dsp2.genshinerc.client.render.vfx.hit.aaap.weapons.test;

import com.dsp2.genshinerc.common.core.reaction.ReactionDamage;
import com.dsp2.genshinerc.common.network.GenshinercNetwork;
import com.dsp2.genshinerc.common.network.packet.vfx.aaap.S2CHitEffectPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.event.entity.living.LivingDamageEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.registries.ForgeRegistries;
import yesman.epicfight.world.damagesource.EpicFightDamageSource;

@SuppressWarnings({"deprecation", "removal"})
@Mod.EventBusSubscriber(modid = "genshinerc")
public class HighFrequencyMuramasaHitHandler {
    private static final ResourceLocation HIT_EFFECT_ID = new ResourceLocation("genshinerc", "hit_fire_c01");
    private static final ResourceLocation EFN_MURASAMA_ID = new ResourceLocation("efn", "hf_murasama");

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onLivingDamage(LivingDamageEvent event) {
        LivingEntity target = event.getEntity();
        if (!(target.level() instanceof ServerLevel) || event.isCanceled()
                || !(event.getAmount() > 0f) || !Float.isFinite(event.getAmount())) return;

        if (!(event.getSource() instanceof EpicFightDamageSource source)
                || !(source.getEntity() instanceof Player attacker)
                || source.getDirectEntity() != attacker
                || source.is(DamageTypeTags.IS_PROJECTILE)
                || source.is(DamageTypeTags.IS_EXPLOSION)
                || ReactionDamage.reactionOf(source) != null) return;

        var weapon = source.getUsedItem();
        if (weapon.isEmpty() || !EFN_MURASAMA_ID.equals(ForgeRegistries.ITEMS.getKey(weapon.getItem()))) return;

        double x = target.getX();
        double y = target.getY() + target.getBbHeight() * 0.5;
        double z = target.getZ();
        GenshinercNetwork.CHANNEL.send(
                PacketDistributor.TRACKING_ENTITY_AND_SELF.with(() -> target),
                new S2CHitEffectPacket(x, y, z, HIT_EFFECT_ID, 1.0f, 0.45f, 0.25f)
        );
    }
}
