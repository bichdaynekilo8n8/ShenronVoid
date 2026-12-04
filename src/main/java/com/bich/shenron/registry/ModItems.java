
package com.bich.shenron.registry;

import com.bich.shenron.ShenronMod;
import com.bich.shenron.item.SkyfractureRelicItem;

import net.minecraft.world.item.Item;
import net.minecraft.world.item.Rarity;
import net.neoforged.neoforge.common.DeferredSpawnEggItem;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;


public class ModItems {

    public static final DeferredRegister.Items ITEMS =
            DeferredRegister.createItems(ShenronMod.MODID);

    public static final DeferredItem<Item> CREATIVE_TAB_ICON = ITEMS.register("creative_tab_icon",
            () -> new Item(new Item.Properties()));

    public static final DeferredItem<SkyfractureRelicItem> SKYFRACTURE_RELIC = ITEMS.register("skyfracture_relic",
            () -> new SkyfractureRelicItem(new Item.Properties().stacksTo(1).fireResistant().rarity(Rarity.EPIC)));

    public static final DeferredItem<Item> SHATTERED_VOID_SIGIL = ITEMS.register("shattered_void_sigil",
            () -> new com.bich.shenron.world.altar.ShatteredVoidSigilItem(new Item.Properties().stacksTo(1).fireResistant()));

    // Trung Shenron: mau den va tim hu khong
    public static final DeferredItem<DeferredSpawnEggItem> SHENRON_SPAWN_EGG =
            ITEMS.register(
                    "shenron_spawn_egg",
                    () -> new DeferredSpawnEggItem(
                            ModEntities.SHENRON,
                            0x171126,
                            0xA45CFF,
                            new Item.Properties()
                    )
            );
}
