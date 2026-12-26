package com.dsp2.genshinerc.common.registry;

import com.dsp2.genshinerc.GenshinERC;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.SwordItem;
import net.minecraft.world.item.Tiers;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

public final class ModItems {
    public static final DeferredRegister<CreativeModeTab> TABS = DeferredRegister.create(Registries.CREATIVE_MODE_TAB, GenshinERC.MODID);
    public static final DeferredRegister<Item> REGISTRY = DeferredRegister.create(ForgeRegistries.ITEMS, GenshinERC.MODID);
    public static final RegistryObject<SwordItem> LOW_STEP_SWORD = REGISTRY.register("low_step_sword",
            () -> new SwordItem(Tiers.DIAMOND, 3, -2.4F, new Item.Properties()));

    static {
        TABS.register("test_weapons", () -> CreativeModeTab.builder()
                .title(Component.translatable("itemGroup.genshinerc.test_weapons"))
                .icon(() -> new ItemStack(Items.DIAMOND_SWORD))
                .displayItems((parameters, output) -> output.accept(LOW_STEP_SWORD.get()))
                .build());
    }
}
