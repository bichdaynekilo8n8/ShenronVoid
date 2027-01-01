package com.bich.shenron.combat;

import net.neoforged.neoforge.network.connection.ConnectionType;
import io.netty.buffer.Unpooled;
import net.minecraft.core.RegistryAccess;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import java.util.List;

import static com.bich.shenron.combat.PunishmentTimeline.*;
import static org.junit.jupiter.api.Assertions.*;

class PunishmentTimelineTest {
    @Test void chargeAndRainScaleIndependently() {
        assertEquals(0, time(0, 400, 400));
        assertEquals(100, time(100, 400, 400));
        assertEquals(240, time(240, 400, 400));
        assertEquals(400, time(800, 800, 220));
        assertEquals(640, time(932, 800, 220));
        assertEquals(800, time(1020, 800, 220));
        assertEquals(15, LEAD);
        assertEquals(24, TAIL);
        for (int n : new int[]{20, 400, 2400}) {
            for (var p : Pattern.values()) {
                assertEquals(p, pattern(p.ordinal() * n / 5, n));
            }
            assertEquals(Pattern.VERDICT, pattern(n - 1, n));
        }
    }

    @Test void suppressionNeverRestartsInsideItsImmunityWindow() {
        assertFalse(hard(-1));
        assertTrue(hard(0));
        assertTrue(hard(11));
        assertFalse(hard(12));
        assertTrue(grounds(12));
        assertTrue(grounds(23));
        assertFalse(grounds(24));
        assertEquals(30, RECOVERED);
        assertTrue(immune(12));
        assertTrue(immune(30));
        assertTrue(immune(51));
        assertFalse(immune(52));
    }

    @Test void batchedWarningCarriesAuthoritativeImpactAndFootprint() {
        var anchor = new Vec3(-3, 71, 29);
        var position = new Vec3(-10.22, 73.5, 19.81);
        var beam = new PunishmentPacket.Beam(position, 9482171301L);
        var wave = new PunishmentPacket.Wave(17, 2068, List.of(beam));
        var packet = new PunishmentPacket(ResourceLocation.withDefaultNamespace("overworld"), 42, 1600, anchor,
                400, 400, 64, false, List.of(wave));
        var buffer = new RegistryFriendlyByteBuf(Unpooled.buffer(), RegistryAccess.EMPTY, ConnectionType.OTHER);
        try {
            PunishmentPacket.CODEC.encode(buffer, packet);
            assertEquals(packet, PunishmentPacket.CODEC.decode(buffer));
            assertFalse(buffer.isReadable());
            var bounds = beam.bounds(anchor);
            assertEquals(4, bounds.getXsize(), 1e-10);
            assertEquals(4, bounds.getZsize(), 1e-10);
            assertEquals(position.y, bounds.minY);
            assertEquals(135, bounds.maxY);
        } finally {
            buffer.release();
        }
    }
}
