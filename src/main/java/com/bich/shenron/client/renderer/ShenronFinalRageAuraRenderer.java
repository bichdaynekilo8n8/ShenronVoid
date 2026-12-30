package com.bich.shenron.client.renderer;

import com.bich.shenron.entity.ShenronBossEntity;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.phys.Vec3;

/** Deterministic, bounded client-only energy: no server particles or repeated sounds. */
public final class ShenronFinalRageAuraRenderer {
    private ShenronFinalRageAuraRenderer() { }

    static boolean active(ShenronBossEntity boss) {
        return boss.isFinalRage() && boss.isPhase5() && boss.isAlive() && !boss.isRemoved()
                && !boss.isDeathCinematic() && !boss.isDeathCharging();
    }

    static void sustain(ShenronBossEntity boss) {
        if (!(boss.level() instanceof ClientLevel world)) return;
        double scale = Math.clamp(boss.getScale(), .5, 2);
        double power = .38 + .62 * Math.clamp(boss.getFinalRageProgress(1), 0, 1);
        var origin = new VfxAttachment.Actor(boss, new Vec3(0, boss.getBbHeight() * .58, 0));
        CombatVfxReceipts.sustain(world, CombatVfxReceipts.key("shenron/final_rage", boss.getUUID(), 0, 5),
                origin, null, 1.08 * scale, 0xeb559f, .68 * power, false);
        layer(world, boss, .25 * scale, 1.34 * scale, power * .48);
    }

    private static void layer(ClientLevel level, ShenronBossEntity boss, double height, double scale, double power) {
        var key = new VfxDirector.Key(SharedVfx.id("aura"), boss.getUUID(), 0);
        var source = new VfxAttachment.Actor(boss, new Vec3(0, height, 0));
        var intensity = new SharedVfx.Envelope(power, power, power, SharedVfx.Easing.SMOOTH);
        SharedVfx.sustain(level, key, source, new SharedVfx.Options(null, null, SharedVfx.Playback.CONTINUOUS,
                0, scale, 0, 0x9e42cc, intensity, SharedVfx.Lod.AUTO, null, false, false, false, SharedVfx.Profile.ETERNITY));
    }
}
