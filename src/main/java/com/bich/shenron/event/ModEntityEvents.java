
package com.bich.shenron.event;

import com.bich.shenron.ShenronMod;
import com.bich.shenron.entity.ShenronBossEntity;
import com.bich.shenron.entity.LindverEntity;
import com.bich.shenron.registry.ModEntities;

import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.EntityAttributeCreationEvent;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;

@EventBusSubscriber(
        modid = ShenronMod.MODID,
        bus = EventBusSubscriber.Bus.MOD
)
public class ModEntityEvents {

    @SubscribeEvent
    public static void registerAttributes(
            EntityAttributeCreationEvent event
    ) {
        event.put(
                ModEntities.SHENRON.get(),
                ShenronBossEntity.createAttributes().build()
        );
        event.put(ModEntities.LINDVER.get(), LindverEntity.createAttributes().build());
        event.put(ModEntities.LINDVER_ENDER_DRAGON_SHADOW.get(),
                EnderDragon.createAttributes().build());
    }
}
