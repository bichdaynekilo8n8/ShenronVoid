package com.bich.shenron.client.renderer;

import com.bich.shenron.ShenronMod;
import com.bich.shenron.combat.LindverPhantomPacket;
import com.bich.shenron.entity.LindverEntity;
import com.bich.shenron.registry.ModParticles;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;

import java.util.ArrayDeque;
import java.util.LinkedHashMap;
import java.util.UUID;

import static com.bich.shenron.client.renderer.ShenronVfxGeometry.*;

/** native weapon trails and the server-confirmed dissolve of the inherited shade. */
@EventBusSubscriber(modid = ShenronMod.MODID, value = Dist.CLIENT)
public final class LindverPhantomRenderer {
    private static final int MAX_TRACKS = 8, MAX_ENDS = 12, MATERIALIZE = 15, SHATTER = 25;
    private static final double TURN = Math.PI * (3 - Math.sqrt(5));
    private static final LinkedHashMap<UUID, Track> TRACKS = new LinkedHashMap<>();
    private static final LinkedHashMap<UUID, Long> ENDS = new LinkedHashMap<>();
    private static ClientLevel level;
    private static long clock;

    record Frame(Vec3 origin, double time, float[] points) {}
    record Edge(Vec3 origin, Vec3 tip, double time) {}

    static final class Track {
        final int entity;
        final ArrayDeque<Edge> blade = new ArrayDeque<>(), claw = new ArrayDeque<>();
        Vec3 at;
        double seen, accent = -100;

        Track(LindverEntity shade) {
            entity = shade.getId();
        }

        void edge(ArrayDeque<Edge> history, Edge next) {
            var prev = history.peekLast();
            if (prev != null && next.time - prev.time < .45) return;
            if (prev != null && (next.time - prev.time > 3 || prev.origin.distanceToSqr(next.origin) > 9))
                history.clear();
            else if (prev != null && prev.tip.subtract(prev.origin)
                    .distanceToSqr(next.tip.subtract(next.origin)) > .055) accent = next.time;
            if (history.size() >= 6) history.removeFirst();
            history.addLast(next);
        }
    }

    private LindverPhantomRenderer() {}

    public static boolean applies(LindverEntity entity) {
        return entity.isPhaseFiveShadow() && !entity.isPhaseFiveUltimateShadow();
    }

    public static double appearance(LindverEntity entity, float partial) {
        double t = Math.clamp(spawnAge(entity, partial) / MATERIALIZE, 0, 1);
        return .16 + .84 * t * t * (3 - 2 * t);
    }

    private static double spawnAge(LindverEntity entity, float partial) {
        return entity.getPhantomBorn() < 0 ? MATERIALIZE
                : Math.max(0, entity.level().getGameTime() - entity.getPhantomBorn() + partial);
    }

    static double time(float partial) {
        return clock + partial;
    }

    static Track observe(LindverEntity entity, Vec3 at, float partial) {
        reset(Minecraft.getInstance().level);
        if (level != entity.level() || ENDS.containsKey(entity.getUUID())) return null;
        Track track = TRACKS.get(entity.getUUID());
        if (track == null || track.entity != entity.getId()) {
            if (TRACKS.size() >= MAX_TRACKS) TRACKS.pollFirstEntry();
            track = new Track(entity);
            TRACKS.put(entity.getUUID(), track);
        }
        track.at = at;
        track.seen = time(partial);
        return track;
    }

