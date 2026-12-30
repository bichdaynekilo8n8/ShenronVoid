package com.bich.shenron.odm;

import com.bich.shenron.odm.network.*;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import com.bich.shenron.ShenronMod;

@EventBusSubscriber(modid = ShenronMod.MODID)
public final class ODMNetworking {
    private static Player localPilot;
    private static java.util.function.Predicate<Player> localTravel = player -> false;
    private static java.util.function.Predicate<Player> localJump = player -> false;

    private ODMNetworking() {}

    public static boolean controlsLocalTravel(Player player) { return player == localPilot; }
    static void setLocalPilot(Player player) { localPilot = player; }
    static void setLocalFlightHandlers(java.util.function.Predicate<Player> travel, java.util.function.Predicate<Player> suppressJump) {
        localTravel = travel;
        localJump = suppressJump;
    }
    public static boolean advancedProfile() { return ODMConfig.SPEC.isLoaded() && ODMConfig.advanced(); }
    public static boolean advancedLocalTravel(Player player) { return advancedProfile() && localTravel.test(player); }
    public static boolean suppressLocalJump(Player player) { return advancedProfile() && localJump.test(player); }

    public static void register(RegisterPayloadHandlersEvent event) {
        event.registrar("bichsan_odm_10")
                .playToServer(BladeAirSwingPayload.TYPE, BladeAirSwingPayload.CODEC,
                        (p, c) -> { if (c.player() instanceof ServerPlayer player) ODMBladeCombat.slash(player); })
                .playToServer(ODMHookUpdatePayload.TYPE, ODMHookUpdatePayload.STREAM_CODEC,
                        (p, c) -> { if (p.sequence() > 0 && c.player() instanceof ServerPlayer player) ODMFlight.input(player, p); })
                .playToServer(SetHarnessGearPayload.TYPE, SetHarnessGearPayload.STREAM_CODEC,
                        (p, c) -> { if (c.player() instanceof ServerPlayer player) swapCreativeGear(player, p.source()); })
                .playToServer(BladeReloadPayload.TYPE, BladeReloadPayload.STREAM_CODEC,
                        (p, c) -> { if (c.player() instanceof ServerPlayer player) ODMBladeCombat.reload(player); })
                .playToServer(BladeBlockPayload.TYPE, BladeBlockPayload.STREAM_CODEC,
                        (p, c) -> { if (c.player() instanceof ServerPlayer player) ODMBladeCombat.guard(player, p.blocking()); })
                .playToServer(BladeChargePayload.TYPE, BladeChargePayload.STREAM_CODEC,
                        (p, c) -> { if (c.player() instanceof ServerPlayer player) {
                            if (p.multiplier() == 1) ODMBladeCombat.beginCharge(player);
                            else if (p.multiplier() == 0) ODMBladeCombat.cancelCharge(player);
                        } })
                .playToServer(BladeAOEPayload.TYPE, BladeAOEPayload.STREAM_CODEC,
                        (p, c) -> { if (c.player() instanceof ServerPlayer player) ODMBladeCombat.releaseCharge(player); })
                .playToServer(ODMSkills.Action.TYPE, ODMSkills.Action.CODEC,
                        (p, c) -> { if (c.player() instanceof ServerPlayer player) ODMSkills.action(player, p); })
                .playToClient(ODMSkills.State.TYPE, ODMSkills.State.CODEC, (p, c) -> ODMSkillScreen.sync(p))
                .playToClient(LegacyControls.TYPE, LegacyControls.CODEC, (p, c) -> ODMClient.legacyControls(p))
                .playToClient(ODMHookSyncPayload.TYPE, ODMHookSyncPayload.STREAM_CODEC, (p, c) -> ODMClient.hooks(p))
                .playToClient(Motion.TYPE, Motion.CODEC, (p, c) -> ODMClient.motion(p))
                .playToClient(Torpedo.TYPE, Torpedo.CODEC, (p, c) -> ODMClient.torpedo(p))
                .playToClient(AllowODMPayload.TYPE, AllowODMPayload.STREAM_CODEC, (p, c) -> ODMClient.allow(p.allowed()))
                .playToClient(RealisticODMPayload.TYPE, RealisticODMPayload.STREAM_CODEC, (p, c) -> RealisticODM.setEnabled(p.enabled()))
                .playToClient(GrassODMPayload.TYPE, GrassODMPayload.STREAM_CODEC, (p, c) -> ODMClient.grassHooks = p.allowed())
                .playToClient(WeatherAffectsODMPayload.TYPE, WeatherAffectsODMPayload.STREAM_CODEC, (p, c) -> ODMClient.weatherFlight = p.enabled())
                .playToClient(KineticOdmDamagePayload.TYPE, KineticOdmDamagePayload.STREAM_CODEC, (p, c) -> ODMClient.kineticDamage = p.enabled())
                .playToClient(ChargedODMAttacksPayload.TYPE, ChargedODMAttacksPayload.STREAM_CODEC, (p, c) -> ODMClient.chargedAttacks = p.enabled())
                .playToClient(BladeAnimSyncPayload.TYPE, BladeAnimSyncPayload.STREAM_CODEC, (p, c) -> ODMClient.bladeSwing(p.entityId(), p.action()))
                .playToClient(BladeBlockBrokenPayload.TYPE, BladeBlockBrokenPayload.STREAM_CODEC, (p, c) -> ODMClient.guardBroken())
                .playToClient(BladeJabPayload.TYPE, BladeJabPayload.STREAM_CODEC, (p, c) -> CameraShakeHandler.triggerStrwsFireShake(Math.abs(p.degrees()) / 4))
                .playToClient(KineticOdmImpactPayload.TYPE, KineticOdmImpactPayload.STREAM_CODEC,
                        (p, c) -> CameraShakeHandler.triggerStrwsFireShake(p.speed() / 2))
                .playToClient(ODMJamPayload.TYPE, ODMJamPayload.STREAM_CODEC, (p, c) -> ODMClient.jam(p))
                .playToClient(ReverseGripsPayload.TYPE, ReverseGripsPayload.STREAM_CODEC, (p, c) -> ODMClient.reverse(p.player(), p.reversed()));
    }

