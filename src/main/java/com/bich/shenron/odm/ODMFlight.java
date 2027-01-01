package com.bich.shenron.odm;

import com.bich.shenron.world.ChunkAvailability;
import com.bich.shenron.ShenronMod;
import com.bich.shenron.combat.RealityInversion;
import com.bich.shenron.combat.ShenronStunHandler;
import com.bich.shenron.odm.network.KineticOdmImpactPayload;
import com.bich.shenron.odm.network.ODMHookSyncPayload;
import com.bich.shenron.odm.network.ODMHookUpdatePayload;
import com.bich.shenron.odm.network.ODMJamPayload;
import com.bich.shenron.temporal.TemporalDominion;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.item.Item;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.living.LivingFallEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static com.bich.shenron.odm.network.ODMHookUpdatePayload.*;
import static com.bich.shenron.odm.network.ODMHookSyncPayload.*;

@EventBusSubscriber(modid = ShenronMod.MODID)
public final class ODMFlight {
    private static final Map<UUID, Flight> FLIGHTS = new HashMap<>();
    private static final int INPUT_LEASE = 15;
    private static final String BURST_READY = "shenronvoid:odm_burst_ready";
    private static final int PERCH_TAP_WINDOW = 7;
    private static final Set<Block> SKIP_CAST = Set.of(Blocks.SHORT_GRASS, Blocks.TALL_GRASS, Blocks.FERN, Blocks.LARGE_FERN,
            Blocks.DEAD_BUSH, Blocks.LILAC, Blocks.ROSE_BUSH, Blocks.PEONY);
    private static final Set<Block> GROUND_CAST = Set.of(Blocks.GRASS_BLOCK, Blocks.DIRT, Blocks.COARSE_DIRT, Blocks.ROOTED_DIRT,
            Blocks.DIRT_PATH, Blocks.PODZOL, Blocks.MYCELIUM, Blocks.MUD, Blocks.MUDDY_MANGROVE_ROOTS, Blocks.SAND, Blocks.RED_SAND);

    private ODMFlight() {}

    private static final class Flight {
        final ServerPlayer player;
        final ServerLevel level;
        final ItemStack harness;
        final Hook[] hooks = new Hook[2];
        final int[] castIds = new int[2];
        final Launch[] queued = new Launch[2];
        final long[] lastCastTick = {Long.MIN_VALUE, Long.MIN_VALUE};
        long lastInput, lastVanillaMove = Long.MIN_VALUE;
        int sentVisualState = -1, sequence;
        long lastPerchTap = Long.MIN_VALUE / 2, jammedUntil;
        long lastTorpedoWanted = -1000, torpedoEnd = -1000;
        long glassUntil = -1;
        int pressed, held, suppressed, locked, wetTicks, legacyTorpedoTicks, gas;
        float strafe, forward;
        ODMHookUpdatePayload.Aim aim;
        boolean controlling, boosting, climbing, torpedo, torpedoSpent, closed;
        final Item gearItem;
        Vec3 previousMovement = Vec3.ZERO;
        Vec3 lastAdvancedPosition;
        ODMFlightPhysics.State physics = ODMFlightPhysics.State.EMPTY;
        final boolean advancedProfile;
        ODMAdvancedPhysics.State advanced;
        ODMAdvancedPhysics.Torpedo torpedoDrive = ODMAdvancedPhysics.Torpedo.READY;
        ODMAdvancedPhysics.Anchor leftGeometry, rightGeometry;
        long lastGasPress = -1000, traveled = Long.MIN_VALUE, burstReady;
        int clientTick = -1, lastGasClientTick = -1000, advancedButtons;
        float yaw, pitch;
        boolean swept;

        Flight(ServerPlayer player) {
            this.player = player;
            level = player.serverLevel();
            harness = OdmHarness.getHarness(player);
            ItemStack gear = OdmHarness.getGear(harness);
            gearItem = gear.getItem();
            advancedProfile = ODMConfig.advanced();
            advanced = ODMAdvancedPhysics.State.start(fraction(gear));
            burstReady = player.getPersistentData().getLong(BURST_READY);
            yaw = player.getYRot();
            pitch = player.getXRot();
            lastInput = level.getGameTime();
        }

        boolean wears(ServerPlayer wearer) {
            return player == wearer && level == wearer.level() && harness == OdmHarness.getHarness(wearer)
                    && gearItem == OdmHarness.getGear(harness).getItem() && advancedProfile == ODMConfig.advanced();
        }
    }

    private record Launch(int castId, ODMHookUpdatePayload.Aim aim) {}

    private static final class Hook {
        final int castId;
        final Vec3 origin;
        BlockPos block;
        final Block blockType;
        Entity target;
        Vec3 targetOffset;
        final int extendTicks;
        Vec3 point, previousPoint, tip;
        List<Vec3> wraps = List.of();
        double legacyLength = -1;
        boolean tap;
        int age = -1;
        Phase phase = Phase.EXTENDING;

        Hook(int castId, Vec3 origin, Vec3 point, BlockPos block, Block blockType, Entity target, boolean tap) {
            this.castId = castId;
            this.tap = tap;
            this.origin = origin;
            this.point = point;
            previousPoint = point;
            tip = origin;
            extendTicks = ODMConfig.flightTicks(origin.distanceTo(point));
            this.block = block;
            this.blockType = blockType;
            this.target = target;
            targetOffset = target == null ? Vec3.ZERO : point.subtract(target.position())
                    .yRot(ODMConfig.advanced() ? target.getYRot() * net.minecraft.util.Mth.DEG_TO_RAD : 0);
        }

        boolean attached() { return phase == Phase.LATCHED; }
    }

    record Anchor(Vec3 point, BlockPos block, Entity entity) {}

