package com.bich.shenron.world.fracture;

import com.bich.shenron.world.ChunkAvailability;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.FluidTags;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;

import static com.bich.shenron.world.fracture.FracturePacket.Kind.*;
import static com.bich.shenron.world.fracture.FracturePacket.Track;
import static com.bich.shenron.world.fracture.PhenomenonRules.Realm.*;

final class PhenomenonSites {
    private static final int COLUMN_ATTEMPTS = 44;
    private static final int LAVA_VERTICAL_SEARCH = 30;

    enum Layer { AMBIENT, SIGNATURE, MAJOR }

    record Definition(FracturePacket.Kind kind, Layer layer, int stage, int weight, int extraDuration,
                      int minCooldown, int maxCooldown) {
        int duration(int progress) { return kind.duration() + extraDuration * progress / 3; }

        int cooldown(int progress, RandomSource random) {
            return 20 * (minCooldown + random.nextInt(maxCooldown - minCooldown + 1));
        }
    }

    private static Definition ambient(FracturePacket.Kind kind, int weight, int extra) {
        return new Definition(kind, Layer.AMBIENT, 0, weight, extra, 0, 0);
    }

    private static Definition signature(FracturePacket.Kind kind, int weight, int extra) {
        return new Definition(kind, Layer.SIGNATURE, 0, weight, extra, 0, 0);
    }

    private static Definition major(FracturePacket.Kind kind, int stage, int weight, int extra, int low, int high) {
        return new Definition(kind, Layer.MAJOR, stage, weight, extra, low, high);
    }

    private static final Definition[] COMMON = {
            ambient(TREMOR, 4, 20), ambient(DISTORTION, 5, 65), ambient(WHISPER, 5, 28),
            ambient(DUST, 7, 75), ambient(RESONANCE, 7, 38), ambient(SKY_PULSE, 4, 80), ambient(CRACK, 3, 95)
    };
    private static final Definition[][] LOCAL = {
            {signature(VOID_THUNDERSTORM, 10, 140), major(BLACK_SUN, 1, 6, 500, 90, 180),
                    ambient(VOID_FOG, 7, 300), ambient(BLACK_RAIN, 6, 400), ambient(SHADOW_INVASION, 5, 140)},
            {signature(INFERNAL_ERUPTION, 10, 100), major(HELLFIRE_STORM, 1, 8, 260, 58, 100),
                    ambient(SOUL_ESCAPE, 7, 230), ambient(NETHER_CEILING_FRACTURE, 6, 195), ambient(LAVA_REVERSAL, 6, 180)},
            {signature(VOID_HEARTBEAT, 9, 38), signature(ABYSS_LIGHTNING, 7, 100),
                    major(VOID_SINGULARITY, 1, 8, 300, 45, 90), major(DRAGON_AFTERIMAGE, 0, 8, 195, 60, 120),
                    major(ABYSSAL_WATCHER, 2, 9, 178, 60, 120), major(REALITY_COLLAPSE, 3, 18, 160, 60, 120)}
    };
    private static final int[] THUNDER_GAP = {25, 45, 15, 30, 8, 15, 3, 8};
    private static final int[] THUNDER_COUNT = {1, 3, 3, 5, 5, 9, 8, 15};
    private static final int[] ERUPTION_GAP = {25, 45, 15, 30, 8, 18, 4, 10};
    private static final int[] ERUPTION_COUNT = {1, 1, 1, 2, 2, 4, 3, 6};
    private static final int[] HEARTBEAT_GAP = {30, 45, 20, 30, 10, 20, 5, 10};
    private static final int[] ABYSS_GAP = {19, 34, 12, 22, 6, 13, 3, 7};
    private static final int[] SHADOW_COUNT = {1, 1, 1, 2, 2, 4, 3, 6};

    private PhenomenonSites() { }

    static Definition[] common() { return COMMON; }
    static Definition[] local(PhenomenonRules.Realm realm) { return LOCAL[realm.ordinal()]; }

