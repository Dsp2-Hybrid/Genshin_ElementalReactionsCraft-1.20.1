package com.dsp2.genshinerc.common.core.combat.epicfight;

import com.dsp2.genshinerc.common.world.entity.UnitBootstrap;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import yesman.epicfight.api.animation.AnimationManager.AnimationAccessor;
import yesman.epicfight.api.animation.AnimationManager.AnimationBuilder;
import yesman.epicfight.api.animation.property.AnimationProperty.AttackAnimationProperty;
import yesman.epicfight.api.animation.types.BasicAttackAnimation;
import yesman.epicfight.api.forgeevent.WeaponCapabilityPresetRegistryEvent;
import yesman.epicfight.gameasset.Animations;
import yesman.epicfight.gameasset.Armatures;
import yesman.epicfight.world.capabilities.item.CapabilityItem.Styles;
import yesman.epicfight.world.capabilities.item.WeaponCapability;
import yesman.epicfight.world.capabilities.item.WeaponCapabilityPresets;

@SuppressWarnings({"deprecation", "removal"})
@Mod.EventBusSubscriber(modid = UnitBootstrap.NS, bus = Mod.EventBusSubscriber.Bus.MOD)
public final class SwordOpener {
    private static AnimationAccessor<BasicAttackAnimation> lowStep;

    public static void build(AnimationBuilder builder) {
        lowStep = builder.nextAccessor("biped/combat/sword_test/low_step", a ->
                new BasicAttackAnimation(0.10F, 0.50F, 0.58F, 0.76F, 0.83F, null,
                        Armatures.BIPED.get().toolR, a, Armatures.BIPED)
                        .addProperty(AttackAnimationProperty.BASIS_ATTACK_SPEED, 1.6F)
                        .addProperty(AttackAnimationProperty.ATTACK_SPEED_FACTOR, 0.0F)
                        .addProperty(AttackAnimationProperty.EXTRA_COLLIDERS, 3));
    }

    @SubscribeEvent
    public static void register(WeaponCapabilityPresetRegistryEvent event) {
        event.getTypeEntry().put(new ResourceLocation(UnitBootstrap.NS, "low_step_sword"), item -> {
            // EF checks the weapon's own combo table when deciding whether to reset the counter.
            var sword = (WeaponCapability.Builder) WeaponCapabilityPresets.SWORD.apply(item);
            return sword.newStyleCombo(Styles.ONE_HAND, lowStep, Animations.SWORD_AUTO2,
                    Animations.SWORD_AUTO3, Animations.SWORD_DASH, Animations.SWORD_AIR_SLASH);
        });
    }
}