    static void input(ServerPlayer player, ODMHookUpdatePayload packet) {
        if (!Float.isFinite(packet.strafe()) || !Float.isFinite(packet.forward()) || !Float.isFinite(packet.yaw())
                || !Float.isFinite(packet.pitch()) || packet.sequence() < 0 || packet.clientTick() < 0) return;
        Flight flight = FLIGHTS.get(player.getUUID());
        if (!eligible(player) || flight != null && !flight.wears(player)) {
            clear(player);
            if (player.connection != null && (packet.pressed() & (LEFT | RIGHT)) != 0) {
                PacketDistributor.sendToPlayer(player, new ODMHookSyncPayload(player.getId(), packet.sequence(),
                        Wire.IDLE, Wire.IDLE, false, 0, false, 0, false, false, false, false, false));
            }
            return;
        }
        if (flight == null) {
            if ((packet.pressed() & (LEFT | RIGHT)) == 0 && (packet.held() & HOOK_KEYS) == 0
                    && (!ODMConfig.advanced() || (packet.held() & BOOST) == 0)) return;
            flight = new Flight(player);
            FLIGHTS.put(player.getUUID(), flight);
        }
        if (!packet.succeeds(flight.sequence, flight.clientTick)) return;
        flight.sequence = packet.sequence();
        flight.clientTick = packet.clientTick();
        flight.yaw = net.minecraft.util.Mth.wrapDegrees(packet.yaw());
        flight.pitch = Math.clamp(packet.pitch(), -90, 90);
        flight.strafe = Math.clamp(packet.strafe(), -1, 1);
        flight.forward = Math.clamp(packet.forward(), -1, 1);
        flight.aim = packet.aim();
        flight.lastInput = player.level().getGameTime();
        int held = packet.held() & (BOOST | ORBIT_LEFT | ORBIT_RIGHT | REEL | HOOK_KEYS | CLIMB | BACK | DIVE);
        int changed = (held ^ flight.held) & HOOK_KEYS;
        int buttons = packet.pressed();
        if ((changed & held & HOLD_LEFT) != 0) buttons |= LEFT;
        if ((changed & held & HOLD_RIGHT) != 0) buttons |= RIGHT;
        flight.pressed |= buttons & TORPEDO;
        if (flight.advancedProfile && (held & BOOST) != 0 && (flight.held & BOOST) == 0) {
            long time = flight.lastInput;
            long gap = (long) packet.clientTick() - flight.lastGasClientTick;
            if (gap >= 1 && gap <= 7 && time - flight.lastGasPress <= 12
                    && time >= flight.burstReady && (held & HOOK_KEYS) == 0) flight.pressed |= BURST;
            flight.lastGasPress = time;
            flight.lastGasClientTick = packet.clientTick();
            flight.pressed |= GAS_PRESS;
        }
        flight.suppressed &= held;
        flight.held = held;
        if (changed == 0 && (buttons & (LEFT | RIGHT | RELEASE | PERCH_TAP)) == 0) return;

        ItemStack gear = OdmHarness.getGear(flight.harness);
        if ((buttons & RELEASE) != 0 || flight.lastInput < flight.jammedUntil) {
            releaseHooks(flight);
        } else if (!player.isCreative() && OdmItems.getGasFromGear(gear) <= 0) {
            if ((buttons & (LEFT | RIGHT)) != 0) message(flight, "out_of_gas");
            if (!flight.advancedProfile) releaseHooks(flight);
            else handleHookEdges(flight, gear, buttons & ~(LEFT | RIGHT));
        } else {
            handleHookEdges(flight, gear, buttons);
        }
        // Wires acknowledge edges immediately. Only the post-travel tick publishes velocity.
        syncWires(flight, flight.sentVisualState);
    }


    static boolean eligible(ServerPlayer player) {
        ItemStack gear = OdmHarness.getGear(player);
        if (!ODMConfig.ALLOWED.get() || !OdmHarness.isGear(gear) || !player.isAlive() || player.isSpectator()
                || player.isPassenger() || player.isSleeping() || player.getAbilities().flying || player.isFallFlying()
                || player.isInWaterOrBubble() || player.isInLava() || ShenronStunHandler.isStunned(player)
                || com.bich.shenron.combat.DivineSuppression.grounds(player)
                || TemporalDominion.rate(player) < 1 || RealityInversion.affected(player)) return false;
        return validGrip(player, gear, 0) || validGrip(player, gear, 1);
    }

    static boolean validGrip(Player player, ItemStack gear, int side) {
        if (gear.is(OdmItems.TRAINING_RIG.get())) return true;
        boolean main = (player.getMainArm() == HumanoidArm.RIGHT) == (side == 1);
        return OdmItems.isValidGrip(gear, (main ? player.getMainHandItem() : player.getOffhandItem()).getItem());
    }

    static boolean boosting(ServerPlayer player) {
        Flight flight = FLIGHTS.get(player.getUUID());
        return flight != null && flight.boosting;
    }

    public static boolean controlling(ServerPlayer player) {
        Flight state = FLIGHTS.get(player.getUUID());
        return state != null && state.controlling && state.wears(player) && eligible(player);
    }

    @SubscribeEvent
    public static void jumpInput(PlayerTickEvent.Pre event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        Flight flight = FLIGHTS.get(player.getUUID());
        if (flight != null && flight.advancedProfile && flight.wears(player) && eligible(player)) {
            if (flight.controlling && flight.lastAdvancedPosition != null
                    && player.position().distanceToSqr(flight.lastAdvancedPosition) > 144) {
                clear(player);
                return;
            }
            prepareAdvanced(flight);
            if (flight.controlling) player.setJumping(false);
        } else if (controlling(player)) {
            player.setJumping((FLIGHTS.get(player.getUUID()).held & BOOST) != 0);
        }
    }

