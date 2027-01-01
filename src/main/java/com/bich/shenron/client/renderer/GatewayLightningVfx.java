package com.bich.shenron.client.renderer;

import com.bich.shenron.world.fracture.GatewayGeometry;
import com.bich.shenron.world.fracture.UnknownGatewayPacket.Scene;
import net.minecraft.client.Minecraft;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import static com.bich.shenron.client.renderer.GatewayVfx.*;
import static com.bich.shenron.client.renderer.RelicEnergyRender.Profile.*;

final class GatewayLightningVfx {

    private GatewayLightningVfx() {}

    static void rim(Minecraft mc, RelicEnergyRender spirits, Scene scene, Vec3 center, double spread, double alpha, double clock, double distance, boolean closing) {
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
                spirits.sparks(SILVER,end,scene.heightScale(),alpha*(1-tick/lifespan),clock,false);
            } else if (i == 2) {
                // Spatial arc escapes the plane in the direction of the active face.
                var normal = Vec3.atLowerCornerOf(scene.facing().getNormal());
                end = edge(scene, center, t + .18, side, spread).add(normal.scale(side*(.7+random)*scene.heightScale()));
            } else end = edge(scene, center, t + .20, side, spread);
            bolt(mc, spirits, scene, 810 + i, start, end, .15 + .09 * random, alpha * (1 - tick / lifespan), clock,
                    scene.seed()+cycle*31+i*137, tick < 1 && i < 3);
        }
    }

    static Vec3 edge(Scene scene, Vec3 base, double t, int side, double spread) {
        double y = GatewayGeometry.HEIGHT * t;
        double x = (GatewayGeometry.drift(y) + side * (GatewayGeometry.width(y) + .1)) * spread;
        var tangent = scene.facing().getCounterClockWise();
        return base.add(x*tangent.getStepX()*scene.heightScale(),
                y*scene.heightScale(),x*tangent.getStepZ()*scene.heightScale());
    }

    static void bolt(Minecraft mc, RelicEnergyRender spirits, Scene scene, int slot, Vec3 start, Vec3 end,
                     double width, double alpha, double time, long seed) {
        bolt(mc,spirits,scene,slot,start,end,width,alpha,time,seed,true);
    }

    private static void bolt(Minecraft mc, RelicEnergyRender spirits, Scene scene, int slot, Vec3 start, Vec3 end,
                             double width, double alpha, double time, long seed, boolean audible) {
        if (alpha < .02 || scene.paused()) return;
        var hit=clip(mc,start,end);
        var tip=hit.getType()==HitResult.Type.BLOCK ? hit.getLocation() : end;
        if (tip.distanceToSqr(start)<.0625) return;
        fracture(spirits,start,tip,width,alpha,time,seed);
        if (com.bich.shenron.world.altar.CovenantClientConfig.GATEWAY_LIGHTS.get())
            CinematicLights.fx(scene.base(),"arc",tip,ETERNITY.color,alpha*.32,7);
        if (audible && !mc.isPaused()) GatewayAudioController.discharge(mc,scene,slot,start,tip,time);
    }

    static void fracture(RelicEnergyRender spirits,Vec3 start,Vec3 end,double width,double gain,double time,long seed) {
        double length=start.distanceTo(end);
        if (length<.05) return;
        Vec3 axis=end.subtract(start).normalize();
        Vec3 side=axis.cross(SkillMeshes.UP).normalize();
        if (side.lengthSqr()<.01) side=new Vec3(1,0,0);
        Vec3 up=side.cross(axis);
        Vec3 arm=side;
        java.util.function.DoubleFunction<Vec3> path=t -> {
            double sample=t*9;
            int n=(int)sample;
            double offset=(unit(seed+n*29)*(1-(sample-n))+unit(seed+(n+1)*29)*(sample-n))-.5;
            double fade=Math.sin(t*Math.PI)*Math.min(.94,length*.18);
            return start.lerp(end,t).add(arm.scale(fade*(offset+Math.sin(t*11)*.57)))
                    .add(up.scale(fade*offset*1.35));
        };
        spirits.filament(path,width,gain,time,ETERNITY.color,SILVER.hot);
        if (!reduced()) {
            Vec3 fork=path.apply(.48);
            Vec3 tip=path.apply(.76).add(arm.scale(Math.min(.9,length*.23)));
            spirits.filament(t -> fork.lerp(tip,t).add(up.scale(.19*Math.sin(t*Math.PI*1.5))),
                    width*.58,gain*.68,time,ABYSSAL.color,ETERNITY.hot);
        }
        spirits.star(SILVER,end,width*2.8,gain,time*.024);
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
