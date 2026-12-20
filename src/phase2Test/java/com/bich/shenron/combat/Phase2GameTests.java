package com.bich.shenron.combat;

import com.bich.shenron.entity.ShenronBossEntity;
import com.bich.shenron.entity.ShenronGiantShadowEntity;
import com.bich.shenron.entity.ShenronGiantSwordEntity;
import com.bich.shenron.entity.ai.*;
import com.bich.shenron.registry.ModEntities;
import com.mojang.authlib.GameProfile;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.*;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.*;
import net.neoforged.neoforge.common.util.FakePlayer;
import java.util.*;

/** Optional real-server fixtures, excluded from the release JAR. */
@GameTestHolder("shenronvoid")
@PrefixGameTestTemplate(false)
public final class Phase2GameTests {
    private static void platform(GameTestHelper h, BlockPos at, int radius) {
        h.getLevel().getServer().setDifficulty(net.minecraft.world.Difficulty.NORMAL,true);
        for(int x=-radius;x<=radius;x++)for(int z=-radius;z<=radius;z++)
            h.getLevel().setBlock(at.offset(x,-1,z),Blocks.STONE.defaultBlockState(),2);
        for(int x=(at.getX()-radius)>>4;x<=(at.getX()+radius)>>4;x++)
            for(int z=(at.getZ()-radius)>>4;z<=(at.getZ()+radius)>>4;z++)h.getLevel().setChunkForced(x,z,true);
    }
    private static ShenronBossEntity boss(GameTestHelper h,Vec3 pos,boolean noAi) {
        var b=ModEntities.SHENRON.get().create(h.getLevel());b.configurePhaseForCommand(2,null);
        b.setPos(pos);b.setNoAi(noAi);b.setNoGravity(noAi);h.getLevel().addFreshEntity(b);return b;
    }
    private static Pig pig(GameTestHelper h,Vec3 pos,boolean immortal) {
        var p=EntityType.PIG.create(h.getLevel());p.setPos(pos);p.setNoAi(true);p.setNoGravity(true);
        p.getAttribute(Attributes.MAX_HEALTH).setBaseValue(10000);p.setHealth(10000);h.getLevel().addFreshEntity(p);
        if(immortal)com.bich.shenron.command.CommandImmortality.set(p,true);return p;
    }
    private static void field(Object object,String name,Object value) {
        try{var f=object.getClass().getDeclaredField(name);f.setAccessible(true);f.set(object,value);}
        catch(ReflectiveOperationException ex){throw new AssertionError(ex);}
    }
    private static Object field(Object object,String name) {
        try{var f=object.getClass().getDeclaredField(name);f.setAccessible(true);return f.get(object);}
        catch(ReflectiveOperationException ex){throw new AssertionError(ex);}
    }
    @SuppressWarnings({"rawtypes","unchecked"})
    private static ShenronPhase2CombatGoal cast(ShenronBossEntity b,LivingEntity target,String skill) {
        var goal=ShenronPhase2CombatGoal.commandGoal(b);b.setTarget(target);field(goal,"target",target);
        try{Class type=Class.forName(ShenronPhase2CombatGoal.class.getName()+"$Skill");
            var m=ShenronPhase2CombatGoal.class.getDeclaredMethod("activateSkill",type,boolean.class);m.setAccessible(true);
            m.invoke(goal,Enum.valueOf(type,skill),false);return goal;
        }catch(ReflectiveOperationException ex){throw new AssertionError(ex);}
    }
    private static void hp(ShenronBossEntity b,float hp) {
        try{var m=ShenronBossEntity.class.getDeclaredMethod("setHealthFromBossLogic",float.class);m.setAccessible(true);m.invoke(b,hp);}
        catch(ReflectiveOperationException ex){throw new AssertionError(ex);}
    }

