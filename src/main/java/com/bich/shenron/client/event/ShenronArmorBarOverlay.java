package com.bich.shenron.client.event;

import com.bich.shenron.ShenronMod;
import net.minecraft.client.gui.components.LerpingBossEvent;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.CustomizeGuiOverlayEvent;

/**
 * The Shield packet is the second of Shenron's two BossEvents. Render one
 * combined HUD at its position instead of drawing a second giant GUI frame.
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
        ShenronHealthBarOverlay.renderCombined(event, boss.getProgress());
    }
}
