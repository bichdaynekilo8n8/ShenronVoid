package com.bich.shenron.combat;

import com.bich.shenron.entity.ShenronBossEntity;
import com.bich.shenron.entity.ai.ShenronPhase1TacticalRules;
import com.bich.shenron.registry.ModEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.entity.monster.Husk;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import java.util.*;

/** Opt-in real server/mixin tests. Does not enter the release source set. */
@GameTestHolder("shenronvoid")
@PrefixGameTestTemplate(false)
public final class Phase1GameTests {
    @GameTest(template="empty",timeoutTicks=100)
    public static void multiplayerTargetSwap(GameTestHelper h)throws Exception{
        var level=h.getLevel();level.getServer().setDifficulty(net.minecraft.world.Difficulty.NORMAL,true);
        BlockPos at=h.absolutePos(new BlockPos(503,100,3));platform(h,at,6);
        var field=net.minecraft.server.players.PlayerList.class.getDeclaredField("playersByUUID");field.setAccessible(true);
        @SuppressWarnings("unchecked") var online=(Map<UUID,net.minecraft.server.level.ServerPlayer>)field.get(level.getServer().getPlayerList());
        var a=new net.neoforged.neoforge.common.util.FakePlayer(level,new com.mojang.authlib.GameProfile(UUID.randomUUID(),"Phase1A"));
        var b=new net.neoforged.neoforge.common.util.FakePlayer(level,new com.mojang.authlib.GameProfile(UUID.randomUUID(),"Phase1B"));
        for(var player:List.of(a,b)){
            player.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);player.setNoGravity(true);
            player.setPos(Vec3.atBottomCenterOf(at).add(0,0,player==a?1.1:-1.1));
            online.put(player.getUUID(),player);level.addNewPlayer(player);
        }
        var fighter=boss(h,Vec3.atBottomCenterOf(at),true);fighter.setYRot(0);fighter.setTarget(a);
        h.assertTrue(fighter.isValidCombatTarget(a)&&fighter.isValidCombatTarget(b),"two online player identities are valid");
        slash(fighter);
        h.runAfterDelay(4,()->fighter.setTarget(b));
        h.runAfterDelay(12,()->{
            h.assertTrue(!fighter.isBasicAttackMovementLocked()&&fighter.getPhase1CommittedAim()==null,
                    "target swap interrupts committed attack without redirecting it to another player");
            h.assertTrue(fighter.getTarget()==b,"new player target accepted");
            online.remove(a.getUUID());fighter.setTarget(a);
            h.assertTrue(!fighter.isValidCombatTarget(a),"disconnected player instance invalidated");
        });
        h.runAfterDelay(35,()->{
            h.assertTrue(fighter.getTarget()!=a,"AI releases disconnected player");
            fighter.discard();online.remove(a.getUUID());online.remove(b.getUUID());
            level.removePlayerImmediately(a,Entity.RemovalReason.DISCARDED);level.removePlayerImmediately(b,Entity.RemovalReason.DISCARDED);
            System.out.println("PHASE1_MULTIPLAYER_PASS online=2 targetSwap=true disconnect=true");h.succeed();
        });
    }
    private static void hp(ShenronBossEntity b,float hp){
        try{var m=ShenronBossEntity.class.getDeclaredMethod("setHealthFromBossLogic",float.class);m.setAccessible(true);m.invoke(b,hp);}
        catch(ReflectiveOperationException ex){throw new AssertionError(ex);}
    }
    private static void unlockHealth(ShenronBossEntity b){
        b.setShield(0);
        try{for(String name:new String[]{"hpDamageLockTicks","specialHpProtectionTicks"}){
            var f=ShenronBossEntity.class.getDeclaredField(name);f.setAccessible(true);f.setInt(b,0);
        }}catch(ReflectiveOperationException ex){throw new AssertionError(ex);}
        b.invulnerableTime=0;b.getRandom().setSeed(0);
    }
    private static String attack(ShenronBossEntity b){
        try{var f=ShenronBossEntity.class.getDeclaredField("currentAttack");f.setAccessible(true);return f.get(b).toString();}
        catch(ReflectiveOperationException ex){throw new AssertionError(ex);}
    }
    private static Object context(ShenronBossEntity b){
        try{var f=ShenronBossEntity.class.getDeclaredField("phase1Context");f.setAccessible(true);return f.get(b);}
        catch(ReflectiveOperationException ex){throw new AssertionError(ex);}
    }
    @SuppressWarnings({"unchecked","rawtypes"})
    private static void slash(ShenronBossEntity b){
        try{Class type=Class.forName(ShenronBossEntity.class.getName()+"$AttackType");
            var m=ShenronBossEntity.class.getDeclaredMethod("startAttack",type,boolean.class);m.setAccessible(true);
            m.invoke(b,Enum.valueOf(type,"VOID_SLASH"),false);
        }catch(ReflectiveOperationException ex){throw new AssertionError(ex);}
    }
    private static ShenronBossEntity boss(GameTestHelper h,Vec3 pos,boolean noAi){
        var b=ModEntities.SHENRON.get().create(h.getLevel());b.configurePhaseForCommand(1,null);
        b.setPos(pos);b.setNoAi(noAi);b.setNoGravity(noAi);h.getLevel().addFreshEntity(b);return b;
    }
    private static Pig pig(GameTestHelper h,Vec3 pos){
        var p=EntityType.PIG.create(h.getLevel());p.setPos(pos);p.setNoAi(true);p.setNoGravity(true);
        p.getAttribute(Attributes.MAX_HEALTH).setBaseValue(10000);p.setHealth(10000);h.getLevel().addFreshEntity(p);return p;
    }
    private static void platform(GameTestHelper h,BlockPos at,int radius){
        for(int x=-radius;x<=radius;x++)for(int z=-radius;z<=radius;z++){
            BlockPos p=at.offset(x,-1,z);h.getLevel().setBlock(p,Blocks.STONE.defaultBlockState(),2);
        }
        for(int x=(at.getX()-radius)>>4;x<=(at.getX()+radius)>>4;x++)
            for(int z=(at.getZ()-radius)>>4;z<=(at.getZ()+radius)>>4;z++)h.getLevel().setChunkForced(x,z,true);
    }
    @GameTest(template="empty",timeoutTicks=1000)
    public static void phase1AimAndCombat(GameTestHelper h){
        var level=h.getLevel();level.getServer().setDifficulty(net.minecraft.world.Difficulty.NORMAL,true);
        BlockPos at=h.absolutePos(new BlockPos(3,100,3));platform(h,at,30);
        List<ShenronBossEntity> probes=new ArrayList<>();List<Pig> victims=new ArrayList<>();
        for(int i=0;i<11;i++){
            Vec3 pos=Vec3.atBottomCenterOf(at).add((i%5)*8-16,0,(i/5)*12-6);
            var b=boss(h,pos,true);float yaw=(i%8)*45F;b.setYRot(yaw);b.setYHeadRot(yaw);b.yBodyRot=yaw;
            Vec3 forward=Vec3.directionFromRotation(0,yaw);
            var victim=pig(h,pos.add(forward.scale(1.1)));b.setTarget(victim);
            h.assertTrue(b.isWithinMeleeAttackRange(victim),"fixture uses actual vanilla melee reach");
            slash(b);probes.add(b);victims.add(victim);
        }
        h.runAfterDelay(4,()->{
            for(int i=8;i<11;i++){
                var b=probes.get(i);Vec3 forward=Vec3.directionFromRotation(0,b.getYRot());
                victims.get(i).setPos(b.position().add(i==10?forward.yRot((float)Math.toRadians(80)).scale(1.1):forward.scale(i==8?-1.1:8)));
            }
        });
        h.runAfterDelay(2,()->{
            for(var victim:victims)h.assertTrue(victim.getHealth()==10000,"no damage before authored impact");
        });
        h.runAfterDelay(14,()->{
            for(int i=0;i<11;i++){
                h.assertTrue(i<8?victims.get(i).getHealth()<10000:victims.get(i).getHealth()==10000,
                        "slash direction/dodge #"+i+" HP="+victims.get(i).getHealth());
                probes.get(i).discard();victims.get(i).discard();
            }
        });

        BlockPos arena=at.offset(128,0,0);platform(h,arena,28);
        var fighter=boss(h,Vec3.atBottomCenterOf(arena),false);
        var target=EntityType.HUSK.create(level);target.setPos(fighter.position().add(12,0,0));
        target.getAttribute(Attributes.MAX_HEALTH).setBaseValue(1000000);target.setHealth(target.getMaxHealth());
        target.setNoAi(true);target.setNoGravity(false);target.setOnGround(true);target.setPersistenceRequired();level.addFreshEntity(target);fighter.setTarget(target);
        com.bich.shenron.command.CommandImmortality.set(target,true);
        var other=pig(h,Vec3.atBottomCenterOf(arena).add(-10,0,0));
        com.bich.shenron.command.CommandImmortality.set(other,true);
        var state=new Object(){int tick,moves,casts,teleports,heals,slashTicks;float health=fighter.getHealth();Vec3 last=fighter.position();
            String closeSamples="";
            Set<ShenronPhase1TacticalRules.State> states=EnumSet.noneOf(ShenronPhase1TacticalRules.State.class);};
        h.onEachTick(()->{
            int t=++state.tick;
            if(t<780){
                h.assertTrue(fighter.isPhase1()&&!fighter.isNoAi(),"Phase 1 AI remains active");
                h.assertTrue(target.isAlive()&&other.isAlive(),"scenario targets remain alive through percentage-damage skills");
                state.states.add(fighter.getPhase1Brain().state());
                if(t>=100&&t<180&&t%10==0)state.closeSamples+=" t="+t+" state="+fighter.getPhase1Brain().state()+" context="+context(fighter);
                if(fighter.position().distanceToSqr(state.last)>.001)state.moves++;
                if(fighter.position().distanceToSqr(state.last)>16){
                    state.teleports++;
                    h.assertTrue(level.noCollision(fighter,fighter.getBoundingBox())
                            &&!level.containsAnyLiquid(fighter.getBoundingBox()),"teleport landing remains clear and dry");
                }
                if(t>590&&fighter.getHealth()>state.health){
                    state.heals++;
                    h.assertTrue(fighter.getTarget()!=null&&fighter.distanceTo(fighter.getTarget())>=ShenronPhase1TacticalRules.SAFE_HEAL_RANGE,
                            "heal impact requires safe distance");
                }
                state.health=fighter.getHealth();
                state.last=fighter.position();if(fighter.isComboAttackActive()){
                    state.casts++;if(attack(fighter).equals("VOID_SLASH"))state.slashTicks++;
                }
                if(t<100){} // stationary opponent
                else if(t<180)target.setPos(fighter.position().add(1.0,0,0)); // close pressure inside Husk melee reach
                else if(t<260){target.setPos(Vec3.atBottomCenterOf(arena).add(16,0,Math.sin(t*.03)*8));target.setDeltaMovement(.15,0,0);}
                else if(t<340){target.setPos(Vec3.atBottomCenterOf(arena).add(8,0,Math.sin(t*.16)*7));target.setDeltaMovement(0,0,.18);}
                else if(t<420){target.setPos(Vec3.atBottomCenterOf(arena).add(8,0,Math.sin(t*.16)*7));target.setDeltaMovement(0,0,-.18);}
                else if(t==420){
                    target.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND,new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.SHIELD));
                    target.startUsingItem(net.minecraft.world.InteractionHand.MAIN_HAND);
                }else if(t==480){
                    target.stopUsingItem();target.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND,new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.GOLDEN_APPLE));
                    target.startUsingItem(net.minecraft.world.InteractionHand.MAIN_HAND);
                }else if(t==530){
                    target.stopUsingItem();target.setPos(Vec3.atBottomCenterOf(arena).add(12,0,0));
                    for(int z=-5;z<=5;z++)for(int y=0;y<4;y++)level.setBlock(arena.offset(6,y,z),Blocks.OBSIDIAN.defaultBlockState(),2);
                }else if(t==590){
                    for(int z=-5;z<=5;z++)for(int y=0;y<4;y++)level.setBlock(arena.offset(6,y,z),Blocks.AIR.defaultBlockState(),2);
                    hp(fighter,400);target.setPos(fighter.position().add(1.3,0,0));
                }else if(t==630){target.setPos(fighter.position().add(11,0,0));}
                else if(t==690){fighter.setTarget(other);}
                if(t>=695&&t<720)h.assertTrue(fighter.getPhase1Brain().combo()==ShenronPhase1TacticalRules.Combo.NONE
                        ||fighter.getTarget()==other,"target change never transfers old combo");
                if(t==730){
                    var tag=fighter.saveWithoutId(new net.minecraft.nbt.CompoundTag());
                    var restored=ModEntities.SHENRON.get().create(level);restored.load(tag);
                    h.assertTrue(restored.getPhase1Brain().state()==ShenronPhase1TacticalRules.State.IDLE,"load does not resume stale combo");
                    restored.discard();
                }
            }else if(t==780){
                h.assertTrue(state.moves>70&&state.casts>70,"sustained movement and casting: "+state.moves+"/"+state.casts);
                h.assertTrue(state.slashTicks>=15,"autonomous AI actually uses its melee slash: "+state.slashTicks+state.closeSamples);
                h.assertTrue(state.states.contains(ShenronPhase1TacticalRules.State.RECOVERY)
                        &&state.states.contains(ShenronPhase1TacticalRules.State.REPOSITION),"counterplay states reached");
                h.assertTrue(state.teleports<35,"teleports bounded across all scenarios");
                unlockHealth(fighter);hp(fighter,1);fighter.hurt(target.damageSources().mobAttack(target),100);
                h.assertTrue(fighter.isAwakening(),"natural lethal hit transitions out of Phase 1");
            }else if(t==786){
                h.assertTrue(fighter.getPhase1Brain().state()==ShenronPhase1TacticalRules.State.IDLE,"Phase 2 clears Phase-1 FSM");
                try{
                    var source=level.getServer().createCommandSourceStack().withLevel(level).withPermission(2);
                    int result=level.getServer().getCommands().getDispatcher().execute("sv skill 1 "+fighter.getUUID(),source);
                    h.assertTrue(result==1,"numbered skill command bypasses autonomous tactics/cooldowns");
                }catch(com.mojang.brigadier.exceptions.CommandSyntaxException ex){throw new AssertionError(ex);}
                com.bich.shenron.command.ForceSkillTest.finish(fighter.getUUID());
                fighter.discard();target.discard();other.discard();
                System.out.println("PHASE1_PASS moves="+state.moves+" castTicks="+state.casts+" slashTicks="+state.slashTicks+" heals="+state.heals+" teleportHops="+state.teleports+" states="+state.states);
                h.succeed();
            }
        });
    }
}
