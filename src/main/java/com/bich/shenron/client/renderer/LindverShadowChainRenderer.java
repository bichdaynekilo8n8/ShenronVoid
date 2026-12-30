package com.bich.shenron.client.renderer;

import com.bich.shenron.ShenronMod;
import com.bich.shenron.combat.LindverEarlySkillRules;
import com.bich.shenron.combat.LindverShadowChainPacket;
import com.bich.shenron.combat.LindverShadowChainPacket.Cue;
import com.bich.shenron.combat.LindverShadowChainPacket.Ray;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;

import java.util.LinkedHashMap;
import java.util.Map;


/** Links and release effects are drawn from the five native strikes without controlling the victim. */
@EventBusSubscriber(modid = ShenronMod.MODID, value = Dist.CLIENT)
public final class LindverShadowChainRenderer {
    private static final int MAX_CASTS = 16;
    private static final int BREAK_TICKS = 9;
    private static final Map<Integer, Hand> HANDS = new LinkedHashMap<>();
    private static final LinkedHashMap<Key, Cast> CASTS = new LinkedHashMap<>();
    private static ClientLevel level;

    private record Key(int owner, int cast) {}
    private record Hand(Vec3 point, long tick) {}
    private record Frame(LindverShadowChainPacket packet, long tick, AABB bounds) {}
    private static final class Cast {
        private Frame summon, dash, resolve, end, blades;

        boolean live(long now) {
            return age(summon, now) < 10 || age(dash, now) < 19 || age(resolve, now) < BREAK_TICKS
                    || age(end, now) < BREAK_TICKS || age(blades, now) < 2;
        }
    }

    private LindverShadowChainRenderer() {}

    static void hand(int shade, Vec3 point) {
        ClientLevel world = Minecraft.getInstance().level;
        if (world != null && point.lengthSqr() < 2.0e15) HANDS.put(shade, new Hand(point, world.getGameTime()));
    }

    @SubscribeEvent
    public static void cue(LindverShadowChainPacket.Received event) {
        reset(Minecraft.getInstance().level);
        if (level == null) return;
        var packet = event.packet;
        var key = new Key(packet.owner(), packet.cast());
        Cast cast = CASTS.get(key);
        if (cast == null) {
            if (packet.cue() == Cue.END) return;
            if (CASTS.size() >= MAX_CASTS) CASTS.pollFirstEntry();
            cast = new Cast();
            CASTS.put(key, cast);
        }
        AABB bounds = new AABB(packet.center(), packet.center());
        for (Ray ray : packet.rays()) bounds = bounds.minmax(new AABB(ray.from(), ray.to()));
        var frame = new Frame(packet, level.getGameTime(), bounds.inflate(2.8));
        switch (packet.cue()) {
            case SUMMON -> cast.summon = frame;
            case DASH -> { cast.dash = frame; cast.resolve = null; }
            case RESOLVE -> {
                cast.resolve = frame;
                long now = frame.tick();
                int slot = 0;
                for (Ray ray : packet.rays()) {
                    var point = ray.from().lerp(ray.to(), .5);
                    if (LindverRenderer.standalone(level, packet.owner())) {
                BossCombatVfx.impact(level, BossCombatVfx.owner(level, packet.owner()),
                            packet.cast() ^ (long) packet.beat() << 43 ^ slot++,
                            now, point, new Vec3(0, 1, 0), false, packet.beat() == 5 ? 1.05 : .61,
                            packet.beat() == 5 ? 1.5 : .9, SharedVfx.Profile.SHADOW);
            }
                }
            }
            case END -> cast.end = frame;
            case BLADES -> cast.blades = frame;
        }
    }

    private static void reset(ClientLevel world) {
        if (world == level) return;
        level = world;
        CASTS.clear();
        HANDS.clear();
    }

