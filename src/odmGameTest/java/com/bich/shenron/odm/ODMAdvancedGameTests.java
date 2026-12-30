package com.bich.shenron.odm;

import com.bich.shenron.odm.network.ODMHookUpdatePayload;
import com.mojang.authlib.GameProfile;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import top.theillusivec4.curios.api.CuriosApi;

import java.util.List;
import java.util.UUID;

import static com.bich.shenron.odm.network.ODMHookUpdatePayload.*;

@GameTestHolder("shenronvoid")
@PrefixGameTestTemplate(false)
public final class ODMAdvancedGameTests {
    @GameTest(template = "empty", timeoutTicks = 50)
    public static void gasLaunchAndGearRemoval(GameTestHelper test) {
        var player = pilot(test, OdmItems.TRAINING_RIG.get().getDefaultInstance());
        Vec3 origin = player.position();
        for (int x = 0; x < 5; x++) for (int z = 0; z < 10; z++) test.setBlock(x, 0, z, Blocks.STONE);
        for (int y = 1; y <= 4; y++) for (int x = 0; x < 5; x++) test.setBlock(x, y, 8, Blocks.STONE);
        for (int tick = 1; tick <= 16; tick++) {
            int sequence = tick;
            test.runAtTickTime(tick, () -> {
                ODMFlight.input(player, new ODMHookUpdatePayload(HOLD_LEFT | BOOST, sequence == 1 ? LEFT : 0,
                        sequence, 0, 0, null, sequence, 0, 0, -10));
                ODMFlight.jumpInput(new PlayerTickEvent.Pre(player));
                player.travel(Vec3.ZERO);
                ODMFlight.tick(new PlayerTickEvent.Post(player));
                if (sequence == 16) {
                    test.assertTrue(player.getY() > origin.y + 1.5, "Space-only launch through the travel mixin");
                    test.assertTrue(ODMFlight.controlling(player), "latched hook owns travel");
                    var used = OdmHarness.getGear(player);
                    int fraction = ODMFlight.fraction(used);
                    test.assertTrue(fraction > 0, "fractional gas is persisted on the equipped gear");
                    OdmHarness.replaceGear(player, ItemStack.EMPTY);
                    test.assertTrue(!ODMFlight.controlling(player), "equipment removal hands travel back");
                    test.assertTrue(!ODMFlight.clear(player), "equipment removal clears the flight");
                    OdmHarness.replaceGear(player, used);
                    test.assertTrue(ODMFlight.fraction(OdmHarness.getGear(player)) == fraction, "the same gear retains its gas fraction");
                    test.succeed();
                }
            });
        }
    }

    @GameTest(template = "empty", timeoutTicks = 20)
    public static void sweptCollisionWithSlabAndFence(GameTestHelper test) {
        var player = test.makeMockPlayer(GameType.SURVIVAL);
        for (int x = 0; x < 8; x++) for (int z = 0; z < 7; z++) test.setBlock(x, 0, z, Blocks.STONE);
        for (int z = 1; z < 6; z++) {
            test.setBlock(4, 1, z, Blocks.OAK_FENCE);
            test.setBlock(1, 3, z, Blocks.STONE_SLAB);
        }
        Vec3 start = Vec3.atBottomCenterOf(test.absolutePos(new BlockPos(1, 1, 2)));
        player.setPos(start);
        player.setOnGround(true);
        Vec3 requested = new Vec3(6, 0, 1.2);
        Vec3 delta = ODMAdvancedWorld.move(player, start, requested, requested);
        test.assertTrue(delta.x < 3.1 && delta.z > .9, "swept fence collision clips only the normal");
        player.setPos(start);
        Vec3 up = ODMAdvancedWorld.move(player, start, new Vec3(0, 2, 0), new Vec3(0, 2, 0));
        test.assertTrue(up.y < .3, "slab collision stops upward displacement");
        test.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 20)
    public static void routeWrapsAndUnwrapsAroundBlockShape(GameTestHelper test) {
        var player = test.makeMockPlayer(GameType.SURVIVAL);
        test.setBlock(3, 2, 3, Blocks.STONE);
        Vec3 anchor = Vec3.atCenterOf(test.absolutePos(new BlockPos(0, 2, 3)));
        Vec3 harness = Vec3.atCenterOf(test.absolutePos(new BlockPos(6, 2, 3)));
        player.setPos(harness);
        var wraps = ODMAdvancedWorld.route(player, anchor, harness, List.of());
        test.assertTrue(wraps != null && wraps.size() == 2, "a cable routes around the actual collision box");
        Vec3 start = anchor;
        for (Vec3 point : wraps) {
            test.assertTrue(ODMAdvancedWorld.clear(player, start, point), "each wrap segment is unobstructed");
            start = point;
        }
        test.assertTrue(ODMAdvancedWorld.clear(player, start, harness), "last segment clears the obstacle");
        test.setBlock(3, 2, 3, Blocks.AIR);
        var released = ODMAdvancedWorld.route(player, anchor, harness, wraps);
        test.assertTrue(released != null && released.isEmpty(), "wraps unwrap only when the path clears");
        test.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 25)
    public static void apgRetainsGripChecksWhileDepletedWireStaysAttached(GameTestHelper test) {
        ItemStack apg = OdmItems.ODM_APG.get().getDefaultInstance();
        var player = pilot(test, apg);
        player.setItemSlot(EquipmentSlot.MAINHAND, OdmItems.BLADE.get().getDefaultInstance());
        test.assertTrue(!ODMFlight.eligible(player), "a blade is not a valid APG trigger");
        player.setItemSlot(EquipmentSlot.MAINHAND, OdmItems.APG_GUN.get().getDefaultInstance());
        test.assertTrue(ODMFlight.eligible(player), "the equipped APG trigger enables the right wire");
        for (int y = 1; y <= 4; y++) test.setBlock(2, y, 7, Blocks.STONE);
        test.runAtTickTime(1, () -> {
            ODMFlight.input(player, new ODMHookUpdatePayload(HOLD_RIGHT, RIGHT, 1, 0, 0, null, 1, 0, 0, 0));
            ODMFlight.jumpInput(new PlayerTickEvent.Pre(player));
        });
        test.runAtTickTime(2, () -> {
            ODMFlight.jumpInput(new PlayerTickEvent.Pre(player));
            test.assertTrue(ODMFlight.controlling(player), "APG wire latches");
            OdmHarness.updateGas(player, 0);
        });
        test.runAtTickTime(3, () -> {
            ODMFlight.input(player, new ODMHookUpdatePayload(HOLD_RIGHT | BOOST, 0, 2, 0, 0, null, 3, 0, 0, 0));
            ODMFlight.jumpInput(new PlayerTickEvent.Pre(player));
            player.travel(Vec3.ZERO);
            test.assertTrue(ODMFlight.controlling(player), "depleted gear retains the mechanical anchor");
            test.assertTrue(!ODMFlight.boosting(player), "depleted gear cannot thrust");
            player.setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
            ODMFlight.tick(new PlayerTickEvent.Post(player));
            test.assertTrue(!ODMFlight.controlling(player) && !ODMFlight.clear(player), "invalid grip clears flight ownership");
            test.succeed();
        });
    }

