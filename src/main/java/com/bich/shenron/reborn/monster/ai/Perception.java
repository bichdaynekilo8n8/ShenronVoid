package com.bich.shenron.reborn.monster.ai;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.boss.enderdragon.EndCrystal;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.BowItem;
import net.minecraft.world.item.CrossbowItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.entity.EntityTypeTest;
import net.minecraft.world.phys.Vec3;

final class Perception {
    static final class Contact {
        final UUID id;
        CombatMemory.Profile memory;
        Vec3 pos;
        boolean flanked, visible, sky, grounded, wings, blocking, bow, tower, portal, edge;
        double distance, angle, chance, pressure, threat;
        int cluster;
        long terrainAt, sightTick;
        Vec3 eye, subject;
        Contact(UUID id) { this.id = id; }
    }

    final LinkedHashMap<UUID, Contact> contacts = new LinkedHashMap<>();
    private final ArrayList<Projectile> projectiles = new ArrayList<>(24);
    private final ArrayList<EndCrystal> crystals = new ArrayList<>(16);
    Vec3 dodge, defend, blast;
    long defendUntil, blastUntil;
    private long scanAt, terrainAt;
    private int cursor;

    static Vec3 front(EnderDragon d) {
        double a = Math.toRadians(d.getYRot());
        return new Vec3(Math.sin(a), 0, -Math.cos(a));
    }

    private static boolean bow(ItemStack item) {
        return item.getItem() instanceof BowItem || item.getItem() instanceof CrossbowItem;
    }

    static boolean sees(EnderDragon d, ServerPlayer p) {
        return !p.isInvisible() && DomainAwareness.visible(d, d.head.position().add(0, 1, 0), p.getEyePosition());
    }

    boolean clear(EnderDragon d, ServerPlayer p) {
        Contact c = contacts.get(p.getUUID());
        long now = d.level().getGameTime();
        if (c != null && c.visible && c.sightTick == now && c.eye.equals(d.head.position())
                && c.subject.equals(p.getEyePosition()) && !p.isInvisible()) return true;
        return sees(d,p);
    }

