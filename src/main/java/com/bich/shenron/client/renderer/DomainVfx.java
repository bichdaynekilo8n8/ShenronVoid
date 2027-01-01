package com.bich.shenron.client.renderer;

import com.bich.shenron.world.ChunkAvailability;
import com.bich.shenron.world.altar.CovenantClientConfig;
import com.bich.shenron.reborn.client.render.DragonRenderer;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.entity.monster.warden.Warden;
import com.bich.shenron.world.fracture.DomainSignal;
import com.bich.shenron.world.fracture.DomainTimeline.State;
import com.bich.shenron.world.fracture.FractureField;
import com.bich.shenron.world.fracture.DomainBlocks;
import com.bich.shenron.world.fracture.RelicEnergy;
import com.bich.shenron.world.fracture.SovereignDomain;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

import static com.bich.shenron.world.fracture.FractureTimeline.smooth;

final class DomainVfx {
    private static final double RING_UV_RADIUS = .88;
    private static final List<Site> sites = new ArrayList<>(6);
    private static BlockPos siteAnchor;
    private static LivingEntity owner;
    private static long scan, nextSites;
    private static int siteQuality;

    private record Site(int lane, Vec3 surface, double offset) {}

    private DomainVfx() {}

    static void tick(ClientLevel level, DomainClient.View view, Player player, long now) {
        var field = view.field();
        var signal = field.signal(player);
        if (signal != null && field.state() == State.ACTIVE) signal(level, field, signal, player, now);
        if (view.intensity() < .01) return;
        if (owner == null || owner.isRemoved() || owner.level() != level || !owner.isAlive()) {
            owner = null;
            if (now >= scan) {
                scan = now + 12;
                for (var entity : level.entitiesForRendering())
                    if (entity instanceof LivingEntity boss && boss.isAlive() && field.owner().equals(boss.getUUID())) {
                        owner = boss;
                        break;
                    }
            }
        }
        var kind = field.energy();
        var at = field.center();
        String theme = field.key();
        double alpha = view.intensity() * view.power() * view.fade();
        long cast = field.opened();
        double age = view.age();
        double release = field.releaseTick();
        double opened = smooth(age, release, Math.max(release + 1, field.at(field.canonicalTicks() - 22)));
        if (field.state() == State.FORMING) {
            double charge = smooth(age, 0, release) * (1 - smooth(age, release, field.at(kind == RelicEnergy.ETERNITY ? 120 : 145)));
            if (owner != null && kind != RelicEnergy.DESTRUCTION)
                lease(level, field.owner(), cast, theme + "_aura", 3, bossFocus(owner, kind), null,
                        .8 + 2.9 * charge, .88 * charge * alpha, false);
            if (age >= release) {
                double radius = (.03 + .97 * Math.sqrt(opened)) * Math.min(field.radius(), 138);
                lease(level, field.owner(), cast, theme + "_expansion", 0, at.add(0, .10, 0), null,
                        radius / RING_UV_RADIUS, .68 * (1 - smooth(opened, .58, 1)) * alpha, false);
            }
            if (kind == RelicEnergy.ETERNITY) {
                int progress = field.construction(player);
                var towers = field.towers(player);
                double old = smooth(age, field.at(60), field.at(110))
                        * (1 - Math.max(smooth(age, field.at(120), field.at(180)), Math.min(1, progress / 20.0)));
                double forming = smooth(progress, 30, 63) * (1 - smooth(progress, 83, 100));
                double linked = smooth(progress, 64, 97) * (1 - smooth(age, field.at(315), field.at(360)));
                for (int i = 0; i < towers.size(); i++) {
                    Vec3 top = towers.get(i);
                    if (top.distanceToSqr(player.position()) > 210 * 210) continue;
                    if (i < 10) {
                        lease(level, field.owner(), cast, "plasma_crystal", 60 + i, top, null, 2.3, .73 * old * alpha, false);
                    } else {
                        Vec3 floor = new Vec3(top.x, at.y + .3, top.z);
                        lease(level, field.owner(), cast, "rift", 70 + i, floor.lerp(top, .22), null,
                                2.1 + forming * 2, .58 * forming * alpha, false);
                        lease(level, field.owner(), cast, "plasma_crystal", 90 + i, top, null,
                                2.2, .72 * linked * alpha, false);
                    }
                }
                double split = smooth(age, release, field.at(155)) * (1 - smooth(age, field.at(172), field.at(238)));
                lease(level, field.owner(), cast, "rift", 4, at.add(0, 10, 0), null, 7 + split * 12, .76 * split * alpha, true);
                if (owner instanceof EnderDragon dragon && age >= field.at(260) && age < field.at(360)) {
                    var left = DragonRenderer.visualSocket(dragon, DragonRenderer.Socket.LEFT_WING);
                    var right = DragonRenderer.visualSocket(dragon, DragonRenderer.Socket.RIGHT_WING);
                    if (left != null) lease(level, field.owner(), cast, "flight", 7, left, null, 1.35, .79 * alpha, false);
                    if (right != null) lease(level, field.owner(), cast, "flight", 8, right, null, 1.35, .79 * alpha, false);
                }
            }
        }
        if (field.live() && owner != null) {
            double heartbeat = .70 + .30 * Math.pow(.5 + .5 * Math.cos(age * (.12 + .023 * field.phase())), 3);
            if (kind == RelicEnergy.DESTRUCTION) {
                for (int head = 0; head < 3; head++) {
                    Vec3 socket = DomainClient.muzzle(head);
                    if (socket == null) continue;
                    double charge = field.state() == State.FORMING
                            ? smooth(age, field.at(8 + 14 * head), release) : 1;
                    lease(level, field.owner(), cast, theme + "_aura", 12 + head, socket, null,
                            .48 + charge * .84, .78 * charge * heartbeat * alpha, false);
                }
            } else if (opened > .02) {
                lease(level, field.owner(), cast, theme + "_aura", 9, bossFocus(owner, kind), null,
                        kind == RelicEnergy.ETERNITY ? 4.9 : 1.65, .55 * heartbeat * opened * alpha, false);
            }
        }
        if (view.ending()) {
            double closing = smooth(view.collapse(), 0, .20) * (1 - smooth(view.collapse(), .22, .78));
            Vec3 core = DomainClient.absorption();
            if (core == null) core = at.add(0, kind == RelicEnergy.ETERNITY ? 9 : 3, 0);
            lease(level, field.owner(), cast, kind == RelicEnergy.ETERNITY ? "collapse" : theme + "_aura", 45,
                    core, null, 2 + 5 * closing, .66 * closing * alpha, false);
        }
        scenery(level, view, player.position(), now, opened * alpha);
    }

