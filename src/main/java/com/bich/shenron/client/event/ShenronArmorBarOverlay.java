package com.bich.shenron.client.event;

import com.bich.shenron.ShenronMod;
import net.minecraft.client.gui.components.LerpingBossEvent;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.CustomizeGuiOverlayEvent;

/**
 * Each HP event owns a complete snapshot, regardless of packet ordering.
 */
@EventBusSubscriber(modid = ShenronMod.MODID, value = Dist.CLIENT)
public final class ShenronArmorBarOverlay {
    private static final String SHIELD_MARKER_KEY = "boss.shenronvoid.armor_marker";

    private ShenronArmorBarOverlay() {
    }

    @SubscribeEvent
    public static void renderArmorBar(CustomizeGuiOverlayEvent.BossEventProgress event) {
        LerpingBossEvent boss = event.getBossEvent();
        if (!(boss.getName().getContents() instanceof TranslatableContents contents)
                || !SHIELD_MARKER_KEY.equals(contents.getKey())) {
            return;
        }

        event.setCanceled(true);
        event.setIncrement(0);
    }
}
