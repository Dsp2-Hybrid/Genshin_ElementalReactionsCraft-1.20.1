package com.dsp2.genshinerc.client.render.vfx.lumenfx;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

@SuppressWarnings({"deprecation", "removal"})
public final class GercNiagaraRegistry {

    public enum Kind {
        INSTANT,
        PERSISTENT,
        ATTACHED,
        WEAPON_TRAIL
    }

    public enum TrailMode {
        OFF,
        DEBUG,
        REGISTERED
    }

    public record LightProfile(
            boolean enabled,
            int rgb,
            float intensity,
            float radius,
            float size,
            float fadeSeconds
    ) {
        public LightProfile {
            if (!Float.isFinite(intensity) || intensity < 0.0F) {
                throw new IllegalArgumentException("Invalid light intensity");
            }

            if (!Float.isFinite(radius) || radius < 0.0F) {
                throw new IllegalArgumentException("Invalid light radius");
            }

            if (!Float.isFinite(size) || size < 0.0F) {
                throw new IllegalArgumentException("Invalid light size");
            }

            if (!Float.isFinite(fadeSeconds) || fadeSeconds < 0.0F) {
                throw new IllegalArgumentException("Invalid light fade");
            }
        }

        public static LightProfile disabled() {
            return new LightProfile(
                    false,
                    0xFFFFFF,
                    0.0F,
                    0.0F,
                    0.0F,
                    0.0F
            );
        }

        public static LightProfile warmElectric() {
            return new LightProfile(
                    true,
                    0xFFAE48,
                    0.92F,
                    2.65F,
                    1.0F,
                    0.28F
            );
        }
    }

    public record Effect(
            ResourceLocation id,
            ResourceLocation source,
            Kind kind,
            int durationTicks,
            LightProfile light
    ) {
        public Effect {
            Objects.requireNonNull(id);
            Objects.requireNonNull(source);
            Objects.requireNonNull(kind);
            Objects.requireNonNull(light);

            if (durationTicks < 0) {
                throw new IllegalArgumentException("Negative duration");
            }
        }

        public ResourceLocation resource() {
            return new ResourceLocation(
                    source.getNamespace(),
                    "lumenfx/effects/" + source.getPath() + ".json"
            );
        }
    }

    public record WeaponProfile(
            Effect trail,
            float baseFraction,
            float tipFraction
    ) {
        public WeaponProfile {
            Objects.requireNonNull(trail);

            if (trail.kind() != Kind.WEAPON_TRAIL) {
                throw new IllegalArgumentException("Expected a weapon trail effect");
            }

            if (!Float.isFinite(baseFraction)
                    || !Float.isFinite(tipFraction)
                    || tipFraction <= baseFraction) {
                throw new IllegalArgumentException("Invalid blade fractions");
            }
        }

        public static WeaponProfile of(Effect effect) {
            return new WeaponProfile(effect, 0.0F, 1.0F);
        }
    }

    private static final Map<ResourceLocation, Effect> EFFECTS =
            new LinkedHashMap<>();

    private static final Map<ResourceLocation, WeaponProfile> WEAPONS =
            new LinkedHashMap<>();

    public static final ResourceLocation ELECTRIC_SOURCE =
            new ResourceLocation(
                    "genshinerc",
                    "effects/ns_slashtrail_electric_mc"
            );

    public static final Effect ELECTRIC_INSTANT = register(
            new Effect(
                    id("electric_instant"),
                    ELECTRIC_SOURCE,
                    Kind.INSTANT,
                    60,
                    LightProfile.warmElectric()
            )
    );

    public static final Effect ELECTRIC_PERSISTENT = register(
            new Effect(
                    id("electric_persistent"),
                    ELECTRIC_SOURCE,
                    Kind.PERSISTENT,
                    0,
                    LightProfile.warmElectric()
            )
    );

    public static final Effect ELECTRIC_ATTACHED = register(
            new Effect(
                    id("electric_attached"),
                    ELECTRIC_SOURCE,
                    Kind.ATTACHED,
                    0,
                    LightProfile.warmElectric()
            )
    );

