package com.bich.shenron.world.fracture;

import net.minecraft.core.GlobalPos;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.phys.Vec3;

import java.util.UUID;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

final class FractureData extends SavedData {
    enum Custody { UNISSUED, PENDING, DROPPED, HELD, RETURNING }

    private static final Factory<FractureData> FACTORY = new Factory<>(FractureData::new, FractureData::load);
    // A partially held use never survives a server restart or enters SavedData.
    final transient RelicChannel channel = new RelicChannel();
    UUID dyingDragon;
    boolean dragonDefeated;
    boolean fractured;
    boolean created;
    boolean collected;
    UUID relicId;
    UUID seal;
    UUID holder;
    UUID entity;
    GlobalPos location;
    Custody custody = Custody.UNISSUED;
    int energyMask;
    boolean returned;
    long returnStart = -1;
    long pausedAt = -1;
    boolean celebrated, creditsSeen;
    final java.util.Set<UUID> victors = new java.util.HashSet<>();
    final java.util.Set<UUID> witnesses = new java.util.HashSet<>();
    final Map<PhenomenonRules.Realm, RealityPhenomena.State> phenomena = new EnumMap<>(PhenomenonRules.Realm.class);
    long openedAt = -1;
    boolean opened;
    GlobalPos portal;
    GlobalPos ritual;
    GlobalPos reservedGateway;
    long ritualStarted = -1;
    long ritualPausedAt = -1;
    int ritualDuration = UnknownGateway.DURATION;
    UUID ritualOpener;
    long ritualSeed;
    boolean ritualOffHand, ritualNight;
    net.minecraft.world.phys.Vec3 ritualHand;
    int ritualWeatherBeat = -1;
    long gatewayClosingAt = -1;
    long gatewayActivatedAt = -1;
    Direction gatewayFacing = Direction.NORTH;
    Direction ritualFacing = Direction.NORTH;
    int gatewayHeight, ritualHeight;
    final Map<UUID, Integer> pendingAdvancements = new HashMap<>();
    transient long missingSince = -1;
    transient long nextAttempt;
    GlobalPos impactSite;
    Vec3 dragonEcho = Vec3.ZERO;
    float dragonYaw;
    long fractureStarted = -1;
    long holderOfflineSince = -1;
    final Map<RelicEnergy, GuardianEncounter> guardians = new EnumMap<>(RelicEnergy.class);
    final Map<RelicEnergy, GuardianScenes.Scene> essences = new EnumMap<>(RelicEnergy.class);
    GuardianScenes.Scene convergence;
    final Map<UUID, DomainInstance> domains = new java.util.LinkedHashMap<>();
    final Map<UUID, DomainReturn> returns = new HashMap<>();
    final Map<UUID, DomainInstance> parties = new HashMap<>();
    boolean journalsChecked, journalError;
    private final Map<DomainLayout, DomainInstance> cells = new HashMap<>();

    void add(DomainInstance d) {
        if (domains.containsKey(d.owner()) || d.layout != null && cells.containsKey(d.layout)) return;
        if (d.leased() && guardians.putIfAbsent(d.energy, d.trial) != null) return;
        domains.put(d.owner(), d);
        if (d.layout != null) {
            cells.put(d.layout, d);
            if (d.state != DomainTimeline.State.CLEANUP)
                d.members.keySet().removeIf(id -> parties.putIfAbsent(id, d) != null);
        }
        setDirty();
    }

    void remove(DomainInstance d) {
        guardians.remove(d.energy, d.trial);
        domains.remove(d.owner(), d);
        if (d.layout != null) cells.remove(d.layout, d);
        d.members.keySet().forEach(id -> parties.remove(id, d));
        setDirty();
    }

    DomainInstance at(net.minecraft.server.level.ServerLevel level, net.minecraft.core.BlockPos pos) {
        for (var d : cells.values()) if (d.world() == level.dimension()
                && d.layout.contains(pos.getX(),pos.getY(),pos.getZ())) return d;
        return null;
    }

    DomainInstance at(boolean ruin, int x, int z) {
        var cell = DomainLayout.at(ruin, x, z);
        return cell == null ? null : cells.get(cell);
    }

