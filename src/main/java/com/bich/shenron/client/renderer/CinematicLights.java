package com.bich.shenron.client.renderer;

import com.bich.shenron.world.altar.CovenantClientConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

/** One bounded provider per active world. Depth-tested emissive halos. */
final class CinematicLights {
    private static final Bank BANK = new Bank(48);
    private static ClientLevel world;
    private static int limit;
    private static long clock;
    private static Vec3 eye = Vec3.ZERO;

    static final class Lamp {
        Object owner;
        String id;
        Vec3 position;
        int color;
        float power, range, priority;
        long until;

        void reset() {
            owner = null;
            id = null;
            position = null;
            priority = 0;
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
            return true;
        }

        void expire(long now, int budget, ClientLevel level) {
            for (int i = 0; i < slots.length; i++) {
                var lamp = slots[i];
                if (lamp.owner != null && (i >= budget || lamp.until < now
                        || lamp.owner instanceof Entity entity && (!entity.isAlive() || entity.level() != level)
                        || level != null && !level.hasChunkAt(BlockPos.containing(lamp.position)))) lamp.reset();
            }
        }
    }

    static void tick(Minecraft mc) {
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
    }

    static void fx(Object owner, String id, Vec3 at, int rgb, double power, double radius) {
        if (world == null || at == null || !CinematicRenderPipeline.mainView()
                || world != Minecraft.getInstance().level) return;
        double distance = eye.distanceToSqr(at);
        if (distance > 64 * 64 && (clock & 1) != 0 && power < .65) return;
        if (CovenantClientConfig.REALITY_REDUCED_FLASH.get()) power = Math.min(.43, power);
        BANK.put(limit, owner, id, at, rgb, power, radius, distance, clock, distance > 64 * 64 ? 3 : 2);
    }

    static void clear() {
        world = null;
        limit = 0;
        clock = 0;
        eye = Vec3.ZERO;
        BANK.reset();
    }

    static void stop(Object owner) {
        for (var lamp : BANK.slots) if (owner.equals(lamp.owner)) lamp.reset();
    }

    static void render(net.minecraft.client.renderer.MultiBufferSource batch,
                       com.mojang.blaze3d.vertex.PoseStack pose, RenderContext context) {
        if (world != context.level()) return;
        var camera = context.eye();
        for (int i = 0; i < limit; i++) {
            Lamp lamp = BANK.slots[i];
            if (lamp.owner == null || lamp.until < clock) continue;
            int alpha = (int)(lamp.power * (lamp.until == clock ? 34 : 58));
            double size = lamp.range * .105;
            CinematicMaterials.billboard(batch.getBuffer(CinematicMaterials.FLOW), pose,
                    lamp.position, camera, size, size, (alpha << 24) | lamp.color, CinematicMaterials.emissiveLight());
        }
    }

    private CinematicLights() {}
}
