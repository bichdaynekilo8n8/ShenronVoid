package com.bich.shenron.client.renderer;

import com.bich.shenron.ShenronMod;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.phys.Vec3;

import java.util.EnumSet;
import java.util.Set;

/** One failure per cue per resource generation. */
final class PhotonCombatVfx {
    private static final Set<CombatBursts.Cue> failed = EnumSet.noneOf(CombatBursts.Cue.class);

    private PhotonCombatVfx() {}

    static Runnable play(ClientLevel level, CombatBursts.Cue cue, BurstEmitter.Style style,
                         BurstEmitter.Preset preset, int count, Vec3 position, Vec3 direction, long seed) {
        if (!PhotonSkillVfx.available() || failed.contains(cue)) return null;
        try {
            return PhotonCombatRuntime.play(level, cue.name(), style, preset, count, position, direction, seed, BurstEmitter.impact(cue));
        } catch (RuntimeException | LinkageError failure) {
            if (failed.add(cue)) ShenronMod.LOGGER.warn("Photon burst {} disabled until reload", cue, failure);
            return null;
        }
    }

    static void reload() {
        failed.clear();
        if (PhotonSkillVfx.available()) PhotonCombatRuntime.reload();
    }
}
