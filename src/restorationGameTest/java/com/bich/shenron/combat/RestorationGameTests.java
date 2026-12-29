package com.bich.shenron.combat;

import com.bich.shenron.entity.ShenronBossEntity;
import com.bich.shenron.entity.ShenronRestorationSwordEntity;
import com.bich.shenron.registry.ModEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.gametest.*;
import java.util.*;

@GameTestHolder("shenronvoid")
@PrefixGameTestTemplate(false)
public final class RestorationGameTests {
    private static ShenronBossEntity create(GameTestHelper h, int phase, int offset, boolean floor) {
        var level = h.getLevel();
        level.getServer().setDifficulty(net.minecraft.world.Difficulty.NORMAL,true);
        BlockPos at = h.absolutePos(new BlockPos(offset,100,3));
        for (int x=(at.getX()-22)>>4;x<=(at.getX()+22)>>4;x++)
            for (int z=(at.getZ()-22)>>4;z<=(at.getZ()+22)>>4;z++) level.setChunkForced(x,z,true);
        if (floor) for(int x=-21;x<=21;x++) for(int z=-21;z<=21;z++)
            level.setBlock(at.offset(x,-1,z),Blocks.STONE.defaultBlockState(),2);
        var b = ModEntities.SHENRON.get().create(level);
        b.setPos(Vec3.atBottomCenterOf(at));
        h.assertTrue(b.configurePhaseForCommand(phase,null),"phase setup");
        b.setNoAi(true); b.setNoGravity(true);
        h.assertTrue(level.addFreshEntity(b),"boss spawn");
        return b;
    }
    private static List<ShenronRestorationSwordEntity> swords(ShenronBossEntity boss) {
        return boss.level().getEntitiesOfClass(ShenronRestorationSwordEntity.class,boss.getBoundingBox().inflate(25),
                s -> s.ownerBoss()==boss && !s.isRemoved());
    }
    private static void near(GameTestHelper h, double a, double b, String why) {
        h.assertTrue(Math.abs(a-b)<.005,why+" actual="+a+" expected="+b);
    }
    private static void hp(ShenronBossEntity b,float v) {
        try {
            var m=ShenronBossEntity.class.getDeclaredMethod("setHealthFromBossLogic",float.class);
            m.setAccessible(true);m.invoke(b,v);
        } catch(ReflectiveOperationException e) {throw new AssertionError(e);}
    }

    @GameTest(template="empty",timeoutTicks=200)
    public static void fourSwordsBreak(GameTestHelper h) {
        var b=create(h,1,83,true);
        var p=FakePlayerFactory.getMinecraft(h.getLevel());
        var other=FakePlayerFactory.get(h.getLevel(),new com.mojang.authlib.GameProfile(UUID.randomUUID(),"ShenronTest"));
        hp(b,500);
        h.runAfterDelay(30,()->{
            h.assertTrue(b.restoration().begin(false),"start on flat ground");
            h.assertFalse(b.restoration().begin(true),"duplicate refused");
            var list=swords(b);h.assertTrue(list.size()==4,"four actors "+list.size());
            Set<Integer> quadrants=new HashSet<>();
            float before=b.getShield();
            b.hurt(p.damageSources().playerAttack(p),999999);
            near(h,b.getHealth(),500,"ritual HP");near(h,b.getShield(),before,"ritual Ether");
            Vec3 origin=b.position();
            b.teleportTo(origin.x+3,origin.y,origin.z);near(h,b.position().distanceTo(origin),0,"pinned");
            var arrow=EntityType.ARROW.create(h.getLevel());arrow.setOwner(other);
            for(int i=0;i<4;i++){
                var s=list.get(i);var v=s.position().subtract(origin);
                near(h,v.horizontalDistance(),18,"exact radius");
                h.assertTrue(quadrants.add((v.x>0?1:0)+(v.z>0?2:0)),"distinct quadrant");
                near(h,s.getMaxHealth(),400*Math.pow(1.08,i),"max HP");
                h.assertFalse(s.hurt(b.damageSources().mobAttack(b),900),"no boss damage");
                h.assertTrue(s.hurt(p.damageSources().playerAttack(p),99999),"melee");
                near(h,s.getHealth(),400-s.getMaxHealth()/2,"cap");
                h.assertTrue(s.hurt(i%2==0?other.damageSources().arrow(arrow,other)
                        :other.damageSources().indirectMagic(arrow,other),99999),"projectile or magic");
                h.assertFalse(s.hurt(p.damageSources().playerAttack(p),99999),"no second destruction");
            }
            h.assertTrue(swords(b).isEmpty() && !b.isRestoring() && b.restorationStunned(),"all broken");
            near(h,b.restorationStunRemaining(),100,"start stun");
            near(h,b.restoration().cooldown(),3600,"cooldown starts on failure");
            near(h,b.getHealth(),500,"no healing");
            b.hurt(p.damageSources().playerAttack(p),999999);
            near(h,b.getShield(),before*.87,"13% cap");
            near(h,b.getHealth(),500-before*.13*.08,"no double modifier");
            h.runAfterDelay(99,()->h.assertTrue(b.restorationStunned(),"stun still active"));
            h.runAfterDelay(101,()->{
                h.assertFalse(b.isRestorationLocked(),"stun released");
                near(h,b.restoration().cooldown(),3499,"cooldown after stun");
                b.discard();h.succeed();
            });
        });
    }

