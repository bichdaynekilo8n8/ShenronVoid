package com.bich.shenron.mixin.client;

import net.minecraft.client.gui.screens.WinScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(WinScreen.class)
public interface WinScreenAccessor {
    @Accessor("poem")
    boolean shenronvoid$isPoem();

}
