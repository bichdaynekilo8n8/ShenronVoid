package com.bich.shenron.odm;

import com.bich.shenron.ShenronMod;
import com.bich.shenron.odm.network.*;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.BlockEntityWithoutLevelRenderer;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundSource;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.ButtonBlock;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.FenceGateBlock;
import net.minecraft.world.level.block.LeverBlock;
import net.minecraft.world.level.block.TrapDoorBlock;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.client.event.RegisterMenuScreensEvent;
import net.neoforged.neoforge.client.event.RenderGuiEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.client.event.InputEvent;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.neoforged.neoforge.network.PacketDistributor;
import org.lwjgl.glfw.GLFW;
import software.bernie.geckolib.animatable.client.GeoRenderProvider;
import top.theillusivec4.curios.api.client.CuriosRendererRegistry;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.function.Supplier;

import static com.bich.shenron.odm.network.ODMHookUpdatePayload.*;
import static com.bich.shenron.odm.network.ODMHookSyncPayload.Phase;

@EventBusSubscriber(modid = ShenronMod.MODID, value = Dist.CLIENT)
public final class ODMClient {
    private static final KeyMapping LEFT_HOOK = key("left_hook", GLFW.GLFW_KEY_G);
    private static final KeyMapping RIGHT_HOOK = key("right_hook", GLFW.GLFW_KEY_H);
    private static final KeyMapping COMBAT_LEFT = key("combat_left_hook", GLFW.GLFW_KEY_UNKNOWN);
    private static final KeyMapping COMBAT_RIGHT = key("combat_right_hook", GLFW.GLFW_KEY_UNKNOWN);
    private static final KeyMapping COMBAT_MODE = key("combat_mode_toggle", GLFW.GLFW_KEY_UNKNOWN);
    private static final KeyMapping COMBAT_LOCK = key("combat_shift_lock", GLFW.GLFW_KEY_UNKNOWN);
    private static final KeyMapping COMBAT_BLOCK = key("combat_block", GLFW.GLFW_KEY_UNKNOWN);
    private static final KeyMapping RELEASE_KEY = key("release_hooks", GLFW.GLFW_KEY_V);
    private static final KeyMapping RELOAD = key("reload_blade", GLFW.GLFW_KEY_R);
    private static final KeyMapping GUARD = key("blade_block", GLFW.GLFW_KEY_B);
    private static final KeyMapping CHARGE = key("blade_charge", GLFW.GLFW_KEY_X);
    private static final KeyMapping DIVE = key("torpedo", GLFW.GLFW_KEY_C);
    private static final KeyMapping REEL_KEY = key("reel_hooks", GLFW.GLFW_KEY_LEFT_ALT);
    private static final KeyMapping SKILLS = key("odm_skills", GLFW.GLFW_KEY_LEFT_BRACKET);
    private static final Map<UUID, Boolean> REVERSED = new HashMap<>();
    private static final Map<UUID, Long> TORPEDOED_AT = new HashMap<>();
    private static LocalPlayer local;
    private static net.minecraft.world.level.Level localLevel;
    private static Item activeGear = Items.AIR;
    private static boolean allowed = true, wasGuarding, wasCharging, guarding, guardLocked;
    static boolean grassHooks = true, weatherFlight, kineticDamage;
    static boolean chargedAttacks;
    private static ODMNetworking.LegacyControls legacy = new ODMNetworking.LegacyControls(false, false, false, false);
    private static Component gasWarning;
    private static long gasWarningUntil, guardCooldownUntil;
    private static long jamUntil;
    private static int lastHeld, motionLease, sequence, predictedGas = -1, locked, suppressed;
    private static boolean lastSneaking;
    private static long lastPerchTap = -1000;
    private static float sentStrafe, sentForward;
    private static float sentYaw, sentPitch;
    private static ODMHookUpdatePayload.Aim sentAim;
    private static ODMFlightPhysics.State predicted = ODMFlightPhysics.State.EMPTY;
    private static ODMNetworking.Motion latestMotion, pendingMotion;
    private static HookPoint snapshotLeft, snapshotRight;
    private static final int HISTORY = 32;
    private static final PredictionFrame[] FRAMES = new PredictionFrame[HISTORY];
    private static final Cast[] casts = new Cast[2];
    private static final ODMHookUpdatePayload.Aim[] pendingLaunch = new ODMHookUpdatePayload.Aim[2];
    private static final HookPoint[] localRetractions = new HookPoint[2];
    private static final int[] requestedCast = new int[2], releasedCast = new int[2];
    private static final int[] launchSound = new int[2], retractSound = new int[2], impactSound = new int[2];
    private static final Map<InputConstants.Key, Integer> hookKeys = new HashMap<>();
    private static int heldHooks;
    private static int advancedEdges;
    private static int lockInputSequence;
    private static long lastGasTap = -1000, burstReady;
    private static Vec3 reconcile = Vec3.ZERO, lastCorrection = Vec3.ZERO, pendingVelocityError = Vec3.ZERO;
    private record PredictionFrame(long tick, int sequence, Vec3 position, Vec3 incoming, Vec3 output, Vec3 left, Vec3 right, int leftId, int rightId, double drag,
                                   ODMFlightPhysics.Input input) {}
    private record Cast(ODMFlight.Anchor anchor, Vec3 offset, Vec3 origin, long tick, int id) {
        Vec3 position() {
            return anchor.entity() == null ? anchor.point()
                    : anchor.entity().isAlive() ? anchor.entity().position().add(offset) : null;
        }
    }

    private ODMClient() {}

    private static KeyMapping key(String action, int code) {
        return new KeyMapping("key.shenronvoid." + action, InputConstants.Type.KEYSYM, code, "category.shenronvoid.odm");
    }

    public static void register(IEventBus modEventBus) {
        ODMNetworking.setLocalFlightHandlers(ODMClient::advancedTravel, ODMClient::suppressAdvancedJump);
        modEventBus.addListener(EventPriority.LOWEST, ODMClient::registerKeys);
        modEventBus.addListener(ODMClient::registerScreens);
        modEventBus.addListener(ODMClient::setup);
    }

    private static void registerKeys(RegisterKeyMappingsEvent event) {
        for (KeyMapping key : new KeyMapping[]{LEFT_HOOK, RIGHT_HOOK, COMBAT_LEFT, COMBAT_RIGHT, COMBAT_MODE, COMBAT_LOCK, COMBAT_BLOCK, RELEASE_KEY,
                RELOAD, GUARD, CHARGE, DIVE, REEL_KEY, SKILLS}) event.register(key);
    }

    private static void registerScreens(RegisterMenuScreensEvent event) {
        event.register(IceburstFurnace.MENU.get(), IceburstFurnaceScreen::new);
    }

