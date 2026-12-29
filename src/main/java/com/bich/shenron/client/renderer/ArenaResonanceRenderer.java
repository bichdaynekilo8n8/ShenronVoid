package com.bich.shenron.client.renderer;

import com.bich.shenron.ShenronMod;
import com.bich.shenron.world.UnknownRealm;
import com.bich.shenron.world.altar.AltarEncounter;
import com.bich.shenron.world.altar.ArenaBoundary;
import com.bich.shenron.world.altar.ArenaResonancePacket;
import com.bich.shenron.world.altar.ArenaResonanceProfile;
import com.bich.shenron.world.altar.CovenantPacket;
import com.bich.shenron.world.altar.CovenantPillars;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;

import java.lang.ref.WeakReference;
import java.util.Comparator;
import java.util.HashMap;
import java.util.Map;

import static com.bich.shenron.client.renderer.ShenronVfxGeometry.*;

/** Depth-tested arena meshes using the real floor and authored colonnade. */
@EventBusSubscriber(modid = ShenronMod.MODID, value = Dist.CLIENT)
public final class ArenaResonanceRenderer {
    private static final Vec3 CORE = AltarEncounter.anchor().add(0, .10, 0);
    private static final double TURN = Math.PI * 2;
    private static final int MAX_RENDERED = 7;
    private static final int MAX_FLOOR_COLUMNS = 512;
    private static final Map<Long, Double> FLOOR = new HashMap<>();
    private static WeakReference<ClientLevel> floorLevel = new WeakReference<>(null);
    private static long floorTick;

    private ArenaResonanceRenderer() { }

    @SubscribeEvent
    public static void render(RenderLevelStageEvent event) {
        if (!CinematicRenderPipeline.translucent(event)) return;
        var mc = Minecraft.getInstance();
        var level = mc.level;
        Vec3 camera = event.getCamera().getPosition();
        if (level == null || !level.dimension().equals(UnknownRealm.KEY) || CovenantPacket.scene(level) != null) return;
        if (floorLevel.get() != level || floorTick != level.getGameTime()) {
            FLOOR.clear();
            floorLevel = new WeakReference<>(level);
            floorTick = level.getGameTime();
        }
        var cues = ArenaResonancePacket.visible(level);
        if (cues.isEmpty()) return;
        cues.removeIf(cue -> cue.profile() == ArenaResonanceProfile.INHERITED_SLASH
                || cue.profile() == ArenaResonanceProfile.INHERITED_HEAL
                || cue.profile().ordinal() >= ArenaResonanceProfile.SKY_LASERS.ordinal()
                    && cue.profile().ordinal() <= ArenaResonanceProfile.REALITY_INVERSION.ordinal()
                || !ArenaBoundary.visibleFrom(cue.layout(), camera, 144));
        if (cues.isEmpty()) return;
        cues.sort(Comparator.comparingLong(ArenaResonancePacket::impact).reversed()
                .thenComparingDouble(cue -> camera.distanceToSqr(cue.focus())));
        double time = level.getGameTime() + event.getPartialTick().getGameTimeDeltaPartialTick(false);
        var buffers = mc.renderBuffers().bufferSource();
        var stack = event.getPoseStack();
        stack.pushPose();
        try {
            stack.translate(-camera.x, -camera.y, -camera.z);
            var out = buffers.getBuffer(SILVER);
            int rendered = 0;
            for (var cue : cues) {
                var arena = ArenaBoundary.forLayout(cue.layout());
                var focus = BlockPos.containing(cue.focus());
                if (arena == null || !arena.contains(focus) || !level.hasChunkAt(focus)) continue;
                double radius = cue.profile().radius;
                AABB bounds = new AABB(cue.focus(), cue.focus()).inflate(radius + 4, 24, radius + 4);
                if (rendered > 0 && !event.getFrustum().isVisible(bounds)) continue;
                var drawing = new Drawing(level, arena, stack, out, cue, time, camera.distanceToSqr(cue.focus()) < 44 * 44);
                if (rendered == 0) drawing.network();
                drawing.effect();
                if (++rendered == MAX_RENDERED) break;
            }
        } finally {
            stack.popPose();
            buffers.endBatch(SILVER);
        }
    }