    @GameTest(template = "empty", timeoutTicks = 290, batch = "giant_shadow_earthshatter")
    public static void giantShadowSharesGroundedSwordImpact(GameTestHelper test) {
        var level = test.getLevel();
        BlockPos base = test.absolutePos(new BlockPos(1515, 100, 3));
        Vec3 anchor = Vec3.atBottomCenterOf(base);
        Vec3 forward = new Vec3(0, 0, 1);
        Vec3 tip = ShenronSwordCastSupport.worldPoint(anchor, forward, ShenronShadowRules.GIANT_SCALE,
                ShenronSwordPose.sample(ShenronSwordRules.IMPACT, 0).contactTip());
        BlockPos floor = BlockPos.containing(tip.x, anchor.y, tip.z);
        platform(test, base, 30);
        platform(test, floor, 26);
        var caster = ModEntities.SHENRON.get().create(level);
        caster.configurePhaseForCommand(5, null);
        caster.setPos(anchor);
        caster.setNoAi(true);
        caster.setNoGravity(true);
        level.addFreshEntity(caster);
        var enemy = pig(test, anchor.add(0, 0, 20), true);
        var ally = pig(test, anchor.add(.5, 0, 22), false);
        var team = level.getScoreboard().addPlayerTeam("shadow_probe");
        level.getScoreboard().addPlayerToTeam(caster.getScoreboardName(), team);
        level.getScoreboard().addPlayerToTeam(ally.getScoreboardName(), team);
        caster.setTarget(enemy);
        BlockPos chestPos = floor.offset(4, -1, 4);
        level.setBlockAndUpdate(chestPos, Blocks.CHEST.defaultBlockState());
        var chest = (net.minecraft.world.level.block.entity.ChestBlockEntity) level.getBlockEntity(chestPos);
        chest.setItem(0, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.DIAMOND, 3));
        test.assertTrue(ShenronPhase5GiantShadow.summon(level, caster, enemy), "The original Giant Shadow cast spawns");
        var shadow = level.getEntitiesOfClass(ShenronGiantShadowEntity.class, caster.getBoundingBox().inflate(8),
                entity -> entity.isOwnedBy(caster)).getFirst();
        long started = level.getGameTime();
        var state = new Object() {
            EarthshatterSource.GroundImpact impact;
            EarthshatterSurface.Tile outer;
            double damage, peak;
            boolean afterLease;
        };
        test.onEachTick(() -> {
            var impact = shadow.groundImpact();
            if (impact != null && state.impact == null) {
                state.impact = impact;
                test.assertTrue(impact.tick() == level.getGameTime(), "Ground receipt and damage share a server tick");
                test.assertTrue(impact.point().distanceToSqr(new Vec3(tip.x, anchor.y, tip.z)) < .002,
                        "Ground receipt agrees with the enlarged native blade tip");
                state.damage = enemy.getPersistentData().getDouble("ShenronImmortalTotalDamage");
                double budget = (1000 + enemy.getMaxHealth() + caster.getMaxHealth())
                        * ShenronShadowRules.MULTIPLIER * 3;
                test.assertTrue(Math.abs(state.damage - budget) < budget * .001,
                        "One native three-component budget is applied at the existing scale");
                var surface = shadow.earthshatterSurface(impact, caster);
                state.outer = surface.tile(floor.getX() + 20, floor.getZ());
                test.assertTrue(state.outer != null && surface.tile(chestPos.getX(), chestPos.getZ()) == null,
                        "Expanded radius reaches twenty blocks and excludes block entities");
            }
            if (state.impact != null && !shadow.isRemoved()) {
                test.assertTrue(state.impact.equals(impact), "Only one confirmed ground impact per shadow");
                double age = shadow.earthshatterAge(impact, 0);
                state.peak = Math.max(state.peak, state.outer.lift(age));
                if (shadow.elapsed(0) >= ShenronShadowRules.END_TICK && age < EarthshatterWave.DURATION)
                    state.afterLease |= !ShenronPhase5GiantShadow.ownsActive(caster, shadow);
            }
            if (level.getGameTime() - started >= 260) {
                test.assertTrue(state.impact != null && state.peak > .45 && state.afterLease && shadow.isRemoved(),
                        "The wider surface rises, settles and disappears after the original cast lease");
                test.assertTrue(state.outer.lift(EarthshatterWave.DURATION) == 0
                                && level.getBlockState(state.outer.pos()) == state.outer.state()
                                && level.getBlockEntity(chestPos) == chest && chest.getItem(0).getCount() == 3,
                        "Original floor and container data are preserved");
                test.assertTrue(enemy.getPersistentData().getDouble("ShenronImmortalTotalDamage") == state.damage
                                && ally.getHealth() == 10000,
                        "The terrain wave neither repeats damage nor harms allies");
                level.getScoreboard().removePlayerTeam(team);
                caster.discard();
                enemy.discard();
                ally.discard();
                test.succeed();
            }
        });
    }

    @GameTest(template = "empty", timeoutTicks = 300)
    public static void giantSwordEarthshatter(GameTestHelper test) throws ReflectiveOperationException {
        BlockPos at = test.absolutePos(new BlockPos(1203, 100, 3));
        BlockPos noContactAt = at.offset(96, 0, 0);
        platform(test, at, 20);
        platform(test, noContactAt, 20);
        var level = test.getLevel();
        var index = net.minecraft.server.players.PlayerList.class.getDeclaredField("playersByUUID");
        index.setAccessible(true);
        @SuppressWarnings("unchecked")
        var online = (Map<UUID, ServerPlayer>) index.get(level.getServer().getPlayerList());
        var grounded = boss(test, Vec3.atBottomCenterOf(at), true);
        var unsupported = boss(test, Vec3.atBottomCenterOf(noContactAt), true);
        var victim = pig(test, grounded.position().add(0, 0, 8), false);
        var other = pig(test, unsupported.position().add(0, 0, 8), false);
        var groundedCast = cast(grounded, victim, "GIANT_SWORD");
        var unsupportedCast = cast(unsupported, other, "GIANT_SWORD");
        var chestPos = at.offset(4, -1, 8);
        level.setBlockAndUpdate(chestPos, Blocks.CHEST.defaultBlockState());
        var chest = (net.minecraft.world.level.block.entity.ChestBlockEntity) level.getBlockEntity(chestPos);
        chest.setItem(0, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.DIAMOND, 3));
        var state = new Object() {
            int age;
            BlockPos removedFloor;
            EarthshatterSource.GroundImpact impact;
            boolean releasedWithoutFloor;
            float healthAfterHit;
            List<FakePlayer> players = List.of();
            double peak;
            int liftedSamples;
            boolean farRiderRaised;
        };
        test.onEachTick(() -> {
            state.age++;
            groundedCast.tick();
            unsupportedCast.tick();
            var sword = ShenronGiantSwordEntity.findFor(grounded);
            var withoutFloor = ShenronGiantSwordEntity.findFor(unsupported);
            if (withoutFloor != null && withoutFloor.isLocked() && state.removedFloor == null) {
                var forward = Vec3.directionFromRotation(0, withoutFloor.getFacingYaw());
                var contact = ShenronSwordCastSupport.contact(level, unsupported.position(), forward,
                        ShenronSwordRules.NATIVE_SCALE * unsupported.getScale());
                test.assertTrue(contact.grounded(), "Second sword had a floor at direction lock");
                state.removedFloor = BlockPos.containing(contact.point().add(0, -.05, 0));
                level.setBlockAndUpdate(state.removedFloor, Blocks.AIR.defaultBlockState());
            }
            if (withoutFloor != null && withoutFloor.isImpacted()) {
                test.assertTrue(withoutFloor.groundImpact() == null, "A floor removed after lock cannot start Earthshatter");
                state.releasedWithoutFloor = true;
            }
            if (sword != null && !sword.isImpacted()) test.assertTrue(sword.groundImpact() == null, "No Earthshatter before impact");
            if (sword != null && sword.groundImpact() != null) {
                var impact = sword.groundImpact();
                if (state.impact == null) {
                    state.impact = impact;
                    state.healthAfterHit = victim.getHealth();
                    var expected = ShenronSwordCastSupport.contact(level, grounded.position(),
                            Vec3.directionFromRotation(0, sword.getFacingYaw()), ShenronSwordRules.NATIVE_SCALE * grounded.getScale());
                    test.assertTrue(impact.point().distanceToSqr(expected.point()) < .0001, "Earthshatter center is the blade tip contact");
                    test.assertTrue(impact.tick() == level.getGameTime() && state.healthAfterHit < 10000, "Impact sync and damage occur on the same tick");
                    Vec3 floor = Vec3.atBottomCenterOf(BlockPos.containing(impact.point().add(0, .001, 0)));
                    var players = new ArrayList<FakePlayer>();
                    Vec3[] stands = {floor.add(-2, 0, 0), floor.add(-10, 0, 0), floor.add(2, 3, 0),
                            floor.add(16, 0, 0), floor.add(2, 0, 0)};
                    level.setBlockAndUpdate(BlockPos.containing(stands[4].add(0, 2, 0)), Blocks.STONE.defaultBlockState());
                    for (int i = 0; i < stands.length; i++) {
                        var player = new FakePlayer(level, new GameProfile(UUID.randomUUID(), "Earthshatter" + i));
                        player.setGameMode(GameType.SURVIVAL);
                        player.setPos(stands[i]);
                        player.setOnGround(i != 2);
                        player.setNoGravity(true);
                        online.put(player.getUUID(), player);
                        level.addNewPlayer(player);
                        players.add(player);
                    }
                    state.players = players;
                } else test.assertTrue(state.impact.equals(impact), "A cast publishes one ground impact");
                double age = sword.earthshatterAge(impact, 0);
                double base = BlockPos.containing(impact.point().add(0, .001, 0)).getY();
                var rider = state.players.getFirst();
                var farRider = state.players.get(1);
                state.peak = Math.max(state.peak, rider.getY() - base);
                if (farRider.getY() > base + .05) {
                    test.assertTrue(age >= 10, "Outer players only rise after the wave reaches them");
                    state.farRiderRaised = true;
                }
                if (age > 7 && age < 40) {
                    var tile = sword.earthshatterSurface(impact, grounded).tile(rider.getBlockX(), rider.getBlockZ());
                    double sampled = tile.top(age - 1, rider.getX(), rider.getZ());
                    double current = tile.top(age, rider.getX(), rider.getZ());
                    double error = Math.min(Math.abs(rider.getY() - sampled), Math.abs(rider.getY() - current));
                    test.assertTrue(error < .02, "Standing player stays on the shared surface at wave age " + age + ", error "
                            + error + ", feet " + rider.getY() + ", previous top " + sampled + ", current top " + current
                            + ", in level " + level.players().contains(rider) + ", target " + grounded.isValidCombatTarget(rider)
                            + ", owner " + (sword.earthshatterOwner(impact) != null) + ", flying " + rider.getAbilities().flying
                            + ", motion " + rider.getKnownMovement() + ", clock " + (level.getGameTime() - impact.tick())
                            + ", solid above " + !level.noCollision(rider, rider.getBoundingBox().move(0, .06, 0)));
                    state.liftedSamples++;
                }
                test.assertTrue(state.players.get(2).getY() == base + 3, "Airborne player is not pulled to the floor");
                test.assertTrue(state.players.get(3).getY() == base, "Player outside the wave stays at floor height");
                test.assertTrue(state.players.get(4).getBoundingBox().maxY <= base + 2.00001, "The lift respects a solid ceiling");
            }
            if (state.age >= 260) {
                test.assertTrue(state.impact != null && state.releasedWithoutFloor, "Grounded and unsupported releases both finished");
                test.assertTrue(sword == null && withoutFloor == null && victim.getHealth() == state.healthAfterHit,
                        "Both swords clean up and uplift adds no damage");
                test.assertTrue(level.getBlockState(BlockPos.containing(state.impact.point().add(0, -.05, 0))).is(Blocks.STONE)
                        && level.getBlockEntity(chestPos) == chest && chest.getItem(0).getCount() == 3,
                        "Impact preserves both terrain and container contents");
                double base = BlockPos.containing(state.impact.point().add(0, .001, 0)).getY();
                test.assertTrue(state.liftedSamples > 20 && state.peak > 1 && state.farRiderRaised
                                && Math.abs(state.players.getFirst().getY() - base) < .01
                                && Math.abs(state.players.get(1).getY() - base) < .01,
                        "Players ride the full wave and return to the unchanged floor");
                for (var player : state.players) {
                    online.remove(player.getUUID());
                    level.removePlayerImmediately(player, Entity.RemovalReason.DISCARDED);
                }
                for (var entity : List.of(grounded, unsupported, victim, other)) entity.discard();
                test.succeed();
            }
        });
    }

    @GameTest(template="empty",timeoutTicks=100)
    public static void multiplayerAndLifecycle(GameTestHelper h)throws Exception {
        BlockPos at=h.absolutePos(new BlockPos(603,100,3));platform(h,at,15);
        var level=h.getLevel();
        var map=net.minecraft.server.players.PlayerList.class.getDeclaredField("playersByUUID");map.setAccessible(true);
        @SuppressWarnings("unchecked") var online=(Map<UUID,net.minecraft.server.level.ServerPlayer>)map.get(level.getServer().getPlayerList());
        var a=new net.neoforged.neoforge.common.util.FakePlayer(level,new com.mojang.authlib.GameProfile(UUID.randomUUID(),"Phase2A"));
        var b=new net.neoforged.neoforge.common.util.FakePlayer(level,new com.mojang.authlib.GameProfile(UUID.randomUUID(),"Phase2B"));
        for(var p:List.of(a,b)){
            p.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);p.setNoGravity(true);
            p.setPos(Vec3.atBottomCenterOf(at).add(p==a?5:-5,0,0));online.put(p.getUUID(),p);level.addNewPlayer(p);
            com.bich.shenron.command.CommandImmortality.set(p,true);
        }
        var boss=boss(h,Vec3.atBottomCenterOf(at),true);var goal=cast(boss,a,"INHERITED_SLASH");
        h.assertTrue(goal.canContinueToUse(),"initial online target valid");
        boss.rememberLastAttacker(b.damageSources().playerAttack(b));
        boss.setTarget(b);
        h.assertTrue(boss.getTarget()==b&&!goal.canContinueToUse(),"authorized attacker switch cancels original cast");goal.stop();
        h.assertTrue(boss.getPhase2CommittedAim()==null&&!boss.isSpecialSkillCasting(),"cancel releases aim and cast channel");
        boss.recordIncomingAttack(b.damageSources().playerAttack(b),1);
        h.assertTrue(!boss.hasCounterattackRequest(),"single hit cannot trigger counter");
        boss.recordIncomingAttack(b.damageSources().playerAttack(b),1);
        h.assertTrue(!boss.hasCounterattackRequest(),"two hits cannot trigger counter");
        boss.recordIncomingAttack(b.damageSources().playerAttack(b),1);
        h.assertTrue(boss.consumeCounterattackRequest(),"third pressure hit requests counter");
        for(int i=0;i<3;i++)boss.recordIncomingAttack(b.damageSources().playerAttack(b),1);
        h.assertTrue(!boss.hasCounterattackRequest(),"request cooldown prevents repeated counters");
        online.remove(a.getUUID());boss.setTarget(a);
        h.assertTrue(!boss.isValidCombatTarget(a),"disconnected online identity is rejected");boss.setTarget(b);
        boss.getPhase2Brain().started("AREA_CURSE",boss.tickCount);
        var tag=boss.saveWithoutId(new net.minecraft.nbt.CompoundTag());var loaded=ModEntities.SHENRON.get().create(level);loaded.load(tag);
        h.assertTrue(!loaded.getPhase2Brain().controlOpen(loaded.tickCount)&&loaded.getPhase2Brain().next()==null,"reload retains control grace without stale combo");loaded.discard();
        boss.setShield(0);field(boss,"hpDamageLockTicks",0);field(boss,"specialHpProtectionTicks",0);
        hp(boss,1);boss.invulnerableTime=0;boss.getRandom().setSeed(0);
        boss.hurt(b.damageSources().playerAttack(b),100);
        h.assertTrue(!boss.usesPhase2Tactics(),"lethal hit transitions out of Phase 2");
        h.runAfterDelay(5,()->{
            h.assertTrue(boss.getPhase2Brain().next()==null&&!boss.getPhase2Brain().ready(boss.tickCount),"phase transition clears tactical intent");
            boss.discard();for(var p:List.of(a,b)){online.remove(p.getUUID());level.removePlayerImmediately(p,Entity.RemovalReason.DISCARDED);}
            System.out.println("PHASE2_MULTIPLAYER_PASS targetSwap=true disconnect=true counterThreshold=3 reloadGrace=true phaseChange=true");h.succeed();
        });
    }

    @GameTest(template="empty",timeoutTicks=100)
    public static void voidCelestialJudgment(GameTestHelper h) {
        BlockPos ground = h.absolutePos(new BlockPos(700, 110, 12));
        platform(h, ground, 16);
        Vec3 landing = Vec3.atBottomCenterOf(ground);
        var boss = boss(h, landing.add(0, 0, -8), true);
        var dodger = pig(h, landing, false);
        var goal = cast(boss, dodger, "SKY_LASERS");
        var judgment = (VoidCelestialJudgment) field(goal, "judgment");
        var plan = judgment.columns();
        h.assertTrue(plan.size() == 4 && (int) field(goal, "remainingTicks") == VoidCelestialJudgment.END,
                "Phase 2 uses the 72-tick Judgment with four columns");
        h.assertTrue(Math.abs(plan.getLast().radius() / plan.getFirst().radius() - 1.3) < 1e-5,
                "the final column has a 30% wider damage envelope");

        Vec3 center = plan.getFirst().end();
        Vec3 second = plan.get(1).end();
        var firstVictim = pig(h, center, false);
        var sheltered = pig(h, second, false);
        var ally = pig(h, center.add(.95, 0, 0), false);
        var scoreboard = h.getLevel().getScoreboard();
        var team = scoreboard.addPlayerTeam("judgment_allies");
        scoreboard.addPlayerToTeam(boss.getScoreboardName(), team);
        scoreboard.addPlayerToTeam(ally.getScoreboardName(), team);
        Vec3 last = plan.getLast().end();
        var finalVictim = pig(h, last.add(1.38, 0, 0), false);
        BlockPos axis = BlockPos.containing(second.x, landing.y + 6, second.z);
        BlockPos roof = axis.offset(second.x - axis.getX() < .5 ? -1 : 1, 0, 0);
        var state = new Object() { float healthBeforeThird; };
        h.onEachTick(() -> {
            int age = judgment.age();
            if (age == 23) dodger.setPos(landing.add(0, 0, 12));
            if (age == 25) h.getLevel().setBlockAndUpdate(roof, Blocks.STONE.defaultBlockState());
            if (age == plan.get(2).fireAge()) state.healthBeforeThird = firstVictim.getHealth();
            goal.tick();
            h.assertTrue(judgment.columns().getFirst().source().equals(plan.getFirst().source()), "lock cannot track a dodge");
            if (age == VoidCelestialJudgment.FIRE - 1) {
                h.assertTrue(judgment.fired() == 0 && firstVictim.getHealth() == 10000, "telegraph deals no damage");
            }
            if (age == VoidCelestialJudgment.FIRE) {
                double expected = (10 + .08 * firstVictim.getMaxHealth()) * boss.getAttackGrowthMultiplier() * boss.getAttackOutputScale();
                h.assertTrue(judgment.fired() == 1 && Math.abs(10000 - firstVictim.getHealth() - expected) < .05,
                        "the first beam preserves the original magic damage formula");
                Vec3 third = plan.get(2).end();
                firstVictim.setPos(third);
            }
            if (age == plan.get(1).fireAge()) {
                h.assertTrue(judgment.fired() == 2 && judgment.columns().get(1).end().y == roof.getY() + 1,
                        "a roof at the edge stops the width of the beam before damage");
            }
            if (age == plan.get(2).fireAge()) {
                h.assertTrue(judgment.fired() == 3 && firstVictim.getHealth() == state.healthBeforeThird,
                        "a second beam cannot damage a previously hit victim");
            }
            if (age == VoidCelestialJudgment.END) {
                h.assertTrue(!goal.commandTestRunning() && judgment.fired() == 4, "all four shots complete at tick 72");
                h.assertTrue(dodger.getHealth() == 10000 && sheltered.getHealth() == 10000 && ally.getHealth() == 10000,
                        "dodger, shelter and ally remain safe");
                h.assertTrue(finalVictim.getHealth() < 10000, "the wider beam reaches the edge: "
                        + finalVictim.position().subtract(plan.getLast().end()) + ", hitbox=" + finalVictim.getBbWidth()
                        + ", end=" + judgment.columns().getLast().end());
                h.assertTrue(h.getLevel().getBlockState(roof).is(Blocks.STONE), "impact preserves terrain");
                goal.stop();
                for (var entity : List.of(boss, dodger, firstVictim, sheltered, ally, finalVictim)) entity.discard();
                scoreboard.removePlayerTeam(team);
                h.succeed();
            }
        });
    }

    @GameTest(template="empty",timeoutTicks=350)
    public static void executorSafety(GameTestHelper h) {
        BlockPos at=h.absolutePos(new BlockPos(3,100,3));platform(h,at,35);
        var miss=boss(h,Vec3.atBottomCenterOf(at).add(-20,0,0),true);
        var missed=pig(h,miss.position().add(8,0,0),false);var grasp=cast(miss,missed,"VOID_GRASP");
        var heal=boss(h,Vec3.atBottomCenterOf(at).add(0,0,-20),true);hp(heal,heal.getMaxHealth()*.4F);
        var pressure=pig(h,heal.position().add(10,0,0),true);float before=heal.getHealth();
        var healing=cast(heal,pressure,"INHERITED_HEAL");
        var swordBoss=boss(h,Vec3.atBottomCenterOf(at).add(0,0,15),true);
        var dodger=pig(h,swordBoss.position().add(0,0,8),false);var swordCast=cast(swordBoss,dodger,"GIANT_SWORD");
        var meteorBoss=boss(h,Vec3.atBottomCenterOf(at).add(20,0,-15),true);
        var runner=pig(h,meteorBoss.position().add(0,0,8),true);runner.setDeltaMovement(100,0,0);
        var meteor=cast(meteorBoss,runner,"DARK_METEOR");
        Vec3[] locked=((Vec3[])field(meteor,"meteorPositions")).clone();
        h.assertTrue(locked[0].distanceTo(runner.position())<1.6,"prediction lead stays bounded at extreme velocity");
        var clonesBoss=boss(h,Vec3.atBottomCenterOf(at).add(-20,0,20),true);
        var cloneTarget=pig(h,clonesBoss.position().add(8,0,0),true);var clones=cast(clonesBoss,cloneTarget,"SHADOW_CLONES");
        var state=new Object(){int tick;float lockedYaw;boolean lockedSword;ShenronBossEntity lifetimeProbe;};
        BlockPos probeAt=at.offset(128,0,0);platform(h,probeAt,15);
        var hitBoss=boss(h,Vec3.atBottomCenterOf(probeAt).add(0,0,-10),true);
        var hitTarget=pig(h,hitBoss.position().add(2.5,0,0),false);var hitGrasp=cast(hitBoss,hitTarget,"VOID_GRASP");
        h.onEachTick(()->{
            int t=++state.tick;
            if(t<=35){
                if(hitGrasp.commandTestRunning()){
                    hitGrasp.tick();
                    if((int)field(hitGrasp,"remainingTicks")==0){
                        hitGrasp.stop();h.assertTrue(hitBoss.getPhase2Brain().plannedNova(),"actual Grasp hit permits a delayed Nova plan");
                        h.assertTrue(!hitBoss.isSpecialSkillCasting(),"successful Grasp still releases cast channel for recovery");
                    }
                }
            }
            if(t==5)pressure.setPos(heal.position().add(1,0,0));
            if(t<=35){miss.setDeltaMovement(Vec3.ZERO);grasp.tick();healing.tick();clones.tick();}
            if (t <= 52) {
                runner.setDeltaMovement(Vec3.ZERO);
                meteor.tick();
                Vec3[] active = (Vec3[]) field(meteor, "meteorPositions");
                int remaining = (int) field(meteor, "remainingTicks");
                for (int slot = 0; slot < active.length; slot++) {
                    boolean resolved = remaining < com.bich.shenron.combat.RealityRules.darkMeteorImpactRemaining(slot);
                    h.assertTrue(resolved ? active[slot] == null : locked[slot].equals(active[slot]),
                            "Each meteor stays locked until impact and clears its warning afterward");
                }
            }
            swordCast.tick();
            var sword=ShenronGiantSwordEntity.findFor(swordBoss);
            if(sword!=null&&sword.isLocked()&&!state.lockedSword){
                state.lockedSword=true;state.lockedYaw=sword.getFacingYaw();
                Vec3 forward=Vec3.directionFromRotation(0,state.lockedYaw);
                dodger.setPos(swordBoss.position().add(forward.scale(-8)));dodger.setDeltaMovement(Vec3.ZERO);
            }
            if(state.lockedSword&&sword!=null)h.assertTrue(sword.getFacingYaw()==state.lockedYaw,"sword cannot turn after commit");
            if(t==36){
                h.assertTrue(hitTarget.getHealth()<10000,"Grasp hit probe took authored damage");
                hitGrasp.stop();hitBoss.discard();hitTarget.discard();
                grasp.stop();healing.stop();clones.stop();
                h.assertTrue(missed.getHealth()==10000,"Grasp miss causes no remote damage");
                h.assertTrue(!miss.getPhase2Brain().plannedNova(),"Grasp miss does not queue Nova");
                h.assertTrue(heal.getHealth()==before,"approaching the caster prevents heal impact");
                var copies=h.getLevel().getEntitiesOfClass(ShenronBossEntity.class,clonesBoss.getBoundingBox().inflate(30),ShenronBossEntity::isShadowClone);
                h.assertTrue(copies.size()==2,"clones cap is two");
                h.assertTrue(copies.get(0).getPhase2ShadowRole()!=copies.get(1).getPhase2ShadowRole(),"opposite flank roles");
                clonesBoss.setNoAi(false);int claims=0;
                for(var copy:copies)if(copy.claimPhase2ShadowAttack())claims++;
                h.assertTrue(claims<=1,"shared clone attack slot excludes simultaneous starts");
                state.lifetimeProbe=copies.getFirst();state.lifetimeProbe.setNoAi(true);clonesBoss.setNoAi(true);
                copies.get(1).discard();
            }
            if(t==55)meteor.stop();
            if(t==260){
                h.assertTrue(state.lifetimeProbe!=null&&!state.lifetimeProbe.isRemoved(),"90-second clone remains alive at tick 260");
                state.lifetimeProbe.dissipateShadowClone();
                h.assertTrue(clonesBoss.getActivePhase2CloneCount(h.getLevel())==0,"explicit cancellation releases the persistent clone slot");
                clonesBoss.discard();cloneTarget.discard();
                h.assertTrue(state.lockedSword,"sword reached authored direction lock");
                h.assertTrue(dodger.getHealth()==10000,"dodging behind committed sword avoids impact");
                swordCast.stop();
                for(var entity:List.of(miss,missed,heal,pressure,swordBoss,dodger,meteorBoss,runner))entity.discard();
                System.out.println("PHASE2_EXECUTOR_PASS graspMiss=true healInterrupted=true swordDodge=true meteorLocked=true clonesCapped=true");h.succeed();
            }
        });
    }

    @GameTest(template="empty",timeoutTicks=1150)
    public static void autonomousTactics(GameTestHelper h) {
        BlockPos at=h.absolutePos(new BlockPos(303,100,3));platform(h,at,32);
        Vec3 center=Vec3.atBottomCenterOf(at);var b=boss(h,center,false);
        var target=EntityType.HUSK.create(h.getLevel());target.setPos(center.add(10,0,0));target.setNoAi(true);
        target.setPersistenceRequired();h.getLevel().addFreshEntity(target);com.bich.shenron.command.CommandImmortality.set(target,true);b.setTarget(target);
        var other=pig(h,center.add(-10,0,0),true);
        var state=new Object(){int tick,moves,castTicks,hops;boolean interrupted;Vec3 last=b.position();
            Set<String> skills=new HashSet<>();Set<ShenronTacticalRules.Strategy> strategies=EnumSet.noneOf(ShenronTacticalRules.Strategy.class);
            Set<ShenronPhase1TacticalRules.State> states=EnumSet.noneOf(ShenronPhase1TacticalRules.State.class);};
        h.onEachTick(()->{
            int t=++state.tick;
            if(t<900){
                h.assertTrue(b.isAlive()&&b.usesPhase2Tactics()&&!b.isNoAi(),"normal Phase 2 keeps server AI");
                state.strategies.add(b.getPhase2Brain().strategy());state.states.add(b.getPhase2Brain().state());
                String skill=ShenronPhase2CombatGoal.getActiveSkillName(b);
                if(!skill.equals("IDLE")){state.skills.add(skill);state.castTicks++;}
                if (!state.interrupted && t >= 100 && (skill.equals("SKY_LASERS") || t >= 600 && !skill.equals("IDLE"))
                        && ShenronPhase2CombatGoal.commandGoal(b).commandTestRunning()) {
                    ShenronPhase2CombatGoal.abortForBoss(b);
                    h.assertTrue(ShenronPhase2CombatGoal.getActiveSkillName(b).equals("IDLE"), "interruption releases the cast channel");
                    state.states.add(b.getPhase2Brain().state());
                    state.strategies.add(b.getPhase2Brain().strategy());
                    state.interrupted = true;
                }
                double moved=b.position().distanceToSqr(state.last);if(moved>.001)state.moves++;
                if(moved>16){state.hops++;h.assertTrue(h.getLevel().noCollision(b,b.getBoundingBox())
                        &&!h.getLevel().containsAnyLiquid(b.getBoundingBox()),"teleport destination clear and dry");}
                state.last=b.position();
                if(t<100){target.setPos(center.add(10,0,0));target.setDeltaMovement(Vec3.ZERO);}
                else if(t<180){target.setPos(b.position().add(1,0,0));target.setDeltaMovement(Vec3.ZERO);}
                else if(t<280){target.setPos(center.add(20,0,Math.sin(t*.08)*8));target.setDeltaMovement(.15,0,.16);}
                else if(t<380){target.setPos(center.add(12,0,Math.sin(t*.15)*8));target.setDeltaMovement(0,0,t<330?.2:-.2);}
                else if(t<460){target.setPos(center.add(12,7,0));target.setNoGravity(true);target.setDeltaMovement(Vec3.ZERO);}
                else if(t==460){target.setNoGravity(false);target.setPos(center.add(9,0,0));
                    target.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND,new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.SHIELD));target.startUsingItem(net.minecraft.world.InteractionHand.MAIN_HAND);}
                else if(t==540){target.stopUsingItem();target.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND,new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.GOLDEN_APPLE));target.startUsingItem(net.minecraft.world.InteractionHand.MAIN_HAND);}
                else if(t==590){target.stopUsingItem();target.setPos(center.add(15,0,0));
                    for(int y=0;y<6;y++)for(int z=-5;z<=5;z++)h.getLevel().setBlock(at.offset(7,y,z),Blocks.OBSIDIAN.defaultBlockState(),2);}
                else if(t==680){hp(b,b.getMaxHealth()*.35F);target.setPos(b.position().add(1,0,0));}
                else if(t==730)target.setPos(b.position().add(11,0,0));
                else if(t==790){b.rememberLastAttacker(other.damageSources().mobAttack(other));}
                if(t==830){var saved=b.saveWithoutId(new net.minecraft.nbt.CompoundTag());var loaded=ModEntities.SHENRON.get().create(h.getLevel());loaded.load(saved);
                    h.assertTrue(loaded.getPhase2Brain().state()==ShenronPhase1TacticalRules.State.IDLE&&loaded.getPhase2Brain().next()==null,"load discards active tactical plan");loaded.discard();}
            }else if(t==900){
                h.assertTrue(state.moves>60&&state.castTicks>100,"sustained navigation and casting "+state.moves+"/"+state.castTicks);
                h.assertTrue(state.skills.size()>=3,"context selects varied existing skills: "+state.skills);
                // The current Phase 2 director repositions as a strategy during RECOVERY.
                h.assertTrue(state.interrupted && state.states.contains(ShenronPhase1TacticalRules.State.RECOVERY)
                                && state.strategies.contains(ShenronTacticalRules.Strategy.REPOSITION),
                        "counterplay windows reached: "+state.states+" strategies="+state.strategies);
                h.assertTrue(state.strategies.size()>=3,"strategy adapts to scenarios: "+state.strategies);
                h.assertTrue(state.hops<35,"bounded teleport frequency");
                b.discard();target.discard();other.discard();
                System.out.println("PHASE2_AI_PASS moves="+state.moves+" castTicks="+state.castTicks+" hops="+state.hops+" skills="+state.skills+" strategies="+state.strategies+" states="+state.states);h.succeed();
            }
        });
    }
}
