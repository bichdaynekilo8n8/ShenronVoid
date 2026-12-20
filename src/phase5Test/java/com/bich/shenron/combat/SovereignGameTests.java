package com.bich.shenron.combat;

import com.bich.shenron.command.CommandImmortality;
import com.bich.shenron.entity.ShenronBossEntity;
import com.bich.shenron.entity.WardenMinionEntity;
import com.bich.shenron.entity.ai.ShenronPhase2CombatGoal;
import com.bich.shenron.registry.ModEntities;
import com.bich.shenron.temporal.TemporalDominion;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.*;
import java.util.*;

@GameTestHolder("shenronvoid") @PrefixGameTestTemplate(false)
public final class SovereignGameTests {
    static BlockPos arena(GameTestHelper h,int x,int radius){
        var at=h.absolutePos(new BlockPos(x,100,3));h.getLevel().getServer().setDifficulty(net.minecraft.world.Difficulty.NORMAL,true);
        for(int i=-radius;i<=radius;i++)for(int z=-radius;z<=radius;z++)h.getLevel().setBlock(at.offset(i,-1,z),Blocks.STONE.defaultBlockState(),2);
        for(int cx=(at.getX()-radius)>>4;cx<=(at.getX()+radius)>>4;cx++)for(int cz=(at.getZ()-radius)>>4;cz<=(at.getZ()+radius)>>4;cz++)h.getLevel().setChunkForced(cx,cz,true);
        return at;
    }
    static ShenronBossEntity boss(GameTestHelper h,BlockPos at,boolean noAi){
        var b=ModEntities.SHENRON.get().create(h.getLevel());b.configurePhaseForCommand(5,null);b.setPos(Vec3.atBottomCenterOf(at));b.setNoAi(noAi);h.getLevel().addFreshEntity(b);return b;
    }
    static LivingEntity pig(GameTestHelper h,Vec3 at,boolean immortal){
        var p=EntityType.PIG.create(h.getLevel());p.setNoAi(true);p.setNoGravity(true);p.setPos(at);
        p.getAttribute(Attributes.MAX_HEALTH).setBaseValue(10000);p.setHealth(10000);h.getLevel().addFreshEntity(p);if(immortal)CommandImmortality.set(p,true);return p;
    }
    static void hp(ShenronBossEntity b,float value){try{var m=ShenronBossEntity.class.getDeclaredMethod("setHealthFromBossLogic",float.class);m.setAccessible(true);m.invoke(b,value);}catch(Exception e){throw new AssertionError(e);}}

