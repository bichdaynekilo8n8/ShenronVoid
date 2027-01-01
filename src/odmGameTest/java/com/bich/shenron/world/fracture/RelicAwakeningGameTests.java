package com.bich.shenron.world.fracture;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("shenronvoid")
@PrefixGameTestTemplate(false)
public final class RelicAwakeningGameTests {
    @GameTest(template = "empty", batch = "relic_awakening", timeoutTicks = 30)
    public static void airborneCastRespectsTerrainAndLocksOnlyAfterCommit(GameTestHelper test) {
        var level = test.getLevel();
        var floor = test.absolutePos(new BlockPos(2, 2, 2));
        var boss = EntityType.WARDEN.create(level);
        java.util.Objects.requireNonNull(boss);
        boss.setPos(Vec3.atBottomCenterOf(floor.east(5)));
        test.assertTrue(level.addFreshEntity(boss), "The Warden is tracked");
        var wall = floor.east(2).above();
        var before = level.getBlockState(wall);
        try {
            var eye = Vec3.atBottomCenterOf(floor).add(0,1.25,0);
            var body = boss.getBoundingBox().getCenter();
            double hit = RelicChannel.arrival(boss,eye,body);
            test.assertTrue(hit>0 && hit<1,"The swept core reaches the Warden's actual hitbox");
            var contact = eye.lerp(body,hit);
            level.setBlockAndUpdate(wall,Blocks.STONE.defaultBlockState());
            test.assertFalse(RelicChannel.clearShot(level,boss,eye,contact),"A wall in front of the target cancels travel");
            level.setBlockAndUpdate(wall,Blocks.AIR.defaultBlockState());
            test.assertTrue(RelicChannel.clearShot(level,boss,eye,contact),"The same approach is clear with the wall removed");

            Vec3 vanilla = boss.position().add(0,0,.3);
            boss.setPos(vanilla);
            test.assertTrue(boss.position().equals(vanilla) && GuardianAppearance.started(boss)<0,
                    "Vanilla movement remains available before arrival");
            var encounter = new GuardianEncounter(boss.getUUID(),level.getGameTime(),vanilla.add(0,.2,0),boss.blockPosition());
            encounter.impact = contact;
            GuardianAppearance.restore(boss,encounter);
            boss.setDeltaMovement(1,1,1);
            boss.move(MoverType.SELF,new Vec3(0,2,0));
            test.assertTrue(boss.position().distanceToSqr(vanilla)<.0001 && boss.getDeltaMovement().lengthSqr()==0,
                    "Committed awakening blocks impulses at the impact anchor");
            GuardianAppearance.restore(boss,null);
            boss.setPos(vanilla.add(0,0,.3));
            test.assertTrue(boss.position().distanceToSqr(vanilla)>.04 && GuardianAppearance.started(boss)<0,
                    "Releasing the encounter restores normal movement");
        } finally {
            level.setBlockAndUpdate(wall,before);
            boss.discard();
        }
        test.succeed();
    }
}