    @SubscribeEvent
    public static void terminal(LindverPhantomPacket.Received event) {
        reset(Minecraft.getInstance().level);
        var packet = event.packet;
        if (level == null || !level.dimension().location().equals(packet.dimension())
                || ENDS.containsKey(packet.phantom())) return;
        TRACKS.remove(packet.phantom());
        if (ENDS.size() >= MAX_ENDS) ENDS.pollFirstEntry();
        ENDS.put(packet.phantom(), clock);
        Vec3 at = packet.feet();
        level.addParticle(ModParticles.SHADOW_CLONE_RING.get(), at.x, at.y + .13, at.z, 0, 0, 0);
        var random = level.getRandom();
        for (int i = 0; i < 18; i++) {
            level.addParticle(ModParticles.SHADOW_CLONE_SHARD.get(),
                    at.x + random.nextGaussian() * .55, at.y + packet.height() * (.52 + random.nextGaussian() * .45),
                    at.z + random.nextGaussian() * .55, random.nextGaussian() * .065,
                    random.nextGaussian() * .065, random.nextGaussian() * .065);
        }
    }

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post event) {
        var mc = Minecraft.getInstance();
        reset(mc.level);
        if (level == null || mc.isPaused()) return;
        clock++;
        TRACKS.values().removeIf(track -> clock - track.seen > 14);
        ENDS.values().removeIf(end -> clock - end >= SHATTER);
    }

    @SubscribeEvent
    public static void logout(ClientPlayerNetworkEvent.LoggingOut event) {
        reset(null);
    }

    private static void reset(ClientLevel current) {
        if (current == level) return;
        level = current;
        clock = 0;
        TRACKS.clear();
        ENDS.clear();
    }

    @SubscribeEvent
    public static void render(RenderLevelStageEvent event) {
        if (level == null || level != Minecraft.getInstance().level || TRACKS.isEmpty()
                || !CinematicRenderPipeline.translucent(event)) return;
        var buffers = Minecraft.getInstance().renderBuffers().bufferSource();
        var out = buffers.getBuffer(CinematicMaterials.RIBBON);
        var pose = new PoseStack();
        Vec3 camera = event.getCamera().getPosition();
        double now = time(event.getPartialTick().getGameTimeDeltaPartialTick(false));
        TRACKS.forEach((id, track) -> {
            if (!(level.getEntity(track.entity) instanceof LindverEntity entity)
                    || !entity.getUUID().equals(id) || entity.isInvisible() || !entity.isAlive()
                    || track.at.distanceToSqr(camera) > 64 * 64) return;
            trail(out, pose, camera, now, track.blade);
            trail(out, pose, camera, now, track.claw);
        });
        buffers.endBatch(CinematicMaterials.RIBBON);
    }

    private static void trail(VertexConsumer out, PoseStack pose, Vec3 camera, double now, ArrayDeque<Edge> edges) {
        Edge previous = null;
        for (Edge edge : edges) {
            double fade = Math.clamp(1 - (now - edge.time) / 3, 0, 1);
            if (fade > 0 && previous != null) {
                double priorFade = Math.clamp(1 - (now - previous.time) / 3, 0, 1);
                var from = previous.tip.subtract(camera);
                var to = edge.tip.subtract(camera);
                CinematicMaterials.ribbon(out, pose, from, to, Vec3.ZERO, .10 * priorFade, .10 * fade,
                        0, 1, color(priorFade * .86, 0xb367ff), color(fade, 0xf1e2ff));
            }
            previous = edge;
        }
    }

    static void silhouette(VertexConsumer out, PoseStack stack, Frame frame, Vec3 at, int dye, double fracture) {
        if ((dye >>> 24) == 0) return;
        stack.pushPose();
        translate(stack, at);
        var pose = stack.last();
        float[] p = frame.points;
        float x = 0, y = 0, z = 0;
        for (int i = 0; i + 11 < p.length; i += 12) {
            // Separate neighboring groups of cached quads as the original pose breaks apart.
            if (fracture > 0 && i % 72 == 0) {
                double spin = i / 72 * TURN;
                double shift = fracture * fracture * (.31 + .23 * Math.sin(spin * 1.8));
                x = (float) (Math.cos(spin) * shift);
                y = (float) (Math.sin(spin * .7) * shift * .66);
                z = (float) (Math.sin(spin) * shift);
            }
            emitFace(out, pose, p, i, x, y, z, dye);
            emitFace(out, pose, p, i + 3, x, y, z, dye);
            emitFace(out, pose, p, i + 6, x, y, z, dye);
            emitFace(out, pose, p, i, x, y, z, dye);
            emitFace(out, pose, p, i + 6, x, y, z, dye);
            emitFace(out, pose, p, i + 9, x, y, z, dye);
        }
        stack.popPose();
    }

    private static void emitFace(VertexConsumer out, PoseStack.Pose pose, float[] p, int i,
                                 float x, float y, float z, int dye) {
        ShenronVfxGeometry.surface(out.addVertex(pose, p[i] + x, p[i + 1] + y, p[i + 2] + z).setColor(dye));
    }


    private static void translate(PoseStack stack, Vec3 at) { stack.translate(at.x, at.y, at.z); }
}
