package com.bich.shenron.world.fracture;

import com.mojang.authlib.GameProfile;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.boss.wither.WitherBoss;
import net.minecraft.world.entity.projectile.WitherSkull;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.UUID;

@GameTestHolder("shenronvoid")
@PrefixGameTestTemplate(false)
public final class WitherSummonGameTests {
    @GameTest(template = "empty", batch = "wither_legion", timeoutTicks = 30)
    public static void emptyTerrainRefillAndIsolation(GameTestHelper test) {
        var level = test.getLevel();
        var player = new ServerPlayer(level.getServer(), level,
                new GameProfile(UUID.randomUUID(), "WitherTarget"), ClientInformation.createDefault());
        var floor = test.absolutePos(new BlockPos(2, 13, 2));
        Vec3 position = Vec3.atBottomCenterOf(floor);
        player.setPos(position);
        for (int x = -32; x <= 32; x += 16) for (int z = -32; z <= 32; z += 16)
            level.getChunk(floor.offset(x, 0, z));
        for (int x = -25; x <= 25; x++) for (int z = -25; z <= 25; z++) {
            var block = floor.offset(x, -1, z);
            level.setBlock(block, Blocks.STONE.defaultBlockState(), 2);
        }
        WitherBoss first = EntityType.WITHER.create(level);
        WitherBoss second = EntityType.WITHER.create(level);
        test.assertTrue(first != null && second != null, "Wither factory");
        first.setPos(position.add(0, 3, 5));
        second.setPos(position.add(0, 3, -5));
        first.setNoAi(true);
        second.setNoAi(true);
        var firstFlight = new WitherFlight(first);
        var secondFlight = new WitherFlight(second);
        var firstTactics = new WitherTactics(first, firstFlight);
        var secondTactics = new WitherTactics(second, secondFlight);
        var firstVolley = new WitherVolley(first, firstFlight, firstTactics);
        var secondVolley = new WitherVolley(second, secondFlight, secondTactics);
        var tag = new CompoundTag();
        long now = level.getGameTime();
        var legion = new WitherLegion(first, firstFlight, firstTactics, firstVolley, tag, now);
        var other = new WitherLegion(second, secondFlight, secondTactics, secondVolley, new CompoundTag(), now);
        try {
            test.assertTrue(legion.eligible(player), "A survival target is valid in the loaded fixture");
            test.assertTrue(legion.canSummon(player, 1, now), "Phase one has vacancies before the cast");
            test.assertTrue(legion.prepare(player, 1, now, POSSESSION_WINDUP), "Summon outside a domain without natural undead");
            run(legion, player, now);
            test.assertTrue(legion.live() == 10, "Phase 1 has 10 living servants, got " + legion.live());
            test.assertTrue(!legion.prepare(player, 1, now + 110, POSSESSION_WINDUP), "Refill cooldown");
            var restored = new WitherLegion(first, firstFlight, firstTactics, firstVolley, tag.copy(), now + 111);
            test.assertTrue(restored.live() == 10 && !restored.prepare(player, 1, now + 112, POSSESSION_WINDUP), "Restore both roster and cooldown");
            var members = level.getEntitiesOfClass(Mob.class, new AABB(position, position).inflate(28), legion::owns);
            test.assertTrue(members.size() == 10 && members.stream().noneMatch(other::owns), "Owner isolation");
            test.assertTrue(members.stream().noneMatch(m -> WitherLegion.validTarget(m, members.getFirst())), "Friendly fire target filter");
            var fallen = members.getFirst();
            fallen.discard();
            legion.departed(fallen);
            test.assertTrue(legion.prepare(player, 2, now + 500, POSSESSION_WINDUP), "Phase 2 refills missing slots only");
            run(legion, player, now + 500);
            test.assertTrue(legion.live() == 20, "Phase 2 caps at 20, got " + legion.live());
            test.assertTrue(legion.prepare(player, 3, now + 1000, POSSESSION_WINDUP), "Phase 3 reinforcement");
            run(legion, player, now + 1000);
            test.assertTrue(legion.live() == 30, "Phase 3 caps at 30, got " + legion.live());
            var candidates = legion.reaper(4);
            test.assertTrue(candidates.size() == 4, "At least four valid offerings");
            var removed = level.getEntity(candidates.getFirst());
            test.assertTrue(removed != null, "Offering present during the warning");
            removed.discard();
            test.assertTrue(legion.sacrifice(candidates) == 3, "A slain offering does not count");
            var skull = new WitherSkull(level, first, new Vec3(0, 0, 1));
            skull.setPos(position.add(2, 1, 0));
            skull.setDangerous(true);
            skull.getPersistentData().putUUID(GuardianCombat.OWNER, first.getUUID());
            GuardianAppearance.mark(skull, true);
            GuardianAppearance.reflectable(skull, true);
            test.assertTrue(GuardianCombat.reflect(skull, player) && GuardianCombat.reflected(skull, first),
                    "Blue skull reflection retains its original boss identity");
            test.assertTrue(!GuardianCombat.reflect(skull, player) && !GuardianCombat.reflected(skull, second),
                    "Deflection only happens once and cannot target a different boss");
            player.setPos(position.add(8, 0, 0));
            test.assertTrue(other.prepare(player, 1, now + 1200, POSSESSION_WINDUP), "Second boss independently starts a wave");
            run(other, player, now + 1200);
            test.assertTrue(other.live() == 10 && legion.live() == 26, "Both rosters remain independent");
            other.clear(false);
            test.assertTrue(legion.live() == 26 && other.live() == 0, "Clearing the second boss leaves the first roster intact");
        } finally {
            legion.clear(false);
            other.clear(false);
            player.discard();
        }
        test.succeed();
    }

