package com.bich.shenron.command;

import com.bich.shenron.combat.*;
import com.bich.shenron.entity.*;
import com.bich.shenron.registry.ModEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.*;
import net.minecraft.world.entity.*;
import net.neoforged.neoforge.gametest.*;

@GameTestHolder("shenronvoid")
@PrefixGameTestTemplate(false)
public final class CommandGameTests {
    @GameTest(template = "empty", timeoutTicks = 680)
    public static void celestialFullLifecycle(GameTestHelper helper) throws Exception {
        var level = helper.getLevel();
        var at = helper.absolutePos(new BlockPos(3, 3, 3));
        var boss = ModEntities.SHENRON.get().create(level);
        boss.moveTo(at.getX(), at.getY(), at.getZ(), 0, 0);
        boss.setNoGravity(true);
        level.addFreshEntity(boss);
        var source = level.getServer().createCommandSourceStack().withLevel(level)
                .withPosition(boss.position()).withPermission(2);
        helper.assertTrue(level.getServer().getCommands().getDispatcher().execute(
                "sv skill 33 " + boss.getUUID(), source) == 1, "33 full lifecycle start");
        var target = boss.getTarget();
        helper.runAfterDelay(445, () -> {
            helper.assertTrue(boss.getPersistentData().getBoolean("ShenronCelestialImpacted"), "real impact executed");
            helper.assertTrue(CelestialAnnihilation.scene(boss) != null, "cinematic continues after impact");
        });
        helper.runAfterDelay(630, () -> {
            helper.assertTrue(!ForceSkillTest.active(boss) && boss.isPhase1(), "natural completion restores phase");
            helper.assertTrue(!boss.isNoAi(), "AI restored");
            helper.assertTrue(CelestialAnnihilation.scene(boss) == null, "scene cleaned");
            if (target.getClass().isAnonymousClass()) helper.assertTrue(target.isRemoved(), "dummy cleaned");
            boss.discard();
            helper.succeed();
        });
    }

