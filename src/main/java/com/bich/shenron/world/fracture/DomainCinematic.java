package com.bich.shenron.world.fracture;

import com.bich.shenron.world.fracture.abyssal.WRSounds;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.phys.Vec3;
import static com.bich.shenron.world.fracture.FractureTimeline.smooth;

/** Scripted poses are restricted to the formation before control returns to the boss. */
final class DomainCinematic {
    private DomainCinematic() {}
    static void path(DomainInstance d, EnderDragon dragon) {
        d.flightStart = dragon.position();
        var direction = d.center.subtract(dragon.position()).multiply(1, 0, 1).normalize();
        if (direction.lengthSqr() < .01) direction = new Vec3(1, 0, 0);
        d.flightEnd = dragon.position().add(direction.scale(64)).add(0, Math.max(10, 119 - dragon.getY()), 0);
    }
    static void reveal(DomainInstance d,ServerLevel level,LivingEntity boss,int age) {
        if(d.layout.ruin()) {
            double lift=Math.min(18,d.layout.top()-13)*smooth(age,0,30);
            var at=new Vec3(d.trial.origin.x,d.center.y+7+lift,d.trial.origin.z);
            if(DomainBoundary.safe(d,boss,level,at)) boss.setPos(at);
            if(age==1) boss.playSound(SoundEvents.WITHER_AMBIENT,1.4f,.55f);
        } else if(age==1 || age==10 || age==20) {
            int r=d.layout.inner()/2;
            var at=net.minecraft.core.BlockPos.containing(d.center).offset(age==1?r:age==10?-r:0,0,age==20?r:0);
            GuardianAppearance.heartbeat(boss);
            level.playSound(null,at,SoundEvents.SCULK_CATALYST_BLOOM,SoundSource.HOSTILE,2,.6f+.02f*age);
        }
    }
    static void tick(DomainInstance d, ServerLevel level, LivingEntity boss, int beat) {
        int last = d.lastBeat;
        if (beat <= last || d.state != DomainTimeline.State.FORMING) return;
        d.lastBeat = beat;
        switch (d.energy) {
            case ABYSSAL -> {
                if (last < 3 && beat >= 3) boss.playSound(WRSounds.BOSS_ROAR.get(), 2.4f, .77f);
                if (last < 100 && beat >= 100) boss.playSound(SoundEvents.SCULK_BLOCK_CHARGE, 2.2f, .55f);
                if(last<65 && beat>=65) boss.playSound(SoundEvents.WARDEN_SONIC_CHARGE,2,.65f);
                if(last<199 && beat>=199) boss.playSound(WRSounds.BOSS_SLAM.get(),2,.6f);
                if (beat < 225 && beat % Math.max(6,20-beat/16) == 0) {
                    GuardianAppearance.heartbeat(boss);
                    boss.playSound(WRSounds.BOSS_HEARTBEAT.get(), 1.6f, .68f + beat * .002f);
                }
            }
            case DESTRUCTION -> {
                if(last<3 && beat>=3) boss.playSound(SoundEvents.WITHER_AMBIENT,1.9f,.54f);
                if(last<98 && beat>=98) boss.playSound(SoundEvents.WITHER_SPAWN,1.9f,.57f);
            }
            case ETERNITY -> {
                if (!(boss instanceof EnderDragon dragon)) return;
                if (d.flightStart == null) path(d, dragon);
                if (beat >= 320 && com.bich.shenron.reborn.world.EternityArena.get(level).committed()) {
                    var layout = com.bich.shenron.reborn.world.EternityArena.layout(level);
                    var ahead = d.flightEnd.add(0, Math.max(0, layout.highest() + 19 - d.flightEnd.y), 0);
                    com.bich.shenron.reborn.monster.ai.FlightController.forming(dragon, ahead, level.getGameTime());
                    if (last < 320) dragon.playSound(SoundEvents.ENDER_DRAGON_GROWL, 4, .72f);
                }
            }
        }
    }
}
