package com.bich.shenron.combat;

import com.bich.shenron.entity.ShenronBossEntity;
import com.bich.shenron.registry.ModEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.PlayLevelSoundEvent;
import net.neoforged.neoforge.gametest.*;
import java.util.function.Consumer;

@GameTestHolder("shenronvoid") @PrefixGameTestTemplate(false)
public final class AbyssalAwakeningGameTests {
    @GameTest(template="empty",timeoutTicks=520)
    public static void abyssalSfxMovementAnd400TickHandoff(GameTestHelper h){run(h,false);}
    @GameTest(template="empty",timeoutTicks=520)
    public static void abyssalAlreadyAirborneKeepsStartHeight(GameTestHelper h){run(h,true);}
    private static void run(GameTestHelper h,boolean airborne){
        BlockPos at=h.absolutePos(new BlockPos(2703+(airborne?100:0),100,3));
        for(int x=-16;x<=16;x++)for(int z=-16;z<=16;z++)h.getLevel().setBlock(at.offset(x,-1,z),Blocks.STONE.defaultBlockState(),2);
        for(int x=(at.getX()-16)>>4;x<=(at.getX()+16)>>4;x++)for(int z=(at.getZ()-16)>>4;z<=(at.getZ()+16)>>4;z++)h.getLevel().setChunkForced(x,z,true);
        var initial=ModEntities.SHENRON.get().create(h.getLevel());
        initial.configurePhaseForCommand(2,null);initial.setPos(Vec3.atBottomCenterOf(at).add(0,airborne?8:0,0));
        h.getLevel().addFreshEntity(initial);double startY=initial.getY();
        var state=new Object(){ShenronBossEntity b=initial;int entry,sonic,finish;boolean laterLift;boolean[] saved=new boolean[5];};
        Consumer<PlayLevelSoundEvent.AtPosition> sound=e->{
            if(e.getLevel()!=h.getLevel()||e.getSound()==null||e.getPosition().distanceToSqr(state.b.position())>64)return;
            var type=e.getSound().value();
            if(type==SoundEvents.BEACON_ACTIVATE){state.entry++;h.assertTrue(Math.abs(e.getOriginalPitch()-.58F)<1e-5,"entry pitch unchanged");}
            if(type==SoundEvents.WARDEN_SONIC_BOOM){
                int t=state.b.getCinematicElapsed();h.assertTrue(t==80||t==180||t==300,"original sonic milestones");
                h.assertTrue(Math.abs(e.getOriginalPitch()-(.72+t/400D*.35))<1e-5,"original sonic pitch");state.sonic++;
            }
            if(type==SoundEvents.WITHER_SPAWN){state.finish++;h.assertTrue(!state.b.isPhase3Awakening(),"finish flag released");}
        };
        NeoForge.EVENT_BUS.addListener(sound);
        h.assertTrue(initial.enterPhaseThreeInsteadOfDying(initial.damageSources().mobAttack(initial)),"natural phase 2 lethal transition");
        h.assertTrue(initial.getCombatPhase()==3&&initial.isInvulnerable(),"phase and protection set at entry");
        h.onEachTick(()->{
            var b=state.b;int t=b.getCinematicElapsed();
            if(b.isPhase3Awakening()){
                h.assertTrue(b.isInvulnerable()&&b.isNoGravity(),"ritual keeps protection and flight");
                h.assertTrue(b.getY()>=startY-1e-5&&b.getY()<=startY+4.033,"ascent preserves baseline cap condition");
                if(t<120)h.assertTrue(Math.abs(b.getY()-startY)<1e-5,"no early rise or grounding airborne entry");
                if(t>200&&t<240&&b.getDeltaMovement().y>.031)state.laterLift=true;
                h.assertTrue(state.finish==0,"no premature finish");
                int[] checkpoints={79,81,179,301,399};
                for(int i=0;i<checkpoints.length;i++)if(!state.saved[i]&&t>=checkpoints[i]){
                    state.saved[i]=true;var tag=b.saveWithoutId(new CompoundTag());b.remove(Entity.RemovalReason.UNLOADED_TO_CHUNK);
                    state.b=ModEntities.SHENRON.get().create(h.getLevel());state.b.load(tag);h.getLevel().addFreshEntity(state.b);
                    h.assertTrue(state.b.getCinematicElapsed()==t,"reload retains committed tick");return;
                }
                return;
            }
            h.assertTrue(state.entry==1&&state.sonic==3&&state.finish==1,"SFX exactly once across reload");
            for(boolean saved:state.saved)h.assertTrue(saved,"all reload checkpoints executed");
            h.assertTrue(state.laterLift,"existing flight continues after tick 200");
            h.assertTrue(b.getCombatPhase()==3&&!b.isInvulnerable()&&!b.isNoAi()&&!b.isInvisible()&&b.isNoGravity(),"P3 airborne combat handoff");
            h.assertTrue(b.getHealth()==b.getMaxHealth()&&b.getShield()==b.getMaxShield(),"original HP/shield");
            NeoForge.EVENT_BUS.unregister(sound);b.discard();h.succeed();
        });
    }
}