    @GameTest(template="empty",timeoutTicks=560)
    public static void restoreAfterReload(GameTestHelper h) {
        var b=create(h,1,183,true);
        hp(b,500);
        var p=FakePlayerFactory.getMinecraft(h.getLevel());
        h.runAfterDelay(30,()->{
            h.assertTrue(b.restoration().begin(false),"start");
            var list=swords(b);
            h.assertTrue(list.size()==4,"initial count "+list.size());
            list.getFirst().hurt(p.damageSources().playerAttack(p),100);
            var id=list.getFirst().getUUID();
            var dropped=list.getLast();
            UUID droppedId=dropped.getUUID();
            dropped.remove(Entity.RemovalReason.UNLOADED_TO_CHUNK);
            h.assertTrue(b.restorationCount()==4,"sword unload is not destruction");
            h.runAfterDelay(12,()->{
                h.assertTrue(swords(b).size()==4&&swords(b).stream().anyMatch(s->s.getUUID().equals(droppedId)),
                        "rematerialize once with same UUID");
                CompoundTag tag=b.saveWithoutId(new CompoundTag());
                b.remove(Entity.RemovalReason.UNLOADED_TO_CHUNK);
                var loaded=ModEntities.SHENRON.get().create(h.getLevel());
                loaded.load(tag);loaded.setNoAi(true);loaded.setNoGravity(true);
                h.assertTrue(h.getLevel().addFreshEntity(loaded),"boss reload");
                h.runAfterDelay(10,()->{
                    h.assertTrue(swords(loaded).size()==4,"no duplicate bodies");
                    var saved=swords(loaded).stream().filter(s->s.getUUID().equals(id)).findFirst().orElseThrow();
                    near(h,saved.getHealth(),300,"saved HP");
                });
                h.runAfterDelay(467,()->{
                    h.assertTrue(loaded.isRestoring(),"channel active at 479");
                    near(h,loaded.getHealth(),500,"no early heal");
                });
                h.runAfterDelay(469,()->{
                    h.assertFalse(loaded.isRestorationLocked(),"unlocked after tick 480");
                    near(h,loaded.getHealth(),575,"heal 15% missing");
                    near(h,loaded.restoration().cooldown(),3599,"cooldown started at 480");
                    h.assertTrue(swords(loaded).isEmpty(),"removed on success");
                    var next=ModEntities.SHENRON.get().create(h.getLevel());
                    next.load(loaded.saveWithoutId(new CompoundTag()));
                    near(h,next.restoration().cooldown(),3599,"cooldown roundtrip");
                    loaded.discard();h.succeed();
                });
            });
        });
    }

