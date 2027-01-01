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
    private static Strike storm;
    private record Strike(long seed, long beat, Vec3 from, Vec3 to) {}
    private GatewayLightningVfx() {}

    static void clear() { storm = null; }

    static void stormTick(Minecraft mc, Scene scene, double clock) {
        if (clock < 160 || clock >= 260) return;
        int age = (int)clock;
        int beat = (age-160)/15;
        if (storm != null && storm.seed == scene.seed() && storm.beat == beat) return;
        double angle = unit(scene.seed()+beat*73L)*Math.TAU;
        double radius = 15 + 16*(1-(clock-160)/100);
        var column = scene.center().add(Math.cos(angle)*radius,0,Math.sin(angle)*radius);
        var test = net.minecraft.core.BlockPos.containing(column);
        Vec3 from = column.add(3,31,1);
        Vec3 end = null;
        if (mc.level.getChunkSource().hasChunk(test.getX() >> 4,test.getZ() >> 4)) {
            var hit=mc.level.clip(new ClipContext(from,column.add(0,-12,0),ClipContext.Block.COLLIDER,ClipContext.Fluid.NONE,mc.player));
            if (hit.getType() == HitResult.Type.BLOCK) end=hit.getLocation();
        }
        storm = new Strike(scene.seed(),beat,from,end);
        if (end != null) burst(mc.level,CombatBursts.Cue.GATEWAY_SPARK,scene,805,beat,end.add(0,.18,0),SkillMeshes.UP);
    }

    static void storm(net.neoforged.neoforge.client.event.RenderLevelStageEvent event, Scene scene,double clock) {
        if (clock < 160 || clock >= 260 || scene.paused()) return;
        var strike=storm;
        int beat=(int)(clock-160)/15;
        double phase=clock-160-beat*15;
        if (strike == null || strike.to == null || strike.seed != scene.seed() || strike.beat != beat || phase>5) return;
        GatewayRiftMesh.bolt(event.getPoseStack().last().pose(),event.getCamera().getPosition(),strike.from,strike.to,
                scene.seed()+beat*73L,.062,(1-phase/5)*(reduced()?.32:.66));
        NativeRelicVfx.flush();
    }

    static void rim(net.neoforged.neoforge.client.event.RenderLevelStageEvent event, Minecraft mc, Scene scene, Vec3 center, double spread, double alpha, double clock, double distance, boolean closing) {
        int detail = distance > 60 ? 1 : quality().arcs;
        double height = scene.height();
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
                end = start.add(outward.scale((1.4 + random * 2)*scene.heightScale())).add(0, -height - 2, 0);
                var hit = mc.level.clip(new ClipContext(start, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.ANY, mc.player));
                if (hit.getType() != HitResult.Type.BLOCK) continue;
                end = hit.getLocation();
            } else if (i == 2) {
                // Spatial arc escapes the plane in the direction of the active face.
                var normal = Vec3.atLowerCornerOf(scene.facing().getNormal());
                end = edge(scene, center, t + .18, side, spread).add(normal.scale(side*(.7+random)*scene.heightScale()));
            } else end = edge(scene, center, t + .20, side, spread);
            bolt(event,mc,start,end,.055+.03*random,alpha*(1-tick/lifespan),scene.seed()+cycle*31+i);
        }
    }

    static Vec3 edge(Scene scene, Vec3 base, double t, int side, double spread) {
        double y = GatewayGeometry.HEIGHT * t;
        double x = (GatewayGeometry.drift(y) + side * (GatewayGeometry.width(y) + .1)) * spread;
        var tangent = scene.facing().getCounterClockWise();
        return base.add(x*tangent.getStepX()*scene.heightScale(),
                y*scene.heightScale(),x*tangent.getStepZ()*scene.heightScale());
    }

    static void bolt(net.neoforged.neoforge.client.event.RenderLevelStageEvent event, Minecraft mc,
                     Vec3 from, Vec3 to, double width, double alpha, long seed) {
        if (alpha < .015) return;
        var hit = mc.level.clip(new ClipContext(from,to,ClipContext.Block.COLLIDER,ClipContext.Fluid.NONE,mc.player));
        var end = hit.getType() == HitResult.Type.BLOCK ? hit.getLocation() : to;
        GatewayRiftMesh.bolt(event.getPoseStack().last().pose(),event.getCamera().getPosition(),from,end,seed,width,alpha);
        NativeRelicVfx.flush();
    }

    static double unit(long seed) {
        seed = (seed ^ (seed >>> 30)) * 0xbf58476d1ce4e5b9L;
        seed = (seed ^ (seed >>> 27)) * 0x94d049bb133111ebL;
        return ((seed ^ (seed >>> 31)) >>> 11) * 0x1.0p-53;
    }
}
