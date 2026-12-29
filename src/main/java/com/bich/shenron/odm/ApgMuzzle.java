package com.bich.shenron.odm;

import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

final class ApgMuzzle {
    private ApgMuzzle() {}

    static Vec3 firstPerson(boolean left, Camera camera, Matrix4f projection) {
        var forward = new Vec3(camera.getLookVector());
        var up = new Vec3(camera.getUpVector());
        var side = new Vec3(camera.getLeftVector());
        return camera.getPosition().add(forward.scale(0.58 - ApgWireTuner.get(ApgWireTuner.Z) / 32))
                .add(up.scale(-0.35 + ApgWireTuner.get(ApgWireTuner.Y) / 32))
                .add(side.scale((left ? 0.36 : -0.36) + ApgWireTuner.get(ApgWireTuner.X) / 32));
    }

    static Vec3 thirdPerson(AbstractClientPlayer player, boolean left) {
        float partial = Minecraft.getInstance().getTimer().getGameTimeDeltaPartialTick(true);
        var data = RemoteHookTracker.getHookData(player.getId());
        Vec3 target = data == null ? player.getEyePosition(partial).add(player.getLookAngle().scale(8))
                : left ? data.getLeftCurrentPosition() : data.getRightCurrentPosition();
        return PrototypeOdmArms.gripPosition(player, left, target, partial);
    }
}
