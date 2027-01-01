package com.bich.shenron.odm;

import com.bich.shenron.odm.network.ODMHookUpdatePayload;
import io.netty.buffer.Unpooled;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class ODMInputPacketTest {
    @Test void roundTripPreservesInputsAndRejectsOlderFrames() {
        var packet = new ODMHookUpdatePayload(ODMHookUpdatePayload.HOLD_LEFT | ODMHookUpdatePayload.BOOST,
                ODMHookUpdatePayload.LEFT, 12, -.5f, 1,
                new ODMHookUpdatePayload.Aim(new Vec3(0, .5, 0), new Vec3(0, 0, 1)), 30);
        var buffer = new FriendlyByteBuf(Unpooled.buffer());
        try {
            ODMHookUpdatePayload.STREAM_CODEC.encode(buffer, packet);
            var decoded = ODMHookUpdatePayload.STREAM_CODEC.decode(buffer);
            assertEquals(packet, decoded);
            assertEquals(0, buffer.readableBytes());
            assertTrue(decoded.succeeds(11, 30));
            assertFalse(decoded.succeeds(12, 30));
            assertFalse(decoded.succeeds(11, 31));
        } finally {
            buffer.release();
        }
    }
}