    private static void setup(FMLClientSetupEvent event) {
        event.enqueueWork(() -> {
            ODMPlayerAnimations.register();
            CuriosRendererRegistry.register(OdmItems.HARNESS.get(), () ->
                    new OdmCurioRenderer(new ODMHarnessArmorRenderer(), OdmHarness.HARNESS_SLOT, EquipmentSlot.LEGS));
            CuriosRendererRegistry.register(OdmItems.BOOTS.get(), () ->
                    new OdmCurioRenderer(new ODMBootsArmorRenderer(), OdmHarness.BOOTS_SLOT, EquipmentSlot.FEET));
        });
        ODMGearItem.clientRendererConsumer = consumer -> consumer.accept(item(ODMTrainingRigRenderer::new));
        GasCanisterItem.clientRendererConsumer = consumer -> consumer.accept(item(GasCanisterItemRenderer::new));
        BladeItem.renderer = consumer -> consumer.accept(item(BladeItemRenderer::new));
        BladeComponentItem.renderer = consumer -> consumer.accept(item(BladeComponentItemRenderer::new));
    }

    private static GeoRenderProvider item(Supplier<BlockEntityWithoutLevelRenderer> factory) {
        return new GeoRenderProvider() {
            private BlockEntityWithoutLevelRenderer renderer;
            @Override public BlockEntityWithoutLevelRenderer getGeoItemRenderer() {
                if (renderer == null) renderer = factory.get();
                return renderer;
            }
        };
    }

    @SubscribeEvent public static void tick(ClientTickEvent.Post event) {
        Minecraft game = Minecraft.getInstance();
        updateLocalPlayer(game.player);
        if (local == null || game.level == null || game.isPaused() || game.getConnection() == null) return;
        Item gear = OdmHarness.getGear(local).getItem();
        if (gear != activeGear && activeGear != Items.AIR) {
            stopInputs();
            clearPrediction();
            RemoteHookTracker.getAllHooks().remove(local.getId());
            ODMSoundManager.stopAllSounds(local);
            TorpedoHitbox.set(local, false);
        }
        activeGear = gear;
        pruneHooks(game);
        input(game);
        ODMCombatMode.tick(game);
        if (ODMNetworking.advancedProfile()) ODMAdvancedPrediction.frameTick();
        else advanceFlight(local);
        ODMPlayerAnimations.tick(game);
        playSounds();
        ODMFlightFeel.tick(game);
        ODMUpOrbitTilt.tick(game);
        ODMTorpedoTilt.tick(game);
        ODMReleaseSpinHandler.tick(game);
        CameraShakeHandler.tick(local);
        BladeTrailClient.tick(game);
    }

    private static void input(Minecraft game) {
        if (game.screen != null || !game.isWindowActive() || !local.isAlive() || local.isSpectator()) {
            stopInputs();
            return;
        }
        if (consume(SKILLS)) {
            stopInputs();
            game.setScreen(new ODMSkillScreen());
            return;
        }
        int pressed = 0;
        if (consume(COMBAT_MODE)) ODMCombatMode.toggle(game);
        if (consume(COMBAT_LOCK)) ODMCombatMode.shiftLock();
        boolean advanced = ODMNetworking.advancedProfile();
        if (consume(RELEASE_KEY) && (advanced || legacy.releaseGuardCharge())) pressed |= RELEASE;
        if (consume(DIVE) && !advanced && legacy.torpedo()) pressed |= TORPEDO;
        boolean sneaking = game.options.keyShift.isDown();
        if (sneaking && !lastSneaking) pressed |= PERCH_TAP;
        lastSneaking = sneaking;
        ItemStack gear = OdmHarness.getGear(local);
        boolean piloting = allowed && local.level().getGameTime() >= jamUntil && OdmHarness.isGear(gear)
                && (!advanced || ODMFlight.validGrip(local, gear, 0) || ODMFlight.validGrip(local, gear, 1));
        if (piloting) {
            int held = (game.options.keyJump.isDown() ? BOOST : 0) | (game.options.keyLeft.isDown() ? ORBIT_LEFT : 0)
                    | (game.options.keyRight.isDown() ? ORBIT_RIGHT : 0) | ((advanced || legacy.reel()) && REEL_KEY.isDown() ? REEL : 0)
                    | (game.options.keyUp.isDown() ? CLIMB : 0) | (game.options.keyDown.isDown() ? BACK : 0)
                    | (advanced && DIVE.isDown() ? com.bich.shenron.odm.network.ODMHookUpdatePayload.DIVE : 0) | heldHooks;
            if (advanced && (held & BOOST) != 0 && (lastHeld & BOOST) == 0) {
                long now = local.level().getGameTime();
                pressed |= GAS_PRESS;
                if (now > lastGasTap && now - lastGasTap <= 7 && now >= burstReady && ((held | locked) & HOOK_KEYS) == 0
                        && (local.isCreative() || OdmItems.getGasFromGear(gear) > 0)) {
                    pressed |= BURST;
                    burstReady = now + ODMConfig.advancedTuning().burstCooldown();
                }
                lastGasTap = now;
            }
            suppressed &= held;
            if ((pressed & RELEASE) != 0 || locked != 0 && (pressed & PERCH_TAP) != 0) {
                suppressed |= held & HOOK_KEYS;
                long now = local.level().getGameTime();
                retractLocal(0, now);
                retractLocal(1, now);
                System.arraycopy(requestedCast, 0, releasedCast, 0, requestedCast.length);
                locked = 0;
                lastPerchTap = -1000;
            } else if ((pressed & PERCH_TAP) != 0) {
                long now = local.level().getGameTime();
                if (now - lastPerchTap <= 7) {
                    var data = RemoteHookTracker.getHookData(local.getId());
                    if (data != null) {
                        if (latched(data.left)) locked |= HOLD_LEFT;
                        if (latched(data.right)) locked |= HOLD_RIGHT;
                    }
                    lastPerchTap = -1000;
                } else {
                    lastPerchTap = now;
                }
            }
            float strafe = local.xxa, forward = local.zza;
            long tick = local.level().getGameTime();
            for (int side = 0; side < 2; side++) {
                if (pendingLaunch[side] == null || localRetractions[side].progress(tick, 0) < 1) continue;
                var pendingAim = pendingLaunch[side];
                pendingLaunch[side] = null;
                int bit = side == 0 ? HOLD_LEFT : HOLD_RIGHT;
                if ((held & ~suppressed & bit) != 0) launchLocal(gear, side, pendingAim, tick, requestedCast[side]);
            }
            var hooks = RemoteHookTracker.getHookData(local.getId());
            boolean aimingWire = (held & HOLD_LEFT) != 0 && (hooks == null || hooks.left == null)
                    || (held & HOLD_RIGHT) != 0 && (hooks == null || hooks.right == null);
            var aim = aimingWire ? ODMCombatMode.aim(local) : null;
            if (pressed != 0 || held != lastHeld
                    || advanced && (isFlying() || ((held | locked) & HOOK_KEYS) != 0)
                    || aimingWire && !java.util.Objects.equals(aim, sentAim)
                    || (hasHooks(local.getId()) || isFlying() || (held & HOOK_KEYS) != 0)
                    && (strafe != sentStrafe || forward != sentForward || local.tickCount % 4 == 0)) {
                sendFlightInput(held, pressed, strafe, forward, aim);
            }
            lastHeld = held;
        } else if (lastHeld != 0 || locked != 0 || heldHooks != 0) {
            sendFlightInput(0, RELEASE, 0, 0, null);
            hookKeys.clear();
            lastHeld = heldHooks = locked = suppressed = 0;
        }
        boolean hasBlade = local.getMainHandItem().getItem() instanceof BladeItem || local.getOffhandItem().getItem() instanceof BladeItem;
        if (consume(RELOAD) && hasBlade) PacketDistributor.sendToServer(new BladeReloadPayload());
        boolean guardPressed = legacy.releaseGuardCharge() && GUARD.isDown()
                || (ODMCombatMode.enabled() ? COMBAT_BLOCK.isDown() : game.options.keyUse.isDown() && canGuardWithUse(game));
        if (!guardPressed) guardLocked = false;
        boolean thrusting = game.options.keyJump.isDown() && (hookLatched(0) || hookLatched(1));
        guarding = !guardLocked && guardPressed && BladeItem.isLoaded(local.getMainHandItem())
                && local.level().getGameTime() >= guardCooldownUntil && !thrusting
                && !local.isShiftKeyDown() && !local.isUsingItem()
                && ODMAnimationHandler.currentSlash(local) == null;
        if (guarding != wasGuarding || guarding && local.tickCount % 5 == 0) {
            PacketDistributor.sendToServer(new BladeBlockPayload(guarding));
            wasGuarding = guarding;
        }
        boolean charging = chargedAttacks && canAttackWithGrips(local) && !local.isShiftKeyDown() && !local.isUsingItem()
                && (game.options.keyAttack.isDown() || legacy.releaseGuardCharge() && CHARGE.isDown()) && !guarding;
        if (charging != wasCharging) {
            if (charging) PacketDistributor.sendToServer(new BladeChargePayload(1));
            else if (guarding || !canAttackWithGrips(local)) PacketDistributor.sendToServer(new BladeChargePayload(0));
            else PacketDistributor.sendToServer(new BladeAOEPayload(0, 1));
            wasCharging = charging;
        }
    }

