package com.bich.shenron.world.altar;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.HashMap;
import java.util.Map;

/** Generation receipts, not a repair scheduler. A generated chunk is never replayed on reload. */
public final class ShatteredAltarData extends SavedData {
    private static final Factory<ShatteredAltarData> FACTORY=new Factory<>(ShatteredAltarData::new,ShatteredAltarData::load);
    private final Map<Long,Integer> versions=new HashMap<>();
    public static ShatteredAltarData get(ServerLevel level){return level.getDataStorage().computeIfAbsent(FACTORY,"shenronvoid_shattered_altar");}
    public int version(int cx,int cz){return versions.getOrDefault(ShatteredAltar.key(cx,cz),0);}
    public void generated(int cx,int cz){if(versions.putIfAbsent(ShatteredAltar.key(cx,cz),ShatteredAltar.VERSION)==null)setDirty();}
    private static ShatteredAltarData load(CompoundTag tag,HolderLookup.Provider registries){var result=new ShatteredAltarData();
        var list=tag.getList("Chunks",Tag.TAG_COMPOUND);for(int i=0;i<list.size();i++){var entry=list.getCompound(i);
            if(entry.getInt("Version")>0)result.versions.put(entry.getLong("Chunk"),entry.getInt("Version"));}return result;}
    @Override public CompoundTag save(CompoundTag tag,HolderLookup.Provider registries){
        tag.putInt("BlueprintVersion",ShatteredAltar.VERSION);tag.putLong("LayoutSeed",ShatteredAltar.LAYOUT_SEED);
        var list=new ListTag();versions.forEach((key,version)->{var entry=new CompoundTag();entry.putLong("Chunk",key);entry.putInt("Version",version);list.add(entry);});
        tag.put("Chunks",list);return tag;
    }
}
