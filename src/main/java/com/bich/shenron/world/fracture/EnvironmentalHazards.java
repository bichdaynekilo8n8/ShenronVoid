package com.bich.shenron.world.fracture;

import com.bich.shenron.world.ChunkAvailability;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.FakePlayer;

import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.UUID;

import static com.bich.shenron.world.fracture.FractureField.*;
import static com.bich.shenron.world.fracture.FracturePacket.Kind;
import static com.bich.shenron.world.fracture.RealityPhenomena.Event;

/** Transient state owned by a dimension's existing scheduler. Never holds levels or entities. */
final class EnvironmentalHazards {
    private final Map<Event, java.util.List<FracturePacket.DebrisContact>> contacts = new IdentityHashMap<>();

    java.util.List<FracturePacket.DebrisContact> contacts(Event event) {
        return contacts.getOrDefault(event, java.util.List.of());
    }

    void restoreContacts(Event event, java.util.List<FracturePacket.DebrisContact> values) {
        if (lightDebris(event.kind()) && !values.isEmpty()) contacts.put(event, java.util.List.copyOf(values));
    }

    private Flight[] resumePaths(Event event, int age) {
        var paths = flights(event.kind(), event.seed(), event.tracks());
        for (var hit : contacts(event)) {
            if (hit.lane() >= paths.length || hit.age() >= age) continue;
            var body = paths[hit.lane()];
            body.point = body.previous = hit.position();
            body.stopped = hit.age();
            body.contactFace = hit.face();
        }
        return paths;
    }

    private boolean saveContact(Event event, int lane, Flight path, int age) {
        if (!lightDebris(event.kind()) || path.cancelled || path.contactFace == null || path.stopped != age) return false;
        var values = contacts(event);
        for (var contact : values) if (contact.lane() == lane) return false;
        var updated = new java.util.ArrayList<>(values);
        updated.add(new FracturePacket.DebrisContact(lane, age, path.point, path.contactFace));
        contacts.put(event, java.util.List.copyOf(updated));
        return true;
    }

    private final Map<Event, Flight[]> projectiles = new IdentityHashMap<>();
    private final Map<Event, Integer> confirmed = new IdentityHashMap<>();
    private final Map<UUID, Observer> observers = new HashMap<>();

    static final class Dose {
        final long entered;
        long ready;
        int exposure;
        Dose(long now) { entered = now; }
        boolean exposed(boolean inside, int required) {
            exposure = inside ? Math.min(exposure + 1, required) : 0;
            return inside && exposure >= required;
        }
    }

    static final class Observer {
        final Map<Event, Dose> doses = new IdentityHashMap<>();
        final long[] times = {-100, -100};
        final float[] amounts = new float[2];
        long lastSeen;
        float remaining(long now, double cap) {
            if (now - times[0] < 10) return 0;
            for (int i=0; i<2; i++) if (now - times[i] < 20) cap -= amounts[i];
            return Math.max(0, (float)cap);
        }
        void record(long now, float amount) {
            times[1] = times[0]; amounts[1] = amounts[0];
            times[0] = now; amounts[0] = amount;
        }
    }

    void clearRuntime() {
        unload();
        confirmed.clear();
        contacts.clear();
    }

    void unload() {
        observers.clear();
        projectiles.clear();
    }

    void restore(Event event, int flags) {
        int valid = flags & ((1 << event.tracks().size()) - 1);
        if (valid != 0 && strikeEvent(event.kind())) confirmed.put(event, valid);
    }

    int confirmed(Event event) { return confirmed.getOrDefault(event, 0); }

    private void confirm(ServerLevel level, FractureData data, RealityPhenomena.State state, Event event, int age) {
        if (!strikeEvent(event.kind())) return;
        int flags = confirmed(event);
        for (int i = 0; i < event.tracks().size(); i++) {
            var track = event.tracks().get(i);
            if (age != impact(track) || UnknownGateway.suppresses(level, track.to())) continue;
            if (strikeClear(level, event.kind(), track, event.seed(), i, PhenomenonRules.stage(event.mask()))) flags |= 1 << i;
        }
        if (flags == confirmed(event)) return;
        confirmed.put(event, flags);
        data.setDirty();
        RealityPhenomena.impact(level, data, state, event, flags, age);
    }