    @GameTest(template = "empty", timeoutTicks = 28)
    public static void torpedoSkillAndExternalTeleport(GameTestHelper test) {
        var player = pilot(test, OdmItems.TRAINING_RIG.get().getDefaultInstance());
        var start = player.position().add(0, 2, 0);
        player.setPos(start);
        player.setOnGround(false);
        player.setDeltaMovement(0, 0, .58);
        for (int y = 1; y <= 6; y++) test.setBlock(2, y, 8, Blocks.STONE);
        int held = HOOK_KEYS | DIVE | BOOST;
        test.runAtTickTime(1, () -> {
            ODMFlight.input(player, new ODMHookUpdatePayload(held, LEFT | RIGHT, 1, 0, 0, null, 1, 0, 0, 0));
            ODMFlight.jumpInput(new PlayerTickEvent.Pre(player));
        });
        test.runAtTickTime(2, () -> {
            ODMFlight.jumpInput(new PlayerTickEvent.Pre(player));
            test.assertTrue(ODMFlight.controlling(player), "both wires latch");
            test.assertTrue(!TorpedoHitbox.isSmall(player), "the dive key does not bypass the skill");
            ODMSkills.awardXp(player, ODMSkills.Skill.TORPEDO_DASH.cost);
            ODMSkills.action(player, new ODMSkills.Action("torpedo_dash", 0));
        });
        test.runAtTickTime(3, () -> {
            ODMFlight.jumpInput(new PlayerTickEvent.Pre(player));
            test.assertTrue(TorpedoHitbox.isSmall(player), "unlocked dual-wire torpedo sets the combat hitbox");
            player.travel(Vec3.ZERO);
            player.setPos(start.add(0, 14, 0));
        });
        test.runAtTickTime(4, () -> {
            ODMFlight.jumpInput(new PlayerTickEvent.Pre(player));
            test.assertTrue(!ODMFlight.controlling(player) && !ODMFlight.clear(player), "forced movement clears the session");
            test.assertTrue(!TorpedoHitbox.isSmall(player), "teleport clears the combat hitbox");
            test.succeed();
        });
    }

    private static ServerPlayer pilot(GameTestHelper test, ItemStack gear) {
        var level = test.getLevel();
        var player = new ServerPlayer(level.getServer(), level, new GameProfile(UUID.randomUUID(), "ODMPilot"),
                ClientInformation.createDefault());
        player.setPos(Vec3.atBottomCenterOf(test.absolutePos(new BlockPos(2, 1, 2))));
        player.setYRot(0);
        player.setXRot(0);
        player.setOnGround(true);
        ItemStack harness = OdmItems.HARNESS.get().getDefaultInstance();
        OdmItems.setGasOnGear(gear, 50);
        OdmHarness.setGear(harness, gear);
        CuriosApi.getCuriosInventory(player).orElseThrow().setEquippedCurio(OdmHarness.HARNESS_SLOT, 0, harness);
        return player;
    }
}
