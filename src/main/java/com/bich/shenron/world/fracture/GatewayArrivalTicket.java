package com.bich.shenron.world.fracture;

import com.bich.shenron.world.UnknownRealm;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.level.ChunkPos;

import java.util.UUID;

/** A bounded lease for the chunks around one destination. */
final class GatewayArrivalTicket implements AutoCloseable {
    private static final int LIFETIME = 1000;
    private static final int RADIUS = 2;
    private static final TicketType<UUID> ARRIVAL = TicketType.create("shenron_gateway", UUID::compareTo, LIFETIME);
    private final UUID owner = UUID.randomUUID();
    private ServerLevel level;
    private ChunkPos chunk;

    void preload(ServerLevel destination) {
        if (destination != null && level == null) preload(destination, UnknownRealm.arrival(destination));
    }

    void preload(ServerLevel destination, BlockPos position) {
        close();
        level = destination;
        chunk = new ChunkPos(position);
        level.getChunkSource().addRegionTicket(ARRIVAL, chunk, RADIUS, owner);
    }

    boolean landingReady() {
        return level != null && UnknownRealm.gatewayArrivalReady(level);
    }

    @Override
    public void close() {
        if (level != null) level.getChunkSource().removeRegionTicket(ARRIVAL, chunk, RADIUS, owner);
        level = null;
        chunk = null;
    }
}
