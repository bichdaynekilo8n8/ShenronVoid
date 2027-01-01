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
import java.util.UUID;

/** The committed coordinates are independent of subsequent config edits and chunk loads. */
public record EternityArenaLayout(UUID encounter, UUID dragon, BlockPos podium, int radius, double towerRadius,
                                  List<Tower> towers) {
    public static final int COUNT = 10;
    public static final double DEFAULT_TOWER_RADIUS = 112;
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
        int radius = Math.min(arenaRadius, (int)Math.floor(borderClearance) - 3);
        if (radius < 60 || ceiling <= podium.getY() + 74) throw new IllegalArgumentException("Insufficient space for Eternity");
        double ring = Math.clamp(preferred, Math.min(60, radius - 24), radius - 24);
        var sorted = order(vanilla);
        int min = sorted.stream().mapToInt(EndSpike::getHeight).min().orElseThrow();
        var result = new ArrayList<Tower>(COUNT);
        for (int i = 0; i < COUNT; i++) {
            double a = angle(i);
            EndSpike old = sorted.get(i);
            int x = podium.getX() + (int)Math.round(ring * Math.cos(a));
            int z = podium.getZ() + (int)Math.round(ring * Math.sin(a));
            int base = podium.getY() - 1;
            double headroom = Math.min(1, (ceiling - 45.0 - base) / 56);
            int top = base + (int)Math.round((28 + old.getHeight() - min) * headroom);
            var spike = new EndSpike(x, z, old.getRadius(), top, old.isGuarded());
            result.add(new Tower(i, spike, base, bounds(spike, base, ring)));
        }
        return new EternityArenaLayout(encounter, dragon, podium, radius, ring, result);
    }

    public static double angle(double i) { return Math.PI * 2 * i / COUNT; }
    static List<EndSpike> order(List<EndSpike> spikes) {
        return spikes.stream().sorted(Comparator.comparingDouble(s ->
                Math.floorMod(Math.round(Math.toDegrees(Math.atan2(s.getCenterZ(), s.getCenterX()))), 360))).toList();
    }
    public Vec3 center() { return Vec3.atBottomCenterOf(podium); }
    public List<EndSpike> spikes() { return towers.stream().map(Tower::spike).toList(); }
    public double highest() { return towers.stream().mapToDouble(t -> t.envelope().maxY).max().orElse(podium.getY()); }
    public double scale() { return radius / 256.0; }
    public boolean compact() { return towerRadius * 2 * Math.sin(Math.PI / COUNT) < 2 * (HALF_SPAN + 15); }

    public Tower tower(EndSpike spike) {
        for (var tower : towers) if (tower.spike().getCenterX() == spike.getCenterX()
                && tower.spike().getCenterZ() == spike.getCenterZ() && tower.spike().getHeight() == spike.getHeight()) return tower;
        return null;
    }

    public static AABB bounds(EndSpike spike, int base, double ring) {
        var shape = IslandTowers.shape(spike, base, ring >= 89);
        var cap = new BlockPos(spike.getCenterX(), spike.getHeight() + 1, spike.getCenterZ());
        AABB bounds = new AABB(cap).inflate(3, spike.isGuarded() ? 4 : 2, 3);
        for (BlockPos pos : shape.keySet()) bounds = bounds.minmax(new AABB(pos));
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
        tag.put("Towers", list);
        return tag;
    }

    static EternityArenaLayout load(CompoundTag tag) {
        double ring = tag.getDouble("TowerRadius");
        var towers = new ArrayList<Tower>();
        for (Tag value : tag.getList("Towers", Tag.TAG_COMPOUND)) {
            var row = (CompoundTag)value;
            int[] p = row.getIntArray("Position");
            if (p.length != 5 || p[3] < 1 || p[3] > 8 || p[2] - p[4] < 10 || p[2] - p[4] > 80)
                throw new IllegalArgumentException("Invalid saved Eternity tower");
            var spike = new EndSpike(p[0], p[1], p[3], p[2], row.getBoolean("Guarded"));
            towers.add(new Tower(towers.size(), spike, p[4], bounds(spike, p[4], ring)));
        }
        return new EternityArenaLayout(tag.getUUID("Encounter"), tag.getUUID("Dragon"),
                BlockPos.of(tag.getLong("Podium")), tag.getInt("Radius"), ring, towers);
    }
}