    @GameTest(template="empty",timeoutTicks=100)
    public static void multiplayerRolesAndSharedConstraints(GameTestHelper h)throws Exception{
        var level=h.getLevel();var at=arena(h,5203,30);
        var field=net.minecraft.server.players.PlayerList.class.getDeclaredField("playersByUUID");field.setAccessible(true);
        @SuppressWarnings("unchecked") var online=(Map<UUID,net.minecraft.server.level.ServerPlayer>)field.get(level.getServer().getPlayerList());
        var first=new net.neoforged.neoforge.common.util.FakePlayer(level,new com.mojang.authlib.GameProfile(UUID.randomUUID(),"SovereignA"));
        var second=new net.neoforged.neoforge.common.util.FakePlayer(level,new com.mojang.authlib.GameProfile(UUID.randomUUID(),"SovereignB"));
        var actors=new ArrayList<Entity>();
        try{
            for(var player:List.of(first,second)){
                player.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);player.setNoGravity(true);
                player.setPos(Vec3.atBottomCenterOf(at).add(player==first?12:-12,0,0));online.put(player.getUUID(),player);level.addNewPlayer(player);
            }
            var b=boss(h,at,true);actors.add(b);b.setTarget(first);
            h.assertTrue(ShenronPhase5Mirror.supportTarget(b,first)==second,"support selects a different online opponent");
            h.assertTrue(ShenronWardenSummon.summon(b),"Skill 31 summons a group on safe floors");
            var wardens=level.getEntitiesOfClass(net.minecraft.world.entity.monster.warden.Warden.class,b.getBoundingBox().inflate(32),ShenronWardenSummon::marked);actors.addAll(wardens);
            h.assertTrue(wardens.size()==8 && wardens.stream().allMatch(w -> w instanceof WardenMinionEntity
                            && w.hasPose(Pose.EMERGING) && w.getMaxHealth()==1_000_000F
                            && w.getAttributeValue(Attributes.ATTACK_DAMAGE)==1_000D),
                    "all eight use the new entity type with the original summon stats and emergence");
            var firstMinion=wardens.getFirst();
            var natural=EntityType.WARDEN.create(level);
            h.assertTrue(!ShenronWardenSummon.marked(natural) && natural.getMaxHealth()==500F
                            && natural.canTargetEntity(first) && !natural.canTargetEntity(firstMinion),
                    "vanilla Wardens keep their attributes and target rules");
            var nativeDimensions=natural.getType().getDimensions();
            var minionDimensions=firstMinion.getType().getDimensions();
            h.assertTrue(nativeDimensions.width()==minionDimensions.width() && nativeDimensions.height()==minionDimensions.height()
                            && nativeDimensions.attachments().get(EntityAttachment.WARDEN_CHEST,0,0)
                            .equals(minionDimensions.attachments().get(EntityAttachment.WARDEN_CHEST,0,0))
                            && natural.getLootTable().equals(firstMinion.getLootTable()),
                    "minions inherit vanilla Warden dimensions, sonic origin and loot");
            var restored=ModEntities.WARDEN_MINION.get().create(level);
            restored.load(firstMinion.saveWithoutId(new CompoundTag()));
            h.assertTrue(ShenronWardenSummon.marked(restored) && b.isAlliedTo(restored)
                            && restored.getPersistentData().getLong("ShenronWardenExpiresAt")
                            == firstMinion.getPersistentData().getLong("ShenronWardenExpiresAt"),
                    "minion ownership and expiration survive saving and loading");
            int a=0,c=0;
            for(var w:wardens){var target=w.getBrain().getMemory(net.minecraft.world.entity.ai.memory.MemoryModuleType.ATTACK_TARGET).orElse(null);if(target==first)a++;if(target==second)c++;}
            h.assertTrue(a==4&&c==4,"Wardens split pressure across two players: "+a+"/"+c);
            h.assertTrue(ShenronPhase5Mirror.conflicts(b,"ABSOLUTE_ANNIHILATION"),"support pressure cannot pin targets into an Ultimate");
            h.assertTrue(ShenronPhase5Mirror.summon(level,b,first),"native Mirror summons");
            var mirrors=level.getEntitiesOfClass(ShenronBossEntity.class,b.getBoundingBox().inflate(32),ShenronBossEntity::isPhase5Mirror);actors.addAll(mirrors);
            h.assertTrue(mirrors.size()==1&&mirrors.getFirst().getTarget()==second,"Mirror attacks the other opponent");
            h.assertTrue(ShenronPhase5Mirror.conflicts(b,"METEOR_SHOWER"),"shared Mirror/meteor/vortex pressure budget enforced");
            h.assertTrue(TemporalDominion.begin(b)&&ShenronPhase5Mirror.conflicts(mirrors.getFirst(),"TEMPORAL_DOMAIN"),"time exclusion covers both brains");
            ShenronStunHandler.stun(first,60,10);
            h.assertTrue(ShenronPhase5Mirror.conflicts(b,"ABSOLUTE_COMMAND")&&ShenronPhase5Mirror.conflicts(b,"REALITY_INVERSION"),"no orders/inversion against a stunned player");
            online.remove(first.getUUID());h.assertTrue(!b.isValidCombatTarget(first),"disconnected instance rejected");
            System.out.println("SOVEREIGN_MULTIPLAYER_PASS wardenTargets=4/4 mirrorRole=true sharedConstraints=true disconnect=true");
        }finally{
            for(Entity actor:actors)actor.discard();
            for(var player:List.of(first,second)){online.remove(player.getUUID());level.removePlayerImmediately(player,Entity.RemovalReason.DISCARDED);}
        }
        h.succeed();
    }

    @GameTest(template="empty",timeoutTicks=560)
    public static void shieldUsesWorldTicksAndSurvivesReload(GameTestHelper h)throws Exception{
        // Deliberately invoke the production method three times per frame, without a second entity scheduler.
        var initial=ModEntities.SHENRON.get().create(h.getLevel());initial.configurePhaseForCommand(5,null);
        initial.setShield(63990);
        h.assertTrue(initial.getMaxHealth()==6400&&initial.getMaxShield()==64000,"Phase 5 HP/shield unchanged");
        h.assertTrue(initial.getShieldRegenerationDelay()==480,"broken shield waits 24 seconds");
        h.assertTrue(initial.calculateIncomingShieldDamage(Float.MAX_VALUE)==6400
                &&ShenronDamageRules.capIncomingDamage(Float.MAX_VALUE)<=320,"original ten-percent Ether and five-percent HP ceilings");
        var regen=ShenronBossEntity.class.getDeclaredMethod("tickShieldRegeneration");regen.setAccessible(true);
        long started=h.getLevel().getGameTime();
        var state=new Object(){ShenronBossEntity body=initial;boolean broken,reloaded;long breakAt;float previous=63990;long lastMend=Long.MIN_VALUE;};
        h.onEachTick(()->{
            long now=h.getLevel().getGameTime(),age=now-started;
            try{for(int i=0;i<3;i++)regen.invoke(state.body);}catch(Exception e){throw new AssertionError(e);}
            float shield=state.body.getShield();
            if(!state.broken){
                if(shield>state.previous){
                    h.assertTrue(shield-state.previous==2,"exactly two shield per mend despite triple invocation");
                    if(state.lastMend!=Long.MIN_VALUE)h.assertTrue(now-state.lastMend==10,"half-second world-clock mend interval");state.lastMend=now;
                }
                state.previous=shield;
                if(age>=30){state.body.setShield(0);state.broken=true;state.breakAt=now;}
            }else{
                long elapsed=now-state.breakAt;
                if(elapsed<480)h.assertTrue(shield==0,"no restoration before 480 world ticks: "+elapsed);
                if(elapsed==240&&!state.reloaded){
                    var saved=state.body.saveWithoutId(new net.minecraft.nbt.CompoundTag());
                    var restored=ModEntities.SHENRON.get().create(h.getLevel());restored.load(saved);state.body=restored;state.reloaded=true;
                }
                if(elapsed==480){h.assertTrue(state.reloaded&&shield==64000,"original full restoration occurs at 480, including reload");
                    System.out.println("SOVEREIGN_SHIELD_PASS hp=6400 shield=64000 mend=2/10 breakDelay=480 tripleDedup=true reload=true");h.succeed();}
            }
        });
    }

    @GameTest(template="empty",timeoutTicks=1250)
    public static void allThirtyFiveExecutors(GameTestHelper h){
        var source=h.getLevel().getServer().createCommandSourceStack().withLevel(h.getLevel()).withPermission(2);
        var bosses=new ArrayList<ShenronBossEntity>();var targets=new ArrayList<LivingEntity>();var names=new ArrayList<String>();
        h.assertTrue(ShenronPhase5Rules.commandForId(4)==null,"ID 4 stays empty");
        // Spread arena/chunk preparation instead of blocking one server tick with 35 arenas.
        var state=new Object(){int tick,nextId=1;int[] active=new int[35];};h.onEachTick(()->{
            int t=++state.tick;
            if(state.nextId==4)state.nextId++;
            if(state.nextId<=36){
                int id=state.nextId++;String name=ShenronPhase5Rules.commandForId(id);
                var b=boss(h,arena(h,6003+id*512,20),true);b.setNoGravity(true);CommandImmortality.set(b,true);
                double range = name.equals("throat_grab") ? 3 : 8;
                var target=pig(h,b.position().add(range,0,0),true);b.setTarget(target);
                if (name.equals("throat_grab")) {
                    b.setYRot(-90); b.setYBodyRot(-90); b.setYHeadRot(-90);
                }
                h.assertTrue(com.bich.shenron.command.ForceSkillTest.start(source,b,name.toUpperCase(Locale.ROOT)),"direct executor accepted "+id+" "+name);
                bosses.add(b);targets.add(target);names.add(name);
            }
            for(int i=0;i<bosses.size();i++){
                var b=bosses.get(i);
                if(ShenronPhase2CombatGoal.commandGoal(b).commandTestRunning()||names.get(i).equals("temporal_dominion")&&TemporalDominion.active(b))state.active[i]++;
            }
            if(t==1100){
                h.assertTrue(bosses.size()==35,"all 35 real IDs executed");
                for(int i=0;i<bosses.size();i++){
                    h.assertTrue(state.active[i]>=3,"executor advanced: "+names.get(i)+" ticks="+state.active[i]);
                    h.assertTrue(!ShenronPhase2CombatGoal.commandGoal(bosses.get(i)).commandTestRunning(),"executor released animation/cast channel: "+names.get(i));
                    com.bich.shenron.command.ForceSkillTest.finish(bosses.get(i).getUUID());
                    bosses.get(i).discard();targets.get(i).discard();
                }
                System.out.println("SOVEREIGN_EXECUTORS_PASS ids=35 empty=4 activeTicks="+Arrays.toString(state.active));h.succeed();
            }
        });
    }

    @GameTest(template="empty",timeoutTicks=310)
    public static void thunderDodgesAndTemporalClock(GameTestHelper h){
        var at=arena(h,2003,45);var b=boss(h,at,true);var runner=pig(h,b.position().add(10,0,0),false);b.setTarget(runner);
        b.setNoGravity(true);
        var otherAt=arena(h,2203,25);var fixedBoss=boss(h,otherAt,true);var fixed=pig(h,fixedBoss.position().add(10,0,0),false);fixedBoss.setTarget(fixed);
        var ally=ModEntities.SHENRON.get().create(h.getLevel());ally.initializeShadowClone(b);ally.setNoAi(true);ally.setNoGravity(true);ally.setPos(b.position().add(0,0,5));h.getLevel().addFreshEntity(ally);
        h.assertTrue(TemporalDominion.begin(b),"native Dominion starts");
        h.assertTrue(TemporalDominion.rate(ally)==.5&&TemporalDominion.rate(runner)==.5,"allies and enemies share the half clock");
        ShenronPhase5Thunderstorm.tick(h.getLevel(),b,runner,0);ShenronPhase5Thunderstorm.tick(h.getLevel(),fixedBoss,fixed,0);
        Vec3 clockAnchor=b.position(),fixedAnchor=fixedBoss.position();
        var state=new Object(){int tick,steps;long world;};
        h.onEachTick(()->{
            b.setPos(clockAnchor);b.setDeltaMovement(Vec3.ZERO);
            fixedBoss.setPos(fixedAnchor);fixedBoss.setDeltaMovement(Vec3.ZERO);
            int t=++state.tick;
            if(t<70){runner.setPos(clockAnchor.add(10,0,t*.45));runner.setDeltaMovement(Vec3.ZERO);}
            if(t==100){state.steps=b.tickCount;state.world=h.getLevel().getGameTime();}
            if(t==120)h.assertTrue(b.tickCount-state.steps==60,"exactly three boss simulation steps per world tick after chunk activation: delta="+(b.tickCount-state.steps)+" worldDelta="+(h.getLevel().getGameTime()-state.world)+" active="+TemporalDominion.active(b)+" accelerated="+TemporalDominion.accelerated(b)+" rate="+TemporalDominion.rate(b)+" ticking="+h.getLevel().isPositionEntityTicking(b.blockPosition())+" position="+b.position());
            if(t==80){h.assertTrue(runner.getHealth()==10000,"all thunder strikes can miss a moving target");h.assertTrue(fixed.getHealth()<10000,"stationary target receives actual lightning damage");}
            if(t==250){h.assertTrue(!TemporalDominion.active(b)&&TemporalDominion.rate(runner)==1&&TemporalDominion.rate(ally)==1,"240-world-tick Dominion cleans up all rates");
                b.discard();fixedBoss.discard();runner.discard();fixed.discard();ally.discard();System.out.println("SOVEREIGN_THUNDER_TIME_PASS dodge=true stationaryHit=true tripleStep=true alliesHalf=true cleanup=true");h.succeed();}
        });
    }
    @GameTest(template="empty",timeoutTicks=500)
    public static void bothUltimatesKeepOriginalLethalityWithoutSanctuary(GameTestHelper h){
        var at=arena(h,3003,45);var b=boss(h,at,true);hp(b,2500);
        var sheltered=pig(h,b.position().add(12,0,0),false);var exposed=pig(h,b.position().add(-12,0,0),false);b.setTarget(sheltered);

        h.assertTrue(ShenronPhase5AbsoluteAnnihilation.canStart(b),"below-half-HP gate retained");ShenronPhase5AbsoluteAnnihilation.begin(h.getLevel(),b);
        sheltered.setPos(b.position().add(12,0,0));exposed.setPos(b.position().add(0,0,-26));
        var cat=arena(h,3603,45);var celestial=boss(h,cat,true);hp(celestial,500);
        var safe=pig(h,celestial.position().add(12,0,0),false);var doomed=pig(h,celestial.position().add(-12,0,0),false);celestial.setTarget(safe);
        h.assertTrue(CelestialAnnihilation.begin(celestial),"native below-ten-percent Celestial starts");
        h.assertTrue(!celestial.getPersistentData().contains("ShenronCelestialRefuges"),"no unrequested sanctuary state");
        var state=new Object(){int tick;};h.onEachTick(()->{
            int t=++state.tick;if(t<=240)ShenronPhase5AbsoluteAnnihilation.chargeTick(h.getLevel(),b,t-1);
            sheltered.setDeltaMovement(Vec3.ZERO);exposed.setDeltaMovement(Vec3.ZERO);
            if(t==230)h.assertTrue(exposed.isAlive()&&doomed.isAlive(),"no lethal damage before original charge boundary");
            if(t==445){
                h.assertTrue(!sheltered.isAlive()||sheltered.isRemoved(),"Absolute has no sanctuary exemption");
                h.assertTrue(!safe.isAlive()||safe.isRemoved(),"Celestial has no sanctuary exemption");
                h.assertTrue(!exposed.isAlive()||exposed.isRemoved(),"Absolute retains lethal power outside sanctuary");
                h.assertTrue(!doomed.isAlive()||doomed.isRemoved(),"Celestial retains lethal power outside sanctuary");
                CelestialAnnihilation.abort(celestial);CelestialTerrain.get(h.getLevel()).cancel(celestial.getUUID());
                b.discard();celestial.discard();sheltered.discard();exposed.discard();safe.discard();doomed.discard();
                System.out.println("SOVEREIGN_ORIGINAL_ULTIMATES_PASS absoluteCharge=240 celestialCharge=440 absoluteRange=64 celestialRange=256 sanctuary=false");h.succeed();
            }
        });
    }
    @GameTest(template="empty",timeoutTicks=1150)
    public static void nativeSovereignTactics(GameTestHelper h){
        var at=arena(h,4203,55);var b=boss(h,at,false);var target=pig(h,b.position().add(18,0,0),true);b.setTarget(target);
        Vec3 center=b.position();var state=new Object(){int tick,moves,starts;String last="IDLE";Vec3 position=center;
            Set<String> skills=new HashSet<>();Set<com.bich.shenron.entity.ai.ShenronTacticalRules.Phase5.Step> steps=EnumSet.noneOf(com.bich.shenron.entity.ai.ShenronTacticalRules.Phase5.Step.class);};
        h.onEachTick(()->{
            int t=++state.tick;String active=ShenronPhase2CombatGoal.getActiveSkillName(b);
            state.steps.add(b.getPhase5Brain().step());if(!active.equals("IDLE")){state.skills.add(active);if(!active.equals(state.last))state.starts++;}state.last=active;
            if(b.position().distanceToSqr(state.position)>.001)state.moves++;state.position=b.position();
            if(t<220)target.setPos(center.add(Math.cos(t*.035)*16,0,Math.sin(t*.035)*16));
            else if(t<400)target.setPos(center.add(22,6,0));
            else if(t==400)target.setAbsorptionAmount(20);
            else if(t==550){target.setAbsorptionAmount(0);target.setPos(center.add(5,0,0));}
            else if(t==700){hp(b,3800);b.setShield(0);}
            if(t==1000){
                h.assertTrue(state.moves>100&&state.starts>=5&&state.starts<35,"mobile bounded combat cadence "+state.moves+"/"+state.starts);
                h.assertTrue(state.skills.size()>=3,"contextual skill variety "+state.skills);
                h.assertTrue(state.steps.contains(com.bich.shenron.entity.ai.ShenronTacticalRules.Phase5.Step.EXECUTE)
                        &&state.steps.contains(com.bich.shenron.entity.ai.ShenronTacticalRules.Phase5.Step.ADAPT),"evaluate/adapt lifecycle exits");
                b.discard();target.discard();System.out.println("SOVEREIGN_AI_PASS moves="+state.moves+" starts="+state.starts+" skills="+state.skills+" steps="+state.steps);h.succeed();
            }
        });
    }
}