    private static boolean canAttackWithGrips(LocalPlayer player) {
        return BladeItem.isLoaded(player.getMainHandItem())
                || (player.getMainHandItem().isEmpty() || player.getMainHandItem().getItem() instanceof BladeItem)
                && BladeItem.isLoaded(player.getOffhandItem());
    }

    private static boolean canGuardWithUse(Minecraft game) {
        var off = game.player.getOffhandItem();
        if (!off.isEmpty() && !(off.getItem() instanceof BladeItem)) return false;
        if (game.hitResult == null || game.hitResult.getType() == HitResult.Type.MISS) return true;
        if (game.hitResult instanceof BlockHitResult hit) {
            var state = game.player.level().getBlockState(hit.getBlockPos());
            var block = state.getBlock();
            return !state.hasBlockEntity() && !(block instanceof DoorBlock || block instanceof TrapDoorBlock
                    || block instanceof FenceGateBlock || block instanceof LeverBlock || block instanceof ButtonBlock);
        }
        return false;
    }

    private static void warnGas(String message, int ticks) {
        gasWarning = Component.translatable("odm.shenronvoid." + message);
        gasWarningUntil = local.level().getGameTime() + ticks;
    }

    @SubscribeEvent
    public static void hookKey(InputEvent.Key event) {
        hookInput(InputConstants.getKey(event.getKey(), event.getScanCode()), event.getAction());
    }

    @SubscribeEvent
    public static void hookMouse(InputEvent.MouseButton.Post event) {
        hookInput(InputConstants.Type.MOUSE.getOrCreate(event.getButton()), event.getAction());
    }

    private static void hookInput(InputConstants.Key key, int action) {
        var game = Minecraft.getInstance();
        if (action == GLFW.GLFW_REPEAT) {
            if (hookKeys.containsKey(key)) consumeCuriosClick(game, key);
            return;
        }
        if (action != GLFW.GLFW_PRESS && action != GLFW.GLFW_RELEASE) return;
        updateLocalPlayer(game.player);
        if (local == null || game.level == null || game.getConnection() == null) return;
        var gear = OdmHarness.getGear(local);
        if (action == GLFW.GLFW_PRESS) {
            if (!allowed || game.screen != null || game.getOverlay() != null || !local.isAlive()
                    || !ODMConfig.SPEC.isLoaded() || local.isSpectator() || !OdmHarness.isGear(gear)
                    || local.level().getGameTime() < jamUntil || hookKeys.containsKey(key)) return;
            boolean combat = ODMCombatMode.enabled();
            int sides = 0;
            if (LEFT_HOOK.isActiveAndMatches(key) || combat && COMBAT_LEFT.isActiveAndMatches(key)) sides |= HOLD_LEFT;
            if (RIGHT_HOOK.isActiveAndMatches(key) || combat && COMBAT_RIGHT.isActiveAndMatches(key)) sides |= HOLD_RIGHT;
            if (sides == 0) return;
            for (int side = 0; side < 2; side++) {
                int bit = side == 0 ? HOLD_LEFT : HOLD_RIGHT;
                if ((sides & bit) == 0 || ODMFlight.validGrip(local, gear, side)) continue;
                boolean main = (local.getMainArm() == net.minecraft.world.entity.HumanoidArm.RIGHT) == (side == 1);
                warnGas(main ? "no_grip_main" : "no_grip_off", 20);
            }
            consumeCuriosClick(game, key);
            hookKeys.put(key, sides);
        } else if (hookKeys.remove(key) == null) {
            return;
        }

        int previous = heldHooks;
        heldHooks = 0;
        for (int sides : hookKeys.values()) heldHooks |= sides;
        int edges = previous ^ heldHooks;
        if (edges == 0) return;
        int down = edges & heldHooks;
        int buttons = ((down & HOLD_LEFT) != 0 ? LEFT : 0) | ((down & HOLD_RIGHT) != 0 ? RIGHT : 0);
        long tick = local.level().getGameTime();
        boolean unlock = locked != 0 && down != 0;
        var aim = down == 0 ? null : ODMCombatMode.aim(local);
        if (down != 0 && aim == null) aim = new ODMHookUpdatePayload.Aim(Vec3.ZERO, local.getLookAngle());
        int nextId = sequence + 1;
        for (int side = 0; side < 2; side++) {
            int bit = side == 0 ? HOLD_LEFT : HOLD_RIGHT;
            if (unlock || ((edges & ~down & bit) != 0 && (locked & bit) == 0)) {
                retractLocal(side, tick);
                releasedCast[side] = requestedCast[side];
            }
            if ((down & bit) != 0) {
                requestedCast[side] = nextId;
                if (unlock) releasedCast[side] = nextId;
                else launchLocal(gear, side, aim, tick, nextId);
            }
        }
        suppressed &= heldHooks;
        if (unlock) {
            locked = 0;
            suppressed |= heldHooks;
            lastPerchTap = -1000;
        }
        if (down != 0) {
            // A mouse turn can happen between movement ticks. The server validates the cast
            // against this rotation through the same packet used for normal player movement.
            game.getConnection().send(new ServerboundMovePlayerPacket.Rot(local.getYRot(), local.getXRot(), local.onGround()));
        }
        lastHeld = (lastHeld & ~HOOK_KEYS) | heldHooks;
        if (game.options.keyJump.isDown()) lastHeld |= BOOST;
        else lastHeld &= ~BOOST;
        sendFlightInput(lastHeld, buttons, local.xxa, local.zza, aim);
    }

