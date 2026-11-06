package com.bich.shenron.combat;

import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectCategory;

/** Visible, milk-removable status. The level scheduler owns its independent 10-tick damage clock. */
public final class VortexEffect extends MobEffect {
    public VortexEffect() { super(MobEffectCategory.HARMFUL, 0x8775D9); }
}
