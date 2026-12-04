package com.bich.shenron.world.altar;

import net.minecraft.core.HolderLookup;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** Generation receipts and the durable altar reservation, including its socket. */
public final class ShatteredAltarData extends SavedData {
    private static final Factory<ShatteredAltarData> FACTORY=new Factory<>(ShatteredAltarData::new,ShatteredAltarData::load);
    private final Map<Long,Integer> versions=new HashMap<>();
    private int layoutVersion;
    private UUID encounter;
    private BlockPos encounterPosition;
    private AltarCovenant.Ritual covenant;
    private AltarSigil.Socket sigil;
    public static ShatteredAltarData get(ServerLevel level){return level.getDataStorage().computeIfAbsent(FACTORY,"shenronvoid_shattered_altar");}
    public int layoutVersion(){return layoutVersion;}
    UUID encounter(){return encounter;}
    BlockPos encounterPosition(){return encounterPosition;}
    AltarCovenant.Ritual covenant() { return covenant; }
    AltarSigil.Socket sigil() { return sigil; }
    void sigil(AltarSigil.Socket value) {
        sigil = value;
        setDirty();
    }
    void covenant(AltarCovenant.Ritual ritual) {
        if (java.util.Objects.equals(covenant, ritual)) return;
        covenant = ritual;
        setDirty();
    }
    void encounter(UUID owner, BlockPos position){
        if(java.util.Objects.equals(encounter,owner)&&java.util.Objects.equals(encounterPosition,position))return;
        encounter=owner;
        encounterPosition=position==null?null:position.immutable();
        setDirty();
    }
    public void selectLayout(boolean previouslyInitialized){
        if(layoutVersion!=0)return;
        layoutVersion=previouslyInitialized?ShatteredAltar.VERSION:VoidColosseum.VERSION;
        setDirty();
    }
    public int version(int cx,int cz){return versions.getOrDefault(ShatteredAltar.key(cx,cz),0);}
    public void generated(int cx,int cz){if(versions.putIfAbsent(ShatteredAltar.key(cx,cz),layoutVersion)==null)setDirty();}
    static ShatteredAltarData load(CompoundTag tag,HolderLookup.Provider registries){var result=new ShatteredAltarData();
        result.layoutVersion=tag.getInt("BlueprintVersion");
        if(tag.hasUUID("Encounter")&&tag.contains("EncounterPosition",Tag.TAG_LONG)){
            result.encounter=tag.getUUID("Encounter");
            result.encounterPosition=BlockPos.of(tag.getLong("EncounterPosition"));
        }
        var ritual = tag.getCompound("Covenant");
        if (ritual.hasUUID("Id") && ritual.contains("Start", Tag.TAG_LONG))
            result.covenant = new AltarCovenant.Ritual(ritual.getUUID("Id"), ritual.getLong("Start"),
                    ritual.hasUUID("Player") ? ritual.getUUID("Player") : null, ritual.getFloat("Yaw"));
        var socket = tag.getCompound("SigilSocket");
        if (socket.hasUUID("Id") && socket.hasUUID("Depositor")) {
            var stack = ItemStack.parseOptional(registries, socket.getCompound("Item"));
            if (!stack.isEmpty()) {
                result.sigil = new AltarSigil.Socket(socket.getUUID("Id"), socket.getUUID("Depositor"), stack,
                        AltarSigil.StoredStage.read(socket.getString("Stage")), socket.getLong("Start"),
                        socket.hasUUID("Activator") ? socket.getUUID("Activator") : null, socket.getFloat("Yaw"));
            }
        }
        int inferredLayout=0;
        var list=tag.getList("Chunks",Tag.TAG_COMPOUND);for(int i=0;i<list.size();i++){var entry=list.getCompound(i);
            int version=entry.getInt("Version");
            if(version>0)result.versions.put(entry.getLong("Chunk"),version);
            if(version>0&&(inferredLayout==0||version<inferredLayout))inferredLayout=version;
        }
        if(result.layoutVersion==0)result.layoutVersion=inferredLayout;
        return result;}
    @Override public CompoundTag save(CompoundTag tag,HolderLookup.Provider registries){
        tag.putInt("BlueprintVersion",layoutVersion);
        if(encounter!=null&&encounterPosition!=null){
            tag.putUUID("Encounter",encounter);
            tag.putLong("EncounterPosition",encounterPosition.asLong());
        }
        if (covenant != null) {
            var ritual = new CompoundTag();
            ritual.putUUID("Id", covenant.id());
            ritual.putLong("Start", covenant.start());
            if (covenant.player() != null) ritual.putUUID("Player", covenant.player());
            ritual.putFloat("Yaw", covenant.yaw());
            tag.put("Covenant", ritual);
        }
        if (sigil != null) {
            var socket = new CompoundTag();
            socket.putUUID("Id", sigil.id());
            socket.putUUID("Depositor", sigil.depositor());
            socket.put("Item", sigil.stack().save(registries));
            socket.putString("Stage", sigil.stage().name());
            socket.putLong("Start", sigil.start());
            if (sigil.activator() != null) socket.putUUID("Activator", sigil.activator());
            socket.putFloat("Yaw", sigil.yaw());
            tag.put("SigilSocket", socket);
        }
        var list=new ListTag();versions.forEach((key,version)->{var entry=new CompoundTag();entry.putLong("Chunk",key);entry.putInt("Version",version);list.add(entry);});
        tag.put("Chunks",list);return tag;
    }
}
