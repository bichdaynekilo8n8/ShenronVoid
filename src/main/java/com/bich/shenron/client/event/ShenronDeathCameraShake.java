package com.bich.shenron.client.event;

import com.bich.shenron.ShenronMod;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ViewportEvent;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

/** A short, distance-limited impulse when the 64-block death wave passes. */
@EventBusSubscriber(modid = ShenronMod.MODID,
        bus = EventBusSubscriber.Bus.GAME, value = Dist.CLIENT)
public final class ShenronDeathCameraShake {
    private static final List<Wave> ACTIVE = new ArrayList<>();
    private static ClientLevel lastLevel;

    private ShenronDeathCameraShake() {
    }

    public static void register(ClientLevel level, Vec3 origin, int duration,
                                float startRadius, float endRadius) {
        if (lastLevel != level) {
            ACTIVE.clear();
            lastLevel = level;
        }
        long now = level.getGameTime();
        ACTIVE.removeIf(wave -> now - wave.startTick() >= wave.duration());
        for (Wave wave : ACTIVE) {
            if (wave.origin().distanceToSqr(origin) < 0.01D
                    && now - wave.startTick() <= 2L) return;
        }
        if (ACTIVE.size() >= 6) ACTIVE.remove(0);
        ACTIVE.add(new Wave(origin, now, Mth.clamp(duration, 1, 400),
                startRadius, endRadius));
    }

    @SubscribeEvent
    public static void onCameraAngles(ViewportEvent.ComputeCameraAngles event) {
        ClientLevel level = lastLevel;
        if (level == null || ACTIVE.isEmpty()) return;

        long tick = level.getGameTime();
        float partial = (float) event.getPartialTick();
        Vec3 camera = event.getCamera().getPosition();
        float amplitude = 0.0F;
        Iterator<Wave> iterator = ACTIVE.iterator();
        while (iterator.hasNext()) {
            Wave wave = iterator.next();
            float elapsed = tick - wave.startTick() + partial;
            if (elapsed < 0.0F || elapsed >= wave.duration()) {
                iterator.remove();
                continue;
            }

            float progress = Mth.clamp(elapsed / wave.duration(), 0.0F, 1.0F);
            float waveRadius = Mth.lerp(progress, wave.startRadius(), wave.endRadius());
            double horizontal = Math.hypot(camera.x() - wave.origin().x(),
                    camera.z() - wave.origin().z());
            double vertical = Math.abs(camera.y() - wave.origin().y());
            // The impulse arrives when the visible shockwave reaches the
            // viewer. It fades with vertical offset and horizontal range.
            float front = Mth.clamp(1.0F - (float) Math.abs(horizontal - waveRadius)
                    / 10.0F, 0.0F, 1.0F);
            float heightFalloff = Mth.clamp(1.0F - (float) vertical / 40.0F,
                    0.0F, 1.0F);
            float distanceFalloff = Mth.clamp(1.0F - (float) horizontal / 105.0F,
                    0.22F, 1.0F);
            amplitude = Math.max(amplitude, front * heightFalloff * distanceFalloff);
        }

        if (amplitude <= 0.0F) return;
        float motion = tick + partial;
        float strength = 1.20F * amplitude;
        event.setPitch(event.getPitch() + Mth.sin(motion * 2.7F) * strength * 0.65F);
        event.setYaw(event.getYaw() + Mth.cos(motion * 2.1F + 0.4F) * strength * 0.38F);
        event.setRoll(event.getRoll() + Mth.sin(motion * 2.35F + 0.9F) * strength * 0.72F);
    }

    private record Wave(Vec3 origin, long startTick, int duration,
                        float startRadius, float endRadius) {
    }
}