    private static double ease(double value) {
        double t = Math.clamp(value, 0, 1);
        return t * t * (3 - 2 * t);
    }

    private static Vec3 polar(Vec3 p, double radius, double angle, double height) {
        return p.add(Math.cos(angle) * radius, height, Math.sin(angle) * radius);
    }

    private static final class Drawing {
        private final ClientLevel level;
        private final ArenaBoundary arena;
        private final PoseStack stack;
        private final VertexConsumer out;
        private final ArenaResonancePacket cue;
        private final ArenaResonanceProfile profile;
        private final ArenaResonancePacket.Stage stage;
        private final boolean near, impact;
        private final double age, elapsed, progress, energy, radius, axis;
        private final int tint, accent, arms, detail;
        private final Vec3 center;

        Drawing(ClientLevel level, ArenaBoundary arena, PoseStack stack, VertexConsumer out,
                ArenaResonancePacket cue, double time, boolean near) {
            this.level = level;
            this.arena = arena;
            this.stack = stack;
            this.out = out;
            this.cue = cue;
            this.profile = cue.profile();
            this.near = near;
            stage = cue.stage(time);
            impact = cue.impact() >= 0;
            age = Math.max(0, time - cue.started());
            elapsed = impact ? Math.max(0, time - cue.impact()) : 0;
            progress = impact ? ease(elapsed / Math.min(21, profile.recovery * .65)) : ease(age / 18);
            double life = impact ? 1 - ease((elapsed - 4) / Math.max(1, profile.recovery - 4))
                    : (.31 + .11 * Math.sin(age * .23)) * ease((age + 1) / 6);
            energy = Math.clamp(life * ArenaResonanceProfile.intensity(cue.phase()), 0, 1);
            radius = profile.radius * (.84 + cue.phase() * .045);
            tint = profile.tint;
            accent = switch (cue.phase()) {
                case 1 -> 0x7467A9;
                case 2 -> 0xC5B4FF;
                case 3 -> 0x7850C5;
                case 4 -> 0x80CCFF;
                default -> 0xF2BCFF;
            };
            arms = near ? profile.count : Math.max(1, profile.count / 2);
            detail = near ? 28 : 14;
            var floor = floor(cue.focus());
            center = floor == null ? cue.focus().add(0, .12, 0) : floor;
            Vec3 direction = cue.focus().subtract(cue.origin());
            axis = direction.horizontalDistanceSqr() > .1 ? Math.atan2(direction.z, direction.x) : cue.skill() * 1.618;
        }

        void network() {
            if (energy < .025) return;
            int hue = color(energy * .68, accent);
            var pillars = CovenantPillars.forLayout(cue.layout());
            var sorted = pillars.stream().sorted(Comparator.comparingDouble(pillar ->
                    pillar.tip().distanceToSqr(cue.focus()))).toList();
            int links = Math.min(sorted.size(), switch (cue.phase()) { case 1, 2 -> 1; case 3, 4 -> 2; default -> 3; });
            // The signal has a dark carrier and a moving bright front tied to the cast clock.
            if (stage == ArenaResonancePacket.Stage.RECOVERY) {
                route(center, CORE, color(energy * .40, tint), hue, elapsed - 5);
            } else {
                route(CORE, center, color(energy * .40, tint), hue, impact ? elapsed : age);
            }
            for (int i = 0; i < links; i++) {
                var pillar = sorted.get(i);
                Vec3 tip = pillar.tip();
                Vec3 foot = new Vec3(tip.x, pillar.shaftBase(), tip.z);
                route(CORE, foot, color(energy * .27, tint), hue, (impact ? elapsed : age) - 3 * i);
                double rising = impact ? ease((elapsed + 1) / 8) : ease((age - 5 - i * 4) / 21);
                Vec3 last = null;
                for (int j = 0; j <= 10; j++) {
                    double t = (double) j / 10;
                    Vec3 point = polar(foot.lerp(tip, t * rising), pillar.shaftRadius() + .18,
                            j * .57 + age * .08 + i, .04);
                    if (last != null) bar(last, point, .034, hue);
                    last = point;
                }
                if (rising > .90) jewel(tip, .48, age * .08, hue);
            }
        }

