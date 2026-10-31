package com.bich.shenron.client.event;

import com.bich.shenron.ShenronMod;
import com.bich.shenron.client.screen.ShenronEndPoemScreen;
import com.bich.shenron.mixin.client.WinScreenAccessor;
import net.minecraft.client.gui.screens.WinScreen;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ScreenEvent;

/**
 * Replace only the vanilla End Poem (not credits opened from the main menu).
 * This keeps the original WinScreen finish action for End portal respawning.
 */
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

        event.setNewScreen(new ShenronEndPoemScreen(accessor.shenronvoid$getOnFinished()));
    }
}
