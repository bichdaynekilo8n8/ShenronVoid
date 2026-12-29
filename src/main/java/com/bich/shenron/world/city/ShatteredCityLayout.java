package com.bich.shenron.world.city;

import com.bich.shenron.world.altar.ShatteredAltar;
import com.google.gson.Gson;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.OptionalInt;
import java.util.Random;
import java.util.function.BiFunction;
import java.util.function.Predicate;
import java.util.function.Supplier;

/** Seeded placement of chunk-sized slices from the coherent Mosslorn export. */
public final class ShatteredCityLayout {
    public static final int LEGACY_VERSION = 9;
    public static final int VERSION = 10;
    public static final int BUILD_MIN_Y = -64;
    public static final int BUILD_HEIGHT = 448;
    public static final int CITY_LIMIT = 500;
    public static final int ARENA_CLEAR_RADIUS = ShatteredAltar.RADIUS + 32;
    public static final int MIN_Y = -60;
    public static final int MAX_Y = BUILD_MIN_Y + BUILD_HEIGHT - 8;
    private static final int LEGACY_MAX_Y = 200;
    private static final int LEGACY_VERTICAL_GAP = 16;
    private static final int SOURCE_HALF_SIZE = 512;
    private static final long SALT = 0x5348434954593035L;
    public static final int REGION = 512;
    static final int CENTRAL_RADIUS = CITY_LIMIT / 16 * 16;
    public static final int WORLD_LIMIT = 29_999_984;
    static final int ISLAND_HORIZONTAL_GAP = 32, ISLAND_VERTICAL_GAP = 24;
    static final int CENTRAL_GAP = 32;
    private static final long ARCHIPELAGO_SALT = 0x4d4f53534c4f5235L;
    private static final long OUTSKIRTS_SALT = 0x4d4f535352494d37L;
    private static final int OUTSKIRTS_LIMIT = 1920;

    private ShatteredCityLayout() { }

    public record District(String name, String variant, int y) { }

    public record Module(int x, int z, int district, String asset, int low, int high, boolean alternate) { }

    private record Manifest(int layout_version, List<District> districts, List<Module> modules,
                            List<District> gardens, List<Module> gardenModules) { }

    private static final class Assets {
        private static final Manifest MANIFEST = readManifest();
        private static final List<District> ALL = java.util.stream.Stream.concat(
                MANIFEST.districts.stream(), MANIFEST.gardens.stream()).toList();
        private static final Map<Module, byte[]> COLUMNS = columns();
        private static final Map<Module, Footprint[]> MASKS = masks();
        private static final Map<IslandKind, List<Blueprint>> BLUEPRINTS = blueprints();
        private static final List<Blueprint> MAINS = singles(3, 5, 6, 7, 8, 12, 13, 16);
        private static final List<Blueprint> MEDIUM = singles(0, 1, 2, 9, 4, 11, 14);

        private static List<Blueprint> singles(int... ids) {
            return java.util.Arrays.stream(ids).mapToObj(id -> BLUEPRINTS.values().stream().flatMap(List::stream)
                    .filter(bp -> bp.districtMask == 1 << id).findFirst().orElseThrow()).toList();
        }

        private static final List<Blueprint> SMALL = List.of(21, 22, 23, 24).stream()
                .map(id -> blueprint(IslandKind.GARDEN, id)).toList();

        // Two unsigned bytes per X/Z column, relative to module.low. 255 denotes air.
        private static Map<Module, byte[]> columns() {
            var index = new HashMap<Module, byte[]>();
            try (var input = new java.io.DataInputStream(new java.util.zip.GZIPInputStream(Objects.requireNonNull(
                    ShatteredCityLayout.class.getResourceAsStream("/data/shenronvoid/structure/mosslorn/columns.bin.gz"))))) {
                for (var group : List.of(MANIFEST.modules, MANIFEST.gardenModules)) for (var module : group) {
                    byte[] data = new byte[512];
                    input.readFully(data);
                    index.put(module, data);
                }
                if (input.read() != -1) throw new IllegalStateException("Stale Mosslorn columns");
                return Map.copyOf(index);
            } catch (java.io.IOException e) {
                throw new IllegalStateException("Missing Mosslorn columns", e);
            }
        }

        private static Map<Module, Footprint[]> masks() {
            var result = new HashMap<Module, Footprint[]>();
            COLUMNS.forEach((module, data) -> {
                var rotations = new Footprint[4];
                for (int spin = 0; spin < 4; spin++) {
                    int x0 = 16, z0 = 16, x1 = 0, z1 = 0;
                    for (int x = 0; x < 16; x++) for (int z = 0; z < 16; z++) {
                        if (data[column(x, z, spin)] == -1) continue;
                        x0 = Math.min(x, x0);
                        z0 = Math.min(z, z0);
                        x1 = Math.max(x, x1);
                        z1 = Math.max(z, z1);
                    }
                    rotations[spin] = new Footprint(x0, module.low, z0, x1, module.high, z1);
                }
                result.put(module, rotations);
            });
            return Map.copyOf(result);
        }

        private static Manifest readManifest() {
            var stream = Objects.requireNonNull(ShatteredCityLayout.class.getResourceAsStream(
                    "/data/shenronvoid/structure/mosslorn/layout.json"), "Missing baked Mosslorn layout");
            try (var reader = new InputStreamReader(stream, StandardCharsets.UTF_8)) {
                var data = new Gson().fromJson(reader, Manifest.class);
                if (data.layout_version != VERSION) throw new IllegalStateException("Mosslorn layout version mismatch");
                return data;
            } catch (java.io.IOException error) {
                throw new IllegalStateException("Could not read baked Mosslorn layout", error);
            }
        }
    }

    public record Placement(Module module, int cx, int cz, int originX, int y, int originZ) {
        public int maxY() {
            return y + module.high - module.low;
        }
    }

    public record Point(int x, int y, int z) { }

    public enum IslandKind { RUIN, CITY, ANCIENT, METROPOLIS, GARDEN }
    public enum Size { COLOSSAL, LARGE, MEDIUM, SMALL, FRAGMENT }
    public enum Style {
        SANCTUARY("Overgrown Sanctuary", 0, 2, 7, 17, 21),
        METROPOLIS("Forgotten Metropolis", 1, 3, 6, 16, 20, 24),
        ARCHIVES("Ancient Archives", 4, 8, 11, 19, 22),
        RAILWAY("Fractured Railway", 5, 10, 12, 15, 18, 24),
        ABYSS("Abyssal Ruins", 8, 13, 14, 16, 20, 22),
        GARDENS("Celestial Gardens", 0, 2, 9, 17, 23);

        public final String title;
        final int preferred;
        Style(String title, int... districts) {
            this.title = title;
            int mask = 0;
            for (int i : districts) mask |= 1 << i;
            preferred = mask;
        }
    }

    /** Inclusive block bounds, including the full rotated module and all damage variants. */
    public record Footprint(int minX, int minY, int minZ, int maxX, int maxY, int maxZ) {
        public boolean overlaps(Footprint other, int gap) {
            return minX <= other.maxX + gap && maxX + gap >= other.minX
                    && minZ <= other.maxZ + gap && maxZ + gap >= other.minZ;
        }

        public boolean overlaps3d(Footprint other, int horizontalGap, int verticalGap) {
            return minY <= other.maxY + verticalGap && maxY + verticalGap >= other.minY
                    && overlaps(other, horizontalGap);
        }

