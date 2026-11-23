package com.bich.shenron.combat;

import com.bich.shenron.command.ForceSkillTest;
import com.bich.shenron.entity.*;
import com.bich.shenron.registry.ModEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.*;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.*;
import net.neoforged.neoforge.gametest.*;
import java.util.*;

@GameTestHolder("shenronvoid")
@PrefixGameTestTemplate(false)
public final class SkillAuditGameTests {
    private static Vec3 arena(GameTestHelper h,int x,int radius) {
        h.getLevel().getServer().setDifficulty(net.minecraft.world.Difficulty.NORMAL,true);
        BlockPos at=h.absolutePos(new BlockPos(x,100,3));
        for(int a=-radius;a<=radius;a++)for(int z=-radius;z<=radius;z++)
            h.getLevel().setBlock(at.offset(a,-1,z),Blocks.STONE.defaultBlockState(),2);
        for(int a=(at.getX()-radius)>>4;a<=(at.getX()+radius)>>4;a++)
            for(int z=(at.getZ()-radius)>>4;z<=(at.getZ()+radius)>>4;z++)h.getLevel().setChunkForced(a,z,true);
        return Vec3.atBottomCenterOf(at);
    }
    private static LindverEntity lindver(GameTestHelper h,Vec3 at,boolean noAI) {
        var b=ModEntities.LINDVER.get().create(h.getLevel());b.setPos(at);
        LindverCombatController.configureStandalone(b);b.setNoAi(noAI);h.getLevel().addFreshEntity(b);return b;
    }
    private static net.minecraft.world.entity.animal.Pig pig(GameTestHelper h,Vec3 at) {
        var p=EntityType.PIG.create(h.getLevel());p.setPos(at);p.setNoAi(true);p.setNoGravity(true);
        p.getAttribute(Attributes.MAX_HEALTH).setBaseValue(10000);p.setHealth(10000);h.getLevel().addFreshEntity(p);return p;
    }
    @GameTest(template="empty",timeoutTicks=210)
    public static void fallingSwordReallyDealsBothComponentsOnce(GameTestHelper h) {
        Vec3 at=arena(h,3,25);var b=lindver(h,at,true);var target=pig(h,at.add(0,0,10));b.setTarget(target);
        var source=h.getLevel().getServer().createCommandSourceStack().withLevel(h.getLevel()).withPermission(2);
        h.assertTrue(ForceSkillTest.startLindver(source,b,6),"full cast starts");
        var state=new Object(){int age;boolean checked;};
        h.onEachTick(()->{
            int age=++state.age;target.setPos(at.add(0,0,10));target.setDeltaMovement(Vec3.ZERO);
            if(age<118)h.assertTrue(target.getHealth()==10000,"six-second charge cannot deal damage early");
            if(!state.checked&&target.getHealth()<10000){
                state.checked=true;
                h.assertTrue(Math.abs(target.getHealth()-7680)<.5,"120+10% physical AND 12% magic: actual HP="+target.getHealth());
                var swords=h.getLevel().getEntitiesOfClass(LindverFallingSwordEntity.class,new AABB(at,at).inflate(40));
                h.assertTrue(swords.size()==1,"one sword owns one cast");var sword=swords.getFirst();float hp=target.getHealth();
                LindverFallingSwordSystem.impact(h.getLevel(),b,target.position(),sword.getCastNumber(),sword.getUUID());
                h.assertTrue(target.getHealth()==hp,"duplicate impact callback cannot reapply either component");
            }
            if(age==175){h.assertTrue(state.checked,"real impact must damage a stationary enemy");
                h.assertTrue(!LindverFallingSwordSystem.isActive(b),"channel finishes");
                ForceSkillTest.finish(b.getUUID());b.discard();target.discard();
                System.out.println("AUDIT_FALLING_SWORD_PASS physical=1120 magic=1200 charge=120 duplicate=false");h.succeed();}
        });
    }
    @GameTest(template="empty",timeoutTicks=210)
    public static void releasedSwordSurvivesChannelFinish(GameTestHelper h) {
        Vec3 at=arena(h,203,25);var b=lindver(h,at,true);var target=pig(h,at.add(0,0,10));b.setTarget(target);
        var source=h.getLevel().getServer().createCommandSourceStack().withLevel(h.getLevel()).withPermission(2);
        h.assertTrue(ForceSkillTest.startLindver(source,b,6),"cast starts");
        var state=new Object(){int age;boolean detached;};
        h.onEachTick(()->{
            int age=++state.age;target.setPos(at.add(0,0,10));target.setDeltaMovement(Vec3.ZERO);
            if(!state.detached){for(var sword:h.getLevel().getEntitiesOfClass(LindverFallingSwordEntity.class,new AABB(at,at).inflate(40)))
                if(sword.isDropping()&&!sword.hasImpacted()){
                    state.detached=true;LindverFallingSwordSystem.finish(h.getLevel(),b);b.setTarget(null);
                    h.assertTrue(!sword.isRemoved(),"released sword is independent of the attack channel");break;
                }}
            if(age==175){h.assertTrue(state.detached,"tested channel interruption after release");
                h.assertTrue(Math.abs(target.getHealth()-7680)<.5,"released cast still applies both components");
                ForceSkillTest.finish(b.getUUID());b.discard();target.discard();
                System.out.println("AUDIT_RELEASED_SWORD_PASS detached=true damage=2320");h.succeed();}
        });
    }
    @GameTest(template="empty",timeoutTicks=100)
    public static void pursuitIgnoresAttackCooldownAndScanRange(GameTestHelper h) {
        Vec3 origin=arena(h,403,16);var b=lindver(h,origin,false);var target=pig(h,origin.add(0,0,512));
        Vec3 landing=arena(h,403,16).add(0,0,512);
        BlockPos floor=BlockPos.containing(landing);
        for(int x=-12;x<=12;x++)for(int z=-12;z<=12;z++)h.getLevel().setBlock(floor.offset(x,-1,z),Blocks.STONE.defaultBlockState(),2);
        for(int x=-1;x<=1;x++)for(int z=-1;z<=1;z++)h.getLevel().setChunkForced((floor.getX()>>4)+x,(floor.getZ()>>4)+z,true);
        b.setTarget(target);b.getPersistentData().putLong("ShenronVoidLindverBlinkReady",Long.MAX_VALUE);
        h.assertTrue(LindverTacticalAI.selectTarget(h.getLevel(),b,null)==target,"512-block target retained");
        h.succeedWhen(()->{
            h.assertTrue(b.distanceToSqr(target)<12*12,"world tracker rescues distant boss despite attack teleport cooldown");
            h.assertTrue(b.getTarget()==target,"target preserved after pursuit teleport");
            b.discard();target.discard();System.out.println("AUDIT_PURSUIT_PASS distance=512 attackCooldownIgnored=true");
        });
    }
    @GameTest(template="empty",timeoutTicks=20)
    public static void shieldAndReflectUseOriginalIncomingBudget(GameTestHelper h) {
        Vec3 at=arena(h,603,16);var b=ModEntities.SHENRON.get().create(h.getLevel());b.configurePhaseForCommand(3,null);
        b.setPos(at);b.setNoAi(true);h.getLevel().addFreshEntity(b);var enemy=pig(h,at.add(0,0,8));
        float shield=b.getShield();b.hurt(enemy.damageSources().mobAttack(enemy),5000);
        h.assertTrue(Math.abs(shield-b.getShield()-1200)<.1,"Ether absorbs 10% of 12000, not the HP cap of 100");
        ShenronPhase3SkillSystem.startReflection(b,60);enemy.invulnerableTime=0;
        b.invulnerableTime=0;b.hurt(enemy.damageSources().mobAttack(enemy),600);
        h.assertTrue(Math.abs(enemy.getHealth()-8200)<.1,"reflection returns exactly 300% original incoming damage");
        b.discard();enemy.discard();System.out.println("AUDIT_ETHER_REFLECT_PASS ether=1200 reflect=1800");h.succeed();
    }
    @GameTest(template="empty",timeoutTicks=220)
    public static void blackHoleUsesActualDrainAndCountsObjects(GameTestHelper h) {
        Vec3 at=arena(h,803,20);var b=ModEntities.SHENRON.get().create(h.getLevel());b.configurePhaseForCommand(5,null);
        b.setPos(at);b.setNoAi(true);h.getLevel().addFreshEntity(b);var target=pig(h,at.add(0,0,10));b.setTarget(target);
        var item=new net.minecraft.world.entity.item.ItemEntity(h.getLevel(),target.getX()+.5,target.getY(),target.getZ(),
                new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.STONE));h.getLevel().addFreshEntity(item);
        var state=new Object(){int age,magicPulses,voidPulses;double drained,magicExplosion,explosion,scale;};
        java.util.function.Consumer<net.neoforged.neoforge.event.entity.living.LivingDamageEvent.Post> recorder=e->{
            if(e.getEntity()!=target||e.getSource().getEntity()!=b)return;
            if(e.getSource().is(net.minecraft.world.damagesource.DamageTypes.MAGIC)){
                if(e.getNewDamage()<5){state.magicPulses++;state.drained+=e.getNewDamage();}
                else {state.magicExplosion=e.getNewDamage();state.scale=b.getAttackGrowthMultiplier()*b.getAttackOutputScale();}
            } else if(e.getSource().is(com.bich.shenron.registry.ModDamageTypes.SHENRON_VOID)) {
                state.voidPulses++;state.drained+=e.getNewDamage();
            } else if(e.getSource().is(net.minecraft.world.damagesource.DamageTypes.EXPLOSION))state.explosion=e.getNewDamage();
        };
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener(recorder);
        var source=h.getLevel().getServer().createCommandSourceStack().withLevel(h.getLevel()).withPermission(2);
        h.assertTrue(ForceSkillTest.start(source,b,"BLACK_HOLE"),"native Black Hole cast starts");
        h.onEachTick(()->{
            target.setPos(at.add(0,0,10));target.setDeltaMovement(Vec3.ZERO);
            if(++state.age==195){
                net.neoforged.neoforge.common.NeoForge.EVENT_BUS.unregister(recorder);
                h.assertTrue(state.magicPulses==140&&state.voidPulses==140,"continuous 2+1 components ignore i-frames for 140 active pulses: "+state.magicPulses+"/"+state.voidPulses);
                double expected=(10*state.scale+2*state.drained)*1.8;
                h.assertTrue(Math.abs(state.magicExplosion-expected)<.5,"magic explosion uses actual drain and two captured entities: "+state.magicExplosion+" expected="+expected);
                h.assertTrue(Math.abs(state.explosion-expected)<.5,"explosion receives its own full budget");
                ForceSkillTest.finish(b.getUUID());b.discard();target.discard();item.discard();
                System.out.println("AUDIT_BLACK_HOLE_PASS pulses=140 objects=2 fullMagicAndExplosion="+expected);h.succeed();
            }
        });
    }
    @GameTest(template="empty",timeoutTicks=20)
    public static void inheritedSwordBypassesCapsInEveryInheritedPhase(GameTestHelper h) {
        Vec3 at=arena(h,1003,20);
        for(int phase:new int[]{2,3,5}) {
            var b=ModEntities.SHENRON.get().create(h.getLevel());b.configurePhaseForCommand(phase,null);
            b.setPos(at.add(phase*2,0,0));b.setNoAi(true);h.getLevel().addFreshEntity(b);
            var target=pig(h,b.position().add(0,0,8));target.getAttribute(Attributes.MAX_ABSORPTION).setBaseValue(1000000);
            target.setAbsorptionAmount(1000000);target.invulnerableTime=1000;
            float absorption=target.getAbsorptionAmount();
            com.bich.shenron.command.CommandImmortality.set(target,true);
            double expected=3*(1000+target.getMaxHealth()+b.getMaxHealth())*b.getAttackGrowthMultiplier()*b.getAttackOutputScale();
            h.assertTrue(ShenronCombatDamage.hitUncappedSword(b,target),"uncapped inherited impact "+phase);
            double applied=absorption-target.getAbsorptionAmount()+target.getPersistentData().getDouble("ShenronImmortalTotalDamage");
            h.assertTrue(Math.abs(applied-expected)<.5,"all three full budgets bypass i-frame/cap in phase "+phase+" actual="+applied+" expected="+expected);
            b.discard();target.discard();
        }
        System.out.println("AUDIT_INHERITED_SWORD_PASS phases=2,3,5 components=3 iframeBypass=true");h.succeed();
    }
    @GameTest(template="empty",timeoutTicks=120)
    public static void worldTrackerRescuesNonTickingBody(GameTestHelper h)throws Exception {
        Vec3 source=arena(h,1203,16),destination=arena(h,1715,16);
        var b=lindver(h,source,false);var target=pig(h,destination);b.setTarget(target);
        var field=net.minecraft.server.level.ServerLevel.class.getDeclaredField("entityManager");field.setAccessible(true);
        Object manager=field.get(h.getLevel());
        manager.getClass().getMethod("updateChunkStatus",net.minecraft.world.level.ChunkPos.class,
                net.minecraft.server.level.FullChunkStatus.class).invoke(manager,new net.minecraft.world.level.ChunkPos(b.blockPosition()),
                net.minecraft.server.level.FullChunkStatus.FULL);
        h.assertTrue(!h.getLevel().isPositionEntityTicking(b.blockPosition()),"fixture really disables source entity ticking");
        h.succeedWhen(()->{
            h.assertTrue(b.distanceToSqr(target)<12*12,"world tracker pursues while native entity ticking is stopped");
            b.discard();target.discard();System.out.println("AUDIT_NON_TICKING_PURSUIT_PASS sourceEntityTicking=false distance=512");
        });
    }
    @GameTest(template="empty",timeoutTicks=1840)
    public static void bothCloneGenerationsLastNinetySeconds(GameTestHelper h) {
        Vec3 at=arena(h,2003,20);var owner=ModEntities.SHENRON.get().create(h.getLevel());owner.configurePhaseForCommand(3,null);
        owner.setPos(at);owner.setNoAi(true);owner.setNoGravity(true);h.getLevel().addFreshEntity(owner);
        var lesser=ModEntities.SHENRON.get().create(h.getLevel());lesser.initializeShadowClone(owner);lesser.setPos(at.add(4,0,0));lesser.setNoAi(true);h.getLevel().addFreshEntity(lesser);
        var greater=ModEntities.SHENRON.get().create(h.getLevel());greater.initializePhase3Clone(owner);greater.setPos(at.add(-4,0,0));greater.setNoAi(true);h.getLevel().addFreshEntity(greater);
        h.runAfterDelay(1750,()->h.assertTrue(lesser.isAlive()&&!lesser.isRemoved()&&greater.isAlive()&&!greater.isRemoved(),"both generations remain until near the 90-second boundary"));
        h.runAfterDelay(1810,()->{
            h.assertTrue(lesser.isRemoved()&&greater.isRemoved(),"both generations expire at 1800 world ticks: now="+h.getLevel().getGameTime()
                    +" lesser="+lesser.isRemoved()+"/"+lesser.tickCount+"/"+lesser.getPersistentData().getLong("ShenronPhase2ShadowExpiresAt")
                    +" greater="+greater.isRemoved()+"/"+greater.tickCount+"/"+greater.getPersistentData().getLong("ShenronPhase2ShadowExpiresAt"));owner.discard();
            System.out.println("AUDIT_CLONE_LIFETIME_PASS generations=4,8 ticks=1800");h.succeed();
        });
    }
    @GameTest(template="empty",timeoutTicks=120)
    public static void pursuitAcrossDistancesWallAndElevation(GameTestHelper h) {
        int[] distances={30,128,256,512};var bodies=new ArrayList<LindverEntity>();var targets=new ArrayList<LivingEntity>();
        for(int i=0;i<distances.length;i++){
            Vec3 from=arena(h,4003+i*1024,12);
            Vec3 to=from.add(0,i==2?16:0,distances[i]);BlockPos floor=BlockPos.containing(to);
            for(int x=-12;x<=12;x++)for(int z=-12;z<=12;z++)h.getLevel().setBlock(floor.offset(x,-1,z),Blocks.STONE.defaultBlockState(),2);
            for(int x=-1;x<=1;x++)for(int z=-1;z<=1;z++)h.getLevel().setChunkForced((floor.getX()>>4)+x,(floor.getZ()>>4)+z,true);
            if(i==1)for(int x=-4;x<=4;x++)for(int y=0;y<6;y++)h.getLevel().setBlock(floor.offset(x,y,-4),Blocks.OBSIDIAN.defaultBlockState(),2);
            var b=lindver(h,from,false);var target=pig(h,to);b.setTarget(target);bodies.add(b);targets.add(target);
        }
        h.succeedWhen(()->{
            for(int i=0;i<distances.length;i++)h.assertTrue(bodies.get(i).distanceToSqr(targets.get(i))<12*12,
                    "safe reapproach at distance "+distances[i]+" height/wall case="+i);
            for(int i=0;i<distances.length;i++){
                h.assertTrue(h.getLevel().noCollision(bodies.get(i)),"teleport never embeds the hitbox in terrain");
                bodies.get(i).discard();targets.get(i).discard();
            }
            System.out.println("AUDIT_PURSUIT_CASES_PASS distances=30,128,256,512 wall=true elevation=16");
        });
    }
    @GameTest(template="empty",timeoutTicks=100)
    public static void linkedOwnerFollowsPursuitWithoutSecondBody(GameTestHelper h) {
        Vec3 at=arena(h,8503,16),to=arena(h,9015,16);
        var owner=ModEntities.SHENRON.get().create(h.getLevel());owner.configurePhaseForCommand(4,null);owner.setNoAi(true);owner.setPos(at.add(-4,0,0));h.getLevel().addFreshEntity(owner);
        var b=ModEntities.LINDVER.get().create(h.getLevel());b.setPos(at);b.getPersistentData().putUUID(ShenronPhase4Controller.OWNER_TAG,owner.getUUID());
        h.assertTrue(owner.bindPhaseFourBody(b),"owner accepts exactly this body");LindverCombatController.configurePhaseFourBoss(b);h.getLevel().addFreshEntity(b);
        h.assertTrue(b.getMaxHealth()==3600&&b.getBossMaxShield()==24000,"linked body has original Phase 4 stats");
        var target=pig(h,to);b.setTarget(target);
        h.succeedWhen(()->{
            h.assertTrue(b.distanceToSqr(target)<12*12,"linked Lindver pursues 512 blocks");
            h.assertTrue(owner.isPhase4()&&owner.isInvisible()&&owner.isAlive(),"pursuit cannot advance phase or expose Shenron");
            h.assertTrue(owner.getPhaseFourLindverUUID().equals(b.getUUID())&&ShenronPhase4Controller.findOwner(b)==owner,"reciprocal UUID link survives the move");
            h.assertTrue(owner.distanceToSqr(b)<16*16,"owner follows the actual body");
            owner.discard();b.discard();target.discard();System.out.println("AUDIT_LINKED_PURSUIT_PASS distance=512 hp=3600 ether=24000 reciprocal=true");
        });
    }
    @GameTest(template="empty",timeoutTicks=150)
    public static void tripleStepCannotShortenEtherDamageGate(GameTestHelper h) {
        Vec3 at=arena(h,11003,16);var b=ModEntities.SHENRON.get().create(h.getLevel());b.configurePhaseForCommand(5,null);
        b.setPos(at);b.setNoAi(true);b.setNoGravity(true);h.getLevel().addFreshEntity(b);var enemy=pig(h,at.add(0,0,8));
        h.assertTrue(com.bich.shenron.temporal.TemporalDominion.begin(b),"native triple-step field starts");
        var state=new Object(){int age,hits;long last=-1000,growthStart;};
        h.onEachTick(()->{
            int t=++state.age;b.setPos(at);b.setDeltaMovement(Vec3.ZERO);float shield=b.getShield();
            b.invulnerableTime=0;b.hurt(enemy.damageSources().mobAttack(enemy),10);
            if(b.getShield()<shield){
                long now=h.getLevel().getGameTime();
                h.assertTrue(now-state.last>=8,"three entity steps must not turn the 8-world-tick Ether gate into 3 ticks");
                state.last=now;state.hits++;
            }
            if(t==80)state.growthStart=b.saveWithoutId(new net.minecraft.nbt.CompoundTag()).getLong("ShenronAliveGrowthTicks");
            if(t==100){
                long growth=b.saveWithoutId(new net.minecraft.nbt.CompoundTag()).getLong("ShenronAliveGrowthTicks")-state.growthStart;
                h.assertTrue(growth==20,"passive growth follows seconds alive, not extra entity simulation steps: "+growth);
                h.assertTrue(state.hits>=8&&b.getHealth()==6400,"Ether accepts real hits while protecting HP");
                b.discard();enemy.discard();System.out.println("AUDIT_DOMINION_DAMAGE_CLOCK_PASS interval=8 growth=20/20 acceptedHits="+state.hits);h.succeed();
            }
        });
    }
    @GameTest(template="empty",timeoutTicks=180)
    public static void inversionModAttributeAdapterNeverMutatesOriginal(GameTestHelper h) {
        Vec3 at=arena(h,12003,16);var b=ModEntities.SHENRON.get().create(h.getLevel());b.configurePhaseForCommand(5,null);
        b.setPos(at);b.setNoAi(true);h.getLevel().addFreshEntity(b);var enemy=pig(h,at.add(0,0,8));
        var attribute=net.neoforged.neoforge.common.NeoForgeMod.SWIM_SPEED;
        var instance=enemy.getAttribute(attribute);h.assertTrue(instance!=null,"NeoForge mod attribute exists");
        var modifier=new net.minecraft.world.entity.ai.attributes.AttributeModifier(
                net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("shenronvoid","audit_swim"),.5,
                net.minecraft.world.entity.ai.attributes.AttributeModifier.Operation.ADD_VALUE);
        instance.addTransientModifier(modifier);double base=instance.getBaseValue(),normal=instance.getValue();var modifiers=Set.copyOf(instance.getModifiers());
        RealityInversion.registerAttributeAdapter(attribute.unwrapKey().orElseThrow().location(),(entity,value)->-value);
        h.assertTrue(RealityInversion.begin(b),"native field starts");
        h.assertTrue(enemy.getAttributeValue(attribute)==-normal,"registered non-vanilla attribute uses the adapter");
        h.assertTrue(instance.getBaseValue()==base&&instance.getModifiers().equals(modifiers),"base and original modifier remain untouched during inversion");
        h.runAfterDelay(145,()->{
            h.assertTrue(enemy.getAttributeValue(attribute)==normal,"mod attribute restores exactly at field expiry");
            h.assertTrue(instance.getBaseValue()==base&&instance.getModifiers().equals(modifiers),"expiry adds no persistent modifier");
            b.discard();enemy.discard();System.out.println("AUDIT_MOD_ATTRIBUTE_PASS neoforge:swim_speed inverted=true restored=true originalModifier=true");h.succeed();
        });
    }
    @GameTest(template="empty",timeoutTicks=240)
    public static void vortexRemembersRealDamageAndBurstsExactlyOnce(GameTestHelper h)throws Exception {
        var owners=new ArrayList<ShenronBossEntity>();var victims=new ArrayList<LivingEntity>();
        double[] expected=new double[2];float[] afterInitialHits=new float[2];
        for(int i=0;i<2;i++){
            Vec3 at=arena(h,13003+i*512,16);var b=ModEntities.SHENRON.get().create(h.getLevel());b.configurePhaseForCommand(i==0?3:5,null);
            b.setPos(at);b.setNoAi(true);b.setNoGravity(true);h.getLevel().addFreshEntity(b);
            if(i==1){
                var write=ShenronBossEntity.class.getDeclaredMethod("setHealthFromBossLogic",float.class);write.setAccessible(true);write.invoke(b,1F);
                b.hurt(b.damageSources().genericKill(),10000);h.assertTrue(b.isFinalRage(),"Rage fixture starts");
                b.setNoAi(true); // Isolate arithmetic; fighting Rage is exercised in the separate live-AI suite.
            }
            var enemy=pig(h,at.add(0,0,8));enemy.getAttribute(Attributes.MAX_ABSORPTION).setBaseValue(20);enemy.setAbsorptionAmount(20);
            float initial=enemy.getHealth()+enemy.getAbsorptionAmount();ShenronAbyssVortex.applyVortex(h.getLevel(),enemy,b);
            enemy.invulnerableTime=0;enemy.hurt(b.damageSources().mobAttack(b),100);
            enemy.invulnerableTime=0;enemy.hurt(b.damageSources().source(net.minecraft.world.damagesource.DamageTypes.MAGIC,b),50);
            double actual=initial-enemy.getHealth()-enemy.getAbsorptionAmount();expected[i]=actual*.85;afterInitialHits[i]=enemy.getHealth();
            h.assertTrue(Math.abs(actual-(i==0?150:300))<.1,"two real components plus absorption are recorded");
            owners.add(b);victims.add(enemy);
        }
        h.runAfterDelay(190,()->{
            for(int i=0;i<2;i++)h.assertTrue(victims.get(i).getHealth()==afterInitialHits[i],"generic Vortex never adds the field-only 12-damage DOT");
        });
        h.runAfterDelay(225,()->{
            for(int i=0;i<2;i++){
                var victim=victims.get(i);
                h.assertTrue(Math.abs(afterInitialHits[i]-victim.getHealth()-expected[i])<.1,
                        "one 85% burst, including Rage without applying its multiplier twice: "+i+" actual="+(afterInitialHits[i]-victim.getHealth())+" expected="+expected[i]);
                h.assertTrue(!victim.hasEffect(com.bich.shenron.registry.ModMobEffects.VORTEX)
                        &&!victim.getPersistentData().contains("ShenronVortexDamageMemory"),"effect and memory clean up before callbacks");
                owners.get(i).discard();victim.discard();
            }
            System.out.println("AUDIT_VORTEX_MEMORY_PASS baseBurst=127.5 rageBurst=255 absorption=true recursion=false genericDOT=false");h.succeed();
        });
    }
    @GameTest(template="empty",timeoutTicks=20)
    public static void orbitalMagicBreaksWardsBeforeBodyImmunity(GameTestHelper h) {
        Vec3 at=arena(h,14503,16);var b=ModEntities.SHENRON.get().create(h.getLevel());b.configurePhaseForCommand(5,null);
        b.setPos(at);b.setNoAi(true);h.getLevel().addFreshEntity(b);var enemy=pig(h,at.add(0,0,8));
        h.assertTrue(ShenronOrbitalShields.summon(b),"five native wards spawn");
        h.assertTrue(!ShenronOrbitalShields.summon(b),"cannot replace surviving wards");
        b.hurt(b.damageSources().source(net.minecraft.world.damagesource.DamageTypes.MAGIC,enemy),19);
        int live=0;for(int i=0;i<5;i++)if(b.getOrbitalShieldDurability(i)==2000)live++;
        h.assertTrue(live==5,"sub-threshold magic is not accumulated into a later shatter");
        b.hurt(enemy.damageSources().mobAttack(enemy),4500);
        live=0;for(int i=0;i<5;i++)if(b.getOrbitalShieldDurability(i)>0)live++;
        h.assertTrue(live==4&&b.getShield()==61500,"one 2000-point ward consumes its budget and 2500 overflows to Ether");
        for(int i=0;i<4;i++)b.hurt(b.damageSources().source(net.minecraft.world.damagesource.DamageTypes.MAGIC,enemy),20);
        h.assertTrue(!b.hasOrbitalShields()&&b.getShield()==61500&&b.getHealth()==6400,"four magic hits break four wards while body immunity remains intact");
        b.discard();enemy.discard();System.out.println("AUDIT_ORBITAL_PASS physical=2000 magicThreshold=20 bodyImmunity=true rawOverflow=2500");h.succeed();
    }
    @GameTest(template="empty",timeoutTicks=350)
    public static void abyssFieldOwnsItsPulsesAndTenSecondMemory(GameTestHelper h) {
        Vec3 at=arena(h,15003,24);var b=ModEntities.SHENRON.get().create(h.getLevel());b.configurePhaseForCommand(5,null);
        b.setPos(at);b.setNoAi(true);b.setNoGravity(true);h.getLevel().addFreshEntity(b);var enemy=pig(h,at.add(8,0,0));
        var field=ModEntities.ABYSS_VORTEX.get().create(h.getLevel());field.setPos(enemy.position());field.initialize(b.getUUID(),h.getLevel().getGameTime());h.getLevel().addFreshEntity(field);
        var state=new Object(){int age,pulses,settled;double periodic,burst;boolean validPulse=true;};
        var type=net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.DAMAGE_TYPE,
                net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("shenronvoid","vortex_magic"));
        java.util.function.Consumer<net.neoforged.neoforge.event.entity.living.LivingDamageEvent.Post> recorder=e->{
            if(e.getEntity()!=enemy||e.getSource().getEntity()!=b)return;
            if(e.getSource().is(type)){state.validPulse&=Math.abs(e.getNewDamage()-12)<.01;state.pulses++;state.periodic+=e.getNewDamage();}
            else if(e.getSource().is(net.minecraft.world.damagesource.DamageTypes.MAGIC))state.burst+=e.getNewDamage();
        };
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener(recorder);
        h.onEachTick(()->{
            int t=++state.age;enemy.setPos(at.add(8,0,0));enemy.setDeltaMovement(Vec3.ZERO);enemy.invulnerableTime=1000;
            if(t==120){field.discard();h.assertTrue(state.pulses>=10,"native field caused repeated real damage");
                h.assertTrue(enemy.getEffect(net.minecraft.world.effect.MobEffects.MOVEMENT_SLOWDOWN).getDuration()>=180,"Slowness II retains the original ten-second duration");}
            if(t==150)state.settled=state.pulses;
            if(t==200)h.assertTrue(state.pulses==state.settled,"leaving/removing the field stops its DOT");
            if(t==340){
                net.neoforged.neoforge.common.NeoForge.EVENT_BUS.unregister(recorder);
                h.assertTrue(state.validPulse,"core pulses retain base 12 and ordinary passive growth despite existing i-frames");
                h.assertTrue(Math.abs(state.burst-state.periodic*.85)<.1,"85% memory includes every actual field pulse exactly once");
                b.discard();enemy.discard();System.out.println("AUDIT_ABYSS_FIELD_PASS pulse=12 interval=10 memory85=true exitStopsDOT=true");h.succeed();
            }
        });
    }
    @GameTest(template="empty",timeoutTicks=880)
    public static void fourTornadoesDeliverSixtyPulsesAndMemoryBurst(GameTestHelper h) {
        Vec3 at=arena(h,16003,30);var b=ModEntities.SHENRON.get().create(h.getLevel());b.configurePhaseForCommand(5,null);
        b.setPos(at);b.setNoAi(true);b.setNoGravity(true);h.getLevel().addFreshEntity(b);var enemy=pig(h,at.add(0,0,10));enemy.setOnGround(true);b.setTarget(enemy);
        ShenronPhase3SkillSystem.spawnTornadoField(b);
        var visuals=h.getLevel().getEntitiesOfClass(ShenronSilverTornadoEntity.class,b.getBoundingBox().inflate(40),e->!e.isRemoved());
        h.assertTrue(visuals.size()==4,"exactly four grounded columns");Vec3 center=visuals.getFirst().position();enemy.setPos(center);
        var state=new Object(){int age,pulses,wrongDOT;double damage,burst;};
        var dotType=net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.DAMAGE_TYPE,
                net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("shenronvoid","vortex_magic"));
        java.util.function.Consumer<net.neoforged.neoforge.event.entity.living.LivingDamageEvent.Post> recorder=e->{
            if(e.getEntity()!=enemy||e.getSource().getEntity()!=b)return;
            if(e.getSource().is(dotType))state.wrongDOT++;
            if(e.getSource().is(net.minecraft.world.damagesource.DamageTypes.MAGIC)){
                if(enemy.hasEffect(com.bich.shenron.registry.ModMobEffects.VORTEX)){state.pulses++;state.damage+=e.getNewDamage();}
                else state.burst+=e.getNewDamage();
            }
        };
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener(recorder);
        h.onEachTick(()->{
            enemy.setPos(center);enemy.setDeltaMovement(Vec3.ZERO);
            if(++state.age==850){
                net.neoforged.neoforge.common.NeoForge.EVENT_BUS.unregister(recorder);
                h.assertTrue(state.pulses==60,"full thirty seconds includes the last 0.5-second pulse: "+state.pulses);
                h.assertTrue(state.wrongDOT==0,"skill 9 never borrows skill 35's 12-damage core pulse");
                h.assertTrue(Math.abs(state.burst-state.damage*.85)<.2,"tornado Vortex releases 85% recorded damage after expiry");
                h.assertTrue(visuals.stream().allMatch(Entity::isRemoved),"all four visuals finish with their hazards");
                b.discard();enemy.discard();System.out.println("AUDIT_TORNADO_PASS count=4 pulses=60 duration=600 memory85=true noExtraDOT=true");h.succeed();
            }
        });
    }
    @GameTest(template="empty",timeoutTicks=1520)
    public static void forcedPersistentSkillsKeepTheirRealLifetimes(GameTestHelper h) {
        var owners=new ArrayList<ShenronBossEntity>();var victims=new ArrayList<LivingEntity>();
        String[] names={"METEOR_SHOWER","ABYSS_VORTEX","ORBITAL_SHIELDS"};
        var source=h.getLevel().getServer().createCommandSourceStack().withLevel(h.getLevel()).withPermission(2);
        for(int i=0;i<names.length;i++){
            Vec3 at=arena(h,17503+i*512,55);var b=ModEntities.SHENRON.get().create(h.getLevel());b.setPos(at);b.setNoAi(true);h.getLevel().addFreshEntity(b);
            var victim=pig(h,at.add(8,0,0));b.setTarget(victim);h.assertTrue(ForceSkillTest.start(source,b,names[i]),"persistent forced cast "+names[i]);owners.add(b);victims.add(victim);
        }
        h.runAfterDelay(75,()->{
            for(var b:owners)h.assertTrue(ForceSkillTest.active(b),"pose completion must not terminate a persistent skill");
            h.assertTrue(ShenronPhase5MeteorShower.active(owners.get(0))&&ShenronAbyssVortex.active(owners.get(1)),"both 60-second effects survive cast completion");
            var wards=owners.get(2);for(int i=0;i<5;i++)wards.hurt(wards.damageSources().source(net.minecraft.world.damagesource.DamageTypes.MAGIC,victims.get(2)),20);
        });
        h.runAfterDelay(85,()->h.assertTrue(!ForceSkillTest.active(owners.get(2))&&owners.get(2).isPhase1(),"ward test restores original state after all five are broken"));
        h.runAfterDelay(1100,()->h.assertTrue(ForceSkillTest.active(owners.get(0))&&ForceSkillTest.active(owners.get(1)),"full original 60-second leases are preserved"));
        h.runAfterDelay(1490,()->{
            for(int i=0;i<owners.size();i++){
                var b=owners.get(i);h.assertTrue(!ForceSkillTest.active(b)&&b.isPhase1(),"persistent cast naturally restores saved phase: "+names[i]);
                h.assertTrue(h.getLevel().getEntitiesOfClass(ShenronAbyssVortexEntity.class,b.getBoundingBox().inflate(100),e->b.getUUID().equals(e.ownerUUID())).isEmpty(),"no abandoned test funnel");
                b.discard();victims.get(i).discard();
            }
            System.out.println("AUDIT_FORCE_LEASE_PASS meteor=1200 vortex=1200 statuses=200 wardsUntilBroken=true cleanup=true");h.succeed();
        });
    }
    @GameTest(template="empty",timeoutTicks=20)
    public static void injuryPunchUsesFistHeightAndRealHitbox(GameTestHelper h) {
        Vec3 at=arena(h,19503,16);var b=ModEntities.SHENRON.get().create(h.getLevel());b.configurePhaseForCommand(5,null);
        b.setPos(at);b.setNoAi(true);h.getLevel().addFreshEntity(b);var inside=pig(h,at.add(0,0,4.7));
        ShenronPhase5InjuryPunch.tick(h.getLevel(),b,inside,ShenronInjuryRules.IMPACT_TICK);
        h.assertTrue(Math.abs(inside.getHealth()-8920)<.1,"hitbox edge inside 4.5 reach receives 80+10% MaxHP");
        h.assertTrue(inside.hasEffect(com.bich.shenron.registry.ModMobEffects.INJURY),"a real punch earns one Injury stack");
        for(int i=0;i<20;i++)ShenronInjuryEffect.apply(inside);
        inside.invulnerableTime=0;inside.hurt(b.damageSources().mobAttack(b),10);
        h.assertTrue(Math.abs(inside.getHealth()-8880)<.1,"Injury caps at +300%, not an unbounded multiplier");
        var outside=pig(h,at.add(0,0,5.5));var behind=pig(h,at.add(0,0,-3));
        ShenronPhase5InjuryPunch.tick(h.getLevel(),b,outside,ShenronInjuryRules.IMPACT_TICK);
        ShenronPhase5InjuryPunch.tick(h.getLevel(),b,behind,ShenronInjuryRules.IMPACT_TICK);
        h.assertTrue(outside.getHealth()==10000&&behind.getHealth()==10000,"range and committed facing still allow misses");
        BlockPos wall=BlockPos.containing(at.add(0,0,2));for(int x=-2;x<=2;x++)for(int y=0;y<4;y++)h.getLevel().setBlock(wall.offset(x,y,0),Blocks.OBSIDIAN.defaultBlockState(),2);
        var blocked=pig(h,at.add(0,0,3));ShenronPhase5InjuryPunch.tick(h.getLevel(),b,blocked,ShenronInjuryRules.IMPACT_TICK);
        h.assertTrue(blocked.getHealth()==10000,"obstruction blocks the fist ray");
        for(var e:List.of(b,inside,outside,behind,blocked))e.discard();
        System.out.println("AUDIT_INJURY_PUNCH_PASS physical=1080 hitboxEdge=true stackCap=10 outsideMiss=true behindMiss=true wallMiss=true");h.succeed();
    }
    @GameTest(template="empty",timeoutTicks=330)
    public static void forcedMirrorActuallyFightsAndIsCleanedOnReplacement(GameTestHelper h) {
        Vec3 at=arena(h,20503,40);var b=ModEntities.SHENRON.get().create(h.getLevel());b.setPos(at);b.setNoAi(true);h.getLevel().addFreshEntity(b);
        var enemy=pig(h,at.add(0,0,12));com.bich.shenron.command.CommandImmortality.set(enemy,true);b.setTarget(enemy);
        var source=h.getLevel().getServer().createCommandSourceStack().withLevel(h.getLevel()).withPermission(2);
        h.assertTrue(ForceSkillTest.start(source,b,"PHASE5_MIRROR"),"native forced Mirror starts");
        var state=new Object(){int age,activeTicks;ShenronBossEntity mirror;};
        h.onEachTick(()->{
            int t=++state.age;
            if(state.mirror==null){var copies=h.getLevel().getEntitiesOfClass(ShenronBossEntity.class,b.getBoundingBox().inflate(40),ShenronBossEntity::isPhase5Mirror);
                if(!copies.isEmpty())state.mirror=copies.getFirst();}
            if(state.mirror!=null&&(!com.bich.shenron.entity.ai.ShenronPhase2CombatGoal.getActiveSkillName(state.mirror).equals("IDLE")||state.mirror.isComboAttackActive()))state.activeTicks++;
            if(t==280){
                h.assertTrue(state.mirror!=null&&state.activeTicks>20,"forced summon keeps a functional combat brain while its owner is in test mode");
                var mirror=state.mirror;ForceSkillTest.finish(b.getUUID());
                h.assertTrue(mirror.isRemoved()&&b.isPhase1(),"explicit command completion cleans its summoned copy and restores the owner");
                b.discard();enemy.discard();System.out.println("AUDIT_FORCE_MIRROR_PASS activeCastTicks="+state.activeTicks+" cleanup=true");h.succeed();
            }
        });
    }
    @GameTest(template="empty",timeoutTicks=20)
    public static void phaseFiveClonesBorrowOffenseButNeverHealOrGainEther(GameTestHelper h)throws Exception {
        Vec3 at=arena(h,21503,24);var owner=ModEntities.SHENRON.get().create(h.getLevel());owner.configurePhaseForCommand(5,null);
        owner.setPos(at);owner.setNoAi(true);h.getLevel().addFreshEntity(owner);var enemy=pig(h,at.add(0,0,12));
        var copies=new ArrayList<ShenronBossEntity>();
        for(int i=0;i<3;i++){
            var copy=ModEntities.SHENRON.get().create(h.getLevel());copy.initializePhase3Clone(owner);copy.setPos(at.add(i*3-3,0,0));copy.setNoAi(true);copy.setTarget(enemy);h.getLevel().addFreshEntity(copy);owner.registerPhase3Clone(copy.getUUID());copies.add(copy);
        }
        var first=copies.get(0);h.assertTrue(first.canUsePhase5Offense()&&!first.canUseFullPhase5Skills(),"separate attack permission from full boss privileges");
        var write=ShenronBossEntity.class.getDeclaredMethod("setHealthFromBossLogic",float.class);write.setAccessible(true);write.invoke(first,first.getMaxHealth()*.5F);float hp=first.getHealth();
        first.castInheritedPhase2Heal();h.assertTrue(first.getHealth()==hp&&!first.canCastInheritedPhase2Heal(),"skill-8 clones cannot heal through a direct call");
        h.assertTrue(ShenronCombatDamage.hitThunderstorm(first,enemy),"borrowed Phase-5 lightning causes real damage");
        ShenronPhase5Thunderstorm.tick(h.getLevel(),first,enemy,0);
        h.assertTrue(ShenronPhase5Mirror.conflicts(owner,"AREA_CURSE"),"owner sees its ordinary clone's active lightning lease");
        h.assertTrue(ShenronPhase5Mirror.conflicts(copies.get(1),"THUNDERSTORM"),"siblings cannot multiply the same ten-bolt storm");
        h.assertTrue(ShenronPhase5MeteorShower.begin(copies.get(1)),"second copy can cast uncharged Phase-5 Meteor Shower");
        h.assertTrue(ShenronPhase5Mirror.conflicts(owner,"ABSOLUTE_ANNIHILATION"),"clone meteor lease blocks an overlapping owner Ultimate");
        h.assertTrue(!ShenronAbyssVortex.canSummon(copies.get(2)),"a third copy cannot stack another heavy field over its sibling's shower");
        first.healShield(1000);first.healShieldFromMeteorShower();h.assertTrue(first.getShield()==0,"ordinary copies never gain Ether");
        var source=h.getLevel().getServer().createCommandSourceStack().withLevel(h.getLevel()).withPermission(2);
        h.assertTrue(!CelestialAnnihilation.canStart(first)&&!ForceSkillTest.start(source,first,"CELESTIAL_ANNIHILATION"),"original-only Ultimate remains forbidden even in test mode");
        owner.clearCommandSkillTestEffects();h.assertTrue(copies.stream().allMatch(Entity::isRemoved),"all registered copies clean up");owner.discard();enemy.discard();
        System.out.println("AUDIT_CLONE_PERMISSIONS_PASS phase5Offense=true heal=false ether=false originalUltimate=false sharedLeases=true");h.succeed();
    }
    @GameTest(template="empty",timeoutTicks=440)
    public static void finalRageFightsWithoutPlayerOrForcedSimulationChunks(GameTestHelper h)throws Exception {
        Vec3 at=arena(h,22503,40);var b=ModEntities.SHENRON.get().create(h.getLevel());b.configurePhaseForCommand(5,null);b.setPos(at);h.getLevel().addFreshEntity(b);
        var enemy=pig(h,at.add(0,0,12));com.bich.shenron.command.CommandImmortality.set(enemy,true);b.setTarget(enemy);
        var write=ShenronBossEntity.class.getDeclaredMethod("setHealthFromBossLogic",float.class);write.setAccessible(true);write.invoke(b,1F);b.hurt(b.damageSources().genericKill(),10000);
        h.assertTrue(b.isFinalRage(),"real fatal hit starts Rage");
        for(int x=(net.minecraft.util.Mth.floor(at.x)-40)>>4;x<=(net.minecraft.util.Mth.floor(at.x)+40)>>4;x++)
            for(int z=(net.minecraft.util.Mth.floor(at.z)-40)>>4;z<=(net.minecraft.util.Mth.floor(at.z)+40)>>4;z++)h.getLevel().setChunkForced(x,z,false);
        int started=b.tickCount;var state=new Object(){int age,casts;};
        h.onEachTick(()->{
            int age=++state.age;enemy.setPos(at.add(0,0,12));enemy.setDeltaMovement(Vec3.ZERO);
            if(age<400){h.assertTrue(b.isFinalRage()&&!b.isNoAi(),"Rage stays active and AI-enabled without external simulation tickets");
                if(!com.bich.shenron.entity.ai.ShenronPhase2CombatGoal.getActiveSkillName(b).equals("IDLE")||b.isComboAttackActive())state.casts++;}
            if(age==410){
                h.assertTrue(b.getFinalRageTicks()==400&&!b.isFinalRage()&&b.isCombatSuppressed(),"own short ticket carries Rage to Death exactly once");
                h.assertTrue(b.tickCount-started>=360&&state.casts>30,"native entity simulation and attacks really continued: ticks="+(b.tickCount-started)+" casts="+state.casts);
                b.discard();enemy.discard();System.out.println("AUDIT_RAGE_SIMULATION_PASS externalForcedChunks=false ticks=400 nativeSteps="+(b.tickCount-started)+" castTicks="+state.casts);h.succeed();
            }
        });
    }
    @GameTest(template="empty",timeoutTicks=20)
    public static void realDamageBudgetsForInheritedAndPhaseFiveSpells(GameTestHelper h)throws Exception {
        Vec3 at=arena(h,23503,24);var b=ModEntities.SHENRON.get().create(h.getLevel());b.configurePhaseForCommand(5,null);b.setPos(at);b.setNoAi(true);h.getLevel().addFreshEntity(b);
        var victim=pig(h,at.add(0,0,8));victim.invulnerableTime=1000;h.assertTrue(ShenronCombatDamage.hitLaser(b,victim)&&Math.abs(victim.getHealth()-9190)<.1,"skill 3 magic=10+8% MaxHP");victim.discard();
        victim=pig(h,at.add(0,0,8));victim.invulnerableTime=1000;h.assertTrue(ShenronCombatDamage.hitThunderstorm(b,victim)&&Math.abs(victim.getHealth()-9798)<.1,"skill 24 magic=2+2% MaxHP");victim.discard();
        victim=pig(h,at.add(0,0,8));b.setShield(60000);
        var meteor=ShenronPhase5MeteorShower.class.getDeclaredMethod("impact",net.minecraft.server.level.ServerLevel.class,ShenronBossEntity.class,Vec3.class);meteor.setAccessible(true);meteor.invoke(null,h.getLevel(),b,victim.position());
        h.assertTrue(Math.abs(victim.getHealth()-9640)<.1&&b.getShield()==60024,"skill 26 physical=240 magic=120 and one +24 Ether reward");victim.discard();
        victim=pig(h,at.add(0,0,8));victim.invulnerableTime=1000;
        var arrow=ShenronPhase3SkillSystem.class.getDeclaredMethod("explodeGiantArrow",net.minecraft.server.level.ServerLevel.class,ShenronBossEntity.class,Vec3.class);arrow.setAccessible(true);arrow.invoke(null,h.getLevel(),b,victim.position());
        h.assertTrue(Math.abs(victim.getHealth()-9340)<.1,"skill 12 receives both magic=300 and explosion=360 despite prior i-frames");victim.discard();
        victim=pig(h,at.add(0,0,8));var radial=ShenronPhase3SkillSystem.class.getDeclaredMethod("hitRadialSlash",ShenronBossEntity.class,LivingEntity.class);radial.setAccessible(true);radial.invoke(null,b,victim);
        h.assertTrue(Math.abs(victim.getHealth()-9590)<.1,"skill 13 has physical=210 plus magic=200 from the same current-HP snapshot");victim.discard();
        victim=pig(h,at.add(0,0,8));b.setTarget(victim);ShenronPhase3SkillSystem.fireBeam(b,victim);
        h.assertTrue(Math.abs(victim.getHealth()-9798)<.1,"skill 15 real beam hit applies 2+2% CurrentHP");victim.discard();
        victim=pig(h,at.add(0,0,8));victim.getAttribute(Attributes.MAX_ABSORPTION).setBaseValue(32);victim.setAbsorptionAmount(32);float original=victim.getHealth()+victim.getAbsorptionAmount(),absorption=victim.getAbsorptionAmount();
        ShenronPhase3SkillSystem.punishAbsorption(b,victim);h.assertTrue(Math.abs(original-victim.getHealth()-victim.getAbsorptionAmount()-absorption)<.1,"skill 16 Void equals real server absorption");
        victim.setAbsorptionAmount(0);float health=victim.getHealth();ShenronPhase3SkillSystem.punishAbsorption(b,victim);h.assertTrue(victim.getHealth()==health,"skill 16 does nothing without absorption");victim.discard();
        Vec3 center=at.add(0,1,10);var orbVictims=new ArrayList<LivingEntity>();int[] distances={0,2,5};float[] expected={5800,7900,8950};
        for(int d:distances){var p=pig(h,center.add(d,0,0));p.setPos(p.position().add(0,-p.getBbHeight()*.5,0));orbVictims.add(p);}
        var orb=ShenronPhase3SkillSystem.class.getDeclaredMethod("explodeVoidOrb",net.minecraft.server.level.ServerLevel.class,ShenronBossEntity.class,Vec3.class);orb.setAccessible(true);orb.invoke(null,h.getLevel(),b,center);
        for(int i=0;i<3;i++){h.assertTrue(Math.abs(orbVictims.get(i).getHealth()-expected[i])<.1,"skill 17 inner/middle/outer x4/x2/x1 actual damage "+i);orbVictims.get(i).discard();}
        victim=pig(h,at.add(0,0,8));b.setTarget(victim);ShenronPhase3SkillSystem.launchAirSlashBarrage(b,victim);
        var projectiles=ShenronPhase3SkillSystem.class.getDeclaredField("PROJECTILES");projectiles.setAccessible(true);
        @SuppressWarnings("unchecked") var map=(Map<ShenronBossEntity,List<?>>)projectiles.get(null);
        h.assertTrue(map.get(b).size()==18,"skill 11 creates exactly 18 independently simulated blades");ShenronPhase3SkillSystem.clearForBoss(b);
        ShenronPhase3SkillSystem.launchRadialSlashes(b);h.assertTrue(map.get(b).size()>=60&&map.get(b).size()<=64,"skill 13 creates 60-64 blades");
        b.discard();victim.discard();System.out.println("AUDIT_REAL_BUDGETS_PASS ids=3,11,12,13,15,16,17,24,26 nativeDamage=true splitComponents=true");h.succeed();
    }
    @GameTest(template="empty",timeoutTicks=85)
    public static void slashReallyPiercesEnemiesAndSoftBlocksButNotWalls(GameTestHelper h) {
        Vec3 at=arena(h,24503,24);var b=ModEntities.SHENRON.get().create(h.getLevel());b.setPos(at);b.setNoAi(true);b.setNoGravity(true);h.getLevel().addFreshEntity(b);
        var first=pig(h,at.add(0,0,8));var second=pig(h,at.add(0,0,12));var blocked=pig(h,at.add(0,0,18));
        double feet=b.getEyeY()-.30-first.getEyeHeight();
        Vec3 a=new Vec3(first.getX(),feet,first.getZ()),c=new Vec3(second.getX(),feet,second.getZ()),d=new Vec3(blocked.getX(),feet,blocked.getZ());
        first.setPos(a);second.setPos(c);blocked.setPos(d);
        BlockPos dirt=BlockPos.containing(b.getX(),b.getEyeY()-.30,b.getZ()+4);
        for(int y=-1;y<=1;y++)h.getLevel().setBlock(dirt.offset(0,y,0),Blocks.DIRT.defaultBlockState(),2);
        BlockPos wall=BlockPos.containing(b.getX(),b.getEyeY()-.30,b.getZ()+15);
        for(int x=-4;x<=4;x++)for(int y=-3;y<=3;y++)h.getLevel().setBlock(wall.offset(x,y,0),Blocks.OBSIDIAN.defaultBlockState(),2);
        int[] physical=new int[2],magic=new int[2];
        var measured=new Object(){boolean valid=true;float invalid;};
        java.util.function.Consumer<net.neoforged.neoforge.event.entity.living.LivingDamageEvent.Post> recorder=e->{
            if(e.getSource().getEntity()!=b)return;int index=e.getEntity()==first?0:e.getEntity()==second?1:-1;if(index<0)return;
            if(e.getSource().is(net.minecraft.world.damagesource.DamageTypes.MOB_ATTACK)){
                physical[index]++;if(Math.abs(e.getNewDamage()-1012)>=.1){measured.valid=false;measured.invalid=e.getNewDamage();}}
            // The existing Afterglow is a separate <=12-damage magical effect, not a slash component.
            if(e.getSource().is(net.minecraft.world.damagesource.DamageTypes.MAGIC)&&e.getNewDamage()>12.01){
                magic[index]++;if(Math.abs(e.getNewDamage()-512)>=.1){measured.valid=false;measured.invalid=e.getNewDamage();}}
        };
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener(recorder);
        h.assertTrue(new ShenronPhase1ProjectileSystem().launchSlashVolley(b,first,6)==6,"six actual projectiles launch");
        var state=new Object(){int age;};h.onEachTick(()->{
            first.setPos(a);second.setPos(c);blocked.setPos(d);for(var e:List.of(first,second,blocked))e.setDeltaMovement(Vec3.ZERO);
            if(++state.age==65){
                net.neoforged.neoforge.common.NeoForge.EVENT_BUS.unregister(recorder);
                h.assertTrue(measured.valid,"actual slash component formula: unexpected damage="+measured.invalid);
                for(int i=0;i<2;i++)h.assertTrue(physical[i]>=1&&physical[i]<=6&&physical[i]==magic[i],"each enemy receives paired components at most once per blade: "+i+" "+physical[i]+"/"+magic[i]);
                h.assertTrue(h.getLevel().getBlockState(dirt).isAir(),"blade destroys dirt softer than stone");
                h.assertTrue(blocked.getHealth()==10000&&h.getLevel().getBlockState(wall).is(Blocks.OBSIDIAN),"hard wall blocks all damage beyond it");
                b.discard();first.discard();second.discard();blocked.discard();System.out.println("AUDIT_SLASH_PASS pairedPhysical="+Arrays.toString(physical)+" magic="+Arrays.toString(magic)+" pierce=true softBlock=true wallStops=true");h.succeed();
            }
        });
    }
    @GameTest(template="empty",timeoutTicks=30)
    public static void healCurseShieldRestorationAndTargetTeleportContracts(GameTestHelper h)throws Exception {
        Vec3 at=arena(h,25503,30);var b=ModEntities.SHENRON.get().create(h.getLevel());b.setPos(at);b.setNoAi(true);b.setNoGravity(true);h.getLevel().addFreshEntity(b);var enemy=pig(h,at.add(0,0,12));
        var write=ShenronBossEntity.class.getDeclaredMethod("setHealthFromBossLogic",float.class);write.setAccessible(true);
        var basicTarget=ShenronBossEntity.class.getDeclaredField("basicAttackTarget");basicTarget.setAccessible(true);
        var phase1Heal=ShenronBossEntity.class.getDeclaredMethod("performPhase1Heal");phase1Heal.setAccessible(true);
        for(int phase:new int[]{1,2,3,5}){
            b.configurePhaseForCommand(phase,null);b.setNoAi(true);b.setTarget(enemy);basicTarget.set(b,enemy);write.invoke(b,b.getMaxHealth()*.5F);float before=b.getHealth();
            if(phase==1)phase1Heal.invoke(b);else b.castInheritedPhase2Heal();
            h.assertTrue(Math.abs(b.getHealth()-before-b.getMaxHealth()*.1F)<.1,"skill 2 heals exactly 10% in inherited phase "+phase);
            if(phase==2){var copy=ModEntities.SHENRON.get().create(h.getLevel());copy.initializeShadowClone(b);copy.setPos(at.add(4,0,0));copy.setNoAi(true);copy.setTarget(enemy);h.getLevel().addFreshEntity(copy);
                h.assertTrue(Math.abs(copy.getMaxHealth()-120)<.1&&copy.getShield()==0,"skill 4 keeps 10% HP and no Ether");write.invoke(copy,60F);copy.castInheritedPhase2Heal();h.assertTrue(Math.abs(copy.getHealth()-72)<.1,"legacy clone retains its permitted 10% heal");copy.discard();}
        }
        b.setShield(50000);h.assertTrue(b.castPhase5ShieldRestoration()&&b.getShield()==62800,"skill 27 restores 20% maximum Ether");
        b.castPhase5ShieldRestoration();h.assertTrue(b.getShield()==64000,"restoration clamps to the actual maximum");b.setShield(0);b.castPhase5ShieldRestoration();h.assertTrue(b.getShield()==12800,"explicit skill recovery correctly replaces the broken-shield timer");
        var near=pig(h,at.add(14.9,0,14.9));var outside=pig(h,at.add(15.6,0,0));
        var goal=com.bich.shenron.entity.ai.ShenronPhase2CombatGoal.commandGoal(b);var curse=goal.getClass().getDeclaredMethod("inflictAreaCurse",net.minecraft.server.level.ServerLevel.class);curse.setAccessible(true);curse.invoke(goal,h.getLevel());
        var slow=near.getEffect(net.minecraft.world.effect.MobEffects.MOVEMENT_SLOWDOWN);var weak=near.getEffect(net.minecraft.world.effect.MobEffects.WEAKNESS);
        h.assertTrue(slow!=null&&slow.getAmplifier()==9&&slow.getDuration()==60&&weak!=null&&weak.getAmplifier()==9&&weak.getDuration()==400&&ShenronStunHandler.isStunned(near),"skill 6 applies original levels and durations");
        h.assertTrue(!ShenronStunHandler.isStunned(outside),"30x30 field does not grow with the boss hitbox");
        Vec3 casterBefore=b.position();h.assertTrue(ShenronPhase5RandomTeleport.cast(b,enemy),"skill 28 safely moves the target");Vec3 destination=enemy.position();
        h.assertTrue(destination.distanceToSqr(at)>=25&&h.getLevel().noCollision(enemy),"destination stays at least five blocks away and clear of terrain");
        h.assertTrue(enemy.getEffect(com.bich.shenron.registry.ModMobEffects.INJURY).getDuration()==200,"teleport awards ten-second Injury");
        h.runAfterDelay(3,()->{
            h.assertTrue(b.position().distanceToSqr(casterBefore)<.01&&enemy.position().distanceToSqr(destination)<.01,"boss is not teleported and an existing stun cannot snap the relocated target back");
            for(var e:List.of(b,enemy,near,outside))e.discard();System.out.println("AUDIT_SUPPORT_CONTRACTS_PASS healPhases=1,2,3,5 clone4Heal=true curse=30x30 restore=20% targetTeleport=true stunAnchor=true");h.succeed();
        });
    }
    @GameTest(template="empty",timeoutTicks=300)
    public static void giantShadowAndScytheApplyTheirRealWeaponDamage(GameTestHelper h) {
        Vec3 at=arena(h,26503,40);var b=ModEntities.SHENRON.get().create(h.getLevel());b.configurePhaseForCommand(5,null);b.setPos(at);b.setNoAi(true);b.setNoGravity(true);h.getLevel().addFreshEntity(b);
        var enemy=pig(h,at.add(0,0,20));com.bich.shenron.command.CommandImmortality.set(enemy,true);b.setTarget(enemy);
        h.assertTrue(ShenronPhase5GiantShadow.summon(h.getLevel(),b,enemy),"native giant shadow starts");
        Vec3 other=arena(h,27015,40);var scytheBoss=ModEntities.SHENRON.get().create(h.getLevel());scytheBoss.configurePhaseForCommand(5,null);scytheBoss.setPos(other);scytheBoss.setNoAi(true);scytheBoss.setNoGravity(true);h.getLevel().addFreshEntity(scytheBoss);
        var bladeVictim=pig(h,other.add(0,0,20));scytheBoss.setTarget(bladeVictim);ShenronScythe.begin(scytheBoss);long started=h.getLevel().getGameTime();
        var state=new Object(){int age;};h.onEachTick(()->{
            int t=++state.age;scytheBoss.setPos(other);scytheBoss.setDeltaMovement(Vec3.ZERO);int age=(int)(h.getLevel().getGameTime()-started);
            if(age<120)h.assertTrue(bladeVictim.getHealth()==10000,"Scythe keeps its full six-second charge");
            if(age==123){Vec3 contact=ShenronScythe.point(scytheBoss,128,-87,26);bladeVictim.setPos(contact.add(0,-bladeVictim.getBbHeight()*.5,0));bladeVictim.setDeltaMovement(Vec3.ZERO);bladeVictim.invulnerableTime=1000;}
            ShenronScythe.tick(scytheBoss,bladeVictim);
            if(t==260){
                double damage=enemy.getPersistentData().getDouble("ShenronImmortalTotalDamage"),component=enemy.getPersistentData().getFloat("ShenronImmortalLastDamage");
                double factor=damage/(3*(1000+enemy.getMaxHealth()+b.getMaxHealth()));
                h.assertTrue(factor>=15&&factor<15.01&&Math.abs(damage-component*3)<1,"giant shadow applies three full x15 budgets exactly once: "+damage+" factor="+factor);
                h.assertTrue(h.getLevel().getEntitiesOfClass(ShenronGiantShadowEntity.class,b.getBoundingBox().inflate(40),s->s.isOwnedBy(b)).isEmpty(),"one-shot giant apparition disappears");
                h.assertTrue(Math.abs(bladeVictim.getHealth()-7400)<.1,"actual swept Scythe contact deals 100+25% MaxHP Void once: "+bladeVictim.getHealth());
                ShenronScythe.stop(scytheBoss);b.discard();enemy.discard();scytheBoss.discard();bladeVictim.discard();System.out.println("AUDIT_HEAVY_WEAPONS_PASS giantShadowMultiplier=15 components=3 scytheCharge=120 scytheVoid=2600 swept=true");h.succeed();
            }
        });
    }
    @GameTest(template="empty",timeoutTicks=220)
    @SuppressWarnings({"rawtypes","unchecked"})
    public static void inheritedGrabDrainsThenThrowsAndReleasesInPhaseFive(GameTestHelper h)throws Exception {
        Vec3 at=arena(h,28003,30);var b=ModEntities.SHENRON.get().create(h.getLevel());b.configurePhaseForCommand(5,null);b.setPos(at);b.setNoAi(true);b.setNoGravity(true);h.getLevel().addFreshEntity(b);
        var enemy=pig(h,at.add(0,0,3));b.setTarget(enemy);var write=ShenronBossEntity.class.getDeclaredMethod("setHealthFromBossLogic",float.class);write.setAccessible(true);write.invoke(b,3000F);b.setShield(50000);
        BlockPos wall=BlockPos.containing(at);for(int d=-10;d<=10;d++)for(int y=0;y<12;y++)for(int side:new int[]{-10,10}){
            h.getLevel().setBlock(wall.offset(d,y,side),Blocks.OBSIDIAN.defaultBlockState(),2);
            h.getLevel().setBlock(wall.offset(side,y,d),Blocks.OBSIDIAN.defaultBlockState(),2);
        }
        var goal=com.bich.shenron.entity.ai.ShenronPhase2CombatGoal.commandGoal(b);var targetField=goal.getClass().getDeclaredField("target");targetField.setAccessible(true);targetField.set(goal,enemy);
        Class kind=Class.forName(goal.getClass().getName()+"$Skill");var activate=goal.getClass().getDeclaredMethod("activateSkill",kind,boolean.class);activate.setAccessible(true);activate.invoke(goal,Enum.valueOf(kind,"THROAT_GRAB"),false);
        var state=new Object(){int age,drains,collisions;long first=-1,last;double drained;boolean formula=true;String trace="";};
        java.util.function.Consumer<net.neoforged.neoforge.event.entity.living.LivingDamageEvent.Post> recorder=e->{
            if(e.getEntity()!=enemy||e.getSource().getEntity()!=b)return;
            double scale=b.getAttackGrowthMultiplier()*b.getAttackOutputScale();
            if(e.getSource().is(net.minecraft.world.damagesource.DamageTypes.MAGIC)){
                state.drains++;state.drained+=e.getNewDamage();long now=h.getLevel().getGameTime();if(state.first<0)state.first=now;state.last=now;
                state.formula&=Math.abs(e.getNewDamage()-110*scale)<.1;
            } else if(e.getSource().is(net.minecraft.world.damagesource.DamageTypes.MOB_ATTACK)){
                state.collisions++;double before=enemy.getHealth()+e.getNewDamage();state.formula&=Math.abs(e.getNewDamage()-(20+.1*before)*scale)<1;
            }
        };
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener(recorder);
        h.onEachTick(()->{
            int t=++state.age;goal.tick();
            // Vanilla NoAI mobs skip travel; let the released victim actually move.
            if(t==112)enemy.setNoAi(false);
            if(t==116||t==130||t==150)state.trace+=" t="+t+" pos="+enemy.position().subtract(at)+" velocity="+enemy.getDeltaMovement()+" expiry="+enemy.getPersistentData().getLong("ShenronThrowExpires")+" collision="+enemy.horizontalCollision;
            if(t==180){
                net.neoforged.neoforge.common.NeoForge.EVENT_BUS.unregister(recorder);
                h.assertTrue(state.drains==10&&state.last-state.first==90&&state.formula,"ten original half-second drains and physical collision formula: "+state.drains+" span="+(state.last-state.first));
                h.assertTrue(Math.abs(b.getHealth()-3000-state.drained)<.2,"each actual HP loss is stolen as HP exactly once");
                h.assertTrue(b.getShield()>=50000+state.drained-.2&&b.getShield()<=50000+state.drained+40,"Ether receives the same actual drain plus ordinary passive regeneration");
                h.assertTrue(state.collisions==1,"Phase-5 inheritance must launch the victim and damage it once on the wall: "+state.collisions+state.trace);
                h.assertTrue(!ShenronStunHandler.isStunned(enemy)&&enemy.isNoGravity()&&!b.isSpecialSkillCasting(),"grab restores the victim's original gravity and releases stun/cast state");
                goal.stop();b.discard();enemy.discard();System.out.println("AUDIT_GRAB_PASS phase=5 drains=10 interval=10 spanToThrow=100 hpAndEther=true wallPhysical=true cleanup=true");h.succeed();
            }
        });
    }
    @GameTest(template="empty",timeoutTicks=740)
    @SuppressWarnings("unchecked")
    public static void absoluteCommandChecksAllTenOrdersAndReturnsHealthAfterThirtySeconds(GameTestHelper h)throws Exception {
        Vec3 at=arena(h,30003,20);var b=ModEntities.SHENRON.get().create(h.getLevel());b.configurePhaseForCommand(5,null);b.setPos(at);b.setNoAi(true);h.getLevel().addFreshEntity(b);
        var p=new net.neoforged.neoforge.common.util.FakePlayer(h.getLevel(),new com.mojang.authlib.GameProfile(UUID.randomUUID(),"OrderAudit"));
        p.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);p.setNoGravity(true);p.setPos(at.add(10,0,0));
        var list=h.getLevel().getServer().getPlayerList();var byId=net.minecraft.server.players.PlayerList.class.getDeclaredField("playersByUUID");byId.setAccessible(true);
        var online=(Map<UUID,net.minecraft.server.level.ServerPlayer>)byId.get(list);online.put(p.getUUID(),p);
        var playersField=net.minecraft.server.players.PlayerList.class.getDeclaredField("players");playersField.setAccessible(true);
        var players=(List<net.minecraft.server.level.ServerPlayer>)playersField.get(list);h.getLevel().addNewPlayer(p);
        Class<?> castType=Class.forName(ShenronAbsoluteCommand.class.getName()+"$Cast"),subjectType=Class.forName(ShenronAbsoluteCommand.class.getName()+"$Subject");
        var ctor=castType.getDeclaredConstructor(ShenronBossEntity.class,long.class);ctor.setAccessible(true);long now=h.getLevel().getGameTime();Object cast=ctor.newInstance(b,now);
        var subjectCtor=subjectType.getDeclaredConstructor(net.minecraft.server.level.ServerPlayer.class,long.class);subjectCtor.setAccessible(true);
        var order=castType.getDeclaredField("command");order.setAccessible(true);
        var violates=ShenronAbsoluteCommand.class.getDeclaredMethod("violates",castType,subjectType,net.minecraft.server.level.ServerPlayer.class,ShenronBossEntity.class,long.class);violates.setAccessible(true);
        for(int id=0;id<10;id++){
            Object subject=subjectCtor.newInstance(p,now);order.setInt(cast,id);p.setYRot(-90);p.getAbilities().flying=false;p.setPos(at.add(10,0,0));p.setItemSlot(EquipmentSlot.MAINHAND,net.minecraft.world.item.ItemStack.EMPTY);
            String flag=switch(id){case 2->"shieldUsed";case 3->"moved";case 5->"consumed";case 7->"attacked";default->null;};
            if(flag!=null){var f=subjectType.getDeclaredField(flag);f.setAccessible(true);f.setBoolean(subject,true);}
            if(id==0)p.setItemSlot(EquipmentSlot.MAINHAND,new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.IRON_SWORD));
            p.lookAt(net.minecraft.commands.arguments.EntityAnchorArgument.Anchor.EYES,p.getEyePosition().add(10,0,0));
            if(id==1)p.lookAt(net.minecraft.commands.arguments.EntityAnchorArgument.Anchor.EYES,b.getEyePosition());if(id==4)p.getAbilities().flying=true;
            if(id==8)p.setPos(at.add(10,-1,0));if(id==9)p.setPos(at.add(10,1,0));
            h.assertTrue((boolean)violates.invoke(null,cast,subject,p,b,now+(id==6?10:0)),"original order detects violation: "+id);
            Object compliant=subjectCtor.newInstance(p,now);p.setItemSlot(EquipmentSlot.MAINHAND,net.minecraft.world.item.ItemStack.EMPTY);p.getAbilities().flying=false;p.setPos(at.add(10,0,0));p.lookAt(net.minecraft.commands.arguments.EntityAnchorArgument.Anchor.EYES,p.getEyePosition().add(10,0,0));
            h.assertTrue(!(boolean)violates.invoke(null,cast,compliant,p,b,now),"original order accepts compliance: "+id);
        }
        b.setTarget(p);p.setHealth(20);h.assertTrue(ShenronAbsoluteCommand.begin(b),"real five-second command starts");
        var castsField=ShenronAbsoluteCommand.class.getDeclaredField("CASTS");castsField.setAccessible(true);
        var casts=(Map<?,?>)castsField.get(null);var ownerCasts=(Map<?,?>)casts.get(h.getLevel().getServer());order.setInt(ownerCasts.get(b.getUUID()),0);
        p.setItemSlot(EquipmentSlot.MAINHAND,new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.IRON_SWORD));
        var ticks=new int[1];h.onEachTick(()->{
            // FakePlayer has no network channel. Expose it only while sampling the production lease.
            players.add(p);try{ShenronAbsoluteCommand.tick(new net.neoforged.neoforge.event.tick.ServerTickEvent.Post(()->true,h.getLevel().getServer()));}finally{players.remove(p);}
            int age=++ticks[0];if(age==105){h.assertTrue(p.getMaxHealth()==10&&p.getHealth()==10,"violation removes 50% max/current HP after 100 ticks");h.assertTrue(!ShenronAbsoluteCommand.canStart(b),"outstanding escrow blocks recast");}
            if(age==710){
                try{h.assertTrue(p.getMaxHealth()==20&&p.getHealth()==20,"the real server lease returns health after 600 ticks");h.assertTrue(!AbsoluteCommandData.get(h.getLevel().getServer()).pending(b.getUUID(),h.getLevel().getGameTime()),"expired lease is cleaned");System.out.println("AUDIT_COMMAND_PASS orders=10 cast=100 penaltyMaxHP=50% returnAfter=600 noRecast=true");h.succeed();}
                finally{ShenronAbsoluteCommand.abort(b);online.remove(p.getUUID());players.remove(p);h.getLevel().removePlayerImmediately(p,Entity.RemovalReason.DISCARDED);b.discard();}
            }
        });
    }
}
