package com.bich.shenron.combat;

import com.bich.shenron.entity.ShenronBossEntity;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.phys.Vec3;

/** Shield cues are emitted only from committed shield state transitions. */
public final class ShenronShieldEffects {
    private ShenronShieldEffects() {}

    public static void onShieldHit(ShenronBossEntity boss, Vec3 source, float shieldDamage) {
        if (!(boss.level() instanceof ServerLevel level)) return;
        Vec3 center = boss.getBoundingBox().getCenter();
        Vec3 from = source == null ? center.subtract(boss.getLookAngle().scale(3)) : source;
        Vec3 contact = boss.getBoundingBox().clip(from, center).orElse(center);
        SkillMomentPacket.instant(level, SkillMomentPacket.Kind.SHIELD_CONTACT, boss.getId(), from, contact,
                Math.min(1.7F, .58F + shieldDamage * .01F));
        sound(level, boss, SoundEvents.AMETHYST_BLOCK_HIT, .9F, .65F);
    }

    public static void onShieldBreak(ShenronBossEntity boss) {
        if (!(boss.level() instanceof ServerLevel level)) return;
        Vec3 center = boss.getBoundingBox().getCenter();
        SkillMomentPacket.instant(level, SkillMomentPacket.Kind.SHIELD_BREAK, boss.getId(),
                center, center, Math.max(.7F, boss.getBbWidth() * .57F));
        sound(level, boss, SoundEvents.SHIELD_BREAK, 1.8F, .55F);
    }

    public static void onShieldRegenerated(ShenronBossEntity boss) {
        if (!(boss.level() instanceof ServerLevel level)) return;
        Vec3 center = boss.getBoundingBox().getCenter();
        SkillMomentPacket.instant(level, SkillMomentPacket.Kind.SHIELD_REFORM, boss.getId(),
                center, center, Math.max(.7F, boss.getBbWidth() * .68F));
        sound(level, boss, SoundEvents.BEACON_ACTIVATE, 1.25F, .72F);
    }

    private static void sound(ServerLevel level, ShenronBossEntity boss, SoundEvent sound, float volume, float pitch) {
        level.playSound(null, boss.getX(), boss.getY(), boss.getZ(), sound, SoundSource.HOSTILE, volume, pitch);
    }
}
