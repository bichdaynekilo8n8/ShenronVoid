package com.bich.shenron.client.renderer;

import com.bich.shenron.combat.ReflectShieldGeometry;
import com.bich.shenron.combat.ReflectShieldPacket;
import com.bich.shenron.combat.ReflectShieldPacket.Cue;
import com.bich.shenron.entity.ShenronBossEntity;
import java.util.ArrayDeque;
import java.util.LinkedHashMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;



@EventBusSubscriber(modid = "shenronvoid", value = Dist.CLIENT)
public final class ReflectShieldRenderer {
    private static final int MAX_SHIELDS = 12, MAX_CONTACTS = 48, COLLAPSE_TICKS = 9;
    private static final double VIEW_SQUARED = ReflectShieldPacket.VIEW * ReflectShieldPacket.VIEW;
    private static final LinkedHashMap<Integer, Barrier> BARRIERS = new LinkedHashMap<>();
    private static final ArrayDeque<Contact> CONTACTS = new ArrayDeque<>();
    private static ClientLevel level;
    private static int nextSeed;

    private record Contact(int owner, ReflectShieldPacket.Hit hit, long time, int seed, AABB bounds) {}

    private static final class Barrier {
        ReflectShieldGeometry.Surface surface;
        int elapsed, remaining;
        float rate;
        long updated, opening, closing = Long.MAX_VALUE;
        boolean armed;
        double initialScale = .18, closingScale;

        Barrier(ReflectShieldPacket packet, long now) {
            opening = now;
            update(packet, now);
            if (packet.elapsed() >= 5) initialScale = 1;
        }

        void update(ReflectShieldPacket packet, long now) {
            boolean active = packet.cue() == Cue.ACTIVE || packet.cue() == Cue.HIT;
            if (active && !armed && surface != null) {
                initialScale = Math.max(initialScale, scale(now));
                opening = now;
            }
            surface = packet.surface();
            elapsed = packet.elapsed();
            remaining = packet.remaining();
            rate = packet.rate();
            armed = active;
            updated = now;
        }

        double projected(double now) {
            return Math.clamp((now - updated) * rate, 0, remaining);
        }

        double scale(double now) {
            if (closing != Long.MAX_VALUE) return closingScale * (1 - ease((now - closing) / COLLAPSE_TICKS));
            double growth = armed ? (elapsed + projected(now)) / 5.0 : projected(now) / Math.max(1, remaining);
            return initialScale + (1 - initialScale) * ease(growth);
        }

        double alpha(double now) {
            double fadeIn = Math.min(1, .27 + (now - opening) / 4.0);
            if (closing != Long.MAX_VALUE) return fadeIn * (1 - ease((now - closing) / COLLAPSE_TICKS));
            return fadeIn * (armed ? 1 : .64 + .30 * ease(projected(now) / Math.max(1, remaining)));
        }

        double charge(double now) {
            return armed ? .27 + .34 * Math.sin((elapsed + projected(now)) * .19)
                    : ease(projected(now) / Math.max(1, remaining));
        }

        void close(long now, ReflectShieldGeometry.Surface at) {
            if (closing != Long.MAX_VALUE) return;
            closingScale = scale(now);
            if (at != null) surface = at;
            closing = now;
        }
    }

    private ReflectShieldRenderer() {}

    @SubscribeEvent
    public static void receive(ReflectShieldPacket.Received event) {
        reset(Minecraft.getInstance().level);
        if (level == null) return;
        ReflectShieldPacket p = event.packet;
        int owner = p.owner();
        if (p.cue() == Cue.CLEAR) {
            BARRIERS.remove(owner);
            CONTACTS.removeIf(contact -> contact.owner() == owner);
            return;
        }

        Barrier active = BARRIERS.get(owner);
        long now = level.getGameTime();
        if (p.cue() == Cue.END) {
            if (active != null) active.close(now, p.surface());
            return;
        }
        if (active == null || active.closing != Long.MAX_VALUE || p.cue() == Cue.WINDUP) {
            if (active == null && BARRIERS.size() >= MAX_SHIELDS) BARRIERS.pollFirstEntry();
            active = new Barrier(p, now);
            BARRIERS.put(owner, active);
        } else {
            active.update(p, now);
        }
        if (p.cue() == Cue.HIT) {
            active.initialScale = 1;
            if (CONTACTS.size() >= MAX_CONTACTS) CONTACTS.removeFirst();
            Vec3 start = p.hit().point();
            Vec3 end = start.add(p.hit().returned().normalize().scale(Math.min(18, p.hit().returned().length())));
            CONTACTS.addLast(new Contact(owner, p.hit(), now, ++nextSeed, new AABB(start, end).inflate(1.4)));
        }
    }

