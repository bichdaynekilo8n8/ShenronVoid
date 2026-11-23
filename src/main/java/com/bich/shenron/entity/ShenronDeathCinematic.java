package com.bich.shenron.entity;

import com.bich.shenron.registry.ModSounds;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;

/** Sparse, one-shot server audio cues. The synchronized actor clock owns all client geometry. */
public final class ShenronDeathCinematic {
    private ShenronDeathCinematic() { }
    private static void cue(ServerLevel level, ShenronBossEntity boss, SoundEvent sound, float volume, float pitch) {
        level.playSound(null,boss.getX(),boss.getY()+1.2,boss.getZ(),sound,SoundSource.HOSTILE,volume,pitch);
    }
    public static void startCharge(ServerLevel level,ShenronBossEntity boss,int duration) {
        cue(level,boss,ModSounds.SOVEREIGN_FRACTURE.get(),.85F,.8F);
    }
    public static void tickCharge(ServerLevel level,ShenronBossEntity boss,int tick,int duration) {
        if(tick==52||tick==85) cue(level,boss,ModSounds.SOVEREIGN_FRACTURE.get(),.65F,.85F);
        if(tick==112||tick==144) cue(level,boss,ModSounds.SOVEREIGN_HEARTBEAT.get(),.6F,.8F);
        if(tick==162) cue(level,boss,ModSounds.SOVEREIGN_CHARGE.get(),.75F,1.2F);
        // Last ten ticks intentionally have no cue. Client mixing cuts any remaining tail.
    }
    public static void detonate(ServerLevel level,ShenronBossEntity boss,int duration) {
        cue(level,boss,ModSounds.SOVEREIGN_RELEASE.get(),1.25F,.85F);
    }
    public static void tick(ServerLevel level,ShenronBossEntity boss,int tick) {
        if(tick==62||tick==102||tick==245||tick==270)
            cue(level,boss,ModSounds.SOVEREIGN_FRACTURE.get(),tick<120?.65F:.35F,.8F);
        if(tick==125||tick==180||tick==240||tick==300)
            cue(level,boss,ModSounds.SOVEREIGN_HEARTBEAT.get(),.5F*(1-tick/400F),.8F);
    }

    /** Bright airborne showers accompany all fifty physical XP bursts. */
    public static void spawnRewardBurst(ServerLevel level, double x, double y,
                                        double z, int wave) {
        level.sendParticles(ParticleTypes.END_ROD, x, y, z,
                wave == 0 ? 100 : 26,
                2.0D, 1.6D, 2.0D, 0.18D);
        level.sendParticles(ParticleTypes.FIREWORK, x, y, z,
                wave == 0 ? 45 : 8,
                1.2D, 1.0D, 1.2D, 0.17D);
        // A small cloud of vanilla green/gold totem specks supplements the
        // real XP orb renderer, at much lower network and entity cost.
        level.sendParticles(ParticleTypes.TOTEM_OF_UNDYING, x, y, z,
                wave == 0 ? 36 : 6,
                1.4D, 1.1D, 1.4D, 0.12D);
        if (wave % 5 == 0) {
            level.sendParticles(ParticleTypes.EXPLOSION, x, y, z,
                    4, 1.1D, 1.1D, 1.1D, 0.05D);
        }
        if (wave == 0) {
            level.sendParticles(ParticleTypes.FLASH, x, y, z,
                    2, 0.0D, 0.0D, 0.0D, 0.0D);
        }
    }
}