    void update(EnderDragon d, ServerLevel level, long now, DomainAwareness arena,
                ThreatTracker tracker, Vec3 orb, int phase) {
        if (now < scanAt) return;
        scanAt = now + State.interval(phase);
        tracker.memory.prune(now);
        contacts.values().removeIf(c -> now-c.memory.seen > 60 || level.getEntity(c.id) == null);
        for (Contact c : contacts.values()) c.visible = false;
        if (now>=terrainAt) {
            terrainAt=now+16;
            crystals.clear();
            crystals.addAll(com.bich.shenron.reborn.world.EternityArena.get(level).loadedCrystals(level));
        }
        var players = level.players();
        int size = players.size();
        Vec3 front = front(d);
        double observation=DomainAwareness.OBSERVATION;
        for (int i = 0; i < Math.min(64, size); i++) {
            ServerPlayer p = players.get((cursor+i) % size);
            if (!DomainAwareness.valid(p, level) || !arena.inside(p.position())
                    || d.distanceToSqr(p) > observation * observation || !sees(d, p)) continue;
            UUID id = p.getUUID();
            if (!contacts.containsKey(id) && contacts.size() >= CombatMemory.CAP) contacts.pollFirstEntry();
            Contact c = contacts.computeIfAbsent(id, Contact::new);
            if (c.sightTick > 0 && now-c.sightTick > 6 && now-c.sightTick <= 60 && c.memory != null)
                c.memory.cover = Math.min(1,c.memory.cover+.25);
            c.visible = true;
            c.sightTick = now;
            c.eye = d.head.position();
            c.subject = p.getEyePosition();
            c.memory = tracker.memory.get(id, now);
            c.pos = p.position();
            c.wings = p.isFallFlying();
            c.grounded = p.onGround();
            c.blocking = p.isBlocking();
            c.bow = bow(p.getMainHandItem()) || bow(p.getOffhandItem());
            c.edge = arena.edge(c.pos);
            Vec3 delta = c.pos.subtract(d.position());
            Vec3 flat = new Vec3(delta.x, 0, delta.z).normalize();
            c.angle = flat.dot(front);
            c.distance = delta.length();
            boolean melee = p.swinging && !c.bow && c.distance < 15;
            boolean blind = c.distance < 13 && (c.angle < -.35 || delta.y < -2 || Math.abs(c.angle) < .32);
            c.memory.observe(now, c.pos.x, c.pos.y, c.pos.z, p.getHealth(), flat.x, flat.z,
                    c.wings, c.bow, melee, c.blocking, blind);
            if (now >= c.terrainAt) {
                c.terrainAt = now + 10 + Math.floorMod(p.getId(), 7);
                BlockPos at = p.blockPosition();
                var ground = level.getBlockState(at.below());
                c.tower = ground.is(Blocks.OBSIDIAN) || ground.is(Blocks.CRYING_OBSIDIAN)
                        || ground.is(Blocks.PURPUR_BLOCK) || ground.is(Blocks.PURPUR_PILLAR);
                c.portal = c.pos.subtract(arena.podium).horizontalDistanceSqr() < 11*11;
                c.sky=DomainAwareness.exposed(level,at);
                if (ground.is(net.minecraft.tags.BlockTags.BEDS)
                        || level.getBlockState(at.offset((int)Math.signum(flat.x),0,(int)Math.signum(flat.z))).is(net.minecraft.tags.BlockTags.BEDS))
                    c.memory.blast=Math.max(c.memory.blast,.64);

            }
            c.pressure = AntiCheese.pressure(c.memory, c.tower, c.portal, !c.sky);
            double speed = Math.sqrt(c.memory.vx*c.memory.vx + c.memory.vy*c.memory.vy + c.memory.vz*c.memory.vz);
            c.chance = Math.clamp(.9 + .11*c.angle - .24*speed - c.distance*.003, .12, .98);
            c.cluster = 0;
            c.flanked = false;
            if (now + 8 >= defendUntil) {
                if (orb != null && orb.distanceToSqr(c.pos) < 81) defend(orb, now);
                else for (var crystal : crystals) {
                    if (!crystal.isRemoved() && crystal.distanceToSqr(p) < 81
                            && DomainAwareness.visible(d, d.head.position(), crystal.position())) {
                        defend(crystal.position(), now);
                        break;
                    }
                }
            }
        }
        if (size > 64) cursor = (cursor + 12) % size;
        for (Contact c : contacts.values()) {
            if (!c.visible) continue;
            int checked=0;
            for (Contact other : contacts.values()) {
                if (c==other || !other.visible) continue;
                if (++checked>14) break;
                if (c.pos.distanceToSqr(other.pos) < 81) c.cluster++;
                else if (other.distance < 42 && c.pos.subtract(d.position()).dot(other.pos.subtract(d.position())) < 0)
                    c.flanked = true;
            }
        }
        dodge = null;
        if (phase < 2 || now % 2 != 0) return;
        projectiles.clear();
        level.getEntities(EntityTypeTest.forClass(Projectile.class), d.getBoundingBox().inflate(19),
                e -> e.getOwner() != d && e.getDeltaMovement().lengthSqr() > .12, projectiles, 24);
        Vec3 eye = d.head.position().add(0, 1, 0);
        for (var shot : projectiles) {
            Vec3 v = shot.getDeltaMovement(), from = shot.position();
            if (from.subtract(eye).normalize().dot(front) < -.3 || !DomainAwareness.visible(d, eye, from)) continue;
            if (orb != null && passing(from, v, orb, 3) && DomainAwareness.visible(d,eye,orb)) {
                defend(orb, now);
                warn(tracker,shot,now,ThreatTracker.Event.ORB);
            }
            for (var crystal : crystals) {
                if (!crystal.isRemoved() && passing(from, v, crystal.position(), 3)
                        && DomainAwareness.visible(d, eye, crystal.position())) {
                    defend(crystal.position(), now);
                    warn(tracker,shot,now,ThreatTracker.Event.CRYSTAL);
                    break;
                }
            }
            if (passing(from, v, eye, 4) || passing(from, v, d.position().add(0,2,0), 6)) {
                Vec3 side = new Vec3(-v.z, 0, v.x).normalize();
                dodge = side.scale(eye.subtract(from).dot(side) < 0 ? -1 : 1).add(0, .48, 0);
                break;
            }
        }
        projectiles.clear();
    }

    private void warn(ThreatTracker tracker, Projectile shot, long now, ThreatTracker.Event event) {
        if (!(shot.getOwner() instanceof ServerPlayer p)) return;
        Contact c = contacts.get(p.getUUID());
        if (c != null && c.visible) tracker.record(c.id,now,event,.18);
    }

    private static boolean passing(Vec3 from, Vec3 v, Vec3 center, double radius) {
        Vec3 offset = center.subtract(from);
        double t = offset.dot(v) / v.lengthSqr();
        return t > 0 && t < 12 && offset.subtract(v.scale(t)).lengthSqr() < radius*radius;
    }

    boolean nearBlast(EnderDragon d, long now) {
        return now < blastUntil && blast != null && d.position().distanceToSqr(blast) < 24*24;
    }

    void defend(Vec3 point, long now) {
        defend = point;
        defendUntil = now + 58;
    }

    Vec3 clusterCenter(Contact c) {
        Vec3 total = c.pos;
        int n = 1;
        for (var other : contacts.values()) {
            if (other != c && other.visible && other.grounded && other.pos.distanceToSqr(c.pos) < 64) {
                total = total.add(other.pos);
                n++;
            }
        }
        return c.pos.add(MovementPredictor.limit(total.scale(1.0/n).subtract(c.pos), 3));
    }
}