    private static void consumeCuriosClick(Minecraft game, InputConstants.Key key) {
        // Curios consumes queued clicks regardless of conflict context. Drain the matching
        // click after vanilla dispatch, including keyboard repeats while ODM owns the key.
        for (var mapping : game.options.keyMappings) {
            if ("key.curios.open.desc".equals(mapping.getName()) && mapping.isActiveAndMatches(key)) consume(mapping);
        }
    }

    private static void launchLocal(ItemStack gear, int side, ODMHookUpdatePayload.Aim aim, long tick, int id) {
        if (!local.isCreative() && OdmItems.getGasFromGear(gear) <= 0) {
            warnGas("out_of_gas", 30);
            return;
        }
        if (!ODMFlight.validGrip(local, gear, side)) return;
        if (localRetractions[side] != null && localRetractions[side].progress(tick, 0) < 1) {
            pendingLaunch[side] = aim;
            return;
        }
        localRetractions[side] = null;
        var anchor = ODMFlight.findAnchor(local, gear, aim, ODMConfig.GRASS.get());
        if (anchor == null) return;
        var offset = anchor.entity() == null ? Vec3.ZERO : anchor.point().subtract(anchor.entity().position());
        casts[side] = new Cast(anchor, offset, ODMFlight.origin(local, side), tick, id);
        hookShoot(local, side, id);
    }

    private static void retractLocal(int side, long tick) {
        pendingLaunch[side] = null;
        var data = RemoteHookTracker.getHookData(local.getId());
        var point = displayHook(side, data == null ? null : side == 0 ? data.left : data.right, tick);
        casts[side] = null;
        if (point == null || point.isRetracting) return;
        Vec3 origin = ODMFlight.origin(local, side);
        Vec3 head = point.head(origin, tick, Minecraft.getInstance().getTimer().getGameTimeDeltaPartialTick(false));
        localRetractions[side] = new HookPoint(new ODMHookSyncPayload.Wire(Phase.RETRACTING,
                point.castId(), 0, head, origin, ODMHookSyncPayload.RETRACT_TICKS, point.wraps(), 0, 0, Vec3.ZERO), null, tick);
        hookRetract(local, side, point.castId());
    }

    private static void stopInputs() {
        if (lastHeld != 0 || locked != 0) {
            long tick = local.level().getGameTime();
            retractLocal(0, tick);
            retractLocal(1, tick);
            System.arraycopy(requestedCast, 0, releasedCast, 0, requestedCast.length);
            sendFlightInput(0, locked != 0 ? RELEASE : 0, 0, 0, null);
        }
        heldHooks = locked = suppressed = 0;
        hookKeys.clear();
        if (wasGuarding) PacketDistributor.sendToServer(new BladeBlockPayload(false));
        if (wasCharging) PacketDistributor.sendToServer(new BladeChargePayload(0));
        lastHeld = 0;
        lastSneaking = false;
        wasGuarding = wasCharging = guarding = guardLocked = false;
    }

    private static void sendFlightInput(int held, int pressed, float strafe, float forward, ODMHookUpdatePayload.Aim aim) {
        advancedEdges |= pressed & (GAS_PRESS | BURST);
        sentYaw = local.getYRot();
        sentPitch = local.getXRot();
        if ((pressed & (LEFT | RIGHT | RELEASE | PERCH_TAP)) != 0) lockInputSequence = sequence + 1;
        PacketDistributor.sendToServer(new ODMHookUpdatePayload(held, pressed, ++sequence, strafe, forward, aim,
                Math.max(0, local.tickCount), lastHeld & ~held, sentYaw, sentPitch));
        sentStrafe = strafe;
        sentForward = forward;
        sentAim = aim;
    }

    private static boolean consume(KeyMapping key) {
        boolean pressed = key.consumeClick();
        while (key.consumeClick()) { /* Collapse repeated edges in the same tick. */ }
        return pressed;
    }

    private static void pruneHooks(Minecraft game) {
        long now = game.level.getGameTime();
        RemoteHookTracker.getAllHooks().entrySet().removeIf(entry -> game.level.getEntity(entry.getKey()) == null
                || now - entry.getValue().lastSyncTick > 14);
        for (var entry : RemoteHookTracker.getAllHooks().entrySet()) {
            var data = entry.getValue();
            var player = game.level.getEntity(entry.getKey());
            if (player == null) continue;
            var movement = player.position().subtract(player.xo, player.yo, player.zo);
            Vec3 bend = data.leftActive || data.rightActive ? ODMFlight.cap(movement.scale(-0.33), 0.45) : Vec3.ZERO;
            data.previousBend = data.bend;
            data.bend = data.bend.lerp(bend, 0.15);
        }
        var present = new java.util.HashSet<UUID>();
        for (var player : game.level.players()) present.add(player.getUUID());
        TORPEDOED_AT.keySet().retainAll(present);
        ODMAnimationHandler.prune(present);
    }

    private static boolean hasHooks(int id) {
        var hooks = RemoteHookTracker.getHookData(id);
        return hooks != null && (hooks.leftActive || hooks.rightActive);
    }

