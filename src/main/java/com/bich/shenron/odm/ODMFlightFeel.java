package com.bich.shenron.odm;

import com.bich.shenron.client.renderer.PhotonOdmEffects;
import com.bich.shenron.client.renderer.PhotonOdmEffects.Effect;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.phys.Vec3;

/** Client presentation driven by local prediction and remote flight receipts. */
public final class ODMFlightFeel {
    private static ODMAdvancedPhysics.Mode lastMode = ODMAdvancedPhysics.Mode.FREE;
    private static float lastPressure;

    private ODMFlightFeel() {}

    static void tick(Minecraft game) {
        var pilot = game.player;
        var level = game.level;
        if (pilot == null || level == null) return;
        PhotonOdmEffects.tick(level);
        boolean advanced = ODMNetworking.advancedProfile();
        var state = ODMAdvancedPrediction.state();
        var mode = state.mode();
        float pressure = advanced ? (float) state.pressure() : ODMClient.predictedPressure();
        Vec3 velocity = pilot.getDeltaMovement();
        Vec3 thrust = advanced ? state.thrust() : velocity.normalize().scale(pressure * .22);
        boolean entered = mode != lastMode;
        boolean ignition = pressure > .12F && lastPressure <= .12F;
        if (ODMConfig.FLIGHT_AUDIO.get()) {
            if (ignition)
                ODMSoundManager.playLocalOneShot(SoundEvents.LEVER_CLICK, .22F, .86F + pressure * .35F);
            if (pressure < .08F && lastPressure >= .08F)
                ODMSoundManager.playLocalOneShot(SoundEvents.LEVER_CLICK, .14F, .75F);
            if (entered && (mode == ODMAdvancedPhysics.Mode.ROLL || mode == ODMAdvancedPhysics.Mode.STAGGER
                    || mode == ODMAdvancedPhysics.Mode.WALL_KICK)) {
                BlockPos surface = pilot.getOnPos();
                var material = level.getBlockState(surface).getSoundType(level, surface, pilot);
                level.playLocalSound(pilot.getX(), pilot.getY(), pilot.getZ(), material.getFallSound(), SoundSource.PLAYERS,
                        mode == ODMAdvancedPhysics.Mode.STAGGER ? .8F : .36F, .86F, false);
            }
        }
        lastPressure = pressure;
        lastMode = mode;
        if (!ODMConfig.PARTICLES.get()) return;
        if (entered && (mode == ODMAdvancedPhysics.Mode.ROLL || mode == ODMAdvancedPhysics.Mode.SLIDE
                || mode == ODMAdvancedPhysics.Mode.STAGGER || mode == ODMAdvancedPhysics.Mode.LAUNCH)) {
            PhotonOdmEffects.emit(level, pilot.onGround() ? Effect.DUST : Effect.SPARK,
                    pilot.position().add(0, .12, 0), velocity.multiply(-1, 0, -1).add(0, .35, 0), 5);
        }
        jet(pilot, thrust, pressure, (entered || ignition) && mode == ODMAdvancedPhysics.Mode.BURST, false);
        if (!ODMConfig.REDUCED_MOTION.get() && ODMClient.isFlying() && velocity.lengthSqr() > 2.8) {
            Vec3 direction = velocity.normalize();
            Vec3 shoulder = direction.cross(new Vec3(0, 1, 0)).normalize().scale(.57);
            Vec3 center = pilot.position().add(0, .88, 0);
            PhotonOdmEffects.wake(level, center.add(shoulder), center.subtract(shoulder));
            if (pilot.tickCount % 2 == 0) PhotonOdmEffects.emit(level, Effect.AIR,
                    center.add(shoulder.scale(pilot.tickCount % 4 == 0 ? 1.3 : -1.3)).add(direction.scale(.5)), direction.scale(-1), 2);
        }
        int remaining = 3;
        for (var entry : RemoteHookTracker.getAllHooks().entrySet()) {
            if (remaining == 0) break;
            var data = entry.getValue();
            if (entry.getKey() == pilot.getId() || data.gasPressure < .15F
                    || !(level.getEntity(entry.getKey()) instanceof AbstractClientPlayer player)) continue;
            double distance = player.distanceToSqr(pilot);
            if (distance > 40 * 40 || player.tickCount % (distance > 20 * 20 ? 4 : 2) != 0) continue;
            Vec3 remoteThrust = advanced ? data.thrust : player.position().subtract(player.xo, player.yo, player.zo).normalize();
            if (jet(player, remoteThrust, data.gasPressure, false, true)) remaining--;
        }
    }

    private static boolean jet(AbstractClientPlayer player, Vec3 thrust, float pressure, boolean burst, boolean distant) {
        if (pressure < .12F || thrust.lengthSqr() < 1e-6 || !burst && pressure < .48F && player.tickCount % 2 != 0) return false;
        var level = (net.minecraft.client.multiplayer.ClientLevel) player.level();
        Vec3 direction = thrust.normalize().scale(-1);
        Vec3 back = Vec3.directionFromRotation(0, player.yBodyRot).scale(-.19);
        for (int side = 0; side < 2; side++) {
            Vec3 nozzle = HookLineRenderer.belt(player, side == 0, 1).add(back).add(direction.scale(.08));
            PhotonOdmEffects.emit(level, burst ? Effect.BURST : Effect.JET, nozzle, direction,
                    distant ? 1 : burst ? 7 : Math.max(1, Math.round(pressure * 4)));
        }
        return true;
    }

    static void hookImpact(Minecraft game, Vec3 anchor, Vec3 origin, float pitch) {
        if (game.level == null || game.player == null || anchor.distanceToSqr(game.player.position()) > 64 * 64) return;
        Vec3 axis = origin.subtract(anchor).normalize();
        BlockPos surface = BlockPos.containing(anchor.subtract(axis.scale(.025)));
        var state = game.level.getBlockState(surface);
        var sound = state.getSoundType(game.level, surface, null);
        if (ODMConfig.PARTICLES.get()) {
            boolean sparks = state.requiresCorrectToolForDrops() || state.isAir();
            PhotonOdmEffects.emit(game.level, sparks ? Effect.SPARK : Effect.DUST, anchor.add(axis.scale(.025)), axis, 5);
        }
        if (ODMConfig.FLIGHT_AUDIO.get()) {
            game.level.playLocalSound(anchor.x, anchor.y, anchor.z, OdmItems.sound("hook_impact"), SoundSource.PLAYERS, .4F, pitch, false);
            if (!state.isAir()) game.level.playLocalSound(anchor.x, anchor.y, anchor.z, sound.getHitSound(),
                    SoundSource.BLOCKS, .28F, sound.getPitch(), false);
        }
    }

    public static Vec3 cameraOffset(float partial) {
        if (!ODMNetworking.advancedProfile() || !ODMConfig.CAMERA_IMPACTS.get() || ODMConfig.REDUCED_MOTION.get()) return Vec3.ZERO;
        return ODMAdvancedPrediction.cameraOffset(partial);
    }

    static void reset() {
        lastPressure = 0;
        lastMode = ODMAdvancedPhysics.Mode.FREE;
        PhotonOdmEffects.clear();
    }
}