    static void swapCreativeGear(ServerPlayer player, int source) {
        if (!player.isCreative() || !player.isAlive() || player.isSpectator()
                || player.containerMenu != player.inventoryMenu || !OdmHarness.hasHarness(player)) return;
        Inventory inventory = player.getInventory();
        ItemStack equipped = OdmHarness.getGear(player);
        int slot = source;
        if (source == SetHarnessGearPayload.TAKE_TO_INVENTORY) {
            slot = inventory.getFreeSlot();
            if (slot < 0 || equipped.isEmpty()) return;
        } else if (!Inventory.isHotbarSlot(source) && source != Inventory.SLOT_OFFHAND) {
            return;
        }
        ItemStack incoming = inventory.getItem(slot);
        if (!incoming.isEmpty() && (!OdmHarness.isGear(incoming) || incoming.getCount() != 1)) return;
        if (incoming.isEmpty() && equipped.isEmpty()) return;
        OdmHarness.replaceGear(player, incoming);
        inventory.setItem(slot, equipped);
        inventory.setChanged();
        player.inventoryMenu.broadcastChanges();
    }

    @SubscribeEvent
    static void login(PlayerEvent.PlayerLoggedInEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        PacketDistributor.sendToPlayer(player, new AllowODMPayload(ODMConfig.ALLOWED.get()), new RealisticODMPayload(ODMConfig.REALISTIC.get()),
                new GrassODMPayload(ODMConfig.GRASS.get()), new WeatherAffectsODMPayload(ODMConfig.WEATHER.get()),
                new KineticOdmDamagePayload(ODMConfig.KINETIC.get()), new ChargedODMAttacksPayload(ODMConfig.CHARGED.get()),
                new LegacyControls(ODMConfig.LEGACY_CONTROLS.get(), ODMConfig.LEGACY_TORPEDO.get(), ODMConfig.LEGACY_REEL.get(),
                        ODMConfig.REALISTIC_RESOURCES.get()));
        ODMSkills.sync(player, 0);
    }