        private boolean containsPoint(int x, int z) { return x >= minX && x <= maxX && z >= minZ && z <= maxZ; }

        public double distanceSquared(double x, double z) {
            double dx = x - Math.clamp(x, minX, (double) maxX + 1);
            double dz = z - Math.clamp(z, minZ, (double) maxZ + 1);
            return dx * dx + dz * dz;
        }

        public boolean withinWorld() {
            return minX >= -WORLD_LIMIT && maxX < WORLD_LIMIT && minZ >= -WORLD_LIMIT && maxZ < WORLD_LIMIT
                    && minY >= MIN_Y && maxY <= MAX_Y;
        }
    }

    private static final Footprint CENTRAL_FOOTPRINT = new Footprint(-CENTRAL_RADIUS, MIN_Y, -CENTRAL_RADIUS,
            CENTRAL_RADIUS - 1, MAX_Y, CENTRAL_RADIUS - 1);

    private record Slice(Module base, Module alternate) {}

    private record Blueprint(String name, IslandKind kind, int minX, int minZ, int width, int depth,
                             int low, int high, int districtMask,
                             Tile marker, Map<Long, List<Slice>> tiles) {
        int blocksX(int rotation) { return ((rotation & 1) == 0 ? width : depth) * 16; }
        int blocksZ(int rotation) { return ((rotation & 1) == 0 ? depth : width) * 16; }
        int markerHeight() { return Assets.ALL.get(marker.district).y; }
    }

    public static final class Island {
        private final Blueprint blueprint;
        private final Footprint bounds;
        private final int cx, cz, yShift, rotation, alternatives;
        private final long id, cluster;
        private final Style style;

        private Island(Blueprint blueprint, Footprint bounds, int cx, int cz, int yShift,
                       int rotation, int alternatives, long id, long cluster, Style style) {
            this.blueprint = blueprint;
            this.bounds = bounds;
            this.cx = cx;
            this.cz = cz;
            this.yShift = yShift;
            this.rotation = rotation;
            this.alternatives = alternatives;
            this.id = id;
            this.cluster = cluster;
            this.style = style;
        }

        public Footprint bounds() { return bounds; }

        /** Exact Y bounds of the selected variants, for the operator locator. */
        public Footprint selectedBounds() {
            int low = MAX_Y, high = MIN_Y;
            for (var tile : blueprint.tiles.values()) for (var slice : tile) {
                var module = selected(slice);
                int offset = Assets.ALL.get(module.district).y + yShift;
                low = Math.min(low, offset + module.low);
                high = Math.max(high, offset + module.high);
            }
            return new Footprint(bounds.minX, low, bounds.minZ, bounds.maxX, high, bounds.maxZ);
        }
        public IslandKind kind() { return blueprint.kind; }
        public String name() { return blueprint.name; }
        public int rotation() { return rotation; }
        public long id() { return id; }

        public long cluster() { return cluster; }
        public Style style() { return style; }
        public Size size() {
            if (kind() == IslandKind.METROPOLIS || Integer.bitCount(blueprint.districtMask) > 1) return Size.COLOSSAL;
            if (kind() == IslandKind.RUIN) return Size.FRAGMENT;
            if (blueprint.marker.district >= 21) return Size.SMALL;
            return blueprint.tiles.size() >= 170 ? Size.LARGE : Size.MEDIUM;
        }

        private Module selected(Slice slice) {
            return slice.alternate != null && (alternatives & 1 << slice.base.district) != 0
                    ? slice.alternate : slice.base;
        }

        public Point marker() {
            var tile = blueprint.marker;
            return sourcePoint(SOURCE_HALF_SIZE + tile.x * 16 + 8, 129,
                    SOURCE_HALF_SIZE + tile.z * 16 + 8, tile.district);
        }

        /** Every tile in a district shares the same horizontal transform and vertical displacement. */
        public Point sourcePoint(int mapX, int sourceY, int mapZ, int district) {
            if (district < 0 || district >= Assets.ALL.size()
                    || (blueprint.districtMask & 1 << district) == 0)
                throw new IllegalArgumentException("District is outside " + blueprint.name);
            int x = mapX - SOURCE_HALF_SIZE - blueprint.minX * 16;
            int z = mapZ - SOURCE_HALF_SIZE - blueprint.minZ * 16;
            int transformedX = rotateX(x, z, rotation) + switch (rotation) {
                case 1 -> blueprint.depth * 16;
                case 2 -> blueprint.width * 16;
                default -> 0;
            };
            int transformedZ = rotateZ(x, z, rotation) + switch (rotation) {
                case 2 -> blueprint.depth * 16;
                case 3 -> blueprint.width * 16;
                default -> 0;
            };
            return new Point(cx * 16 + transformedX, Assets.ALL.get(district).y + yShift + sourceY - 129,
                    cz * 16 + transformedZ);
        }

        public List<Placement> inChunk(int chunkX, int chunkZ) {
            var slices = slicesInChunk(chunkX, chunkZ);
            if (slices == null) return List.of();
            var placements = new ArrayList<Placement>(slices.size());
            for (var slice : slices) {
                var module = selected(slice);
                int y = Assets.ALL.get(module.district).y + yShift + module.low;
                placements.add(new Placement(module, chunkX, chunkZ,
                        chunkX * 16 + (rotation == 1 || rotation == 2 ? 15 : 0), y,
                        chunkZ * 16 + (rotation == 2 || rotation == 3 ? 15 : 0)));
            }
            return placements;
        }

        private List<Slice> slicesInChunk(int chunkX, int chunkZ) {
            int x = chunkX - cx, z = chunkZ - cz;
            if (x < 0 || z < 0 || chunkX * 16 > bounds.maxX || chunkZ * 16 > bounds.maxZ) return null;
            int sourceX = switch (rotation) {
                case 1 -> z;
                case 2 -> blueprint.width - 1 - x;
                case 3 -> blueprint.width - 1 - z;
                default -> x;
            };
            int sourceZ = switch (rotation) {
                case 1 -> blueprint.depth - 1 - x;
                case 2 -> blueprint.depth - 1 - z;
                case 3 -> x;
                default -> z;
            };
            return blueprint.tiles.get(chunkKey(sourceX + blueprint.minX, sourceZ + blueprint.minZ));
        }
    }

    /** Owned islands feed the locator and fog. Chunk islands include footprints from neighboring owners. */
    public static final class RegionPlan {
        private final List<Island> islands, chunkIslands;
        private final Map<Long, List<Island>> byChunk;

        private RegionPlan(List<Island> owners, List<Island> visible, Footprint area) {
            islands = List.copyOf(owners);
            chunkIslands = List.copyOf(visible);
            var index = new HashMap<Long, List<Island>>();
            for (var island : visible) {
                int x1 = Math.min(area.maxX, island.bounds.maxX) >> 4;
                int z1 = Math.min(area.maxZ, island.bounds.maxZ) >> 4;
                for (int x = Math.max(area.minX >> 4, island.cx); x <= x1; x++)
                    for (int z = Math.max(area.minZ >> 4, island.cz); z <= z1; z++)
                        if (island.slicesInChunk(x, z) != null)
                            index.computeIfAbsent(chunkKey(x, z), k -> new ArrayList<>(1)).add(island);
            }
            index.replaceAll((key, at) -> List.copyOf(at));
            byChunk = java.util.Collections.unmodifiableMap(index);
        }