        private void route(Vec3 from, Vec3 to, int trace, int head, double clock) {
            int steps = Math.clamp((int) Math.ceil(from.distanceTo(to) / 2.5), 1, near ? 23 : 13);
            double arrival = clock * 1.8 / Math.max(2, from.distanceTo(to));
            Vec3 last = from;
            for (int i = 1; i <= steps; i++) {
                double t = (double) i / steps;
                Vec3 point = from.lerp(to, t);
                Vec3 terrain = floor(point);
                Vec3 node = terrain != null ? terrain : point.add(0, .2, 0);
                bar(last, node, .021, trace);
                double wave = Math.abs(t - (arrival % 1.35));
                if (wave < .13) {
                    bar(last, node, .061, head);
                    jewel(node.add(0, .05, 0), .18, axis + t, head);
                }
                last = node;
            }
        }

        void effect() {
            if (energy < .015) return;
            int bright = color(energy * .94, tint);
            int secondary = color(energy * .57, accent);
            if (stage == ArenaResonancePacket.Stage.CAST) {
                jewel(cue.origin().add(0, .19, 0), .56 + age * .27, axis + age * .12, bright);
            }
            switch (profile.form) {
                case CRESCENT -> crescents(bright, secondary);
                case LATTICE -> lattice(bright, secondary);
                case STORM -> storm(bright, secondary);
                case GATES -> gates(bright, secondary);
                case FAULT -> fault(bright, secondary);
                case SEAL -> seal(bright, secondary);
                case CHAINS -> chains(bright, secondary);
                case SPIRAL -> spiral(bright, false);
                case IMPLOSION -> {
                    spiral(bright, true);
                    ringAt(center, radius * (1.05 - progress * .62), .062, secondary);
                }
                case LANCE -> lance(bright, secondary);
                case FACETS -> facets(bright, secondary);
                case CLOCK -> clock(bright, secondary);
                case SKY_RIFT -> sky(bright, secondary);
            }
        }

        private void crescents(int bright, int secondary) {
            for (int i = 0; i < arms; i++) {
                double angle = axis + (profile == ArenaResonanceProfile.RADIAL_SLASH
                        ? i * TURN / arms : (i - (arms - 1) * .5) * .47);
                double distance = radius * (.23 + .71 * progress) * (1 - i * .031);
                double spread = profile == ArenaResonanceProfile.ABYSS_SCYTHE ? 1.05 : .49;
                Vec3 last = null;
                for (int j = 0; j <= detail / 2; j++) {
                    double s = (double) j / (detail / 2), a = angle + (s * 2 - 1) * spread;
                    Vec3 point = polar(center, distance * (1 - .22 * Math.abs(s * 2 - 1)), a,
                            .18 + Math.sin(s * Math.PI) * (profile == ArenaResonanceProfile.ABYSS_SCYTHE ? .20 : .7));
                    if (last != null) bar(last, point, .04 + .11 * Math.sin(s * Math.PI), bright);
                    last = point;
                }
                floorBar(polar(center, distance * .66, angle, 0), polar(center, distance, angle, 0), .045, secondary, 3);
            }
        }

        private void lattice(int bright, int secondary) {
            double r = radius * (.24 + .76 * progress);
            for (int i = 0; i < arms; i++) {
                double a = axis + i * TURN / arms;
                Vec3 hub = polar(center, r, a, 0);
                floorBar(center, hub, .039, secondary, 6);
                Vec3 raised = hub.add(0, .4 + 1.8 * progress, 0);
                jewel(raised, .32, a + age * .06, bright);
                Vec3 next = polar(center, r, a + TURN / arms, 0);
                floorBar(hub, next, .067, bright, 4);
            }
        }

