package com.bich.shenron.client.renderer;

import com.bich.shenron.world.ChunkAvailability;
import com.bich.shenron.world.altar.CovenantClientConfig;
import com.lowdragmc.photon.client.light.LightProvider;
import com.lowdragmc.photon.client.light.PhotonLights;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

/** Bounded emissive halos and Photon world lights scoped to configured cinematics. */
@net.neoforged.fml.common.EventBusSubscriber(modid = com.bich.shenron.ShenronMod.MODID,
        value = net.neoforged.api.distmarker.Dist.CLIENT)
final class CinematicLights {
    private static final Bank BANK = new Bank(48);
    private static ClientLevel world;
    private static int limit;
    private static long clock;
    private static Vec3 eye = Vec3.ZERO;
    private static final LightProvider PHOTON = (sink, partial) -> {
        if (world == null || !CinematicRenderPipeline.primaryCamera() || ShaderPackState.active()
                || !CinematicMaterials.enhancements()) return;
        for (int i = 0; i < limit; i++) {
            Lamp lamp = BANK.slots[i];
            if (lamp.owner == null || !lamp.worldLight || lamp.until < clock) continue;
            var light = sink.next();
            if (light == null) break;
            Vec3 point = lamp.position;
            int rgb = lamp.color;
            light.point().at(point.x, point.y, point.z)
                    .color(((rgb >> 16) & 255) / 255F, ((rgb >> 8) & 255) / 255F, (rgb & 255) / 255F)
                    .intensity(lamp.power * .9F).range(lamp.range).shadows(false).volumetric(0);
        }
    };
    private static boolean registered;

    static final class Lamp {
        Object owner;
        String id;
        Vec3 position;
        int color;
        float power, range, priority;
        long until;
        boolean worldLight;

        void reset() {
            owner = null;
            id = null;
            position = null;
            priority = 0;
            worldLight = false;
        }
    }

    static final class Bank {
        final Lamp[] slots;

        Bank(int size) {
            slots = new Lamp[size];
            for (int i = 0; i < size; i++) slots[i] = new Lamp();
        }

        void reset() {
            for (var light : slots) light.reset();
        }

        boolean put(int budget, Object owner, String id, Vec3 at, int color, double power, double radius,
                    double distanceSq, long now, int lifetime) {
            return put(budget, owner, id, at, color, power, radius, distanceSq, now, lifetime, false);
        }

        boolean put(int budget, Object owner, String id, Vec3 at, int color, double power, double radius,
                    double distanceSq, long now, int lifetime, boolean worldLight) {
            if (budget <= 0 || owner == null || id == null || power < .01 || radius <= 0 || distanceSq > 144 * 144
                    || !Double.isFinite(power + radius + distanceSq)) return false;
            float score = (float)(power * Math.sqrt(radius) / (1 + distanceSq / 784));
            Lamp best = null;
            for (int i = 0; i < Math.min(budget, slots.length); i++) {
                var light = slots[i];
                if (owner.equals(light.owner) && id.equals(light.id)) {
                    best = light;
                    break;
                }
                if (best == null || best.owner != null && best.until >= now
                        && (light.owner == null || light.until < now || light.priority < best.priority)) best = light;
            }
            if (best == null) return false;
            boolean same = owner.equals(best.owner) && id.equals(best.id);
            if (!same && best.until >= now && best.priority > score) return false;
            best.owner = owner;
            best.id = id;
            best.position = at;
            best.color = color;
            best.power = (float)Math.min(power, 1.25);
            best.range = (float)Math.min(radius, 48);
            best.priority = score;
            best.until = now + lifetime;
            best.worldLight = worldLight;
            return true;
        }

        void expire(long now, int budget, ClientLevel level) {
            for (int i = 0; i < slots.length; i++) {
                var lamp = slots[i];
                if (lamp.owner != null && (i >= budget || lamp.until < now
                        || lamp.owner instanceof Entity entity && (!entity.isAlive() || entity.level() != level)
                        || level != null && !ChunkAvailability.hasChunk(level, BlockPos.containing(lamp.position)))) lamp.reset();
            }
        }
    }

    @net.neoforged.bus.api.SubscribeEvent
    static void tick(net.neoforged.neoforge.client.event.ClientTickEvent.Post event) {
        var mc = Minecraft.getInstance();
        if (mc.isPaused()) return;
        int budget = Math.min(CovenantClientConfig.DYNAMIC_LIGHT_BUDGET.get(), ShenronVisualBudget.haloLimit());
        if (!CinematicMaterials.enhancements()) budget = Math.min(budget, 8);
        if (mc.level == null || mc.player == null || budget == 0) {
            clear();
            return;
        }
        if (mc.level != world || mc.level.getGameTime() < clock) {
            clear();
            world = mc.level;
        }
        limit = budget;
        clock = world.getGameTime();
        eye = mc.player.getEyePosition();
        BANK.expire(clock, limit, world);
        releaseProviderIfIdle();
    }

    static void fx(Object owner, String id, Vec3 at, int rgb, double power, double radius) {
        fx(owner, id, at, rgb, power, radius, false);
    }

    static void cinematic(Object owner, String id, Vec3 at, int rgb, double power, double radius) {
        fx(owner, id, at, rgb, power, radius, true);
    }

    private static void fx(Object owner, String id, Vec3 at, int rgb, double power, double radius, boolean worldLight) {
        if (world == null || at == null || !CinematicRenderPipeline.mainView()
                || world != Minecraft.getInstance().level) return;
        double distance = eye.distanceToSqr(at);
        if (distance > 64 * 64 && (clock & 1) != 0 && power < .65) return;
        if (CovenantClientConfig.REALITY_REDUCED_FLASH.get()) power = Math.min(.43, power);
        if (BANK.put(limit, owner, id, at, rgb, power, radius, distance, clock, distance > 64 * 64 ? 3 : 2, worldLight)
                && worldLight && !registered) {
            PhotonLights.addProvider(PHOTON);
            registered = true;
        }
    }

    static void clear() {
        world = null;
        limit = 0;
        clock = 0;
        eye = Vec3.ZERO;
        BANK.reset();
        releaseProviderIfIdle();
    }

    static void stop(Object owner) {
        for (var lamp : BANK.slots) if (owner.equals(lamp.owner)) lamp.reset();
        releaseProviderIfIdle();
    }

    private static void releaseProviderIfIdle() {
        if (!registered) return;
        for (var lamp : BANK.slots) if (lamp.owner != null && lamp.worldLight) return;
        PhotonLights.removeProvider(PHOTON);
        registered = false;
    }

    static void submit(ClientLevel level) {
        if (world != level) return;
        for (int i = 0; i < limit; i++) {
            Lamp lamp = BANK.slots[i];
            if (lamp.owner == null || lamp.until < clock || !VfxRenderBackend.detail(lamp.position)) continue;
            VfxRenderBackend.show(lamp, 0, PhotonSkillRuntime.Mode.SPRITE, VfxMaterialRegistry.ENERGY_GLOW.texture,
                    lamp.position, lamp.position, lamp.range * .105, lamp.color,
                    lamp.power * (lamp.until == clock ? .13 : .23), i, false);
        }
    }

    private CinematicLights() {}
}
