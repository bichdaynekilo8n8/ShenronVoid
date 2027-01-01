package com.bich.shenron.world.fracture;

import com.bich.shenron.world.ChunkAvailability;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;

import java.util.List;

import static com.bich.shenron.world.fracture.FracturePacket.Kind;
import static com.bich.shenron.world.fracture.FracturePacket.Track;
import static com.bich.shenron.world.fracture.FractureTimeline.smooth;

/** World coordinates and server ticks. Rendering and hit tests sample the same field. */
public final class FractureField {
    public static final int LEAD_TICKS = 48, AFTER = 16, SECOND_BEAT = 36;
    public static final double SPEED = 4.1, FRONT = 2.4, MAX_WAVE = 132;
    public static final double BOLT = 1.45, SPLASH = 5, GAZE = 3.5, CONTACT = 1.65;
    public static final double CORE_RADIUS = 4, DRAW = 32, FUNNEL = 4.5, WIND = 18, RIP = 2.3;
    public static final double GOLDEN = 2.39996322973;

    private FractureField() {}

    public static double noise(long seed, int i) {
        long z = seed + 0x9e3779b97f4a7c15L * (i + 1L);
        z = (z ^ (z >>> 30)) * 0xbf58476d1ce4e5b9L;
        z = (z ^ (z >>> 27)) * 0x94d049bb133111ebL;
        return ((z ^ (z >>> 31)) >>> 11) * 0x1.0p-53;
    }

    public static double envelope(double t, double duration) {
        return smooth(t, 0, Math.min(LEAD_TICKS, duration * .22))
                * (1 - smooth(t, Math.max(0, duration - Math.min(42, duration * .18)), duration));
    }

    public static int pulse(Kind kind, int duration) {
        return kind == Kind.REALITY_COLLAPSE ? (int)(duration * .68) : LEAD_TICKS;
    }

    public static int impact(Track track) { return Math.max(LEAD_TICKS, track.delay()); }

    public static boolean strikeEvent(Kind kind) {
        return switch (kind) {
            case VOID_THUNDERSTORM, ABYSS_LIGHTNING, ABYSSAL_WATCHER, REALITY_COLLAPSE, CRACK -> true;
            default -> false;
        };
    }

    /** Seed and lane are stable for the leader, the return stroke and server collision. */
    public static Vec3[] channel(Track track, long seed, int lane, int stage) {
        Vec3 axis = track.to().subtract(track.from());
        Vec3 direction = axis.normalize();
        Vec3 across = direction.cross(Math.abs(direction.y) > .83 ? new Vec3(1, 0, 0) : new Vec3(0, 1, 0)).normalize();
        Vec3 normal = direction.cross(across);
        int count = Math.clamp((int) (axis.length() / 3), 8, 28);
        Vec3[] points = new Vec3[count + 1];
        points[0] = track.from();
        points[count] = track.to();
        for (int i = 1; i < count; i++) {
            double t = (double) i / count;
            int key = i + lane * 37;
            double width = Math.min(3.5, axis.length() * .046) * Math.sin(Math.PI * t) * (.67 + .11 * stage);
            points[i] = track.from().lerp(track.to(), t)
                    .add(across.scale((noise(seed, key) * 2 - 1) * width))
                    .add(normal.scale((noise(~seed, key) * 2 - 1) * width));
        }
        return points;
    }

    static boolean strikeClear(Level level, Kind kind, Track track, long seed, int lane, int stage) {
        if (track.hazardous()) {
            Vec3 feet = track.to().add(0, .08, 0);
            double surface = floor(level, feet, 2);
            if (!Double.isFinite(surface) || Math.abs(surface - track.to().y) > .15) return false;
        }
        if (kind == Kind.CRACK) return track.hazardous() && openImpact(level, track.to());
        if (kind == Kind.ABYSSAL_WATCHER)
            return clear(level, track.from(), track.to().add(0, .035, 0));
        Vec3[] points = channel(track, seed, lane, stage);
        for (int i = 1; i < points.length; i++) {
            Vec3 point = i == points.length - 1 ? points[i].add(0, .035, 0) : points[i];
            if (!clear(level, points[i - 1], point)) return false;
        }
        return true;
    }

    private static boolean openImpact(Level level, Vec3 at) {
        return clear(level, at.add(0, .035, 0), at.add(0, 1.7, 0));
    }

    public static double solarSeparation(double age, int duration, boolean opening) {
        if (opening) return 2.08 * (1 - FractureTimeline.eclipse(age));
        double phase = Math.clamp(age / duration, 0, 1);
        return 2.16 * (1 - smooth(phase, .08, .474) - smooth(phase, .526, .92));
    }