        private void storm(int bright, int secondary) {
            double spread = radius * (.45 + progress * .55);
            for (int i = 0; i < arms; i++) {
                double a = axis + i * 2.39996;
                Vec3 base = i == 0 ? center : polar(center, spread * (.48 + i * .063), a, 0);
                Vec3 mast = base.add(Math.cos(a) * .8, 3.2 + i * .65 + 3 * progress, Math.sin(a) * .8);
                if (impact) arc(base, mast, cue.started() + i * 121 + (long) elapsed / 3, .093, bright);
                else bar(base.add(0, .5, 0), mast, .023, secondary);
                jewel(mast, .36 + i * .06, -age * .09, secondary);
                ringAt(base, .55 + progress * (.75 + i * .17), .046, bright);
            }
        }

        private void gates(int bright, int secondary) {
            double spread = radius * (.25 + progress * .66);
            for (int i = 0; i < arms; i++) {
                double a = axis + i * TURN / arms;
                Vec3 foot = polar(center, spread, a, 0);
                Vec3 base = floor(foot);
                if (base == null) continue;
                Vec3 side = new Vec3(-Math.sin(a), 0, Math.cos(a)).scale(.57 + progress * .28);
                Vec3 top = base.add(0, 1.6 + progress * 1.7, 0);
                bar(base.add(side), top, .08, bright);
                bar(top, base.subtract(side), .08, bright);
                bar(base.subtract(side), base.add(0, .8, 0), .06, secondary);
                bar(base.add(0, .8, 0), base.add(side), .06, secondary);
                jewel(top, .24, a, secondary);
                floorBar(center, base, .028, secondary, 4);
            }
        }

        private void fault(int bright, int secondary) {
            double front = radius * (.21 + progress * .79);
            for (int i = 0; i < arms; i++) {
                double a = axis + i * TURN / arms;
                Vec3 start = center;
                for (int j = 1; j <= 5; j++) {
                    double t = j / 5.0;
                    Vec3 next = polar(center, front * t, a + Math.sin(i * 74.7 + j * 12.6) * .18, 0);
                    floorBar(start, next, .082 * (1 - t * .64), bright, near ? 3 : 1);
                    if (impact && near && j % 2 == 0 && profile != ArenaResonanceProfile.GIANT_SWORD) {
                        Vec3 base = floor(next);
                        if (base != null) {
                            double lift = Math.sin(Math.PI * ease((elapsed - j * 1.9) / (profile.recovery * .7)));
                            // Raised rune-bearing faces above the original stone, with a staggered return.
                            shard(base, a + j * .41, Math.max(0, lift) * (1 - t * .5), bright, secondary);
                        }
                    }
                    start = next;
                }
            }
            if (impact) ringAt(center, front, .052, secondary);
        }

        private void seal(int bright, int secondary) {
            double r = radius * (.32 + .58 * progress);
            ringAt(center, r, .053, bright);
            ringAt(center, r * .74, .036, secondary);
            for (int i = 0; i < arms; i++) {
                double angle = axis + i * TURN / arms + (impact ? .06 * elapsed : 0);
                Vec3 point = polar(center, r * .85, angle, 0);
                Vec3 at = floor(point);
                if (at != null) jewel(at, .31 + radius * .025, angle, bright);
                floorBar(polar(center, r * .74, angle, 0), polar(center, r, angle + .12, 0), .041, secondary, 2);
            }
        }

        private void chains(int bright, int secondary) {
            double r = radius * (impact ? 1 - progress * .48 : .46 + .54 * progress);
            Vec3 knot = center.add(0, 1.2 + .36 * Math.sin(age * .13), 0);
            for (int i = 0; i < arms; i++) {
                double angle = axis + i * TURN / arms;
                Vec3 footing = floor(polar(center, r, angle, 0));
                if (footing == null) continue;
                Vec3 previous = footing;
                for (int j = 1; j <= (near ? 7 : 4); j++) {
                    double t = j / (near ? 7.0 : 4.0);
                    Vec3 node = footing.lerp(knot, t).add(0, -Math.sin(t * Math.PI) * .58, 0);
                    bar(previous, node, .038, secondary);
                    jewel(node, .14 + (1 - t) * .07, angle + j * .84, bright);
                    previous = node;
                }
            }
        }

