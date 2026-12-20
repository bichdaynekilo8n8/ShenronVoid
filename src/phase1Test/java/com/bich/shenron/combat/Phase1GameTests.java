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
        h.startSequence().thenWaitUntil(() -> h.assertTrue(fighter.tickCount > 0, "Forced test chunk is ticking"))
        .thenExecute(() -> {
            slash(fighter);
            h.assertTrue(fighter.isBasicAttackMovementLocked(), "Fixture commits to the first target");
        })
        .thenExecuteAfter(4, () -> fighter.setTarget(b))
        .thenExecuteAfter(8, () -> {
            h.assertTrue(!fighter.isBasicAttackMovementLocked()&&fighter.getPhase1CommittedAim()==null,
                    "target swap interrupts committed attack without redirecting it to another player"
                            + " (boss tick=" + fighter.tickCount + ", current target=" + fighter.getTarget()
                            + ", committed aim=" + fighter.getPhase1CommittedAim() + ")");
            h.assertTrue(fighter.getTarget()==b,"new player target accepted");
            online.remove(a.getUUID());fighter.setTarget(a);
            h.assertTrue(!fighter.isValidCombatTarget(a),"disconnected player instance invalidated");
        })
        .thenExecuteAfter(23, () -> {
            h.assertTrue(fighter.getTarget()!=a,"AI releases disconnected player");
            fighter.discard();online.remove(a.getUUID());online.remove(b.getUUID());
            level.removePlayerImmediately(a,Entity.RemovalReason.DISCARDED);level.removePlayerImmediately(b,Entity.RemovalReason.DISCARDED);
            System.out.println("PHASE1_MULTIPLAYER_PASS online=2 targetSwap=true disconnect=true");
        }).thenSucceed();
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
    private static void slash(ShenronBossEntity b){
        slash(b, false);
    }

    @SuppressWarnings({"unchecked","rawtypes"})
    private static void slash(ShenronBossEntity b, boolean finisher){
        try{Class type=Class.forName(ShenronBossEntity.class.getName()+"$AttackType");
            var m=ShenronBossEntity.class.getDeclaredMethod("startAttack",type,boolean.class);m.setAccessible(true);
            m.invoke(b,Enum.valueOf(type,"VOID_SLASH"),finisher);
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
    @GameTest(template = "empty", batch = "void_strike", timeoutTicks = 50)
    public static void voidStrikeBudgetAndCover(GameTestHelper h) throws ReflectiveOperationException {
        var level = h.getLevel();
        level.getServer().setDifficulty(net.minecraft.world.Difficulty.NORMAL, true);
        BlockPos at = h.absolutePos(new BlockPos(103, 100, 3));
        platform(h, at, 23);
        var attackers = new ArrayList<ShenronBossEntity>();
        var victims = new ArrayList<Pig>();
        for (int i = 0; i < 5; i++) {
            Vec3 from = Vec3.atBottomCenterOf(at.offset((i - 2) * 8, 0, 0));
            var attacker = boss(h, from, true);
            attacker.setYRot(0);
            var victim = pig(h, from.add(0, 0, i == 2 ? 1.6 : 1.1));
            victim.getAttribute(Attributes.MAX_HEALTH).setBaseValue(200);
            victim.setHealth(100);
            if (i == 1) victim.getAttribute(Attributes.ARMOR).setBaseValue(20);
            attacker.setTarget(victim);
            h.assertTrue(attacker.isWithinMeleeAttackRange(victim), "Fixture starts within melee range: " + i);
            slash(attacker, i == 4);
            attackers.add(attacker);
            victims.add(victim);
        }
        var scoreboard = level.getScoreboard();
        var team = scoreboard.addPlayerTeam("void_strike_allies");
        // Step the native attack clock directly so the fixture is independent of chunk ticket warmup.
        var tick = ShenronBossEntity.class.getDeclaredMethod("tickBasicCombat");
        tick.setAccessible(true);
        for (int step = 0; step < 3; step++) for (var attacker : attackers) tick.invoke(attacker);
        h.assertTrue(victims.stream().allMatch(victim -> victim.getHealth() == 100), "Windup applies no damage");
        var covered = attackers.get(2);
        BlockPos wall = BlockPos.containing(covered.position().add(0, 0, 1));
        for (int y = 0; y < 3; y++) level.setBlock(wall.above(y), Blocks.GLASS_PANE.defaultBlockState(), 2);
        scoreboard.addPlayerToTeam(attackers.get(3).getScoreboardName(), team);
        scoreboard.addPlayerToTeam(victims.get(3).getScoreboardName(), team);
        for (int step = 3; step < 16; step++) for (var attacker : attackers) tick.invoke(attacker);
        h.assertTrue(Math.abs(victims.get(0).getHealth() - 82) < .001,
                "One physical 9 and one magic 9 from MaxHP 200, HP=" + victims.get(0).getHealth());
        h.assertTrue(victims.get(1).getHealth() > 82 && victims.get(1).getHealth() < 91,
                "Armor reduces the physical component while the magic component bypasses it");
        h.assertTrue(victims.get(2).getHealth() == 100, "Wall intercepts the melee contact");
        h.assertTrue(victims.get(3).getHealth() == 100, "An ally never receives either component");
        h.assertTrue(Math.abs(victims.get(4).getHealth() - 82) < .001, "A Void Slash finisher uses the same budget once");
        victims.forEach(Entity::discard);
        attackers.forEach(Entity::discard);
        scoreboard.removePlayerTeam(team);
        h.succeed();
    }

    @GameTest(template = "empty", batch = "void_bullet_budget")
    public static void voidBulletStopsAndUsesExactMagic(GameTestHelper h) throws ReflectiveOperationException {
        var level = h.getLevel();
        BlockPos at = h.absolutePos(new BlockPos(210, 100, 3));
        platform(h, at, 20);
        for (int lane : new int[]{-8, 0, 8})
            for (int x = lane - 1; x <= lane + 1; x++) for (int z = -1; z <= 8; z++) for (int y = 0; y <= 3; y++)
                level.setBlock(at.offset(x, y, z), Blocks.AIR.defaultBlockState(), 2);
        var tick = ShenronPhase1ProjectileSystem.class.getDeclaredMethod("tickWorld", ShenronBossEntity.class);
        tick.setAccessible(true);
        var scoreboard = level.getScoreboard();
        var team = scoreboard.addPlayerTeam("void_bullet_allies");
        for (int probe = 0; probe < 3; probe++) {
            var start = Vec3.atBottomCenterOf(at.offset((probe - 1) * 8, 0, 0));
            var caster = boss(h, start, true);
            caster.setYRot(0);
            caster.setYBodyRot(0);
            var muzzle = CastingSockets.shenron(caster, "void_pulse", 14, CastingSockets.Socket.PALM_R).point();
            var near = pig(h, new Vec3(muzzle.x, start.y, start.z + 4));
            var far = pig(h, new Vec3(muzzle.x, start.y, start.z + 7));
            for (var victim : List.of(near, far)) {
                victim.setPos(victim.position().add(0, muzzle.y - victim.getBoundingBox().getCenter().y, 0));
                victim.getAttribute(Attributes.MAX_HEALTH).setBaseValue(200);
                victim.getAttribute(Attributes.ARMOR).setBaseValue(20);
                victim.setHealth(100);
            }
            if (probe == 1) {
                scoreboard.addPlayerToTeam(caster.getScoreboardName(), team);
                scoreboard.addPlayerToTeam(near.getScoreboardName(), team);
            }
            if (probe == 2) {
                BlockPos wall = BlockPos.containing(muzzle.x, start.y, start.z + 3);
                for (int y = 0; y < 3; y++) level.setBlock(wall.above(y), Blocks.OBSIDIAN.defaultBlockState(), 2);
            }
            var projectiles = new ShenronPhase1ProjectileSystem();
            h.assertTrue(projectiles.launch(caster, far, false), "The native ranged attack launches");
            for (int step = 0; step < 12; step++) tick.invoke(projectiles, caster);
            h.assertTrue(Math.abs(near.getHealth() - (probe == 0 ? 92 : 100)) < .001,
                    "Nearest target takes exactly 8 magic through armor, unless allied or covered: " + near.getHealth());
            h.assertTrue(Math.abs(far.getHealth() - (probe == 1 ? 92 : 100)) < .001,
                    "Shot stops on the first eligible target or block: " + far.getHealth());
            h.assertTrue(ShenronPhase1ProjectileSystem.formationProjectileCount(caster) == 0,
                    "Terminal contact removes the shot");
            projectiles.clear(caster);
            caster.discard();
            near.discard();
            far.discard();
        }
        scoreboard.removePlayerTeam(team);
        h.succeed();
    }

    @GameTest(template = "empty", batch = "void_bullet_lead", timeoutTicks = 120)
    public static void voidPulseLeadsSteadyTargetButAllowsDodge(GameTestHelper h) {
        BlockPos at = h.absolutePos(new BlockPos(260, 100, 3));
        platform(h, at, 30);
        // This fixture tests aim lock. Clear the air above the lane independently of terrain and test placement.
        for (int x = -10; x <= 18; x++) for (int z = -2; z <= 20; z++) for (int y = 0; y <= 3; y++)
            h.getLevel().setBlock(at.offset(x, y, z), Blocks.AIR.defaultBlockState(), 2);
        var left = Vec3.atBottomCenterOf(at).add(-8, 0, 0);
        var right = left.add(16, 0, 0);
        h.startSequence().thenWaitUntil(() -> {
            for (var atLane : List.of(left, right, left.add(0, 0, 18), right.add(0, 0, 18)))
                h.assertTrue(h.getLevel().isPositionEntityTicking(BlockPos.containing(atLane)), "Aim lane is ticking");
        }).thenExecute(() -> checkVoidPulseLeadsSteadyTarget(h, left, right));
    }

    private static void checkVoidPulseLeadsSteadyTarget(GameTestHelper h, Vec3 left, Vec3 right) {
        var first = boss(h, left, true);
        var second = boss(h, right, true);
        var runner = pig(h, left.add(0, 0, 18));
        var dodger = pig(h, right.add(0, 0, 18));
        first.setTarget(runner);
        second.setTarget(dodger);
        h.assertTrue(first.forceSkillForCommand("void_pulse") && second.forceSkillForCommand("void_pulse"),
                "Void Pulse starts through the native basic-attack path");

        long startTick = h.getTick();
        h.onEachTick(() -> {
            long tick = h.getTick() - startTick;
            double step = .24;
            runner.setPos(left.add(tick * step, 0, 18));
            runner.setDeltaMovement(step, 0, 0);
            double dodgeX = tick <= 16 ? tick * step : (32 - tick) * step;
            dodger.setPos(right.add(dodgeX, 0, 18));
            dodger.setDeltaMovement(tick <= 16 ? step : -step, 0, 0);
        });
        h.runAfterDelay(10, () -> h.assertTrue(ShenronPhase1ProjectileSystem.formationProjectileCount(first) == 0,
                "No projectile leaves before the animation release"));
        h.runAfterDelay(16, () -> h.assertTrue(ShenronPhase1ProjectileSystem.formationProjectileCount(first) == 1,
                "Moving-target cast releases a single bullet"));
        h.runAfterDelay(40, () -> {
            h.assertTrue(Math.abs(runner.getHealth() - 9796) < .001,
                    "Steady lateral target takes one magic hit: " + runner.getHealth());
            h.assertTrue(dodger.getHealth() == 10000, "Changing direction after aim lock dodges the shot");
            for (Entity entity : List.of(first, second, runner, dodger)) entity.discard();
            h.succeed();
        });
    }

    @GameTest(template = "empty", batch = "void_bullet_hitbox")
    public static void voidBulletHitsFirstBoundingBox(GameTestHelper h) throws ReflectiveOperationException {
        BlockPos at = h.absolutePos(new BlockPos(320, 100, 3));
        platform(h, at, 10);
        Vec3 origin = Vec3.atBottomCenterOf(at);
        var caster = boss(h, origin, true);
        caster.setYRot(0);
        caster.setYBodyRot(0);
        var muzzle = CastingSockets.shenron(caster, "void_pulse", 14, CastingSockets.Socket.PALM_R).point();
        var pig = pig(h, new Vec3(muzzle.x, origin.y, origin.z + 4.8));
        pig.setPos(pig.position().add(0, muzzle.y - pig.getBoundingBox().getCenter().y, 0));
        var sniffer = EntityType.SNIFFER.create(h.getLevel());
        sniffer.setNoAi(true);
        sniffer.setNoGravity(true);
        sniffer.setPos(muzzle.x, origin.y, origin.z + 5.1);
        sniffer.setPos(sniffer.position().add(0, muzzle.y - sniffer.getBoundingBox().getCenter().y, 0));
        h.assertTrue(h.getLevel().addFreshEntity(sniffer) && caster.isValidCombatTarget(sniffer),
                "Both colliders are valid targets in the same world");
        float snifferHealth = sniffer.getHealth();
        var projectiles = new ShenronPhase1ProjectileSystem();
        h.assertTrue(projectiles.launch(caster, pig, false), "The native ranged attack launches");
        var tick = ShenronPhase1ProjectileSystem.class.getDeclaredMethod("tickWorld", ShenronBossEntity.class);
        tick.setAccessible(true);
        for (int step = 0; step < 8; step++) tick.invoke(projectiles, caster);
        h.assertTrue(sniffer.getHealth() < snifferHealth && pig.getHealth() == 10000,
                "The larger hitbox intercepts first even though its entity origin is farther away: sniffer "
                        + sniffer.getHealth() + "/" + snifferHealth + " width=" + sniffer.getBbWidth()
                        + ", pig " + pig.getHealth() + " width=" + pig.getBbWidth());
        projectiles.clear(caster);
        for (Entity entity : List.of(caster, pig, sniffer)) entity.discard();
        h.succeed();
    }

    @GameTest(template = "empty", batch = "void_bullet_finishers", timeoutTicks = 320)
    public static void projectileFinishersInEveryCombatPhase(GameTestHelper h) throws ReflectiveOperationException {
        var level = h.getLevel();
        BlockPos at = h.absolutePos(new BlockPos(380, 100, 3));
        platform(h, at, 33);
        h.startSequence().thenWaitUntil(() -> {
            for (int x : new int[]{-21, -7, 7, 21}) {
                for (int row = 0; row < 4; row++) {
                    int z = row * 15 - 24;
                    h.assertTrue(level.isPositionEntityTicking(at.offset(x, 0, z))
                            && level.isPositionEntityTicking(at.offset(x, 0, z + 10)), "Phase finisher lane is ticking");
                }
            }
        }).thenExecute(() -> {
            try {
                checkProjectileFinishers(h, at);
            } catch (ReflectiveOperationException exception) {
                throw new AssertionError(exception);
            }
        });
    }

    private static void checkProjectileFinishers(GameTestHelper h, BlockPos at) throws ReflectiveOperationException {
        var level = h.getLevel();
        Class<?> attackType = Class.forName(ShenronBossEntity.class.getName() + "$AttackType");
        var start = ShenronBossEntity.class.getDeclaredMethod("startAttack", attackType, boolean.class);
        start.setAccessible(true);
        List<ShenronBossEntity> casters = new ArrayList<>();
        List<Pig> targets = new ArrayList<>();
        int[] phases = {1, 2, 3, 5};
        for (int i = 0; i < phases.length; i++) {
            int phase = phases[i];
            for (int variant = 0; variant < 4; variant++) {
                Vec3 origin = Vec3.atBottomCenterOf(at).add(variant * 14 - 21, 0, i * 15 - 24);
                // Each row shoots along Z, with targets clear of the next lane.
                var target = pig(h, origin.add(0, 0, 10));
                target.getAttribute(Attributes.MAX_HEALTH).setBaseValue(200);
                target.setHealth(200);
                var caster = ModEntities.SHENRON.get().create(level);
                caster.setPos(origin);
                h.assertTrue(caster.configurePhaseForCommand(phase, target), "Fixture enters Phase " + phase);
                caster.getAttribute(Attributes.SCALE).setBaseValue(1 + i * .25);
                caster.setYRot(0);
                caster.yBodyRot = 0;
                caster.setNoAi(true);
                caster.setNoGravity(true);
                level.addFreshEntity(caster);
                if (variant == 0) {
                    h.assertTrue(com.bich.shenron.command.ForceSkillTest.start(
                            level.getServer().createCommandSourceStack().withLevel(level).withPermission(4),
                            caster, "VOID_PULSE"), "Force-test starts in Phase " + phase);
                    h.assertTrue((caster.isPhase1() ? 1 : caster.getCombatPhase()) == phase,
                            "Force-test preserves Phase " + phase);
                } else {
                    String name = variant == 1 ? "VOID_PULSE" : "ABYSS_STRIKE";
                    Object attack = Arrays.stream(attackType.getEnumConstants())
                            .filter(value -> value.toString().equals(name)).findFirst().orElseThrow();
                    start.invoke(caster, attack, variant % 2 == 1);
                }
                casters.add(caster);
                targets.add(target);
            }
        }
        h.runAfterDelay(12, () -> {
            for (var target : targets) h.assertTrue(target.getHealth() == 200, "No damage before release");
        });
        h.runAfterDelay(15, () -> {
            for (int i = 0; i < casters.size(); i++) {
                h.assertTrue(ShenronPhase1ProjectileSystem.formationProjectileCount(casters.get(i)) > 0,
                        "Projectile in flight: Phase " + phases[i / 4] + ", variant " + i % 4);
                h.assertTrue(targets.get(i).getHealth() == 200, "No direct damage at the release frame");
            }
        });
        h.runAfterDelay(58, () -> {
            for (int i = 0; i < casters.size(); i++) {
                var caster = casters.get(i);
                var target = targets.get(i);
                float hp = target.getHealth();
                if (i % 4 < 2) h.assertTrue(Math.abs(hp - 192) < .001, "Pulse hits exactly once: " + hp);
                else h.assertTrue(hp < 200, "Abyss Strike hits after release: " + hp);
                h.assertTrue(ShenronPhase1ProjectileSystem.formationProjectileCount(caster) == 0,
                        "Projectile lifetime ends");
                com.bich.shenron.command.ForceSkillTest.finish(caster.getUUID());
                caster.discard();
                target.discard();
            }
            h.succeed();
        });
    }

    @GameTest(template = "empty", batch = "void_bullet_network", timeoutTicks = 140)
    public static void voidBulletSynchronizesTwoObservers(GameTestHelper h) {
        BlockPos at = h.absolutePos(new BlockPos(420, 100, 3));
        platform(h, at, 12);
        var level = h.getLevel();
        h.startSequence().thenWaitUntil(() -> {
            for (int z : new int[]{-6, 0, 8})
                h.assertTrue(level.isPositionEntityTicking(at.offset(0, 0, z)), "Temporal projectile lane is ticking");
        }).thenExecute(() -> {
            try {
                checkVoidBulletSynchronizesTwoObservers(h, at);
            } catch (ReflectiveOperationException exception) {
                throw new AssertionError(exception);
            }
        });
    }

    private static void checkVoidBulletSynchronizesTwoObservers(GameTestHelper h, BlockPos at)
            throws ReflectiveOperationException {
        var level = h.getLevel();
        Vec3 origin = Vec3.atBottomCenterOf(at);
        var caster = boss(h, origin, true);
        var target = pig(h, origin.add(0, 0, 8));
        var clock = ModEntities.SHENRON.get().create(level);
        clock.setPos(origin.add(0, 0, -6));
        clock.configurePhaseForCommand(5, null);
        clock.setNoAi(true);
        level.addFreshEntity(clock);
        h.assertTrue(com.bich.shenron.temporal.TemporalDominion.begin(clock), "Temporal field starts");
        List<BulletReceipt> firstPackets = new ArrayList<>();
        List<BulletReceipt> secondPackets = new ArrayList<>();
        var field = net.minecraft.server.players.PlayerList.class.getDeclaredField("players");
        field.setAccessible(true);
        @SuppressWarnings("unchecked") var online = (List<net.minecraft.server.level.ServerPlayer>)
                field.get(level.getServer().getPlayerList());
        var first = bulletObserver(h, "PulseObserverA", origin.add(-6, 0, 0), firstPackets);
        var second = bulletObserver(h, "PulseObserverB", origin.add(6, 0, 0), secondPackets);
        online.add(first);
        online.add(second);
        caster.setTarget(target);
        h.assertTrue(caster.forceSkillForCommand("VOID_PULSE"), "Native projectile cast starts with two viewers");
        h.runAfterDelay(52, () -> {
            var firstShot = firstPackets.stream().filter(receipt -> receipt.packet().owner() == caster.getId()).toList();
            var secondShot = secondPackets.stream().filter(receipt -> receipt.packet().owner() == caster.getId()).toList();
            try {
                h.assertTrue(firstShot.equals(secondShot) && firstShot.size() >= 3,
                        "Both viewers receive identical flight and impact segments: " + firstShot.size()
                                + " / " + secondShot.size());
                h.assertTrue(firstShot.getFirst().packet().age() == 0
                                && firstShot.getLast().packet().stage() == VoidBulletPacket.Stage.IMPACT,
                        "Observers receive spawn before terminal contact");
                for (int i = 1; i < firstShot.size(); i++) {
                    BulletReceipt current = firstShot.get(i);
                    BulletReceipt previous = firstShot.get(i - 1);
                    h.assertTrue(current.packet().from().equals(previous.packet().to()),
                            "The authoritative segments join, including on impact");
                    if (i > 1) h.assertTrue(current.tick() - previous.tick() == 2,
                            "Temporal field advances flight segments on alternating ticks");
                }
            } finally {
                caster.discard();
                target.discard();
                clock.discard();
                online.remove(first);
                online.remove(second);
            }
            h.succeed();
        });
    }

    private record BulletReceipt(VoidBulletPacket packet, long tick) {}

    @GameTest(template = "empty", batch = "void_bullet_obstructed", timeoutTicks = 100)
    public static void obstructedVoidPulseCancelsAtRelease(GameTestHelper h) {
        BlockPos at = h.absolutePos(new BlockPos(460, 100, 3));
        platform(h, at, 12);
        h.startSequence().thenWaitUntil(() -> {
            h.assertTrue(h.getLevel().isPositionEntityTicking(at)
                    && h.getLevel().isPositionEntityTicking(at.offset(0, 0, 8)), "Obstruction lane is ticking");
        }).thenExecute(() -> checkObstructedVoidPulse(h, at));
    }

    private static void checkObstructedVoidPulse(GameTestHelper h, BlockPos at) {
        Vec3 origin = Vec3.atBottomCenterOf(at);
        var caster = boss(h, origin, true);
        var target = pig(h, origin.add(0, 0, 8));
        caster.setTarget(target);
        h.assertTrue(caster.forceSkillForCommand("VOID_PULSE"), "Clear muzzle allows windup");
        h.runAfterDelay(8, () -> {
            var muzzle = CastingSockets.shenron(caster, "void_pulse", 14, CastingSockets.Socket.PALM_R).point();
            h.getLevel().setBlock(BlockPos.containing(muzzle), Blocks.OBSIDIAN.defaultBlockState(), 3);
        });
        h.runAfterDelay(16, () -> {
            h.assertTrue(!caster.isBasicAttackMovementLocked(), "Obstructed release cancels the remaining animation lock");
            h.assertTrue(ShenronPhase1ProjectileSystem.formationProjectileCount(caster) == 0
                    && target.getHealth() == 10000, "Invalid muzzle produces no projectile or direct damage");
            caster.discard();
            target.discard();
            h.succeed();
        });
    }

    private static net.minecraft.server.level.ServerPlayer bulletObserver(GameTestHelper h, String name, Vec3 position,
                                                                         List<BulletReceipt> packets) {
        var level = h.getLevel();
        var profile = new com.mojang.authlib.GameProfile(UUID.randomUUID(), name);
        var cookie = net.minecraft.server.network.CommonListenerCookie.createInitial(profile, false);
        var player = new net.minecraft.server.level.ServerPlayer(level.getServer(), level, profile, cookie.clientInformation());
        var connection = new net.minecraft.network.Connection(net.minecraft.network.protocol.PacketFlow.SERVERBOUND);
        new io.netty.channel.embedded.EmbeddedChannel(connection);
        player.connection = new net.minecraft.server.network.ServerGamePacketListenerImpl(
                level.getServer(), connection, player, cookie) {
            @Override
            public void send(net.minecraft.network.protocol.Packet<?> packet,
                             net.minecraft.network.PacketSendListener listener) {
                if (packet instanceof net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket custom
                        && custom.payload() instanceof VoidBulletPacket bullet) packets.add(new BulletReceipt(bullet, level.getGameTime()));
            }
        };
        player.setPos(position);
        return player;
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
