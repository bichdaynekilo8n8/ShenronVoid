package com.bich.shenron.odm;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.phys.Vec3;

final class ODMPresentation {
    private ODMPresentation() {}

    static void tick(Minecraft game) {
        var local = game.player;
        var level = game.level;
        if (local == null || level == null || !ODMConfig.PARTICLES.get()) return;
        if (ODMClient.predictedPressure() > .1f) exhaust(local, local.getDeltaMovement(), 4);
        int nearby = 4;
        for (var entry : RemoteHookTracker.getAllHooks().entrySet()) {
            if (nearby == 0) break;
            if (entry.getKey() == local.getId() || entry.getValue().gasPressure <= .1f
                    || !(level.getEntity(entry.getKey()) instanceof AbstractClientPlayer player)
                    || player.distanceToSqr(local) > 40 * 40 || player.tickCount % 2 != 0) continue;
            exhaust(player, player.position().subtract(player.xo, player.yo, player.zo), 2);
            nearby--;
        }
    }

    private static void exhaust(AbstractClientPlayer player, Vec3 velocity, int count) {
        var level = player.level();
        var random = player.getRandom();
        var opposite = velocity.lengthSqr() > 1e-5 ? velocity.normalize().scale(-.5)
                : player.getLookAngle().scale(-.5);
        double height = OdmItems.isAPG(OdmHarness.getGear(player).getItem()) ? 1 : .5;
        var center = player.position().add(opposite.x, height, opposite.z);
        for (int i = 0; i < count; i++) {
            double width = i % 2 == 0 ? .3 : .4;
            var point = center.add((random.nextDouble() - .5) * width, (random.nextDouble() - .5) * width,
                    (random.nextDouble() - .5) * width);
            level.addParticle(i % 2 == 0 ? ParticleTypes.WHITE_SMOKE : ParticleTypes.POOF,
                    point.x, point.y, point.z, (random.nextDouble() - .5) * .05,
                    (random.nextDouble() - .5) * .05, (random.nextDouble() - .5) * .05);
        }
    }

    static void hookImpact(Minecraft game, Vec3 anchor, Vec3 origin, float pitch) {
        if (game.level == null || game.player == null || anchor.distanceToSqr(game.player.position()) > 64 * 64) return;
        Vec3 axis = origin.subtract(anchor).normalize();
        var state = game.level.getBlockState(BlockPos.containing(anchor.subtract(axis.scale(.025))));
        if (ODMConfig.PARTICLES.get()) {
            var point = anchor.add(axis.scale(.05));
            game.level.addParticle(ParticleTypes.CRIT, point.x, point.y, point.z, axis.x, axis.y, axis.z);
        }
        if (ODMConfig.FLIGHT_AUDIO.get()) {
            game.level.playLocalSound(anchor.x, anchor.y, anchor.z, OdmItems.sound("hook_impact"),
                    SoundSource.PLAYERS, .4f, pitch, false);
        }
    }
}