    public static double waveRadius(double age, int beat) { return (age - beat) * SPEED; }

    public static boolean waveContact(double age, int beat, double distance) {
        double radius = waveRadius(age, beat);
        return radius >= 0 && radius <= MAX_WAVE && Math.abs(distance - radius) <= FRONT;
    }

    public static double singularityScale(double phase) {
        return smooth(phase, 0, .19) * (1 - smooth(phase, .78, .96));
    }

    public static double collapseGravity(double phase) {
        return smooth(phase, .39, .58) * (1 - smooth(phase, .71, .83));
    }

    /** Fraction of a unit disc obscured by another unit disc. */
    public static double obscuration(double separation) {
        double halfDistance = Math.min(1, Math.abs(separation) * .5);
        return (2 / Math.PI) * (Math.acos(halfDistance) - halfDistance * Math.sqrt(1 - halfDistance * halfDistance));
    }

    public static double weatherRadius(int stage) { return 22 + stage * 6; }

    public static double fogHeight(int stage, double age, long seed, double x, double z) {
        return 2.7 + .75 * stage + .55 * Math.sin(.16 * x + .12 * z - age * .037 + (seed & 255))
                + .32 * Math.cos(.18 * z + age * .052);
    }

    public static Vec3 wind(long seed, double t, Vec3 p) {
        double a = noise(seed, 0) * Math.TAU + .46 * Math.sin(t * .021 + p.x * .026)
                + .29 * Math.cos(t * .037 - p.z * .051 + p.y * .04);
        double v = .82 + .24 * Math.sin(.057 * t + .08 * p.z) + .08 * Math.cos(.14 * t + p.x);
        return new Vec3(Math.cos(a) * v, .05 * Math.sin(.16 * t + p.x), Math.sin(a) * v);
    }

    public static double tremorFront(double age) {
        return Math.max(0, (age - 14) * .41);
    }

    public static boolean lightDebris(Kind kind) {
        return switch (kind) {
            case TREMOR, INFERNAL_ERUPTION, NETHER_CEILING_FRACTURE, LAVA_REVERSAL -> true;
            default -> false;
        };
    }

    public static boolean molten(Kind kind) {
        return kind == Kind.INFERNAL_ERUPTION || kind == Kind.LAVA_REVERSAL;
    }

    public static boolean lavaSource(Level level, Vec3 from) {
        var cell = BlockPos.containing(from.add(0, -.06, 0));
        if (!ChunkAvailability.hasChunk(level, cell)) return false;
        var fluid = level.getFluidState(cell);
        return fluid.is(FluidTags.LAVA)
                && Math.abs(cell.getY() + fluid.getHeight(level, cell) - from.y) < .19;
    }

    public static boolean ceilingSource(Level level, Vec3 from) {
        var cell = BlockPos.containing(from.add(0, .11, 0));
        if (!ChunkAvailability.hasChunk(level, cell)) return false;
        var state = level.getBlockState(cell);
        return !state.is(Blocks.BEDROCK) && state.isFaceSturdy(level, cell, Direction.DOWN);
    }

    public static double funnelHeight(Level level, Vec3 axis) {
        var top = axis.add(0, 16, 0);
        if (!loaded(level, axis, top)) return 0;
        return Math.max(0, clip(level, axis, top).y - axis.y - .12);
    }

    public static Vec3 funnelAxis(Level level, Vec3 origin, long seed, double age, double height) {
        var base = origin.add(0,height,0);
        var shifted = vortex(origin,seed,age,height);
        return clip(level,base,shifted);
    }

    public static double funnelExtent(Level level, Vec3 origin, long seed, double age) {
        return Math.min(funnelHeight(level,origin),funnelHeight(level,funnelAxis(level,origin,seed,age,0)));
    }

    public static double funnelRadius(int stage, double height, double top) {
        double rise = Math.clamp(height / Math.max(1, top), 0, 1);
        return FUNNEL * (.54 + rise * rise * .61) * (.81 + .063 * stage);
    }

    public static boolean fogColumn(Level level, Vec3 origin, Vec3 point, double surface, int stage) {
        return Double.isFinite(surface) && horizontal(origin, point) <= weatherRadius(stage)
                && Math.abs(surface - origin.y) <= 12
                && clear(level, origin.add(0, 1, 0), new Vec3(point.x, surface + .58, point.z));
    }

    public static double approach(Kind kind, Track track, double age) {
        return smooth(age, track.delay() + 6, track.delay() + (kind == Kind.SOUL_ESCAPE ? 94 : 65));
    }

