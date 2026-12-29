package com.bich.shenron.client.temporal;

import com.bich.shenron.client.renderer.CombatBursts;
import com.bich.shenron.client.renderer.CinematicRenderPipeline;
import com.bich.shenron.world.altar.CovenantClientConfig;
import com.bich.shenron.ShenronMod;
import com.bich.shenron.combat.CelestialImpactConfig;
import com.bich.shenron.combat.CelestialImpactPacket;
import com.bich.shenron.combat.CelestialRules;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;

import java.util.ArrayList;

/** Localized release on the existing impact receipt and clock. */
public final class CelestialImpactFrame {
    private record Pulse(Vec3 center, long receivedNanos) { }
    private static final ArrayList<Pulse> ACTIVE = new ArrayList<>(8);
    private static final CelestialImpactTiming TIMING = new CelestialImpactTiming();
    private static ClientLevel level;
    private static long pauseStart, pausedNanos;
    private static boolean paused;

    private CelestialImpactFrame() { }

    @SubscribeEvent public static void receive(CelestialImpactPacket.Received event) {
        var mc = Minecraft.getInstance();
        resetLevel(mc.level);
        var packet = event.packet;
        if (level == null || !level.dimension().location().equals(packet.dimension())) return;
        Vec3 center = Vec3.atCenterOf(packet.center());
        if (mc.gameRenderer.getMainCamera().getPosition().distanceToSqr(center)
                > CelestialImpactPacket.VIEW_RADIUS * CelestialImpactPacket.VIEW_RADIUS) return;
        if (!TIMING.accept(packet.owner(), packet.castStart(), packet.impactTick(), level.getGameTime())) return;
        if (CelestialImpactConfig.INTENSITY.get() <= 0) return;
        CombatBursts.play(CombatBursts.Cue.EXPLOSION, packet.owner(), packet.impactTick(), center, null);
        if (ACTIVE.size() == 8) ACTIVE.removeFirst();
        ACTIVE.add(new Pulse(center, now(mc)));
    }

    private static void resetLevel(ClientLevel current) {
        if (level == current) return;
        ACTIVE.clear(); TIMING.clear(); level = current;
        paused = false;
        pausedNanos = 0;
    }

    // Preserve the real-time impact envelope and exclude time spent in singleplayer pause.
    private static long now(Minecraft mc) {
        long time = System.nanoTime();
        if (paused != mc.isPaused()) {
            paused = !paused;
            if (paused) pauseStart = time;
            else pausedNanos += time - pauseStart;
        }
        return (paused ? pauseStart : time) - pausedNanos;
    }

    private static void expire(long now) {
        ACTIVE.removeIf(p -> (now - p.receivedNanos) / 1_000_000.0 >= CelestialImpactTiming.TOTAL_MS);
    }

    @SubscribeEvent public static void tick(ClientTickEvent.Post event) {
        var mc = Minecraft.getInstance();
        resetLevel(mc.level);
        if (!ACTIVE.isEmpty()) expire(now(mc));
        if (level != null) TIMING.prune(level.getGameTime());
    }

    @SubscribeEvent public static void logout(ClientPlayerNetworkEvent.LoggingOut event) {
        resetLevel(null);
    }

    @SubscribeEvent public static void render(RenderLevelStageEvent event) {
        if (!CinematicRenderPipeline.mainView() || !com.bich.shenron.client.renderer.SkillMeshes.frame(event)
                || level == null || level != Minecraft.getInstance().level || ACTIVE.isEmpty()) return;
        double intensity = CelestialImpactConfig.INTENSITY.get();
        if (intensity <= 0) return;
        var eye = event.getCamera().getPosition();
        long now = now(Minecraft.getInstance());
        for (Pulse effect : ACTIVE) {
            double elapsed = (now - effect.receivedNanos) / 1_000_000.0;
            double opacity = CelestialImpactTiming.envelope(elapsed) * intensity;
            if (opacity <= .004) continue;
            double distance = eye.distanceTo(effect.center);
            if (distance > 480 || !event.getFrustum().isVisible(new AABB(effect.center, effect.center).inflate(96, 42, 96))) continue;
            double falloff = 1 - CelestialRules.smooth((distance - 175) / 305);
            boolean flash = CelestialImpactConfig.FLASH.get() && !CovenantClientConfig.REALITY_REDUCED_FLASH.get();
            // CelestialRenderer owns the three expanding rings on the server clock.
            com.bich.shenron.client.renderer.FractureLens.skill(effect.center.add(0, 5, 0),
                    36, opacity * falloff * (flash ? .54 : .34), elapsed / 50, false);
        }
    }

}