    static void hooks(ODMHookSyncPayload packet) {
        var game = Minecraft.getInstance();
        updateLocalPlayer(game.player);
        if (ODMNetworking.advancedProfile() && local != null && packet.playerId() == local.getId()
                && packet.acknowledgedInput() >= lockInputSequence) {
            locked = packet.perching() ? (packet.left().phase() == Phase.LATCHED ? HOLD_LEFT : 0)
                    | (packet.right().phase() == Phase.LATCHED ? HOLD_RIGHT : 0) : 0;
        }
        var previous = RemoteHookTracker.getHookData(packet.playerId());
        if (local != null && game.level != null && game.level.getEntity(packet.playerId()) instanceof net.minecraft.world.entity.player.Player player) {
            receiveWire(player, 0, packet.left(), previous == null ? null : previous.left, packet.acknowledgedInput());
            receiveWire(player, 1, packet.right(), previous == null ? null : previous.right, packet.acknowledgedInput());
        }
        RemoteHookTracker.updateFromPayload(packet);
    }

    private static void receiveWire(net.minecraft.world.entity.player.Player player, int side, ODMHookSyncPayload.Wire wire,
                                    HookPoint previous, int ack) {
        Phase phase = wire.phase();
        boolean refired = phase == Phase.EXTENDING && previous != null && previous.isRetracting
                && previous.castId() == wire.castId();
        if (player == local) {
            // A destroyed anchor can be fired again by the same held input once it has retracted.
            if (refired && wire.castId() > releasedCast[side]) {
                launchSound[side] = impactSound[side] = retractSound[side] = -1;
            }
            if (phase == Phase.IDLE) {
                if (casts[side] != null && ack >= casts[side].id) casts[side] = null;
                // A retraction has a locally timed visible tail even if the server finishes early.
                return;
            }
            if (wire.castId() < requestedCast[side]) return;
            if (phase != Phase.RETRACTING && wire.castId() <= releasedCast[side]) return;
            pendingLaunch[side] = null;
            if (phase == Phase.RETRACTING) {
                casts[side] = null;
            } else if (phase == Phase.EXTENDING || ((lastHeld | locked) & (side == 0 ? HOLD_LEFT : HOLD_RIGHT)) != 0) {
                if (localRetractions[side] == null || wire.castId() > localRetractions[side].castId()) {
                    localRetractions[side] = null;
                }
                hookShoot(player, side, wire.castId());
            }
        }
        if (phase == Phase.IDLE
                || previous != null && previous.castId() == wire.castId() && previous.phase() == phase) return;
        if ((phase == Phase.EXTENDING || phase == Phase.LATCHED)
                && (previous == null || previous.castId() != wire.castId() || refired)) hookShoot(player, side, wire.castId());
        if (phase == Phase.LATCHED) {
            if (player == local && (localRetractions[side] != null || impactSound[side] == wire.castId())) return;
            if (player == local) impactSound[side] = wire.castId();
            ODMFlightFeel.hookImpact(Minecraft.getInstance(), wire.anchor(), wire.origin(), ODMTickHandler.getRemoteODMPitch(player));
        } else if (phase == Phase.RETRACTING && (previous != null || player == local)) {
            hookRetract(player, side, wire.castId());
        }
    }

    private static void hookShoot(net.minecraft.world.entity.player.Player player, int side, int id) {
        if (player == local && launchSound[side] == id) return;
        if (player == local) launchSound[side] = id;
        boolean apg = OdmItems.isAPG(OdmHarness.getGear(player).getItem());
        float pitch = ODMTickHandler.getRemoteODMPitch(player);
        playHookSound(player, SoundEvents.LEVER_CLICK, 0.1F, pitch);
        playHookSound(player, OdmItems.sound(apg ? "hook_shoot_apg" : side == 0 ? "hook_shoot_1" : "hook_shoot_2"),
                apg ? 0.15F : 0.3F, apg ? 0.95F : pitch);
    }

    private static void hookRetract(net.minecraft.world.entity.player.Player player, int side, int id) {
        if (player == local && retractSound[side] == id) return;
        if (player == local) retractSound[side] = id;
        playHookSound(player, OdmItems.sound("hook_retract"), 0.55F, ODMTickHandler.getRemoteODMPitch(player));
    }

    private static void playHookSound(net.minecraft.world.entity.player.Player player, net.minecraft.sounds.SoundEvent sound,
                                      float volume, float pitch) {
        if (!ODMConfig.FLIGHT_AUDIO.get()) return;
        if (player == local) ODMSoundManager.playLocalOneShot(sound, volume, pitch);
        else if (player.distanceToSqr(local) <= 64 * 64)
            player.level().playLocalSound(player.getX(), player.getY(), player.getZ(), sound, SoundSource.PLAYERS, volume, pitch, false);
    }

    private static void playSounds() {
        if (!ODMConfig.FLIGHT_AUDIO.get()) {
            ODMSoundManager.stopAllSounds(local);
            ODMSoundManager.clearAllRemoteSounds();
            return;
        }
        float pressure = predictedPressure();
        if (pressure > 0.10F) ODMSoundManager.playGasBoostSound(local, pressure);
        else ODMSoundManager.stopGasBoostSound(local);
        if ((hookLatched(0) || hookLatched(1) || ODMNetworking.advancedProfile() && isFlying()) && !local.onGround())
            ODMSoundManager.playFlightSound(local, ODMTickHandler.getRemoteODMPitch(local));
        else ODMSoundManager.stopFlightSound(local);
        ODMSoundManager.tickRemoteSounds();
    }

    static float predictedPressure() {
        if (ODMNetworking.advancedProfile()) return (float) ODMAdvancedPrediction.state().pressure();
        return (lastHeld & BOOST) != 0 && (hookLatched(0) || hookLatched(1)) ? (float) predicted.boost() : 0;
    }


    static void motion(ODMNetworking.Motion packet) {
        LocalPlayer player = Minecraft.getInstance().player;
        if (player == null || packet.entity() != player.getId()) return;
        updateLocalPlayer(player);
        if (packet.advanced() != null) {
            if (packet.closed()) {
                suppressed |= lastHeld & HOOK_KEYS;
                locked = 0;
                clearPrediction();
            }
            var hooks = RemoteHookTracker.getHookData(player.getId());
            ODMAdvancedPrediction.motion(packet, hooks == null ? null : hooks.left, hooks == null ? null : hooks.right);
            torpedo(new ODMNetworking.Torpedo(packet.entity(), packet.torpedo()));
            return;
        }
        if (latestMotion != null && packet.tick() < latestMotion.tick()) return;
        if (packet.closed() && packet.sequence() < sequence) return;
        if (packet.closed()) {
            suppressed |= lastHeld & HOOK_KEYS;
            locked = 0;
            clearPrediction();
        }
        latestMotion = pendingMotion = packet;
        var wires = RemoteHookTracker.getHookData(player.getId());
        snapshotLeft = wires == null ? null : wires.left;
        snapshotRight = wires == null ? null : wires.right;
        motionLease = HISTORY;
        torpedo(new ODMNetworking.Torpedo(packet.entity(), packet.torpedo()));
    }