    @GameTest(template = "empty", batch = "wither_legion", timeoutTicks = 30)
    public static void domainFloorCeilingAndNaturalRelease(GameTestHelper test) {
        var level = test.getLevel().getServer().getLevel(RelicEnergy.DESTRUCTION.realm());
        test.assertTrue(level != null, "Wither realm is available");
        var floor = new BlockPos(0, 132, 0);
        var position = Vec3.atBottomCenterOf(floor);
        for (int x = -32; x <= 32; x += 16) for (int z = -32; z <= 32; z += 16)
            level.getChunk(floor.offset(x, 0, z));
        for (int x = -24; x <= 24; x++) for (int z = -24; z <= 24; z++)
            level.setBlock(floor.offset(x, -1, z), Blocks.STONE.defaultBlockState(), 2);
        for (int x = -3; x <= 3; x++) for (int z = -3; z <= 3; z++)
            level.setBlock(floor.offset(x, 4, z), Blocks.AIR.defaultBlockState(), 2);
        var player = new ServerPlayer(level.getServer(), level,
                new GameProfile(UUID.randomUUID(), "VaultTarget"), ClientInformation.createDefault());
        player.setPos(position);
        var boss = EntityType.WITHER.create(level);
        var natural = EntityType.ZOMBIE.create(level);
        test.assertTrue(boss != null && natural != null, "Fixture mobs created");
        boss.setPos(position.add(0, 1, 5));
        natural.setPos(position.add(-11, 0, 0));
        test.assertTrue(level.addFreshEntity(natural), "Natural zombie placed in the test arena");
        long now = level.getGameTime();
        var trial = new GuardianEncounter(boss.getUUID(), now, position, floor);
        var domain = new DomainInstance(UUID.randomUUID(), RelicEnergy.DESTRUCTION, trial, -1, 40, 36, 100, 100, floor.getY());
        domain.state = DomainTimeline.State.ACTIVE;
        domain.include(player);
        DomainBoundary.register(level, domain);
        var flight = new WitherFlight(boss);
        var tactics = new WitherTactics(boss, flight);
        var volley = new WitherVolley(boss, flight, tactics);
        var timers = new CompoundTag();
        var legion = new WitherLegion(boss, flight, tactics, volley, timers, now);
        try {
            test.assertTrue(legion.prepare(player, 1, now, POSSESSION_WINDUP), "Summoning works on the sealed arena floor");
            run(legion, player, now);
            var servants = level.getEntitiesOfClass(Mob.class, new AABB(position, position).inflate(27), legion::owns);
            test.assertTrue(servants.size() == 10 && servants.stream().allMatch(mob -> domain.fits(mob.getBoundingBox())),
                    "All ten servants fit inside the floor and dome bounds");
            test.assertTrue(legion.owns(natural) && !WitherLegion.created(natural), "Possession favors an eligible local zombie");
            var target = tactics.remember(player, now);
            var techniques = new WitherTechniques(boss, flight, volley, tactics, legion, timers);
            test.assertTrue(techniques.available(GuardianAttack.APOCALYPSE, target), "An open dome has room for Apocalypse");
            var ultimate = WitherCast.begin(GuardianAttack.APOCALYPSE, 3, now, false);
            test.assertTrue(techniques.begin(ultimate, target), "First Apocalypse can start");
            techniques.clear();
            var secondUltimate = WitherCast.begin(GuardianAttack.APOCALYPSE, 3, now + 1300, false);
            test.assertTrue(techniques.begin(secondUltimate, target)
                    && !techniques.available(GuardianAttack.APOCALYPSE, target), "Apocalypse spends two persistent uses");
            timers.putInt("Apocalypses", 0);
            test.assertTrue(!level.setBlock(floor.above(4), Blocks.STONE.defaultBlockState(), 2),
                    "An active domain protects its snapshot from ordinary writes");
            DomainBoundary.release(level, domain);
            for (int x = -3; x <= 3; x++) for (int z = -3; z <= 3; z++)
                level.setBlock(floor.offset(x, 4, z), Blocks.STONE.defaultBlockState(), 2);
            DomainBoundary.register(level, domain);
            test.assertTrue(level.getBlockState(floor.above(4)).is(Blocks.STONE), "Low-roof fixture block exists");
            test.assertTrue(!techniques.available(GuardianAttack.APOCALYPSE, target), "Low roof blocks the ultimate");
            player.setPos(position.add(36, 0, 0));
            test.assertTrue(!legion.eligible(player), "Member outside the bounds cannot be targeted");
            legion.clear(false);
            test.assertTrue(natural.isAlive() && !WitherLegion.tagged(natural) && legion.live() == 0,
                    "Encounter cleanup restores natural possession and discards summons");
        } finally {
            legion.clear(false);
            DomainBoundary.release(level, domain);
            for (int x = -3; x <= 3; x++) for (int z = -3; z <= 3; z++)
                level.setBlock(floor.offset(x, 4, z), Blocks.AIR.defaultBlockState(), 2);
            player.discard();
            natural.discard();
        }
        test.succeed();
    }

    private static final int POSSESSION_WINDUP = 24;

    private static void run(WitherLegion legion, ServerPlayer target, long start) {
        long end = start + POSSESSION_WINDUP + GuardianAttack.POSSESSION.execution;
        for (long tick = start; tick < end; tick++) legion.summonTick(target, tick, end);
        legion.stopWave();
    }
}
