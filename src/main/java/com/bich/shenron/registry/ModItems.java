
package com.bich.shenron.registry;

import com.bich.shenron.ShenronMod;

import net.minecraft.world.item.Item;
import net.neoforged.neoforge.common.DeferredSpawnEggItem;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

public class ModItems {

    public static final DeferredRegister.Items ITEMS =
            DeferredRegister.createItems(ShenronMod.MODID);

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
