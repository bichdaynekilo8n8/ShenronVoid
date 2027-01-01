package com.bich.shenron.client.renderer;

import com.bich.shenron.world.altar.CovenantClientConfig;
import com.bich.shenron.world.fracture.GatewayGeometry;
import com.bich.shenron.world.fracture.TrinityOrbitSolver;
import com.bich.shenron.world.fracture.UnknownGatewayPacket.Received;
import com.bich.shenron.world.fracture.UnknownGatewayPacket.Scene;
import com.bich.shenron.world.fracture.UnknownGatewayPacket.Stage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.world.phys.Vec3;

import static com.bich.shenron.world.fracture.GatewayRitualTimeline.*;
import static com.bich.shenron.client.renderer.SkillMeshes.Asset.GATEWAY_GROUND;

final class GatewayLighting {
    private record Patch(Vec3 at, double radius, double alpha) {}
    private record Pool(long sampledAt, List<Patch> patches) {}
    private static final Map<BlockPos, Pool> POOLS = new HashMap<>();
    private static ClientLevel world;

    private GatewayLighting() {}

    static void tick(Minecraft mc, Received received) {
        if (world != mc.level) {
            POOLS.clear();
            world = mc.level;
        }
        if (!CovenantClientConfig.GATEWAY_LIGHTS.get() || received == null || mc.level == null || mc.player == null) {
            POOLS.clear();
            return;
        }
        long now = mc.level.getGameTime();
        var scene = received.packet().scene();
        var existing = received.packet().existing();
        POOLS.keySet().removeIf(base -> (scene == null || !base.equals(scene.base()))
                && (existing == null || !base.equals(existing.base())));
        addScene(mc, scene, now - received.receivedAt(), now);
        addScene(mc, existing, now - received.receivedAt(), now);
    }

    private static void addScene(Minecraft mc, Scene scene,long sincePacket,long now) {
        if (scene==null || scene.stage()==Stage.PREVIEW || scene.paused() || !mc.level.hasChunkAt(scene.base())) return;
        Vec3 center=scene.center();
        double distance=mc.player.distanceToSqr(center);
        if (distance>100*100) return;
        double age=scene.age(sincePacket,0);
        double spread=UnknownGatewayRenderer.aperture(scene,age);
        if (spread>.015) {
            CinematicLights.cinematic(scene.base(),"rift",TrinityOrbitSolver.singularity(scene),0xbb83f6,
                    .65*spread,3.5+scene.height()*.68);
            if (distance<34*34) {
                var pool=POOLS.get(scene.base());
                if (pool==null || now-pool.sampledAt>=14) POOLS.put(scene.base(),sampleGround(mc,scene,center,now));
            }
        }
        if (scene.stage()!=Stage.OPENING && scene.stage()!=Stage.CLOSING && scene.stage()!=Stage.CANCELLED
                && scene.stage()!=Stage.FAILED) return;
        boolean open=scene.stage()==Stage.OPENING;
        double canonical=open?canonicalAge(scene.duration(),age):0;
        double gain=open?ease(canonical,65,180)*(1-ease(canonical,445,480)):1-ease(age,12,scene.duration());
        for (int i=0;i<3;i++) {
            var pos=open?TrinityOrbitSolver.opening(scene,i,age):TrinityOrbitSolver.retreat(scene,i,age);
            CinematicLights.cinematic(scene.base(),"trinity_"+i,pos,GatewayVfx.COLORS[i],gain*.36,scene.height()*.46+2);
        }
        if (open) {
            double pulse=ease(canonical,402,500)*(1-ease(canonical,522,550));
            CinematicLights.cinematic(scene.base(),"singularity",TrinityOrbitSolver.singularity(scene),0xd8b6ff,
                    pulse*.57,scene.height()*.57+2);
        }
    }

    static void ground(Scene scene, double alpha, double clock) {
        var pool = POOLS.get(scene.base());
        if (pool == null || !CovenantClientConfig.GATEWAY_LIGHTS.get()) return;
        int slot = 760;
        for (var patch : pool.patches) {
            GatewayVfx.model(GATEWAY_GROUND, scene, slot++, patch.at, SkillMeshes.FORWARD,
                    patch.radius, 1, patch.radius, patch.alpha * alpha, clock);
        }
    }

    private static Pool sampleGround(Minecraft mc, Scene scene, Vec3 center, long now) {
        var patches = new ArrayList<Patch>();
        Vec3 source = center.add(0, scene.height()*.23, 0);
        double scale = Math.max(.5,scene.heightScale());
        for (int x = -2; x <= 2; x++) for (int z = -2; z <= 2; z++) {
            double distance = Math.hypot(x, z);
            if (distance > 2.65) continue;
            var column = center.add(x * 1.75 * scale, 0, z * 1.75 * scale);
            if (!mc.level.hasChunkAt(BlockPos.containing(column))) continue;
            var floor = mc.level.clip(new ClipContext(column.add(0, 1.4, 0), column.add(0, -2.5, 0),
                    ClipContext.Block.COLLIDER, ClipContext.Fluid.ANY, mc.player));
            if (floor.getType() != HitResult.Type.BLOCK || floor.getDirection() != net.minecraft.core.Direction.UP
                    || !mc.level.getFluidState(floor.getBlockPos()).isEmpty()) continue;
            var at = floor.getLocation().add(0, .025, 0);
            if (mc.level.clip(new ClipContext(source, at.add(0, .055, 0), ClipContext.Block.COLLIDER,
                    ClipContext.Fluid.ANY, mc.player)).getType() != HitResult.Type.MISS) continue;
            double opacity = .39 * (1 - ease(distance, .3, 3.1));
            patches.add(new Patch(at, 1.38 * scale, opacity));
        }
        return new Pool(now, List.copyOf(patches));
    }
}
