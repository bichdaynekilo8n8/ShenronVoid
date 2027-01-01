package com.bich.shenron.world.fracture;

import io.netty.buffer.Unpooled;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.GlobalPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.core.RegistryAccess;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.level.Level;
import org.junit.jupiter.api.Test;

import java.util.ArrayDeque;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class FracturePresentationTest {
    @Test
    void timelinesKeepTheirAuthoritativeBoundaries() {
        assertArrayEquals(new int[]{100, 200, 440, 600}, new int[]{
                FractureTimeline.VICTORY, FractureTimeline.ASSEMBLY, FractureTimeline.CLAIM, FractureTimeline.END});
        assertEquals(200, RelicChannel.DURATION);
        assertEquals(240, RelicEnergy.ABSORPTION_TICKS);
        assertEquals(140, GuardianScenes.CONVERGENCE_TICKS);
        assertEquals(100, GatewayRitualTimeline.CLOSE);
        assertEquals(72, GatewayRitualTimeline.FAILURE);
        var phases = GatewayRitualTimeline.Phase.values();
        int[] first = {0, 160, 400, 480, 560, 700, 1000, 1200, 1435};
        int[] reopen = {0, 64, 142, 158, 174, 235, 394, 495, 648};
        assertEquals(1500, UnknownGateway.DURATION);
        assertEquals(720, UnknownGateway.REOPEN_DURATION);
        for (int i = 0; i < phases.length; i++) {
            assertEquals(first[i], GatewayRitualTimeline.at(UnknownGateway.DURATION, phases[i]));
            assertEquals(reopen[i], GatewayRitualTimeline.at(UnknownGateway.REOPEN_DURATION, phases[i]));
            assertEquals(first[i], GatewayRitualTimeline.canonicalAge(UnknownGateway.REOPEN_DURATION, reopen[i]));
        }
        for (var style : GuardianAwakening.values()) {
            assertEquals(GuardianAwakening.Stage.ENERGY_INFUSION, style.stage(style.infusion));
            assertEquals(GuardianAwakening.Stage.BODY_TRANSFORMATION, style.stage(style.transform));
            assertEquals(GuardianAwakening.Stage.ENERGY_COMPRESSION, style.stage(style.compression));
            assertEquals(GuardianAwakening.Stage.EXPLOSION, style.stage(style.burst));
            assertEquals(GuardianAwakening.Stage.AWAKENED_REVEAL, style.stage(style.reveal()));
            assertEquals(GuardianAwakening.Stage.COMPLETED, style.stage(168));
        }
    }

    @Test
    void domainCuesUseScaledTimelinesAndRetainSignalGeometryOnTheWire() {
        int[] canonical = {240, 280, 360};
        int[] release = {84, 98, 80};
        for (var energy : RelicEnergy.values()) {
            int i = energy.ordinal();
            var field = new SovereignDomain(new UUID(2, 3), new UUID(4, 5), energy, new Vec3(3, 68, -9),
                    64, 48, DomainTimeline.State.ACTIVE, 120, 601, 3, canonical[i] * 2, 100);
            assertEquals(canonical[i], field.canonicalTicks());
            assertEquals(release[i] * 2, field.releaseTick());
            if (energy == RelicEnergy.ETERNITY) assertEquals(520, field.at(260));
            for (var kind : DomainSignal.Kind.values()) {
                var signal = new DomainSignal(kind, field.center(), 600, 3, true, kind == DomainSignal.Kind.RESURRECTION);
                var packet = new DomainPacket(field, 8, signal, 14, 602, 0);
                var bytes = new RegistryFriendlyByteBuf(Unpooled.buffer(), RegistryAccess.EMPTY);
                try {
                    DomainPacket.STREAM.encode(bytes, packet);
                    var received = DomainPacket.STREAM.decode(bytes);
                    assertEquals(packet, received);
                    assertFalse(bytes.isReadable());
                    for (int lane = 0; lane < signal.count(); lane++)
                        assertEquals(signal.point(lane), received.signal().point(lane));
                } finally {
                    bytes.release();
                }
            }
        }
        var roots = new DomainSignal(DomainSignal.Kind.ROOTS, Vec3.ZERO, 0, 3, false);
        assertEquals(9, roots.count());
        assertEquals(new Vec3(4, 0, Math.sin(8) * 2), roots.point(8));
        assertEquals(3, new DomainSignal(DomainSignal.Kind.STORM, Vec3.ZERO, 0, 3, false).radius(0));
    }

    @Test
    void eternitySnapshotCarriesRealConstructionAndCinematicProgress() {
        var field = new SovereignDomain(new UUID(11, 12), new UUID(13, 14), RelicEnergy.ETERNITY,
                new Vec3(21.5, 64, -8.5), 256, 0, DomainTimeline.State.FORMING, 100, 100, 1, 360, 120);
        var towers = java.util.stream.IntStream.range(0, 20)
                .mapToObj(i -> new Vec3(21.5 + i * 8, 81 + i, -8.5)).toList();
        var expected = new DomainPacket(field, 3, null, 12, 441, 68, 319, towers);
        var buf = new RegistryFriendlyByteBuf(Unpooled.buffer(), RegistryAccess.EMPTY);
        try {
            DomainPacket.STREAM.encode(buf, expected);
            assertEquals(expected, DomainPacket.STREAM.decode(buf));
            assertFalse(buf.isReadable());
        } finally {
            buf.release();
        }
    }

    @Test
    void nativeGatewayPacketCarriesPausedRitualAndExistingAperture() {
        var base = new BlockPos(20, 80, -12);
        var opening = new UnknownGatewayPacket.Scene(UnknownGatewayPacket.Stage.OPENING, base, base.above(2),
                Direction.EAST, 813, 1500, List.of(base.north(8), base.south(8), base.east(8)),
                14, false, 63, true, true, true);
        var existing = new UnknownGatewayPacket.Scene(UnknownGatewayPacket.Stage.CLOSING, base.east(20), base,
                Direction.WEST, 14, 100, List.of(), 8, false);
        var packet = new UnknownGatewayPacket(opening, 2, existing);
        var bytes = new RegistryFriendlyByteBuf(Unpooled.buffer(), RegistryAccess.EMPTY);
        try {
            UnknownGatewayPacket.CODEC.encode(bytes, packet);
            assertEquals(packet, UnknownGatewayPacket.CODEC.decode(bytes));
            assertFalse(bytes.isReadable());
        } finally {
            bytes.release();
        }
        assertEquals(813, opening.age(30, .5f));
        assertEquals(44.5, existing.age(30, .5f));
        assertEquals(100, existing.age(120, 0));
    }

    @Test
    void gatewayRequiresAPlaneCrossingInsideTheAperture() {
        for (var facing : Direction.Plane.HORIZONTAL) {
            var site = new GatewayGeometry.Site(new BlockPos(24, 71, -8), facing, false);
            var normal = Vec3.atLowerCornerOf(facing.getNormal());
            var side = Vec3.atLowerCornerOf(facing.getClockWise().getNormal());
            var middle = Vec3.atBottomCenterOf(site.base()).add(0, 3, 0);
            var from = middle.add(normal.scale(12));
            var to = middle.subtract(normal.scale(17));
            assertTrue(GatewayGeometry.crosses(site, from, to, 1.8));
            assertTrue(GatewayGeometry.crosses(site, to, from, 1.8));
            assertFalse(GatewayGeometry.crosses(site, from, from, 1.8));
            assertFalse(GatewayGeometry.crosses(site, from, middle.add(normal.scale(.01)), 1.8));
            assertFalse(GatewayGeometry.crosses(site, from.add(side.scale(3.5)), to.add(side.scale(3.5)), 1.8));
            assertFalse(GatewayGeometry.crosses(site, from.add(0, 8, 0), to.add(0, 8, 0), 1.8));
            assertFalse(GatewayGeometry.crosses(site, from.add(0, -5, 0), to.add(0, -5, 0), 1.8));
        }
    }

    @Test
    void migratedGatewayKeepsItsLegacyAperture() {
        var site = new GatewayGeometry.Site(BlockPos.ZERO, Direction.NORTH, true);
        var from = new Vec3(.5, 0, 3);
        var to = new Vec3(.5, 0, -3);
        assertTrue(GatewayGeometry.crosses(site, from, to, 1.8));
        assertFalse(GatewayGeometry.crosses(site, from.add(.92, 0, 0), to.add(.92, 0, 0), 1.8));
        assertFalse(GatewayGeometry.crosses(site, from.add(0, 2, 0), to.add(0, 2, 0), 1.8));
    }

    @Test
    void legacySavedPortalRetainsItsPositionWithoutAnActivationTimestamp() {
        var saved = new CompoundTag();
        var position = GlobalPos.of(Level.OVERWORLD, new BlockPos(-107, 77, 43));
        saved.put("Portal", GlobalPos.CODEC.encodeStart(NbtOps.INSTANCE, position).getOrThrow());
        saved.putBoolean("Opened", true);
        var data = FractureData.load(saved, RegistryAccess.EMPTY);
        assertTrue(data.opened);
        assertTrue(data.gatewayLegacy);
        assertEquals(position, data.portal);
        assertEquals(-1, data.gatewayActivatedAt);
        assertEquals(UnknownGateway.LEGACY_DURATION, data.ritualDuration);

        data.gatewayClosingAt = 5100;
        var restored = FractureData.load(data.save(new CompoundTag(), RegistryAccess.EMPTY), RegistryAccess.EMPTY);
        assertEquals(5100, restored.gatewayClosingAt);
        assertEquals(position, restored.portal);
        assertTrue(restored.gatewayLegacy);
    }

    @Test
    void reorderedReadinessAndStopCannotRetireAnotherCast() {
        var link = new FracturePacket.Link(new UUID(7, 21), 4, true);
        var effects = new ArrayDeque<FracturePacket.ActiveEffect>();
        var active = effect(FracturePacket.Kind.RELIC_CHANNEL, link, 100);
        effects.add(new FracturePacket.ActiveEffect(active, 102));
        assertFalse(FracturePacket.replaceLink(effects, effect(FracturePacket.Kind.RELIC_TARGET, link, 110)));
        assertFalse(FracturePacket.replaceLink(effects, effect(FracturePacket.Kind.RELIC_STOP, link, 82)));
        assertEquals(active, effects.getFirst().effect());
        assertFalse(FracturePacket.replaceLink(effects, effect(FracturePacket.Kind.RELIC_STOP, link, 100)));
        assertTrue(effects.isEmpty());
    }

    private static FracturePacket.Effect effect(FracturePacket.Kind kind, FracturePacket.Link link, long start) {
        return new FracturePacket.Effect(kind, Vec3.ZERO, 5, Vec3.ZERO, RelicEnergy.ABYSSAL,
                1, start, 0, 0, null, link);
    }
}