    static int signatureGap(FracturePacket.Kind kind, int progress, RandomSource random) {
        return 20 * PhenomenonRules.roll(switch (kind) {
            case VOID_THUNDERSTORM -> THUNDER_GAP;
            case INFERNAL_ERUPTION -> ERUPTION_GAP;
            case VOID_HEARTBEAT -> HEARTBEAT_GAP;
            default -> ABYSS_GAP;
        }, progress, random);
    }

    static boolean suitable(FracturePacket.Kind kind, PhenomenonRules.Realm realm, ServerPlayer player, FractureData data) {
        var level = player.serverLevel();
        var feet = player.blockPosition();
        // The End has no skylight layer. Use the terrain height to distinguish shelter from open air.
        boolean open = realm != NETHER && ChunkAvailability.hasChunk(level, feet)
                && feet.getY() + 1 >= level.getHeight(Heightmap.Types.MOTION_BLOCKING, feet.getX(), feet.getZ());
        return switch (kind) {
            case VOID_THUNDERSTORM, BLACK_RAIN -> open;
            case BLACK_SUN -> open && Math.abs(Math.cos(level.getTimeOfDay(1) * Math.TAU)) > .63 && level.getRainLevel(1) < .55;
            case CRACK, SKY_PULSE -> realm == NETHER || open;
            case RESONANCE -> player.getUUID().equals(data.holder) && !RealityFracture.carriedRelic(data, player).isEmpty();
            case DRAGON_AFTERIMAGE, VOID_SINGULARITY, ABYSSAL_WATCHER, REALITY_COLLAPSE, ABYSS_LIGHTNING -> open;
            default -> true;
        };
    }

    static int regionalWeight(Definition def, ServerPlayer player) {
        if (def.kind == SOUL_ESCAPE && player.serverLevel().getBiome(player.blockPosition()).is(Biomes.SOUL_SAND_VALLEY))
            return def.weight * 2;
        if (def.kind == DRAGON_AFTERIMAGE && player.position().horizontalDistanceSqr() < 160 * 160)
            return def.weight * 2;
        return def.weight;
    }

    record Site(Vec3 origin, List<Track> tracks) { }

