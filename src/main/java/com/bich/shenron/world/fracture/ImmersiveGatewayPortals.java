package com.bich.shenron.world.fracture;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;
import qouteall.imm_ptl.core.api.PortalAPI;
import qouteall.imm_ptl.core.portal.Portal;
import qouteall.imm_ptl.core.portal.PortalExtension;
import qouteall.imm_ptl.core.portal.shape.SpecialFlatPortalShape;
import qouteall.q_misc_util.my_util.Mesh2D;

import java.util.ArrayList;
import java.util.List;

/** Loaded only with the verified NeoForge API. The portal entities are rebuilt from FractureData. */
final class ImmersiveGatewayPortals {
    static final String TAG = "shenronvoid_unknown_gateway";
    private final List<Portal> portals = new ArrayList<>(4);
    private final double width;
    private double spread;
    private boolean enabled;

    private ImmersiveGatewayPortals(double width, double spread, boolean enabled) {
        this.width = width;
        this.spread = spread;
        this.enabled = enabled;
    }

    static ImmersiveGatewayPortals create(ServerLevel source, GatewayGeometry.Site from, ServerLevel realm,
                                         GatewayGeometry.Site to, double spread, boolean enabled) {
        double width = 2 * GatewayGeometry.halfWidth(from);
        double height = GatewayGeometry.height(from);
        var forward = new Portal(Portal.ENTITY_TYPE, source);
        forward.setOriginPos(center(from));
        forward.setOrientationAndSize(Vec3.atLowerCornerOf(from.facing().getCounterClockWise().getNormal()),
                new Vec3(0, 1, 0), width * spread, height);
        forward.setPortalShape(shape());
        PortalAPI.setPortalTransformation(forward, realm.dimension(), center(to), null, 1.0);

        var cluster = new ImmersiveGatewayPortals(width, spread, enabled);
        return cluster.spawnFaces(forward) ? cluster : null;
    }

    boolean ensureReturn() {
        return portals.size() == 4 || spawnFaces(PortalAPI.createReversePortal(portals.getFirst()));
    }

    // Two opposite faces are one aperture. Add the reverse aperture only on promotion to a live link.
    private boolean spawnFaces(Portal front) {
        boolean attached = false;
        try {
            for (var portal : List.of(front, PortalAPI.createFlippedPortal(front))) {
                portals.add(portal);
                portal.portalTag = TAG;
                PortalExtension.get(portal).bindCluster = false;
                portal.setTeleportable(enabled);
                portal.setInteractable(false);
                portal.setCrossPortalCollisionEnabled(enabled);
                portal.setTeleportChangesScale(false);
                portal.disableDefaultAnimation();
                PortalAPI.spawnServerEntity(portal);
                if (!portal.isAddedToLevel()) return false;
            }
            attached = true;
            return true;
        } finally {
            if (!attached) close();
        }
    }

    private static Vec3 center(GatewayGeometry.Site site) {
        return Vec3.atBottomCenterOf(site.base()).add(0, GatewayGeometry.height(site) / 2, 0);
    }

    private static SpecialFlatPortalShape shape() {
        var mesh = new Mesh2D();
        for (int i = 0; i < GatewayGeometry.APERTURE_SEGMENTS; i++) {
            double a = GatewayGeometry.HEIGHT * i / GatewayGeometry.APERTURE_SEGMENTS;
            double b = GatewayGeometry.HEIGHT * (i + 1) / GatewayGeometry.APERTURE_SEGMENTS;
            double leftA = edge(a, -1), rightA = edge(a, 1), leftB = edge(b, -1), rightB = edge(b, 1);
            double y = 2 * a / GatewayGeometry.HEIGHT - 1, z = 2 * b / GatewayGeometry.HEIGHT - 1;
            mesh.addTriangle(leftA, y, rightA, y, rightB, z);
            mesh.addTriangle(leftA, y, rightB, z, leftB, z);
        }
        return new SpecialFlatPortalShape(mesh);
    }

    private static double edge(double y, int side) {
        return (GatewayGeometry.drift(y) + side * GatewayGeometry.width(y)) / GatewayGeometry.HALF_WIDTH;
    }

    static boolean isManaged(net.minecraft.world.entity.Entity entity) {
        return entity instanceof Portal portal && TAG.equals(portal.portalTag);
    }

    boolean alive() { return portals.stream().noneMatch(Portal::isRemoved); }

    void update(double next, boolean allow) {
        if (allow == enabled && (next == spread || next != 1 && Math.abs(next - spread) < .025)) return;
        spread = next;
        enabled = allow;
        for (var portal : portals) {
            portal.setWidth(width * spread);
            portal.setTeleportable(enabled);
            portal.setCrossPortalCollisionEnabled(enabled);
            portal.reloadAndSyncToClient();
        }
    }

    void close() { portals.forEach(Portal::discard); }
}
