package com.bich.shenron.combat;

import com.bich.shenron.world.altar.ArenaResonance;
import com.bich.shenron.world.altar.ArenaResonanceProfile;

import com.bich.shenron.entity.ShenronBossEntity;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/** Server-owned Phase 2 Sky Lasers cast. All positions are committed at summon. */
public final class VoidCelestialJudgment {
    public static final int TELEGRAPH = 20, FIRE = 38, IMPACT = 56, END = 72;
    public static final int COLUMN_COUNT = 4;
    public static final double VIEW_RADIUS = 96;
    private static final int[] FIRE_AGES = {FIRE, 42, 47, 52};
    private static final double[] HEIGHTS = {32, 28, 36, 40};

    public record Column(Vec3 source, Vec3 end, float radius, int fireAge, boolean surface, long struckAt) {
        public boolean fired() { return struckAt >= 0; }
        public AABB bounds() { return boundsTo(end.y); }

        AABB boundsTo(double bottom) {
            return new AABB(source.x - radius, bottom, source.z - radius,
                    source.x + radius, source.y, source.z + radius);
        }

        boolean intersects(AABB box) {
            return box.maxY > end.y && box.minY < source.y
                    && overlapsCircle(source, radius, box);
        }
    }

    private final ShenronBossEntity boss;
    private final ServerLevel level;
    private final LivingEntity focus;
    private final Vec3 locked;
    private final long start;
    private final List<Column> columns = new ArrayList<>(COLUMN_COUNT);
    private final Set<UUID> hit = new HashSet<>();
    private final Set<ServerPlayer> observers = new HashSet<>();
    private final boolean[] threatened = new boolean[COLUMN_COUNT];
    private int fired;
    private int lastAge = -1;
    private boolean stopped;

    private VoidCelestialJudgment(ServerLevel level, ShenronBossEntity boss, LivingEntity focus) {
        this.level = level;
        this.boss = boss;
        this.focus = focus;
        locked = focus.position();
        start = level.getGameTime();
        double rotation = boss.getRandom().nextDouble() * Math.PI * 2;
        for (int i = 0; i < COLUMN_COUNT; i++) {
            double angle = rotation + i * Math.PI * 2 / 3;
            double spacing = i == 0 ? 0 : 3.9 + .55 * (i - 1);
            Vec3 source = locked.add(Math.cos(angle) * spacing, HEIGHTS[i], Math.sin(angle) * spacing);
            float radius = i == COLUMN_COUNT - 1 ? .9F * 1.3F : .9F;
            var column = clip(new Column(source, locked, radius, FIRE_AGES[i], false, -1), -1);
            columns.add(column);
            threatened[i] = column.intersects(focus.getBoundingBox());
        }
    }

    public static VoidCelestialJudgment begin(ServerLevel level, ShenronBossEntity boss, LivingEntity focus) {
        if (!boss.isValidCombatTarget(focus)) return null;
        var cast = new VoidCelestialJudgment(level, boss, focus);
        cast.sync(true);
        level.playSound(null, boss.getX(), boss.getY(), boss.getZ(), SoundEvents.BEACON_ACTIVATE,
                SoundSource.HOSTILE, 1.25F, .63F);
        return cast;
    }

    public int age() { return (int) (level.getGameTime() - start); }
    public int fired() { return fired; }
    List<Column> columns() { return List.copyOf(columns); }

    public void tick() {
        int age = age();
        if (stopped || age == lastAge || age >= END) return;
        boolean changed = false;
        if (lastAge < TELEGRAPH && age >= TELEGRAPH) {
            ArenaResonance.aim(boss, ArenaResonanceProfile.SKY_LASERS, locked);
            level.playSound(null, locked.x, locked.y, locked.z, SoundEvents.ILLUSIONER_PREPARE_BLINDNESS,
                    SoundSource.HOSTILE, 1.15F, .87F);
        }
        if (age >= TELEGRAPH && (lastAge < TELEGRAPH || (age - TELEGRAPH) % 6 == 0)) {
            for (int i = fired; i < columns.size(); i++) {
                Column current = columns.get(i);
                Column clipped = clip(current, -1);
                if (!clipped.equals(current)) {
                    columns.set(i, clipped);
                    changed = true;
                }
            }
        }
        boolean impact = lastAge < IMPACT && age >= IMPACT;
        lastAge = age;
        while (fired < columns.size() && age >= columns.get(fired).fireAge()) {
            int index = fired++;
            Column column = clip(columns.get(index), level.getGameTime());
            columns.set(index, column);
            ArenaResonance.impact(boss, ArenaResonanceProfile.SKY_LASERS, column.end());
            strike(column, threatened[index]);
            if (stopped) return;
            changed = true;
        }
        sync(changed);
    }

