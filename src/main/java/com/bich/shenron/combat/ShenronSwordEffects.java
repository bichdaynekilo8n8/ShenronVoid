package com.bich.shenron.combat;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.phys.Vec3;

/** Bounded effects use the same FK grip, locked direction and sampled contact as damage/rendering. */
public final class ShenronSwordEffects {
    private ShenronSwordEffects() { }
    public static void charge(ServerLevel level, Vec3 anchor, Vec3 facing, double scale, int age,
                              double floor, double multiplier) {
        if (age == 20 || age == ShenronSwordRules.LOCK) level.playSound(null, BlockPos.containing(anchor),
                SoundEvents.BEACON_ACTIVATE, SoundSource.HOSTILE, 1.6F, .55F);
        if (age == 191) level.playSound(null, BlockPos.containing(anchor), SoundEvents.PLAYER_ATTACK_SWEEP,
                SoundSource.HOSTILE, 2F, .55F);
    }
    public static void earthshatterImpact(ServerLevel level, Vec3 point, boolean grounded, EarthshatterWave.Profile profile) {
        boolean giant = profile == EarthshatterWave.Profile.SOVEREIGN;
        if (grounded) {
            level.playSound(null, BlockPos.containing(point.add(0, -.05, 0)), SoundEvents.GENERIC_EXPLODE.value(),
                    SoundSource.HOSTILE, giant ? 4F : 2F, .5F);
        } else {
            SkillMomentPacket.instant(level, giant ? SkillMomentPacket.Kind.GIANT_SHADOW_IMPACT
                    : SkillMomentPacket.Kind.SWORD_IMPACT, 0, point, point, giant ? 3.2F : 1.4F);
        }
    }
    public static void dissolve(ServerLevel level, Vec3 anchor, Vec3 facing, double scale, int age, double floor) {
    }
}