    static void tick(ServerLevel level, FractureData data, PhenomenonRules.Realm realm, long now) {
        var schedule = data.phenomena.get(realm);
        if (schedule == null) return;
        var runtime = schedule.hazards;
        float stability = PhenomenonRules.stabilityFactor(RealityPhenomena.stabilizationAge(data, now));
        runtime.confirmed.keySet().removeIf(e -> !e.active(now) || !schedule.active.contains(e));
        runtime.contacts.keySet().removeIf(e -> !e.active(now) || !schedule.active.contains(e));
        if (!data.fractured || stability <= 0 || schedule.active.isEmpty() || level.players().isEmpty()) {
            runtime.unload();
            return;
        }
        runtime.projectiles.keySet().removeIf(e -> !e.active(now) || !schedule.active.contains(e));
        for (var e : schedule.active) {
            if (!e.active(now)) continue;
            int age = (int)(now - e.started());
            var paths = runtime.projectiles.computeIfAbsent(e, k -> runtime.resumePaths(k, age));
            runtime.confirm(level, data, schedule, e, age);
            boolean contactChanged = false;
            for (int lane = 0; lane < paths.length; lane++) {
                var path = paths[lane];
                path.advance(level, age);
                contactChanged |= runtime.saveContact(e, lane, path, age);
                if (age == path.launch && e.kind() == Kind.NETHER_CEILING_FRACTURE && CataclysmConfig.TERRAIN.get()) {
                    var cell = BlockPos.containing(path.start).above();
                    if (!path.cancelled && ChunkAvailability.hasChunk(level, cell) && level.getBlockState(cell).is(Blocks.GRAVEL)
                            && !UnknownGateway.suppresses(level, path.start)) level.destroyBlock(cell, false);
                }
            }
            if (contactChanged) {
                data.setDirty();
                RealityPhenomena.impact(level, data, schedule, e, runtime.confirmed(e), age);
            }
        }
        for (var p : level.players()) {
            if (p instanceof FakePlayer || p.isCreative() || p.isSpectator() || !p.isAlive() || p.isInvulnerable()
                    || UnknownGateway.suppresses(level,p.position())) continue;
            var observer = runtime.observers.computeIfAbsent(p.getUUID(), id -> new Observer());
            observer.lastSeen = now;
            observer.doses.keySet().removeIf(e -> !runtime.projectiles.containsKey(e));
            for (var e : schedule.active) {
                var paths = runtime.projectiles.get(e);
                if (paths == null || !p.isAlive()) continue;
                double limit = e.layer() == PhenomenonSites.Layer.AMBIENT ? 156 : 350;
                if (p.distanceToSqr(e.origin()) > limit * limit) {
                    observer.doses.remove(e);
                    continue;
                }
                var dose = observer.doses.computeIfAbsent(e, ignored -> new Dose(now));
                int age = (int)(now - e.started());
                float weight = (float)(stability * e.strength() * envelope(age, e.duration()));
                if (age < LEAD_TICKS || now - dose.entered < 40 || age >= e.duration() - AFTER || weight <= .001f) continue;
                apply(level,p,observer,dose,e,paths,runtime.confirmed(e),now,age,weight);
            }
        }
        runtime.observers.values().removeIf(o -> o.lastSeen != now);
    }

