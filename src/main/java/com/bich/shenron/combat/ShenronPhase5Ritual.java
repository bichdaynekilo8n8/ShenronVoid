package com.bich.shenron.combat;

import com.bich.shenron.entity.ShenronBossEntity;
import com.bich.shenron.registry.ModSounds;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;

/** Existing server SFX track. The synced remaining counter is still the only ritual clock. */
public final class ShenronPhase5Ritual {
    private ShenronPhase5Ritual() { }
    public static int heartbeatTick(int index){return 107+26*index;}
    // Supplied OGG's strongest 10ms RMS window is 80–90ms after start (STB decode).
    public static int heartbeatCueTick(int index){return heartbeatTick(index)-2;}
    public static int committedMask(int elapsed){
        int mask=0;for(int bit=0;bit<19;bit++)if(cueTick(bit)<=elapsed)mask|=1<<bit;return mask;
    }
    private static int cueTick(int bit){return bit==0?1:bit==1?60:bit<=4?heartbeatCueTick(bit-2):bit<=15?178+(bit-5)*4:bit==16?220:bit==17?300:ShenronPhase5Rules.RELEASE;}
    public static void tick(ServerLevel level,ShenronBossEntity boss,int tick){
        boss.syncRebirthFarewell(tick);
        if(tick==1)cue(level,boss,0,ModSounds.SOVEREIGN_FRACTURE.get(),1.8F,1);
        if(tick==60)cue(level,boss,1,ModSounds.SOVEREIGN_REBIRTH.get(),1.6F,1);
        for(int i=0;i<3;i++)if(tick==heartbeatCueTick(i))cue(level,boss,2+i,ModSounds.SOVEREIGN_HEARTBEAT.get(),1.3F,1);
        if(tick>=178&&tick<=218&&(tick-178)%4==0)
            cue(level,boss,5+(tick-178)/4,ModSounds.SOVEREIGN_ARMOR_LOCK.get(),.65F,.85F+(tick-178)*.008F);
        if(tick==220)cue(level,boss,16,SoundEvents.BEACON_POWER_SELECT,1.5F,.65F);
        if(tick==300)cue(level,boss,17,ModSounds.SOVEREIGN_CHARGE.get(),1.7F,1);
        if(tick==ShenronPhase5Rules.RELEASE)release(level,boss);
    }
    private static void cue(ServerLevel level,ShenronBossEntity boss,int bit,SoundEvent sound,float volume,float pitch){
        if(!boss.claimRebirthCue(bit))return;
        var at=bit==0?boss.getRebirthSoulOrigin(0):boss.position().add(0,1.2,0);
        level.playSound(null,at.x,at.y,at.z,sound,SoundSource.HOSTILE,volume,pitch);
    }
    public static void release(ServerLevel level,ShenronBossEntity boss){cue(level,boss,18,ModSounds.SOVEREIGN_RELEASE.get(),3,1);}
    /** Binary/source compatibility. This cinematic never exerts force. */
    public static void pullPlayers(ServerLevel level,ShenronBossEntity boss) { }
}
