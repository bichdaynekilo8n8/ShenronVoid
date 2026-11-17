package com.bich.shenron.world;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;

/** Dimension-local checkpoint: never rebuild the test floor over a saved player build. */
final class UnknownRealmPlatformData extends SavedData {
    private static final Factory<UnknownRealmPlatformData> FACTORY = new Factory<>(UnknownRealmPlatformData::new,
            (tag, registries) -> { var data = new UnknownRealmPlatformData(); data.initialized = tag.getBoolean("Initialized"); return data; });
    boolean initialized;
    static UnknownRealmPlatformData get(ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(FACTORY, "shenronvoid_unknown_realm_platform");
    }
    void initialized() { initialized = true; setDirty(); }
    @Override public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        tag.putBoolean("Initialized", initialized); return tag;
    }
}