    @SubscribeEvent
    static void track(PlayerEvent.StartTracking event) {
        if (!(event.getEntity() instanceof ServerPlayer watcher) || !(event.getTarget() instanceof ServerPlayer target)) return;
        PacketDistributor.sendToPlayer(watcher, new ReverseGripsPayload(target.getUUID(),
                ODMSkills.active(target, ODMSkills.Skill.REVERSE_GRIP)));
        ODMBladeCombat.syncTracking(watcher, target);
        ODMFlight.syncTracking(watcher, target);
    }

    record LegacyControls(boolean releaseGuardCharge, boolean torpedo, boolean reel, boolean realisticResources) implements CustomPacketPayload {
        static final Type<LegacyControls> TYPE = new Type<>(OdmItems.id("odm_legacy_controls"));
        static final StreamCodec<FriendlyByteBuf, LegacyControls> CODEC = StreamCodec.of(
                (buf, packet) -> {
                    buf.writeBoolean(packet.releaseGuardCharge);
                    buf.writeBoolean(packet.torpedo);
                    buf.writeBoolean(packet.reel);
                    buf.writeBoolean(packet.realisticResources);
                },
                buf -> new LegacyControls(buf.readBoolean(), buf.readBoolean(), buf.readBoolean(), buf.readBoolean()));
        @Override public Type<LegacyControls> type() { return TYPE; }
    }

    record Motion(int entity, long tick, int sequence, Vec3 position, Vec3 velocity, ODMFlightPhysics.State physics,
                  int gas, boolean controlling, boolean torpedo, boolean onGround, boolean closed,
                  ODMAdvancedPhysics.State advanced, ODMAdvancedPhysics.Torpedo torpedoDrive)
            implements CustomPacketPayload {
        static final Type<Motion> TYPE = new Type<>(net.minecraft.resources.ResourceLocation.fromNamespaceAndPath(ShenronMod.MODID, "odm_motion"));
        static final StreamCodec<FriendlyByteBuf, Motion> CODEC = StreamCodec.of((buf, p) -> {
            buf.writeVarInt(p.entity);
            buf.writeVarLong(p.tick);
            buf.writeVarInt(p.sequence);
            buf.writeVec3(p.position);
            buf.writeVec3(p.velocity);
            buf.writeDouble(p.physics.boost());
            buf.writeDouble(p.physics.up());
            buf.writeVarInt(p.physics.dualTicks() + 1);
            buf.writeVec3(p.physics.momentum());
            buf.writeVarInt(p.physics.coastAge() + 1);
            buf.writeBoolean(p.physics.ropeAnchor() != null);
            if (p.physics.ropeAnchor() != null) buf.writeVec3(p.physics.ropeAnchor());
            buf.writeDouble(p.physics.ropeLength());
            buf.writeVarInt(p.physics.gasTicks());
            buf.writeBoolean(p.physics.perching());
            buf.writeVarInt(p.gas);
            buf.writeBoolean(p.controlling);
            buf.writeBoolean(p.torpedo);
            buf.writeBoolean(p.onGround);
            buf.writeBoolean(p.closed);
            buf.writeBoolean(p.advanced != null);
            if (p.advanced != null) {
                writeAdvanced(buf, p.advanced);
                buf.writeByte(p.torpedoDrive.ticks());
                buf.writeByte(p.torpedoDrive.cooldown());
                buf.writeBoolean(p.torpedoDrive.armed());
            }
        }, buf -> {
            int entity = buf.readVarInt();
            long tick = buf.readVarLong();
            int sequence = buf.readVarInt();
            Vec3 position = buf.readVec3(), velocity = buf.readVec3();
            var state = new ODMFlightPhysics.State(buf.readDouble(), buf.readDouble(), buf.readVarInt() - 1,
                    buf.readVec3(), buf.readVarInt() - 1, buf.readBoolean() ? buf.readVec3() : null,
                    buf.readDouble(), buf.readVarInt(), buf.readBoolean());
            int gas = buf.readVarInt();
            boolean controlling = buf.readBoolean(), torpedo = buf.readBoolean(), grounded = buf.readBoolean(), closed = buf.readBoolean();
            var advanced = buf.readBoolean() ? readAdvanced(buf) : null;
            var drive = advanced == null ? ODMAdvancedPhysics.Torpedo.READY
                    : new ODMAdvancedPhysics.Torpedo(buf.readUnsignedByte(), buf.readUnsignedByte(), buf.readBoolean());
            return new Motion(entity, tick, sequence, position, velocity, state, gas, controlling, torpedo, grounded, closed, advanced, drive);
        });
        @Override public Type<Motion> type() { return TYPE; }
    }

