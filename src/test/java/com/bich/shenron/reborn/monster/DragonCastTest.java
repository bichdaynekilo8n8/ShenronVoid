package com.bich.shenron.reborn.monster;

import net.neoforged.neoforge.network.connection.ConnectionType;
import com.bich.shenron.reborn.monster.ai.Action;
import com.bich.shenron.reborn.monster.ai.FlightPose;
import com.mojang.serialization.JsonOps;
import io.netty.buffer.Unpooled;
import java.util.ArrayList;
import net.minecraft.core.RegistryAccess;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class DragonCastTest {
    @Test
    void lateTrackingRetainsLockedCrystalImpact() {
        var marks = new ArrayList<DragonCast.Mark>();
        marks.add(new DragonCast.Mark(DragonCast.Shape.BEAM, new Vec3(4, 80, 12), new Vec3(-3, 67, 14), 44, 52, .82f, 13));
        var snapshot = new DragonCast(Action.CRYSTAL_RESONANCE, 1200, 2, 9100, marks);
        marks.clear();
        var wire = new RegistryFriendlyByteBuf(Unpooled.buffer(), RegistryAccess.EMPTY, ConnectionType.OTHER);
        try {
            DragonCast.CODEC.encode(wire, snapshot);
            assertEquals(snapshot, DragonCast.CODEC.decode(wire));
            assertEquals(0, wire.readableBytes());
        } finally {
            wire.release();
        }
    }

    @Test
    void exhaustedDeadlineAndUltimateSurviveSaveAndOldDataStillLoads() {
        var data = new ServerData();
        data.ultimateUsed = true;
        data.exhaustedUntil = 1540;
        data.readyAt.put(Action.FALL_OF_ETERNITY.key, 2540L);
        var json = ServerData.CODEC.encodeStart(JsonOps.INSTANCE, data).getOrThrow().getAsJsonObject();
        var loaded = ServerData.CODEC.parse(JsonOps.INSTANCE, json).getOrThrow();
        assertTrue(loaded.ultimateUsed);
        assertEquals(1540, loaded.exhaustedUntil);
        assertFalse(loaded.ready(Action.FALL_OF_ETERNITY.key, 2539));
        json.remove("eternity_ultimate");
        json.remove("eternity_exhausted");
        var older = ServerData.CODEC.parse(JsonOps.INSTANCE, json).getOrThrow();
        assertFalse(older.ultimateUsed);
        assertEquals(0, older.exhaustedUntil);
        assertEquals(loaded.readyAt, older.readyAt);
    }

    @Test
    void everyManeuverUsesFiniteAnimatedMouthSocket() {
        var pose = new FlightPose(43, 0, 0, 0, 0);
        for (Action action : Action.values()) {
            if (!action.maneuver()) continue;
            for (var socket : DragonSockets.Socket.values()) {
                var start = DragonSockets.offset(pose, action, 0, .2, socket);
                var impact = DragonSockets.offset(pose, action, action.impact, .2, socket);
                assertTrue(Double.isFinite(start.lengthSqr() + impact.lengthSqr()), action.key + " " + socket);
            }
        }
    }
}