        private void spiral(int bright, boolean inward) {
            for (int arm = 0; arm < arms; arm++) {
                Vec3 last = null;
                for (int j = 0; j <= detail / 2; j++) {
                    double t = j / (detail / 2.0);
                    double turn = (inward ? -1 : 1) * (age * .055 + t * (inward ? 3.9 : 4.6));
                    double width = radius * (inward ? .92 - .74 * progress : .35 + .65 * progress);
                    Vec3 next = polar(center, width * (1 - .75 * t), axis + arm * TURN / arms + turn,
                            .13 + t * (inward ? .55 : 3.5));
                    if (last != null) bar(last, next, .044 + t * .036, bright);
                    last = next;
                }
            }
        }

        private void lance(int bright, int secondary) {
            Vec3 start = cue.origin().add(0, .9, 0);
            Vec3 end = cue.focus().add(0, .35, 0);
            Vec3 side = new Vec3(-Math.sin(axis), 0, Math.cos(axis));
            double length = Math.min(42, start.distanceTo(end));
            Vec3 nearEnd = end.lerp(start, start.distanceTo(end) < .01 ? 0 : 1 - length / start.distanceTo(end));
            for (int i = 0; i < arms; i++) {
                double f = ((i + 1.0) / (arms + 1) + (impact ? progress : age * .025)) % 1;
                Vec3 at = nearEnd.lerp(start, f);
                Vec3 width = side.scale(.3 + progress * .65);
                Vec3 tip = at.lerp(end, .08);
                bar(at.add(width), tip, .059, bright);
                bar(at.subtract(width), tip, .059, bright);
                if (impact) floorBar(at, tip, .052, secondary, 2);
            }
            if (impact) ringAt(center, radius * (.25 + .68 * progress), .067, secondary);
        }

        private void facets(int bright, int secondary) {
            double r = radius * (.37 + progress * .55);
            for (int i = 0; i < arms; i++) {
                double a = axis + i * TURN / arms + age * .032;
                Vec3 base = polar(center, r, a, .12);
                Vec3 tip = polar(center, r * .81, a + .06, 1.8 + 1.35 * progress);
                Vec3 left = polar(center, r, a - .26, .58 + progress * .34);
                Vec3 right = polar(center, r, a + .26, .58 + progress * .34);
                blade(base, left, tip, secondary);
                blade(base, tip, right, color(energy * .19, tint));
                bar(left, tip, .055, bright);
                bar(tip, right, .055, bright);
                bar(base, tip, .027, secondary);
            }
        }

        private void clock(int bright, int secondary) {
            double r = radius * (.35 + progress * .63);
            ringAt(center, r, .052, secondary);
            for (int i = 0; i < arms; i++) {
                double a = i * TURN / arms + (impact ? -elapsed : age) * .032;
                Vec3 outer = polar(center, r, a, 0), inner = polar(center, r * .83, a, 0);
                floorBar(outer, inner, i % 3 == 0 ? .11 : .06, bright, 3);
            }
            floorBar(center, polar(center, r * .73, axis - age * .096, 0), .071, bright, 8);
        }

        private void sky(int bright, int secondary) {
            Vec3 source = center.add(0, Math.min(17, 5 + radius * .48), 0);
            for (int i = 0; i < arms; i++) {
                double a = axis + i * TURN / arms + Math.sin(i * 17.1) * .3;
                Vec3 end = polar(source, radius * (.19 + .55 * progress), a, Math.sin(a * 2) * 3.1);
                Vec3 bend = polar(source, source.distanceTo(end) * .55, a + .19, 1.2);
                arc(source, bend, cue.started() + i * 11, .073, bright);
                arc(bend, end, cue.started() + i * 23, .043, secondary);
                if (impact) {
                    Vec3 upper = bend.add(0, .43 + .24 * progress, 0);
                    Vec3 lower = bend.add(0, -.24, 0);
                    int fissure = color(energy * .32, tint);
                    blade(source, lower, upper, fissure);
                    blade(lower, end, upper, fissure);
                    floorBar(center, polar(center, radius * progress, a, 0), .058, secondary, 8);
                }
            }
        }

