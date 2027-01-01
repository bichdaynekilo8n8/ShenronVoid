package com.bich.shenron.world.fracture;

import net.neoforged.neoforge.network.connection.ConnectionType;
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
        assertTrue(RelicFlight.CHARGE >= 6 && RelicFlight.CHARGE <= 12);
        assertEquals(RelicFlight.TIMEOUT, FracturePacket.Kind.RELIC_CHANNEL.duration());
        assertEquals(240, RelicEnergy.ABSORPTION_TICKS);
        assertEquals(140, GuardianScenes.CONVERGENCE_TICKS);
        assertEquals(60, GatewayRitualTimeline.CLOSE);
        assertEquals(36, GatewayRitualTimeline.FAILURE);
        var phases = GatewayRitualTimeline.Phase.values();
        int[] first = {0,60,160,260,360,460,580,640,700,800};
        int[] reopen = {0,22,59,94,127,162,217,246,269,316};
        assertEquals(900, UnknownGateway.DURATION);
        assertEquals(360, UnknownGateway.REOPEN_DURATION);
        for (int i = 0; i < phases.length; i++) {
            assertEquals(first[i], GatewayRitualTimeline.at(UnknownGateway.DURATION, phases[i]));
            assertEquals(reopen[i], GatewayRitualTimeline.at(UnknownGateway.REOPEN_DURATION, phases[i]));
            assertEquals(first[i], GatewayRitualTimeline.canonicalAge(UnknownGateway.REOPEN_DURATION, reopen[i]),.00001);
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
                var bytes = new RegistryFriendlyByteBuf(Unpooled.buffer(), RegistryAccess.EMPTY, ConnectionType.OTHER);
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
        var buf = new RegistryFriendlyByteBuf(Unpooled.buffer(), RegistryAccess.EMPTY, ConnectionType.OTHER);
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
        var opening = new UnknownGatewayPacket.Scene(UnknownGatewayPacket.Stage.OPENING,base,
                Direction.EAST,7,413,800,14,63,400,true,true,0);
        var existing = new UnknownGatewayPacket.Scene(UnknownGatewayPacket.Stage.CLOSING,base.east(20),
                Direction.WEST,3,14,60,0,44,800,false,false,0);
        opening = new UnknownGatewayPacket.Scene(opening.stage(),base,opening.facing(),opening.height(),opening.elapsed(),
                opening.duration(),opening.carrierId(),opening.seed(),opening.serverStart(),true,true,0,true,
                net.minecraft.world.phys.Vec3.atCenterOf(base).add(3,1,2));
        var packet = new UnknownGatewayPacket(opening,2,existing,800);
        var bytes = new RegistryFriendlyByteBuf(Unpooled.buffer(), RegistryAccess.EMPTY, ConnectionType.OTHER);
        try {
            UnknownGatewayPacket.CODEC.encode(bytes, packet);
            assertEquals(packet, UnknownGatewayPacket.CODEC.decode(bytes));
            assertFalse(bytes.isReadable());
        } finally {
            bytes.release();
        }
        assertEquals(413, opening.age(30, .5f));
        assertEquals(44.5, existing.age(30, .5f));
        assertEquals(60, existing.age(120, 0));
    }

    @Test
    void gatewayRequiresAPlaneCrossingInsideTheAperture() {
        for (var facing : Direction.Plane.HORIZONTAL) {
            var site = new GatewayGeometry.Site(new BlockPos(24, 71, -8), facing,11);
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
    void trinityCoresStaySeparatedThenResolveToTheSamePointInBothTimelines() {
        for (int duration:new int[]{900,360}) {
            var scene=new UnknownGatewayPacket.Scene(UnknownGatewayPacket.Stage.OPENING,BlockPos.ZERO,
                    Direction.SOUTH,7,0,duration,0,158421L,40,false,false,0);
            var focus=TrinityOrbitSolver.singularity(scene);
            int fast=GatewayRitualTimeline.at(duration,GatewayRitualTimeline.Phase.ACCELERATION);
            int collapse=GatewayRitualTimeline.at(duration,GatewayRitualTimeline.Phase.CONVERGENCE);
            int silence=GatewayRitualTimeline.at(duration,GatewayRitualTimeline.Phase.DIMENSIONAL_ECLIPSE);
            for (int tick=fast;tick<collapse;tick++) {
                var a=TrinityOrbitSolver.opening(scene,0,tick+.35);
                var b=TrinityOrbitSolver.opening(scene,1,tick+.35);
                assertTrue(a.distanceTo(b)>.42);
                assertTrue(a.distanceTo(TrinityOrbitSolver.opening(scene,0,tick+.36))<.02);
                assertTrue(a.y>0 && a.y<7);
            }
            for (int lane=0;lane<3;lane++) assertEquals(focus,TrinityOrbitSolver.opening(scene,lane,silence));
            assertEquals(0,GatewayRitualTimeline.aperture(duration,GatewayRitualTimeline.strike(duration)));
            assertEquals(1,GatewayRitualTimeline.aperture(duration,duration));
        }
    }

    @Test
    void migratedGatewayKeepsItsLegacyAperture() {
        var site = new GatewayGeometry.Site(BlockPos.ZERO, Direction.NORTH,3);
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
        assertEquals(3,data.gatewayHeight);
        assertEquals(position, data.portal);
        assertEquals(-1, data.gatewayActivatedAt);
        assertEquals(300,data.ritualDuration);

        data.gatewayClosingAt = 5100;
        var restored = FractureData.load(data.save(new CompoundTag(), RegistryAccess.EMPTY), RegistryAccess.EMPTY);
        assertEquals(5100, restored.gatewayClosingAt);
        assertEquals(position, restored.portal);
        assertEquals(3,restored.gatewayHeight);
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

    @Test
    void reorderedFlightSampleKeepsTheLatestPositionAndLateTrackingAge() {
        var link = new FracturePacket.Link(new UUID(4, 9), 7, false);
        var effects = new ArrayDeque<FracturePacket.ActiveEffect>();
        var older = new FracturePacket.Effect(FracturePacket.Kind.RELIC_CHANNEL, new Vec3(1, 4, 9), 5,
                new Vec3(.75, 0, .1), RelicEnergy.DESTRUCTION, 1, 100, 21, 0, null, link);
        var newer = new FracturePacket.Effect(FracturePacket.Kind.RELIC_CHANNEL, new Vec3(4, 4, 9), 5,
                new Vec3(1.25, 0, .1), RelicEnergy.DESTRUCTION, 1, 100, 24, 0, null, link);
        effects.add(new FracturePacket.ActiveEffect(newer, 125));
        assertEquals(26.5, effects.getFirst().age(126, .5));
        assertFalse(FracturePacket.replaceLink(effects, older));
        assertEquals(newer, effects.getFirst().effect());
    }

    @Test
    void sweptCoreFindsAMovingHitboxInTheMiddleOfATick() {
        var from = new Vec3(-3, 1, 0);
        var to = new Vec3(3, 1, 0);
        var finalBounds = new net.minecraft.world.phys.AABB(-.5, 0, 1.5, .5, 2, 2.5);
        assertFalse(Double.isFinite(RelicFlight.contact(from, to, finalBounds, Vec3.ZERO)));
        double impact = RelicFlight.contact(from, to, finalBounds, new Vec3(0, 0, 4));
        assertTrue(impact > .35 && impact < .6);
    }

    @Test
    void homingCatchesMovingTargetsWithBoundedAccelerationAndTurning() {
        for (var energy : RelicEnergy.values()) {
            double distance = energy==RelicEnergy.ETERNITY ? 170 : 20;
            var sample = new RelicFlight.Sample(Vec3.ZERO, Vec3.ZERO);
            boolean contacted = false;
            for (int tick=RelicFlight.CHARGE; tick<RelicFlight.TIMEOUT; tick++) {
                var aim = new Vec3(distance + tick*.17, 4+Math.sin(tick*.09)*3, Math.cos(tick*.12)*6);
                var next = RelicFlight.advance(energy,sample,aim,tick);
                assertTrue(next.velocity().length()<=sample.velocity().length()+.250001);
                assertTrue(next.velocity().length()>=sample.velocity().length()-.380001);
                if (sample.velocity().lengthSqr()>.01 && next.velocity().lengthSqr()>.01)
                    assertTrue(next.velocity().normalize().dot(sample.velocity().normalize())>=Math.cos(.501));
                var bounds = new net.minecraft.world.phys.AABB(aim,aim).inflate(1.3);
                if (Double.isFinite(RelicFlight.contact(sample.position(),next.position(),bounds,Vec3.ZERO))) {
                    contacted = true;
                    break;
                }
                sample = next;
            }
            assertTrue(contacted,"Moving target for "+energy);
        }
    }

    private static FracturePacket.Effect effect(FracturePacket.Kind kind, FracturePacket.Link link, long start) {
        return new FracturePacket.Effect(kind, Vec3.ZERO, 5, Vec3.ZERO, RelicEnergy.ABYSSAL,
                1, start, 0, 0, null, link);
    }
}