    @GameTest(template = "empty", timeoutTicks = 80)
    public static void numberedRegistryAndLindver(GameTestHelper helper) throws Exception {
        var level = helper.getLevel();
        var at = helper.absolutePos(new BlockPos(3, 3, 3));
        var source = level.getServer().createCommandSourceStack().withLevel(level)
                .withPosition(net.minecraft.world.phys.Vec3.atCenterOf(at)).withPermission(2);
        var dispatcher = level.getServer().getCommands().getDispatcher();
        for (String command : new String[]{"sv help", "sv relic", "sv relic @p", "sv summon warden",
                "sv summon wither @p", "sv summon ender_dragon", "sv summon shenron", "sv summon lindver",
                "sv ritual start", "sv ritual cancel",
                "sv boss info", "sv boss reset", "sv boss despawn", "sv phase 1", "sv phase 5 @e[limit=1]",
                "sv skill 33", "sv skill shenron void_slash", "sv skill list", "sv skill cooldown reset",
                "sv skill lindver 14", "sv ai target @p", "sv ai weights", "sv ai analyze 5", "sv rage set 100",
                "sv ultimate lindver", "sv debug hitbox on", "sv debug hitbox off", "sv test skills all",
                "sv immortal on", "sv immortal off @e[limit=1]", "sv immortal lindver on", "sv immortal player off",
                "sv immortal status", "sv immortal status @e[limit=1]"}) {
            var parsed = dispatcher.parse(command, source);
            helper.assertTrue(parsed.getExceptions().isEmpty() && !parsed.getReader().canRead(), "syntax: " + command);
        }
        var root = dispatcher.getRoot().getChild("sv");
        helper.assertTrue(root.getChild("lindver") == null && root.getChild("ritual").getChild("reset") == null,
                "duplicate summon and ritual commands are absent");
        var boss = ModEntities.SHENRON.get().create(level);
        boss.moveTo(at.getX(), at.getY(), at.getZ(), 0, 0);
        level.addFreshEntity(boss);
        for (int id = 1; id <= 36; id++) {
            int result = dispatcher.execute("sv skill " + id + " " + boss.getUUID(), source);
            helper.assertTrue(result == (id == 4 ? 0 : 1), "Shenron numbered skill " + id);
            if (id != 4) {
                String name = ShenronPhase5Rules.commandForId(id);
                if (!name.equals("temporal_dominion")) helper.assertTrue(
                        com.bich.shenron.entity.ai.ShenronPhase2CombatGoal.getActiveSkillName(boss)
                                .equals(name.toUpperCase(java.util.Locale.ROOT)), "unique mapping " + id);
            }
            ForceSkillTest.finish(boss.getUUID());
            helper.assertTrue(boss.isPhase1(), "phase restored after " + id);
        }
        helper.assertTrue(dispatcher.execute("sv skill 33 " + boss.getUUID(), source) == 1, "first 33");
        var first = CelestialAnnihilation.scene(boss);
        helper.assertTrue(dispatcher.execute("sv skill 33 " + boss.getUUID(), source) == 1, "replace active 33");
        helper.assertTrue(CelestialAnnihilation.scene(boss) != first, "scene actually replaced");
        ForceSkillTest.finish(boss.getUUID());
        boss.discard();
        var lindver = ModEntities.LINDVER.get().create(level);
        lindver.moveTo(at.getX(), at.getY(), at.getZ(), 0, 0);
        LindverCombatController.configureStandalone(lindver);
        level.addFreshEntity(lindver);
        helper.assertTrue(dispatcher.execute("sv immortal lindver on " + lindver.getUUID(), source) == 1, "Lindver immortal command");
        float lindverHp = lindver.getHealth();
        lindver.hurt(lindver.damageSources().genericKill(), 50000);
        helper.assertTrue(lindver.isAlive() && lindver.getHealth() == lindverHp, "Lindver lethal HP preserved");
        dispatcher.execute("sv immortal lindver off " + lindver.getUUID(), source);
        lindver.invulnerableTime = 0;
        lindver.hurt(lindver.damageSources().genericKill(), 5);
        helper.assertTrue(lindver.getHealth() < lindverHp, "Lindver OFF restores HP loss");
        for (int id = 1; id <= 14; id++) {
            helper.assertTrue(dispatcher.execute("sv skill lindver " + id + " " + lindver.getUUID(), source) == 1,
                    "Lindver numbered skill " + id);
        }
        lindver.discard();
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 80)
    public static void playerDamagePipeline(GameTestHelper helper) throws Exception {
        var player = new net.neoforged.neoforge.common.util.FakePlayer(helper.getLevel(),
                new com.mojang.authlib.GameProfile(java.util.UUID.randomUUID(), "CommandTest")) {
            @Override public boolean isInvulnerableTo(net.minecraft.world.damagesource.DamageSource source) {
                return false;
            }
        };
        player.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);
        player.setHealth(20);
        var playerSource = player.createCommandSourceStack().withPermission(2);
        helper.assertTrue(helper.getLevel().getServer().getCommands().getDispatcher().execute(
                "sv immortal player on", playerSource) == 1, "player immortal command");
        for (var source : new net.minecraft.world.damagesource.DamageSource[]{player.damageSources().genericKill(),
                player.damageSources().magic(), player.damageSources().fellOutOfWorld()}) {
            player.invulnerableTime = 0;
            player.hurt(source, 50000);
            helper.assertTrue(player.getHealth() == 20 && player.isAlive(), "player immortal: " + source);
        }
        var caster = ModEntities.LINDVER.get().create(helper.getLevel());
        LindverCombatController.configureStandalone(caster);
        helper.getLevel().addFreshEntity(caster);
        // Native targeting accepts only the current online ServerPlayer instance.
        var onlineField = net.minecraft.server.players.PlayerList.class.getDeclaredField("playersByUUID");
        onlineField.setAccessible(true);
        @SuppressWarnings("unchecked") var online = (java.util.Map<java.util.UUID, net.minecraft.server.level.ServerPlayer>)
                onlineField.get(helper.getLevel().getServer().getPlayerList());
        online.put(player.getUUID(), player);
        try {
            helper.assertTrue(LindverCombatController.dealUltimateVoidDamage(caster, player,
                    caster.damageSources().source(com.bich.shenron.registry.ModDamageTypes.SHENRON_VOID, caster),
                    50000), "raw Void reports a hit");
            helper.assertTrue(player.getHealth() == 20 && player.isAlive(), "raw Void respects immortal");
        } finally {
            online.remove(player.getUUID());
            caster.discard();
        }
        CommandImmortality.set(player, false);
        player.invulnerableTime = 0;
        player.hurt(player.damageSources().genericKill(), 5);
        helper.assertTrue(player.getHealth() < 20, "player OFF restores HP loss");
        player.setHealth(20);
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 80)
    public static void commandAndDamage(GameTestHelper helper) throws Exception {
        var level = helper.getLevel();
        var at = helper.absolutePos(new BlockPos(3, 3, 3));
        var source = level.getServer().createCommandSourceStack().withLevel(level)
                .withPosition(net.minecraft.world.phys.Vec3.atCenterOf(at)).withPermission(2);
        var dispatcher = level.getServer().getCommands().getDispatcher();
        helper.assertTrue(dispatcher.getRoot().getChild("sv") != null, "sv registered");
        helper.assertTrue(dispatcher.getRoot().getChild("shenronvoid") == null, "legacy root removed");
        helper.assertTrue(!dispatcher.getRoot().getChild("sv").canUse(source.withPermission(0)), "OP permission");
        var boss = ModEntities.SHENRON.get().create(level);
        boss.moveTo(at.getX(), at.getY(), at.getZ(), 0, 0);
        boss.setNoGravity(true);
        level.addFreshEntity(boss);
        helper.assertTrue(boss.isPhase1() && boss.getHealth() == boss.getMaxHealth(), "P1 full HP");
        helper.assertTrue(!CelestialAnnihilation.canStart(boss), "autonomous guards stay enabled");
        CommandImmortality.set(boss, true);
        boss.setPhase2GlobalSkillCooldown(10000);
        for (int index = 0; index < 40; index++) boss.setPhase2SkillCooldown(index, 10000);
        helper.assertTrue(dispatcher.execute("sv skill 33 " + boss.getUUID(), source) == 1, "skill 33 accepted");
        helper.assertTrue(CelestialAnnihilation.scene(boss) != null, "real Celestial scene started");
        var persisted = new net.minecraft.nbt.CompoundTag();
        boss.save(persisted);
        helper.assertTrue(persisted.getString("id").equals(EntityType.getKey(boss.getType()).toString()), "entity type survives test save");
        var restored = ModEntities.SHENRON.get().create(level);
        restored.load(persisted);
        helper.assertTrue(restored.isPhase1(), "chunk save keeps original phase");
        helper.runAfterDelay(5, () -> {
            helper.assertTrue(CelestialAnnihilation.scene(boss) != null, "cast survives AI ticks");
            ForceSkillTest.finish(boss.getUUID());
            helper.assertTrue(boss.isPhase1(), "phase restored");
            helper.assertTrue(CommandImmortality.enabled(boss), "immortal survives force-test restoration");
            CommandImmortality.set(boss, true);
            boss.setShield(0);
            float hp = boss.getHealth();
            boss.hurt(boss.damageSources().genericKill(), 50000);
            helper.assertTrue(boss.isAlive() && boss.getHealth() == hp, "Shenron lethal HP preserved");
            CommandImmortality.set(boss, false);
            boss.invulnerableTime = 0;
            boss.hurt(boss.damageSources().genericKill(), 5);
            helper.assertTrue(boss.getHealth() < hp, "Shenron OFF restores HP loss");
            var pig = EntityType.PIG.create(level);
            pig.setPos(boss.position().add(2, 0, 0));
            level.addFreshEntity(pig);
            CommandImmortality.set(pig, true);
            float pigHp = pig.getHealth();
            pig.hurt(pig.damageSources().genericKill(), 50000);
            helper.assertTrue(pig.isAlive() && pig.getHealth() == pigHp, "vanilla lethal HP preserved");
            helper.assertTrue(pig.getPersistentData().getFloat("ShenronImmortalLastDamage") > 0, "damage recorded");
            pig.invulnerableTime = 0;
            pig.hurt(pig.damageSources().magic(), 50000);
            var projectile = new net.minecraft.world.entity.projectile.Snowball(EntityType.SNOWBALL, level);
            pig.invulnerableTime = 0;
            pig.hurt(pig.damageSources().thrown(projectile, boss), 50000);
            helper.assertTrue(pig.isAlive() && pig.getHealth() == pigHp, "magic/projectile HP preserved");
            CommandImmortality.set(pig, false);
            pig.invulnerableTime = 0;
            pig.hurt(pig.damageSources().genericKill(), 50000);
            helper.assertTrue(!pig.isAlive(), "OFF restores lethal damage");
            boss.discard();
            helper.succeed();
        });
    }
}
