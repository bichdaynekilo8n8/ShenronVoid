package com.bich.shenron.combat;

import com.bich.shenron.entity.ShenronBossEntity;
import com.bich.shenron.registry.ModEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.PlayLevelSoundEvent;
import net.neoforged.neoforge.gametest.*;
import java.util.*;
import java.util.function.Consumer;

@GameTestHolder("shenronvoid") @PrefixGameTestTemplate(false)
public final class SilverAwakeningGameTests {
    @GameTest(template="empty",timeoutTicks=300)
    public static void silver200TicksRoarAndReleaseSurviveReload(GameTestHelper h){
        var at=h.absolutePos(new BlockPos(2403,100,3));
        for(int x=-20;x<=20;x++)for(int z=-20;z<=20;z++)h.getLevel().setBlock(at.offset(x,-1,z),Blocks.STONE.defaultBlockState(),2);
        for(int x=(at.getX()-20)>>4;x<=(at.getX()+20)>>4;x++)for(int z=(at.getZ()-20)>>4;z<=(at.getZ()+20)>>4;z++)h.getLevel().setChunkForced(x,z,true);
        var initial=ModEntities.SHENRON.get().create(h.getLevel());initial.setPos(Vec3.atBottomCenterOf(at));h.getLevel().addFreshEntity(initial);
        var state=new Object(){ShenronBossEntity b=initial;int roar,release,power,activate;boolean[] saved=new boolean[3];};
        Consumer<PlayLevelSoundEvent.AtPosition> sound=e->{
            if(e.getLevel()!=h.getLevel()||e.getSound()==null||e.getPosition().distanceToSqr(state.b.position())>100)return;
            var type=e.getSound().value();
            if(type==SoundEvents.WARDEN_SONIC_BOOM){state.roar++;h.assertTrue(state.b.getCinematicElapsed()==164,"roar commits at 164");}
            if(type==SoundEvents.GENERIC_EXPLODE.value()){state.release++;h.assertTrue(!state.b.isAwakening()&&state.b.getCombatPhase()==2,"shockwave only after t200 handoff");}
            if(type==SoundEvents.BEACON_POWER_SELECT)state.power++;
            if(type==SoundEvents.BEACON_ACTIVATE)state.activate++;
        };
        NeoForge.EVENT_BUS.addListener(sound);
        h.assertTrue(initial.awakenInsteadOfDying(initial.damageSources().mobAttack(initial)),"natural Silver Awakening starts");
        h.onEachTick(()->{
            var b=state.b;int elapsed=b.getCinematicElapsed();
            if(b.isSilverAwakening()){
                h.assertTrue(b.getY()-at.getY()<=1.5001,"entity lift remains capped at 1.5 blocks");
                if(elapsed<120)h.assertTrue(Math.abs(b.getY()-at.getY())<1e-5,"no early entity lift");
                h.assertTrue(state.release==0,"no pressure shockwave before t200");
                int[] checkpoints={163,165,199};
                for(int i=0;i<3;i++)if(!state.saved[i]&&elapsed>=checkpoints[i]){
                    state.saved[i]=true;CompoundTag saved=b.saveWithoutId(new CompoundTag());b.remove(Entity.RemovalReason.UNLOADED_TO_CHUNK);
                    state.b=ModEntities.SHENRON.get().create(h.getLevel());state.b.load(saved);h.getLevel().addFreshEntity(state.b);
                    h.assertTrue(state.b.getCinematicElapsed()==elapsed,"reload keeps committed work");return;
                }
                return;
            }
            h.assertTrue(state.roar==1&&state.release==1&&state.power==2&&state.activate==2,"SFX preserved exactly once");
            for(boolean saved:state.saved)h.assertTrue(saved,"all boundary reloads ran");
            h.assertTrue(b.getHealth()==1200&&b.getShield()==6000&&!b.isNoAi()&&!b.isInvulnerable()&&!b.isNoGravity(),"original HP/shield/combat handoff");
            var receipt=new SilverAwakeningReceipt(h.getLevel().dimension().location(),b.getUUID(),b.getId(),h.getLevel().getGameTime(),b.position().add(0,1,0));
            var wire=new RegistryFriendlyByteBuf(io.netty.buffer.Unpooled.buffer(),h.getLevel().registryAccess());
            try{SilverAwakeningReceipt.CODEC.encode(wire,receipt);var decoded=SilverAwakeningReceipt.CODEC.decode(wire);
                h.assertTrue(decoded.equals(receipt),"completion receipt retains exact UUID/time/world origin");
                Vec3 fixed=decoded.origin();b.setPos(b.position().add(20,0,0));
                h.assertTrue(decoded.origin().equals(fixed),"tail does not follow the boss after handoff");
            }finally{wire.release();}
            // Loading the completed entity cannot replay the roar or release.
            b.load(b.saveWithoutId(new CompoundTag()));h.assertTrue(!b.isSilverAwakening(),"completed reload remains completed");
            NeoForge.EVENT_BUS.unregister(sound);b.discard();h.succeed();
        });
    }
}
