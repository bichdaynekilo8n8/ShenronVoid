package com.bich.shenron.combat;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** Durable encounter receipts and native Lindver pursuit locations; no permanent chunk tickets. */
public final class PhaseFourEncounterData extends SavedData {
    private static final Factory<PhaseFourEncounterData> FACTORY = new Factory<>(
            PhaseFourEncounterData::new, PhaseFourEncounterData::load);
    private final Map<UUID, UUID> deaths = new HashMap<>();
    private final Map<UUID, UUID> discards = new HashMap<>();
    public record PursuitLocation(UUID body, net.minecraft.resources.ResourceLocation dimension,
            net.minecraft.core.BlockPos position, UUID target, net.minecraft.core.BlockPos ownerPosition) { }
    private final Map<UUID,PursuitLocation> pursuits = new HashMap<>();

    public java.util.Collection<PursuitLocation> pursuits() { return java.util.List.copyOf(pursuits.values()); }
    public void rememberPursuit(PursuitLocation location) {
        if (!location.equals(pursuits.put(location.body(), location))) setDirty();
    }
    public void forgetPursuit(UUID body) { if (pursuits.remove(body) != null) setDirty(); }

    public static PhaseFourEncounterData get(ServerLevel level) {
        return level.getServer().overworld().getDataStorage().computeIfAbsent(
                FACTORY, "shenronvoid_phase4_encounters");
    }

    public void recordDeath(UUID lindver, UUID shenron) {
        if (deaths.putIfAbsent(lindver, shenron) == null) setDirty();
    }

    public boolean hasDied(UUID lindver, UUID shenron) {
        return lindver != null && shenron != null && shenron.equals(deaths.get(lindver));
    }

    /** A body explicitly removed without dying can be rebuilt, never counted as a win. */
    public void recordDiscard(UUID lindver, UUID shenron) {
        if (lindver != null && shenron != null && discards.putIfAbsent(lindver, shenron) == null)
            setDirty();
    }

    public boolean hasBeenDiscarded(UUID lindver, UUID shenron) {
        return lindver != null && shenron != null && shenron.equals(discards.get(lindver));
    }

    private static PhaseFourEncounterData load(CompoundTag tag, HolderLookup.Provider registries) {
        PhaseFourEncounterData data = new PhaseFourEncounterData();
        ListTag list = tag.getList("Deaths", Tag.TAG_COMPOUND);
        for (int i = 0; i < list.size(); i++) {
            CompoundTag entry = list.getCompound(i);
            if (entry.hasUUID("Lindver") && entry.hasUUID("Shenron"))
                data.deaths.put(entry.getUUID("Lindver"), entry.getUUID("Shenron"));
        }
        ListTag removed = tag.getList("Discards", Tag.TAG_COMPOUND);
        for (int i = 0; i < removed.size(); i++) {
            CompoundTag entry = removed.getCompound(i);
            if (entry.hasUUID("Lindver") && entry.hasUUID("Shenron"))
                data.discards.put(entry.getUUID("Lindver"), entry.getUUID("Shenron"));
        }
        for (Tag value : tag.getList("Pursuits", Tag.TAG_COMPOUND)) {
            CompoundTag entry=(CompoundTag)value;
            var dimension=net.minecraft.resources.ResourceLocation.tryParse(entry.getString("Dimension"));
            if(entry.hasUUID("Body") && entry.hasUUID("Target") && dimension!=null)
                data.rememberPursuit(new PursuitLocation(entry.getUUID("Body"),dimension,
                        net.minecraft.core.BlockPos.of(entry.getLong("Position")),entry.getUUID("Target"),
                        entry.contains("OwnerPosition")?net.minecraft.core.BlockPos.of(entry.getLong("OwnerPosition")):null));
        }
        return data;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        ListTag list = new ListTag();
        deaths.forEach((lindver, shenron) -> {
            CompoundTag entry = new CompoundTag();
            entry.putUUID("Lindver", lindver);
            entry.putUUID("Shenron", shenron);
            list.add(entry);
        });
        tag.put("Deaths", list);
        ListTag removed = new ListTag();
        discards.forEach((lindver, shenron) -> {
            CompoundTag entry = new CompoundTag();
            entry.putUUID("Lindver", lindver);
            entry.putUUID("Shenron", shenron);
            removed.add(entry);
        });
        tag.put("Discards", removed);
        ListTag pursuitList=new ListTag();
        pursuits.values().forEach(location->{
            CompoundTag entry=new CompoundTag();entry.putUUID("Body",location.body());entry.putUUID("Target",location.target());
            entry.putString("Dimension",location.dimension().toString());entry.putLong("Position",location.position().asLong());
            if(location.ownerPosition()!=null)entry.putLong("OwnerPosition",location.ownerPosition().asLong());
            pursuitList.add(entry);
        });
        tag.put("Pursuits",pursuitList);
        return tag;
    }
}
