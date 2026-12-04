package com.bich.shenron.combat;

import com.bich.shenron.entity.*;
import com.bich.shenron.registry.ModEntities;
import com.bich.shenron.command.*;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.*;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.*;
import java.util.*;

@GameTestHolder("shenronvoid")
@PrefixGameTestTemplate(false)
public final class Phase4GameTests {
    private static void platform(GameTestHelper h,BlockPos at,int radius){
        h.getLevel().getServer().setDifficulty(net.minecraft.world.Difficulty.NORMAL,true);
        for(int x=-radius;x<=radius;x++)for(int z=-radius;z<=radius;z++)h.getLevel().setBlock(at.offset(x,-1,z),Blocks.STONE.defaultBlockState(),2);
        for(int x=(at.getX()-radius)>>4;x<=(at.getX()+radius)>>4;x++)
            for(int z=(at.getZ()-radius)>>4;z<=(at.getZ()+radius)>>4;z++)h.getLevel().setChunkForced(x,z,true);
    }
    private static LindverEntity body(GameTestHelper h,Vec3 at,boolean noAi){
        var b=ModEntities.LINDVER.get().create(h.getLevel());b.setPos(at);LindverCombatController.configureStandalone(b);
        b.setNoAi(noAi);h.getLevel().addFreshEntity(b);return b;
    }
    private static net.minecraft.world.entity.animal.Pig pig(GameTestHelper h,Vec3 at,boolean immortal){
        var p=EntityType.PIG.create(h.getLevel());p.setPos(at);p.setNoAi(true);p.setNoGravity(true);
        p.getAttribute(Attributes.MAX_HEALTH).setBaseValue(10000);p.setHealth(10000);h.getLevel().addFreshEntity(p);
        if(immortal)CommandImmortality.set(p,true);return p;
    }

    @GameTest(template = "empty", timeoutTicks = 40)
    public static void airSlashHitsOnceAndSkipsAllies(GameTestHelper h) {
        BlockPos at = h.absolutePos(new BlockPos(3403, 100, 3));
        platform(h, at, 20);
        Vec3 center = Vec3.atBottomCenterOf(at);
        var caster = body(h, center, true);
        var ally = pig(h, center.add(0.30, 0.85, 4), false);
        var enemy = pig(h, center.add(0, 0.8, 9), false);
        var behind = pig(h, center.add(-0.25, 0.75, 12), false);
        enemy.setHealth(9900);
        var scoreboard = h.getLevel().getScoreboard();
        var team = scoreboard.addPlayerTeam("air_slash_test");
        scoreboard.addPlayerToTeam(caster.getScoreboardName(), team);
        scoreboard.addPlayerToTeam(ally.getScoreboardName(), team);
        caster.setTarget(enemy);
        var source = h.getLevel().getServer().createCommandSourceStack().withLevel(h.getLevel()).withPermission(2);
        h.assertTrue(ForceSkillTest.startLindver(source, caster, 2), "Air Slash starts through the native controller");
        h.runAfterDelay(5, () -> {
            h.assertTrue(enemy.getHealth() == 9900 && !LindverAirSlashSystem.hasPendingEffects(caster),
                    "Wind-up cannot damage or launch");
        });
        h.runAfterDelay(15, () -> {
            double expected = LindverCombatRules.scaleMeleeBase(65, caster.getAttributeValue(Attributes.ATTACK_DAMAGE));
            h.assertTrue(Math.abs(enemy.getHealth() - (9900 - expected)) < 0.01D,
                    "One hit deals 50 + 15% missing health after existing scaling, hp=" + enemy.getHealth());
            h.assertTrue(ally.getHealth() == 10000 && behind.getHealth() == 10000,
                    "Friendly fire is filtered and the shot ends on the first enemy");
            h.assertTrue(!LindverAirSlashSystem.hasPendingEffects(caster), "Impact clears the server shot");
            scoreboard.removePlayerTeam(team);
            ForceSkillTest.finish(caster.getUUID());
            caster.discard();
            ally.discard();
            enemy.discard();
            behind.discard();
            h.succeed();
        });
    }