    public static boolean ghostContact(Kind kind, Track track, double age) {
        double t = age - track.delay();
        if (kind == Kind.SOUL_ESCAPE) return t >= 38 && t <= 98;
        return (t >= 45 && t <= 54) || (t >= 87 && t <= 96);
    }

    public static Vec3 vortex(Vec3 origin, long seed, double t, double height) {
        double a = noise(seed, 3) * Math.TAU + t * .022;
        return origin.add(Math.sin(a) * 3 + Math.cos(a + height * .13) * height * .19, height,
                Math.cos(a * 1.4) * 3 + Math.sin(a + height * .13) * height * .19);
    }

    public static Vec3 ghost(Kind kind, Track tr, long seed, int i, double age) {
        double u = approach(kind, tr, age);
        double a = i * GOLDEN + age * .069 + (seed & 63);
        double swell = Math.sin(Math.PI * u);
        if (kind == Kind.SOUL_ESCAPE)
            return tr.from().lerp(tr.to(), u).add(.61 * swell * Math.cos(a), -.45 * swell, .61 * swell * Math.sin(a));
        return tr.from().lerp(tr.to(), u).add(.28 * swell * Math.cos(a), .12 * Math.sin(a * 1.35), .28 * swell * Math.sin(a));
    }

    public static Vec3 ghost(Level level, Kind kind, Track track, long seed, int lane, double age) {
        Vec3 candidate = ghost(kind,track,seed,lane,age);
        if (kind != Kind.SHADOW_INVASION) return candidate;
        double y = floor(level,candidate.add(0,1.2,0),4);
        if (!Double.isFinite(y) || Math.abs(y-candidate.y) > 1.7) return null;
        double emerge = smooth(age,track.delay()+4,track.delay()+20);
        return new Vec3(candidate.x,y+.29+.48*emerge,candidate.z);
    }

    public static boolean hostile(Kind kind, int i) {
        return (kind == Kind.SHADOW_INVASION || kind == Kind.SOUL_ESCAPE) && (i & 1) == 0;
    }

    public static double horizontal(Vec3 a, Vec3 b) { return Math.hypot(a.x - b.x, a.z - b.z); }

    public static boolean open(Level level, Vec3 p) {
        BlockPos pos = BlockPos.containing(p);
        return ChunkAvailability.hasChunk(level, pos) && p.y >= level.getHeight(Heightmap.Types.MOTION_BLOCKING, pos.getX(), pos.getZ());
    }

    /** Guard the complete ray before clip. The bounding rectangle is tiny for local motion. */
    public static boolean loaded(Level level, Vec3 a, Vec3 b) {
        int ax = (int)Math.floor(a.x) >> 4, az = (int)Math.floor(a.z) >> 4;
        int bx = (int)Math.floor(b.x) >> 4, bz = (int)Math.floor(b.z) >> 4;
        if (Math.abs(ax - bx) > 12 || Math.abs(az - bz) > 12) return false;
        for (int x = Math.min(ax,bx); x <= Math.max(ax,bx); x++)
            for (int z = Math.min(az,bz); z <= Math.max(az,bz); z++)
                if (!level.hasChunk(x, z)) return false;
        return true;
    }

    public static Vec3 clip(Level level, Vec3 a, Vec3 b) {
        if (!loaded(level, a, b)) return a;
        var result = level.clip(new ClipContext(a, b, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, CollisionContext.empty()));
        return result.getType() == HitResult.Type.MISS ? b : result.getLocation();
    }

    public static boolean clear(Level level, Vec3 a, Vec3 b) { return clip(level, a, b) == b; }

    /** Sample only a short column at the point of interest, including Nether caves. */
    public static double floor(Level level, Vec3 p, int down) {
        var cell = new BlockPos.MutableBlockPos();
        cell.set(p.x, p.y, p.z);
        if (!ChunkAvailability.hasChunk(level, cell)) return Double.NaN;
        int top = cell.getY();
        for (int y = top; y >= top - down && y >= level.getMinBuildHeight(); y--) {
            cell.setY(y);
            var state = level.getBlockState(cell);
            if (state.isAir()) continue;
            var shape = state.getCollisionShape(level, cell);
            if (!shape.isEmpty()) return y + shape.max(net.minecraft.core.Direction.Axis.Y);
            if (!state.getFluidState().isEmpty()) return y + state.getFluidState().getHeight(level, cell);
        }
        return Double.NaN;
    }

    /** A small, fixed set of ballistic projectiles. No level entities or per-particle packets. */
    public static final class Flight {
        public final Vec3 start;
        public final int launch;
        public final double radius;
        private final Vec3 velocity;
        private final double gravity;
        private final int lift;
        private final Vec3 apex;
        private int last = -1;
        public int stopped = Integer.MAX_VALUE;
        public Vec3 previous, point;
        public Direction contactFace;
        public boolean cancelled;
        private final Kind kind;
        private final boolean revalidate;
        private boolean lifted;