    private static Vec3 bossFocus(LivingEntity boss, RelicEnergy energy) {
        if (boss instanceof Warden warden && energy == RelicEnergy.ABYSSAL)
            return GuardianAwakeningVfx.abyssalPoint(warden, 0, 1);
        return boss.position().add(0, boss.getBbHeight() * .60, 0);
    }

    private static void scenery(ClientLevel level, DomainClient.View view, Vec3 viewer, long now, double alpha) {
        int quality = DomainClient.quality();
        if (quality == 0 || alpha < .045) return;
        var field = view.field();
        int cellX = Math.floorDiv((int)Math.floor(viewer.x), 8), cellZ = Math.floorDiv((int)Math.floor(viewer.z), 8);
        var anchor = new BlockPos(8 * cellX + 4, (int)Math.floor(viewer.y), 8 * cellZ + 4);
        if (now >= nextSites || !anchor.equals(siteAnchor) || siteQuality != quality) {
            nextSites = now + 12;
            siteAnchor = anchor;
            siteQuality = quality;
            sites.clear();
            int count = 2 + quality;
            long seed = field.id().getLeastSignificantBits() ^ anchor.asLong();
            for (int i = 0; i < count + 3 && sites.size() < count; i++) {
                double angle = i * FractureField.GOLDEN + FractureField.noise(seed, 0);
                double distance = 7.5 + 3.4 * i;
                Vec3 probe = Vec3.atBottomCenterOf(anchor).add(distance * Math.cos(angle), 5, distance * Math.sin(angle));
                if (!field.contains(probe.x, probe.z)) continue;
                double floor = FractureField.floor(level, probe, 13);
                if (!Double.isFinite(floor)) continue;
                sites.add(new Site(i, new Vec3(probe.x, floor + .08, probe.z), FractureField.noise(seed, i + 1)));
            }
        }
        for (var site : sites) {
            if (!VfxDirector.decorationRoom()) break;
            var point = site.surface;
            double distance = point.distanceTo(viewer);
            double fade = alpha * (1 - smooth(distance, 15, 32));
            if (fade < .055) continue;
            double cycle = (.006 * view.age() + site.offset) % 1;
            var air = point.add(0, (view.kind() == RelicEnergy.DESTRUCTION ? 4 : 1) + 3 * cycle, 0);
            String theme = field.key();
            lease(level, field.owner(), field.opened(), theme + "_air", site.lane + 30, air, null, 2.2 + cycle,
                    fade * .68 * Math.sin(cycle * Math.PI), false);
            if (quality < 2) continue;
            String structure = switch (view.kind()) {
                case ABYSSAL -> "roots";
                case DESTRUCTION -> "corruption";
                case ETERNITY -> "plasma_crystal";
            };
            Vec3 top = view.kind() == RelicEnergy.DESTRUCTION ? null : point.add(0, 1.5 + 2 * site.offset, 0);
            lease(level, field.owner(), field.opened(), structure, site.lane + 23, point, top, 1 + site.offset,
                    fade * .38, false);
        }
    }