    @SubscribeEvent
    public static void tick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        Flight f = FLIGHTS.get(player.getUUID());
        if (f == null) {
            tickDismount(player);
            return;
        }
        if (!f.wears(player) || !eligible(player)) {
            clear(player);
            return;
        }
        if (f.advancedProfile) {
            finishAdvanced(f);
            return;
        }
        if (!f.controlling && f.hooks[0] == null && f.hooks[1] == null && f.pressed == 0
                && (f.held & HOOK_KEYS) == 0 && player.level().getGameTime() >= f.jammedUntil) {
            if (player.onGround() && f.physics.boost() != 0) f.physics = f.physics.grounded();
            tickDismount(player);
            return;
        }
        step(f);
    }

    private static void tickDismount(ServerPlayer player) {
        ServerHookTracker.tickDismountImmunity(player.getUUID());
        if (ServerHookTracker.getDismountImmunityTicks(player.getUUID()) > 90 || player.onGround())
            ServerHookTracker.consumeDismountFallImmunity(player.getUUID());
    }

    static int fraction(ItemStack gear) {
        return Math.clamp(gear.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY)
                .copyTag().getInt("shenronvoid:odm_gas_fraction"), 0, ODMAdvancedPhysics.GAS_SCALE - 1);
    }

    private static void prepareAdvanced(Flight f) {
        long now = f.level.getGameTime();
        ItemStack gear = OdmHarness.getGear(f.harness);
        f.gas = OdmItems.getGasFromGear(gear);
        boolean fueled = f.player.isCreative() || f.gas > 0;
        f.advancedButtons = f.pressed;
        f.pressed = 0;
        if (now - f.lastInput > INPUT_LEASE) {
            releaseHooks(f);
            f.held = f.advancedButtons = 0;
        }
        if (weatherJam(f, now)) releaseHooks(f);
        for (int side = 0; side < 2; side++) {
            Hook hook = f.hooks[side];
            if (!validGrip(f.player, gear, side) || !fueled && phase(hook) == Phase.EXTENDING) {
                f.queued[side] = null;
                f.locked &= ~(side == 0 ? HOLD_LEFT : HOLD_RIGHT);
                retract(hook);
            }
            updateHook(f, side);
            if (f.hooks[side] != null || !fueled || !validGrip(f.player, gear, side)
                    || now < f.jammedUntil || !castAvailable(f, side)) continue;
            Launch launch = f.queued[side];
            f.queued[side] = null;
            if (kept(f, side) || launch != null) {
                cast(f, side, gear, launch == null ? new Launch(f.castIds[side], f.aim) : launch, !kept(f, side));
                if (f.hooks[side] != null) f.hooks[side].age = 0;
            }
        }
        f.leftGeometry = geometry(f, 0);
        f.rightGeometry = geometry(f, 1);
        boolean wasTorpedo = f.torpedo;
        boolean skilled = (f.held & DIVE) != 0 && ODMConfig.TORPEDO_SKILL.get() && ODMSkills.active(f.player, ODMSkills.Skill.TORPEDO_DASH);
        f.torpedoDrive = f.torpedoDrive.update(f.held, ODMAdvancedPhysics.Torpedo.eligible(f.held, f.leftGeometry,
                f.rightGeometry, fueled && skilled, f.player.onGround(), f.player.getDeltaMovement()));
        f.torpedo = f.torpedoDrive.active();
        TorpedoHitbox.set(f.player, f.torpedo);
        if (wasTorpedo != f.torpedo && f.player.connection != null)
            PacketDistributor.sendToPlayersTrackingEntity(f.player, new ODMNetworking.Torpedo(f.player.getId(), f.torpedo));
        if ((f.advancedButtons & BURST) != 0 && (f.leftGeometry != null || f.rightGeometry != null)) f.advancedButtons &= ~BURST;
        boolean burst = fueled && (f.advancedButtons & BURST) != 0;
        boolean takingControl = f.leftGeometry != null || f.rightGeometry != null || f.advanced.coast() > 0
                || f.advanced.burst() > 0 || burst || f.torpedo;
        if (!f.controlling && takingControl && f.lastVanillaMove >= now - 1) {
            f.player.setDeltaMovement(vanillaAfterTravel(f.player, f.player.getKnownMovement()));
        }
        f.controlling = takingControl;
    }

    private static ODMAdvancedPhysics.Anchor geometry(Flight f, int side) {
        Hook hook = attached(f.hooks[side]);
        if (hook == null) return null;
        Vec3 harness = ODMAdvancedPhysics.attachment(f.player.position(), f.yaw, side);
        List<Vec3> route = ODMAdvancedWorld.route(f.player, hook.point, harness, hook.wraps);
        if (route == null) {
            retract(hook);
            return null;
        }
        var anchor = new ODMAdvancedPhysics.Anchor(hook.castId, hook.point, hook.previousPoint, route);
        ODMAdvancedPhysics.Rope previous = side == 0 ? f.advanced.left() : f.advanced.right();
        if (previous != null && previous.anchor().castId() == hook.castId
                && (anchor.wrappedLength() >= previous.length() - .15
                || anchor.wrappedLength() + anchor.end().distanceTo(harness) > previous.length() + 6)) {
            retract(hook);
            return null;
        }
        hook.wraps = route;
        return anchor;
    }

    public static boolean advancedTravel(ServerPlayer player) {
        Flight f = FLIGHTS.get(player.getUUID());
        if (f == null || !f.advancedProfile) return false;
        long now = f.level.getGameTime();
        if (f.traveled == now) return true;
        if (!controlling(player)) return false;
        f.traveled = now;
        ItemStack gear = OdmHarness.getGear(f.harness);
        var tuning = ODMConfig.advancedTuning();
        var input = ODMAdvancedWorld.input(player, gear, f.held, f.advancedButtons, f.yaw, f.pitch, f.torpedo, tuning);
        Vec3 velocity = player.getDeltaMovement();
        if (f.leftGeometry != null || f.rightGeometry != null) f.glassUntil = now + 30;
        boolean glass = ODMConfig.REALISTIC.get() && now <= f.glassUntil;
        int oldFraction = f.advanced.fraction();
        int oldImpactCooldown = f.advanced.impactCooldown();
        int oldBurst = f.advanced.burst();
        ODMAdvancedPhysics.Result result;
        f.swept = true;
        try {
            result = ODMAdvancedPhysics.step(f.advanced, player.position(), velocity, f.leftGeometry, f.rightGeometry,
                    input, f.gas, tuning, (position, displacement, speed) -> {
                        if (glass) ODMGlassSmash.breakSwept(player, displacement, speed);
                        return ODMAdvancedWorld.move(player, position, displacement, speed);
                    });
        } finally {
            f.swept = false;
        }
        if (!player.isAlive() || FLIGHTS.get(player.getUUID()) != f) return true;
        player.setDeltaMovement(result.velocity());
        f.lastAdvancedPosition = player.position();
        player.calculateEntityAnimation(false);
        f.advanced = result.state();
        if (f.advanced.burst() > oldBurst) {
            f.burstReady = now + tuning.burstCooldown();
            player.getPersistentData().putLong(BURST_READY, f.burstReady);
        }
        f.boosting = f.advanced.thrust().lengthSqr() > .001;
        f.climbing = f.boosting && f.advanced.thrust().y > .09;
        f.controlling = result.controlling();
        if (!player.isCreative() && (result.gasUsed() != 0 || f.advanced.fraction() != oldFraction)) {
            f.gas -= result.gasUsed();
            OdmItems.setGasOnGear(gear, f.gas);
            CustomData.update(DataComponents.CUSTOM_DATA, gear,
                    tag -> tag.putInt("shenronvoid:odm_gas_fraction", f.advanced.fraction()));
            if (result.gasUsed() > 0 && gear.isDamageableItem()) gear.hurtAndBreak(result.gasUsed(), f.level, player,
                    broken -> f.level.playSound(null, player.blockPosition(), net.minecraft.sounds.SoundEvents.ITEM_BREAK,
                            net.minecraft.sounds.SoundSource.PLAYERS, .8F, 1F));
            OdmHarness.setGear(f.harness, gear);
            if (f.gas == 0) message(f, "out_of_gas");
        }
        if (result.groundImpact() > .70) {
            float equivalentDistance = (float) (result.groundImpact() * result.groundImpact() / (2 * Math.max(.05, input.gravity())));
            player.causeFallDamage(Math.min(60, equivalentDistance), (float) (1 - input.floorRestitution() * 5), player.damageSources().fall());
        }
        if (oldImpactCooldown == 0 && result.wallImpact() > ODMConfig.wallDamageSpeed() && ODMConfig.KINETIC.get()
                && !player.isCreative()) {
            float impact = (float) result.wallImpact();
            player.hurt(player.damageSources().flyIntoWall(), (float) Math.min((impact - ODMConfig.wallDamageSpeed()) * 7, 20));
            if (player.connection != null) PacketDistributor.sendToPlayer(player, new KineticOdmImpactPayload(impact));
        }
        if (player.connection != null) player.connection.resetPosition();
        return true;
    }

    private static void finishAdvanced(Flight f) {
        long now = f.level.getGameTime();
        boolean left = attached(f.hooks[0]) != null, right = attached(f.hooks[1]) != null;
        ServerHookTracker.updateHookState(f.player.getUUID(), left, right);
        boolean reeled = f.advanced.left() != null && Math.abs(f.advanced.left().reelVelocity()) > .01
                || f.advanced.right() != null && Math.abs(f.advanced.right().reelVelocity()) > .01;
        int orbit = (f.held & REEL) != 0 ? 0 : Integer.signum((f.held & ORBIT_RIGHT) - (f.held & ORBIT_LEFT));
        int state = phase(f.hooks[0]).ordinal() | phase(f.hooks[1]).ordinal() << 2 | (orbit + 1) << 4
                | (f.controlling ? 512 : 0) | (BladeBlockTracker.isBlocking(f.player) ? 1024 : 0)
                | (reeled ? 8192 : 0) | f.advanced.mode().ordinal() << 14 | (f.boosting ? 1 << 20 : 0);
        if (state != f.sentVisualState || (f.traveled == now || f.hooks[0] != null || f.hooks[1] != null)
                && now % ODMConfig.snapshotInterval() == 0) {
            f.sentVisualState = state;
            sync(f, state);
        }
        if (!f.controlling && f.traveled != now) {
            f.advanced = f.advanced.parked(f.player.onGround());
            if (now - f.lastInput > 80 && f.hooks[0] == null && f.hooks[1] == null) FLIGHTS.remove(f.player.getUUID(), f);
        }
        tickDismount(f.player);
    }

    private static void step(Flight f) {
        ServerPlayer player = f.player;
        long now = f.level.getGameTime();
        ItemStack gear = OdmHarness.getGear(f.harness);
        f.gas = OdmItems.getGasFromGear(gear);
        boolean ready = player.isCreative() || f.gas > 0;
        int buttons = f.pressed;
        f.pressed = 0;
        if (now - f.lastInput > INPUT_LEASE) {
            releaseHooks(f);
            f.held = 0;
            f.strafe = f.forward = 0;
        }
        if (!ready) {
            if ((buttons & (LEFT | RIGHT)) != 0 || attached(f.hooks[0]) != null || attached(f.hooks[1]) != null)
                message(f, "out_of_gas");
            releaseHooks(f);
            f.legacyTorpedoTicks = 0;
        } else if (weatherJam(f, now)) {
            releaseHooks(f);
        }
        for (int side = 0; side < f.hooks.length; side++) {
            boolean grip = validGrip(player, gear, side);
            if (!grip) {
                f.queued[side] = null;
                f.locked &= ~(side == 0 ? HOLD_LEFT : HOLD_RIGHT);
                retract(f.hooks[side]);
            }
            updateHook(f, side);
            if (grip && ready && now >= f.jammedUntil && f.hooks[side] == null && castAvailable(f, side)) {
                Launch launch = f.queued[side];
                f.queued[side] = null;
                boolean kept = kept(f, side);
                if (kept || launch != null) {
                    cast(f, side, gear, launch != null ? launch : new Launch(f.castIds[side], f.aim), !kept);
                    if (f.hooks[side] != null) f.hooks[side].age = 0;
                }
            }
        }
        Hook left = attached(f.hooks[0]), right = attached(f.hooks[1]);
        boolean hooked = left != null || right != null;
        boolean realistic = ODMConfig.REALISTIC.get();
        boolean wasControlling = f.controlling;
        Vec3 incoming = player.getDeltaMovement();
        if (!wasControlling && hooked && f.lastVanillaMove >= now - 1) {
            // The last accepted packet contains displacement, while the kernel consumes post-travel velocity.
            incoming = vanillaAfterTravel(player, player.getKnownMovement());
        }
        checkImpact(f, hooked || f.hooks[0] != null || f.hooks[1] != null);
        var input = new ODMFlightPhysics.Input(f.held, f.strafe, f.forward, player.getYRot(), player.isSprinting(),
                player.onGround(), realistic, OdmItems.isAPG(gear.getItem()), player.isCreative());
        var step = ODMFlightPhysics.step(f.physics, player.position(), incoming, left == null ? null : left.point,
                right == null ? null : right.point, input, f.gas, ODMConfig.get());
        f.physics = step.state();
        if (step.gasUsed() > 0) {
            f.gas -= step.gasUsed();
            OdmItems.setGasOnGear(gear, f.gas);
            if (gear.isDamageableItem()) gear.hurtAndBreak(1, f.level, player, broken ->
                    f.level.playSound(null, player.blockPosition(), net.minecraft.sounds.SoundEvents.ITEM_BREAK,
                            net.minecraft.sounds.SoundSource.PLAYERS, .8F, 1F));
            OdmHarness.setGear(f.harness, gear);
        }
        if (step.exhausted() || gear.isEmpty()) {
            releaseHooks(f);
            f.legacyTorpedoTicks = 0;
            left = right = null;
            hooked = false;
            message(f, "out_of_gas");
        }
        boolean wasTorpedo = f.torpedo;
        updateTorpedo(f, ready && !step.exhausted() && !gear.isEmpty() ? buttons : 0, left != null && right != null, step, now);
        Vec3 next = step.velocity();
        boolean reeling = hooked && ODMConfig.LEGACY_REEL.get() && (f.held & REEL) != 0;
        if (hooked && ODMConfig.LEGACY_REEL.get()) {
            Vec3 center = player.position().add(0, 0.65, 0);
            next = legacyReel(next, center, left, reeling);
            next = legacyReel(next, center, right, reeling);
        }
        if (f.legacyTorpedoTicks > 0) {
            double thrust = f.legacyTorpedoTicks == 12 ? 1.63 : 0.13;
            next = cap(next.add(player.getLookAngle().scale(thrust)), 4.5);
        }
        if (hooked) f.glassUntil = now + 30;
        if (realistic && now <= f.glassUntil) ODMGlassSmash.breakInPath(player, next);
        f.controlling = hooked || f.physics.coasting(ODMConfig.get()) || f.legacyTorpedoTicks > 0;
        if (f.controlling || wasControlling) {
            player.setDeltaMovement(next);
            f.previousMovement = next;
            if (!f.controlling) player.setJumping(false);
            player.resetFallDistance();
            if (player.connection != null) player.connection.resetPosition();
        }
        f.boosting = hooked && step.boosting();
        f.climbing = hooked && step.climbing();
        TorpedoHitbox.set(player, f.torpedo);
        if (f.torpedo != wasTorpedo && player.connection != null)
            PacketDistributor.sendToPlayersTrackingEntity(player, new ODMNetworking.Torpedo(player.getId(), f.torpedo));
        ServerHookTracker.updateHookState(player.getUUID(), left != null, right != null);
        int orbit = hooked ? step.orbit() : 0;
        boolean ropeTilt = reeling || hooked && realistic && !player.onGround() && (!f.boosting || f.climbing);
        boolean guarding = BladeBlockTracker.isBlocking(player);
        int visualState = phase(f.hooks[0]).ordinal() | phase(f.hooks[1]).ordinal() << 2
                | (orbit + 1) << 4 | (ropeTilt ? 64 : 0) | (f.climbing ? 128 : 0) | (f.physics.perching() ? 256 : 0)
                | (f.controlling ? 512 : 0) | (guarding ? 1024 : 0) | (f.boosting && f.physics.boost() > 0.1 ? 2048 : 0)
                | (f.torpedo ? 4096 : 0) | (reeling ? 8192 : 0);
        if (visualState != f.sentVisualState || (f.controlling || f.hooks[0] != null || f.hooks[1] != null) && now % 2 == 0) {
            f.sentVisualState = visualState;
            sync(f, visualState);
        }
    }

    private static Vec3 legacyReel(Vec3 velocity, Vec3 center, Hook hook, boolean reeling) {
        if (hook == null) return velocity;
        Vec3 offset = center.subtract(hook.point);
        double distance = offset.length();
        if (!reeling || hook.legacyLength < 0) hook.legacyLength = Math.max(RealisticODM.ROPE_MIN_LENGTH, distance);
        if (!reeling) return velocity;
        hook.legacyLength = Math.max(RealisticODM.ROPE_MIN_LENGTH, Math.min(distance, hook.legacyLength) - 0.35);
        Vec3 predicted = offset.add(velocity);
        if (predicted.lengthSqr() <= hook.legacyLength * hook.legacyLength) return velocity;
        return velocity.add(cap(predicted.normalize().scale(hook.legacyLength).subtract(predicted), 0.63));
    }

    private static Vec3 vanillaAfterTravel(ServerPlayer player, Vec3 moved) {
        double damping = player.onGround() ? player.getBlockStateOn().getBlock().getFriction() * 0.91F : 0.91F;
        return moved.multiply(damping, 1, damping).with(net.minecraft.core.Direction.Axis.Y,
                (moved.y - player.getGravity()) * 0.98F);
    }

    private static void updateTorpedo(Flight f, int buttons, boolean dual, ODMFlightPhysics.Step step, long now) {
        if (f.legacyTorpedoTicks > 0) f.legacyTorpedoTicks--;
        if (ODMConfig.LEGACY_TORPEDO.get() && (buttons & TORPEDO) != 0 && !f.player.onGround() && (dual || f.controlling)) {
            f.legacyTorpedoTicks = 12;
        }
        double threshold = f.torpedo ? 0.20 : 0.30;
        boolean wants = ODMConfig.TORPEDO_SKILL.get() && dual && !f.player.onGround() && step.boosting()
                && step.orbit() == 0 && !step.climbing()
                && f.player.position().distanceToSqr(f.player.xo, f.player.yo, f.player.zo) > threshold * threshold
                && ODMSkills.active(f.player, ODMSkills.Skill.TORPEDO_DASH);
        if (wants) {
            if (now - f.lastTorpedoWanted > 5) {
                f.torpedoEnd = now + 20;
                f.torpedoSpent = false;
            }
            f.lastTorpedoWanted = now;
            if (now >= f.torpedoEnd) f.torpedoSpent = true;
        }
        f.torpedo = wants && !f.torpedoSpent || f.legacyTorpedoTicks > 0;
    }

    private static void checkImpact(Flight f, boolean wiresActive) {
        if (!wiresActive || !ODMConfig.KINETIC.get() || f.player.isCreative() || f.player.isSpectator()
                || !f.player.horizontalCollision) return;
        double speed = f.previousMovement.horizontalDistance();
        if (speed <= 1.2) return;
        double probe = 0.1 / speed;
        var box = f.player.getBoundingBox().move(f.previousMovement.x * probe, 0, f.previousMovement.z * probe).inflate(0, 0.001, 0);
        if (!f.level.getBlockCollisions(f.player, box).iterator().hasNext()) return;
        float impact = (float) Math.min(speed, 5);
        f.player.hurt(f.player.damageSources().flyIntoWall(), Math.min((impact - 1.2F) * 7, 20));
        if (f.player.connection != null) PacketDistributor.sendToPlayer(f.player, new KineticOdmImpactPayload(impact));
    }

    private static void handleHookEdges(Flight f, ItemStack gear, int buttons) {
        if (f.locked != 0 && (buttons & (PERCH_TAP | LEFT | RIGHT)) != 0) {
            releaseHooks(f);
            f.lastPerchTap = Long.MIN_VALUE / 2;
            return;
        }
        if ((buttons & PERCH_TAP) != 0) {
            if (f.level.getGameTime() - f.lastPerchTap <= PERCH_TAP_WINDOW) {
                if (attached(f.hooks[0]) != null) f.locked |= HOLD_LEFT;
                if (attached(f.hooks[1]) != null) f.locked |= HOLD_RIGHT;
                f.lastPerchTap = Long.MIN_VALUE / 2;
                if (f.locked != 0) message(f, "wires_locked");
            } else f.lastPerchTap = f.level.getGameTime();
        }
        for (int side = 0; side < f.hooks.length; side++) {
            int hold = side == 0 ? HOLD_LEFT : HOLD_RIGHT;
            int press = side == 0 ? LEFT : RIGHT;
            Hook hook = f.hooks[side];
            boolean kept = kept(f, side);
            if (!validGrip(f.player, gear, side)) {
                f.queued[side] = null;
                f.locked &= ~hold;
                retract(hook);
                continue;
            }
            if (!kept) retract(hook);
            if ((buttons & press) == 0 || (f.suppressed & hold) != 0) continue;
            int id = f.sequence == 0 ? f.castIds[side] + 1 : f.sequence;
            f.castIds[side] = id;
            var launch = new Launch(id, f.aim);
            if (hook == null && castAvailable(f, side)) {
                f.queued[side] = null;
                cast(f, side, gear, launch, !kept);
            } else if (hook == null || hook.phase == Phase.RETRACTING) {
                // Danny's wire stays active until the end of its 200 ms retract.
                f.queued[side] = launch;
            }
        }
    }

    private static boolean kept(Flight f, int side) {
        return ((f.held | f.locked) & ~f.suppressed & (side == 0 ? HOLD_LEFT : HOLD_RIGHT)) != 0;
    }

    private static void releaseHooks(Flight f) {
        if (f.locked != 0) message(f, "wires_released");
        f.locked = 0;
        f.suppressed |= f.held & HOOK_KEYS;
        java.util.Arrays.fill(f.queued, null);
        for (Hook hook : f.hooks) retract(hook);
    }

    private static boolean weatherJam(Flight f, long now) {
        if (!ODMConfig.WEATHER.get() || f.hooks[0] == null && f.hooks[1] == null
                || !f.level.isRainingAt(f.player.blockPosition()) || now < f.jammedUntil) return false;
        if (++f.wetTicks < 20) return false;
        f.wetTicks = 0;
        if (f.player.getRandom().nextFloat() >= 0.05F) return false;
        int ticks = 40 + (int) (f.player.getRandom().nextFloat() * 60);
        f.jammedUntil = now + ticks;
        message(f, "weather_jam");
        f.level.playSound(null, f.player.blockPosition(), net.minecraft.sounds.SoundEvents.ITEM_BREAK,
                net.minecraft.sounds.SoundSource.PLAYERS, 1.0F, 1.0F);
        if (f.player.connection != null) PacketDistributor.sendToPlayer(f.player, new ODMJamPayload(ticks * 50, true));
        return true;
    }

    private static void message(Flight f, String translation) {
        if (f.player.connection != null)
            f.player.displayClientMessage(Component.translatable("odm.shenronvoid." + translation), true);
    }

    static Vec3 cap(Vec3 v, double max) {
        double speedSquared = v.lengthSqr();
        if (!Double.isFinite(speedSquared)) return Vec3.ZERO;
        return speedSquared > max * max ? v.scale(max / Math.sqrt(speedSquared)) : v;
    }

    public static Vec3 travelInput(ServerPlayer player, Vec3 original) {
        Flight f = FLIGHTS.get(player.getUUID());
        if (f == null || !f.controlling) return original;
        return new Vec3(f.strafe, original.y, f.forward);
    }

    public static void checkTravelPath(Player player, Vec3 input) {
        Vec3 velocity = ODMFlightPhysics.finite(player.getDeltaMovement());
        Vec3 from = player.position();
        Vec3 forward = player.getLookAngle().multiply(0.15, 0, 0.15);
        Vec3 dest = from.add(velocity).add(input.lengthSqr() > 0 ? forward : Vec3.ZERO);
        double range = from.distanceTo(dest);
        if (range > 1.0e-6) {
            for (double step = Math.min(8, range); ; step = Math.min(range, step + 8)) {
                var point = BlockPos.containing(from.lerp(dest, step / range));
                if (!ChunkAvailability.hasChunk(player.level(), point) || !player.level().getWorldBorder().isWithinBounds(point)) {
                    player.setDeltaMovement(Vec3.ZERO);
                    return;
                }
                if (step >= range) break;
            }
        }
        if (velocity != player.getDeltaMovement()) player.setDeltaMovement(velocity);
    }

    private static Hook attached(Hook hook) { return hook != null && hook.attached() ? hook : null; }
    private static Phase phase(Hook hook) { return hook == null ? Phase.IDLE : hook.phase; }

    private static void retract(Hook hook) {
        if (hook == null || hook.phase == Phase.RETRACTING) return;
        if (hook.phase == Phase.EXTENDING) hook.point = ODMConfig.advanced() ? hook.tip
                : hook.origin.lerp(hook.point, Math.max(0, hook.age) / (double) EXTEND_TICKS);
        hook.phase = Phase.RETRACTING;
        hook.age = -1;
    }
    static Vec3 origin(Player player, int side) {
        if (ODMConfig.advanced()) return ODMAdvancedPhysics.attachment(player.position(), player.getYRot(), side);
        Vec3 left = Vec3.directionFromRotation(0, player.getYRot() - 90);
        return player.position().add(0, 0.65, 0).add(left.scale(side == 0 ? 0.3 : -0.3));
    }

    private static boolean castAvailable(Flight flight, int side) {
        long last = flight.lastCastTick[side];
        return flight.sequence == 0 || last == Long.MIN_VALUE || flight.level.getGameTime() - last >= (flight.advancedProfile ? 3 : 1);
    }

    private static void cast(Flight flight, int side, ItemStack gear, Launch launch, boolean tap) {
        flight.lastCastTick[side] = flight.level.getGameTime();
        var player = flight.player;
        var anchor = findAnchor(player, gear, launch.aim, ODMConfig.GRASS.get());
        if (anchor == null) return;
        flight.hooks[side] = new Hook(launch.castId, origin(player, side), anchor.point, anchor.block,
                anchor.block == null ? null : flight.level.getBlockState(anchor.block).getBlock(), anchor.entity, tap);
    }

    static Anchor findAnchor(Player player, ItemStack gear, ODMHookUpdatePayload.Aim aim, boolean grass) {
        Vec3 eye = player.getEyePosition();
        Vec3 look = player.getLookAngle();
        if (aim != null && aim.offset().lengthSqr() <= 17 * 17
                && Math.abs(aim.direction().lengthSqr() - 1) < 1e-4 && aim.direction().dot(look) >= 0) {
            Vec3 camera = eye.add(aim.offset());
            if (loaded(player, BlockPos.containing(camera))
                    && trace(player, eye, camera, ClipContext.Block.COLLIDER).getType() == HitResult.Type.MISS) {
                return findAnchor(player, gear, camera, aim.direction(), grass);
            }
        }
        return findAnchor(player, gear, eye, look, grass);
    }

    static Anchor findAnchor(Player player, ItemStack gear, Vec3 start, Vec3 direction, boolean grass) {
        direction = direction.normalize();
        if (direction.lengthSqr() == 0) return null;
        double range = hookRange(gear);
        Vec3 eye = player.getEyePosition();
        Vec3 offset = start.subtract(eye);
        double along = offset.dot(direction);
        double discriminant = range * range - offset.lengthSqr() + along * along;
        if (discriminant <= 0) return null;
        double extent = Math.min(range, Math.sqrt(discriminant) - along);
        if (extent <= 0) return null;
        var level = player.level();
        // Vanilla voxel clipping excludes its far endpoint. Validate the exact hit afterward.
        Vec3 end = start.add(direction.scale(extent + 1.0e-6));
        BlockHitResult hit = trace(player, start, end, ClipContext.Block.OUTLINE);
        Vec3 stop = hit.getLocation();
        double nearest = start.distanceToSqr(stop);
        Anchor anchor = null;
        if (hit.getType() == HitResult.Type.BLOCK && loaded(player, hit.getBlockPos())
                && allowedBlock(level.getBlockState(hit.getBlockPos()).getBlock(), grass)
                && withinRange(player, gear, stop) && visibleFromEye(player, eye, start, stop, hit.getBlockPos())) {
            anchor = new Anchor(stop, hit.getBlockPos(), null);
        }
        var sweep = new AABB(start, stop).inflate(1.0);
        for (Entity entity : level.getEntities(player, sweep, candidate -> validTarget(player, candidate))) {
            Vec3 point = entity.getBoundingBox().inflate(0.3).clip(start, stop).orElse(null);
            if (point == null || start.distanceToSqr(point) >= nearest || !withinRange(player, gear, point)) continue;
            var obstruction = trace(player, eye, entity.getBoundingBox().getCenter(), ClipContext.Block.COLLIDER);
            if (obstruction.getType() == HitResult.Type.BLOCK && !entity.getBoundingBox().contains(obstruction.getLocation())) continue;
            nearest = start.distanceToSqr(point);
            anchor = new Anchor(point, null, entity);
        }
        return anchor;
    }

    static BlockHitResult trace(Player player, Vec3 start, Vec3 end, ClipContext.Block mode) {
        var level = player.level();
        var context = new ClipContext(start, end, mode, ClipContext.Fluid.NONE, player);
        var face = net.minecraft.core.Direction.getNearest(start.x - end.x, start.y - end.y, start.z - end.z);
        return BlockGetter.traverseBlocks(start, end, context, (ray, pos) -> {
            // Stop at the first unavailable cell. A solid hit before it is still valid.
            if (!loaded(player, pos)) {
                var boundary = Shapes.block().clip(start, end, pos);
                return boundary == null ? new BlockHitResult(start, face, pos.immutable(), true) : boundary;
            }
            var state = level.getBlockState(pos);
            if (mode == ClipContext.Block.OUTLINE && SKIP_CAST.contains(state.getBlock())) return null;
            return level.clipWithInteractionOverride(start, end, pos, ray.getBlockShape(state, level, pos), state);
        }, ray -> BlockHitResult.miss(end, face, BlockPos.containing(end)));
    }

    private static boolean visibleFromEye(Player player, Vec3 eye, Vec3 start, Vec3 point, BlockPos anchor) {
        if (eye.equals(start)) return true;
        var obstruction = trace(player, eye, point, ClipContext.Block.COLLIDER);
        return obstruction.getType() == HitResult.Type.MISS || obstruction.getBlockPos().equals(anchor);
    }

    static double hookRange(ItemStack gear) {
        return ODMConfig.hookRange(gear.is(OdmItems.TRAINING_RIG.get()));
    }

    static boolean withinRange(Player player, ItemStack gear, Vec3 point) {
        double range = hookRange(gear);
        return player.getEyePosition().distanceToSqr(point) <= range * range + 1.0e-7
                && loaded(player, BlockPos.containing(point));
    }

    static boolean loaded(Player player, BlockPos pos) {
        return ChunkAvailability.hasChunk(player.level(), pos) && player.level().getWorldBorder().isWithinBounds(pos);
    }

    static boolean allowedBlock(Block block, boolean grass) {
        return !SKIP_CAST.contains(block) && (grass || !GROUND_CAST.contains(block));
    }

    static boolean validTarget(Player player, Entity target) {
        return target instanceof LivingEntity living && living.isAlive() && living.isPickable()
                && !target.isSpectator() && target.level() == player.level()
                && (!(target instanceof Player other) || player.canHarmPlayer(other));
    }

    public static void acceptedVanillaMove(ServerPlayer player) {
        var flight = FLIGHTS.get(player.getUUID());
        if (flight != null) flight.lastVanillaMove = player.level().getGameTime();
    }

    private static void updateHook(Flight f, int side) {
        Hook hook = f.hooks[side];
        if (hook == null) return;
        if (hook.phase == Phase.RETRACTING) {
            if (++hook.age >= RETRACT_TICKS) {
                f.hooks[side] = null;
                f.locked &= ~(side == 0 ? HOLD_LEFT : HOLD_RIGHT);
            }
            return;
        }
        var gear = OdmHarness.getGear(f.harness);
        Vec3 point = hook.target == null ? hook.point : hook.target.position().add(hook.targetOffset.yRot(
                f.advancedProfile ? -hook.target.getYRot() * net.minecraft.util.Mth.DEG_TO_RAD : 0));
        boolean entityAnchor = hook.target != null && validTarget(f.player, hook.target);
        boolean blockAnchor = hook.block != null && loaded(f.player, hook.block)
                && f.level.getBlockState(hook.block).is(hook.blockType)
                && allowedBlock(hook.blockType, ODMConfig.GRASS.get());
        if (blockAnchor && f.advancedProfile) {
            var shape = f.level.getBlockState(hook.block).getShape(f.level, hook.block);
            blockAnchor = shape.toAabbs().stream().anyMatch(box -> box.move(hook.block).inflate(.025).contains(point));
        }
        if ((!entityAnchor && !blockAnchor) || !withinRange(f.player, gear, point)
                || f.advancedProfile && point.distanceToSqr(hook.point) > 36) {
            retract(hook);
            return;
        }
        hook.previousPoint = hook.point;
        hook.point = point;
        if (hook.phase == Phase.EXTENDING && hook.tap && hook.age >= 0) {
            retract(hook);
            return;
        }
        if (hook.phase != Phase.EXTENDING) return;
        hook.age++;
        if (f.advancedProfile) {
            Vec3 next = hook.origin.lerp(point, Math.min(1, (double) hook.age / hook.extendTicks));
            var hit = trace(f.player, hook.tip, next, ClipContext.Block.COLLIDER);
            Vec3 stop = hit.getType() == HitResult.Type.BLOCK ? hit.getLocation() : next;
            Entity struck = null;
            Vec3 strikePoint = null;
            double nearest = hook.tip.distanceToSqr(stop);
            for (Entity entity : f.level.getEntities(f.player, new AABB(hook.tip, stop).inflate(.15),
                    candidate -> validTarget(f.player, candidate))) {
                Vec3 strike = entity.getBoundingBox().inflate(.12).clip(hook.tip, stop).orElse(null);
                if (strike == null || !withinRange(f.player, gear, strike)) continue;
                double distance = hook.tip.distanceToSqr(strike);
                if (distance >= nearest) continue;
                struck = entity;
                strikePoint = strike;
                nearest = distance;
            }
            if (struck != null) {
                hook.block = null;
                hook.target = struck;
                hook.targetOffset = strikePoint.subtract(struck.position()).yRot(struck.getYRot() * net.minecraft.util.Mth.DEG_TO_RAD);
                hook.point = hook.previousPoint = hook.tip = strikePoint;
                latch(f, hook);
                return;
            }
            if (hit.getType() == HitResult.Type.BLOCK && (!hit.getBlockPos().equals(hook.block)
                    || hit.getLocation().distanceToSqr(point) > .04)) {
                hook.tip = hit.getLocation();
                retract(hook);
                return;
            }
            hook.tip = next;
        }
        if (hook.age >= hook.extendTicks) latch(f, hook);
    }

    private static void latch(Flight f, Hook hook) {
        hook.phase = Phase.LATCHED;
        if (hook.target == null) return;
        var type = f.level.registryAccess().registryOrThrow(Registries.DAMAGE_TYPE)
                .getHolderOrThrow(ResourceKey.create(Registries.DAMAGE_TYPE, OdmItems.id("odm_hook")));
        hook.target.hurt(new DamageSource(type, f.player), 2.0F);
    }

    private static Wire wire(Flight f, int side) {
        Hook hook = f.hooks[side];
        if (hook == null) return Wire.IDLE;
        var rope = side == 0 ? f.advanced.left() : f.advanced.right();
        boolean measured = f.advancedProfile && hook.attached() && rope != null && rope.anchor().castId() == hook.castId;
        return new Wire(hook.phase, hook.castId, Math.max(0, Math.min(255, hook.age)), hook.point,
                hook.phase == Phase.RETRACTING ? origin(f.player, side) : hook.origin, hook.extendTicks,
                hook.wraps, measured ? (float) rope.tension() : 0, measured ? (float) rope.slack() : 0,
                hook.point.subtract(hook.previousPoint));
    }

    private static void syncWires(Flight f, int state) {
        if (f.player.connection == null) return;
        PacketDistributor.sendToPlayersTrackingEntityAndSelf(f.player, wirePacket(f, state));
    }

    static void syncTracking(ServerPlayer watcher, ServerPlayer target) {
        Flight f = FLIGHTS.get(target.getUUID());
        if (f != null) PacketDistributor.sendToPlayer(watcher, wirePacket(f, f.sentVisualState));
    }

    private static ODMHookSyncPayload wirePacket(Flight f, int state) {
        int orbit = state < 0 ? 0 : (state >> 4 & 3) - 1;
        float gasPressure = f.advancedProfile ? (float) f.advanced.pressure() : f.boosting ? (float) f.physics.boost() : 0;
        boolean pressure = gasPressure > .1F;
        return new ODMHookSyncPayload(f.player.getId(), f.sequence,
                wire(f, 0), wire(f, 1), pressure, gasPressure,
                state >= 0 && (state & 64) != 0, orbit, f.climbing, f.advancedProfile ? f.locked != 0 : f.physics.perching(), f.controlling,
                state >= 0 && (state & 1024) != 0, state >= 0 && (state & 8192) != 0,
                f.advancedProfile ? f.advanced.thrust() : Vec3.ZERO, f.advancedProfile ? f.advanced.mode().ordinal() : 0);
    }

    private static void sync(Flight f, int state) {
        if (f.player.connection == null) return;
        syncWires(f, state);
        PacketDistributor.sendToPlayer(f.player, new ODMNetworking.Motion(f.player.getId(), f.level.getGameTime(),
                f.sequence, f.player.position(), f.player.getDeltaMovement(), f.physics, f.gas, f.controlling, f.torpedo, f.player.onGround(), f.closed,
                f.advancedProfile ? f.advanced : null, f.torpedoDrive));
    }

    public static boolean clear(ServerPlayer player) {
        Flight f = FLIGHTS.get(player.getUUID());
        if (f == null || f.player != player) return false;
        FLIGHTS.remove(player.getUUID());
        f.closed = true;
        if (f.controlling) player.setJumping(false);
        ServerHookTracker.removePlayer(player.getUUID());
        if (!f.advancedProfile && f.controlling && !player.onGround()) ServerHookTracker.grantDismountFallImmunity(player.getUUID());
        f.hooks[0] = f.hooks[1] = null;
        f.controlling = f.boosting = false;
        f.physics = ODMFlightPhysics.State.EMPTY;
        f.advanced = ODMAdvancedPhysics.State.EMPTY;
        f.torpedoDrive = ODMAdvancedPhysics.Torpedo.READY;

        if (f.torpedo && player.connection != null)
            PacketDistributor.sendToPlayersTrackingEntity(player, new ODMNetworking.Torpedo(player.getId(), false));
        f.torpedo = false;
        TorpedoHitbox.set(player, false);
        sync(f, -1);
        return true;
    }

    @SubscribeEvent public static void leave(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            clear(player);
            ServerHookTracker.removePlayer(player.getUUID());
        }
    }
    @SubscribeEvent public static void changedDimension(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) clear(player);
    }
    @SubscribeEvent public static void death(LivingDeathEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) clear(player);
    }
    @SubscribeEvent public static void stopping(net.neoforged.neoforge.event.server.ServerStoppingEvent event) {
        for (Flight flight : List.copyOf(FLIGHTS.values())) clear(flight.player);
    }
    @SubscribeEvent public static void fall(LivingFallEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        Flight flight = FLIGHTS.get(player.getUUID());
        if (flight != null && (flight.swept || !flight.advancedProfile && controlling(player))
                || ServerHookTracker.consumeDismountFallImmunity(player.getUUID())) {
            event.setCanceled(true);
        } else if (OdmHarness.hasBoots(player)) {
            event.setDamageMultiplier(event.getDamageMultiplier() * (1 - ODMBootsItem.FALL_DAMAGE_REDUCTION));
        }
    }
}

