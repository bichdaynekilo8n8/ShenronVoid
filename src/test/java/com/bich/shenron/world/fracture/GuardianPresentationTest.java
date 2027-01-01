package com.bich.shenron.world.fracture;

import net.neoforged.neoforge.network.connection.ConnectionType;
import com.bich.shenron.reborn.monster.DragonPhase2;
import com.bich.shenron.reborn.monster.DragonPhase3;
import com.bich.shenron.reborn.monster.Laser;
import io.netty.buffer.Unpooled;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import static com.bich.shenron.world.fracture.AbyssalCombat.*;
import static org.junit.jupiter.api.Assertions.*;

class GuardianPresentationTest {
    @Test
    void theImpactReceiptAndEncounterRestoreTheSameAwakeningClock() {
        for (var energy:RelicEnergy.values()) {
            var style = GuardianAwakening.forEnergy(energy);
            assertEquals(RelicFlight.Stage.DETECT, RelicFlight.stage(-1,false,style));
            assertEquals(RelicFlight.Stage.CHARGE, RelicFlight.stage(RelicFlight.CHARGE-.1,false,style));
            assertEquals(RelicFlight.Stage.FLIGHT, RelicFlight.stage(RelicFlight.CHARGE,false,style));
            assertEquals(RelicFlight.Stage.IMPACT, RelicFlight.stage(0,true,style));
            assertEquals(RelicFlight.Stage.INFUSION, RelicFlight.stage(style.infusion,true,style));
            assertEquals(RelicFlight.Stage.TRANSFORMATION, RelicFlight.stage(style.transform,true,style));
            assertEquals(RelicFlight.Stage.COMPRESSION, RelicFlight.stage(style.compression,true,style));
            assertEquals(RelicFlight.Stage.RELEASE, RelicFlight.stage(style.burst,true,style));
            assertEquals(RelicFlight.Stage.PHASE_1, RelicFlight.stage(168,true,style));
        }

        var origin = new Vec3(-3,70,9);
        var id = new java.util.UUID(1,7);
        var trial = new GuardianEncounter(id,300,origin,net.minecraft.core.BlockPos.containing(origin));
        trial.impact = origin.add(1.1,.2,-.3);
        var saved = GuardianEncounter.load(trial.save());
        assertEquals(trial.impact, saved.impact);
        assertEquals(300,saved.started);
        var source = new FracturePacket.Source(14,id);
        var effect = new FracturePacket.Effect(FracturePacket.Kind.AWAKENING,origin,14,trial.impact,RelicEnergy.ETERNITY,
                1,trial.started,23,0,null,null,source);
        var bytes = new net.minecraft.network.RegistryFriendlyByteBuf(Unpooled.buffer(),net.minecraft.core.RegistryAccess.EMPTY, ConnectionType.OTHER);
        try {
            FracturePacket.CODEC.encode(bytes,new FracturePacket(true,true,true,0,false,false,null,effect));
            assertEquals(effect,FracturePacket.CODEC.decode(bytes).effect());
            assertFalse(bytes.isReadable());
        } finally {
            bytes.release();
        }
    }

    @Test
    void wardenDesignsFollowTheAuthoritativeSchedules() {
        int[] techniques = {SWIPE, SEIZE, SLAM, ROAR, SONIC, SPIKES, LEAP, BURROW, GRASP, ECHO,
                HARVEST, TOTEMS, BEAM, REND, FISSURE, BARRAGE, ENCLOSURE, CASCADE, HEART};
        for (int phase = 1; phase <= 3; phase++)
            for (int technique : techniques) {
                var design = AbyssalCues.design(technique);
                var clock = AbyssalTiming.timeline(technique, phase);
                assertNotNull(design, "Missing Warden technique " + technique);
                assertTrue(clock.release() < clock.duration());
                assertTrue(AbyssalCues.beat(technique, phase, 0) >= 0);
                for (int i = 0; i < design.beats(); i++) {
                    int beat = AbyssalCues.beat(technique, phase, i);
                    assertTrue(beat < 0 || beat >= clock.release() && beat < clock.duration());
                }
            }
    }

    @Test
    void witherPresentationUsesTheReleaseInItsCombatSnapshot() {
        for (var skill : new GuardianAttack[]{GuardianAttack.LASER, GuardianAttack.CHARGE, GuardianAttack.BARRAGE,
                GuardianAttack.SKULLS, GuardianAttack.POSSESSION, GuardianAttack.LIGHTNING}) {
            for (int phase = 1; phase <= 3; phase++) {
                var profile = WitherPhaseProfile.of(phase);
                var clock = new WitherCast(skill, profile, 420, profile.windup(skill, false), 1);
                var snapshot = new GuardianAppearance.Combat(skill, phase, 420,
                        new Vec3(12, 60, 12), new Vec3(12, 60, 30), 12, clock.release());
                assertEquals(clock.windup(), snapshot.witherCast().windup());
                assertFalse(snapshot.witherCast().firing(clock.windup() - 1));
                assertTrue(snapshot.witherCast().firing(clock.windup()));
                assertFalse(snapshot.witherCast().firing(clock.activeEnd()));
            }
        }
    }

    @Test
    void dragonLaserKeepsTheServerOriginAndClippedEnd() {
        assertEquals(60, DragonPhase2.TRANSITION);
        assertEquals(80, DragonPhase3.TRANSITION);
        var beam = new Laser(2, new Vec3(9.03125, 80.21875, -4.125), new Vec3(34.8125, 71.125, -8.75));
        var bytes = Unpooled.buffer();
        try {
            Laser.STREAM_CODEC.encode(bytes, beam);
            assertEquals(beam, Laser.STREAM_CODEC.decode(bytes));
            assertFalse(bytes.isReadable());
        } finally {
            bytes.release();
        }
    }
}
