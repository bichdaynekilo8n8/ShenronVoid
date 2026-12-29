package com.bich.shenron.client.renderer;

import com.bich.shenron.world.fracture.GatewayGeometry;
import com.bich.shenron.world.fracture.UnknownGatewayPacket.Scene;
import net.minecraft.client.Minecraft;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import static com.bich.shenron.client.renderer.GatewayVfx.*;
import static com.bich.shenron.client.renderer.SkillMeshes.Asset.*;

final class GatewayLightningVfx {
    private static final SkillMeshes.Asset[] BOLTS = {GATEWAY_BOLT_0, GATEWAY_BOLT_1, GATEWAY_BOLT_2};

    private GatewayLightningVfx() {}

    static void rim(Minecraft mc, Scene scene, Vec3 center, double spread, double alpha, double clock, double distance, boolean closing) {
        int detail = distance > 60 ? 1 : quality().arcs;
        double height = scene.legacy() ? 2.65 : GatewayGeometry.HEIGHT;
        for (int i = 0; i < detail; i++) {
            int cadence = closing ? 15 : switch (i) {
                case 1 -> 170;
                case 2 -> 300;
                case 0 -> distance < 12 ? 32 : 40;
                default -> distance < 12 ? 20 : 55;
            };
            double shifted = clock + i * 5 + (scene.seed() & 31);
            long cycle = (long) shifted / cadence;
            double random = unit(scene.seed() + cycle * 31 + i * 97);
            double jitter = closing ? 5 : i == 1 ? 70 : i == 2 ? 100 : distance < 12 ? 12 : 20;
            double tick = shifted % cadence - Math.floor(jitter*random);
            double lifespan = 2 + random * 6;
            if (tick < 0 || tick >= lifespan) continue;
            int side = ((cycle + i) & 1) == 0 ? 1 : -1;
            double t = .13 + random * .59;
            var start = edge(scene, center, t, side, spread);
            Vec3 end;
            if (i == 1 && distance < 28) {
                // Ground arc: use the actual first hit along the slanted discharge.
                var outward = Vec3.atLowerCornerOf(scene.facing().getCounterClockWise().getNormal()).scale(side);
                end = start.add(outward.scale(1.4 + random * 2)).add(0, -height - 2, 0);
                var hit = mc.level.clip(new ClipContext(start, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.ANY, mc.player));
                if (hit.getType() != HitResult.Type.BLOCK) continue;
                end = hit.getLocation();
                if (tick < 1) burst(mc.level, CombatBursts.Cue.GATEWAY_SPARK, scene, 846, cycle, end, SkillMeshes.UP);
            } else if (i == 2) {
                // Spatial arc escapes the plane in the direction of the active face.
                var normal = Vec3.atLowerCornerOf(scene.facing().getNormal());
                end = edge(scene, center, t + .18, side, spread).add(normal.scale(side * (.7 + random)));
            } else end = edge(scene, center, t + .20, side, spread);
            bolt(mc, scene, 810 + i, start, end, .15 + .09 * random, alpha * (1 - tick / lifespan), clock,
                    BOLTS[Math.floorMod(cycle + i, BOLTS.length)], tick < 1 && i < 3);
        }
    }

    static Vec3 edge(Scene scene, Vec3 base, double t, int side, double spread) {
        double y = GatewayGeometry.HEIGHT * t;
        double x = (GatewayGeometry.drift(y) + side * (GatewayGeometry.width(y) + .1)) * spread;
        var tangent = scene.facing().getCounterClockWise();
        return base.add(x * tangent.getStepX() * (scene.legacy() ? .295 : 1),
                y * (scene.legacy() ? 2.65 / 11 : 1), x * tangent.getStepZ() * (scene.legacy() ? .295 : 1));
    }

    static void bolt(Minecraft mc, Scene scene, int slot, Vec3 start, Vec3 end,
                     double width, double alpha, double time, long seed) {
        bolt(mc, scene, slot, start, end, width, alpha, time, BOLTS[Math.floorMod(seed, BOLTS.length)], true);
    }

    static void destruction(Minecraft mc, Scene scene, int slot, Vec3 start, Vec3 end, double alpha, double time) {
        bolt(mc, scene, slot, start, end, .28, alpha, time, GATEWAY_RUIN_ARC, true);
    }

    private static void bolt(Minecraft mc, Scene scene, int slot, Vec3 start, Vec3 end,
                             double width, double alpha, double time, SkillMeshes.Asset asset, boolean audible) {
        if (alpha < .02) return;
        var hit = clip(mc, start, end);
        var axis = (hit.getType() == HitResult.Type.BLOCK ? hit.getLocation() : end).subtract(start);
        double length = axis.length();
        if (length < .25) return;
        boolean rendered = model(asset, scene, slot, start, axis, width, width, length,
                alpha * (reduced() ? .57 : .9), time);
        if (rendered && com.bich.shenron.world.altar.CovenantClientConfig.GATEWAY_LIGHTS.get())
            CinematicLights.fx(scene.base(), "arc", start.add(axis), audible ? 0xaa43ff : DESTRUCTION,
                    alpha * (reduced() ? .19 : .44), 7);
        if (rendered && audible && !scene.paused() && !mc.isPaused()) {
            GatewayAudioController.discharge(mc, scene, slot, start, start.add(axis), time);
        }
    }

    private static net.minecraft.world.phys.BlockHitResult clip(Minecraft mc, Vec3 start, Vec3 end) {
        return mc.level.clip(new ClipContext(start, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, mc.player));
    }

    static double unit(long seed) {
        seed = (seed ^ (seed >>> 30)) * 0xbf58476d1ce4e5b9L;
        seed = (seed ^ (seed >>> 27)) * 0x94d049bb133111ebL;
        return ((seed ^ (seed >>> 31)) >>> 11) * 0x1.0p-53;
    }
}