        public List<Island> islands() { return islands; }
        public List<Island> chunkIslands() { return chunkIslands; }
        public List<Island> at(int cx, int cz) { return byChunk.getOrDefault(chunkKey(cx, cz), List.of()); }
    }

    public record IslandTile(Island island, int cx, int cz, double distanceSquared) {}

    private record Shore(int edge, int along, int height, int district, int rotation) {}

    private enum Side {
        EAST(1, 0), SOUTH(0, 1), WEST(-1, 0), NORTH(0, -1);

        final int x, z;
        Side(int x, int z) { this.x = x; this.z = z; }

        int edge(Footprint bounds) {
            return x > 0 ? bounds.maxX + 1 : x < 0 ? -bounds.minX : z > 0 ? bounds.maxZ + 1 : -bounds.minZ;
        }

        int along(int blockX, int blockZ) { return -z * blockX + x * blockZ; }
    }

    private record Tile(int x, int z, int district) { }

    private record Offset(int x, int z) {
        private static final Offset ORIGINAL = new Offset(0, 0);
    }

    public record Plan(int rotation, List<Integer> districtHeights,
                       Map<Long, List<Placement>> placements) {
        public Plan {
            districtHeights = List.copyOf(districtHeights);
            placements = Map.copyOf(placements);
        }

        public int centerX() {
            return 0;
        }

        public int centerZ() {
            return 0;
        }

        public List<Placement> inChunk(int cx, int cz) {
            return placements.getOrDefault(chunkKey(cx, cz), List.of());
        }

        /** Converts source-map pixel coordinates and its original NBT Y. */
        public Point sourcePoint(int mapX, int sourceY, int mapZ, int district) {
            int x = mapX - SOURCE_HALF_SIZE;
            int z = mapZ - SOURCE_HALF_SIZE;
            var offset = offset(district, z >> 4);
            x += offset.x * 16;
            z += offset.z * 16;
            return new Point(rotateX(x, z, rotation),
                    districtHeights.get(district) + sourceY - 129, rotateZ(x, z, rotation));
        }
    }

    public static List<District> allDistricts() { return Assets.ALL; }

    /** Original central export, in its save-compatible order. */
    public static List<District> districts() {
        return List.copyOf(Assets.MANIFEST.districts);
    }

    public static List<Module> modules() {
        return java.util.stream.Stream.concat(Assets.MANIFEST.modules.stream(), Assets.MANIFEST.gardenModules.stream()).toList();
    }

    /** The origin sits in the middle of a region. floorDiv also owns the negative seam. */
    public static int regionAt(int block) {
        return (int) Math.floorDiv((long) block + REGION / 2, REGION);
    }

    public static boolean centralChunk(int cx, int cz) {
        int radius = CENTRAL_RADIUS / 16;
        return cx >= -radius && cx < radius && cz >= -radius && cz < radius;
    }

    public static RegionPlan archipelago(long seed, int rx, int rz) {
        return new Planner(seed, () -> plan(seed)).region(rx, rz);
    }

    private static int column(int x, int z, int rotation) {
        int inverse = -rotation & 3;
        return 2 * ((rotateX(x, z, inverse) & 15) + 16 * (rotateZ(x, z, inverse) & 15));
    }

    /** Highest authored non-air block, including roofs and foliage. Not a safe-spawn test. */
    public static OptionalInt topBlock(List<Placement> tiles, int rotation, int x, int z) {
        int index = column(x, z, rotation);
        int top = Integer.MIN_VALUE;
        for (var tile : tiles) {
            var data = Assets.COLUMNS.get(tile.module);
            if (data[index] != -1) top = Math.max(top, tile.y + (data[index + 1] & 255));
        }
        return top == Integer.MIN_VALUE ? OptionalInt.empty() : OptionalInt.of(top);
    }

    // Districts reserve whole tile channels. Smaller gaps compare rotated
    // column envelopes, including alternate damage and local (not district-wide) Y.
    static boolean conflicts(Island a, Island b, int gap) {
        return conflicts(a, b, gap, ISLAND_VERTICAL_GAP);
    }

    static boolean conflicts(Island a, Island b, int gap, int verticalGap) {
        if (!a.bounds.overlaps3d(b.bounds, gap, verticalGap)) return false;
        int margin = (gap + 15) >> 4;
        int x0 = Math.max(a.cx, b.cx - margin), z0 = Math.max(a.cz, b.cz - margin);
        int x1 = Math.min(a.bounds.maxX >> 4, (b.bounds.maxX >> 4) + margin);
        int z1 = Math.min(a.bounds.maxZ >> 4, (b.bounds.maxZ >> 4) + margin);
        for (int x = x0; x <= x1; x++) for (int z = z0; z <= z1; z++) {
            var left = a.slicesInChunk(x, z);
            if (left == null) continue;
            for (int u = x - margin; u <= x + margin; u++) for (int v = z - margin; v <= z + margin; v++) {
                var right = b.slicesInChunk(u, v);
                if (right == null) continue;
                for (var l : left) for (var r : right) {
                    var m = a.selected(l);
                    var n = b.selected(r);
                    int dy = Assets.ALL.get(n.district).y + b.yShift - Assets.ALL.get(m.district).y - a.yShift;
                    if (dy + n.low > m.high + verticalGap || m.low > dy + n.high + verticalGap) continue;
                    var leftMask = Assets.MASKS.get(m)[a.rotation];
                    var rightMask = Assets.MASKS.get(n)[b.rotation];
                    int dx = (x-u)*16, dz = (z-v)*16;
                    int gx = Math.max(0, Math.max(leftMask.minX+dx-rightMask.maxX-1, rightMask.minX-dx-leftMask.maxX-1));
                    int gz = Math.max(0, Math.max(leftMask.minZ+dz-rightMask.maxZ-1, rightMask.minZ-dz-leftMask.maxZ-1));
                    if (gap > 0 && gx*gx + gz*gz >= gap*gap) continue;
                    if (gap >= 16) return true;
                    var p = Assets.COLUMNS.get(m);
                    var q = Assets.COLUMNS.get(n);
                    for (int i = 0; i < 256; i++) {
                        int j = column(i & 15, i >> 4, a.rotation);
                        if (p[j] == -1) continue;
                        int localX = (i & 15) + (x-u)*16, localZ = (i >> 4) + (z-v)*16;
                        for (int tx = Math.max(0, localX-gap); tx <= Math.min(15, localX+gap); tx++)
                            for (int tz = Math.max(0, localZ-gap); tz <= Math.min(15, localZ+gap); tz++) {
                                int k = column(tx, tz, b.rotation);
                                if (q[k] == -1) continue;
                                if (m.low + (p[j] & 255) <= dy + n.low + (q[k+1] & 255) + verticalGap
                                        && dy + n.low + (q[k] & 255) <= m.low + (p[j+1] & 255) + verticalGap)
                                    return true;
                            }
                    }
                }
            }
        }
        return false;
    }

    static int markerBand(int y) {
        int i = 0;
        while (i < Elevation.WEIGHT.length - 1 && y >= Elevation.START[i+1]) i++;
        return i;
    }