    private static void reset(ClientLevel current) {
        if (current == level) return;
        level = current;
        BARRIERS.clear();
        CONTACTS.clear();
    }

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post event) {
        reset(Minecraft.getInstance().level);
        if (level == null) return;
        long now = level.getGameTime();
        var iterator = BARRIERS.entrySet().iterator();
        while (iterator.hasNext()) {
            var entry = iterator.next();
            Barrier barrier = entry.getValue();
            int owner = entry.getKey();
            var entity = level.getEntity(owner);
            if (entity instanceof ShenronBossEntity boss && (boss.isRemoved() || !boss.isAlive())) {
                CONTACTS.removeIf(hit -> hit.owner() == owner);
                iterator.remove();
                continue;
            }
            if (barrier.closing != Long.MAX_VALUE) {
                if (now - barrier.closing >= COLLAPSE_TICKS) iterator.remove();
                continue;
            }
            // The heartbeat keeps an active shield alive even while the owner is frozen.
            int timeout = barrier.armed ? 19 : 18;
            if (now - barrier.updated > timeout) barrier.close(now, null);
        }
        CONTACTS.removeIf(hit -> now - hit.time() >= 12);
    }

    @SubscribeEvent
    public static void render(RenderLevelStageEvent event) {
        if (!CinematicRenderPipeline.translucent(event) || level == null || level != Minecraft.getInstance().level) return;
        float partial = event.getPartialTick().getGameTimeDeltaPartialTick(false);
        double now = level.getGameTime() + partial;
        var eye = event.getCamera().getPosition();
        var pose = event.getPoseStack();
        var buffers = Minecraft.getInstance().renderBuffers().bufferSource();
        var out = buffers.getBuffer(ShenronVfxGeometry.SILVER);
        BARRIERS.forEach((owner, barrier) -> {
            var surface = barrier.surface;
            if (level.getEntity(owner) instanceof ShenronBossEntity boss && boss.isAlive()) {
                surface = ReflectShieldGeometry.surface(boss, boss.getPosition(partial));
            }
            double scale = barrier.scale(now);
            Vec3 center = surface.center().subtract(eye);
            pose.pushPose();
            try {
                pose.translate(center.x, center.y, center.z);
                pose.scale((float) (surface.width() * scale), (float) (surface.height() * scale),
                        (float) (surface.width() * scale));
                int tint = ShenronVfxGeometry.color(.72 * barrier.alpha(now), 0xD9E3FF);
                for (int ring = 0; ring < 3; ++ring) {
                    ShenronVfxGeometry.ring(out, pose, 1, .035, 48, 0, tint);
                    pose.mulPose(com.mojang.math.Axis.XP.rotationDegrees(60));
                }
            } finally {
                pose.popPose();
            }
        });
        for (Contact contact : CONTACTS) {
            double age = now - contact.time();
            if (age < 0 || age >= 12) continue;
            Vec3 from = contact.hit().point().subtract(eye);
            ShenronVfxGeometry.line(out, pose, from, from.add(contact.hit().returned()), .03,
                    ShenronVfxGeometry.color(1 - age / 12, 0xD9E3FF));
        }
        buffers.endBatch(ShenronVfxGeometry.SILVER);
    }

    private static double ease(double value) {
        double t = Math.clamp(value, 0, 1);
        return t * t * (3 - 2 * t);
    }
}
