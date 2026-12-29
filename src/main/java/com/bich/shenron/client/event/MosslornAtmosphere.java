package com.bich.shenron.client.event;

import com.bich.shenron.ShenronMod;
import com.bich.shenron.world.city.MosslornAtmospherePacket;
import com.bich.shenron.world.city.ShatteredCityLayout;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.world.level.Level;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;

import java.lang.ref.WeakReference;

@EventBusSubscriber(modid = ShenronMod.MODID, value = Dist.CLIENT)
public final class MosslornAtmosphere {
    private static WeakReference<Level> cityLevel = new WeakReference<>(null);
    private static MosslornAtmospherePacket atmosphere;

    private MosslornAtmosphere() { }

    @SubscribeEvent
    public static void receive(MosslornAtmospherePacket.Received event) {
        cityLevel = new WeakReference<>(event.level);
        atmosphere = event.packet;
    }

    static float weight(Camera camera) {
        var level = Minecraft.getInstance().level;
        if (level == null || level != cityLevel.get() || atmosphere == null) return 0;
        var pos = camera.getPosition();
        double x = pos.x;
        double z = pos.z;
        double outerFade = Math.clamp((ShatteredCityLayout.CITY_LIMIT + 48 - Math.max(Math.abs(x), Math.abs(z))) / 96, 0, 1);
        double arenaFade = Math.clamp((Math.hypot(x, z) - ShatteredCityLayout.ARENA_CLEAR_RADIUS) / 64, 0, 1);
        double fade = Math.min(outerFade, arenaFade);
        for (var bounds : atmosphere.volumes()) {
            double horizontal = Math.clamp(1 - Math.sqrt(bounds.distanceSquared(x, z)) / 80, 0, 1);
            double dy = pos.y - Math.clamp(pos.y, bounds.minY(), bounds.maxY() + 1);
            double vertical = Math.clamp(1 - Math.abs(dy) / 56, 0, 1);
            fade = Math.max(fade, horizontal * vertical);
        }
        return (float) (fade * fade * (3 - 2 * fade));
    }

}