        private void shard(Vec3 base, double angle, double lift, int bright, int secondary) {
            Vec3 a = polar(base, .45, angle, lift * .41);
            Vec3 b = polar(base, .37, angle + 2.15, lift * .63);
            Vec3 c = polar(base, .40, angle + 4.25, lift * .28);
            Vec3 crown = base.add(0, lift * 1.27, 0);
            blade(a, b, crown, secondary);
            blade(a, crown, c, color(energy * .40, 0x211831));
            bar(c, crown, .033, bright);
        }

        private void ringAt(Vec3 at, double r, double w, int shade) {
            Vec3 last = polar(at, r, 0, 0);
            for (int j = 1; j <= detail; j++) {
                Vec3 next = polar(at, r, j * TURN / detail, 0);
                floorBar(last, next, w, shade, 1);
                last = next;
            }
        }

        private void jewel(Vec3 at, double size, double angle, int shade) {
            Vec3 a = polar(at, size, angle, 0), b = polar(at, size * .55, angle + TURN / 4, .02);
            Vec3 c = polar(at, size, angle + TURN / 2, 0), d = polar(at, size * .55, angle - TURN / 4, .02);
            bar(a, b, .038, shade); bar(b, c, .038, shade);
            bar(c, d, .038, shade); bar(d, a, .038, shade);
        }

        private void floorBar(Vec3 from, Vec3 to, double width, int shade, int steps) {
            Vec3 last = floor(from);
            for (int i = 1; i <= steps; i++) {
                Vec3 next = floor(from.lerp(to, (double) i / steps));
                if (last != null && next != null && Math.abs(next.y - last.y) <= 1.1) bar(last, next, width, shade);
                last = next;
            }
        }

        private Vec3 floor(Vec3 point) {
            var column = BlockPos.containing(point.x, point.y + .9, point.z);
            if (!arena.contains(column.getX(), column.getZ()) || !level.hasChunkAt(column)) return null;
            Double y = FLOOR.get(column.asLong());
            if (y == null) {
                if (FLOOR.size() >= MAX_FLOOR_COLUMNS) return null;
                y = Double.NaN;
                var cursor = column.mutable();
                for (int i = 0; i <= 10; i++, cursor.move(Direction.DOWN)) {
                    var shape = level.getBlockState(cursor).getCollisionShape(level, cursor);
                    if (shape.isEmpty() || !arena.contains(cursor)) continue;
                    y = cursor.getY() + shape.max(Direction.Axis.Y) + .065;
                    break;
                }
                FLOOR.put(column.asLong(), y);
            }
            return Double.isFinite(y) ? new Vec3(point.x, y, point.z) : null;
        }

        private boolean inside(Vec3 point) {
            var block = BlockPos.containing(point);
            return arena.contains(block) && level.hasChunkAt(block);
        }

        private void bar(Vec3 a, Vec3 b, double width, int shade) {
            if (inside(a) && inside(b) && inside(a.lerp(b, .5))) line(out, stack, a, b, width, shade);
        }

        private void blade(Vec3 a, Vec3 b, Vec3 c, int shade) {
            if (inside(a) && inside(b) && inside(c)) tri(out, stack, a, b, c, shade);
        }

        private void arc(Vec3 from, Vec3 to, long seed, double width, int shade) {
            Vec3 last = from;
            for (int i = 1; i <= 5; i++) {
                double t = i / 5.0, sway = Math.sin(t * Math.PI);
                Vec3 next = from.lerp(to, t).add(Math.sin(seed + i * 19.1) * .43 * sway,
                        Math.sin(seed + i * 6.7) * .31 * sway, Math.cos(seed + i * 13.3) * .43 * sway);
                bar(last, next, width, shade);
                last = next;
            }
        }
    }
}
