package com.bich.shenron.combat;

import com.bich.shenron.entity.*;
import com.bich.shenron.registry.*;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.*;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.PlayLevelSoundEvent;
import java.util.*;
import java.util.function.Consumer;

@GameTestHolder("shenronvoid") @PrefixGameTestTemplate(false)
public final class SovereignRebirthGameTests {
    private static ShenronBossEntity reload(GameTestHelper h,ShenronBossEntity boss,boolean legacy){
        var tag=boss.saveWithoutId(new CompoundTag());
        if(legacy)tag.remove("ShenronRebirthCueMask");
        var id=boss.getUUID();var anchor=boss.getRebirthAnchor();int t=boss.getCinematicElapsed();
        var body=boss.getRebirthBody();
        if(body!=null){
            var bodyTag=body.saveWithoutId(new CompoundTag());var bodyId=body.getUUID();
            body.remove(Entity.RemovalReason.UNLOADED_TO_CHUNK);
            var loadedBody=ModEntities.LINDVER.get().create(h.getLevel());loadedBody.load(bodyTag);h.getLevel().addFreshEntity(loadedBody);
            h.assertTrue(loadedBody.getUUID().equals(bodyId)&&loadedBody.getFarewellTicks()==t,"real farewell UUID and clock survive body unload");
        }
        boss.remove(Entity.RemovalReason.UNLOADED_TO_CHUNK);
        var restored=ModEntities.SHENRON.get().create(h.getLevel());restored.load(tag);h.getLevel().addFreshEntity(restored);
        h.assertTrue(restored.getUUID().equals(id)&&restored.getCinematicElapsed()==t,"UUID and clock survive unload");
        h.assertTrue(restored.getRebirthAnchor().equals(anchor),"fixed ground anchor survives reload during ascension");
        var replica=ModEntities.SHENRON.get().create(h.getLevel());replica.getEntityData().assignValues(restored.getEntityData().getNonDefaultValues());
        h.assertTrue(replica.getRebirthAnchor().equals(anchor)&&replica.getCinematicElapsed()==t,"late tracking includes anchor and current clock");
        return restored;
    }
    private static ShenronBossEntity encounter(GameTestHelper h,int x){
        var at=h.absolutePos(new BlockPos(x,100,3));
        for(int a=-24;a<=24;a++)for(int z=-24;z<=24;z++)h.getLevel().setBlock(at.offset(a,-1,z),Blocks.STONE.defaultBlockState(),2);
        for(int a=(at.getX()-24)>>4;a<=(at.getX()+24)>>4;a++)for(int z=(at.getZ()-24)>>4;z<=(at.getZ()+24)>>4;z++)h.getLevel().setChunkForced(a,z,true);
        var boss=ModEntities.SHENRON.get().create(h.getLevel());boss.setPos(Vec3.atBottomCenterOf(at));
        h.assertTrue(boss.configurePhaseForCommand(4,null),"initial linked Phase 4");h.getLevel().addFreshEntity(boss);return boss;
    }
    @GameTest(template="empty",timeoutTicks=100)
    public static void confirmedAirDeathUsesOneFarewellAnchor(GameTestHelper h){
        var boss=encounter(h,9003);var body=boss.getPhaseFourLindver();
        body.setPos(body.position().add(0,18,0));body.setNoGravity(true);
        h.assertTrue(body.hurt(body.damageSources().genericKill(),Float.MAX_VALUE),"actual body killed in air");
        // A confirmed receipt may reach the owner before the body's first tickDeath callback.
        PhaseFourEncounterData.get(h.getLevel()).recordDeath(body.getUUID(),boss.getUUID());boss.onLindverKilled(body.getUUID());
        h.runAfterDelay(4,()->{
            h.assertTrue(boss.isPhase5()&&boss.isPhaseFiveAwakening(),"one real death starts rebirth");
            h.assertTrue(Math.abs(boss.getY()-body.getFarewellAnchor().y)<1e-5,
                    "owner/farewell anchor agree after early receipt: owner="+boss.position()+" body="+body.getFarewellAnchor());
            boss.discard();body.discard();h.succeed();
        });
    }
    // Isolate the level sound listener from other tests that emit SOVEREIGN_RELEASE.
    @GameTest(template="empty",timeoutTicks=1000,batch="sovereign_rebirth_audio")
    public static void allCuesExactlyOnceAcrossBoundaryReloads(GameTestHelper h){
        var initial=encounter(h,9403);var body=initial.getPhaseFourLindver();
        var state=new Object(){ShenronBossEntity boss=initial;int checkpoint;boolean handedOff;int last=-1;int[] counts=new int[19];};
        int[] checkpoints={23,59,100,133,179,219,272,352,379,385,399};
        int[] cues={1,60,105,131,157,178,182,186,190,194,198,202,206,210,214,218,220,300,380};
        Consumer<PlayLevelSoundEvent.AtPosition> listener=e->{
            if(e.getLevel()!=h.getLevel()||e.getSound()==null||e.getPosition().distanceToSqr(state.boss.position())>144)return;
            var sound=e.getSound().value();
            boolean ritual=sound==ModSounds.SOVEREIGN_FRACTURE.get()||sound==ModSounds.SOVEREIGN_REBIRTH.get()
                    ||sound==ModSounds.SOVEREIGN_HEARTBEAT.get()||sound==ModSounds.SOVEREIGN_ARMOR_LOCK.get()
                    ||sound==ModSounds.SOVEREIGN_CHARGE.get()||sound==ModSounds.SOVEREIGN_RELEASE.get() && e.getOriginalVolume()==3F
                    ||sound==net.minecraft.sounds.SoundEvents.BEACON_POWER_SELECT;
            if(!ritual)return;
            int t=state.boss.getCinematicElapsed(),bit=-1;
            for(int i=0;i<cues.length;i++)if(cues[i]==t)bit=i;
            h.assertTrue(bit>=0,"SFX occurs only on canonical milestone: "+t);
            state.counts[bit]++;
        };
        NeoForge.EVENT_BUS.addListener(listener);
        body.hurt(body.damageSources().genericKill(),Float.MAX_VALUE);
        h.onEachTick(()->{
            var boss=state.boss;if(!boss.isPhase5())return;
            int t=boss.getCinematicElapsed();
            if(boss.isPhaseFiveAwakening()){
                h.assertTrue(t>=state.last,"clock never rewinds after reload");state.last=t;
                h.assertTrue(boss.getShield()==0&&!boss.canUseFullPhase5Skills()&&boss.isInvulnerable(),"baseline protection and no early combat/shield");
                if(t<60&&boss.getRebirthBody()!=null)h.assertTrue(boss.getRebirthBody().getFarewellTicks()==t,"actual body follows owner clock");
                // A second caller at the same milestone must not replay the sound.
                ShenronPhase5Ritual.tick(h.getLevel(),boss,t);
                if(state.checkpoint<checkpoints.length&&t>=checkpoints[state.checkpoint]){
                    state.checkpoint++;state.boss=reload(h,boss,t==133);
                    ShenronPhase5Ritual.tick(h.getLevel(),state.boss,t);
                }
                return;
            }
            if(!state.handedOff){
                // The subsequent Heavenly Punishment cast shares the release sound.
                NeoForge.EVENT_BUS.unregister(listener);
                state.handedOff=true;
                h.assertTrue(boss.getShield()==64000 && boss.getHealth()==boss.getMaxHealth(), "full health and shield at ritual handoff");
                h.assertTrue(boss.punishmentActive() && boss.punishmentTick()==400, "ritual clock hands off at tick 400");
            }
            if(boss.punishmentActive()){
                h.assertTrue(boss.isNoAi() && boss.isInvulnerable() && !boss.hasCinematicPose(), "cast locks outlive the ritual pose");
                return;
            }
            h.assertTrue(boss.punishmentTick()==-2,"cast finished exactly once");
            h.assertTrue(state.checkpoint==checkpoints.length,"all eleven boundary saves exercised");
            for(int i=0;i<cues.length;i++)h.assertTrue(state.counts[i]==1,"cue "+cues[i]+" exactly once: "+state.counts[i]);
            h.assertTrue(boss.getShield()==64000&&boss.getHealth()==boss.getMaxHealth(),"unchanged combat handoff");
            h.assertTrue(!boss.isNoAi()&&!boss.isInvisible()&&!boss.isInvulnerable()&&!boss.noPhysics,"no stale cinematic locks");
            boss.discard();h.succeed();
        });
    }
}
