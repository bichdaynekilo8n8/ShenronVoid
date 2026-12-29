package com.bich.shenron.client.renderer;

import com.bich.shenron.world.altar.CovenantClientConfig;
import com.bich.shenron.world.fracture.GatewayGeometry;
import com.bich.shenron.world.fracture.GatewayRitualTimeline.Phase;
import com.bich.shenron.world.fracture.UnknownGatewayPacket.Received;
import com.bich.shenron.world.fracture.UnknownGatewayPacket.Scene;
import com.bich.shenron.world.fracture.UnknownGatewayPacket.Stage;
import net.minecraft.client.Minecraft;
import net.minecraft.world.phys.Vec3;

import static com.bich.shenron.world.fracture.GatewayRitualTimeline.*;

final class GatewayLighting {
    private static final Phase[] LANES = {Phase.ABYSSAL, Phase.DESTRUCTION, Phase.ETERNITY};
    private static final String[] PAD = {"abyss", "ruin", "eternity"};
    private static final String[] PILLAR = {"abyss-height", "ruin-height", "eternity-height"};
    private GatewayLighting() {}

    static void tick(Minecraft mc, Received received) {
        if (!CovenantClientConfig.GATEWAY_LIGHTS.get() || received == null || mc.level == null || mc.player == null) return;
        long now = mc.level.getGameTime();
        addScene(received.packet().scene(), now - received.receivedAt(), mc.player.position(), now);
        addScene(received.packet().existing(), now - received.receivedAt(), mc.player.position(), now);
    }

    private static void addScene(Scene scene, long sincePacket, Vec3 observer, long now) {
        if (scene == null || scene.paused() || scene.stage() == Stage.PREVIEW || scene.stage() == Stage.CLOSE_PREVIEW
                || scene.stage() == Stage.FAILED) return;
        var center = Vec3.atBottomCenterOf(scene.base());
        if (observer.distanceToSqr(center) > 112*112) return;
        double age = scene.age(sincePacket, 0);
        double spread = UnknownGatewayRenderer.aperture(scene, age);
        if (spread > .02) CinematicLights.fx(scene.base(), "rift", center.add(0, scene.legacy() ? 1.3 : 4.3, 0),
                GatewayVfx.RIFT, .68*spread, 16);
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

}