    @GameTest(template="empty",timeoutTicks=100)
    public static void phaseFiveAndBlockers(GameTestHelper h) {
        var b=create(h,5,283,true); var empty=create(h,1,383,false);
        var p=FakePlayerFactory.getMinecraft(h.getLevel());
        h.runAfterDelay(30,()->{
            h.assertFalse(empty.restoration().begin(true),"void terrain rejected");
            h.assertFalse(empty.isRestorationLocked(),"failed placement cannot freeze AI");
            h.assertTrue(b.restoration().begin(true),"Phase 5 cast");
            var list=swords(b);h.assertTrue(list.size()==4,"four Phase 5 swords "+list.size());
            for (var s:list) for(int i=0;i<2;i++) s.hurt(p.damageSources().playerAttack(p),100000);
            h.assertFalse(b.isRestorationLocked() || b.restorationStunned(),"Phase 5 no stun");
            near(h,b.restoration().cooldown(),3600,"Phase 5 cooldown");
            b.discard();empty.discard();h.succeed();
        });
    }

    @GameTest(template="empty",timeoutTicks=100)
    public static void etherBreakAndLock(GameTestHelper h) {
        var b=create(h,1,483,true);
        var p=FakePlayerFactory.getMinecraft(h.getLevel());
        hp(b,500); b.setShield(20);
        b.hurt(p.damageSources().playerAttack(p),12);
        near(h,b.getShield(),8,"uncapped loss"); near(h,b.getHealth(),499.04,"exact eight percent");
        b.hurt(p.damageSources().playerAttack(p),1000);
        near(h,b.getShield(),8,"shield gate");near(h,b.getHealth(),499.04,"no phantom penetration");
        h.runAfterDelay(15,()->{
            b.hurt(p.damageSources().playerAttack(p),1000);
            near(h,b.getShield(),0,"break"); near(h,b.getHealth(),498.4,"break loss only");
            h.assertTrue(b.isHpDamageLocked(),"original break lock retained");
            b.discard();h.succeed();
        });
    }

    @GameTest(template="empty",timeoutTicks=185)
    public static void exposedStunAndOwnerRemoval(GameTestHelper h) {
        var b=create(h,2,603,true);
        var second=create(h,3,703,true);
        var p=FakePlayerFactory.getMinecraft(h.getLevel());
        b.setShield(0);
        h.runAfterDelay(40,()->{
            h.assertTrue(b.restoration().begin(true) && second.restoration().begin(true),"independent Phase 2 and 3 channels");
            var list=swords(b);
            h.assertTrue(list.size()==4 && swords(second).size()==4,"both bosses own four");
            var orphanCheck=swords(second);
            second.discard();
            h.assertTrue(orphanCheck.stream().allMatch(Entity::isRemoved),"instant cleanup when caster removed");
            for (var s:list) {
                for(int i=0;i<2;i++)s.hurt(p.damageSources().playerAttack(p),100000);
            }
            h.assertTrue(b.restorationStunned(),"Phase 2 stunned");
            float before=b.getHealth();
            b.hurt(p.damageSources().playerAttack(p),999999);
            near(h,b.getHealth(),before-130,"exposed HP cap at full health");
            h.runAfterDelay(101,()->{
                h.assertFalse(b.restorationStunned(),"no residual stun");
                float old=b.getHealth();
                b.hurt(p.damageSources().playerAttack(p),999999);
                near(h,old-b.getHealth(),ShenronDamageRules.applyPassiveOneToHealth(100,old,b.getMaxHealth()),
                        "post-stun normal HP cap and passive");
                b.discard();h.succeed();
            });
        });
    }