    @GameTest(template = "empty", timeoutTicks = 40)
    public static void airSlashStopsAtTerrain(GameTestHelper h) {
        BlockPos at = h.absolutePos(new BlockPos(3453, 100, 3));
        platform(h, at, 20);
        Vec3 center = Vec3.atBottomCenterOf(at);
        var caster = body(h, center, true);
        var enemy = pig(h, center.add(0, 0.85, 10), false);
        caster.setTarget(enemy);
        var source = h.getLevel().getServer().createCommandSourceStack().withLevel(h.getLevel()).withPermission(2);
        h.assertTrue(ForceSkillTest.startLindver(source, caster, 2), "Air Slash starts before cover is placed");
        var state = new Object() { boolean sawFlight; };
        h.onEachTick(() -> state.sawFlight |= LindverAirSlashSystem.hasPendingEffects(caster));
        h.runAfterDelay(4, () -> {
            for (int y = 0; y < 3; y++) {
                h.getLevel().setBlockAndUpdate(at.offset(0, y, 6), Blocks.STONE.defaultBlockState());
            }
        });
        h.runAfterDelay(15, () -> {
            h.assertTrue(state.sawFlight, "The projectile launched before contacting cover");
            h.assertTrue(enemy.getHealth() == 10000, "Swept projectile cannot damage through a wall");
            h.assertTrue(!LindverAirSlashSystem.hasPendingEffects(caster), "Wall impact clears the server shot");
            ForceSkillTest.finish(caster.getUUID());
            caster.discard();
            enemy.discard();
            h.succeed();
        });
    }