    private static boolean suppressAdvancedJump(net.minecraft.world.entity.player.Player player) {
        return player == local && (hookLatched(0) || hookLatched(1)
                || ODMAdvancedPrediction.state().burst() > 0 || (advancedEdges & BURST) != 0);
    }

    private static boolean advancedTravel(net.minecraft.world.entity.player.Player player) {
        if (player != local) return false;
        ItemStack gear = OdmHarness.getGear(local);
        if (!allowed || !OdmHarness.isGear(gear) || !local.isAlive() || local.isSpectator() || local.isPassenger()
                || local.isInWaterOrBubble() || local.isInLava() || local.getAbilities().flying || local.isFallFlying()
                || local.level().getGameTime() < jamUntil) {
            clearPrediction();
            TorpedoHitbox.set(local, false);
            return false;
        }
        long tick = local.level().getGameTime();
        var data = RemoteHookTracker.getHookData(local.getId());
        int grips = (lastHeld | locked) & ~suppressed;
        HookPoint left = flightHook(0, (grips & HOLD_LEFT) != 0, data == null ? null : data.left, tick);
        HookPoint right = flightHook(1, (grips & HOLD_RIGHT) != 0, data == null ? null : data.right, tick);
        int edges = advancedEdges;
        advancedEdges = 0;
        return ODMAdvancedPrediction.travel(local, gear, lastHeld, edges, sequence, sentYaw, sentPitch,
                predictedGeometry(left, 0), predictedGeometry(right, 1), ODMConfig.TORPEDO_SKILL.get() && ODMSkillScreen.torpedoSkill());
    }

    private static ODMAdvancedPhysics.Anchor predictedGeometry(HookPoint hook, int side) {
        if (hook == null) return null;
        var anchor = hook.geometry(local.level().getGameTime());
        var attachment = ODMAdvancedPhysics.attachment(local.position(), sentYaw, side);
        var route = ODMAdvancedWorld.route(local, anchor.point(), attachment, anchor.wraps());
        return route == null ? null : new ODMAdvancedPhysics.Anchor(anchor.castId(), anchor.point(), anchor.previous(), route);
    }

    private static void advanceFlight(LocalPlayer player) {
        if (!isFlying() && ((lastHeld | locked) & HOOK_KEYS) == 0 && pendingMotion == null) {
            if (player.onGround() && predicted.boost() != 0) predicted = predicted.grounded();
            return;
        }
        ItemStack gear = OdmHarness.getGear(player);
        if (!allowed || !ODMConfig.SPEC.isLoaded() || !OdmHarness.isGear(gear) || !player.isAlive() || player.isSpectator() || player.isPassenger()
                || player.isInWaterOrBubble() || player.isInLava() || player.getAbilities().flying || player.isFallFlying()) {
            clearPrediction();
            return;
        }
        long tick = player.level().getGameTime();
        applySnapshot(tick);
        if (motionLease > 0) motionLease--;
        if (predictedGas < 0 || !isFlying() && pendingMotion == null) predictedGas = OdmItems.getGasFromGear(gear);
        var data = RemoteHookTracker.getHookData(player.getId());
        if (latestMotion != null && motionLease == 0) data = null;
        int grips = (lastHeld | locked) & ~suppressed;
        boolean fueled = (player.isCreative() || predictedGas > 0) && tick >= jamUntil;
        HookPoint left = flightHook(0, fueled && (grips & HOLD_LEFT) != 0, data == null ? null : data.left, tick);
        HookPoint right = flightHook(1, fueled && (grips & HOLD_RIGHT) != 0, data == null ? null : data.right, tick);
        var input = new ODMFlightPhysics.Input(lastHeld, player.xxa, player.zza, player.getYRot(), player.isSprinting(),
                player.onGround(), RealisticODM.isEnabled(), OdmItems.isAPG(gear.getItem()), player.isCreative());
        double drag = player.onGround() ? player.getBlockStateOn().getBlock().getFriction() * 0.91F : 0.91F;
        Vec3 carried = lastCorrection.multiply(player.horizontalCollision ? 0 : drag,
                player.verticalCollision ? 0 : 0.98F, player.horizontalCollision ? 0 : drag);
        Vec3 incoming = player.getDeltaMovement().subtract(carried).add(damped(pendingVelocityError, drag));
        pendingVelocityError = Vec3.ZERO;
        Vec3 leftAnchor = left == null ? null : left.anchor(), rightAnchor = right == null ? null : right.anchor();
        var step = ODMFlightPhysics.step(predicted, player.position(), incoming, leftAnchor, rightAnchor, input, predictedGas, ODMConfig.get());
        FRAMES[Math.floorMod(tick, HISTORY)] = new PredictionFrame(tick, sequence, player.position(), incoming,
                step.velocity(), leftAnchor, rightAnchor, left == null ? 0 : left.castId(),
                right == null ? 0 : right.castId(), drag, input);
        predicted = step.state();
        predictedGas -= step.gasUsed();
        if (step.exhausted()) warnGas("out_of_gas", 30);
        boolean controls = !step.exhausted() && (left != null || right != null) || predicted.coasting(ODMConfig.get());
        if (controls || isFlying()) {
            lastCorrection = ODMFlight.cap(reconcile.scale(0.25), 0.35);
            reconcile = reconcile.subtract(lastCorrection);
            player.setDeltaMovement(step.velocity().add(lastCorrection));
            player.resetFallDistance();
        } else {
            lastCorrection = reconcile = Vec3.ZERO;
        }
        ODMNetworking.setLocalPilot(controls ? player : null);
    }

    private static Vec3 damped(Vec3 error, double horizontal) {
        return error.multiply(horizontal, 0.98F, horizontal);
    }

    private static void applySnapshot(long now) {
        ODMNetworking.Motion packet = pendingMotion;
        if (packet == null || packet.tick() >= now) return;
        pendingMotion = null;
        PredictionFrame prior = FRAMES[Math.floorMod(packet.tick(), HISTORY)];
        Vec3 velocityError = Vec3.ZERO;
        if (prior != null && prior.tick == packet.tick() && prior.sequence == packet.sequence()) {
            Vec3 error = packet.position().subtract(prior.position);
            if (error.lengthSqr() > 0.01) reconcile = error;
            velocityError = packet.controlling() ? ODMFlight.cap(packet.velocity().subtract(prior.output), 0.35) : Vec3.ZERO;
        }
        if (now - packet.tick() > HISTORY) return;
        predicted = packet.physics();
        predictedGas = packet.gas();
        for (long tick = packet.tick() + 1; tick < now; tick++) {
            PredictionFrame frame = FRAMES[Math.floorMod(tick, HISTORY)];
            if (frame == null || frame.tick != tick) continue;
            Vec3 left = replayAnchor(frame, frame.left, frame.leftId, snapshotLeft, packet.sequence());
            Vec3 right = replayAnchor(frame, frame.right, frame.rightId, snapshotRight, packet.sequence());
            var step = ODMFlightPhysics.step(predicted, frame.position, frame.incoming.add(damped(velocityError, frame.drag)),
                    left, right, frame.input, predictedGas, ODMConfig.get());
            predicted = step.state();
            predictedGas -= step.gasUsed();
            velocityError = ODMFlight.cap(step.velocity().subtract(frame.output), 0.35);
        }
        pendingVelocityError = velocityError;
    }

