package com.bich.shenron.world.fracture;

import com.bich.shenron.ShenronMod;
import com.bich.shenron.world.UnknownRealm;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.level.ChunkPos;
import net.neoforged.fml.ModList;

import java.util.UUID;

final class ImmersiveGatewayBridge {
    static final String MOD = "immersive_portals_core";
    private static final TicketType<UUID> ARRIVAL = TicketType.create("shenron_gateway", UUID::compareTo);
    private static Boolean available;

    private ImmersiveGatewayBridge() {}

    static boolean available() {
        if (available == null) {
            var mod = ModList.get().getModContainerById(MOD);
            available = mod.isPresent() && mod.get().getModInfo().getVersion().toString().equals("6.0.7");
            if (!available) ShenronMod.LOGGER.info("Unknown Gateway: Immersive Portals 6.0.7 unavailable. Using the native rift and safe travel.");
        }
        return available;
    }

    static final class Link {
        private final UUID ticketOwner = UUID.randomUUID();
        private ServerLevel realm;
        private ChunkPos ticket;
        private GatewayGeometry.Site arrival;
        private GatewayGeometry.Site source;
        private ImmersiveGatewayPortals pair;

        void preload(ServerLevel destination) {
            if (realm != null || destination == null) return;
            realm = destination;
            ticket = new ChunkPos(UnknownRealm.arrival(realm));
            realm.getChunkSource().addRegionTicket(ARRIVAL, ticket, 2, ticketOwner);
        }

        GatewayGeometry.Site arrival() { return arrival; }
        boolean attached() { return pair != null && pair.alive(); }

        // The forming tear shows the destination from the Overworld. The old return stays
        // authoritative until activation retires the previous link.
        boolean preview(ServerLevel origin, GatewayGeometry.Site site, double spread) {
            return refresh(origin, site, spread, false, false);
        }

        boolean update(ServerLevel origin, GatewayGeometry.Site site, double spread, boolean enabled) {
            return refresh(origin, site, spread, enabled, true);
        }

        private boolean refresh(ServerLevel origin, GatewayGeometry.Site site, double spread, boolean enabled, boolean paired) {
            if (realm == null || !available()) return false;
            if (source != null && !source.equals(site)) {
                discardPair();
                arrival = null;
            }
            source = site;
            if (arrival == null || !GatewayGeometry.portalApproach(realm, arrival)) {
                discardPair();
                arrival = GatewayGeometry.realmAperture(realm, UnknownRealm.arrival(realm), site);
            }
            if (arrival == null || !realm.areEntitiesLoaded(ChunkPos.asLong(arrival.base()))
                    || !origin.areEntitiesLoaded(ChunkPos.asLong(site.base())) || !GatewayGeometry.portalApproach(origin, site)) {
                discardPair();
                return false;
            }
            if (spread < .015) {
                discardPair();
                return false;
            }
            if (!attached()) {
                discardPair();
                pair = ImmersiveGatewayPortals.create(origin, site, realm, arrival, spread, enabled);
            }
            if (pair == null) return false;
            pair.update(spread, enabled);
            if (paired && !pair.ensureReturn()) {
                discardPair();
                return false;
            }
            return true;
        }

        boolean landingReady() { return realm != null && UnknownRealm.gatewayArrivalReady(realm); }

        boolean destinationSafe() { return arrival != null && GatewayGeometry.portalApproach(realm, arrival); }

        private void discardPair() {
            if (pair != null) pair.close();
            pair = null;
        }

        void close() {
            discardPair();
            if (realm != null) realm.getChunkSource().removeRegionTicket(ARRIVAL, ticket, 2, ticketOwner);
            realm = null;
            ticket = null;
            source = null;
            arrival = null;
        }
    }
}