    @GameTest(template="empty",timeoutTicks=1200)
    public static void allFourteenExecutors(GameTestHelper h){
        var level=h.getLevel();var source=level.getServer().createCommandSourceStack().withLevel(level).withPermission(2);
        List<LindverEntity> bosses=new ArrayList<>();List<LivingEntity> targets=new ArrayList<>();
        for(int id=1;id<=14;id++){
            BlockPos at=h.absolutePos(new BlockPos(id*128,100,3));platform(h,at,20);
            var b=body(h,Vec3.atBottomCenterOf(at),true);var target=pig(h,b.position().add(0,0,8),true);
            b.setTarget(target);h.assertTrue(ForceSkillTest.startLindver(source,b,id),"direct skill start "+id);
            h.assertTrue(id==1?LindverPowerBuffSystem.isActive(b):LindverCombatController.getCurrentSkillId(b)==id,"correct executor "+id);
            bosses.add(b);targets.add(target);
        }
        var state=new Object(){int tick;int[] active=new int[14];};
        h.onEachTick(()->{
            int t=++state.tick;
            for(int i=0;i<14;i++){
                var b=bosses.get(i);h.assertTrue(b.isAlive(),"executor never kills its own caster "+(i+1));
                if(LindverCombatController.hasActiveAttack(b)||i==0&&LindverPowerBuffSystem.isActive(b))state.active[i]++;
            }
            if(t==1050){
                for(int i=0;i<14;i++){
                    h.assertTrue(state.active[i]>=3,"executor actually advanced "+(i+1)+" ticks="+state.active[i]);
                    h.assertTrue(!LindverCombatController.hasActiveAttack(bosses.get(i)),"executor releases attack channel "+(i+1));
                    ForceSkillTest.finish(bosses.get(i).getUUID());bosses.get(i).discard();targets.get(i).discard();
                }
                System.out.println("PHASE4_EXECUTORS_PASS ids=1..14 activeTicks="+Arrays.toString(state.active));h.succeed();
            }
        });
    }
    @GameTest(template="empty",timeoutTicks=250)
    public static void nativeLaserAndPassives(GameTestHelper h){
        BlockPos at=h.absolutePos(new BlockPos(2203,100,3));platform(h,at,45);
        var caster=body(h,Vec3.atBottomCenterOf(at),false);var target=pig(h,caster.position().add(0,0,12),false);caster.setTarget(target);
        LindverRageSystem.setRageForCommand(caster,99);
        h.assertTrue(!LindverCombatController.forceUltimateForCommand(h.getLevel(),caster,target),"99 Rage cannot start native laser");
        LindverRageSystem.setRageForCommand(caster,100);
        h.assertTrue(LindverCombatController.forceUltimateForCommand(h.getLevel(),caster,target),"100 Rage accepts native laser");
        h.assertTrue(LindverRageSystem.getRage(caster)==2,"spend 100 then earn exactly +2 cast Rage");
        Vec3 anchor=caster.position();long started=caster.getUltimateLaserStart();
        var hitter=body(h,anchor.add(25,0,0),true);var victim=pig(h,hitter.position().add(0,0,3),false);
        var state=new Object(){int hits;long last=Long.MIN_VALUE;org.joml.Vector3f locked;boolean moved;};
        h.onEachTick(()->{
            long now=com.bich.shenron.temporal.TemporalEntityTime.time(caster),age=now-started;
            long markTime=com.bich.shenron.temporal.TemporalEntityTime.time(victim);
            if(state.hits<7&&(state.last==Long.MIN_VALUE||markTime-state.last>=2)){
                state.last=markTime;state.hits++;victim.invulnerableTime=0;
                LindverRageSystem.onSkillCast(hitter);
                h.assertTrue(LindverCombatController.dealAttributedPhysicalDamage(hitter,victim,10),"confirmed physical hit");
                LindverRageSystem.onSkillHit(hitter);LindverRageSystem.onSkillHit(hitter);
                h.assertTrue(LindverRageSystem.getRage(hitter)==state.hits*10,"+2 cast/+8 first hit, no duplicate reward");
                h.assertTrue(LindverDeathMarkSystem.stacks(hitter,victim)==(state.hits==7?0:state.hits),"mark stack and seventh-hit consumption");
            }
            if(age<160)h.assertTrue(caster.position().distanceToSqr(anchor)<1e-8,"laser charge/fire holds position");
            if(age>=90&&state.locked==null)state.locked=caster.getUltimateLaserDirection();
            if(age>=93&&!state.moved){target.setPos(anchor.add(8,0,12));state.moved=true;}
            if(age>=94&&age<159)h.assertTrue(state.locked.equals(caster.getUltimateLaserDirection()),"no tracking after pre-fire lock");
            if(age<100)h.assertTrue(target.getHealth()==10000,"no charge damage before five seconds");
            if(age>=101&&age<159)h.assertTrue(caster.getUltimateLaserPhase()==2,"full three-second firing phase");
            // Sample the laser's own resource before it releases control at tick 160.
            // The live AI may legitimately begin a new +2 Rage cast by tick 162.
            if(age>=151&&age<160)h.assertTrue(LindverRageSystem.getRage(caster)==2,"missed laser gives no hit Rage");
            if(age>=162){
                h.assertTrue(!LindverUltimateLaserSystem.isActive(caster),"channel ends after 160 world ticks");
                h.assertTrue(target.getHealth()==10000&&LindverDeathMarkSystem.stacks(caster,target)==0,"dodged laser grants no damage/mark");
                h.assertTrue(state.hits==7&&Math.abs(victim.getHealth()-9917.4F)<.2,"seventh mark uses 18% current missing HP");
                caster.discard();target.discard();hitter.discard();victim.discard();
                System.out.println("PHASE4_LASER_PASS charge=100 fire=60 lock=90 range=36 dodge=true rage=true marks=true");h.succeed();
            }
        });
    }
    @GameTest(template="empty",timeoutTicks=1150)
    public static void independentEncounterAI(GameTestHelper h){
        BlockPos at=h.absolutePos(new BlockPos(2603,100,3));platform(h,at,35);Vec3 center=Vec3.atBottomCenterOf(at);
        var owner=ModEntities.SHENRON.get().create(h.getLevel());owner.configurePhaseForCommand(4,null);owner.setPos(center.add(-8,0,0));h.getLevel().addFreshEntity(owner);
        var b=ModEntities.LINDVER.get().create(h.getLevel());b.setPos(center);
        b.getPersistentData().putUUID(ShenronPhase4Controller.OWNER_TAG,owner.getUUID());
        h.assertTrue(owner.bindPhaseFourBody(b),"reciprocal independent body binding");LindverCombatController.configurePhaseFourBoss(b);h.getLevel().addFreshEntity(b);
        var target=EntityType.HUSK.create(h.getLevel());target.setPos(center.add(12,0,0));target.setNoAi(true);target.setPersistenceRequired();h.getLevel().addFreshEntity(target);
        CommandImmortality.set(target,true);b.setTarget(target);var other=pig(h,center.add(-12,0,0),true);
        var state=new Object(){int tick,moves,starts;Vec3 last=b.position();int active;
            Set<Integer> skills=new HashSet<>();Set<LindverSkillSelectionRules.CombatState> states=EnumSet.noneOf(LindverSkillSelectionRules.CombatState.class);};
        h.onEachTick(()->{
            int t=++state.tick;
            h.assertTrue(owner.isPhase4()&&owner.isInvisible()&&owner.isAlive(),"Shenron remains hidden and alive");
            if(t==100){float before=b.getHealth();h.assertTrue(!owner.hurt(target.damageSources().mobAttack(target),100000)
                    &&b.getHealth()==before,"hidden owner's HP mirror cannot receive or forward damage");}
            h.assertTrue(com.bich.shenron.entity.ai.ShenronPhase2CombatGoal.getActiveSkillName(owner).equals("IDLE")&&!owner.isComboAttackActive(),"Shenron never joins Phase 4 combat");
            h.assertTrue(b.isAlive()&&!b.isNoAi()&&ShenronPhase4Controller.findOwner(b)==owner,"linked Lindver owns active combat");
            int skill=LindverCombatController.getCurrentSkillId(b);
            if(skill!=0){state.skills.add(skill);if(skill!=state.active)state.starts++;}
            state.active=skill;state.states.add(LindverTacticalAI.behavior(b).state());
            if(b.position().distanceToSqr(state.last)>.001)state.moves++;state.last=b.position();
            if(t<160){target.setPos(center.add(12,0,0));target.setDeltaMovement(Vec3.ZERO);}
            else if(t<300){target.setPos(center.add(19,0,Math.sin(t*.08)*8));target.setDeltaMovement(.18,0,.1);}
            else if(t<440){target.setPos(center.add(Math.cos(t*.1)*9,0,Math.sin(t*.1)*9));target.setDeltaMovement(-Math.sin(t*.1)*.2,0,Math.cos(t*.1)*.2);}
            else if(t==440){target.setPos(new Vec3(b.getX()+3,center.y,b.getZ()));target.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND,new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.SHIELD));target.startUsingItem(net.minecraft.world.InteractionHand.MAIN_HAND);}
            else if(t==520){target.stopUsingItem();target.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND,new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.GOLDEN_APPLE));target.startUsingItem(net.minecraft.world.InteractionHand.MAIN_HAND);}
            else if(t>=600&&t<690){target.stopUsingItem();target.setNoGravity(true);target.setPos(center.add(15,7,0));target.setDeltaMovement(Vec3.ZERO);}
            else if(t==690){target.setNoGravity(false);target.setPos(center.add(15,0,0));for(int y=0;y<5;y++)for(int z=-4;z<=4;z++)h.getLevel().setBlock(at.offset(7,y,z),Blocks.OBSIDIAN.defaultBlockState(),2);}
            else if(t==770){for(int y=0;y<5;y++)for(int z=-4;z<=4;z++)h.getLevel().setBlock(at.offset(7,y,z),Blocks.AIR.defaultBlockState(),2);b.setHealth(b.getMaxHealth()*.25F);}
            else if(t==850)LindverCombatController.inheritFocus(h.getLevel(),b,other);
            if(t==1000){
                h.assertTrue(state.moves>80&&state.starts>=6&&state.starts<40,"mobile attack rhythm "+state.moves+"/"+state.starts);
                h.assertTrue(state.skills.size()>=4,"varied tactical skills "+state.skills);
                h.assertTrue(state.states.contains(LindverSkillSelectionRules.CombatState.RECOVER)&&state.states.contains(LindverSkillSelectionRules.CombatState.REPOSITION),"recover/reposition always exit");
                int modifiers=b.getAttribute(Attributes.MOVEMENT_SPEED).getModifiers().size();
                h.assertTrue(b.getAccelerationPercent()==75&&modifiers<=1,"HP acceleration uses one stable modifier");
                b.discard();owner.discard();target.discard();other.discard();
                System.out.println("PHASE4_AI_PASS moves="+state.moves+" starts="+state.starts+" skills="+state.skills+" states="+state.states+" independent=true acceleration=true");h.succeed();
            }
        });
    }
    @GameTest(template="empty",timeoutTicks=200)
    public static void trapBlockingAndMultiplayer(GameTestHelper h)throws Exception{
        var level=h.getLevel();BlockPos at=h.absolutePos(new BlockPos(3003,100,3));platform(h,at,25);
        var map=net.minecraft.server.players.PlayerList.class.getDeclaredField("playersByUUID");map.setAccessible(true);
        @SuppressWarnings("unchecked") var online=(Map<UUID,net.minecraft.server.level.ServerPlayer>)map.get(level.getServer().getPlayerList());
        var a=new net.neoforged.neoforge.common.util.FakePlayer(level,new com.mojang.authlib.GameProfile(UUID.randomUUID(),"LindverA"));
        var other=new net.neoforged.neoforge.common.util.FakePlayer(level,new com.mojang.authlib.GameProfile(UUID.randomUUID(),"LindverB"));
        for(var player:List.of(a,other)){
            player.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);player.setNoGravity(true);
            player.getAttribute(Attributes.MAX_HEALTH).setBaseValue(10000);player.setHealth(10000);
            player.setPos(Vec3.atBottomCenterOf(at).add(player==a?0:12,0,3));online.put(player.getUUID(),player);level.addNewPlayer(player);
        }
        var b=body(h,Vec3.atBottomCenterOf(at),false);b.setOnGround(true);b.setTarget(a);LindverCombatController.inheritFocus(level,b,a);
        h.assertTrue(LindverCombatController.forceSkillForCommand(level,b,a,9),"native trap executor starts");
        Vec3 trapAt=Vec3.atBottomCenterOf(at);
        var shield=EntityType.HUSK.create(level);shield.setPos(trapAt.add(0,0,10));shield.setNoAi(true);shield.setNoGravity(true);
        shield.setPersistenceRequired();shield.setYRot(180);shield.setYHeadRot(180);shield.setYBodyRot(180);
        shield.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND,new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.SHIELD));
        shield.startUsingItem(net.minecraft.world.InteractionHand.MAIN_HAND);level.addFreshEntity(shield);
        var shieldHitter=body(h,trapAt.add(0,0,-5),true);LindverRageSystem.onSkillCast(shieldHitter);
        var state=new Object(){int tick;boolean hit,swapped,blocked;long hitAt;};
        h.onEachTick(()->{
            int t=++state.tick;long now=com.bich.shenron.temporal.TemporalEntityTime.time(b);
            if(t==2){
                shield.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND,new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.SHIELD));
                shield.startUsingItem(net.minecraft.world.InteractionHand.MAIN_HAND);
            }
            if(!state.blocked&&shield.isBlocking()){
                state.blocked=true;float before=shield.getHealth();
                boolean landed=LindverCombatController.dealAttributedPhysicalDamage(shieldHitter,shield,10);
                if(landed)LindverRageSystem.onSkillHit(shieldHitter);
                h.assertTrue(shield.getHealth()==before&&LindverDeathMarkSystem.stacks(shieldHitter,shield)==0,"fully blocked attack gives no mark");
                h.assertTrue(LindverRageSystem.getRage(shieldHitter)==2,"fully blocked attack gives no hit Rage");
            }
            if(t==20){a.setPos(trapAt.add(0,0,.1));a.setDeltaMovement(Vec3.ZERO);}
            if(!state.hit&&ShenronStunHandler.isStunned(a)){
                state.hit=true;state.hitAt=now;
                h.assertTrue(LindverTacticalAI.behavior(b).next()==11,"successful trap contact suggests Impale");
            }
            if(state.hit&&now-state.hitAt<79)
                h.assertTrue(LindverCombatController.getCurrentSkillId(b)!=11,"trap does not guarantee an Impale during stun/escape grace");
            if(t==112){
                h.assertTrue(state.hit,"trap actually affected selected player");
                LindverCombatController.cancelCommandTest(b);ShenronStunHandler.release(a);b.setTarget(a);
                a.setPos(b.position().add(0,0,8));
                h.assertTrue(LindverCombatController.forceSkillForCommand(level,b,a,2),"prepare a committed attack for target-switch test");
                b.setTarget(other);state.swapped=true;
            }
            if(t==118){h.assertTrue(state.swapped&&!LindverCombatController.hasActiveAttack(b),"target change cancels old cast without redirecting it");
                online.remove(a.getUUID());b.setTarget(a);h.assertTrue(!LindverTacticalAI.isEnemy(level,b,a),"offline player instance rejected");}
            if(t==140){
                h.assertTrue(state.blocked,"real shield completed windup and received the probe");
                h.assertTrue(b.getTarget()!=a,"disconnected player is released");b.discard();shield.discard();shieldHitter.discard();
                for(var player:List.of(a,other)){online.remove(player.getUUID());level.removePlayerImmediately(player,Entity.RemovalReason.DISCARDED);}
                System.out.println("PHASE4_MULTIPLAYER_PASS trapHit=true escapeGrace=true blockedMark=false blockedRage=false targetSwap=true disconnect=true");h.succeed();
            }
        });
    }
    @GameTest(template = "empty", batch = "shadow_chain", timeoutTicks = 150)
    public static void shadowChainKeepsFiveHitsAndRadialDamage(GameTestHelper h) {
        BlockPos at = h.absolutePos(new BlockPos(3730, 100, 3));
        platform(h, at, 32);
        h.runAfterDelay(10, () -> {
            var level = h.getLevel();
            Vec3 origin = Vec3.atBottomCenterOf(at);
            Vec3 lock = origin.add(0, 0, 9);
            var caster = body(h, origin, true);
            caster.setNoGravity(true);
            var focus = pig(h, lock, false);
            var bystander = pig(h, lock.add(12, 0, 0), false);
            var covered = pig(h, lock.add(-14, 0, 0), false);
            var ally = pig(h, lock.add(0, 0, 12), false);
            var far = pig(h, lock.add(26, 0, 0), false);
            BlockPos wall = BlockPos.containing(lock.add(-10, 0, 0));
            for (int y = 0; y < 3; y++)
                for (int z = -1; z <= 1; z++) level.setBlock(wall.offset(0, y, z), Blocks.OBSIDIAN.defaultBlockState(), 2);
            var scoreboard = level.getScoreboard();
            var team = scoreboard.addPlayerTeam("shadow_chain_cast");
            scoreboard.addPlayerToTeam(caster.getScoreboardName(), team);
            scoreboard.addPlayerToTeam(ally.getScoreboardName(), team);
            caster.setTarget(focus);
            var source = level.getServer().createCommandSourceStack().withLevel(level).withPermission(2);
            h.assertTrue(ForceSkillTest.startLindver(source, caster, 4), "Native Shadow Chain starts");
            for (int stage = 1; stage <= 5; stage++) {
                int spawn = LindverEarlySkillRules.stageSpawn(stage), hit = LindverEarlySkillRules.stageHit(stage);
                focus.setPos(lock);
                focus.setDeltaMovement(Vec3.ZERO);
                LindverShadowChainSystem.advance(level, caster, focus, spawn - 1, spawn);
                LindverShadowChainSystem.advance(level, caster, focus, hit - 1, hit);
            }
            double health = 10000;
            health -= 28 + .02 * health;
            health -= 50 + .12 * (10000 - health);
            for (int i = 0; i < 2; i++) health -= 36 + .08 * health;
            for (int i = 0; i < 4; i++) health -= 50 + .08 * health;
            health -= 200 + .25 * (10000 - health);
            h.assertTrue(Math.abs(focus.getHealth() - health) < .06,
                    "Five beats keep the live physical damage budgets: " + focus.getHealth() + " vs " + health);
            h.assertTrue(focus.getDeltaMovement().y > .75, "Thrust applies finisher launch motion");
            focus.discard();
            LindverShadowChainSystem.finish(level, caster, null);
            for (int i = 0; i < 8; i++)
                LindverShadowChainSystem.tickBlades(new net.neoforged.neoforge.event.tick.EntityTickEvent.Post(caster));
            h.assertTrue(bystander.getHealth() == 9580 && covered.getHealth() == 10000 && far.getHealth() == 10000
                    && ally.getHealth() == 10000, "Radial HP at open/covered/far/allied targets: "
                            + bystander.getHealth() + "/" + covered.getHealth() + "/" + far.getHealth() + "/" + ally.getHealth());
            h.assertTrue(!caster.isInvisible() && !LindverShadowChainSystem.hasPendingEffects(caster),
                    "Completion restores caster and clears remaining blades");
            for (var entity : List.of(caster, bystander, covered, ally, far)) entity.discard();
            scoreboard.removePlayerTeam(team);
            h.succeed();
        });
    }

    @GameTest(template="empty",timeoutTicks=350)
    public static void nativeWarningsAllowDodges(GameTestHelper h){
        BlockPos at=h.absolutePos(new BlockPos(3403,100,3));platform(h,at,40);
        var chain=body(h,Vec3.atBottomCenterOf(at),false);chain.setHealth(250);chain.setOnGround(true);
        var dodger=pig(h,chain.position().add(0,0,10),false);chain.setTarget(dodger);
        h.assertTrue(LindverCombatController.forceSkillForCommand(h.getLevel(),chain,dodger,4),"accelerated native Shadow Chain starts");
        BlockPos fallingAt=at.offset(128,0,0);platform(h,fallingAt,32);
        var falling=body(h,Vec3.atBottomCenterOf(fallingAt),false);falling.setOnGround(true);
        var runner=pig(h,falling.position().add(0,0,12),false);falling.setTarget(runner);
        h.assertTrue(LindverCombatController.forceSkillForCommand(h.getLevel(),falling,runner,6),"native Falling Sword starts");
        var state=new Object(){int tick;boolean[] warned=new boolean[5];boolean fell;Vec3 locked;};
        h.onEachTick(()->{
            int t=++state.tick;
            for(int stage=1;stage<=5;stage++){
                String key="ShenronVoidLindverShadowChainAim"+stage;
                if(!state.warned[stage-1]&&chain.getPersistentData().contains(key)){
                    state.warned[stage-1]=true;
                    double yaw=Math.toRadians(chain.getPersistentData().getCompound(key).getFloat("Yaw"));
                    Vec3 sidestep=stage==5?new Vec3(5,0,2):stage==3
                            ?new Vec3(-Math.sin(yaw)*3,0,Math.cos(yaw)*3)
                            :new Vec3(Math.cos(yaw)*3,0,Math.sin(yaw)*3);
                    dodger.setPos(dodger.position().add(sidestep));dodger.setDeltaMovement(Vec3.ZERO);
                }
            }
            double elapsed=falling.getPersistentData().getDouble("ShenronVoidLindverAttackTime");
            var swords=h.getLevel().getEntitiesOfClass(LindverFallingSwordEntity.class,falling.getBoundingBox().inflate(40),e->!e.isRemoved());
            if(elapsed>=92&&!state.fell){
                h.assertTrue(!swords.isEmpty(),"blade exists during final warning");state.locked=swords.getFirst().getAim();
                runner.setPos(runner.position().add(12,0,0));runner.setDeltaMovement(Vec3.ZERO);state.fell=true;
            }
            if(state.fell&&!swords.isEmpty())h.assertTrue(state.locked.distanceToSqr(swords.getFirst().getAim())<1e-5,"falling warning cannot follow the last-second dodge");
            if(t>20&&!LindverCombatController.hasActiveAttack(chain))chain.setNoAi(true);
            if(state.fell&&!LindverCombatController.hasActiveAttack(falling))falling.setNoAi(true);
            if(t==220){
                for(boolean warned:state.warned)h.assertTrue(warned,"all five chain beats publish advance warning");
                h.assertTrue(dodger.getHealth()==10000,"all chain beats and finisher can miss after legal dodges: "+dodger.getHealth());
                h.assertTrue(state.fell&&runner.getHealth()==10000,"Falling Sword can miss after warning lock");
                h.assertTrue(LindverDeathMarkSystem.stacks(chain,dodger)==0&&LindverRageSystem.getRage(chain)==2,"missed chain grants no mark or hit Rage");
                chain.discard();dodger.discard();falling.discard();runner.discard();
                System.out.println("PHASE4_WARNINGS_PASS acceleratedChainMiss=true fiveWarnings=true fallingMiss=true noFreeMark=true");h.succeed();
            }
        });
    }
}
