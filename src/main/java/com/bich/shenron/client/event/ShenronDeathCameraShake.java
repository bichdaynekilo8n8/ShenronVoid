package com.bich.shenron.client.event;

import com.bich.shenron.ShenronMod;
import com.bich.shenron.client.renderer.ShenronSovereignDeathRenderer;
import com.bich.shenron.entity.ShenronDeathCinematic;
import com.bich.shenron.world.altar.CovenantClientConfig;
import com.bich.shenron.world.altar.ShenronMusicPacket;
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
import java.util.function.BooleanSupplier;

/** A short, distance-limited impulse when the 64-block death wave passes. */
@EventBusSubscriber(modid = ShenronMod.MODID, value = Dist.CLIENT)
public final class ShenronDeathCameraShake {
    private static final List<Wave> ACTIVE = new ArrayList<>();
    private static ClientLevel lastLevel;

    private ShenronDeathCameraShake() {
    }

    @SubscribeEvent
    public static void onClientTick(net.neoforged.neoforge.client.event.ClientTickEvent.Post event) {
        ClientLevel level = net.minecraft.client.Minecraft.getInstance().level;
        if (lastLevel != level) {
            ACTIVE.clear();
            lastLevel = level;
        }
    }

    public static void register(ClientLevel level, Vec3 origin, int duration,
                                float startRadius, float endRadius) {
        register(level, origin, duration, startRadius, endRadius, 1, () -> true);
    }

    public static void register(ClientLevel level, Vec3 origin, int duration, float startRadius,
                                float endRadius, float weight, BooleanSupplier valid) {
        if (lastLevel != level) {
            ACTIVE.clear();
            lastLevel = level;
        }
        long now = level.getGameTime();
        ACTIVE.removeIf(wave -> wave.work == null && now - wave.startTick() >= wave.duration() || !wave.valid().getAsBoolean());
        for (Wave wave : ACTIVE) {
            if (wave.origin().distanceToSqr(origin) < 0.01D
                    && now - wave.startTick() <= 2L) return;
        }
        if (ACTIVE.size() >= 6) ACTIVE.remove(0);
        ACTIVE.add(new Wave(origin, now, Mth.clamp(duration, 1, 400),
                startRadius, endRadius, weight, valid, null));
    }

    public static void track(ClientLevel level, Vec3 origin, int duration, float radius,
                             BooleanSupplier valid, java.util.function.DoubleUnaryOperator work) {
        if (lastLevel != level) {
            ACTIVE.clear();
            lastLevel = level;
        }
        if (ACTIVE.size() >= 6) ACTIVE.remove(0);
        ACTIVE.add(new Wave(origin, level.getGameTime(), duration, 0, radius, 1, valid, work));
    }

    @SubscribeEvent
    public static void onCameraAngles(ViewportEvent.ComputeCameraAngles event) {
        ClientLevel level = net.minecraft.client.Minecraft.getInstance().level;
        if (level == null) { ACTIVE.clear();lastLevel=null;return; }
        if(lastLevel!=level){ACTIVE.clear();lastLevel=level;}

        long tick = level.getGameTime();
        float partial = (float) event.getPartialTick();
        Vec3 camera = event.getCamera().getPosition();
        float amplitude = 0.0F;
        Iterator<Wave> iterator = ACTIVE.iterator();
        while (iterator.hasNext()) {
            Wave wave = iterator.next();
            float elapsed = wave.work == null ? tick - wave.startTick() + partial : (float) wave.work.applyAsDouble(partial);
            if (elapsed < 0.0F || elapsed >= wave.duration() || !wave.valid().getAsBoolean()) {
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
            amplitude = Math.max(amplitude, front * heightFalloff * distanceFalloff * wave.weight());
        }

        var scene = ShenronMusicPacket.lastCovenant(level);
        if (scene != null && !com.bich.shenron.client.renderer.CinematicMaterials.reduced()) {
            float age = scene.ticks(tick) + partial;
            var data = scene.packet().deathScene();
            Vec3 origin = age < ShenronDeathCinematic.RECALL_DEPART && data.departure() != null
                    ? data.departure() : data.rewardOrigin();
            Vec3 offset = camera.subtract(origin);
            double horizontal = offset.horizontalDistance();
            double arena = ShenronSovereignDeathRenderer.radius(data.layout());
            float height = Mth.clamp(1 - (float) Math.abs(offset.y) / 54, 0, 1);
            float distance = Mth.clamp(1 - (float) (horizontal / (arena + 26)), 0, 1);
            float tremble = ShenronDeathCinematic.smooth(age, 17, 40)
                    * (1 - ShenronDeathCinematic.smooth(age, 40, 67));
            float beat = ShenronDeathCinematic.smooth(age, ShenronDeathCinematic.LAST_HEARTBEAT - 1,
                    ShenronDeathCinematic.LAST_HEARTBEAT + 2)
                    * (1 - ShenronDeathCinematic.smooth(age, ShenronDeathCinematic.LAST_HEARTBEAT + 2,
                    ShenronDeathCinematic.LAST_HEARTBEAT + 8));
            amplitude = Math.max(amplitude, (.24F * tremble + .22F * beat) * distance * height);
            float release = (age - ShenronDeathCinematic.RELEASE)
                    / (ShenronDeathCinematic.DISSOLVE - ShenronDeathCinematic.RELEASE);
            if (release >= 0 && release < 1) {
                double waveRadius = arena * (1 - Math.pow(1 - release, 2.3));
                float front = Mth.clamp(1 - (float) Math.abs(horizontal - waveRadius) / 10, 0, 1);
                amplitude = Math.max(amplitude, .52F * front * height * (.32F + .68F * distance));
            }
        }
        if (amplitude <= 0.0F) return;
        float motion = tick + partial;
        if (!CovenantClientConfig.REALITY_SHAKE.get()) return;
        float strength = .38F * amplitude * net.minecraft.client.Minecraft.getInstance().options.screenEffectScale().get().floatValue();
        event.setPitch(event.getPitch() + Mth.sin(motion * 2.7F) * strength * 0.65F);
        event.setYaw(event.getYaw() + Mth.cos(motion * 2.1F + 0.4F) * strength * 0.38F);
        event.setRoll(event.getRoll() + Mth.sin(motion * 2.35F + 0.9F) * strength * 0.72F);
    }

    private record Wave(Vec3 origin, long startTick, int duration,
                        float startRadius, float endRadius, float weight, BooleanSupplier valid, java.util.function.DoubleUnaryOperator work) {
    }
}