    /** Intersect both directions of a child's offset with the usable marker
     * range for its entire blueprint before sampling a weighted height. */
    private static final class Elevation {
        private static final long SALT = 0x564552544943414cL;
        private static final int[] START = {-25, 16, 76, 156, 236, 291, 336};
        // Relative weights compensate for the upper floors that tall buildings cannot use.
        private static final int[] WEIGHT = {19, 18, 20, 21, 43, 61};
        private static final int[] DELTA = {12, 41, 81, 151, 241};

        static int select(long seed, long id, Blueprint bp, int x, int z, Island parent) {
            long key = mix(seed + SALT ^ id);
            int low = Math.max(-25, MIN_Y + 1 - bp.low + bp.markerHeight());
            int high = Math.min(335, MAX_Y - 2 - bp.high + bp.markerHeight());
            int reference = parent == null ? 0 : parent.marker().y;
            int roll = Math.floorMod(key, 100);
            int band = roll < 20 ? 0 : roll < 50 ? 1 : roll < 85 ? 2 : 3;
            if (parent != null) {
                int room = Math.max(high - reference, reference - low);
                int nearest = Math.max(reference - high, low - reference);
                while (band < 3 && nearest >= DELTA[band+1]) band++;
                while (band > 0 && room < DELTA[band]) band--;
            }
            int near = parent == null ? 0 : DELTA[band];
            int far = parent == null ? 0 : DELTA[band+1] - 1;
            double random = (mix(key) >>> 11) * 0x1.0p-53;
            double noise = valueNoise(seed ^ SALT, x, z, 656);
            double jitter = (random + .08 * noise) % 1;
            int total = 0;
            // Count the available integer heights first, then pick one weighted ticket.
            for (int pass = 0; pass < 2; pass++) {
                int ticket = (int) (jitter * total);
                for (int side = parent == null ? 0 : -1; side <= 1; side += 2) {
                    int min = side == 0 ? low : Math.max(low, reference + (side < 0 ? -far : near));
                    int max = side == 0 ? high : Math.min(high, reference + (side < 0 ? -near : far));
                    for (int i = 0; i < WEIGHT.length; i++) {
                        int from = Math.max(min, START[i]), to = Math.min(max, START[i+1]-1);
                        if (to < from) continue;
                        int perBlock = 1000 * WEIGHT[i] / (START[i+1] - START[i]);
                        int weight = (to-from+1) * perBlock;
                        if (pass == 0) total += weight;
                        else if (ticket < weight) return from + ticket / perBlock;
                        else ticket -= weight;
                    }
                }
            }
            throw new IllegalStateException("No viable Mosslorn elevation for " + bp.name);
        }

        static int approach(long seed, long id, Blueprint bp, int shore) {
            int low = Math.max(-25, MIN_Y + 1 - bp.low + bp.markerHeight());
            int high = Math.min(335, MAX_Y - 2 - bp.high + bp.markerHeight());
            var rng = new Random(mix(seed + SALT ^ id));
            int reach = rng.nextInt(180, 241);
            int start = Math.max(low, shore - reach);
            int end = Math.min(high, shore + reach);
            int down = Math.max(0, Math.min(end, shore - 40) - start + 1);
            int up = Math.max(0, end - Math.max(start, shore + 40) + 1);
            if (down + up == 0) return rng.nextInt(low, high+1);
            int offset = rng.nextInt(down + up);
            return offset < down ? start + offset : end - (offset - down);
        }
    }


    private static Island create(Blueprint bp, int rotation, int cx, int cz, int surface, int alternate,
                                 long id, long cluster, Style style, boolean legacy) {
        int shift = surface - bp.markerHeight();
        if (legacy) shift = Math.clamp(shift, MIN_Y + 1 - bp.low, LEGACY_MAX_Y - 2 - bp.high);
        var bounds = new Footprint(cx * 16, bp.low + shift, cz * 16, cx * 16 + bp.blocksX(rotation) - 1,
                bp.high + shift, cz * 16 + bp.blocksZ(rotation) - 1);
        return new Island(bp, bounds, cx, cz, shift, rotation, alternate, id, cluster, style);
    }

    /** Shared main proposals cross packing windows. Only pure proposals participate in
     * priority comparisons, so the dependency radius never grows with exploration. */
    static final class Planner {
        // 81 chunks is coprime with a 32-chunk region. Even the longest main (33 chunks)
        // plus jitter and clearance cannot reach a peer more than two sites away.
        private static final int WINDOW = 81, STEP = WINDOW / 3;
        private final long seed;
        private final boolean legacy;
        private final int verticalGap;
        private final Supplier<Plan> center;
        private final int offsetX, offsetZ;
        private final LinkedHashMap<Long, List<Island>> windows = new LinkedHashMap<>(64, .75F, true);
        private List<Island> outskirts;

        Planner(long seed, Supplier<Plan> center) {
            this(seed, center, VERSION);
        }

        Planner(long seed, Supplier<Plan> center, int version) {
            this.seed = seed;
            legacy = version <= LEGACY_VERSION;
            verticalGap = legacy ? LEGACY_VERTICAL_GAP : ISLAND_VERTICAL_GAP;
            this.center = center;
            offsetX = Math.floorMod(mix(seed + 17), WINDOW);
            offsetZ = Math.floorMod(mix(seed + 47), WINDOW);
        }

        synchronized RegionPlan region(int rx, int rz) {
            var area = regionBounds(rx, rz);
            if (area == null) return new RegionPlan(List.of(), List.of(), area);
            var visible = new LinkedHashMap<Long, Island>();
            var owned = new ArrayList<Island>();
            for (int x = Math.floorDiv((area.minX >> 4) - offsetX, WINDOW);
                 x <= Math.floorDiv((area.maxX >> 4) - offsetX, WINDOW); x++)
                for (int z = Math.floorDiv((area.minZ >> 4) - offsetZ, WINDOW);
                     z <= Math.floorDiv((area.maxZ >> 4) - offsetZ, WINDOW); z++) {
                    long key = chunkKey(x, z);
                    var islands = windows.get(key);
                    if (islands == null) {
                        islands = pack(x, z);
                        if (windows.size() >= 64) windows.pollFirstEntry();
                        windows.put(key, islands);
                    }
                    for (var i : islands) {
                        var b = i.bounds;
                        if (!area.overlaps(b, 0) || visible.putIfAbsent(i.id, i) != null) continue;
                        if (area.containsPoint(midX(b), midZ(b))) owned.add(i);
                    }
                }
            return new RegionPlan(owned, List.copyOf(visible.values()), area);
        }

        private List<Island> pack(int wx, int wz) {
            int x = wx * WINDOW + offsetX, z = wz * WINDOW + offsetZ;
            var pack = new Packing(x, z, regionSeed(seed, wx, wz));
            var area = new Footprint(x * 16, MIN_Y, z * 16, (x + WINDOW)*16 - 1, MAX_Y, (z + WINDOW)*16 - 1);
            List<Island> approaches = List.of();
            if (area.overlaps(CENTRAL_FOOTPRINT, OUTSKIRTS_LIMIT + 2048)) {
                if (outskirts == null) outskirts = outskirts(seed, center.get(), legacy);
                approaches = outskirts;
                for (var i : approaches) if (area.overlaps(i.bounds, 64)) pack.add(i);
            }

            var proposals = new ArrayList<Island>();
            for (int gx = wx*3-3; gx <= wx*3+6; gx++) for (int gz = wz*3-3; gz <= wz*3+6; gz++) {
                var main = main(gx, gz);
                if (valid(main) && clear(main, approaches, 32)) proposals.add(main);
            }
            for (var main : proposals) {
                if (!area.overlaps(main.bounds, 64)) continue;
                boolean winner = true;
                for (var peer : proposals) {
                    if (peer == main || peer.size().compareTo(main.size()) > 0
                            || peer.size() == main.size() && Long.compareUnsigned(peer.id, main.id) < 0) continue;
                    if (conflicts(main, peer, 48, verticalGap)) {
                        winner = false;
                        break;
                    }
                }
                if (winner) pack.add(main);
            }
            pack.fill();
            return List.copyOf(pack.islands);
        }

