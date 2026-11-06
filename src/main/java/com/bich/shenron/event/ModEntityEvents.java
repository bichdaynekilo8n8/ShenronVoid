
package com.bich.shenron.event;

import com.bich.shenron.ShenronMod;
import com.bich.shenron.entity.ShenronBossEntity;
import com.bich.shenron.entity.LindverEntity;
import com.bich.shenron.registry.ModEntities;

import net.neoforged.neoforge.event.entity.EntityAttributeCreationEvent;

public class ModEntityEvents {

    public static void registerAttributes(
            EntityAttributeCreationEvent event
    ) {
        event.put(
                ModEntities.SHENRON.get(),
                ShenronBossEntity.createAttributes().build()
        );
        event.put(ModEntities.LINDVER.get(), LindverEntity.createAttributes().build());
    }
}
