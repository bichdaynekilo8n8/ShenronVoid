package com.bich.shenron.combat;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** Offline leases and health escrow survive saves/restarts; never retain entity references. */
public final class AbsoluteCommandData extends SavedData {
    private static final Factory<AbsoluteCommandData> FACTORY =
            new Factory<>(AbsoluteCommandData::new, AbsoluteCommandData::load);
    final Map<UUID, Lease> leases = new HashMap<>();
    final Map<UUID, UUID> pendingVerdicts = new HashMap<>();
    record Lease(UUID owner, long end, float health, boolean altar) {
        int remaining(long now) { return AbsoluteCommandRules.Phase.PUNISHMENT.remaining(end, now); }
    }

    static AbsoluteCommandData get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(FACTORY, "shenronvoid_absolute_command");
    }
    boolean pending(UUID owner, long now) {
        return leases.values().stream().anyMatch(l -> l.owner.equals(owner) && l.end > now);
    }
    void put(UUID player, Lease lease) { leases.put(player, lease); setDirty(); }
    Lease remove(UUID player) { Lease l = leases.remove(player); if (l != null) setDirty(); return l; }
    void queueVerdict(UUID player, UUID owner) {
        if (pendingVerdicts.putIfAbsent(player, owner) == null) setDirty();
    }
    UUID takeVerdict(UUID player) {
        UUID owner = pendingVerdicts.remove(player);
        if (owner != null) setDirty();
        return owner;
    }

    static AbsoluteCommandData load(CompoundTag tag, HolderLookup.Provider registries) {
        var data = new AbsoluteCommandData();
        var list = tag.getList("Leases", Tag.TAG_COMPOUND);
        for (int i = 0; i < list.size(); i++) {
            var n = list.getCompound(i);
            if (!n.hasUUID("Player") || !n.hasUUID("Owner")) continue;
            float health = n.getFloat("Health");
            if (!Float.isFinite(health) || health < 0) continue;
            data.leases.put(n.getUUID("Player"), new Lease(n.getUUID("Owner"), n.getLong("End"), health, n.getBoolean("Altar")));
        }
        var verdicts = tag.getList("PendingVerdicts", Tag.TAG_COMPOUND);
        for (int i = 0; i < verdicts.size(); i++) {
            var n = verdicts.getCompound(i);
            if (n.hasUUID("Player") && n.hasUUID("Owner")) data.pendingVerdicts.put(n.getUUID("Player"), n.getUUID("Owner"));
        }
        return data;
    }
    @Override public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        var list = new ListTag();
        leases.forEach((player, lease) -> {
            var n = new CompoundTag();
            n.putUUID("Player", player); n.putUUID("Owner", lease.owner);
            n.putLong("End", lease.end); n.putFloat("Health", lease.health); n.putBoolean("Altar", lease.altar); list.add(n);
        });
        tag.put("Leases", list);
        var verdicts = new ListTag();
        pendingVerdicts.forEach((player, owner) -> {
            var n = new CompoundTag();
            n.putUUID("Player", player);
            n.putUUID("Owner", owner);
            verdicts.add(n);
        });
        tag.put("PendingVerdicts", verdicts);
        return tag;
    }
}