        private Island main(int gx, int gz) {
            long id = regionSeed(seed ^ SALT, gx, gz);
            var rng = new Random(id);
            int x = gx * STEP + offsetX + rng.nextInt(-7, 8);
            int z = gz * STEP + offsetZ + rng.nextInt(-7, 8);
            var zone = style(x, z, rng);
            int height = legacy ? legacyElevation(x, z) : 0;
            var pool = rng.nextDouble() < .18 ? Assets.BLUEPRINTS.get(IslandKind.METROPOLIS) : Assets.MAINS;
            var bp = choose(pool, zone, rng, 0);
            if (legacy) {
                for (int attempt = 0; attempt < 6 && height > LEGACY_MAX_Y - bp.high + bp.markerHeight() + 12; attempt++)
                    bp = choose(pool, zone, rng, 0);
            } else {
                height = Elevation.select(seed, id, bp, x*16, z*16, null);
            }
            int spin = rng.nextInt(4);
            return create(bp, spin, x - bp.blocksX(spin)/32, z - bp.blocksZ(spin)/32,
                    height, rng.nextInt(), id, id, zone, legacy);
        }

        private static boolean valid(Island i) {
            return i.bounds.withinWorld() && !i.bounds.overlaps(CENTRAL_FOOTPRINT, CENTRAL_GAP);
        }

        private boolean clear(Island candidate, List<Island> occupied, int gap) {
            for (var other : occupied) if (conflicts(candidate, other, gap, verticalGap)) return false;
            return true;
        }

        private Style style(int x, int z, Random rng) {
            Style best = null;
            double highest = -1;
            for (var zone : Style.values()) {
                double score = valueNoise(seed ^ mix(zone.ordinal()+31), x*16, z*16, 1280) + .095*rng.nextDouble();
                if (score > highest) {
                    highest = score;
                    best = zone;
                }
            }
            return best;
        }

        private static Blueprint choose(List<Blueprint> pool, Style style, Random rng, int avoid) {
            var choice = pool.get(rng.nextInt(pool.size()));
            for (int i = 0; i < 4; i++) {
                if ((choice.districtMask & avoid) == 0 && ((choice.districtMask & style.preferred) != 0
                        || rng.nextDouble() < .24)) break;
                choice = pool.get(rng.nextInt(pool.size()));
            }
            return choice;
        }

        private int legacyElevation(int x, int z) {
            double noise = valueNoise(seed ^ 0x45ba82f1L, x*16, z*16, 656);
            return (int) Math.round(Math.clamp(57 + 145 * (noise - .5), -35, 134));
        }

        private final class Packing {
            final List<Island> islands = new ArrayList<>();
            final int[] distance = new int[WINDOW * WINDOW];
            final Random rng;
            final int x, z;
            final long salt;
            int covered;

            Packing(int x, int z, long salt) {
                this.x = x;
                this.z = z;
                this.salt = salt;
                rng = new Random(salt);
                java.util.Arrays.fill(distance, 100);
                for (int i = 0; i < distance.length; i++) {
                    int cx = x + i%WINDOW, cz = z + i/WINDOW;
                    if (centralChunk(cx, cz) || cx < -WORLD_LIMIT/16 || cz < -WORLD_LIMIT/16
                            || cx >= WORLD_LIMIT/16 || cz >= WORLD_LIMIT/16) distance[i] = -1;
                }
            }

            void add(Island island) {
                islands.add(island);
                for (int cx = island.cx; cx <= island.bounds.maxX >> 4; cx++)
                    for (int cz = island.cz; cz <= island.bounds.maxZ >> 4; cz++) {
                        if (island.slicesInChunk(cx, cz) == null) continue;
                        int u = cx - x, v = cz - z;
                        if (u >= 0 && v >= 0 && u < WINDOW && v < WINDOW && distance[u+v*WINDOW] > 0) covered++;
                        for (int j = Math.max(0, v-9); j <= Math.min(WINDOW-1, v+9); j++) {
                            int dz = (j-v)*(j-v);
                            for (int i = Math.max(0, u-9); i <= Math.min(WINDOW-1, u+9); i++) {
                                int k = i + j*WINDOW;
                                distance[k] = Math.min(distance[k], dz + (i-u)*(i-u));
                            }
                        }
                    }
            }

            void fill() {
                int active = 0;
                for (int d : distance) if (d >= 0) active++;
                double weight = coverage(seed, x*16 + WINDOW*8, z*16 + WINDOW*8);
                int target = (int) (active * (.54 + .07 * weight));
                int slot = 0;
                // Recover a missing anchor after priority rejection or world-border clipping.
                if (covered < active * .31) place(Assets.MAINS, slot++, 160, 32);
                // Vertically separated districts fit more often. Keep room for gardens
                // and debris instead of spending the horizontal budget on medium islands.
                double reserve = legacy ? .06 : .095;
                for (int i = 0; i < 19 && covered < target - active*reserve; i++) {
                    if (!place(Assets.MEDIUM, slot++, 280, 16)) break;
                }
                int gardens = weight > .55 ? 8 : 7;
                for (int i = 0; i < gardens && covered < target; i++)
                    if (!place(Assets.SMALL, slot++, 96, 8)) break;
                int debris = weight < .5 ? 4 : 5;
                for (int i = 0; i < debris; i++)
                    if (!place(Assets.BLUEPRINTS.get(IslandKind.RUIN), slot++, 120, 4)) break;
            }

