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
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import top.theillusivec4.curios.api.CuriosApi;

import java.util.UUID;

import static com.bich.shenron.odm.network.ODMHookUpdatePayload.*;

@GameTestHolder("shenronvoid")
@PrefixGameTestTemplate(false)
public final class ODMFlightGameTests {
    @GameTest(template = "empty", timeoutTicks = 30)
    public static void heldWirePullConsumesGasAndUnequippingEndsFlight(GameTestHelper test) {
        var player = pilot(test, OdmItems.TRAINING_RIG.get().getDefaultInstance());
        wall(test, 8);
        for (int tick = 1; tick <= 14; tick++) {
            int frame = tick;
            test.runAtTickTime(frame, () -> {
                tick(player, frame, HOLD_LEFT | BOOST, frame == 1 ? LEFT : 0);
                if (frame == 2) test.assertTrue(!ServerHookTracker.hasActiveHook(player.getUUID()),
                        "Wire must extend before pulling");
                if (frame == 5) test.assertTrue(ODMFlight.controlling(player) && player.getDeltaMovement().z > 0,
                        "The server pulls the pilot toward the latched block");
                if (frame == 14) {
                    var gear = OdmHarness.getGear(player);
                    int remaining = OdmItems.getGasFromGear(gear);
                    test.assertTrue(remaining == 47, "Boost uses three gas units after ten attached ticks");
                    OdmHarness.replaceGear(player, ItemStack.EMPTY);
                    test.assertTrue(!ODMFlight.controlling(player) && !ServerHookTracker.hasActiveHook(player.getUUID()),
                            "Removing the gear releases the wires");
                    OdmHarness.replaceGear(player, gear);
                    test.assertTrue(OdmItems.getGasFromGear(OdmHarness.getGear(player)) == remaining,
                            "Gas stays on the equipped item");
                    test.succeed();
                }
            });
        }
    }

    @GameTest(template = "empty", timeoutTicks = 20)
    public static void apgRequiresGripAndRetractsOnEmptyGas(GameTestHelper test) {
        var player = pilot(test, OdmItems.ODM_APG.get().getDefaultInstance());
        player.setItemSlot(EquipmentSlot.MAINHAND, OdmItems.BLADE.get().getDefaultInstance());
        test.assertTrue(!ODMFlight.eligible(player), "A blade cannot fire APG wires");
        player.setItemSlot(EquipmentSlot.MAINHAND, OdmItems.APG_GUN.get().getDefaultInstance());
        test.assertTrue(ODMFlight.eligible(player), "An APG grip enables the corresponding wire");
        wall(test, 7);
        for (int time = 1; time <= 7; time++) {
            int frame = time;
            test.runAtTickTime(frame, () -> {
                tick(player, frame, HOLD_RIGHT, frame == 1 ? RIGHT : 0);
                if (frame == 5) {
                    var hooks = ServerHookTracker.getHookState(player.getUUID());
                    test.assertTrue(hooks != null && hooks.rightActive() && !hooks.leftActive(),
                            "Only the held APG wire attaches");
                    OdmHarness.updateGas(player, 0);
                }
                if (frame == 7) {
                    test.assertTrue(!ServerHookTracker.hasActiveHook(player.getUUID()) && !ODMFlight.boosting(player),
                            "Empty gas stops pull and retracts the wire");
                    ODMFlight.clear(player);
                    test.succeed();
                }
            });
        }
    }

    @GameTest(template = "empty", timeoutTicks = 20)
    public static void releasedCastAndBrokenAnchorCannotPull(GameTestHelper test) {
        var player = pilot(test, OdmItems.TRAINING_RIG.get().getDefaultInstance());
        wall(test, 7);
        for (int time = 1; time <= 11; time++) {
            int frame = time;
            test.runAtTickTime(frame, () -> {
                int held = frame == 1 || frame >= 7 ? HOLD_LEFT : 0;
                tick(player, frame, held, frame == 1 || frame == 7 ? LEFT : 0);
                if (frame == 5) test.assertTrue(!ServerHookTracker.hasActiveHook(player.getUUID()),
                        "A released extending wire never latches");
                if (frame == 10) {
                    test.assertTrue(ServerHookTracker.hasActiveHook(player.getUUID()), "The next wire can attach");
                    for (int x = 1; x <= 3; x++) for (int y = 1; y <= 4; y++) test.setBlock(x, y, 7, Blocks.AIR);
                }
                if (frame == 11) {
                    test.assertTrue(!ServerHookTracker.hasActiveHook(player.getUUID()), "Removing the anchor ends the pull");
                    ODMFlight.clear(player);
                    test.succeed();
                }
            });
        }
    }