    static Site locate(FracturePacket.Kind kind, PhenomenonRules.Realm realm, ServerPlayer player, FractureData data,
                       int stage, int duration, long seed) {
        var level = player.serverLevel();
        var random = RandomSource.create(seed);
        Vec3 at = player.position();
        Vec3 forward = Vec3.directionFromRotation(0, player.getYRot());
        var points = new ArrayList<Track>();
        switch (kind) {
            case VOID_THUNDERSTORM, ABYSS_LIGHTNING, REALITY_COLLAPSE -> {
                boolean abyss = kind != VOID_THUNDERSTORM;
                int count = PhenomenonRules.roll(THUNDER_COUNT, stage, random);
                if (abyss) count = Math.min(PhenomenonRules.MAX_POINTS, count + 2);
                lightning(level, at, duration, random, points, count, abyss, kind == REALITY_COLLAPSE, seed, stage);
                if (points.isEmpty() && !abyss) return null;
                if (kind == REALITY_COLLAPSE) at = pulseOrigin(level, at, forward, data);
            }
            case INFERNAL_ERUPTION, LAVA_REVERSAL -> {
                int count = kind == LAVA_REVERSAL ? Math.min(3, 1 + stage)
                        : PhenomenonRules.roll(ERUPTION_COUNT, stage, random);
                lava(level, at, random, points, count, stage, duration, kind == LAVA_REVERSAL);
                if (points.isEmpty()) return null;
            }
            case WHISPER, SHADOW_INVASION -> {
                boolean whisper = kind == WHISPER;
                int count = whisper ? 2 + stage : PhenomenonRules.roll(SHADOW_COUNT, stage, random);
                for (int n = 0; n < COLUMN_ATTEMPTS && points.size() < count; n++) {
                    double angle = (random.nextBoolean() ? 1 : -1) * (1.02 + random.nextDouble() * 1.71);
                    var probe = at.add(forward.yRot((float)angle).scale((whisper ? 9 : 13) + random.nextDouble() * 19));
                    var floor = caveFloor(level, probe);
                    if (floor == null) floor = ground(level, probe, 13, false);
                    if (floor == null || !separated(points, floor, 4)) continue;
                    var start = floor.add(0, whisper ? .16 : .35, 0);
                    var target = at.add(0, .44, 0);
                    var end = FractureField.clip(level, start, target);
                    if (whisper) {
                        var head = start.add(0,1.2,0);
                        if (!FractureField.clear(level,player.getEyePosition(),head)) continue;
                        var side = start.subtract(at).multiply(1,0,1).normalize().cross(new Vec3(0,1,0)).scale(2.1);
                        if (n < 25 && level.getMaxLocalRawBrightness(BlockPos.containing(head)) > 7
                                && FractureField.clear(level,head,head.add(side))
                                && FractureField.clear(level,head,head.subtract(side))) continue;
                    }
                    if (!whisper && start.distanceToSqr(end) < 4) continue;
                    points.add(new Track(start, whisper ? start : start.lerp(end, .98), 12 + points.size() * (whisper ? 31 : 8)));
                }
                if (points.isEmpty()) return null;
            }
            case SOUL_ESCAPE -> {
                for (int i = 0; i < COLUMN_ATTEMPTS && points.size() < 4 + stage * 2; ++i) {
                    double a = random.nextDouble() * Math.TAU;
                    double distance = 3 + random.nextDouble() * 13;
                    var surface = caveFloor(level, at.add(Math.cos(a) * distance, 0, Math.sin(a) * distance));
                    if (surface == null || !separated(points, surface, 2)) continue;
                    var cell = BlockPos.containing(surface.add(0, -.07, 0));
                    var block = level.getBlockState(cell);
                    boolean soul = block.is(Blocks.SOUL_SAND) || block.is(Blocks.SOUL_SOIL)
                            || block.is(BlockTags.SOUL_SPEED_BLOCKS);
                    if (!soul && i < 24) continue;
                    var start = surface.add(0, .69, 0);
                    var approach = start.lerp(at, .68).add(0, 2.8 + random.nextDouble() * 3, 0);
                    var end = FractureField.clip(level, start, approach);
                    if (start.distanceToSqr(end) >= 4) points.add(new Track(start,start.lerp(end, .94), points.size() * 7));
                }
                if (points.isEmpty()) return null;
            }
            case HELLFIRE_STORM -> {
                Vec3 floor = caveFloor(level, at.add(forward.scale(7)));
                if (floor == null) return null;
                at = floor.add(0, .13, 0);
                if (FractureField.funnelHeight(level, at) < 5) return null;
            }
            case TREMOR -> {
                for (int i = 0; i < 7 + stage * 2; ++i) {
                    double a = i * FractureField.GOLDEN + random.nextDouble();
                    double r = 1.5 + random.nextDouble() * 8;
                    var sample = at.add(r * Math.cos(a), 1, r * Math.sin(a));
                    double y = FractureField.floor(level, sample, 6);
                    if (!Double.isFinite(y) || !level.getFluidState(BlockPos.containing(sample.x, y - .08, sample.z)).isEmpty()) continue;
                    var start = new Vec3(sample.x, y + .09, sample.z);
                    if (stage >= 1 && i % 4 == 0) {
                        var roof = FractureField.clip(level, start, start.add(0, 14, 0));
                        if (roof.y - start.y >= 4 && roof.y - start.y < 13.99) {
                            points.add(new Track(roof.add(0, -.1, 0), start, 53 + i * 5, true));
                            continue;
                        }
                    }
                    points.add(new Track(start, start.add(0, 1.1 + random.nextDouble() * 2, 0), 48 + i * 5));
                }
            }
            case NETHER_CEILING_FRACTURE, CRACK, SKY_PULSE -> {
                if (realm == NETHER) {
                    var ceiling = ceiling(level, at, forward, random);
                    if (ceiling == null) return null;
                    at = ceiling;
                    if (kind == NETHER_CEILING_FRACTURE) {
                        for (int i = 0; i < 9; ++i) {
                            var cell = BlockPos.containing(at).above().offset((i + 4) % 3 - 1, 0, (i + 4) % 9 / 3 - 1);
                            if (!ChunkAvailability.hasChunk(level, cell) || level.getBlockState(cell).is(Blocks.BEDROCK)
                                    || !level.getBlockState(cell).isCollisionShapeFullBlock(level, cell)
                                    || !level.getBlockState(cell.below()).isAir()) continue;
                            var p = Vec3.atBottomCenterOf(cell).add(0,-.08,0);
                            points.add(new Track(p, FractureField.clip(level, p, p.add(0,-34,0)), 54 + i * 11, true));
                        }
                        if (points.isEmpty()) return null;
                    }
                }
                if (kind == CRACK) {
                    var target = player.position().add(forward.scale(9));
                    var site = realm == NETHER ? caveFloor(level, target) : ground(level, target, 14, false);
                    if (site != null) points.add(new Track(site, site, FractureField.LEAD_TICKS + 28, true));
                }
            }
            case ABYSSAL_WATCHER -> {
                var eye = clearSky(level, at, forward, 45, 30);
                var target = ground(level, at.add(forward.scale(5)), 12, false);
                if (target != null) {
                    var lane = new Track(eye, target, duration * 2 / 3, true);
                    if (FractureField.strikeClear(level, kind, lane, seed, 0, stage)) points.add(lane);
                }
                at = eye;
            }
            case VOID_SINGULARITY -> at = clearSky(level, at, forward, 15, 6);
            case DRAGON_AFTERIMAGE -> at = clearSky(level, at, forward, 34, 22);
            case VOID_HEARTBEAT -> at = pulseOrigin(level, at, forward, data);
            default -> { }
        }
        return new Site(at, List.copyOf(points));
    }