    public void stop() {
        if (stopped) return;
        stopped = true;
        var remove = snapshot(List.of());
        for (var player : level.players()) if (observers.contains(player)) PacketDistributor.sendToPlayer(player, remove);
        observers.clear();
    }

    private void sync(boolean changed) {
        observers.retainAll(level.players());
        VoidCelestialJudgmentPacket snapshot = null;
        for (var player : level.players()) {
            if (player.distanceToSqr(locked) > VIEW_RADIUS * VIEW_RADIUS) {
                if (observers.remove(player)) PacketDistributor.sendToPlayer(player, snapshot(List.of()));
                continue;
            }
            if (!observers.add(player) && !changed) continue;
            if (snapshot == null) snapshot = snapshot(columns());
            PacketDistributor.sendToPlayer(player, snapshot);
        }
    }

    private VoidCelestialJudgmentPacket snapshot(List<Column> plan) {
        return new VoidCelestialJudgmentPacket(level.dimension().location(), boss.getUUID(), start, plan);
    }

    private Column clip(Column column, long struckAt) {
        Vec3 source = column.source();
        double minimumY = Math.min(source.y, Math.max(level.getMinBuildHeight(), locked.y - 16));
        Vec3 floor = new Vec3(source.x, minimumY, source.z);
        var centerHit = level.clip(new ClipContext(source, floor, ClipContext.Block.COLLIDER,
                ClipContext.Fluid.NONE, boss));
        boolean surface = centerHit.getType() == HitResult.Type.BLOCK;
        Vec3 end = surface ? centerHit.getLocation() : floor;
        // The center ray gives a fast lower bound. Sweep the full circular
        // section above it so roofs, slabs and walls at the edge stop the beam too.
        for (var shape : level.getBlockCollisions(boss, column.boundsTo(end.y))) {
            for (AABB box : shape.toAabbs()) {
                if (box.maxY <= end.y || !overlapsCircle(source, column.radius(), box)) continue;
                end = new Vec3(Math.clamp(source.x, box.minX, box.maxX), Math.min(source.y, box.maxY),
                        Math.clamp(source.z, box.minZ, box.maxZ));
                surface = true;
            }
        }
        return new Column(source, end, column.radius(), column.fireAge(), surface, struckAt);
    }

    private static boolean overlapsCircle(Vec3 center, double radius, AABB box) {
        double dx = center.x - Math.clamp(center.x, box.minX, box.maxX);
        double dz = center.z - Math.clamp(center.z, box.minZ, box.maxZ);
        return dx * dx + dz * dz <= radius * radius;
    }

    private void strike(Column column, boolean threatenedTarget) {
        if (threatenedTarget && boss.isValidCombatTarget(focus)) {
            boss.getCombatMemory().resolveTelegraph(focus.getUUID(), boss.tickCount,
                    !column.intersects(focus.getBoundingBox()));
        }
        Vec3 end = column.end();
        level.playSound(null, end.x, end.y, end.z, SoundEvents.LIGHTNING_BOLT_IMPACT,
                SoundSource.HOSTILE, .9F, column.radius() > 1 ? .67F : .93F);
        if (column.source().y <= end.y) return;
        boolean landed = false;
        for (LivingEntity victim : level.getEntitiesOfClass(LivingEntity.class, column.bounds(), boss::isValidCombatTarget)) {
            if (!column.intersects(victim.getBoundingBox()) || !hit.add(victim.getUUID())) continue;
            if (ShenronCombatDamage.hitLaser(boss, victim)) {
                boss.markSilverAfterglow(victim, 48, .85F);
                landed = true;
            }
            if (stopped || !boss.isAlive()) return;
        }
        if (landed && (!boss.isShadowClone() || boss.isPhase5Mirror())) {
            boss.healShield(10F + boss.getMaxShield() * .02F);
        }
    }
}
