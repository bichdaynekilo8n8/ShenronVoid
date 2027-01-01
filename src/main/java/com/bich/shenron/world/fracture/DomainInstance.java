package com.bich.shenron.world.fracture;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import java.util.*;
import static com.bich.shenron.world.fracture.DomainTimeline.State;

/** A domain borrows its GuardianEncounter and owns only the arena and its party. */
final class DomainInstance {
    final UUID id;
    final RelicEnergy energy;
    final GuardianEncounter trial;
    final DomainLayout layout;
    Vec3 center;
    int radius;
    final int duration, collapse;
    final Map<UUID, DomainReturn> members = new LinkedHashMap<>();
    final Map<UUID, Vec3> safe = new HashMap<>();
    final Map<UUID, Long> corrected = new HashMap<>();
    final DomainRules rules = new DomainRules();
    final DomainTerrain terrain;
    final DomainJournal journal;
    int progress;
    boolean inPlace() { return journal != null; }
    boolean legacy() { return layout != null && journal == null; }
    boolean sealed() { return inPlace() && journal.committed; }
    boolean stunned() { return inPlace() && state == State.FORMING && progress >= duration - 18; }
    net.minecraft.resources.ResourceKey<net.minecraft.world.level.Level> world() {
        return legacy() ? energy.legacyArena() : energy.realm();
    }
    State state = State.PREPARING;
    long opened = -1, since, emptySince = -1, missingSince = -1;
    int phase = 1;
    boolean legacyTransfer, resolved, failed, returnedBoss;
    boolean eternityMigration;
    Vec3 flightStart, flightEnd;
    int lastBeat = -1, waiting;
    net.minecraft.world.level.ChunkPos originTicket;
    long revision, retryAt;
    boolean leased() { return !failed && !resolved && state != State.RECOVERY && state != State.CLEANUP; }

    private SovereignDomain snapshot;

    DomainInstance(UUID id, RelicEnergy energy, GuardianEncounter trial, int slot, int radius,
                   int height, int duration, int collapse, int floor) {
        this.id = id;
        this.energy = energy;
        this.trial = trial;
        this.radius = radius;
        this.duration = duration;
        this.collapse = collapse;
        this.since = trial.started;
        layout = !energy.closed() ? null : slot >= 0
                ? new DomainLayout(energy == RelicEnergy.DESTRUCTION,radius,height,slot)
                : new DomainLayout(energy == RelicEnergy.DESTRUCTION,radius,height,-1,
                        net.minecraft.util.Mth.floor(trial.origin.x),floor,net.minecraft.util.Mth.floor(trial.origin.z));
        center = layout == null ? new Vec3(.5,72,.5) : slot<0
                ? new Vec3(trial.origin.x,layout.floor(),trial.origin.z)
                : new Vec3(layout.x(),layout.floor(),layout.z());
        terrain = layout == null || slot < 0 ? null : new DomainTerrain(layout);
        journal = layout != null && slot < 0 ? new DomainJournal(layout) : null;
        phase = trial.combatPhase;
    }

    static DomainInstance create(FractureData data, RelicEnergy type, GuardianEncounter trial) {
        return create(type,trial,null);
    }

    static DomainInstance create(RelicEnergy type, GuardianEncounter trial, net.minecraft.server.level.ServerLevel level) {
        var c = DomainConfig.of(type);
        int height = type.closed() ? c.height.get() : 0;
        int floor = type.closed() && level != null ? DomainLayout.floor(type == RelicEnergy.DESTRUCTION,
                trial.lastPosition.getY(),height,level.getMinBuildHeight(),level.getMaxBuildHeight()) : 0;
        var result = new DomainInstance(UUID.randomUUID(),type,trial,level == null ? 0 : -1,c.radius.get(),
                height,c.duration.get(),c.collapse.get(),floor);
        if (type == RelicEnergy.ETERNITY && level != null
                && level.getEntity(trial.id) instanceof net.minecraft.world.entity.boss.enderdragon.EnderDragon dragon) {
            var podium = com.bich.shenron.reborn.BetterEnderDragon.podium(level, dragon.getFightOrigin());
            if (podium != null) result.eternity(podium, result.radius);
        }
        return result;
    }

    UUID owner() { return trial.id; }
    void eternity(BlockPos podium, int radius) {
        if (energy != RelicEnergy.ETERNITY) return;
        this.center = Vec3.atBottomCenterOf(podium);
        this.radius = radius;
        snapshot = null;
    }
    SovereignDomain view() {
        if (snapshot == null || snapshot.state() != state || snapshot.phase() != phase || snapshot.opened() != opened
                || snapshot.since() != since)
            snapshot = new SovereignDomain(id, owner(), energy, center, radius, layout == null ? 0 : layout.height(),
                    state, opened, since, phase, duration, collapse);
        return snapshot;
    }
    boolean fighting() {
        return state == State.ACTIVE && !failed && !resolved && (layout == null || emptySince < 0);
    }
    boolean locked() { return inPlace() ? state == State.ACTIVE || state == State.REVEALING || state == State.COLLAPSING : legacy() && legacyTransfer && (view().live() || state == State.PREPARING || state == State.COLLAPSING); }