    @SubscribeEvent public static void logout(ClientPlayerNetworkEvent.LoggingOut event) { reset(null); }

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post event) {
        reset(Minecraft.getInstance().level);
        if (level == null) return;
        long now = level.getGameTime();
        CASTS.values().removeIf(cast -> !cast.live(now));
        HANDS.values().removeIf(hand -> now - hand.tick > 1);
    }

    private static double age(Frame frame, double now) {
        return frame == null ? Double.POSITIVE_INFINITY : Math.max(0, now - frame.tick);
    }

    @SubscribeEvent
    public static void draw(RenderLevelStageEvent event) {
        if (!SkillMeshes.frame(event) || level != Minecraft.getInstance().level
                || CASTS.isEmpty()) return;
        double now = level.getGameTime() + event.getPartialTick().getGameTimeDeltaPartialTick(false);
        for (Cast cast : CASTS.values()) {
            if (visible(cast.summon, event, 10, now) && cast.end == null) {
                Hand hand = HANDS.get(cast.summon.packet.owner());
                Vec3 at = cast.summon.packet.center();
                if (hand != null && hand.point.distanceToSqr(at) < 4) at = hand.point;
                double elapsed = age(cast.summon, now), fade = 1 - elapsed / 10;
                SkillMeshes.ground(SkillMeshes.Asset.LINDVER_SIGIL, cast, at, .72, .72,
                        fade, elapsed, SkillMeshes.Priority.BODY);
            }
            if (visible(cast.dash, event, 19, now)) lanes(cast, now);
            if (cast.end == null && visible(cast.resolve, event, BREAK_TICKS, now)) {
                double t = age(cast.resolve, now);
                double size = cast.resolve.packet.beat() == 5 ? 1.5 : .9;
                for (Ray ray : cast.resolve.packet.rays())
                    SkillMeshes.surface(SkillMeshes.Asset.GRASP_CONTACT, ray, ray.to(), ray.from().subtract(ray.to()),
                            size, size, 1 - t / BREAK_TICKS, t, SkillMeshes.Priority.BODY);
            }
            if (visible(cast.blades, event, 2, now)) {
                double t = age(cast.blades, now);
                for (Ray ray : cast.blades.packet.rays())
                    SkillMeshes.beam(SkillMeshes.Asset.BARRAGE_BLADE, ray, ray.from(), ray.to(), .4,
                            1 - t * .5, t, SkillMeshes.Priority.CUE);
            }
        }
    }

    private static boolean visible(Frame frame, RenderLevelStageEvent event, int duration, double now) {
        return age(frame, now) < duration && frame.bounds.distanceToSqr(event.getCamera().getPosition())
                <= LindverShadowChainPacket.RANGE * LindverShadowChainPacket.RANGE
                && event.getFrustum().isVisible(frame.bounds);
    }

    private static void lanes(Cast cast, double now) {
        var dash = cast.dash.packet;
        int beat = dash.beat();
        double time = age(cast.dash, now);
        double flight = (LindverEarlySkillRules.stageHit(beat) - LindverEarlySkillRules.stageSpawn(beat))
                / Math.max(1, dash.rate());
        double release = Math.min(age(cast.resolve, now), age(cast.end, now));
        if (cast.resolve == null && cast.end == null) release = Math.max(0, time - flight - 2);
        double alpha = clamp(1 - release / BREAK_TICKS);
        if (alpha <= 0) return;
        double arrive = cast.resolve != null ? 1 : clamp(time / Math.max(1, flight));
        for (Ray ray : dash.rays()) {
            Vec3 head = ray.from().lerp(ray.to(), arrive);
            if (cast.resolve == null && cast.end == null && arrive < 1) {
                Hand hand = HANDS.get(ray.shade());
                if (hand != null && hand.point.distanceToSqr(head) < 2.6) head = hand.point;
            }
            Vec3 stop = clip(ray.from(), head);
            double distance = stop.distanceTo(ray.from());
            double radius = beat == 5 ? .76 : .55;
            SkillMeshes.ground(SkillMeshes.Asset.LINDVER_SIGIL, ray, ray.from(), radius, radius,
                    alpha * .73, time, SkillMeshes.Priority.BODY);
            if (distance >= .1) SkillMeshes.beam(SkillMeshes.Asset.GRASP_LINK, ray, ray.from(), stop,
                    .13, alpha, time, SkillMeshes.Priority.CUE);
        }
    }

    private static Vec3 clip(Vec3 from, Vec3 to) {
        if (!level.hasChunkAt(BlockPos.containing(from)) || !level.hasChunkAt(BlockPos.containing(to))) return from;
        var hit = level.clip(new ClipContext(from, to, ClipContext.Block.COLLIDER,
                ClipContext.Fluid.NONE, CollisionContext.empty()));
        return hit.getType() == HitResult.Type.MISS ? to : hit.getLocation().lerp(from, .012);
    }

    private static double clamp(double value) { return Math.clamp(value, 0, 1); }
}
