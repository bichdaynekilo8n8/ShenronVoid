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

/** Durable death receipts survive the owner's chunk unloading before Lindver dies. */
public final class PhaseFourEncounterData extends SavedData {
    private static final Factory<PhaseFourEncounterData> FACTORY = new Factory<>(
            PhaseFourEncounterData::new, PhaseFourEncounterData::load);
    private final Map<UUID, UUID> deaths = new HashMap<>();

    public static PhaseFourEncounterData get(ServerLevel level) {
        return level.getServer().overworld().getDataStorage().computeIfAbsent(
                FACTORY, "shenronvoid_phase4_encounters");
    }

    public void recordDeath(UUID lindver, UUID shenron) {
        if (deaths.putIfAbsent(lindver, shenron) == null) setDirty();
    }

    public boolean hasDied(UUID lindver, UUID shenron) {
        return lindver != null && shenron.equals(deaths.get(lindver));
    }

    private static PhaseFourEncounterData load(CompoundTag tag, HolderLookup.Provider registries) {
        PhaseFourEncounterData data = new PhaseFourEncounterData();
        ListTag list = tag.getList("Deaths", Tag.TAG_COMPOUND);
        for (int i = 0; i < list.size(); i++) {
            CompoundTag entry = list.getCompound(i);
            if (entry.hasUUID("Lindver") && entry.hasUUID("Shenron"))
                data.deaths.put(entry.getUUID("Lindver"), entry.getUUID("Shenron"));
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
        return tag;
    }
}