    private static void apply(ServerLevel level, ServerPlayer p, Observer observer, Dose dose, Event e,
                              Flight[] paths, int confirmed, long now, int age, float weight) {
        Kind kind = e.kind();
        Vec3 pos = p.position(), center = p.getBoundingBox().getCenter(), origin = e.origin();
        double distance = horizontal(pos,origin);
        int stage = PhenomenonRules.stage(e.mask());
        var hit = CataclysmConfig.HITS.get(kind);
        int cooldown = 20;
        Vec3 impulse = null;
        double falloff = 1;
        switch (kind) {
            case VOID_FOG, BLACK_RAIN -> {
                boolean rain = kind == Kind.BLACK_RAIN;
                boolean inside = distance <= weatherRadius(stage) && Math.abs(pos.y - origin.y) <= 12;
                if (inside && rain) inside = open(level,p.getEyePosition()) && !p.isUnderWater();
                if (inside && !rain) {
                    double ground = floor(level, pos, 7);
                    inside = pos.y >= ground - .15 && p.getEyeY() - ground <= fogHeight(stage,age,e.seed(),pos.x,pos.z)
                            && !p.isUnderWater() && fogColumn(level, origin, pos, ground, stage)
                            && clear(level,origin.add(0,1,0),center);
                }
                if (!dose.exposed(inside, rain ? CataclysmConfig.RAIN_EXPOSURE.get() : CataclysmConfig.FOG.get())) return;
                cooldown = 40;
            }
            case DISTORTION -> {
                if (center.distanceToSqr(origin.add(0,1,0)) < 64 && now >= dose.ready && clear(level,origin.add(0,1,0),center)) {
                    p.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, Math.min(24,e.duration()-age),0,true,false));
                    dose.ready = now + 20;
                }
                return;
            }
            case CRACK -> {
                if ((confirmed & 1) == 0 || e.tracks().isEmpty()) return;
                var rupture = e.tracks().getFirst();
                if (impact(rupture) != age || horizontal(center, rupture.to()) > RIP
                        || Math.abs(center.y - rupture.to().y) > 2.5 || !clear(level, rupture.to().add(0, .12, 0), center)) return;
                impulse = center.subtract(rupture.to()).multiply(1, 0, 1).normalize().scale(.2).add(0, .24, 0);
            }
            case SHADOW_INVASION, SOUL_ESCAPE -> {
                boolean touched = false;
                for (int i = 0; i < e.tracks().size(); i++) {
                    var tr = e.tracks().get(i);
                    if (!hostile(kind,i) || !ghostContact(kind, tr, age)) continue;
                    var at = ghost(level,kind,tr,e.seed(),i,age);
                    if (at != null && center.distanceToSqr(at) <= CONTACT * CONTACT && clear(level,tr.from(),at) && clear(level,at,center)) {
                        touched = true;
                        break;
                    }
                }
                if (!touched) return;
                cooldown = 40;
            }
            case TREMOR, NETHER_CEILING_FRACTURE, LAVA_REVERSAL, INFERNAL_ERUPTION -> {
                if (!collision(level,p,paths,center,age)) return;
            }
            case HELLFIRE_STORM, VOID_SINGULARITY -> {
                boolean hot = kind == Kind.HELLFIRE_STORM;
                double height = hot ? funnelExtent(level, origin,e.seed(),age) : 0;
                if (hot && (height < 2 || center.y < origin.y || center.y > origin.y + height)) return;
                Vec3 core = hot ? funnelAxis(level,origin,e.seed(),age,center.y-origin.y) : origin;
                double d = center.distanceTo(core), limit = hot ? WIND : DRAW;
                double progress = hot ? 1 : singularityScale((double) age / e.duration());
                if (d > limit || progress < .05 || !clear(level,core,center)) return;
                Vec3 inward = core.subtract(center).normalize();
                double force = (1 - d / limit) * (1 - d / limit);
                var drift = hot ? wind(e.seed(),age,center).scale(.018)
                        .add(-inward.z * .058, .034 + .017 * stage, inward.x * .058)
                        : new Vec3(-inward.z * .018, 0, inward.x * .018);
                if (p.getDeltaMovement().lengthSqr() < 1.44)
                    move(p,inward.scale(hot ? .062 : .095).add(drift).scale(force * progress),weight);
                if (d > (hot ? funnelRadius(stage, center.y - origin.y, height) : CORE_RADIUS * progress)) return;
                if (hot) impulse = new Vec3(-inward.x * .39, .18, -inward.z * .39);
            }
            case VOID_THUNDERSTORM, ABYSS_LIGHTNING, REALITY_COLLAPSE, VOID_HEARTBEAT, ABYSSAL_WATCHER -> {
                boolean wave = kind == Kind.VOID_HEARTBEAT || kind == Kind.REALITY_COLLAPSE;
                int beat = pulse(kind,e.duration());
                boolean first = waveContact(age, beat, distance);
                boolean second = waveContact(age, beat + SECOND_BEAT, distance);
                if (kind == Kind.REALITY_COLLAPSE) {
                    double strength = collapseGravity((double) age / e.duration());
                    var core = origin.add(0, 9, 0);
                    double d = core.distanceTo(center);
                    if (strength > .01 && d < DRAW * 1.3 && p.getDeltaMovement().lengthSqr() < 1.44 && clear(level, core, center)) {
                        Vec3 direction = core.subtract(center).normalize();
                        move(p, direction.scale(.11).add(0, .051, 0)
                                .scale(strength * Math.pow(1 - d / (DRAW * 1.3), 2)), weight);
                    }
                }
                boolean contact = wave && distance <= MAX_WAVE && Math.abs(pos.y-origin.y) <= 18
                        && (first || second)
                        && Math.abs(pos.y - floor(level,pos,3)) < 1.65
                        && clear(level,origin.add(0,1.3,0),center);
                if (contact || kind == Kind.REALITY_COLLAPSE && collision(level,p,paths,center,age)) {
                    if (contact && first && !second) falloff = .68;
                    impulse = pos.subtract(origin).multiply(1,0,1).normalize().scale(.52).add(0,.23,0).scale(falloff);
                } else {
                    double nearest = Double.POSITIVE_INFINITY;
                    Vec3 strike = null;
                    double directRadius = kind == Kind.ABYSSAL_WATCHER ? GAZE : BOLT;
                    double limit = kind == Kind.VOID_THUNDERSTORM ? SPLASH : directRadius;
                    for (int i = 0; i < e.tracks().size(); i++) {
                        var track = e.tracks().get(i);
                        if ((confirmed & (1 << i)) == 0 || !track.hazardous() || age != impact(track)) continue;
                        double d = horizontal(pos, track.to());
                        if (d >= nearest || d > limit || Math.abs(pos.y - track.to().y) > 2.5
                                || !clear(level, track.to().add(0, .12, 0), center)) continue;
                        strike = track.to();
                        nearest = d;
                    }
                    if (strike == null) return;
                    if (nearest > directRadius) {
                        hit = CataclysmConfig.SPLASH;
                        falloff = 1 - (nearest - directRadius) / (SPLASH - directRadius);
                    }
                    impulse = pos.subtract(strike).multiply(1, 0, 1).normalize().scale(.32).add(0, .12, 0).scale(falloff);
                }
            }
            default -> { return; }
        }
        if (now < dose.ready || hit == null) return;
        float room = observer.remaining(now,CataclysmConfig.CAP.get());
        float amount = Math.min(room,(float)(weight * falloff * hit.damage(noise(e.seed() ^ p.getUUID().getLeastSignificantBits(), age))));
        if (amount <= .001f) return;
        dose.ready = now + cooldown;
        if (!p.hurt(level.damageSources().source(hit.type()), amount)) return;
        observer.record(now,amount);
        if (impulse != null) move(p,impulse,weight);
        if (kind == Kind.SHADOW_INVASION && p.isAlive())
            p.addEffect(new MobEffectInstance(MobEffects.DARKNESS, Math.min(e.duration()-age, 44), 0, true, false));
    }

    private static boolean collision(ServerLevel level, ServerPlayer player, Flight[] paths, Vec3 center, int age) {
        for (var body : paths) {
            if (body.cancelled || age < body.launch || age > body.stopped || body.point.distanceToSqr(center) > 64) continue;
            var box = player.getBoundingBox().inflate(body.radius);
            if ((box.contains(body.previous) || box.clip(body.previous,body.point).isPresent())
                    && clear(level,body.previous,center)) return true;
        }
        return false;
    }

    private static void move(ServerPlayer p, Vec3 acceleration, float weight) {
        var delta = acceleration.scale(weight * CataclysmConfig.FORCE.get());
        if (delta.lengthSqr() < 1e-8) return;
        p.push(delta.x,delta.y,delta.z);
        p.hurtMarked = true;
    }
}
