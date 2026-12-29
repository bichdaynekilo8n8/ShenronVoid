package com.bich.shenron.world.altar;

import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.BitSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Vertical combat volume traced from the authored outer footprint, with air over the gaps. */
public final class ArenaBoundary {
    @FunctionalInterface
    public interface FootprintRow {
        void accept(int z, int firstX, int lastX);
    }

    private record Row(int first, int last) {
        Row include(int x) { return new Row(Math.min(first, x), Math.max(last, x)); }
    }

    private final Map<Integer, List<Row>> rows;
    private final int minY, maxY;

    private ArenaBoundary(Builder builder) {
        rows = builder.finish();
        minY = builder.minY;
        maxY = builder.maxY + 1;
    }

    private static final class Current {
        private static final ArenaBoundary INSTANCE = build(VoidColosseum.VERSION);
    }

    private static final class Legacy {
        private static final ArenaBoundary INSTANCE = build(ShatteredAltar.VERSION);
    }

    private static final class Original {
        private static final ArenaBoundary INSTANCE = build(VoidColosseum.V2);
    }

    public static ArenaBoundary forLayout(int version) {
        return switch (version) {
            case VoidColosseum.VERSION -> Current.INSTANCE;
            case VoidColosseum.V2 -> Original.INSTANCE;
            case ShatteredAltar.VERSION -> Legacy.INSTANCE;
            default -> null;
        };
    }

    private static ArenaBoundary build(int version) {
        var colosseum = VoidColosseum.forLayout(version);
        Builder builder = new Builder(version == VoidColosseum.VERSION,
                colosseum == null ? 0 : (int) colosseum.bounds().minX);
        if (colosseum != null) {
            colosseum.emitAll((pos, state) -> builder.add(pos.getX(), pos.getY(), pos.getZ()));
        } else {
            var blueprint = ShatteredAltar.blueprint();
            blueprint.occupiedChunks().forEach(key -> {
                var chunk = new ChunkPos(key);
                blueprint.bake(chunk.x, chunk.z).emit((x, y, z, material, zone) -> {
                    if (zone != AltarGeometry.Zone.DECORATIVE) builder.add(x, y, z);
                });
            });
        }
        return new ArenaBoundary(builder);
    }

    public boolean contains(BlockPos pos) {
        return pos.getY() >= minY && pos.getY() < maxY && contains(pos.getX(), pos.getZ());
    }

    public boolean contains(int x, int z) {
        return covers(z, x, x);
    }

    public void forEachRow(FootprintRow consumer) {
        rows.forEach((z, runs) -> runs.forEach(run -> consumer.accept(z, run.first, run.last)));
    }

    public int minY() { return minY; }
    public int maxYExclusive() { return maxY; }

    public boolean contains(AABB box) {
        if (box.minY < minY || box.maxY > maxY) return false;
        int west = Mth.floor(box.minX), east = Mth.floor(Math.nextDown(box.maxX));
        for (int z = Mth.floor(box.minZ); z <= Mth.floor(Math.nextDown(box.maxZ)); z++)
            if (!covers(z, west, east)) return false;
        return true;
    }

    private boolean covers(int z, int west, int east) {
        for (Row run : rows.getOrDefault(z, List.of()))
            if (west >= run.first && east <= run.last) return true;
        return false;
    }

    public boolean overlaps(ChunkPos pos) {
        for (int z = pos.getMinBlockZ(); z <= pos.getMaxBlockZ(); z++)
            for (Row run : rows.getOrDefault(z, List.of()))
                if (run.first <= pos.getMaxBlockX() && run.last >= pos.getMinBlockX()) return true;
        return false;
    }

    public boolean overlapsSection(int y) { return y < maxY && y + 16 > minY; }

    public static boolean visibleFrom(int layout, Vec3 point, double legacyRadius) {
        if (layout != VoidColosseum.VERSION)
            return point.distanceToSqr(AltarEncounter.anchor()) <= legacyRadius * legacyRadius;
        return Current.INSTANCE.nearFootprint(point, 16);
    }

    private boolean nearFootprint(Vec3 point, int margin) {
        double dy = Math.max(0, Math.max(minY - point.y, point.y - maxY));
        if (dy > margin) return false;
        for (int z = Mth.floor(point.z - margin); z <= Mth.floor(point.z + margin); z++) {
            double dz = Math.max(0, Math.max(z - point.z, point.z - z - 1));
            for (Row run : rows.getOrDefault(z, List.of())) {
                double dx = Math.max(0, Math.max(run.first - point.x, point.x - run.last - 1));
                if (dx * dx + dy * dy + dz * dz <= margin * margin) return true;
            }
        }
        return false;
    }

    private static final class Builder {
        private final Map<Integer, Row> rows = new HashMap<>();
        private final Map<Integer, BitSet> columns = new HashMap<>();
        private final boolean exact;
        private final int startX;
        private int minY = Integer.MAX_VALUE, maxY = Integer.MIN_VALUE;

        private Builder(boolean exact, int startX) {
            this.exact = exact;
            this.startX = startX;
        }

        private void add(int x, int y, int z) {
            if (exact) columns.computeIfAbsent(z, ignored -> new BitSet()).set(x - startX);
            else {
                Row row = rows.get(z);
                rows.put(z, row == null ? new Row(x, x) : row.include(x));
            }
            minY = Math.min(minY, y);
            maxY = Math.max(maxY, y);
        }

        private Map<Integer, List<Row>> finish() {
            var runs = new HashMap<Integer, List<Row>>();
            rows.forEach((z, row) -> runs.put(z, List.of(row)));
            columns.forEach((z, bits) -> {
                var line = new ArrayList<Row>();
                for (int start = bits.nextSetBit(0); start >= 0; ) {
                    int end = bits.nextClearBit(start);
                    line.add(new Row(startX + start, startX + end - 1));
                    start = bits.nextSetBit(end);
                }
                runs.put(z, List.copyOf(line));
            });
            return Map.copyOf(runs);
        }
    }
}