    private static Vec3 replayAnchor(PredictionFrame frame, Vec3 recorded, int castId, HookPoint wire, int acceptedSequence) {
        // Preserve newer input and releases, but replace speculative geometry already addressed by the server.
        if (recorded == null || frame.sequence > acceptedSequence) return recorded;
        if (wire == null || wire.isRetracting && wire.castId() == castId) return null;
        if (wire.castId() != castId || wire.isExtending) return recorded;
        if (recorded.distanceToSqr(wire.anchor()) < 1.0e-8) return recorded;
        // Correct a stationary misprediction. A moving target retains its tick-specific sample
        // when newer input is being replayed, and subsequent ticks use the server wire directly.
        double range = ODMFlight.hookRange(OdmHarness.getGear(local));
        Vec3 eye = frame.position.add(0, local.getEyeHeight(), 0);
        return eye.distanceToSqr(wire.anchor()) <= range * range ? wire.anchor() : null;
    }

    private static boolean latched(HookPoint point) {
        return point != null && point.phase() == Phase.LATCHED;
    }

    private static HookPoint flightHook(int side, boolean held, HookPoint authoritative, long tick) {
        if (!held || !ODMFlight.validGrip(local, OdmHarness.getGear(local), side)) return null;
        var visible = displayHook(side, authoritative, tick);
        return latched(visible) ? visible : null;
    }

    private static boolean validCast(LocalPlayer player, ItemStack gear, Cast cast, Vec3 point, long tick) {
        if (cast == null || point == null || tick - cast.tick >= HISTORY || !ODMFlight.withinRange(player, gear, point)) return false;
        if (cast.anchor.entity() != null) return ODMFlight.validTarget(player, cast.anchor.entity());
        var block = cast.anchor.block();
        return ODMFlight.loaded(player, block) && !player.level().isEmptyBlock(block)
                && ODMFlight.allowedBlock(player.level().getBlockState(block).getBlock(), ODMConfig.GRASS.get());
    }

    static HookPoint displayHook(int side, HookPoint authoritative, long tick) {
        if (local == null) return authoritative;
        if (!ODMConfig.SPEC.isLoaded()) return null;
        var gear = OdmHarness.getGear(local);
        HookPoint retract = localRetractions[side];
        if (retract != null && (authoritative == null || authoritative.castId() <= retract.castId())) {
            // Keep the local clock through a delayed acknowledgement. Never revive a released wire.
            return retract.progress(tick, 0) < 1 ? retract : null;
        }
        if (authoritative != null && (authoritative.castId() < requestedCast[side]
                || !authoritative.isRetracting && authoritative.castId() <= releasedCast[side])) authoritative = null;
        if (authoritative != null && (authoritative.isRetracting || latched(authoritative))) {
            return authoritative.isRetracting || ODMFlight.withinRange(local, gear, authoritative.anchor())
                    ? authoritative : null;
        }
        Cast cast = casts[side];
        Vec3 point = authoritative != null ? authoritative.anchor() : cast == null ? null : cast.position();
        if (!validCast(local, gear, cast, point, tick)) {
            return authoritative != null && ODMFlight.withinRange(local, gear, authoritative.anchor()) ? authoritative : null;
        }
        int elapsed = (int) Math.max(0, tick - cast.tick());
        int duration = ODMConfig.flightTicks(cast.origin.distanceTo(cast.anchor.point()));
        Phase phase = elapsed >= duration ? Phase.LATCHED : Phase.EXTENDING;
        var wire = new ODMHookSyncPayload.Wire(phase, cast.id, elapsed, point, cast.origin, duration,
                java.util.List.of(), 0, 0, cast.anchor.entity() == null ? Vec3.ZERO : cast.anchor.entity().getDeltaMovement());
        return new HookPoint(wire, null, tick);
    }

    static int heldFlightInput() { return lastHeld; }

    static boolean hookLatched(int side) {
        if (local == null) return false;
        int grip = side == 0 ? HOLD_LEFT : HOLD_RIGHT;
        if (((lastHeld | locked) & ~suppressed & grip) == 0) return false;
        var data = RemoteHookTracker.getHookData(local.getId());
        HookPoint point = data == null ? null : side == 0 ? data.left : data.right;
        return latched(displayHook(side, point, local.level().getGameTime()));
    }

    private static void clearPrediction() {
        ODMAdvancedPrediction.clear();
        advancedEdges = 0;
        predicted = ODMFlightPhysics.State.EMPTY;
        latestMotion = pendingMotion = null;
        snapshotLeft = snapshotRight = null;
        predictedGas = -1;
        java.util.Arrays.fill(casts, null);
        java.util.Arrays.fill(pendingLaunch, null);
        java.util.Arrays.fill(localRetractions, null);
        java.util.Arrays.fill(FRAMES, null);
        reconcile = lastCorrection = pendingVelocityError = Vec3.ZERO;
        ODMNetworking.setLocalPilot(null);
    }

    static void torpedo(ODMNetworking.Torpedo packet) {
        Minecraft game = Minecraft.getInstance();
        if (game.level != null && game.level.getEntity(packet.entity()) instanceof net.minecraft.world.entity.player.Player player) {
            TorpedoHitbox.set(player, packet.active());
            if (packet.active()) TORPEDOED_AT.put(player.getUUID(), player.level().getGameTime());
        }
    }

    static long ticksSinceTorpedo(net.minecraft.world.entity.player.Player player) {
        return player.level().getGameTime() - TORPEDOED_AT.getOrDefault(player.getUUID(), -1000L);
    }