    private static void writeAdvanced(FriendlyByteBuf buf, ODMAdvancedPhysics.State state) {
        buf.writeDouble(state.pressure());
        buf.writeVec3(state.thrust());
        buf.writeVarInt(state.fraction());
        writeRope(buf, state.left());
        writeRope(buf, state.right());
        buf.writeEnum(state.mode());
        buf.writeByte(state.ignition());
        buf.writeByte(state.burst());
        buf.writeByte(state.cooldown());
        buf.writeByte(state.coast());
        buf.writeByte(state.launch());
        buf.writeDouble(state.launchY());
        buf.writeVec3(state.wall());
        buf.writeByte(state.wallTicks());
        buf.writeBoolean(state.kicked());
        buf.writeByte(state.impactCooldown());
        buf.writeByte(state.modeTicks());
    }

    private static ODMAdvancedPhysics.State readAdvanced(FriendlyByteBuf buf) {
        return new ODMAdvancedPhysics.State(buf.readDouble(), buf.readVec3(), buf.readVarInt(), readRope(buf), readRope(buf),
                buf.readEnum(ODMAdvancedPhysics.Mode.class), buf.readUnsignedByte(), buf.readUnsignedByte(), buf.readUnsignedByte(),
                buf.readUnsignedByte(), buf.readUnsignedByte(), buf.readDouble(), buf.readVec3(), buf.readUnsignedByte(), buf.readBoolean(),
                buf.readUnsignedByte(), buf.readUnsignedByte());
    }

    private static void writeRope(FriendlyByteBuf buf, ODMAdvancedPhysics.Rope rope) {
        buf.writeBoolean(rope != null);
        if (rope == null) return;
        var anchor = rope.anchor();
        buf.writeVarInt(anchor.castId());
        buf.writeVec3(anchor.point());
        buf.writeVec3(anchor.previous());
        buf.writeCollection(anchor.wraps(), (b, point) -> b.writeVec3(point));
        buf.writeVec3(rope.attachment());
        buf.writeDouble(rope.length());
        buf.writeDouble(rope.targetLength());
        buf.writeDouble(rope.reelVelocity());
        buf.writeDouble(rope.tension());
        buf.writeDouble(rope.slack());
        buf.writeDouble(rope.compliance());
        buf.writeByte(rope.age());
    }

    private static ODMAdvancedPhysics.Rope readRope(FriendlyByteBuf buf) {
        if (!buf.readBoolean()) return null;
        int cast = buf.readVarInt();
        Vec3 point = buf.readVec3(), previous = buf.readVec3();
        java.util.List<Vec3> wraps = buf.readCollection(FriendlyByteBuf.limitValue(java.util.ArrayList<Vec3>::new, 5), FriendlyByteBuf::readVec3);
        var anchor = new ODMAdvancedPhysics.Anchor(cast, point, previous, java.util.List.copyOf(wraps));
        return new ODMAdvancedPhysics.Rope(anchor, buf.readVec3(), buf.readDouble(), buf.readDouble(), buf.readDouble(),
                buf.readDouble(), buf.readDouble(), buf.readDouble(), buf.readUnsignedByte());
    }

    record Torpedo(int entity, boolean active) implements CustomPacketPayload {
        static final Type<Torpedo> TYPE = new Type<>(OdmItems.id("odm_torpedo"));
        static final StreamCodec<FriendlyByteBuf, Torpedo> CODEC = StreamCodec.of((buf, p) -> {
            buf.writeVarInt(p.entity);
            buf.writeBoolean(p.active);
        }, buf -> new Torpedo(buf.readVarInt(), buf.readBoolean()));
        @Override public Type<Torpedo> type() { return TYPE; }
    }
}