    @GameTest(template = "empty", timeoutTicks = 140)
    public static void rejectedFourthSwordRollsBack(GameTestHelper h) {
        var boss = create(h, 2, 803, true);
        hp(boss, 500);
        h.runAfterDelay(30, () -> {
            var attempts = new java.util.concurrent.atomic.AtomicInteger();
            java.util.function.Consumer<net.neoforged.neoforge.event.entity.EntityJoinLevelEvent> rejectFourth = event -> {
                if (event.getEntity() instanceof ShenronRestorationSwordEntity sword && sword.ownerBoss() == boss
                        && attempts.incrementAndGet() == 4) event.setCanceled(true);
            };
            var bus = net.neoforged.neoforge.common.NeoForge.EVENT_BUS;
            bus.addListener(net.neoforged.neoforge.event.entity.EntityJoinLevelEvent.class, rejectFourth);
            try {
                h.assertFalse(boss.restoration().begin(false), "rejected fourth sword");
                h.assertTrue(attempts.get() == 4, "first three swords reached spawn");
            } finally {
                bus.unregister(rejectFourth);
            }
            h.assertTrue(swords(boss).isEmpty(), "rolled back the three spawned swords");
            h.assertFalse(boss.isRestorationLocked() || boss.restoration().available(), "unlocked with a retry delay");
            near(h, boss.getHealth(), 500, "no heal on rollback");
            near(h, boss.restoration().cooldown(), 0, "no full cooldown");
            h.runAfterDelay(41, () -> {
                h.assertTrue(boss.restoration().begin(false), "can retry after 40 ticks");
                var player = FakePlayerFactory.getMinecraft(h.getLevel());
                h.assertTrue(boss.enterPhaseThreeInsteadOfDying(player.damageSources().playerAttack(player)),
                        "enter the real Phase 3 transition");
                h.assertTrue(swords(boss).isEmpty() && !boss.isRestorationLocked(), "phase change aborts immediately");
                h.assertFalse(boss.restorationStunned(), "phase change did not break the swords");
                boss.discard();
                h.succeed();
            });
        });
    }

    @GameTest(template = "empty", timeoutTicks = 120)
    public static void commandUsesRealPhaseAndCooldown(GameTestHelper h) {
        var boss = create(h, 3, 903, true);
        var level = h.getLevel();
        var source = level.getServer().createCommandSourceStack().withLevel(level).withPosition(boss.position());
        var dispatcher = level.getServer().getCommands().getDispatcher();
        var player = FakePlayerFactory.getMinecraft(level);
        h.runAfterDelay(30, () -> {
            try {
                String uuid = boss.getStringUUID();
                h.assertTrue(dispatcher.execute("sv skill shenron 2 " + uuid, source) > 0, "numbered command");
                h.assertTrue(boss.isPhase3(), "keeps real phase");
                for (var sword : swords(boss)) {
                    sword.hurt(player.damageSources().playerAttack(player), 100_000);
                    sword.hurt(player.damageSources().playerAttack(player), 100_000);
                }
                h.assertTrue(boss.restorationStunned(), "command cast uses real Phase 3 stun");
                h.assertTrue(dispatcher.execute("sv skill cooldown reset " + uuid, source) > 0, "reset dispatcher");
                near(h, boss.restoration().cooldown(), 3600, "reset cannot skip active stun");
            } catch (com.mojang.brigadier.exceptions.CommandSyntaxException e) {
                throw new AssertionError(e);
            }
            boss.discard();
            h.succeed();
        });
    }

    @GameTest(template = "empty", timeoutTicks = 80)
    public static void etherLethalAwakensAndImmortalityPreventsLoss(GameTestHelper h) {
        var immortal = create(h, 1, 1003, true);
        var mortal = create(h, 1, 1103, true);
        var player = FakePlayerFactory.getMinecraft(h.getLevel());
        h.runAfterDelay(30, () -> {
            hp(immortal, 1);
            immortal.setShield(20);
            com.bich.shenron.command.CommandImmortality.set(immortal, true);
            immortal.hurt(player.damageSources().playerAttack(player), 100);
            near(h, immortal.getShield(), 0, "shield loss with command immortality");
            near(h, immortal.getHealth(), 1, "command immortality");
            h.assertFalse(immortal.isAwakening(), "immortality prevents lethal transition");
            immortal.discard();

            hp(mortal, 1);
            mortal.setShield(20);
            mortal.hurt(player.damageSources().playerAttack(player), 100);
            h.assertTrue(mortal.isAwakening(), "lethal Ether takes the authored awakening route; hp="
                    + mortal.getHealth() + " shield=" + mortal.getShield());
            h.assertTrue(mortal.isAlive() && !mortal.isRemoved(), "no early death or loot");
            mortal.discard();
            h.succeed();
        });
    }
}
