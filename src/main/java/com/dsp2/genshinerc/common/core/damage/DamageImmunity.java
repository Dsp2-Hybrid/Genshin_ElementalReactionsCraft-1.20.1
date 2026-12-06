package com.dsp2.genshinerc.common.core.damage;

import com.dsp2.genshinerc.common.config.ServerConfig;
import com.dsp2.genshinerc.common.core.combat.epicfight.EfElementalHit;
import com.dsp2.genshinerc.common.core.reaction.ReactionDamage;
import com.dsp2.genshinerc.common.network.handler.damageindicator.DamageIndicatorNetworkHandler;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.MagmaCube;
import net.minecraft.world.entity.monster.Slime;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.event.entity.living.LivingAttackEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.EnumMap;
import java.util.Locale;
import java.util.Map;
import java.util.WeakHashMap;

@SuppressWarnings({"deprecation", "removal"})
@Mod.EventBusSubscriber(modid = "genshinerc")
public final class DamageImmunity {
    private static final String KEY = "GenshinERC_ElementalDamageImmunity";

    public static final TagKey<EntityType<?>> ALL = tag("all");
    private static final Map<DamageKind, TagKey<EntityType<?>>> TAGS = new EnumMap<>(DamageKind.class);
    private static final Map<LivingEntity, Long> NOTIFIED = new WeakHashMap<>();

    static {
        for (DamageKind kind : DamageKind.values()) {
            if (elemental(kind)) {
                TAGS.put(kind, tag(kind.name().toLowerCase(Locale.ROOT)));
            }
        }
    }

    private DamageImmunity() {
    }

    private static TagKey<EntityType<?>> tag(String name) {
        return TagKey.create(Registries.ENTITY_TYPE, new ResourceLocation("genshinerc", "damage_immune/" + name));
    }

    private static boolean elemental(DamageKind kind) {
        if (kind == null) return false;
        return switch (kind.name()) {
            case "PYRO", "HYDRO", "ELECTRO", "CRYO", "ANEMO", "GEO", "DENDRO" -> true;
            default -> false;
        };
    }

    public static TagKey<EntityType<?>> tagFor(DamageKind kind) {
        return TAGS.get(kind);
    }

    public static void setEnabled(LivingEntity entity, boolean enabled) {
        if (!entity.level().isClientSide()) {
            data(entity).putBoolean("enabled", enabled);
        }
    }

    public static boolean enabled(LivingEntity entity) {
        CompoundTag nbt = entity.getPersistentData().getCompound(KEY);
        return !nbt.contains("enabled") || nbt.getBoolean("enabled");
    }

    public static void setImmune(LivingEntity entity, DamageKind kind, boolean immune) {
        if (!entity.level().isClientSide() && elemental(kind)) {
            data(entity).putBoolean(kind.name(), immune);
        }
    }

    public static void clearOverride(LivingEntity entity, DamageKind kind) {
        if (!entity.level().isClientSide() && elemental(kind)) {
            data(entity).remove(kind.name());
        }
    }

    public static boolean isImmune(LivingEntity entity, DamageKind kind) {
        return resolve(entity, kind, false);
    }

    private static CompoundTag data(LivingEntity entity) {
        CompoundTag root = entity.getPersistentData();
        if (!root.contains(KEY, CompoundTag.TAG_COMPOUND)) {
            root.put(KEY, new CompoundTag());
        }
        return root.getCompound(KEY);
    }

    private static boolean resolve(LivingEntity entity, DamageKind kind, boolean explosion) {
        if (!elemental(kind) || !enabled(entity)) {
            return false;
        }
        CompoundTag nbt = entity.getPersistentData().getCompound(KEY);
        if (nbt.contains(kind.name())) {
            return nbt.getBoolean(kind.name());
        }
        return entity.getType().is(ALL)
                || entity.getType().is(TAGS.get(kind))
                || (kind == DamageKind.PYRO && entity instanceof MagmaCube && !explosion)
                || (kind == DamageKind.DENDRO && entity instanceof Slime && !(entity instanceof MagmaCube));
    }

    static boolean block(LivingEntity entity, DamageSource source, DamageKind kind, float amount) {
        if (!(amount > 0f) || !resolve(entity, kind, source.is(DamageTypeTags.IS_EXPLOSION))) {
            return false;
        }
        long now = entity.level().getGameTime();
        Long lastNotify = NOTIFIED.get(entity);

        if (ServerConfig.ENABLED.get() && (lastNotify == null || now - lastNotify >= 10)) {
            NOTIFIED.put(entity, now);
            DamageIndicatorNetworkHandler.sendDamage(
                    entity,
                    "immune",
                    1f,
                    false,
                    false,
                    false,
                    0f,
                    null,
                    null,
                    false,
                    false
            );
        }
        return true;
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onAttack(LivingAttackEvent event) {
        LivingEntity entity = event.getEntity();
        if (entity.level().isClientSide() || !enabled(entity)) {
            return;
        }
        DamageSource source = event.getSource();

        if (source instanceof yesman.epicfight.world.damagesource.EpicFightDamageSource epicSource
                && !ReactionDamage.isDealing()
                && (entity.getType().is(ALL)
                || TAGS.values().stream().anyMatch(entity.getType()::is)
                || entity.getPersistentData().contains(KEY)
                || entity instanceof Slime)) {
            EfElementalHit.prepare(source);
        }

        if (block(entity, source, DamageMapper.classify(source), event.getAmount())) {
            event.setCanceled(true);
        }
    }
}