        private Flight(Kind kind, boolean revalidate, Vec3 start, Vec3 apex, int launch, int lift, Vec3 velocity, double gravity, double radius) {
            this.kind = kind;
            this.revalidate = revalidate;
            this.start = this.previous = this.point = start;
            this.launch = launch;
            this.apex = apex;
            this.lift = lift;
            this.velocity = velocity;
            this.gravity = gravity;
            this.radius = radius;
        }

        public Vec3 sample(double age) {
            double t = Math.max(0, age - launch);
            if (t < lift) {
                double progress = smooth(t, 0, lift), bend = Math.sin(Math.PI * progress);
                return start.lerp(apex, progress).add(velocity.x * 5 * bend, 0, velocity.z * 5 * bend);
            }
            t -= lift;
            // Drag blends the ballistic velocity into the prevailing field.
            double drift = revalidate ? (1 - Math.exp(-.032 * t)) / .032 : t;
            return apex.add(velocity.x * drift, (velocity.y - gravity * t * .5) * t, velocity.z * drift);
        }

        public void advance(Level level, int age) {
            if (age < launch || age <= last || stopped != Integer.MAX_VALUE) return;
            if (age - launch > 80) { stopped = launch + 80; return; }
            if (!lifted && revalidate && (molten(kind) && !lavaSource(level, start) || (kind == Kind.NETHER_CEILING_FRACTURE || kind == Kind.TREMOR)
                    && !ceilingSource(level, start))) {
                cancelled = true;
                stopped = age;
                return;
            }
            lifted = true;
            // Replay only the unobserved prefix on login/restart. Never award damage for past steps.
            for (int t = Math.max(launch, last + 1); t <= age; t++) {
                last = t;
                previous = point;
                Vec3 next = sample(t);
                if (!loaded(level, previous, next)) {
                    cancelled = true;
                    stopped = t;
                    return;
                }
                var fluid = molten(kind) && t > launch + lift + 4 ? ClipContext.Fluid.ANY : ClipContext.Fluid.NONE;
                var hit = level.clip(new ClipContext(previous, next, ClipContext.Block.COLLIDER, fluid, CollisionContext.empty()));
                point = hit.getType() == HitResult.Type.MISS ? next : hit.getLocation();
                if (point != next) contactFace = hit.getDirection();
                if (point != next || t - launch >= 80 || point.y < level.getMinBuildHeight()) {
                    stopped = t;
                    break;
                }
            }
        }
    }

    public static Flight[] flights(Kind kind, long seed, List<Track> tracks) {
        int per = switch (kind) {
            case INFERNAL_ERUPTION -> 4;
            case LAVA_REVERSAL -> 3;
            case NETHER_CEILING_FRACTURE, TREMOR, REALITY_COLLAPSE -> 1;
            default -> 0;
        };
        if (kind == Kind.REALITY_COLLAPSE)
            tracks = tracks.stream().filter(t -> t.from().y - t.to().y > 20).toList();
        Flight[] result = new Flight[tracks.size() * per];
        for (int i = 0; i < result.length; i++) {
            var tr = tracks.get(i / per);
            if (kind == Kind.REALITY_COLLAPSE) {
                // Ground strikes eject end stone. Sky-to-sky arcs remain purely electrical.
                Vec3 start = tr.to().add(0,.08,0);
                tr = new Track(start, start.add(0,3.2 + noise(seed,i)*5,0),impact(tr));
            }
            int n = i % per;
            boolean reverse = kind == Kind.LAVA_REVERSAL, fall = kind == Kind.NETHER_CEILING_FRACTURE
                    || kind == Kind.TREMOR && tr.from().y - tr.to().y > 2;
            double a = noise(seed,i + 20) * Math.TAU;
            double lateral = (.13 + .38 * noise(seed,i + 100)) * (fall ? .12 : reverse ? .47 : 1);
            double h = Math.max(.5, tr.to().y - tr.from().y);
            double g = kind == Kind.TREMOR ? .085 : .115;
            double v = fall || reverse ? 0 : Math.sqrt(2 * g * h) * (1 - .09 * n);
            Vec3 velocity = new Vec3(Math.cos(a) * lateral, v, Math.sin(a) * lateral);
            result[i] = new Flight(kind, tr.hazardous(), tr.from(), reverse ? tr.to() : tr.from(), impact(tr) + n * 3, reverse ? 24 : 0,
                    velocity, g, fall ? .52 : kind == Kind.TREMOR ? .28 : .39);
        }
        return result;
    }
}
