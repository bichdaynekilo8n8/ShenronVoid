package com.bich.shenron.world;

import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.effect.MobEffectInstance;
import net.neoforged.neoforge.common.EffectCure;

import java.util.Set;

/** HUD status for ambient conditions. The server owns the independent damage timer. */
public final class NoOxygenEffect extends MobEffect {
    public NoOxygenEffect() {
        super(MobEffectCategory.HARMFUL, 0x6F9DAC);
    }

    @Override
    public void fillEffectCures(Set<EffectCure> cures, MobEffectInstance effect) {
        // The atmosphere persists while the player stays in the dimension.
    }
}
