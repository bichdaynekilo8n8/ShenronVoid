package com.bich.shenron.mixin.client;

import net.minecraft.client.gui.screens.WinScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/**
 * Reads the original vanilla completion callback so the End exit portal
 * still returns the player to the world after our 20-second poem.
 */
@Mixin(WinScreen.class)
public interface WinScreenAccessor {
    @Accessor("poem")
    boolean shenronvoid$isPoem();

    @Accessor("onFinished")
    Runnable shenronvoid$getOnFinished();
}
