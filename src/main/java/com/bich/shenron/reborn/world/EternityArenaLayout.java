package com.bich.shenron.reborn.world;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.level.levelgen.feature.SpikeFeature.EndSpike;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.LinkedHashMap;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import java.util.UUID;

/** The committed coordinates are independent of subsequent config edits and chunk loads. */
public record EternityArenaLayout(UUID encounter, UUID dragon, BlockPos podium, int radius, double towerRadius,
                                  List<Tower> towers, boolean continuousFloor) {
    public static final int COUNT = 10;
    public static final int DEFAULT_RADIUS = 112;
    public static final double DEFAULT_TOWER_RADIUS = 72;
    public static final int LEGACY_RADIUS = 256;
    public static final double HALF_SPAN = 17;

    public record Tower(int index, EndSpike spike, int footing, AABB envelope) {
        public BlockPos crystal() { return new BlockPos(spike.getCenterX(), spike.getHeight() + 1, spike.getCenterZ()); }
    }

    public EternityArenaLayout {
        towers = List.copyOf(towers);
        if (towers.size() != COUNT || radius < 60 || !Double.isFinite(towerRadius) || towerRadius < 24)
            throw new IllegalArgumentException("Invalid Eternity layout");
    }

    public static EternityArenaLayout create(UUID encounter, UUID dragon, BlockPos podium, int arenaRadius,
                                              double borderClearance, double preferred, int ceiling, List<EndSpike> vanilla) {
        if (vanilla.size() != COUNT) throw new IllegalArgumentException("Ten End spikes are required");
        int radius = Math.min(Math.min(arenaRadius, DEFAULT_RADIUS), (int)Math.floor(borderClearance) - 3);
        if (radius < 60 || ceiling <= podium.getY() + 74) throw new IllegalArgumentException("Insufficient space for Eternity");
        double ring = Math.clamp(preferred, Math.min(48, radius - 28), Math.min(DEFAULT_TOWER_RADIUS, radius - 28));
        var sorted = order(vanilla);
        int min = sorted.stream().mapToInt(EndSpike::getHeight).min().orElseThrow();
        int max = sorted.stream().mapToInt(EndSpike::getHeight).max().orElseThrow();
        var result = new ArrayList<Tower>(COUNT);
        for (int i = 0; i < COUNT; i++) {
            double a = angle(i);
            EndSpike old = sorted.get(i);
            int x = podium.getX() + (int)Math.round(ring * Math.cos(a));
            int z = podium.getZ() + (int)Math.round(ring * Math.sin(a));
            int base = podium.getY() - 1;
            int top = base + 16 + (int)Math.round(12.0 * (old.getHeight() - min) / Math.max(1, max - min));
            var spike = new EndSpike(x, z, Math.clamp(old.getRadius() - 1, 2, 3), top, false);
            result.add(new Tower(i, spike, base, bounds(spike, base, ring, true)));
        }
        return new EternityArenaLayout(encounter, dragon, podium, radius, ring, result, true);
    }

    public static double angle(double i) { return Math.PI * 2 * i / COUNT; }
    static List<EndSpike> order(List<EndSpike> spikes) {
        return spikes.stream().sorted(Comparator.comparingDouble(s ->
                Math.floorMod(Math.round(Math.toDegrees(Math.atan2(s.getCenterZ(), s.getCenterX()))), 360))).toList();
    }
    public Vec3 center() { return Vec3.atBottomCenterOf(podium); }
    public List<EndSpike> spikes() { return towers.stream().map(Tower::spike).toList(); }
    public double highest() { return towers.stream().mapToDouble(t -> t.envelope().maxY).max().orElse(podium.getY()); }
    public boolean contains(double x, double z) {
        double dx = x - (podium.getX() + .5), dz = z - (podium.getZ() + .5);
        return dx * dx + dz * dz <= (double)radius * radius;
    }

    public boolean contains(BlockPos pos) { return contains(pos.getX() + .5, pos.getZ() + .5); }

    public int floorY() { return podium.getY() - 1; }

    static Map<BlockPos, BlockState> approach(EndSpike spike, int floor) {
        var blocks = new LinkedHashMap<BlockPos, BlockState>();
        int radius = spike.getRadius() + 4;
        int top = spike.getHeight() - 1;
        for (int step = 0; step < 8 * radius; step++) {
            int side = step / (2 * radius), offset = step % (2 * radius);
            int x = side == 0 ? -radius + offset : side == 1 ? radius : side == 2 ? radius - offset : -radius;
            int z = side == 0 ? -radius : side == 1 ? -radius + offset : side == 2 ? radius : radius - offset;
            int y = floor + (top - floor) * (step + 1) / (8 * radius);
            if (y == floor) continue;
            blocks.put(new BlockPos(spike.getCenterX() + x, y, spike.getCenterZ() + z), Blocks.END_STONE_BRICKS.defaultBlockState());
            int innerX = side % 2 == 0 ? x : x - Integer.signum(x);
            int innerZ = side % 2 == 0 ? z - Integer.signum(z) : z;
            blocks.put(new BlockPos(spike.getCenterX() + innerX, y, spike.getCenterZ() + innerZ), Blocks.END_STONE_BRICKS.defaultBlockState());
        }
        for (int x = -radius; x <= 0; x++) for (int z = -radius + 1; z <= -radius + 2; z++)
            blocks.put(new BlockPos(spike.getCenterX() + x, top, spike.getCenterZ() + z), Blocks.END_STONE_BRICKS.defaultBlockState());
        for (int z = -radius + 1; z <= 0; z++)
            blocks.put(new BlockPos(spike.getCenterX(), top, spike.getCenterZ() + z), Blocks.END_STONE_BRICKS.defaultBlockState());
        return blocks;
    }

    public Tower tower(EndSpike spike) {
        for (var tower : towers) if (tower.spike().getCenterX() == spike.getCenterX()
                && tower.spike().getCenterZ() == spike.getCenterZ() && tower.spike().getHeight() == spike.getHeight()) return tower;
        return null;
    }

    private static AABB bounds(EndSpike spike, int base, double ring, boolean continuousFloor) {
        var shape = IslandTowers.shape(spike, base, ring >= 89, continuousFloor);
        var cap = new BlockPos(spike.getCenterX(), spike.getHeight() + 1, spike.getCenterZ());
        AABB bounds = new AABB(cap).inflate(3, spike.isGuarded() ? 4 : 2, 3);
        for (BlockPos pos : shape.keySet()) bounds = bounds.minmax(new AABB(pos));
        if (continuousFloor) for (BlockPos pos : approach(spike, base).keySet()) bounds = bounds.minmax(new AABB(pos));
        return bounds;
    }

    CompoundTag save() {
        var tag = new CompoundTag();
        tag.putUUID("Encounter", encounter);
        tag.putUUID("Dragon", dragon);
        tag.putLong("Podium", podium.asLong());
        tag.putInt("Radius", radius);
        tag.putDouble("TowerRadius", towerRadius);
        var list = new ListTag();
        for (Tower t : towers) {
            var spike = t.spike();
            var row = new CompoundTag();
            row.putIntArray("Position", new int[]{spike.getCenterX(), spike.getCenterZ(), spike.getHeight(), spike.getRadius(), t.footing()});
            row.putBoolean("Guarded", spike.isGuarded());
            list.add(row);
        }
        tag.putBoolean("ContinuousFloor", continuousFloor);
        tag.put("Towers", list);
        return tag;
    }

    static EternityArenaLayout load(CompoundTag tag) {
        double ring = tag.getDouble("TowerRadius");
        boolean continuousFloor = tag.getBoolean("ContinuousFloor");
        var towers = new ArrayList<Tower>();
        for (Tag value : tag.getList("Towers", Tag.TAG_COMPOUND)) {
            var row = (CompoundTag)value;
            int[] p = row.getIntArray("Position");
            if (p.length != 5 || p[3] < 1 || p[3] > 8 || p[2] - p[4] < 10 || p[2] - p[4] > 80)
                throw new IllegalArgumentException("Invalid saved Eternity tower");
            var spike = new EndSpike(p[0], p[1], p[3], p[2], row.getBoolean("Guarded"));
            towers.add(new Tower(towers.size(), spike, p[4], bounds(spike, p[4], ring, continuousFloor)));
        }
        return new EternityArenaLayout(tag.getUUID("Encounter"), tag.getUUID("Dragon"),
                BlockPos.of(tag.getLong("Podium")), tag.getInt("Radius"), ring, towers, continuousFloor);
    }
}
