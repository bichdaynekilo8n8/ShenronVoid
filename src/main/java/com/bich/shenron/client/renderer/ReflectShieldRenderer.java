package com.bich.shenron.client.renderer;

import com.bich.shenron.combat.ReflectShieldGeometry;
import com.bich.shenron.combat.ReflectShieldPacket;
import com.bich.shenron.combat.ReflectShieldPacket.Cue;
import com.bich.shenron.entity.ShenronBossEntity;
import java.util.LinkedHashMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;



@EventBusSubscriber(modid = "shenronvoid", value = Dist.CLIENT)
public final class ReflectShieldRenderer {
    private static final int MAX_SHIELDS = 12, COLLAPSE_TICKS = 9;
    private static final LinkedHashMap<Integer, Barrier> BARRIERS = new LinkedHashMap<>();
    private static ClientLevel level;
    private static int nextSeed;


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
            return;
        }

        Barrier active = BARRIERS.get(owner);
        long now = level.getGameTime();
        if (p.cue() == Cue.END) {
            if (active != null) {
                active.close(now, p.surface());
                CombatVfxReceipts.play(level, "shared/crystal_debris", CombatVfxReceipts.owner(level, owner),
                        now, 21, now, 12, active.surface.center(), null, active.surface.width(), 0xc6e3ff, .56);
            }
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
            Vec3 start = p.hit().point();
            Vec3 end = start.add(p.hit().returned().normalize().scale(Math.min(18, p.hit().returned().length())));
            CombatVfxReceipts.play(level, "shared/energy_impact", CombatVfxReceipts.owner(level, owner),
                    now, 22 + (int) (++nextSeed & 127), now, 10, start, end, .71, 0xcce8ff, 1.06);
        }
    }

    private static void reset(ClientLevel current) {
        if (current == level) return;
        level = current;
        BARRIERS.clear();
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
            if (barrier.armed && barrier.closing == Long.MAX_VALUE) {
                var surface = entity instanceof ShenronBossEntity boss
                        ? ReflectShieldGeometry.surface(boss, boss.position()) : barrier.surface;
                var key = CombatVfxReceipts.key("shenron/shield_surface", CombatVfxReceipts.owner(level, owner), 14, 0);
                CombatVfxReceipts.sustain(level, key, new VfxAttachment.World(surface.center()), null,
                        Math.min(surface.width(), surface.height()) * barrier.scale(now) * .86, 0xcce6ff, .44, false);
            }
        }
    }

    @SubscribeEvent
    public static void render(RenderLevelStageEvent event) {
        if (!SkillMeshes.frame(event) || level == null || level != Minecraft.getInstance().level) return;
        float partial = event.getPartialTick().getGameTimeDeltaPartialTick(false);
        double now = level.getGameTime() + partial;
        BARRIERS.forEach((owner, barrier) -> {
            var surface = barrier.surface;
            if (level.getEntity(owner) instanceof ShenronBossEntity boss && boss.isAlive())
                surface = ReflectShieldGeometry.surface(boss, boss.getPosition(partial));
            double scale = barrier.scale(now);
            SkillMeshes.model(SkillMeshes.Asset.REFLECT_SHELL, owner, surface.center(), SkillMeshes.FORWARD,
                    surface.width() * scale, surface.height() * scale, surface.width() * scale,
                    .72 * barrier.alpha(now), now, SkillMeshes.Priority.CUE);
        });
    }

    private static double ease(double value) {
        double t = Math.clamp(value, 0, 1);
        return t * t * (3 - 2 * t);
    }
}