    private static Vec3 pulseOrigin(ServerLevel level, Vec3 at, Vec3 forward, FractureData data) {
        Vec3 center = data.impactSite != null && data.impactSite.dimension() == level.dimension()
                ? Vec3.atBottomCenterOf(data.impactSite.pos()) : new Vec3(.5, 66, .5);
        if (at.distanceToSqr(center) < 125 * 125) return center;
        Vec3 nearby = at.add(forward.scale(23));
        var floor = ground(level, nearby, 12, false);
        return floor == null ? nearby : floor;
    }

    private static Vec3 clearSky(ServerLevel level, Vec3 at, Vec3 forward, double distance, double lift) {
        var ahead = at.add(forward.scale(distance));
        var column = BlockPos.containing(ahead);
        double y = ahead.y;
        if (ChunkAvailability.hasChunk(level, column)) y = Math.max(y, level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,
                column.getX(), column.getZ()));
        return new Vec3(ahead.x, y + lift, ahead.z);
    }

    private static Vec3 ground(ServerLevel level, Vec3 at, int heightRange, boolean open) {
        var probe = BlockPos.containing(at);
        if (!ChunkAvailability.hasChunk(level, probe)) return null;
        int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, probe.getX(), probe.getZ());
        if (y <= level.getMinBuildHeight() || Math.abs(y - at.y) > heightRange) return null;
        var floor = new BlockPos(probe.getX(), y, probe.getZ());
        if (open && y < level.getHeight(Heightmap.Types.MOTION_BLOCKING, probe.getX(), probe.getZ())
                || !level.getFluidState(floor).isEmpty()
                || !level.getBlockState(floor).isAir()
                || !level.getBlockState(floor.above()).isAir()) return null;
        var below = floor.below();
        return level.getBlockState(below).isFaceSturdy(level, below, net.minecraft.core.Direction.UP)
                ? Vec3.atBottomCenterOf(floor) : null;
    }

    private static void lightning(ServerLevel level, Vec3 at, int duration, RandomSource random,
                                  List<Track> points, int count, boolean abyss, boolean collapse, long seed, int stage) {
        for (int i = 0; i < COLUMN_ATTEMPTS && points.size() < count; i++) {
            double radius = points.isEmpty() && i < 6 ? 1 + random.nextDouble() * 4 : 25 + 75 * random.nextDouble();
            double angle = random.nextDouble() * Math.TAU;
            var candidate = at.add(Math.cos(angle) * radius, 0, Math.sin(angle) * radius);
            var base = ground(level, candidate, abyss ? 145 : 70, true);
            if (base == null && !abyss) base = waterSurface(level, candidate);
            int lane = points.size();
            Vec3 from, to;
            boolean hazardous = false;
            if (abyss) {
                var column = BlockPos.containing(candidate);
                if (!ChunkAvailability.hasChunk(level, column)) continue;
                boolean pillar = base != null && level.getBlockState(BlockPos.containing(base).below()).is(Blocks.OBSIDIAN);
                if (pillar) from = base;
                else if (lane % 3 == 0 && level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, column.getX(), column.getZ())
                        <= level.getMinBuildHeight() + 1) from = candidate.add(0, -Math.min(50, candidate.y - level.getMinBuildHeight()), 0);
                else from = candidate.add(0, 19 + random.nextDouble() * 36, 0);
                to = lane % 3 == 1 ? at.add(0, 29 + lane * 1.8, 0)
                        : candidate.add(-Math.sin(angle) * 56, 40 + random.nextDouble() * 28, Math.cos(angle) * 56);
                if (base != null && !pillar && lane % 2 == 0) {
                    hazardous = true;
                    to = base;
                    from = base.add(5, 36 + random.nextDouble() * 17, -7);
                }
                if (pillar && lane % 3 != 1) {
                    for (int n = 0; n < 8; n++) {
                        double other = angle + .53 + n * .39;
                        var top = ground(level, at.add(Math.cos(other) * 52, 0, Math.sin(other) * 52), 145, true);
                        if (top != null && level.getBlockState(BlockPos.containing(top).below()).is(Blocks.OBSIDIAN)
                                && top.distanceToSqr(from) > 100) { to = top; break; }
                    }
                }
            } else {
                if (base == null) continue;
                if (lane % 5 == 4) {
                    from = base.add(0, 36, 0);
                    to = from.add(-Math.sin(angle) * 56, 9, Math.cos(angle) * 56);
                } else {
                    hazardous = true;
                    to = base;
                    from = to.add(-Math.cos(angle) * 18, 44 + random.nextDouble() * 28, -Math.sin(angle) * 18);
                }
            }
            if (separated(points, to, 5)) {
                int lead = collapse ? duration / 3 : FractureField.LEAD_TICKS;
                int delay = lead + lane * Math.max(5, (duration - lead - 34) / count) + random.nextInt(5);
                var track = new Track(from, to, delay, hazardous);
                var kind = collapse ? REALITY_COLLAPSE : abyss ? ABYSS_LIGHTNING : VOID_THUNDERSTORM;
                if (FractureField.strikeClear(level, kind, track, seed, lane, stage)) points.add(track);
            }
        }
    }

    private static Vec3 caveFloor(ServerLevel level, Vec3 target) {
        double height = FractureField.floor(level, target.add(0, 2, 0), 11);
        if (!Double.isFinite(height)) return null;
        var floor = new Vec3(target.x, height, target.z);
        if (!level.getFluidState(BlockPos.containing(floor.add(0, -.05, 0))).isEmpty()) return null;
        return FractureField.clear(level, floor.add(0, .035, 0), floor.add(0, 1.7, 0)) ? floor : null;
    }

    private static Vec3 waterSurface(ServerLevel level, Vec3 pos) {
        var cell = BlockPos.containing(pos);
        if (!ChunkAvailability.hasChunk(level, cell)) return null;
        cell = cell.atY(level.getHeight(Heightmap.Types.MOTION_BLOCKING, cell.getX(), cell.getZ()) - 1);
        var fluid = level.getFluidState(cell);
        if (!fluid.is(FluidTags.WATER)) return null;
        return Vec3.atBottomCenterOf(cell).add(0, fluid.getHeight(level, cell), 0);
    }

    private static void lava(ServerLevel level, Vec3 at, RandomSource random, List<Track> points, int count,
                             int stage, int duration, boolean reversed) {
        int x = Mth.floor(at.x), y = Mth.floor(at.y), z = Mth.floor(at.z);
        var probe = new BlockPos.MutableBlockPos();
        for (int i = 0; i < COLUMN_ATTEMPTS && points.size() < count; i++) {
            double theta = random.nextDouble() * Math.TAU;
            double distance = 7 + random.nextDouble() * 34;
            int px = x + (int) (distance * Math.cos(theta)), pz = z + (int) (distance * Math.sin(theta));
            if (!ChunkAvailability.hasChunk(level, probe.set(px, y, pz))) continue;
            int top = Math.min(level.getMaxBuildHeight() - 11, y + 7);
            for (int py = top; py >= Math.max(level.getMinBuildHeight() + 1, y - LAVA_VERTICAL_SEARCH); py--) {
                if (!level.getFluidState(probe.set(px, py, pz)).is(FluidTags.LAVA)
                        || !level.getBlockState(probe.set(px, py + 1, pz)).isAir()) continue;
                var fluidCell = new BlockPos(px, py, pz);
                double surface = py + level.getFluidState(fluidCell).getHeight(level, fluidCell);
                var start = new Vec3(px + .5, surface + .022, pz + .5);
                if (!separated(points, start, 6)) break;
                int target = reversed ? 5 + stage * 2 : 10 + stage * 4 + random.nextInt(9);
                int clear = 0;
                while (clear < target && py + clear + 1 < level.getMaxBuildHeight()
                        && level.getBlockState(probe.set(px, py + clear + 1, pz)).isAir()) clear++;
                if (clear >= (reversed ? 5 : 10)) {
                    int delay = FractureField.LEAD_TICKS + points.size() * Math.max(4, (duration - 114) / count);
                    points.add(new Track(start, start.add(0, clear - .6, 0), delay, true));
                }
                break;
            }
        }
    }

    private static Vec3 ceiling(ServerLevel level, Vec3 at, Vec3 view, RandomSource random) {
        var probe = new BlockPos.MutableBlockPos();
        for (int i = 0; i < 10; i++) {
            double theta = random.nextDouble() * Math.TAU;
            var sample = at.add(view.scale(9)).add(12 * Math.cos(theta), 0, 12 * Math.sin(theta));
            int x = Mth.floor(sample.x), y = Mth.floor(sample.y), z = Mth.floor(sample.z);
            if (!ChunkAvailability.hasChunk(level, probe.set(x, y, z))) continue;
            for (int q = y + 3; q <= Math.min(y + 28, level.getMaxBuildHeight() - 1); q++) {
                if (level.getBlockState(probe.set(x, q, z)).isAir()) continue;
                if (level.getBlockState(probe).isCollisionShapeFullBlock(level, probe)
                        && level.getBlockState(probe.set(x, q - 1, z)).isAir())
                    return new Vec3(x + .5, q - .16, z + .5);
                break;
            }
        }
        return null;
    }

    private static boolean separated(List<Track> points, Vec3 anchor, double spacing) {
        for (var previous : points) if (Math.min(previous.from().distanceToSqr(anchor), previous.to().distanceToSqr(anchor))
                < spacing * spacing) return false;
        return true;
    }
}