            // Best of a bounded sample. Score the vacant centre, then fit a complete
            // rotated blueprint. A margin on the positive edges separates private fills.
            boolean place(List<Blueprint> pool, int slot, int attempts, int gap) {
                Island best = null;
                double score = -1;
                int peak = -1;
                if (gap < 16) {
                    // Always try the widest remaining hole, including partial border windows.
                    for (int i = 0; i < distance.length; i++)
                        if (distance[i] > 36 && (peak < 0 || distance[i] > distance[peak])) peak = i;
                }
                for (int attempt = 0; attempt < attempts; attempt++) {
                    int index = peak >= 0 && attempt < 6 ? peak : rng.nextInt(distance.length);
                    if (distance[index] < 4) continue;
                    double value = distance[index] + rng.nextDouble()*4;
                    if (value < score) continue;
                    int u = x + index%WINDOW, v = z + index/WINDOW;
                    Island parent = null;
                    double nearest = Double.MAX_VALUE;
                    int avoid = 0;
                    for (var other : islands) {
                        double d = other.bounds.distanceSquared(u*16, v*16);
                        if (d < 192*192) avoid |= other.blueprint.districtMask;
                        if (other.cluster == other.id && d < nearest) {
                            nearest = d;
                            parent = other;
                        }
                    }
                    if (pool == Assets.MAINS) parent = null;
                    var style = parent == null ? style(u, v, rng) : parent.style;
                    var bp = choose(pool, style, rng, avoid);
                    int spin = rng.nextInt(4);
                    int w = bp.blocksX(spin)/16, h = bp.blocksZ(spin)/16;
                    int limit = WORLD_LIMIT/16;
                    int minX = Math.max(x, -limit), maxX = Math.min(x+WINDOW-1, limit)-w;
                    int minZ = Math.max(z, -limit), maxZ = Math.min(z+WINDOW-1, limit)-h;
                    if (minX > maxX || minZ > maxZ) continue;
                    int left = Math.clamp(u-w/2, minX, maxX);
                    int top = Math.clamp(v-h/2, minZ, maxZ);
                    long id = mix(salt + 0x7253L + slot);
                    int height;
                    if (legacy) {
                        height = parent == null ? legacyElevation(u, v) : parent.marker().y
                                + (rng.nextBoolean() ? -1 : 1) * rng.nextInt(4, 17);
                        // Rare hanging debris drops below a low cluster. Full districts cannot
                        // reach this band because their foundations extend 44 blocks down.
                        if (bp.kind == IslandKind.RUIN && height < 0 && (id & 3) == 0) height = -35;
                        else height = Math.clamp(height, -35, 134);
                        if (gap >= 16 && height > LEGACY_MAX_Y - bp.high + bp.markerHeight() + 20
                                && rng.nextDouble() < .8) continue;
                    } else {
                        height = Elevation.select(seed, id, bp, u*16, v*16, parent);
                    }
                    var candidate = create(bp, spin, left, top, height, rng.nextInt(), id,
                            parent == null ? id : parent.id, style, legacy);
                    if (!valid(candidate) || !clear(candidate, islands, gap)) continue;
                    score = value;
                    best = candidate;
                }
                if (best == null) return false;
                add(settle(best, gap));
                return true;
            }

            // Move a complete export toward the shore, never individual slices. Prefer
            // short moves so that filling a deep void still improves its coverage.
            Island settle(Island initial, int gap) {
                int upper = switch (initial.size()) {
                    case FRAGMENT -> 12;
                    case SMALL -> 20;
                    case MEDIUM -> 32;
                    default -> 48;
                };
                if (!clear(initial, islands, upper + 1)) return initial;
                int steps = gap < 16 ? 4 : 2;
                for (int step = 1; step <= steps; step++) {
                    for (var side : Side.values()) {
                        int cx = initial.cx + side.x * step, cz = initial.cz + side.z * step;
                        if (cx < x || cz < z || cx + initial.blueprint.blocksX(initial.rotation)/16 >= x+WINDOW
                                || cz + initial.blueprint.blocksZ(initial.rotation)/16 >= z+WINDOW) continue;
                        var moved = create(initial.blueprint, initial.rotation, cx, cz, initial.marker().y,
                                initial.alternatives, initial.id, initial.cluster, initial.style, legacy);
                        if (valid(moved) && !clear(moved, islands, upper + 1) && clear(moved, islands, gap)) return moved;
                    }
                }
                return initial;
            }
        }
    }

    public static IslandTile nearestTile(int x, int z, int maxRings, BiFunction<Integer, Integer, RegionPlan> regions,
                                          Predicate<Footprint> insideBorder) {
        return nearestTile(x, z, maxRings, regions, insideBorder, Double.NaN);
    }

    static IslandTile nearestTile(int x, int z, int maxRings, BiFunction<Integer, Integer, RegionPlan> regions,
                                  Predicate<Footprint> insideBorder, double observerY) {
        int rx = regionAt(x), rz = regionAt(z);
        IslandTile nearest = null;
        double best = Double.POSITIVE_INFINITY;
        var inspected = new HashSet<Long>();
        for (int ring = 0; ring <= maxRings; ring++) {
            for (int dx = -ring; dx <= ring; dx++) for (int dz = -ring; dz <= ring; dz++) {
                if (Math.max(Math.abs(dx), Math.abs(dz)) != ring) continue;
                for (var island : regions.apply(rx + dx, rz + dz).chunkIslands) {
                    var b = island.bounds;
                    if (!inspected.add(island.id) || !insideBorder.test(b) || b.distanceSquared(x, z) > best) continue;
                    for (int cx = b.minX >> 4; cx <= b.maxX >> 4; cx++)
                        for (int cz = b.minZ >> 4; cz <= b.maxZ >> 4; cz++) {
                            double dxTile = x - Math.clamp(x, cx * 16, cx * 16 + 16);
                            double dzTile = z - Math.clamp(z, cz * 16, cz * 16 + 16);
                            double dist = dxTile * dxTile + dzTile * dzTile;
                            if (dist > best || island.slicesInChunk(cx, cz) == null) continue;
                            if (dist == best && (Double.isNaN(observerY)
                                    || Math.abs(observerY - island.marker().y) >= Math.abs(observerY - nearest.island.marker().y)))
                                continue;
                            best = dist;
                            nearest = new IslandTile(island, cx, cz, dist);
                        }
                }
            }
            // Each inspected region includes all islands intersecting it, regardless of ownership.
            double edge = (ring + .5) * REGION - Math.max(Math.abs(x - (long) rx * REGION), Math.abs(z - (long) rz * REGION));
            if (best <= edge * edge) break;
        }
        return nearest;
    }

    private static Footprint regionBounds(int rx, int rz) {
        long x = (long) rx * REGION - REGION / 2;
        long z = (long) rz * REGION - REGION / 2;
        if (x >= WORLD_LIMIT || x + REGION <= -WORLD_LIMIT || z >= WORLD_LIMIT || z + REGION <= -WORLD_LIMIT)
            return null;
        return new Footprint((int) x, MIN_Y, (int) z, (int) x + REGION - 1, MAX_Y, (int) z + REGION - 1);
    }

    private static long regionSeed(long seed, int rx, int rz) {
        return mix(seed ^ ARCHIPELAGO_SALT ^ mix(chunkKey(rx, rz)));
    }

    static List<Island> outskirts(long seed, Plan city) {
        return outskirts(seed, city, false);
    }

    static List<Island> outskirts(long seed, Plan city, boolean legacy) {
        var occupied = new ArrayList<Footprint>();
        var additions = new ArrayList<Island>(8);
        long salt = mix(seed ^ OUTSKIRTS_SALT);
        for (var side : Side.values()) {
            long id = mix(salt + side.ordinal() * 2);
            var random = new Random(id);
            var anchor = frontier(city, side, random.nextInt(-180, 181));
            int district = anchor.module.district;
            var shore = new Shore(side.edge(CENTRAL_FOOTPRINT), side.along(anchor.cx * 16 + 8, anchor.cz * 16 + 8),
                    city.districtHeights.get(district), district, city.rotation);
            var variant = Assets.ALL.get(district).variant;
            var kind = variant.equals("overgrown") ? IslandKind.GARDEN : IslandKind.CITY;
            var first = outwardIsland(seed, legacy, side, shore, kind, 40, 20, id, random, occupied);
            // A compact intact export can fit beside an established island where a whole district cannot.
            if (first == null) first = outwardIsland(seed, legacy, side, shore, IslandKind.RUIN, 40, 24, id, random, occupied);
            if (first == null) continue;
            additions.add(first);
            var secondKind = switch (random.nextInt(4)) {
                case 0 -> IslandKind.RUIN;
                case 1, 2 -> IslandKind.GARDEN;
                default -> IslandKind.CITY;
            };
            int bend = random.nextBoolean() ? -1 : 1;
            var nextShore = new Shore(side.edge(first.bounds),
                    side.along(midX(first.bounds), midZ(first.bounds)) + bend * random.nextInt(32, 89),
                    first.marker().y, first.blueprint.marker.district,
                    (city.rotation + (random.nextBoolean() ? bend : 0)) & 3);
            var second = outwardIsland(seed, legacy, side, nextShore, secondKind, 64, 36,
                    mix(salt + side.ordinal() * 2 + 1), random, occupied);
            if (second != null) additions.add(second);
        }
        return List.copyOf(additions);
    }