    @GameTest(template = "empty", timeoutTicks = 20)
    public static void tankTransfersGasAndPersistsChargeInDrop(GameTestHelper test) {
        var player = pilot(test, OdmItems.GEAR.toStack());
        var level = test.getLevel();
        var origin = test.absolutePos(new BlockPos(4, 1, 4));
        var block = OdmGasTank.BLOCK.get();
        var state = block.defaultBlockState();
        level.setBlockAndUpdate(origin, state);
        block.setPlacedBy(level, origin, state, player, OdmGasTank.ITEM.toStack());
        var upper = origin.above(2);
        test.assertTrue(level.getBlockState(upper).is(block), "Placement creates the three tank sections");
        var hit = new net.minecraft.world.phys.BlockHitResult(Vec3.atCenterOf(upper), net.minecraft.core.Direction.NORTH, upper, false);
        var fuel = OdmItems.ICE_BURST_CLUSTER.toStack(3);
        var hand = net.minecraft.world.InteractionHand.MAIN_HAND;
        block.useItemOn(fuel, level.getBlockState(upper), level, upper, player, hand, hit);
        test.assertTrue(fuel.getCount() == 2, "The tank accepts one iceburst cluster");
        var canister = OdmItems.GAS.toStack();
        block.useItemOn(canister, level.getBlockState(upper), level, upper, player, hand, hit);
        test.assertTrue(GasCanisterItem.getGas(canister) == 20, "A canister receives twenty gas units");
        level.destroyBlock(upper, true);
        var drops = level.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class,
                new net.minecraft.world.phys.AABB(Vec3.atCenterOf(origin), Vec3.atCenterOf(upper)).inflate(2),
                entity -> entity.getItem().is(OdmGasTank.ITEM.get()));
        test.assertTrue(!level.getBlockState(origin).is(block) && drops.size() == 1
                && OdmGasTank.stored(drops.getFirst().getItem()) == 5,
                "Breaking the top drops one tank containing its remaining charge");
        test.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 20)
    public static void apgFiresOnlyWhenAimedAndConsumesTheCartridge(GameTestHelper test) {
        var player = pilot(test, OdmItems.ODM_APG.toStack());
        var gun = OdmItems.APG_GUN.toStack();
        player.setItemSlot(EquipmentSlot.MAINHAND, gun);
        var level = test.getLevel();
        var target = net.minecraft.world.entity.EntityType.COW.create(level);
        test.assertTrue(target != null, "Target can spawn");
        target.moveTo(Vec3.atBottomCenterOf(test.absolutePos(new BlockPos(2, 1, 6))));
        target.setNoAi(true);
        target.setNoGravity(true);
        level.addFreshEntity(target);
        player.setXRot(10);
        OdmApgGun.action(player, new OdmApgGun.Action(false));
        test.assertTrue(OdmApgGun.loaded(gun) && target.getHealth() == target.getMaxHealth(),
                "Firing without aiming has no effect");
        player.startUsingItem(net.minecraft.world.InteractionHand.MAIN_HAND);
        OdmApgGun.action(player, new OdmApgGun.Action(false));
        test.assertTrue(!OdmApgGun.loaded(gun) && target.getHealth() < target.getMaxHealth(),
                "The server applies the aimed shot and marks the gun unloaded");
        test.succeed();
    }

    private static void wall(GameTestHelper test, int z) {
        for (int x = 1; x <= 3; x++) for (int y = 1; y <= 4; y++) test.setBlock(x, y, z, Blocks.STONE);
    }

    private static void tick(ServerPlayer player, int frame, int held, int pressed) {
        ODMFlight.input(player, new ODMHookUpdatePayload(held, pressed, frame, 0, 0, null, frame));
        ODMFlight.tick(new PlayerTickEvent.Post(player));
    }

    private static ServerPlayer pilot(GameTestHelper test, ItemStack gear) {
        var level = test.getLevel();
        var player = new ServerPlayer(level.getServer(), level, new GameProfile(UUID.randomUUID(), "ODMPilot"),
                ClientInformation.createDefault()) {
            private final net.minecraft.world.item.ItemCooldowns cooldowns = new net.minecraft.world.item.ItemCooldowns();
            @Override public net.minecraft.world.item.ItemCooldowns getCooldowns() { return cooldowns; }
        };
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
