package com.bich.shenron.client.renderer;

import com.bich.shenron.ShenronMod;
import com.bich.shenron.combat.LindverShadowTrapPacket;
import com.bich.shenron.combat.LindverShadowTrapSystem;
import com.bich.shenron.entity.LindverShadeEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.LivingEntity;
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

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.UUID;

import static com.bich.shenron.client.renderer.ShenronVfxGeometry.*;

/** Depth-tested floor decal, captured-target tendrils and native detonation mesh for Skill 9. */
@EventBusSubscriber(modid = ShenronMod.MODID, value = Dist.CLIENT)
final class LindverShadowTrapRenderer {
    private static final int INK = 0x100919, PLUM = 0x593575, VIOLET = 0xab65ee, LILAC = 0xebcaff;
    private static final int WARNING = 0xab496a;
    private static final int MAX_EFFECTS = 16, BURST_TICKS = 27, SECTORS = 32;
    private static final double HALF_WIDTH = LindverShadowTrapSystem.TRIGGER_HALF_WIDTH;
    private static final double RADIUS = LindverShadowTrapSystem.BLAST_RADIUS;
    private static final double ARMED_RANGE = 26;
    private static final Vec3 UP = new Vec3(0, 1, 0);
    private static final Vec3[] DIRECTIONS = new Vec3[SECTORS];
    private static final LinkedHashMap<UUID, Armed> ARMED = new LinkedHashMap<>();
    private static final LinkedHashMap<UUID, Burst> BURSTS = new LinkedHashMap<>();
    private static ClientLevel level;

    static {
        for (int i = 0; i < SECTORS; i++) {
            double angle = i * Math.TAU / SECTORS;
            DIRECTIONS[i] = new Vec3(Math.cos(angle), 0, Math.sin(angle));
        }
    }

    private record Tile(double x0, double z0, double x1, double z1, double y) {}

    private static final class Armed {
        final LindverShadeEntity shade;
        final Vec3 origin;
        List<Tile> tiles = List.of();
        long sampled = Long.MIN_VALUE, observed;

        Armed(LindverShadeEntity shade) {
            this.shade = shade;
            origin = shade.position();
        }
    }

    private record Burst(LindverShadowTrapPacket cue, double[] clearDistances, AABB bounds) {}

    private LindverShadowTrapRenderer() {}

    static void observe(LindverShadeEntity shade) {
        var client = Minecraft.getInstance();
        if (ShaderPackState.shadowPass() || shade.isInvisible() || shade.getTrapRemainingTicks() == 0
                || shade.distanceToSqr(client.gameRenderer.getMainCamera().getPosition()) > ARMED_RANGE * ARMED_RANGE)
            return;
        reset(client.level);
        UUID id = shade.getUUID();
        if (level != shade.level() || BURSTS.containsKey(id)) return;
        var armed = ARMED.get(id);
        if (armed == null || armed.shade != shade || armed.origin.distanceToSqr(shade.position()) > .01) {
            if (ARMED.size() >= MAX_EFFECTS) ARMED.pollFirstEntry();
            armed = new Armed(shade);
            ARMED.put(id, armed);
        }
        armed.observed = level.getGameTime();
    }

