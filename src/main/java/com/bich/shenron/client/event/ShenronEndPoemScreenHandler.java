package com.bich.shenron.client.event;

import com.bich.shenron.ShenronMod;
import com.bich.shenron.client.renderer.VictoryClient;
import com.bich.shenron.mixin.client.WinScreenAccessor;
import net.minecraft.client.gui.screens.WinScreen;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ScreenEvent;

/** Observe the real End exit without replacing the vanilla poem, credits or callback. */
@EventBusSubscriber(modid = ShenronMod.MODID, value = Dist.CLIENT)
public final class ShenronEndPoemScreenHandler {
    private ShenronEndPoemScreenHandler() {}

    @SubscribeEvent
    public static void onScreenOpening(ScreenEvent.Opening event) {
        if (!(event.getNewScreen() instanceof WinScreen winScreen)) {
            return;
        }

        WinScreenAccessor accessor = (WinScreenAccessor) winScreen;
        if (!accessor.shenronvoid$isPoem()) {
            return;
        }

        VictoryClient.enteredPortal();
    }

    @SubscribeEvent
    public static void renderCrossing(ScreenEvent.Render.Post event) {
        if (event.getScreen() instanceof WinScreen screen && ((WinScreenAccessor) screen).shenronvoid$isPoem())
            VictoryClient.portalHeart(event.getGuiGraphics());
    }
}
