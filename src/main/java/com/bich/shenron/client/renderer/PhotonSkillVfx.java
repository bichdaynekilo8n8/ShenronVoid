package com.bich.shenron.client.renderer;

import com.bich.shenron.ShenronMod;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;

/** Trails use the same emitter budget as casts and impacts. */
@EventBusSubscriber(modid = ShenronMod.MODID, value = Dist.CLIENT)
final class PhotonSkillVfx {
    private static boolean failed;

    private PhotonSkillVfx() {}

    private static final class Backend {
        static final boolean AVAILABLE = ModList.get().getModContainerById("photon")
                .map(mod -> mod.getModInfo().getVersion().toString().equals("2.2.9")).orElse(false);
    }

    static boolean available() {
        return Backend.AVAILABLE;
    }

    static boolean trail(ClientLevel level, Object key, Vec3 at, int life, float width, String texture) {
        Minecraft client = Minecraft.getInstance();
        if (failed || !available() || client.options.particles().get().getId() >= 2
                || client.gameRenderer.getMainCamera().getPosition().distanceToSqr(at) > Math.pow(ShenronVisualBudget.detailRange(), 2)) return false;
        try {
            return PhotonSkillRuntime.trail(level, key, at, life, width, texture);
        } catch (RuntimeException | LinkageError failure) {
            failed = true;
            PhotonSkillRuntime.clear();
            ShenronMod.LOGGER.warn("Photon trails disabled until reload", failure);
            return false;
        }
    }

    static void stop(Object key) {
        if (available()) PhotonSkillRuntime.stop(key);
    }

    static void reload() {
        failed = false;
        if (available()) PhotonSkillRuntime.clear();
    }

    @SubscribeEvent
    static void tick(ClientTickEvent.Post event) {
        if (available()) PhotonSkillRuntime.tick(Minecraft.getInstance().level);
    }

    @SubscribeEvent
    static void logout(ClientPlayerNetworkEvent.LoggingOut event) {
        if (available()) PhotonSkillRuntime.clear();
    }
}