    public static final Effect ELECTRIC_TRAIL = register(
            new Effect(
                    id("electric_trail"),
                    ELECTRIC_SOURCE,
                    Kind.WEAPON_TRAIL,
                    0,
                    new LightProfile(
                            true,
                            0xFFAC42,
                            0.87F,
                            2.40F,
                            0.90F,
                            0.22F
                    )
            )
    );

    public static final Effect ASTRAL_NATIVE = register(new Effect(
            id("astral_native"), id("effects/ns_gerc_astral_mc"), Kind.WEAPON_TRAIL, 0, new LightProfile(true, 0x91ADFF, 0.54F, 1.85F, 0.70F, 0.18F)));
    public static final Effect ASTRAL_ACCENTS = register(new Effect(
            id("astral_accents"), id("effects/ns_gerc_astral_accents_mc"), Kind.WEAPON_TRAIL, 0, new LightProfile(true, 0x91ADFF, 0.54F, 1.85F, 0.70F, 0.18F)));

    public static final Effect VESPER = register(new Effect(
            id("vesper"), id("effects/ns_gerc_vesperbloom_mc"), Kind.WEAPON_TRAIL, 0,
            new LightProfile(true, 0x99ACFF, .48f, 1.8f, .65f, .20f)));
    public static final Effect VESPER_ORBIT = register(new Effect(
            id("vesper_orbit"), id("effects/ns_gerc_vesperbloom_accents_mc"), Kind.WEAPON_TRAIL, 0,
            LightProfile.disabled()));

    private static WeaponProfile debugProfile =
            WeaponProfile.of(ELECTRIC_TRAIL);

    private static TrailMode trailMode = TrailMode.DEBUG;

    private GercNiagaraRegistry() {
    }

    public static ResourceLocation id(String path) {
        return new ResourceLocation("genshinerc", path);
    }

    public static Effect register(Effect effect) {
        Objects.requireNonNull(effect);

        Effect previous = EFFECTS.putIfAbsent(
                effect.id(),
                effect
        );

        if (previous != null && !previous.equals(effect)) {
            throw new IllegalStateException(
                    "Duplicate Niagara effect: " + effect.id()
            );
        }

        return previous == null ? effect : previous;
    }

    public static Effect get(ResourceLocation id) {
        return EFFECTS.get(id);
    }

    public static Collection<Effect> effects() {
        return List.copyOf(EFFECTS.values());
    }

    public static void registerWeapon(
            ResourceLocation itemId,
            WeaponProfile profile
    ) {
        Objects.requireNonNull(itemId);
        Objects.requireNonNull(profile);

        WEAPONS.put(itemId, profile);
    }

    public static void registerWeapon(
            Item item,
            WeaponProfile profile
    ) {
        ResourceLocation key = ForgeRegistries.ITEMS.getKey(item);

        if (key == null) {
            throw new IllegalArgumentException("Unregistered entity");
        }

        registerWeapon(key, profile);
    }

    public static void unregisterWeapon(ResourceLocation itemId) {
        WEAPONS.remove(itemId);
    }

    public static int registeredWeaponCount() {
        return WEAPONS.size();
    }

    public static void setTrailMode(TrailMode mode) {
        trailMode = Objects.requireNonNull(mode);
    }

    public static TrailMode trailMode() {
        return trailMode;
    }

    static WeaponProfile debugProfile() {
        return debugProfile;
    }

    public static void setDebugProfile(WeaponProfile profile) {
        debugProfile = Objects.requireNonNull(profile);
    }

    public static WeaponProfile resolveWeapon(ItemStack stack) {
        if (trailMode == TrailMode.OFF) {
            return null;
        }

        if (stack == null || stack.isEmpty()) {
            return null;
        }

        if (GercSweptMesh.mode() == GercSweptMesh.Mode.SHEET) {
            var sheet = GercSlashTrails.resolve(stack);
            if (sheet != null) return GercSlashTrails.companion(sheet);
            if (trailMode == TrailMode.DEBUG) return null;
        }

        if (trailMode == TrailMode.DEBUG) {
            return debugProfile;
        }

        ResourceLocation key = ForgeRegistries.ITEMS.getKey(
                stack.getItem()
        );

        return key == null ? null : WEAPONS.get(key);
    }
}
