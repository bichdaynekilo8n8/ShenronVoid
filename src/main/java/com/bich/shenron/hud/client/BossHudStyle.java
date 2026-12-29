package com.bich.shenron.hud.client;

import com.bich.shenron.client.renderer.SharedVfx;
import com.bich.shenron.world.altar.CovenantClientConfig;
import net.minecraft.util.FastColor;

/** Contrast and phase lighting shared by the authored boss plates. */
public final class BossHudStyle {
    public static int accent(SharedVfx.Profile profile, float charge) {
        return FastColor.ARGB32.lerp(Math.clamp(charge, 0, 1), profile.edgeColor(), profile.coreColor());
    }

    public static int phaseAccent(int normal, SharedVfx.Profile profile, float transition) {
        float cap = CovenantClientConfig.REALITY_REDUCED_FLASH.get() ? .21f : .48f;
        return FastColor.ARGB32.lerp(cap * Math.clamp(transition, 0, 1), normal, profile.coreColor());
    }

    public static float phaseGlow(double age) {
        double t = Math.clamp(age / 16, 0, 1);
        return (float) (Math.sin(Math.PI * t) * (1 - .37 * t));
    }

    private BossHudStyle() {}
}
