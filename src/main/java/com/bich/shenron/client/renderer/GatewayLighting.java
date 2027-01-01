package com.bich.shenron.client.renderer;

import com.bich.shenron.world.altar.CovenantClientConfig;
import com.bich.shenron.world.fracture.GatewayGeometry;
import com.bich.shenron.world.fracture.GatewayRitualTimeline.Phase;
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
    private static final Phase[] LANES = {Phase.ABYSSAL, Phase.DESTRUCTION, Phase.ETERNITY};
    private static final String[] PAD = {"abyss", "ruin", "eternity"};
    private static final String[] PILLAR = {"abyss-height", "ruin-height", "eternity-height"};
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

    private static void addScene(Minecraft mc, Scene scene, long sincePacket, long now) {
        if (scene == null || scene.paused() || scene.stage() == Stage.PREVIEW || scene.stage() == Stage.CLOSE_PREVIEW
                || scene.stage() == Stage.FAILED) return;
        var center = Vec3.atBottomCenterOf(scene.base());
        if (mc.player.distanceToSqr(center) > 112*112) return;
        double age = scene.age(sincePacket, 0);
        double spread = UnknownGatewayRenderer.aperture(scene, age);
        if (spread > .02 && mc.player.distanceToSqr(center) < 54 * 54) {
            Pool previous = POOLS.get(scene.base());
            if (previous == null || now - previous.sampledAt >= 8 || now < previous.sampledAt)
                POOLS.put(scene.base(), sampleGround(mc, scene, center, now));
        } else POOLS.remove(scene.base());
        if (scene.stage() == Stage.OPEN && scene.carrierId() != 0) {
            int elapsed = (int)now - scene.carrierId();
            if (elapsed >= 0 && elapsed < 12)
                CinematicLights.fx(scene.base(), "thunder", center.add(0,scene.legacy() ? 2.6 : 11,0), 0xc688ff,
                        (GatewayVfx.reduced() ? .48 : 1.04)*(1-ease(elapsed,0,12)), 30);
        }
        if (scene.stage() != Stage.OPENING) return;
        double release = 1-progress(scene.duration(), Phase.STABILIZATION, age);
        for (int lane = 0; lane < 3; lane++) {
            double ignite = at(scene.duration(), LANES[lane]);
            double power = ease(age, ignite, ignite+18)*release;
            if (power < .02) continue;
            var pad = ThreeRealmsRitualRenderer.pad(scene, center, lane);
            CinematicLights.fx(scene.base(), PAD[lane], pad.add(0,1.6,0), GatewayVfx.COLORS[lane], .77*power, 13);
            if (GatewayVfx.quality().arcs > 1)
                CinematicLights.fx(scene.base(), PILLAR[lane], pad.add(0, 17, 0), GatewayVfx.COLORS[lane], .29*power, 22);
        }
        double strike = strike(scene.duration());
        if (age >= strike && age <= strike+14)
            CinematicLights.fx(scene.base(), "strike", center.add(0,3.7,0), 0xb55bff, (GatewayVfx.reduced() ? .41 : 1.16)*(1-ease(age,strike,strike+14)), 42);
        if (GatewayVfx.quality().arcs > 2)
            CinematicLights.fx(scene.base(), "singularity", center.add(0,GatewayGeometry.PILLAR_HEIGHT,0), 0x781cde,
                    .77*progress(scene.duration(),Phase.CONVERGENCE,age)*(1-ease(age,strike,strike+33)), 23);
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
        Vec3 source = center.add(0, scene.legacy() ? 1 : 1.95, 0);
        double scale = scene.legacy() ? .65 : 1;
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
