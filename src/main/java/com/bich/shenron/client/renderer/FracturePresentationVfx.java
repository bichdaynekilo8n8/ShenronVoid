package com.bich.shenron.client.renderer;

import com.bich.shenron.world.altar.CovenantClientConfig;
import com.bich.shenron.world.fracture.RelicEnergy;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.phys.Vec3;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

/** Shared effect leases for guardian and domain presentation. */
final class FracturePresentationVfx {
    private static final Set<VfxDirector.Key> active = new HashSet<>();
    private static final Set<VfxDirector.Key> seen = new HashSet<>();

    static void tick(ClientLevel level) {
        var mc = Minecraft.getInstance();
        long now = level.getGameTime();
        if (mc.player != null) {
            DomainClient.tick(mc);
            PhenomenonPresentation.tick(mc);
            GuardianAwakeningVfx.photon(level);
            GuardianCombatVfx.tick(level);
        }
        for (var key : active) if (!seen.contains(key)) SharedVfx.stop(level, key, now, 0);
        active.clear();
        active.addAll(seen);
        seen.clear();
    }

    static String style(RelicEnergy energy) {
        return energy == null ? "relic/silver" : switch (energy) {
            case ABYSSAL -> "relic/abyssal";
            case DESTRUCTION -> "relic/destruction";
            case ETERNITY -> "relic/eternity";
        };
    }

    static void point(ClientLevel level, String preset, UUID owner, long cast, int lane, Vec3 at, double radius, double gain) {
        if (SharedVfx.finite(at)) lease(level, preset, owner, cast, lane, new VfxAttachment.World(at), null, radius, gain);
    }

    static void stream(ClientLevel level, String preset, UUID owner, long cast, int lane, Vec3 from, Vec3 to,
                       double radius, double gain) {
        if (!SharedVfx.finite(from) || !SharedVfx.finite(to) || from.distanceToSqr(to) < .001) return;
        lease(level, preset, owner, cast, lane, new VfxAttachment.World(from), new VfxAttachment.World(to), radius, gain);
    }

    static void lease(ClientLevel level, String preset, UUID owner, long cast, int lane, VfxAttachment from,
                      VfxAttachment to, double radius, double gain) {
        lease(level, preset, owner, cast, lane, from, to, radius, gain, false, null, -1);
    }

    static void lease(ClientLevel level, String preset, UUID owner, long cast, int lane, VfxAttachment from,
                      VfxAttachment to, double radius, double gain, boolean distortion, Integer rgb, long started) {
        if (gain <= .015 || radius <= .01) return;
        var key = CombatVfxReceipts.key(preset, owner, cast, lane);
        seen.add(key);
        var options = options(to, radius, gain, true, rgb).withDistortion(distortion);
        if (started < 0) SharedVfx.sustain(level, key, from, options);
        else VfxDirector.snapshot(level, key, level.getGameTime(), started, from, options);
    }

    static void once(ClientLevel level, String preset, UUID owner, long cast, int lane, long start,
                     Vec3 at, double radius, double gain) {
        if (!SharedVfx.finite(at) || start < 0 || gain <= .015) return;
        var key = CombatVfxReceipts.key(preset, owner, cast, lane);
        SharedVfx.update(level, key, start, start, SharedVfx.seed(key), new VfxAttachment.World(at),
                options(null, radius, gain, false, null));
    }

    private static SharedVfx.Options options(VfxAttachment to, double radius, double gain, boolean continuous, Integer rgb) {
        double intensity = Math.clamp(gain, 0, 1.6);
        return new SharedVfx.Options(to, null, continuous ? SharedVfx.Playback.CONTINUOUS : SharedVfx.Playback.ONCE,
                24, Math.max(1, radius / 32), 0, rgb, new SharedVfx.Envelope(intensity, intensity, intensity, SharedVfx.Easing.LINEAR),
                SharedVfx.Lod.AUTO, null, false, false, false).withRadius(Math.clamp(radius, .01, 32));
    }

    static void clear() {
        GuardianCombatVfx.clear();
        active.clear();
        seen.clear();
    }

    private FracturePresentationVfx() {}
}