    private static Placement frontier(Plan city, Side side, int along) {
        int x = side.x * (CENTRAL_RADIUS - 8) - side.z * along;
        int z = side.z * (CENTRAL_RADIUS - 8) + side.x * along;
        Placement best = null;
        int distance = Integer.MAX_VALUE;
        for (var tile : city.placements.values()) {
            var candidate = tile.getFirst();
            int dx = candidate.cx * 16 + 8 - x, dz = candidate.cz * 16 + 8 - z;
            int squared = dx * dx + dz * dz;
            if (squared < distance || squared == distance && chunkKey(candidate.cx, candidate.cz) < chunkKey(best.cx, best.cz)) {
                best = candidate;
                distance = squared;
            }
        }
        return Objects.requireNonNull(best, "Missing central Mosslorn frontier");
    }

    private static Island outwardIsland(long seed, boolean legacy, Side side, Shore shore, IslandKind kind, int gap, int verticalRange,
                                       long id, Random random, List<Footprint> occupied) {
        var choices = Assets.BLUEPRINTS.get(kind);
        int start = random.nextInt(choices.size());
        // Consume the original draw in both versions to keep the shore's horizontal RNG sequence.
        int heightOffset = random.nextInt(-verticalRange, verticalRange + 1);
        for (int attempt = 0; attempt < 24; attempt++) {
            var blueprint = choices.get((start + attempt) % choices.size());
            if ((blueprint.districtMask & 1 << shore.district) != 0) continue;
            int width = blueprint.blocksX(shore.rotation), depth = blueprint.blocksZ(shore.rotation);
            int across = shore.edge + gap + random.nextInt(24) + attempt / 6 * 20;
            int tangent = shore.along + random.nextInt(-64, 65);
            int centerX = side.x * (across + width / 2) - side.z * tangent;
            int centerZ = side.z * (across + depth / 2) + side.x * tangent;
            int minX = Math.floorDiv(centerX - width / 2, 16) * 16;
            int minZ = Math.floorDiv(centerZ - depth / 2, 16) * 16;
            int shift = legacy ? Math.clamp(shore.height + heightOffset - blueprint.markerHeight(),
                    MIN_Y + 1 - blueprint.low, LEGACY_MAX_Y - 2 - blueprint.high)
                    : Elevation.approach(seed, id, blueprint, shore.height) - blueprint.markerHeight();
            var bounds = new Footprint(minX, blueprint.low + shift, minZ,
                    minX + width - 1, blueprint.high + shift, minZ + depth - 1);
            if (bounds.minX < -OUTSKIRTS_LIMIT || bounds.maxX >= OUTSKIRTS_LIMIT
                    || bounds.minZ < -OUTSKIRTS_LIMIT || bounds.maxZ >= OUTSKIRTS_LIMIT
                    || bounds.overlaps(CENTRAL_FOOTPRINT, CENTRAL_GAP)
                    || occupied.stream().anyMatch(other -> bounds.overlaps3d(other, ISLAND_HORIZONTAL_GAP,
                            legacy ? LEGACY_VERTICAL_GAP : ISLAND_VERTICAL_GAP)))
                continue;
            occupied.add(bounds);
            return new Island(blueprint, bounds, minX >> 4, minZ >> 4, shift, shore.rotation, random.nextInt(), id, id,
                    kind == IslandKind.GARDEN ? Style.SANCTUARY : Style.METROPOLIS);
        }
        return null;
    }

    private static int midX(Footprint bounds) { return Math.floorDiv(bounds.minX + bounds.maxX + 1, 2); }
    private static int midZ(Footprint bounds) { return Math.floorDiv(bounds.minZ + bounds.maxZ + 1, 2); }

    private static double coverage(long seed, int x, int z) {
        return .80 * valueNoise(seed ^ ARCHIPELAGO_SALT, x, z, 1936)
                + .20 * valueNoise(seed ^ SALT, x, z, 608);
    }

    private static double valueNoise(long seed, int x, int z, int scale) {
        int gx = Math.floorDiv(x, scale), gz = Math.floorDiv(z, scale);
        double fx = Math.floorMod(x, scale) / (double) scale;
        double fz = Math.floorMod(z, scale) / (double) scale;
        fx = fx * fx * (3 - 2 * fx);
        fz = fz * fz * (3 - 2 * fz);
        double north = lerp(unit(seed, gx, gz), unit(seed, gx + 1, gz), fx);
        double south = lerp(unit(seed, gx, gz + 1), unit(seed, gx + 1, gz + 1), fx);
        return lerp(north, south, fz);
    }

    private static double unit(long seed, int x, int z) {
        return (mix(seed ^ mix(chunkKey(x, z))) >>> 11) * 0x1.0p-53;
    }

    private static double lerp(double start, double end, double fraction) {
        return start + (end - start) * fraction;
    }

    private static Map<IslandKind, List<Blueprint>> blueprints() {
        return Map.of(
                IslandKind.RUIN, List.of(blueprint(IslandKind.RUIN, 17), blueprint(IslandKind.RUIN, 18),
                        blueprint(IslandKind.RUIN, 19), blueprint(IslandKind.RUIN, 20)),
                IslandKind.CITY, List.of(blueprint(IslandKind.CITY, 1), blueprint(IslandKind.CITY, 3),
                        blueprint(IslandKind.CITY, 6), blueprint(IslandKind.CITY, 7),
                        blueprint(IslandKind.CITY, 14), blueprint(IslandKind.CITY, 16)),
                IslandKind.ANCIENT, List.of(blueprint(IslandKind.ANCIENT, 4), blueprint(IslandKind.ANCIENT, 5),
                        blueprint(IslandKind.ANCIENT, 8), blueprint(IslandKind.ANCIENT, 10, 15), blueprint(IslandKind.ANCIENT, 11),
                        blueprint(IslandKind.ANCIENT, 12), blueprint(IslandKind.ANCIENT, 13)),
                IslandKind.METROPOLIS, List.of(blueprint(IslandKind.METROPOLIS, 0, 1), blueprint(IslandKind.METROPOLIS, 1, 2),
                        blueprint(IslandKind.METROPOLIS, 12, 13), blueprint(IslandKind.METROPOLIS, 13, 14),
                        blueprint(IslandKind.METROPOLIS, 10, 15)),
                IslandKind.GARDEN, List.of(blueprint(IslandKind.GARDEN, 0), blueprint(IslandKind.GARDEN, 2),
                        blueprint(IslandKind.GARDEN, 9)));
    }

