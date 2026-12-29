package com.bich.shenron.world.altar;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.Comparator;
import java.util.HashMap;
import java.util.Map;
import java.util.PriorityQueue;

final class AltarRepairData extends SavedData {
    static final String FILE_NAME = "shenronvoid_altar_repairs";
    static final int MAX_ACTIVE = 1024;
    static final int MAX_PER_DEADLINE = 48;
    private static final Factory<AltarRepairData> FACTORY = new Factory<>(AltarRepairData::new, AltarRepairData::load);
    private static final Comparator<Work> ORDER = Comparator.comparingLong(Work::tick).thenComparingLong(work -> work.repair.pos.asLong());
    final PriorityQueue<Work> deadlines = new PriorityQueue<>(ORDER);
    final PriorityQueue<Work> retries = new PriorityQueue<>(ORDER);
    final PriorityQueue<Work> effects = new PriorityQueue<>(ORDER);
    private final Map<BlockPos, Repair> pending = new HashMap<>();
    private final Map<Long, Integer> reserved = new HashMap<>();

    record Repair(BlockPos pos, BlockState state, CompoundTag blockEntity, long deadline) { }
    record Work(Repair repair, long tick) { }

    static AltarRepairData get(ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(FACTORY, FILE_NAME);
    }

    boolean contains(BlockPos pos) { return pending.containsKey(pos); }

    boolean canReserve(long deadline) {
        return pending.size() < MAX_ACTIVE && reserved.getOrDefault(deadline, 0) < MAX_PER_DEADLINE;
    }

    void reserve(Repair repair) {
        pending.put(repair.pos, repair);
        reserved.merge(repair.deadline, 1, Integer::sum);
    }

    void schedule(Repair repair) {
        deadlines.add(new Work(repair, repair.deadline));
        effects.add(new Work(repair, repair.deadline - 80));
        setDirty();
    }

    void finish(Repair repair) {
        pending.remove(repair.pos, repair);
        reserved.computeIfPresent(repair.deadline, (tick, count) -> count == 1 ? null : count - 1);
        setDirty();
    }

    boolean isPending(Repair repair) { return pending.get(repair.pos) == repair; }

    static AltarRepairData load(CompoundTag tag, HolderLookup.Provider registries) {
        var data = new AltarRepairData();
        var list = tag.getList("Repairs", Tag.TAG_COMPOUND);
        for (int i = 0; i < list.size(); i++) {
            var entry = list.getCompound(i);
            var pos = BlockPos.of(entry.getLong("Pos"));
            var state = NbtUtils.readBlockState(BuiltInRegistries.BLOCK.asLookup(), entry.getCompound("State"));
            if (state.isAir() || data.contains(pos)) continue;
            var entity = entry.contains("BlockEntity", Tag.TAG_COMPOUND) ? entry.getCompound("BlockEntity") : null;
            var repair = new Repair(pos, state, entity, entry.getLong("Deadline"));
            data.reserve(repair);
            data.deadlines.add(new Work(repair, repair.deadline));
            data.effects.add(new Work(repair, repair.deadline - 80));
        }
        return data;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        var list = new ListTag();
        for (var repair : pending.values()) {
            var entry = new CompoundTag();
            entry.putLong("Pos", repair.pos.asLong());
            entry.put("State", NbtUtils.writeBlockState(repair.state));
            if (repair.blockEntity != null) entry.put("BlockEntity", repair.blockEntity.copy());
            entry.putLong("Deadline", repair.deadline);
            list.add(entry);
        }
        tag.put("Repairs", list);
        return tag;
    }
}