    boolean fits(AABB box) {
        return layout == null || layout.inside(box.minX - layout.x(), box.minY - center.y, box.minZ - layout.z(),
                box.maxX - layout.x(), box.maxY - center.y, box.maxZ - layout.z());
    }
    boolean applies(Entity e) {
        if (!fighting() || e.level().dimension() != world()) return false;
        return layout == null ? view().contains(e.getX(), e.getZ()) :
                (owner().equals(e.getUUID()) || members.containsKey(e.getUUID())) && fits(e.getBoundingBox());
    }
    boolean accepts(ServerPlayer player) {
        return player.isAlive() && !player.isSpectator() && !(player instanceof net.neoforged.neoforge.common.util.FakePlayer)
                && (layout == null ? view().contains(player.getX(), player.getZ()) : members.containsKey(player.getUUID()));
    }
    Vec3 spawn(UUID who) {
        if (owner().equals(who)) return center.add(inPlace()?0:.5, layout.ruin() ? 7 : 0, inPlace()?0:.5);
        int index = 0;
        for (var id : members.keySet()) { if (id.equals(who)) break; index++; }
        return center.add((index % 7 - 3) * 1.55 + .5, 0, -12.5 - (index / 7 % 5) * 1.8);
    }
    BlockPos originBlock() {
        return BlockPos.containing(trial.origin.add(0, energy.closed() ? -.2 : -1.4, 0));
    }
    void include(ServerPlayer player) {
        members.putIfAbsent(player.getUUID(), DomainReturn.of(player));
    }

    CompoundTag save() {
        var tag = new CompoundTag();
        tag.putUUID("Encounter", id);
        tag.putString("Energy", energy.name());
        tag.put("Trial", trial.save());
        if (legacy()) tag.putInt("Slot", layout.slot());
        if (inPlace()) {
            tag.putInt("Floor",layout.floor());
            tag.putInt("Progress",progress);
        }
        tag.putInt("Radius", radius);
        if (energy == RelicEnergy.ETERNITY) {
            tag.putLong("Podium", BlockPos.containing(center).asLong());
            tag.putBoolean("EternityMigration", eternityMigration);
        }
        tag.putInt("Height", layout == null ? 0 : layout.height());
        tag.putString("State", state.name());
        tag.putInt("Phase", phase);
        tag.putInt("Duration", duration);
        tag.putInt("Collapse", collapse);
        tag.putLong("Opened", opened);
        tag.putLong("Since", since);
        tag.putLong("EmptySince", emptySince);
        tag.putLong("Revision", revision);
        tag.putInt("Beat", lastBeat);
        if (legacy()) tag.putBoolean("Moved", legacyTransfer);
        tag.putBoolean("Resolved", resolved);
        tag.putBoolean("Failed", failed);
        if (legacy()) tag.putBoolean("ReturnedBoss", returnedBoss);
        if (flightStart != null && flightEnd != null) {
            GuardianScenes.writePoint(tag, "FlightStart", flightStart);
            GuardianScenes.writePoint(tag, "FlightEnd", flightEnd);
        }
        tag.put("Players", DomainReturn.save(members));
        tag.put("Rules", rules.save());
        return tag;
    }

    static DomainInstance load(CompoundTag tag) {
        var trial = GuardianEncounter.load(tag.getCompound("Trial"));
        if (trial == null || !tag.hasUUID("Encounter") || !Double.isFinite(trial.origin.lengthSqr())) return null;
        try {
            var energy = RelicEnergy.valueOf(tag.getString("Energy"));
            var d = new DomainInstance(tag.getUUID("Encounter"), energy, trial, tag.contains("Floor") ? -1 : tag.getInt("Slot"),
                    Math.clamp(tag.getInt("Radius"), 40, energy.closed() ? 112 : 512),
                    tag.getInt("Height"), Math.clamp(tag.getInt("Duration"), 100, 1200),
                    Math.clamp(tag.getInt("Collapse"), energy.closed() ? 220 : 60, 600),tag.getInt("Floor"));
            d.progress = tag.getInt("Progress");
            if (energy == RelicEnergy.ETERNITY && tag.contains("Podium"))
                d.eternity(BlockPos.of(tag.getLong("Podium")), d.radius);
            d.eternityMigration = tag.getBoolean("EternityMigration");
            d.state = State.valueOf(tag.getString("State"));
            d.opened = tag.getLong("Opened");
            d.since = tag.getLong("Since");
            d.emptySince = tag.contains("EmptySince") ? tag.getLong("EmptySince") : -1;
            d.revision = tag.getLong("Revision");
            d.lastBeat = tag.contains("Beat") ? tag.getInt("Beat") : -1;
            d.legacyTransfer = d.legacy() && tag.getBoolean("Moved");
            d.resolved = tag.getBoolean("Resolved");
            d.failed = tag.getBoolean("Failed");
            d.returnedBoss = tag.getBoolean("ReturnedBoss");
            d.phase = Math.clamp(tag.getInt("Phase"), 1, 3);
            if (tag.contains("FlightStart") && tag.contains("FlightEnd")) {
                d.flightStart = GuardianScenes.readPoint(tag, "FlightStart");
                d.flightEnd = GuardianScenes.readPoint(tag, "FlightEnd");
            }
            DomainReturn.load(tag, "Players", d.members);
            if (energy.closed()) {
                d.state = State.RECOVERY;
                d.failed = true;
            }
            d.rules.load(d, tag.getCompound("Rules"));
            return d;
        } catch (IllegalArgumentException invalid) {
            com.bich.shenron.ShenronMod.LOGGER.warn("Discarding invalid saved arena for {}", trial.id, invalid);
            return null;
        }
    }
}