    private static Blueprint blueprint(IslandKind kind, int... districts) {
        int mask = 0;
        var names = new ArrayList<String>();
        for (int district : districts) {
            mask |= 1 << district;
            var d = Assets.ALL.get(district);
            names.add(d.name);
        }
        int x0 = Integer.MAX_VALUE, x1 = Integer.MIN_VALUE, z0 = x0, z1 = x1, low = x0, high = x1;
        var slices = new java.util.LinkedHashMap<Tile, Slice>();
        for (var module : districts[0] >= 21 ? Assets.MANIFEST.gardenModules : Assets.MANIFEST.modules) {
            if ((mask & 1 << module.district) == 0) continue;
            x0 = Math.min(x0, module.x);
            x1 = Math.max(x1, module.x);
            z0 = Math.min(z0, module.z);
            z1 = Math.max(z1, module.z);
            int y = Assets.ALL.get(module.district).y;
            low = Math.min(low, module.low + y);
            high = Math.max(high, module.high + y);
            var tile = new Tile(module.x, module.z, module.district);
            if (!module.alternate) {
                if (slices.putIfAbsent(tile, new Slice(module, null)) != null)
                    throw new IllegalStateException("Duplicate Mosslorn tile: " + module.asset);
            } else {
                var base = slices.get(tile);
                if (base == null || base.alternate != null)
                    throw new IllegalStateException("Unexpected alternate Mosslorn tile: " + module.asset);
                slices.put(tile, new Slice(base.base, module));
            }
        }
        if (high - low > MAX_Y - MIN_Y - 3)
            throw new IllegalStateException("Mosslorn districts exceed the playable height: " + names);
        int width = x1 - x0 + 1, depth = z1 - z0 + 1;
        int centerX = x0 + x1, centerZ = z0 + z1;
        var marker = slices.keySet().stream().min(java.util.Comparator.comparingInt(tile -> {
            int dx = 2 * tile.x - centerX, dz = 2 * tile.z - centerZ;
            return dx * dx + dz * dz;
        })).orElseThrow();
        var tiles = new HashMap<Long, List<Slice>>();
        for (var slice : slices.values())
            tiles.computeIfAbsent(chunkKey(slice.base.x, slice.base.z), ignored -> new ArrayList<>(2)).add(slice);
        tiles.replaceAll((ignored, at) -> List.copyOf(at));
        return new Blueprint(String.join(" + ", names), kind, x0, z0, width, depth,
                low, high, mask, marker, Map.copyOf(tiles));
    }

    public static Plan plan(long seed) {
        var random = new Random(mix(seed ^ SALT));
        int rotation = random.nextInt(4);
        var heights = new ArrayList<Integer>();
        var alternate = new boolean[Assets.MANIFEST.districts.size()];
        for (int i = 0; i < alternate.length; i++) {
            heights.add(Assets.ALL.get(i).y + random.nextInt(-3, 4));
            alternate[i] = random.nextBoolean();
        }

        var modules = new java.util.LinkedHashMap<Tile, Module>();
        for (var module : Assets.MANIFEST.modules) {
            var tile = new Tile(module.x, module.z, module.district);
            if (!module.alternate) {
                if (modules.putIfAbsent(tile, module) != null) {
                    throw new IllegalStateException("Duplicate Mosslorn module " + module.asset);
                }
            } else if (alternate[module.district]) {
                if (modules.replace(tile, module) == null) {
                    throw new IllegalStateException("Alternate Mosslorn module has no base " + module.asset);
                }
            }
        }

        var retainedChunks = new HashSet<Long>();
        for (var module : modules.values()) {
            if (offset(module.district, module.z) == Offset.ORIGINAL) {
                retainedChunks.add(chunkKey(module.x, module.z));
            }
        }
        var placements = new HashMap<Long, List<Placement>>();
        for (var module : modules.values()) {
            var offset = offset(module.district, module.z);
            int x = module.x + offset.x;
            int z = module.z + offset.z;
            int cx = rotateX(x, z, rotation);
            int cz = rotateZ(x, z, rotation);
            if (!allowsChunk(cx, cz) || (offset != Offset.ORIGINAL && retainedChunks.contains(chunkKey(x, z)))) {
                continue;
            }
            int originX = cx * 16 + (rotation == 1 || rotation == 2 ? 15 : 0);
            int originZ = cz * 16 + (rotation == 2 || rotation == 3 ? 15 : 0);
            var placement = new Placement(module, cx, cz, originX, heights.get(module.district) + module.low, originZ);
            if (placement.y < MIN_Y || placement.maxY() > MAX_Y) {
                throw new IllegalStateException("Mosslorn module outside height limits: " + module.asset);
            }
            var atChunk = placements.computeIfAbsent(chunkKey(cx, cz), key -> new ArrayList<>(2));
            if (!atChunk.isEmpty()) {
                // The original export can share a tile across adjoining, disjoint polygon masks.
                // Allow only those original pairs and never overlap a relocated tile.
                var other = atChunk.getFirst().module;
                if (offset != Offset.ORIGINAL || other.x != module.x || other.z != module.z) {
                    throw new IllegalStateException("Mosslorn relocation collision: " + module.asset);
                }
            }
            atChunk.add(placement);
        }
        placements.replaceAll((key, list) -> List.copyOf(list));
        return new Plan(rotation, heights, placements);
    }

    private static Offset offset(int district, int sourceChunkZ) {
        return switch (Assets.ALL.get(district).name) {
            // Keep the two river bridge decks aligned. Move the severed city-side ruins north.
            case "bridge-north" -> sourceChunkZ < 9 ? new Offset(7, -26) : Offset.ORIGINAL;
            case "great-library" -> new Offset(3, 0);
            case "river-splinter" -> new Offset(6, 2);
            case "eastern-splinter" -> new Offset(0, -4);
            case "north-splinter" -> new Offset(2, 16);
            default -> Offset.ORIGINAL;
        };
    }

    /** Full chunk footprint, including the outer face of its edge blocks. Ignore Y for arena isolation. */
    public static boolean allowsChunk(int cx, int cz) {
        if (!centralChunk(cx, cz)) {
            return false;
        }
        int x = 16 * Math.max(0, Math.max(cx, -cx - 1));
        int z = 16 * Math.max(0, Math.max(cz, -cz - 1));
        return x * x + z * z > ARENA_CLEAR_RADIUS * ARENA_CLEAR_RADIUS;
    }

    private static long chunkKey(int x, int z) {
        return ((long) x << 32) ^ (z & 0xFFFFFFFFL);
    }

    private static int rotateX(int x, int z, int rotation) {
        return switch (rotation) {
            case 1 -> -z - 1;
            case 2 -> -x - 1;
            case 3 -> z;
            default -> x;
        };
    }

    private static int rotateZ(int x, int z, int rotation) {
        return switch (rotation) {
            case 1 -> x;
            case 2 -> -z - 1;
            case 3 -> -x - 1;
            default -> z;
        };
    }

    static long mix(long n) {
        n = (n ^ n >>> 30) * 0xbf58476d1ce4e5b9L;
        n = (n ^ n >>> 27) * 0x94d049bb133111ebL;
        return n ^ n >>> 31;
    }
}