    @SubscribeEvent
    public static void receive(LindverShadowTrapPacket.Received event) {
        reset(Minecraft.getInstance().level);
        var cue = event.cue;
        if (level == null || !level.dimension().location().equals(cue.dimension()) || BURSTS.containsKey(cue.shade())) return;
        long age = level.getGameTime() - cue.tick();
        if (age < -5 || age >= BURST_TICKS) return;
        var armed = ARMED.remove(cue.shade());
        if (BURSTS.size() >= MAX_EFFECTS) BURSTS.pollFirstEntry();
        double[] clearDistances = new double[SECTORS];
        Vec3 from = cue.center().add(0, 1.1, 0);
        for (int i = 0; i < SECTORS; i++) {
            var end = from.add(DIRECTIONS[i].scale(RADIUS));
            var obstacle = level.clip(new ClipContext(from, end, ClipContext.Block.COLLIDER,
                    ClipContext.Fluid.NONE, CollisionContext.empty()));
            clearDistances[i] = obstacle.getType() == HitResult.Type.MISS ? RADIUS :
                    Math.max(0, obstacle.getLocation().distanceTo(from) - .06);
        }
        BURSTS.put(cue.shade(), new Burst(cue, clearDistances,
                new AABB(cue.center(), cue.center()).inflate(RADIUS, 3.7, RADIUS)));
        boolean standalone = armed != null && !armed.shade.usesShenronCombatVisuals();
        if (standalone && age <= 4 && cue.center().distanceToSqr(Minecraft.getInstance().gameRenderer.getMainCamera().getPosition()) < 28 * 28) {
            var at = cue.center().add(0, .10, 0);
            BossCombatVfx.cue(level, "smoke", cue.shade(), cue.tick(), cue.tick(), at, 22, 1.18, null, false,
                    SharedVfx.Profile.SHADOW);
        }
    }

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post event) {
        reset(Minecraft.getInstance().level);
        if (level == null) return;
        long now = level.getGameTime();
        ARMED.values().removeIf(armed -> armed.shade.isRemoved() || now - armed.observed > 3);
        BURSTS.values().removeIf(burst -> now - burst.cue.tick() >= BURST_TICKS);
    }

    @SubscribeEvent
    public static void logout(ClientPlayerNetworkEvent.LoggingOut event) {
        reset(null);
    }

    private static void reset(ClientLevel current) {
        if (current == level) return;
        level = current;
        ARMED.clear();
        BURSTS.clear();
    }

    @SubscribeEvent
    public static void render(RenderLevelStageEvent event) {
        if (level == null || level != Minecraft.getInstance().level || (ARMED.isEmpty() && BURSTS.isEmpty())
                || !CinematicRenderPipeline.translucent(event)) return;
        long tick = level.getGameTime();
        double partial = event.getPartialTick().getGameTimeDeltaPartialTick(false);
        var eye = event.getCamera().getPosition();
        var buffers = CinematicMaterials.SHEETS;
        var pose = new PoseStack();
        boolean reduced = CinematicMaterials.reduced();
        var mist = buffers.getBuffer(CinematicMaterials.MIST);
        for (Armed armed : ARMED.values()) {
            if (!visible(armed, eye, tick)) continue;
            if (armed.sampled == Long.MIN_VALUE || tick - armed.sampled >= 16) {
                armed.tiles = sampleFloor(armed.origin);
                armed.sampled = tick;
            }
            double age = age(armed, partial);
            var center = armed.origin.subtract(eye);
            double scale = .5 / HALF_WIDTH;
            for (Tile tile : armed.tiles) groundTile(mist, pose, tile, center, color(.54, INK), scale, 0, .005);
            int cards = reduced ? 2 : 4;
            for (int i = 0; i < cards; i++) {
                double angle = age * .071 + i * Math.TAU / cards;
                double placement = Math.max(0, 1 - age / 10);
                var at = center.add(Math.cos(angle) * (.45 + placement * .21),
                        .29 + i * .13 + placement * .58, Math.sin(angle) * (.45 + placement * .21));
                CinematicMaterials.mistCard(mist, pose, at, Vec3.ZERO, .37, .36 + placement * .10, angle * .31,
                        color(.28 + placement * .11, i % 2 == 0 ? INK : PLUM), LightTexture.FULL_BRIGHT);
            }
        }
        for (Burst burst : BURSTS.values()) {
            if (!visible(burst, event, eye)) continue;
            double age = Math.max(0, tick + partial - burst.cue.tick());
            if (age < 20) {
                double u = age / 20;
                Vec3 center = burst.cue.center().subtract(eye);
                for (int i = 0; i < (reduced ? 3 : 6); i++) {
                    int j = i * SECTORS / 6;
                    double dist = Math.min(burst.clearDistances[j], .25 + 1.50 * u);
                    if (dist < .18) continue;
                    var at = center.add(DIRECTIONS[j].scale(dist)).add(0, .32 + 1.60 * u, 0);
                    CinematicMaterials.mistCard(mist, pose, at, Vec3.ZERO, .49 + .24 * u, .51 + u * .38, i + u,
                            color((1 - u) * .72, i % 2 == 0 ? INK : PLUM), LightTexture.FULL_BRIGHT);
                }
            }
        }
        buffers.endBatch(CinematicMaterials.MIST);

        var rune = buffers.getBuffer(CinematicMaterials.SIGIL);
        for (Armed armed : ARMED.values()) {
            if (!visible(armed, eye, tick)) continue;
            double age = age(armed, partial);
            double lastSeconds = Math.clamp((age - (LindverShadowTrapSystem.TRAP_DURATION_TICKS - 20)) / 4, 0, 1);
            double pulse = .5 + .5 * Math.sin(age * .43);
            int tint = lastSeconds > 0 ? color(.14 + lastSeconds * (.12 + pulse * .10), WARNING)
                    : color(.10 + pulse * .06, PLUM);
            var center = armed.origin.subtract(eye);
            double spin = age * .018, scale = .5 / HALF_WIDTH;
            double c = Math.cos(spin) * scale, s = Math.sin(spin) * scale;
            for (Tile tile : armed.tiles) groundTile(rune, pose, tile, center, tint, c, s, .010);
        }
        buffers.endBatch(CinematicMaterials.SIGIL);

        var mesh = buffers.getBuffer(SILVER);
        for (Armed armed : ARMED.values()) {
            if (!visible(armed, eye, tick)) continue;
            double age = age(armed, partial);
            if (age < LindverShadowTrapSystem.TRAP_DURATION_TICKS - 20) continue;
            corners(mesh, pose, armed, armed.origin.subtract(eye), .25 + .15 * Math.sin(age * .53));
        }
        for (Burst burst : BURSTS.values()) {
            if (!visible(burst, event, eye)) continue;
            double age = Math.max(0, tick + partial - burst.cue.tick());
            explosion(mesh, pose, burst, eye, age, reduced);
            for (var lock : burst.cue.locks()) {
                if (age >= 18 || !(level.getEntity(lock.entityId()) instanceof LivingEntity victim)
                        || !victim.getUUID().equals(lock.uuid()) || !victim.isAlive()) continue;
                lockMesh(mesh, pose, victim.getPosition((float) partial).subtract(eye), victim.getBbWidth(),
                        victim.getBbHeight(), age, reduced);
            }
        }
        buffers.endBatch(SILVER);
    }

    private static boolean visible(Armed armed, Vec3 eye, long now) {
        return armed.observed == now && !armed.shade.isRemoved() && !armed.shade.isInvisible()
                && armed.origin.distanceToSqr(eye) < ARMED_RANGE * ARMED_RANGE;
    }

    private static boolean visible(Burst burst, RenderLevelStageEvent event, Vec3 eye) {
        double range = LindverShadowTrapPacket.RANGE;
        return burst.cue.center().distanceToSqr(eye) < range * range
                && (event.getFrustum() == null || event.getFrustum().isVisible(burst.bounds));
    }

    private static double age(Armed armed, double partial) {
        return Math.max(0, LindverShadowTrapSystem.TRAP_DURATION_TICKS - armed.shade.getTrapRemainingTicks() + partial);
    }

    private static List<Tile> sampleFloor(Vec3 origin) {
        List<Double> xs = cuts(origin.x), zs = cuts(origin.z);
        var tiles = new ArrayList<Tile>();
        for (int i = 1; i < xs.size(); i++) for (int j = 1; j < zs.size(); j++) {
            double x0 = xs.get(i - 1), x1 = xs.get(i), z0 = zs.get(j - 1), z1 = zs.get(j);
            Vec3 at = origin.add((x0 + x1) * .5, 0, (z0 + z1) * .5);
            var floor = level.clip(new ClipContext(at.add(0, .82, 0), at.add(0, -1.2, 0),
                    ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, CollisionContext.empty()));
            if (floor.getType() != HitResult.Type.MISS && floor.getDirection() == Direction.UP
                    && !floor.isInside())
                tiles.add(new Tile(x0, z0, x1, z1, floor.getLocation().y - origin.y));
        }
        return tiles;
    }

    private static List<Double> cuts(double origin) {
        var cuts = new ArrayList<Double>();
        cuts.add(-HALF_WIDTH);
        // Align to world quarter blocks so full blocks and slabs don't smear across their edges.
        for (double edge = Math.floor((origin - HALF_WIDTH) * 4) / 4 + .25; edge < origin + HALF_WIDTH; edge += .25)
            cuts.add(edge - origin);
        cuts.add(HALF_WIDTH);
        return cuts;
    }

    private static void groundTile(VertexConsumer out, PoseStack pose, Tile tile, Vec3 origin, int tint,
                                   double c, double s, double lift) {
        groundVertex(out, pose, origin, tile.x0, tile.z0, tile.y + lift, c, s, tint);
        groundVertex(out, pose, origin, tile.x0, tile.z1, tile.y + lift, c, s, tint);
        groundVertex(out, pose, origin, tile.x1, tile.z1, tile.y + lift, c, s, tint);
        groundVertex(out, pose, origin, tile.x1, tile.z0, tile.y + lift, c, s, tint);
    }

    private static void groundVertex(VertexConsumer out, PoseStack pose, Vec3 origin, double x, double z, double y,
                                     double c, double s, int tint) {
        CinematicMaterials.vertex(out, pose.last(), origin.add(x, y, z), UP, (float) (.5 + x * c - z * s),
                (float) (.5 + z * c + x * s), tint, LightTexture.FULL_BRIGHT);
    }

    private static void corners(VertexConsumer out, PoseStack pose, Armed armed, Vec3 center, double alpha) {
        for (Tile tile : armed.tiles) {
            double y = tile.y + .022;
            for (int side = -1; side <= 1; side += 2) {
                double edge = side * HALF_WIDTH;
                if (tile.x0 == edge || tile.x1 == edge) {
                    if (Math.abs((tile.z0 + tile.z1) * .5) > HALF_WIDTH * .66)
                        line(out, pose, center.add(edge - side * .025, y, tile.z0),
                                center.add(edge - side * .025, y, tile.z1), .026, color(alpha, WARNING));
                }
                if (tile.z0 == edge || tile.z1 == edge) {
                    if (Math.abs((tile.x0 + tile.x1) * .5) > HALF_WIDTH * .66)
                        line(out, pose, center.add(tile.x0, y, edge - side * .025),
                                center.add(tile.x1, y, edge - side * .025), .026, color(alpha, WARNING));
                }
            }
        }
    }

    private static void explosion(VertexConsumer out, PoseStack pose, Burst burst, Vec3 eye, double age, boolean reduced) {
        if (age >= BURST_TICKS) return;
        Vec3 origin = burst.cue.center().subtract(eye);
        double u = Math.clamp(age / 12, 0, 1);
        double wave = RADIUS * (.17 + .83 * (1 - (1 - u) * (1 - u)));
        double fade = Math.max(0, 1 - age / 21);
        int stride = reduced ? 2 : 1;
        for (int i = 0; i < SECTORS; i += stride) {
            int j = (i + stride) % SECTORS;
            Vec3 dir = DIRECTIONS[i], next = DIRECTIONS[j];
            double a = Math.min(wave, burst.clearDistances[i]), b = Math.min(wave, burst.clearDistances[j]);
            if (a < .16 || b < .16 || Math.abs(a - b) > .78) continue;
            Vec3 left = origin.add(dir.scale(a)).add(0, .085, 0);
            Vec3 right = origin.add(next.scale(b)).add(0, .085, 0);
            if (fade > 0) {
                Vec3 withinLeft = left.subtract(dir.scale(.16)).add(0, .16 + (1 - u) * .27, 0);
                Vec3 withinRight = right.subtract(next.scale(.16)).add(0, .16 + (1 - u) * .27, 0);
                tri(out, pose, left, right, withinLeft, color(fade * .56, PLUM));
                tri(out, pose, right, withinRight, withinLeft, color(fade * .56, VIOLET));
                line(out, pose, left, right, .062, color(fade * .94, LILAC));
                Vec3 upper = origin.add(dir.scale(a * .62)).add(0, .41 + .83 * u, 0);
                Vec3 upperNext = origin.add(next.scale(b * .62)).add(0, .41 + .83 * u, 0);
                line(out, pose, upper, upperNext, .042, color(fade * .76, VIOLET));
            }
            if (i % 4 == 0 && age < 14) {
                double rise = Math.sin(Math.PI * Math.clamp((age + 2) / 16, 0, 1));
                Vec3 root = origin.add(dir.scale(a * .27)).add(0, .07, 0);
                Vec3 blade = origin.add(dir.scale(a * .62)).add(0, .35 + rise * (1.76 + i % 3 * .21), 0);
                Vec3 shoulder = origin.add(next.scale(b * .39)).add(0, .22 + rise * .63, 0);
                tri(out, pose, root, shoulder, blade, color(rise * .89, INK));
                line(out, pose, shoulder, blade, .038, color(rise * .82, VIOLET));
            }
            if (i % (reduced ? 4 : 2) == 0) {
                double flight = age / BURST_TICKS;
                Vec3 shard = origin.add(dir.scale(Math.min(a * .94, .33 + flight * 2.9)))
                        .add(0, .22 + Math.sin(flight * Math.PI) * (.73 + i % 5 * .22), 0);
                Vec3 tip = shard.add(-dir.z * .12, .21 * Math.cos(i + flight * 6), dir.x * .12);
                tri(out, pose, shard.add(0, -.19 * (1 - flight), 0), tip, shard.add(dir.scale(-.12)),
                        color((1 - flight) * .91, i % 4 == 0 ? LILAC : PLUM));
            }
        }
    }

    private static void lockMesh(VertexConsumer out, PoseStack pose, Vec3 feet, double width, double height,
                                 double age, boolean reduced) {
        double opacity = Math.sin(Math.PI * Math.clamp((age + 1) / 19, 0, 1));
        double climb = .44 + .56 * Math.clamp(age / 6, 0, 1);
        for (int i = 0; i < (reduced ? 3 : 5); i++) {
            double heading = i * Math.TAU / (reduced ? 3 : 5) - age * .12;
            Vec3 previous = feet.add(Math.cos(heading) * (width * .5 + .34), .06,
                    Math.sin(heading) * (width * .5 + .34));
            for (int j = 1; j <= 6; j++) {
                double progress = j / 6.0, angle = heading + progress * 2.7;
                double radius = width * .50 + .31 - progress * .19;
                Vec3 next = feet.add(Math.cos(angle) * radius, .06 + climb * height * progress,
                        Math.sin(angle) * radius);
                Vec3 edge = next.add(Math.cos(angle) * .084, -.072, Math.sin(angle) * .084);
                tri(out, pose, previous, next, edge, color(opacity * .86, INK));
                line(out, pose, previous, next, .019, color(opacity * .82, j % 3 == 0 ? LILAC : VIOLET));
                previous = next;
            }
        }
    }
}
