
package com.bich.shenron.registry;

import com.bich.shenron.ShenronMod;

import net.minecraft.world.item.Item;
import net.neoforged.neoforge.common.DeferredSpawnEggItem;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

public class ModItems {

    public static final DeferredRegister.Items ITEMS =
            DeferredRegister.createItems(ShenronMod.MODID);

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