    static FractureData get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(FACTORY, "shenronvoid_fracture_of_reality");
    }

    void checkpoint(MinecraftServer server) {
        setDirty();
        server.overworld().getDataStorage().save();
    }

    void custody(Custody state, UUID holder, UUID entity, GlobalPos location) {
        custody = state;
        this.holder = holder;
        this.entity = entity;
        this.location = location;
        missingSince = -1;
        holderOfflineSince = -1;
        seal = UUID.randomUUID();
        setDirty();
    }

    void observed(GlobalPos position) {
        if (!position.equals(location)) {
            location = position;
            setDirty();
        }
    }

    private static int readGatewayHeight(CompoundTag tag,String key) {
        int height=tag.getInt(key);
        return height>=GatewayGeometry.MIN_HEIGHT && height<=GatewayGeometry.HEIGHT ? height : 0;
    }

    static FractureData load(CompoundTag tag, HolderLookup.Provider registries) {
        var data = new FractureData();
        data.dyingDragon = uuid(tag, "DyingDragon");
        data.dragonDefeated = tag.getBoolean("DragonDefeated");
        data.fractured = tag.getBoolean("Fractured");
        data.created = tag.getBoolean("RelicCreated");
        data.collected = tag.getBoolean("RelicCollected");
        data.relicId = uuid(tag, "RelicId");
        data.seal = uuid(tag, "Seal");
        data.holder = uuid(tag, "Holder");
        data.entity = uuid(tag, "Drop");
        data.location = position(tag, "RelicLocation");
        try { data.custody = Custody.valueOf(tag.getString("Custody")); }
        catch (IllegalArgumentException ignored) { data.custody = Custody.UNISSUED; }
        data.energyMask = Math.clamp(tag.getInt("EnergyMask"), 0, RelicEnergy.ALL);
        var domains = tag.getList("SovereignDomains", Tag.TAG_COMPOUND);
        for (int i = 0; i < domains.size(); ++i) {
            var domain = DomainInstance.load(domains.getCompound(i));
            if (domain != null) data.add(domain);
        }
        DomainReturn.load(tag, "DomainReturns", data.returns);
        var guardians = tag.getCompound("Guardians");
        var essences = tag.getCompound("PendingEssences");
        for (var energy : RelicEnergy.LIST) {
            if (energy.present(data.energyMask)) continue;
            var essence = GuardianScenes.Scene.load(essences.getCompound(energy.name()));
            if (essence != null) data.essences.put(energy, essence);
            else {
                var guardian = GuardianEncounter.load(guardians.getCompound(energy.name()));
                if (guardian != null && !data.domains.containsKey(guardian.id)) {
                    // Pre-v2 snapshots had no participants or private dimensions. Preserve UUID, HP and phase.
                    var migrated = DomainInstance.create(data, energy, guardian);
                    if (guardian.ready && !energy.closed()) {
                        migrated.state = DomainTimeline.State.ACTIVE;
                        migrated.opened = guardian.started + GuardianAwakening.DURATION;
                    }
                    data.add(migrated);
                }
            }
        }
        if (RelicEnergy.awakened(data.energyMask) && !tag.getBoolean("Opened"))
            data.convergence = GuardianScenes.Scene.load(tag.getCompound("FinalConvergence"));
        data.returned = tag.getBoolean("RealityBreaking");
        if (tag.contains("VictoryVersion")) {
            data.returnStart = data.fractured && data.collected && data.relicId != null && tag.contains("ReturnStart")
                    ? tag.getLong("ReturnStart") : -1;
            data.pausedAt = data.returnStart >= 0 && tag.contains("PausedAt") ? tag.getLong("PausedAt") : -1;
            data.creditsSeen = tag.getBoolean("VictoryCredits");
            data.celebrated = tag.getBoolean("Celebrated");
            for (var key : tag.getCompound("Victors").getAllKeys()) readId(data.victors, key);
            for (var key : tag.getCompound("Witnesses").getAllKeys()) readId(data.witnesses, key);
        } else {
            data.celebrated = data.fractured;
            data.returned |= data.energyMask != 0 || !data.guardians.isEmpty() || !data.essences.isEmpty()
                    || tag.getBoolean("Opened") || tag.contains("Ritual");
        }
        var schedules = tag.getCompound("Phenomena");
        for (var realm : PhenomenonRules.Realm.values()) {
            if (schedules.contains(realm.name())) {
                data.phenomena.put(realm, RealityPhenomena.State.load(schedules.getCompound(realm.name())));
            }
        }
        if (!tag.contains("Phenomena") && data.returned) {
            var overworld = new RealityPhenomena.State();
            overworld.ambientAt = tag.getLong("NextMinorPhenomenon");
            overworld.signatureAt = overworld.majorAt = tag.getLong("NextFracturePhenomenon");
            var major = RealityPhenomena.Event.load(tag.getCompound("MajorPhenomenon"), PhenomenonSites.Layer.MAJOR);
            var minor = RealityPhenomena.Event.load(tag.getCompound("MinorPhenomenon"), PhenomenonSites.Layer.AMBIENT);
            if (major != null) overworld.active.add(major);
            if (minor != null) overworld.active.add(minor);
            data.phenomena.put(PhenomenonRules.Realm.OVERWORLD, overworld);
        }
        // A legacy 600-tick RETURN already awarded the player. Never replay it as the new scene.
        data.phenomena.values().forEach(s -> s.active.removeIf(e -> e.kind() == FracturePacket.Kind.RETURN));
        if (!data.returned) data.phenomena.clear();
        data.openedAt = tag.contains("GatewayOpenedAt") ? tag.getLong("GatewayOpenedAt") : -1;
        data.opened = tag.getBoolean("Opened");
        data.portal = position(tag, "Portal");
        data.ritual = position(tag, "Ritual");
        data.reservedGateway = position(tag, "ReservedGateway");
        data.ritualStarted = tag.contains("GatewayRitualStart") ? tag.getLong("GatewayRitualStart") : -1;
        data.ritualPausedAt = tag.contains("GatewayRitualPause") ? tag.getLong("GatewayRitualPause") : -1;
        data.ritualDuration = tag.contains("GatewayRitualDuration")
                ? Math.clamp(tag.getInt("GatewayRitualDuration"), 1, 1500) : 300;
        data.gatewayHeight = readGatewayHeight(tag,"GatewayHeight");
        data.ritualHeight = readGatewayHeight(tag,"GatewayRitualHeight");
        if (data.gatewayHeight==0 && data.portal!=null && (!tag.contains("GatewayLegacy") || tag.getBoolean("GatewayLegacy")))
            data.gatewayHeight=GatewayGeometry.MIN_HEIGHT;
        if (data.ritual!=null && data.reservedGateway==null) data.reservedGateway=data.ritual;
        data.ritualOpener = uuid(tag, "GatewayRitualOpener");
        data.ritualSeed = tag.getLong("GatewayRitualSeed");
        if (data.ritualSeed == 0 && data.ritual != null)
            data.ritualSeed = data.ritual.pos().asLong() ^ data.ritualStarted;
        data.ritualOffHand = tag.getBoolean("GatewayRitualOffHand");
        data.ritualNight = tag.getBoolean("GatewayRitualNight");
        data.ritualWeatherBeat = tag.contains("GatewayWeatherBeat") ? tag.getInt("GatewayWeatherBeat") : -1;
        if (tag.contains("GatewayHandX")) {
            var hand = new net.minecraft.world.phys.Vec3(tag.getDouble("GatewayHandX"), tag.getDouble("GatewayHandY"), tag.getDouble("GatewayHandZ"));
            if (data.ritual != null && Double.isFinite(hand.lengthSqr())
                    && hand.distanceToSqr(net.minecraft.world.phys.Vec3.atBottomCenterOf(data.ritual.pos())) < 32 * 32) data.ritualHand = hand;
        }
        data.gatewayActivatedAt = tag.contains("GatewayActivatedAt") ? tag.getLong("GatewayActivatedAt") : -1;
        data.gatewayClosingAt = tag.contains("GatewayClosingAt") ? tag.getLong("GatewayClosingAt") : -1;
        data.impactSite = position(tag, "ImpactSite");
        data.dragonEcho = new Vec3(tag.getDouble("DragonX"), tag.getDouble("DragonY"), tag.getDouble("DragonZ"));
        data.dragonYaw = tag.getFloat("DragonYaw");
        data.fractureStarted = tag.contains("FractureStarted") ? tag.getLong("FractureStarted") : -1;
        data.holderOfflineSince = tag.contains("HolderOfflineSince") ? tag.getLong("HolderOfflineSince") : -1;
        var pending = tag.getList("PendingAdvancements", Tag.TAG_COMPOUND);
        for (int i = 0; i < pending.size(); i++) {
            var entry = pending.getCompound(i);
            if (entry.hasUUID("Player") && entry.getInt("Mask") != 0)
                data.pendingAdvancements.put(entry.getUUID("Player"), entry.getInt("Mask"));
        }
        var facing = Direction.byName(tag.getString("GatewayFacing"));
        if (facing != null && facing.getAxis().isHorizontal()) data.gatewayFacing = facing;
        var ritualFacing = Direction.byName(tag.getString("GatewayRitualFacing"));
        data.ritualFacing = ritualFacing != null && ritualFacing.getAxis().isHorizontal() ? ritualFacing : data.gatewayFacing;
        return data;
    }

    @Override public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        uuid(tag, "DyingDragon", dyingDragon);
        tag.putBoolean("DragonDefeated", dragonDefeated);
        tag.putBoolean("Fractured", fractured);
        tag.putBoolean("RelicCreated", created);
        tag.putBoolean("RelicCollected", collected);
        uuid(tag, "RelicId", relicId);
        uuid(tag, "Seal", seal);
        uuid(tag, "Holder", holder);
        uuid(tag, "Drop", entity);
        tag.putString("Custody", custody.name());
        position(tag, "RelicLocation", location);
        tag.putInt("EnergyMask", energyMask);
        if (!domains.isEmpty()) {
            var fields = new ListTag();
            domains.values().forEach(domain -> fields.add(domain.save()));
            tag.put("SovereignDomains", fields);
        }
        tag.put("DomainReturns", DomainReturn.save(returns));
        var active = new CompoundTag();
        guardians.forEach((energy, guardian) -> active.put(energy.name(), guardian.save()));
        tag.put("Guardians", active);
        var pendingEssences = new CompoundTag();
        essences.forEach((energy, scene) -> pendingEssences.put(energy.name(), scene.save()));
        tag.put("PendingEssences", pendingEssences);
        if (convergence != null) tag.put("FinalConvergence", convergence.save());
        tag.putBoolean("RealityBreaking", returned);
        tag.putInt("VictoryVersion", 1);
        tag.putLong("ReturnStart", returnStart);
        tag.putLong("PausedAt", pausedAt);
        tag.putBoolean("VictoryCredits", creditsSeen);
        tag.putBoolean("Celebrated", celebrated);
        writeIds(tag, "Victors", victors);
        writeIds(tag, "Witnesses", witnesses);
        var schedules = new CompoundTag();
        phenomena.forEach((realm, state) -> schedules.put(realm.name(), state.save()));
        tag.put("Phenomena", schedules);
        tag.putLong("GatewayOpenedAt", openedAt);
        tag.putBoolean("Opened", opened);
        position(tag, "Portal", portal);
        position(tag, "Ritual", ritual);
        position(tag, "ReservedGateway", reservedGateway);
        tag.putLong("GatewayRitualStart", ritualStarted);
        tag.putLong("GatewayRitualPause", ritualPausedAt);
        tag.putInt("GatewayRitualDuration", ritualDuration);
        tag.putInt("GatewayHeight",gatewayHeight);
        tag.putInt("GatewayRitualHeight",ritualHeight);
        tag.putString("GatewayRitualFacing", ritualFacing.getName());
        uuid(tag, "GatewayRitualOpener", ritualOpener);
        tag.putLong("GatewayRitualSeed", ritualSeed);
        tag.putBoolean("GatewayRitualOffHand", ritualOffHand);
        tag.putBoolean("GatewayRitualNight", ritualNight);
        tag.putInt("GatewayWeatherBeat", ritualWeatherBeat);
        if (ritualHand != null) {
            tag.putDouble("GatewayHandX", ritualHand.x);
            tag.putDouble("GatewayHandY", ritualHand.y);
            tag.putDouble("GatewayHandZ", ritualHand.z);
        }
        tag.putLong("GatewayClosingAt", gatewayClosingAt);
        tag.putLong("GatewayActivatedAt", gatewayActivatedAt);
        position(tag, "ImpactSite", impactSite);
        tag.putDouble("DragonX", dragonEcho.x);
        tag.putDouble("DragonY", dragonEcho.y);
        tag.putDouble("DragonZ", dragonEcho.z);
        tag.putFloat("DragonYaw", dragonYaw);
        tag.putLong("FractureStarted", fractureStarted);
        tag.putLong("HolderOfflineSince", holderOfflineSince);
        if (!pendingAdvancements.isEmpty()) {
            var pending = new ListTag();
            pendingAdvancements.forEach((id, mask) -> {
                var entry = new CompoundTag();
                entry.putUUID("Player", id);
                entry.putInt("Mask", mask);
                pending.add(entry);
            });
            tag.put("PendingAdvancements", pending);
        }
        tag.putString("GatewayFacing", gatewayFacing.getName());
        return tag;
    }

    private static void readId(java.util.Set<UUID> ids, String key) {
        try { ids.add(UUID.fromString(key)); } catch (IllegalArgumentException ignored) { }
    }

    private static void writeIds(CompoundTag tag, String name, java.util.Set<UUID> ids) {
        var entries = new CompoundTag();
        for (var id : ids) entries.putBoolean(id.toString(), true);
        tag.put(name, entries);
    }

    private static UUID uuid(CompoundTag tag, String key) { return tag.hasUUID(key) ? tag.getUUID(key) : null; }
    private static void uuid(CompoundTag tag, String key, UUID id) { if (id != null) tag.putUUID(key, id); }
    private static GlobalPos position(CompoundTag tag, String key) {
        var value = tag.get(key);
        return value == null ? null : GlobalPos.CODEC.parse(NbtOps.INSTANCE, value).result().orElse(null);
    }
    private static void position(CompoundTag tag, String key, GlobalPos pos) {
        if (pos != null) GlobalPos.CODEC.encodeStart(NbtOps.INSTANCE, pos).result().ifPresent(value -> tag.put(key, value));
    }
}