    static boolean isFlying() { return local != null && ODMNetworking.controlsLocalTravel(local); }
    static void allow(boolean value) { allowed = value; }
    static void guardBroken() {
        guardLocked = true;
        guarding = false;
        if (local == null) return;
        guardCooldownUntil = local.level().getGameTime() + 60;
        for (int i = 0; i < 12; i++) {
            double x = (local.getRandom().nextDouble() - 0.5) * 0.8;
            double y = local.getRandom().nextDouble() * 1.2 + 0.2;
            double z = (local.getRandom().nextDouble() - 0.5) * 0.8;
            local.level().addParticle(ParticleTypes.CRIT, local.getX() + x, local.getY() + y, local.getZ() + z, x * 0.5, 0.1, z * 0.5);
        }
    }
    static void legacyControls(ODMNetworking.LegacyControls value) { legacy = value; }
    static boolean realisticResources() { return legacy.realisticResources(); }
    static boolean aiming() { return wasCharging || guarding; }
    static boolean isGuarding() { return guarding; }
    static void jam(ODMJamPayload packet) {
        if (local == null) return;
        jamUntil = local.level().getGameTime() + Math.clamp(packet.durationMs() / 50, 0, 1200);
        if (packet.releaseHooks()) {
            suppressed |= lastHeld & HOOK_KEYS;
            locked = 0;
            java.util.Arrays.fill(casts, null);
            ODMSoundManager.playLocalOneShot(SoundEvents.LEVER_CLICK, .6F,
                    ODMTickHandler.getRemoteODMPitch(local));
        }
    }
    static void reverse(UUID player, boolean value) { if (value) REVERSED.put(player, true); else REVERSED.remove(player); }
    static boolean isReversed(UUID player) {
        return local != null && player.equals(local.getUUID()) ? ODMSkillScreen.reverseGrip() : REVERSED.getOrDefault(player, false);
    }

    static void bladeSwing(int id, BladeAnimSyncPayload.Slash action) {
        Minecraft game = Minecraft.getInstance();
        if (game.level == null || !(game.level.getEntity(id) instanceof LivingEntity entity)) return;
        ODMAnimationHandler.swing(entity, action);
        if (entity == game.player && action.ticks() > 0 && !action.holdingCharge()) CameraShakeHandler.swingDip();
    }

    public static float bladeSwingProgress(LocalPlayer player, InteractionHand hand, float partialTick, float vanilla) {
        return ODMAnimationHandler.firstPersonProgress(player, hand, partialTick, vanilla);
    }

    @SubscribeEvent
    public static void bladeAirInput(net.neoforged.neoforge.client.event.InputEvent.InteractionKeyMappingTriggered event) {
        var game = Minecraft.getInstance();
        if (!event.isAttack() || game.player == null || game.player.isSpectator() || game.player.isShiftKeyDown()
                || game.getConnection() == null
                || game.hitResult == null || !canAttackWithGrips(game.player)) return;
        if (chargedAttacks || guarding) {
            event.setCanceled(true);
            event.setSwingHand(false);
            return;
        }
        event.setCanceled(true);
        event.setSwingHand(false);
        PacketDistributor.sendToServer(BladeAirSwingPayload.INSTANCE);
    }

    @SubscribeEvent public static void renderWorld(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES) return;
        HookLineRenderer.renderHookLines(event);
        BladeTrailClient.render(event);
    }

    @SubscribeEvent public static void renderHud(RenderGuiEvent.Post event) {
        if (local == null || Minecraft.getInstance().options.hideGui) return;
        var gear = OdmHarness.getGear(local);
        if (!allowed || !ODMConfig.SPEC.isLoaded() || !OdmHarness.isGear(gear)) return;
        int max = OdmItems.getMaxGasForGear(gear);
        int flightGas = ODMNetworking.advancedProfile() ? ODMAdvancedPrediction.gas() : predictedGas;
        int amount = local.isCreative() ? max : isFlying() && flightGas >= 0 ? flightGas : OdmItems.getGasFromGear(gear);
        var graphics = event.getGuiGraphics();
        int x = graphics.guiWidth() / 2 - 91;
        int y = graphics.guiHeight() - (local.isCreative() ? 31 : local.getArmorValue() > 0 ? 57 : 47);
        var font = Minecraft.getInstance().font;
        long tick = local.level().getGameTime();
        if (gasWarning != null && tick < gasWarningUntil) {
            graphics.drawCenteredString(font, gasWarning, graphics.guiWidth() / 2, y, 0xFF5577);
            return;
        }
        graphics.fill(x, y, x + 72, y + 5, 0x99333333);
        graphics.fill(x, y, x + Math.round(72 * (float) Math.clamp(amount, 0, max) / max), y + 5, 0xFFD9BC8A);
        graphics.blitSprite(OdmItems.id("hud/gashudicon"), x + 74, y - 2, 7, 10);
        var data = RemoteHookTracker.getHookData(local.getId());
        if (displayHook(0, data == null ? null : data.left, tick) != null) graphics.drawString(font, "⋘", x - 10, y - 1, 0xFFFFFF, true);
        if (displayHook(1, data == null ? null : data.right, tick) != null) graphics.drawString(font, "⋙", x + 85, y - 1, 0xFFFFFF, true);
    }

    @SubscribeEvent public static void loggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
        reset();
        ODMSkillScreen.reset();
        legacy = new ODMNetworking.LegacyControls(false, false, false, false);
    }

    private static void updateLocalPlayer(LocalPlayer player) {
        if (local != player || player != null && localLevel != player.level()) {
            reset();
            local = player;
            localLevel = player == null ? null : player.level();
        }
    }

    private static void reset() {
        if (local != null) ODMSoundManager.stopAllSounds(local);
        local = null;
        localLevel = null;
        activeGear = Items.AIR;
        hookKeys.clear();
        heldHooks = 0;
        java.util.Arrays.fill(requestedCast, 0);
        java.util.Arrays.fill(releasedCast, 0);
        java.util.Arrays.fill(launchSound, -1);
        java.util.Arrays.fill(retractSound, -1);
        java.util.Arrays.fill(impactSound, -1);
        ODMSoundManager.clearAllRemoteSounds();
        ODMCombatMode.reset();
        ODMFlightFeel.reset();
        CameraShakeHandler.reset();
        ODMUpOrbitTilt.clear();
        ODMTorpedoTilt.clear();
        ODMReleaseSpinHandler.clear();
        RemoteHookTracker.clear();
        TorpedoHitbox.clearClient();
        PrototypeOdmArms.clear();
        BladeTrailClient.clear();
        ODMAnimationHandler.clear();
        ODMPlayerAnimations.clear();
        REVERSED.clear();
        TORPEDOED_AT.clear();
        ODMNetworking.setLocalPilot(null);
        motionLease = lastHeld = sequence = locked = suppressed = 0;
        lockInputSequence = 0;
        lastSneaking = false;
        jamUntil = 0;
        gasWarning = null;
        gasWarningUntil = guardCooldownUntil = 0;
        lastPerchTap = -1000;
        lastGasTap = -1000;
        burstReady = 0;
        sentStrafe = sentForward = 0;
        sentYaw = sentPitch = 0;
        sentAim = null;
        clearPrediction();
        wasCharging = wasGuarding = guarding = guardLocked = false;
    }
}

