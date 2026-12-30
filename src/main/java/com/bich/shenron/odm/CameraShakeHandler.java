package com.bich.shenron.odm;

import com.bich.shenron.ShenronMod;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ViewportEvent;

@EventBusSubscriber(modid = ShenronMod.MODID, value = Dist.CLIENT)
final class CameraShakeHandler {
    private static float strength;
    private static float roll, previousRoll, fov, previousFov;
    private static float torpedoFov, previousTorpedoFov;
    private static float swingDip, previousSwingDip;
    private static int swingDipTicks;
    private static boolean landed;

    private CameraShakeHandler() {}
    static void odmRumble(float value) { strength = Math.max(strength, value); }
    static void triggerStrwsFireShake(float value) { odmRumble(Math.clamp(value, 0, 2)); }
    static void swingDip() { swingDipTicks = 8; }
    static void tick(LocalPlayer player) {
        strength *= 0.67F;
        previousRoll = roll;
        previousFov = fov;
        previousTorpedoFov = torpedoFov;
        previousSwingDip = swingDip;
        if (swingDipTicks > 0) {
            swingDipTicks--;
            swingDip = -(float) Math.sin(Math.PI * (1 - swingDipTicks / 8F)) * 5;
        } else {
            swingDip *= 0.8F;
        }
        if (ODMNetworking.advancedProfile()) {
            var state = ODMAdvancedPrediction.state();
            var acceleration = ODMAdvancedPrediction.acceleration();
            var lateral = net.minecraft.world.phys.Vec3.directionFromRotation(0, player.getYRot() + 90);
            boolean flying = ODMClient.isFlying();
            float targetRoll = flying ? (float) Math.clamp(acceleration.dot(lateral) * 75, -16, 16) : 0;
            float targetFov = flying ? (float) (Math.clamp((player.getDeltaMovement().length() - .24) * 4.8, 0, 11)
                    + Math.min(3, state.thrust().length() * 14)) : 0;
            roll = Mth.lerp(.28F, roll, targetRoll);
            fov = Mth.lerp(.21F, fov, targetFov);
            torpedoFov = 0;
            if (state.modeTicks() == 0 && state.mode() == ODMAdvancedPhysics.Mode.STAGGER) odmRumble(1.1F);
            if (state.modeTicks() == 0 && state.mode() == ODMAdvancedPhysics.Mode.BURST) odmRumble(.38F);
            return;
        }
        boolean left = ODMClient.hookLatched(0), right = ODMClient.hookLatched(1);
        int held = ODMClient.heldFlightInput();
        if (left || right) landed = false;
        else if (player.onGround()) landed = true;
        float desiredRoll = 0;
        if (left != right) {
            double speed = player.getDeltaMovement().horizontalDistance();
            float limit = (float) (35 * Math.clamp((speed - 0.1) / 1.4, 0, 1));
            if ((held & com.bich.shenron.odm.network.ODMHookUpdatePayload.ORBIT_LEFT) != 0) desiredRoll = -limit;
            else if ((held & com.bich.shenron.odm.network.ODMHookUpdatePayload.ORBIT_RIGHT) != 0) desiredRoll = limit;
        }
        float desiredFov = (left || right) && (held & com.bich.shenron.odm.network.ODMHookUpdatePayload.BOOST) != 0 ? 20 : 0;
        roll = Math.abs(desiredRoll - roll) < 0.02F ? desiredRoll : Mth.lerp(left || right || landed ? 0.2F : 0.05F, roll, desiredRoll);
        fov = Math.abs(desiredFov - fov) < 0.02F ? desiredFov : Mth.lerp(0.15F, fov, desiredFov);
        boolean torpedo = ODMAnimationHandler.isLocalTorpedoing();
        torpedoFov = Mth.lerp(torpedo ? 0.5F : 0.15F, torpedoFov, torpedo ? 20 : 0);
        if (torpedo) odmRumble(0.35F);
        else if (torpedoFov < 0.05F) torpedoFov = 0;
    }

    static void reset() {
        strength = roll = previousRoll = fov = previousFov = torpedoFov = previousTorpedoFov = 0;
        swingDip = previousSwingDip = swingDipTicks = 0;
        landed = false;
    }

    @SubscribeEvent static void camera(ViewportEvent.ComputeCameraAngles event) {
        var player = Minecraft.getInstance().player;
        if (player == null || event.getCamera().getEntity() != player || ODMConfig.REDUCED_MOTION.get()) return;
        double phase = (player.tickCount + event.getPartialTick()) * 2.4;
        if (ODMConfig.CAMERA_ROLL.get()) event.setRoll(event.getRoll() + Mth.lerp((float) event.getPartialTick(), previousRoll, roll));
        if (ODMConfig.CAMERA_IMPACTS.get()) {
            event.setRoll(event.getRoll() + (float) Math.sin(phase) * strength);
            event.setPitch(event.getPitch() + (float) Math.cos(phase * 1.4) * strength * 0.5F
                    + Mth.lerp((float) event.getPartialTick(), previousSwingDip, swingDip));
        }
    }

    @SubscribeEvent static void fov(ViewportEvent.ComputeFov event) {
        if (!event.usedConfiguredFov() || event.getCamera().getEntity() != Minecraft.getInstance().player
                || !ODMConfig.CAMERA_FOV.get() || ODMConfig.REDUCED_MOTION.get()) return;
        float partial = (float) event.getPartialTick();
        event.setFOV(event.getFOV() + Mth.lerp(partial, previousFov, fov) + Mth.lerp(partial, previousTorpedoFov, torpedoFov));
    }
}
