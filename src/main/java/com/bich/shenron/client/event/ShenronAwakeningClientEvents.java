package com.bich.shenron.client.event;

import com.bich.shenron.ShenronMod;
import com.bich.shenron.entity.ShenronBossEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;

import java.util.Comparator;

/** Smooth local camera magnet for the ten-second awakening cinematic. */
@EventBusSubscriber(
        modid = ShenronMod.MODID,
        value = Dist.CLIENT
)
public final class ShenronAwakeningClientEvents {
    private static final double CAMERA_RADIUS = 48.0D;

    private ShenronAwakeningClientEvents() {}

    @SubscribeEvent
    public static void onClientTick(ClientTickEvent.Post event) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.isPaused() || minecraft.player == null || minecraft.level == null
                || minecraft.player.isSpectator() || minecraft.player.isCreative()) return;

        AABB searchArea = minecraft.player.getBoundingBox().inflate(
                CAMERA_RADIUS, 24.0D, CAMERA_RADIUS);
        ShenronBossEntity boss = minecraft.level.getEntitiesOfClass(
                        ShenronBossEntity.class, searchArea,
                        candidate -> candidate.isAlive() && candidate.isAwakening())
                .stream()
                .filter(candidate -> candidate.distanceToSqr(minecraft.player)
                        <= CAMERA_RADIUS * CAMERA_RADIUS)
                .min(Comparator.comparingDouble(
                        candidate -> candidate.distanceToSqr(minecraft.player)))
                .orElse(null);
        if (boss == null) return;

        Vec3 direction = boss.position()
                .add(0.0D, boss.getBbHeight() * 0.72D, 0.0D)
                .subtract(minecraft.player.getEyePosition());
        double horizontal = Math.sqrt(direction.x * direction.x
                + direction.z * direction.z);
        float targetYaw = (float) (Mth.atan2(direction.z, direction.x)
                * (180.0D / Math.PI)) - 90.0F;
        float targetPitch = (float) (-(Mth.atan2(direction.y, horizontal)
                * (180.0D / Math.PI)));

        // Fast enough to feel pinned, eased enough to avoid a one-frame snap.
        float previousYaw = minecraft.player.getYRot();
        float previousPitch = minecraft.player.getXRot();
        float yaw = Mth.rotLerp(0.42F, previousYaw, targetYaw);
        float pitch = Mth.lerp(0.42F, previousPitch, targetPitch);
        minecraft.player.setYRot(yaw);
        minecraft.player.setXRot(Mth.clamp(pitch, -89.0F, 89.0F));
        minecraft.player.setYHeadRot(yaw);
        minecraft.player.yRotO = previousYaw;
        minecraft.player.xRotO = previousPitch;
    }
}