    private static void signal(ClientLevel level, SovereignDomain field, DomainSignal signal, Player player, long now) {
        double elapsed = now - signal.start() - signal.delay();
        if (elapsed < -signal.delay() || elapsed >= signal.lifetime()) return;
        var name = signal.kind().name().toLowerCase(Locale.ROOT);
        boolean growth = signal.kind() == DomainSignal.Kind.ROOTS || signal.kind() == DomainSignal.Kind.PILLARS;
        boolean roots = signal.kind() == DomainSignal.Kind.ROOTS;
        double radius = roots ? .72 : signal.radius(elapsed);
        double opacity = elapsed < 0 ? .66 + .30 * (1 + elapsed / signal.delay())
                : 1 - .70 * smooth(elapsed, signal.lifetime() - 5, signal.lifetime());
        long cast = signal.start();
        for (int lane = 0; lane < signal.count(); lane++) {
            Vec3 at = signal.point(lane);
            if (growth) {
                var block = BlockPos.containing(at.x, field.center().y, at.z);
                if (!field.contains(block.getX() + .5, block.getZ() + .5)) continue;
                at = Vec3.atBottomCenterOf(block);
            }
            if (at.distanceToSqr(player.position()) > (radius + 72) * (radius + 72)) continue;
            if (elapsed < 0) {
                switch (signal.kind()) {
                    case HUNT -> lease(level, field.owner(), cast, "hunt", lane, at.add(0, .09, 0), null,
                            1.6, opacity, false);
                    case RESURRECTION -> lease(level, field.owner(), cast, "resurrection", lane, at, null,
                            .65 + .28 * opacity, .56 * opacity, false);
                    default -> lease(level, field.owner(), cast, field.key() + "_warning", lane, at.add(0, .09, 0), null,
                            radius / RING_UV_RADIUS, opacity, false);
                }
                continue;
            }
            if (growth) {
                var block = BlockPos.containing(at);
                int height = 0, limit = roots ? 2 + lane % 3 : 7 + lane;
                if (!ChunkAvailability.hasChunk(level, block)) continue;
                while (height < limit) {
                    var actual = level.getBlockState(block.above(height));
                    if (!(roots ? DomainBlocks.isRoot(actual) : actual.is(net.minecraft.world.level.block.Blocks.POLISHED_BLACKSTONE_BRICKS))) break;
                    height++;
                }
                if (height > 0) lease(level, field.owner(), cast, name, lane, at, at.add(0, height, 0),
                        roots ? .65 : 1.52, opacity, false);
                continue;
            }
            if (signal.wave()) {
                lease(level, field.owner(), cast, name, lane, at.add(0, .13, 0), null,
                        radius / RING_UV_RADIUS, opacity, false);
                continue;
            }

            double pulse = signal.kind() == DomainSignal.Kind.DESTRUCTION || signal.kind() == DomainSignal.Kind.RIFT
                    ? 1 - smooth(elapsed % 16, 0, 12) : 1 - smooth(elapsed, 2, signal.lifetime());
            if (signal.kind() != DomainSignal.Kind.HUNT && signal.kind() != DomainSignal.Kind.RESURRECTION)
                lease(level, field.owner(), cast, field.key() + "_warning", lane,
                        at.add(0, .09, 0), null, radius / RING_UV_RADIUS, .55 * opacity, false);
            switch (signal.kind()) {
                case HUNT -> {
                    lease(level, field.owner(), cast, name, lane, at.add(0, .12, 0), null, 2.4, opacity, false);
                    for (var target : level.players()) {
                        var effect = target.getEffect(net.minecraft.world.effect.MobEffects.DARKNESS);
                        if (effect != null && effect.isAmbient() && !effect.isVisible()
                                && field.contains(target.getX(), target.getZ()) && target.distanceToSqr(player) < 32 * 32)
                            lease(level, field.owner(), cast, "abyssal_aura", target.getId(), target.position().add(0, .35, 0),
                                    null, .83, .68 * opacity, false);
                    }
                }
                case RESURRECTION -> {
                    if (signal.resolved()) {
                        Vec3 soul = owner == null ? at.add(0, 1.6, 0)
                                : at.lerp(bossFocus(owner, RelicEnergy.ABYSSAL), smooth(elapsed, 0, 8));
                        lease(level, field.owner(), cast, name, lane, soul, null, .64 + .46 * pulse, opacity, false);
                    }
                }
                case CORRUPTION -> lease(level, field.owner(), cast, name, lane, at.add(0, .10, 0), null,
                        radius, opacity, false);
                case DESTRUCTION -> lease(level, field.owner(), cast, name, lane, at, at.add(0, 2 + 3.4 * pulse, 0),
                        radius * (.20 + .34 * pulse), .83 * opacity * pulse, false);
                case STORM -> {
                    Vec3 above = at.add(0, 13, 0);
                    if (FractureField.loaded(level, at, above))
                        lease(level, field.owner(), cast, name, lane, FractureField.clip(level, at.add(0, .10, 0), above),
                                at, .61, opacity * pulse, false);
                }
                case GRAVITY, PULL, COLLAPSE -> {
                    Vec3 sink = at.add(0, 1.3, 0);
                    if (signal.kind() != DomainSignal.Kind.PULL)
                        lease(level, field.owner(), cast, name, lane, sink, null,
                                (1.2 + .18 * radius) * (signal.crystal() ? 1.22 : 1), .74 * opacity, DomainClient.quality() > 1);
                    int count = 2 + Math.min(DomainClient.quality(), signal.phase());
                    for (int i = 0; i < count && VfxDirector.decorationRoom(); i++) {
                        double turn = i * Math.TAU / count + elapsed * .06;
                        double t = (.052 * elapsed + .69 * i) % 1;
                        double reach = radius * (1 - t);
                        Vec3 mote = sink.add(Math.cos(turn) * reach, (1 - t) * 2, Math.sin(turn) * reach);
                        if (signal.kind() == DomainSignal.Kind.PULL)
                            lease(level, field.owner(), cast, name, 30 + i, mote, sink, .21, .54 * opacity, false);
                        else lease(level, field.owner(), cast, "plasma_crystal", 30 + i, mote,
                                mote.add(0, .66, 0), .44, .63 * opacity, false);
                    }
                }
                case RIFT -> lease(level, field.owner(), cast, name, lane, at.add(0, 1.8, 0), null,
                        2.7 + 1.3 * pulse, .75 * opacity, DomainClient.quality() > 1);
                default -> {}
            }
        }
    }

    private static void lease(ClientLevel level, UUID owner, long cast, String effect, int lane, Vec3 from, Vec3 to,
                              double size, double opacity, boolean distortion) {
        if (opacity <= .018 || !ChunkAvailability.hasChunk(level, BlockPos.containing(from))) return;
        FracturePresentationVfx.lease(level, "domain/" + effect, owner, cast, lane, new VfxAttachment.World(from),
                to == null ? null : new VfxAttachment.World(to), size, opacity,
                distortion && CovenantClientConfig.REALITY_DISTORTION.get(), null, cast);
    }

    static void clear() {
        owner = null;
        scan = nextSites = Long.MIN_VALUE;
        sites.clear();
        siteAnchor = null;
    }
}
