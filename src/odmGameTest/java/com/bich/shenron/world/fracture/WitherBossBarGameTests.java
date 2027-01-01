package com.bich.shenron.world.fracture;

import com.bich.shenron.mixin.FractureWitherAccess;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.BossEvent;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.boss.wither.WitherBoss;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.WitherSkullBlock;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("shenronvoid")
@PrefixGameTestTemplate(false)
public final class WitherBossBarGameTests {
    @GameTest(template = "empty", batch = "wither_hud", timeoutTicks = 30)
    public static void vanillaSpawnPathsKeepTheirBossEvents(GameTestHelper test) {
        var level = test.getLevel();
        var base = test.absolutePos(new BlockPos(2, 5, 2));
        var area = new AABB(base).inflate(10);
        try {
            level.setBlock(base, Blocks.SOUL_SAND.defaultBlockState(), 2);
            for (int x = -1; x <= 1; x++) {
                level.setBlock(base.offset(x, 1, 0), Blocks.SOUL_SAND.defaultBlockState(), 2);
                level.setBlock(base.offset(x, 2, 0), Blocks.WITHER_SKELETON_SKULL.defaultBlockState(), 2);
            }
            WitherSkullBlock.checkSpawn(level, base.above(2));
            level.getServer().getCommands().performPrefixedCommand(level.getServer().createCommandSourceStack()
                    .withLevel(level).withPosition(Vec3.atBottomCenterOf(base.offset(5, 0, 0))).withSuppressedOutput(),
                    "summon minecraft:wither");
            var bosses = level.getEntitiesOfClass(WitherBoss.class, area);
            test.assertTrue(bosses.size() == 2, "Both the skull structure and /summon create a Wither");
            for (var boss : bosses) {
                var bar = ((FractureWitherAccess)boss).shenron$guardianBossBar();
                test.assertTrue(GuardianAppearance.started(boss) < 0 && GuardianAppearance.witherBar(boss) == null,
                        "Vanilla Withers do not register a custom HUD binding");
                test.assertTrue(bar.getColor() == BossEvent.BossBarColor.PURPLE
                        && bar.getOverlay() == BossEvent.BossBarOverlay.PROGRESS && bar.shouldDarkenScreen(),
                        "The original vanilla bar settings remain");
                boss.setCustomName(GuardianEncounter.title(RelicEnergy.DESTRUCTION));
                GuardianAppearance.witherBar(boss, bar.getId());
                GuardiansOfReality.witherBar(boss, null);
                test.assertTrue(GuardianAppearance.witherBar(boss) == null && bar.getName().equals(boss.getDisplayName()),
                        "A stale binding clears without changing a vanilla custom name");
            }
        } finally {
            for (var boss : level.getEntitiesOfClass(WitherBoss.class, area)) boss.discard();
        }
        test.succeed();
    }

    @GameTest(template = "empty", batch = "wither_hud", timeoutTicks = 30)
    public static void awakenedBindingRestoresByEncounterAndWorld(GameTestHelper test) {
        var home = test.getLevel().getServer().getLevel(RelicEnergy.DESTRUCTION.realm());
        test.assertTrue(home != null, "The Wither realm is available");
        var awakened = EntityType.WITHER.create(home);
        var vanilla = EntityType.WITHER.create(home);
        test.assertTrue(awakened != null && vanilla != null, "Wither factories are available");
        var encounter = new GuardianEncounter(awakened.getUUID(), home.getGameTime(), Vec3.ZERO, BlockPos.ZERO);
        var bar = ((FractureWitherAccess)awakened).shenron$guardianBossBar();
        GuardianAppearance.restore(awakened, encounter);
        GuardiansOfReality.witherBar(awakened, encounter);
        GuardiansOfReality.witherBar(vanilla, encounter);
        test.assertTrue(bar.getId().equals(GuardianAppearance.witherBar(awakened)) && GuardianAppearance.witherBar(vanilla) == null,
                "Only the encounter owner claims a bar when two Withers coexist");
        test.assertTrue(bar.getColor() == BossEvent.BossBarColor.WHITE, "Awakening keeps its transition color");

        encounter.ready = true;
        encounter.combatPhase = 2;
        GuardiansOfReality.witherBar(awakened, encounter);
        test.assertTrue(bar.getColor() == BossEvent.BossBarColor.YELLOW, "Phase two retains its presentation");
        var data = awakened.saveWithoutId(new CompoundTag());
        var reloaded = EntityType.WITHER.create(home);
        var transferred = EntityType.WITHER.create(test.getLevel());
        test.assertTrue(reloaded != null && transferred != null, "Reload and transfer fixtures are available");
        reloaded.load(data);
        test.assertTrue(GuardianAppearance.witherBar(reloaded) == null, "A previous tracking UUID is never loaded from disk");
        GuardianAppearance.restore(reloaded, encounter);
        GuardiansOfReality.witherBar(reloaded, encounter);
        var freshId = ((FractureWitherAccess)reloaded).shenron$guardianBossBar().getId();
        test.assertTrue(freshId.equals(GuardianAppearance.witherBar(reloaded)) && !freshId.equals(bar.getId()),
                "Reload binds the current ServerBossEvent UUID");

        transferred.load(data);
        GuardianAppearance.restore(transferred, encounter);
        test.assertTrue(GuardianAppearance.started(transferred) < 0 && GuardianAppearance.witherBar(transferred) == null,
                "An encounter from another dimension cannot claim the transferred Wither");

        GuardianAppearance.restore(awakened, null);
        test.assertTrue(GuardianAppearance.started(awakened) < 0 && GuardianAppearance.witherBar(awakened) == null
                        && bar.getColor() == BossEvent.BossBarColor.PURPLE && bar.getName().equals(awakened.getDisplayName()),
                "Failed awakening restores the original vanilla bar");
        reloaded.setHealth(0);
        GuardianAppearance.restore(reloaded, null);
        test.assertTrue(GuardianAppearance.started(reloaded) >= 0 && freshId.equals(GuardianAppearance.witherBar(reloaded)),
                "A tracked awakened corpse keeps its death-outro identity");
        test.succeed();
    }
}
