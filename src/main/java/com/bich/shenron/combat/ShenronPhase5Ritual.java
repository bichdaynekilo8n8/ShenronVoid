package com.bich.shenron.combat;

import com.bich.shenron.entity.ShenronBossEntity;
import com.bich.shenron.registry.ModSounds;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;

/** The existing ritual's server track. All geometry is local, deterministic and harmless. */
public final class ShenronPhase5Ritual {
    private ShenronPhase5Ritual() {}

    public static void tick(ServerLevel level, ShenronBossEntity boss, int tick) {
        if (tick == 1) sound(level, boss, ModSounds.SOVEREIGN_FRACTURE.get(), 1.8F, 1.0F);
        if (tick == 60) sound(level, boss, ModSounds.SOVEREIGN_REBIRTH.get(), 1.6F, 1.0F);
        if (tick >= 100 && tick < 160 && (tick - 100) % 26 == 0)
            sound(level, boss, ModSounds.SOVEREIGN_HEARTBEAT.get(), 1.3F, 1.0F);
        if (tick >= 178 && tick <= 218 && (tick - 178) % 4 == 0)
            sound(level, boss, ModSounds.SOVEREIGN_ARMOR_LOCK.get(), .65F,
                    .85F + (tick - 178) * .008F);
        if (tick == 220) sound(level, boss, SoundEvents.BEACON_POWER_SELECT, 1.5F, .65F);
        if (tick == 300) sound(level, boss, ModSounds.SOVEREIGN_CHARGE.get(), 1.7F, 1.0F);
        if (tick == ShenronPhase5Rules.RELEASE) release(level, boss);
    }

    private static void sound(ServerLevel level, ShenronBossEntity boss,
                              SoundEvent sound, float volume, float pitch) {
        level.playSound(null, boss.getX(), boss.getY() + 1.2D, boss.getZ(),
                sound, SoundSource.HOSTILE, volume, pitch);
    }

    public static void release(ServerLevel level, ShenronBossEntity boss) {
        // No LightningBolt entity: even visual-only lightning can affect lightning rods.
        // No explode(), hurt(), knockback(), world-time/weather changes or terrain writes.
        sound(level, boss, ModSounds.SOVEREIGN_RELEASE.get(), 3.0F, 1.0F);
    }

    /** Kept for binary/source compatibility with integrations; cinematic exerts no force. */
    public static void pullPlayers(ServerLevel level, ShenronBossEntity boss) { }
}
