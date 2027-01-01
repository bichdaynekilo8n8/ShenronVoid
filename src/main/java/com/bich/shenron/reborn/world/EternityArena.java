package com.bich.shenron.reborn.world;

import com.bich.shenron.world.ChunkAvailability;
import com.bich.shenron.reborn.BEDConfig;
import com.bich.shenron.reborn.monster.BEDAttachments;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.boss.enderdragon.EndCrystal;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.IronBarsBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.feature.SpikeFeature;
import net.minecraft.world.level.levelgen.feature.SpikeFeature.EndSpike;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.*;

/** One End encounter owns the writes, the Crystal slots and the bounded construction tickets. */
public final class EternityArena extends SavedData {
    static final String DATA_ID = "shenronvoid_eternity_arena";
    private static final Factory<EternityArena> FACTORY = new Factory<>(EternityArena::new, EternityArena::load, null);
    private static final TicketType<UUID> BUILD = TicketType.create("eternity_construction", UUID::compareTo, 60);
    private static final BlockState AIR = Blocks.AIR.defaultBlockState(), STONE = Blocks.END_STONE.defaultBlockState();
    private static final int BUDGET = 1100, TICKETS = 4, ALL = (1 << EternityArenaLayout.COUNT) - 1;
    private static final int WRITE = net.minecraft.world.level.block.Block.UPDATE_CLIENTS
            | net.minecraft.world.level.block.Block.UPDATE_KNOWN_SHAPE;
    private static final String OWNER = "ShenronEternityEncounter", SLOT = "ShenronEternitySlot", RESTORE = "ShenronEternityRestored";

    public enum Result { WAITING, READY, FAILED }
    private enum Stage {
        RETIRE(120), ISLAND(124), SPIRES(200), CROWNS(264), CRYSTALS(280);
        final int gate;
        Stage(int gate) { this.gate = gate; }
    }
    private record BlockEdit(BlockState before, BlockState after) {}
    private record Placement(BlockPos pos, BlockState state, BlockState retired, boolean required) {}
    private record Batch(ChunkPos chunk, List<Placement> placements) {}
    private record TerrainWrite(ServerLevel level, BlockPos pos, BlockState state) {}
    private static final ThreadLocal<TerrainWrite> INTERNAL_WRITE = new ThreadLocal<>();
    private static final ThreadLocal<ServerLevel> VANILLA_FINISH = new ThreadLocal<>();

    private volatile EternityArenaLayout layout;
    private final Map<Long, BlockEdit> journal = new LinkedHashMap<>();
    private final Set<ChunkPos> tickets = new HashSet<>();
    private List<Batch> work = List.of();
    private Stage planned;
    private Batch floorBatch;
    private int stage, batch, cursor, oldCrystals, initialized, living, restored;
    private long recoveryAt;
    private int pendingRestore;
    private boolean committed, failed, rollingBack, decorated, shards, altar, legacySlots;
    private List<Map.Entry<Long, BlockEdit>> reverse;
    private int reverseAt, removeAt, returnAt;
    private String obstruction = "";

    public static EternityArena get(ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(FACTORY, DATA_ID);
    }

    public static EternityArenaLayout layout(ServerLevel level) { return get(level).layout; }

    public static boolean protectedAt(ServerLevel level, BlockPos pos) {
        if (level.dimension() != net.minecraft.world.level.Level.END) return false;
        var layout = layout(level);
        return layout != null && layout.contains(pos);
    }

    public static boolean allowWrite(ServerLevel level, BlockPos pos, BlockState state) {
        var write = INTERNAL_WRITE.get();
        return VANILLA_FINISH.get() == level
                || write != null && write.level() == level && write.pos().equals(pos) && write.state() == state
                || !protectedAt(level, pos);
    }

    public static void finishDragonFight(ServerLevel level, UUID dragon, Runnable vanillaFinish) {
        var layout = layout(level);
        if (layout == null || !layout.dragon().equals(dragon)) {
            vanillaFinish.run();
            return;
        }
        var previous = VANILLA_FINISH.get();
        VANILLA_FINISH.set(level);
        try {
            vanillaFinish.run();
        } finally {
            if (previous == null) VANILLA_FINISH.remove();
            else VANILLA_FINISH.set(previous);
        }
    }

    private static boolean write(ServerLevel level, BlockPos pos, BlockState state, int flags) {
        var previous = INTERNAL_WRITE.get();
        INTERNAL_WRITE.set(new TerrainWrite(level, pos, state));
        try {
            return level.setBlock(pos, state, flags);
        } finally {
            if (previous == null) INTERNAL_WRITE.remove();
            else INTERNAL_WRITE.set(previous);
        }
    }
    public boolean committed() { return committed && !rollingBack; }
    public boolean belongs(UUID encounter) { return layout != null && layout.encounter().equals(encounter); }
    public String obstruction() { return obstruction; }
    public double progress() {
        if (committed) return 1;
        return (stage + (work.isEmpty() ? 0 : Math.min(1, (double)batch / work.size()))) / Stage.values().length;
    }

    public Result form(ServerLevel level, UUID encounter, UUID dragon, BlockPos podium, int arenaRadius,
                       double requestedTowerRadius, int beat, boolean migrating, boolean usedPhaseThree) {
        if (layout == null) {
            if (podium.getY() < level.getMinBuildHeight() + 18) return Result.FAILED;
            var border = level.getWorldBorder();
            double space = Math.min(Math.min(podium.getX() - border.getMinX(), border.getMaxX() - podium.getX()),
                    Math.min(podium.getZ() - border.getMinZ(), border.getMaxZ() - podium.getZ()));
            try {
                layout = EternityArenaLayout.create(encounter, dragon, podium, arenaRadius, space, requestedTowerRadius,
                        level.getMaxBuildHeight(), SpikeFeature.getSpikesForLevel(level));
            } catch (IllegalArgumentException invalid) {
                obstruction = invalid.getMessage();
                return Result.FAILED;
            }
            decorated = BEDConfig.on(BEDConfig.ISLAND_TOWERS);
            shards = BEDConfig.on(BEDConfig.ISLAND_SHARDS);
            altar = BEDConfig.on(BEDConfig.ISLAND_ALTAR);
            legacySlots = migrating;
            if (migrating && usedPhaseThree) restored = ALL;
            checkpoint(level);
        }
        if (!belongs(encounter) || rollingBack || failed) {
            if (obstruction.isEmpty()) obstruction = "Another Eternity construction or rollback owns this dimension";
            return Result.FAILED;
        }
        if (committed) return Result.READY;
        var phase = Stage.values()[stage];
        if (beat < phase.gate) return Result.WAITING;
        if (phase == Stage.CRYSTALS) {
            if (!placeCrystals(level)) return failed ? Result.FAILED : Result.WAITING;
            committed = true;
            release(level);
            level.getChunkSource().save(true);
            checkpoint(level);
            return Result.READY;
        }
        if (planned != phase) {
            planned = phase;
            work = plan(phase, level);
            batch = cursor = 0;
        }
        if (run(level, phase)) {
            release(level);
            work = List.of();
            planned = null;
            floorBatch = null;
            stage++;
            setDirty();
        }
        return failed ? Result.FAILED : Result.WAITING;
    }

    private List<Batch> plan(Stage phase, ServerLevel level) {
        var edits = new LinkedHashMap<BlockPos, Placement>();
        switch (phase) {
            case RETIRE -> {
                for (EndSpike old : SpikeFeature.getSpikesForLevel(level)) {
                    int floor = Math.max(level.getMinBuildHeight() + 2,
                            Math.min(layout.podium().getY() + 1, old.getHeight() - 24));
                    int r = old.getRadius();
                    for (int x = -r; x <= r; x++) for (int z = -r; z <= r; z++) {
                        if (x * x + z * z > r * r + 1) continue;
                        for (int y = floor; y < old.getHeight(); y++)
                            retire(edits, new BlockPos(old.getCenterX() + x, y, old.getCenterZ() + z), Blocks.OBSIDIAN.defaultBlockState());
                    }
                    for (var e : IslandTowers.shape(old, floor, true).entrySet()) {
                        if (e.getKey().getY() >= floor) retire(edits, e.getKey(), e.getValue());
                    }
                    cap(old).forEach((p, state) -> retire(edits, p, state));
                    retire(edits, new BlockPos(old.getCenterX(), old.getHeight() + 1, old.getCenterZ()), Blocks.FIRE.defaultBlockState());
                }
            }
            case ISLAND -> {
                if (layout.continuousFloor()) {
                    int r = layout.radius();
                    int x = layout.podium().getX(), z = layout.podium().getZ();
                    return ChunkPos.rangeClosed(new ChunkPos((x - r) >> 4, (z - r) >> 4),
                                    new ChunkPos((x + r) >> 4, (z + r) >> 4))
                            .filter(this::intersectsFloor).map(chunk -> new Batch(chunk, List.of())).toList();
                }
                for (var tower : layout.towers()) legacyFoundation(edits, tower);
            }
            case SPIRES, CROWNS -> {
                for (var tower : layout.towers()) {
                    EndSpike spike = tower.spike();
                    var blocks = decorated ? IslandTowers.shape(spike, tower.footing(),
                            shards && layout.towerRadius() >= 89, layout.continuousFloor()) : plain(tower);
                    int divide = spike.getHeight() - 4;
                    for (var e : blocks.entrySet()) {
                        BlockPos p = e.getKey();
                        if ((p.getY() < divide) == (phase == Stage.SPIRES)) {
                            boolean core = p.getX() == spike.getCenterX() && p.getZ() == spike.getCenterZ()
                                    && p.getY() >= tower.footing();
                            put(edits, p, e.getValue(), core);
                        }
                    }
                    if (phase == Stage.CROWNS) {
                        cap(spike).forEach((pos, state) -> put(edits, pos, state, true));
                        if (layout.continuousFloor())
                            EternityArenaLayout.approach(spike, tower.footing()).forEach((pos, state) -> put(edits, pos, state, true));
                    }
                }
                if (phase == Stage.CROWNS && altar)
                    IslandAltar.shape(layout.podium(), layout.spikes()).forEach((pos, state) -> put(edits, pos, state, false));
            }
            default -> throw new IllegalStateException("Crystal creation has its own lifecycle");
        }
        var byChunk = new LinkedHashMap<ChunkPos, List<Placement>>();
        for (Placement e : edits.values()) {
            if (layout.continuousFloor() && !layout.contains(e.pos())) continue;
            byChunk.computeIfAbsent(new ChunkPos(e.pos()), p -> new ArrayList<>()).add(e);
        }
        // Include the center chunk even when a particular tower contains no removable geometry.
        if (phase == Stage.RETIRE) for (var spike : SpikeFeature.getSpikesForLevel(level)) {
            if (layout.continuousFloor() && !layout.contains(spike.getCenterX() + .5, spike.getCenterZ() + .5)) continue;
            byChunk.computeIfAbsent(new ChunkPos(spike.getCenterX() >> 4, spike.getCenterZ() >> 4), p -> new ArrayList<>());
        }
        return byChunk.entrySet().stream().map(e -> new Batch(e.getKey(), e.getValue())).toList();
    }

    private boolean intersectsFloor(ChunkPos chunk) {
        int x = Math.clamp(layout.podium().getX(), chunk.getMinBlockX(), chunk.getMaxBlockX());
        int z = Math.clamp(layout.podium().getZ(), chunk.getMinBlockZ(), chunk.getMaxBlockZ());
        return layout.contains(x + .5, z + .5);
    }

    private Batch floor(ChunkPos chunk) {
        var cells = new ArrayList<Placement>(768);
        int y = layout.floorY();
        for (int x = chunk.getMinBlockX(); x <= chunk.getMaxBlockX(); x++) {
            for (int z = chunk.getMinBlockZ(); z <= chunk.getMaxBlockZ(); z++) {
                if (!layout.contains(x + .5, z + .5)) continue;
                for (int depth = 2; depth >= 0; depth--)
                    cells.add(new Placement(new BlockPos(x, y - depth, z), STONE, null, depth == 0));
            }
        }
        return new Batch(chunk, cells);
    }

    private void legacyFoundation(Map<BlockPos, Placement> edits, EternityArenaLayout.Tower tower) {
        int cx = tower.crystal().getX(), cz = tower.crystal().getZ();
        int rad = Math.round(Math.min(19, (float)layout.towerRadius() * .19F));
        double az = EternityArenaLayout.angle(tower.index());
        for (int dx = -rad; dx <= rad; dx++) for (int dz = -rad; dz <= rad; dz++) {
            double d = Math.hypot(dx, dz);
            double edge = rad + .85 * Math.sin(dx * .49 + dz * .31) + .9 * Math.cos(dz * .52);
            if (d > edge) continue;
            int depth = 2 + (int)(11 * Math.pow(Math.max(0, 1 - d / edge), .65));
            for (int dy = 0; dy <= depth; dy++)
                put(edits, new BlockPos(cx + dx, tower.footing() - dy, cz + dz), STONE, false);
        }
        // A continuous traversable rib joins the central island to each outlying foundation.
        for (int r = 12; r < layout.towerRadius() + rad - 1; r++) {
            int x = layout.podium().getX() + (int)Math.round(Math.cos(az) * r);
            int z = layout.podium().getZ() + (int)Math.round(Math.sin(az) * r);
            for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) {
                put(edits, new BlockPos(x + dx, tower.footing(), z + dz), STONE, false);
                if (dx == 0 || dz == 0) put(edits, new BlockPos(x + dx, tower.footing() - 1, z + dz), STONE, false);
            }
            if (r % 7 == 0) for (int depth = 2; depth <= 5; depth++)
                put(edits, new BlockPos(x, tower.footing() - depth, z), STONE, false);
        }
    }

    private static Map<BlockPos, BlockState> plain(EternityArenaLayout.Tower tower) {
        var blocks = new LinkedHashMap<BlockPos, BlockState>();
        var s = tower.spike();
        for (int x = -s.getRadius(); x <= s.getRadius(); x++) for (int z = -s.getRadius(); z <= s.getRadius(); z++)
            if (x * x + z * z <= s.getRadius() * s.getRadius() + 1)
                for (int y = tower.footing(); y < s.getHeight(); y++)
                    blocks.put(new BlockPos(s.getCenterX() + x, y, s.getCenterZ() + z), Blocks.OBSIDIAN.defaultBlockState());
        return blocks;
    }

    public static Map<BlockPos, BlockState> cap(EndSpike spike) {
        var result = new LinkedHashMap<BlockPos, BlockState>();
        int x = spike.getCenterX(), y = spike.getHeight(), z = spike.getCenterZ();
        result.put(new BlockPos(x, y, z), Blocks.BEDROCK.defaultBlockState());
        if (!spike.isGuarded()) return result;
        var bars = Blocks.IRON_BARS.defaultBlockState();
        for (int dx = -2; dx <= 2; dx++) for (int dz = -2; dz <= 2; dz++) for (int dy = 0; dy <= 3; dy++) {
            boolean roof = dy == 3;
            if (Math.abs(dx) != 2 && Math.abs(dz) != 2 && !roof) continue;
            boolean xEdge = Math.abs(dx) == 2 || roof, zEdge = Math.abs(dz) == 2 || roof;
            result.put(new BlockPos(x + dx, y + dy, z + dz), bars.setValue(IronBarsBlock.NORTH, xEdge && dz != -2)
                    .setValue(IronBarsBlock.SOUTH, xEdge && dz != 2).setValue(IronBarsBlock.WEST, zEdge && dx != -2)
                    .setValue(IronBarsBlock.EAST, zEdge && dx != 2));
        }
        return result;
    }

    private static void put(Map<BlockPos, Placement> edits, BlockPos pos, BlockState state, boolean required) {
        edits.put(pos, new Placement(pos, state, null, required));
    }

    private static void retire(Map<BlockPos, Placement> edits, BlockPos pos, BlockState expected) {
        edits.put(pos, new Placement(pos, AIR, expected, false));
    }

    private boolean run(ServerLevel level, Stage phase) {
        var upcoming = new LinkedHashSet<ChunkPos>();
        for (int i = batch; i < Math.min(work.size(), batch + TICKETS); i++) upcoming.add(work.get(i).chunk());
        retain(level, upcoming);
        int budget = BUDGET;
        var changes = new ArrayList<Placement>(budget);
        while (batch < work.size() && budget > 0) {
            var next = work.get(batch);
            if (!loaded(level, next.chunk())) break;
            if (phase == Stage.ISLAND && layout.continuousFloor()) {
                if (floorBatch == null || !floorBatch.chunk().equals(next.chunk())) floorBatch = floor(next.chunk());
                next = floorBatch;
            }
            if (phase == Stage.RETIRE && cursor == 0) removeOldCrystals(level, next.chunk());
            var bodies = phase == Stage.RETIRE ? List.<AABB>of() : occupied(level, next.chunk());
            int limit = Math.min(next.placements().size(), cursor + budget);
            int end = cursor;
            for (; end < limit; end++) {
                var entry = next.placements().get(end);
                if (!entry.state().isAir() && intersects(bodies, entry.pos()) && level.isEmptyBlock(entry.pos())) {
                    if (entry.required()) break;
                    continue;
                }
                if (record(level, phase, entry)) changes.add(entry);
                if (failed) return false;
            }
            budget -= end - cursor;
            cursor = end;
            if (cursor < next.placements().size()) break;
            batch++;
            cursor = 0;
        }
        // Share one before-image checkpoint across the tick's loaded chunks.
        if (!changes.isEmpty()) {
            checkpoint(level);
            for (var e : changes) {
                if (!write(level, e.pos(), e.state(), WRITE) && e.required() && level.getBlockState(e.pos()) != e.state()) {
                    blocked(e.pos(), level.getBlockState(e.pos()));
                    return false;
                }
            }
        }
        return batch == work.size();
    }

    private List<AABB> occupied(ServerLevel level, ChunkPos chunk) {
        var region = new AABB(chunk.getMinBlockX(), level.getMinBuildHeight(), chunk.getMinBlockZ(),
                chunk.getMaxBlockX() + 1, level.getMaxBuildHeight(), chunk.getMaxBlockZ() + 1);
        var bodies = new ArrayList<AABB>();
        for (var player : level.getEntitiesOfClass(net.minecraft.server.level.ServerPlayer.class, region,
                p -> p.isAlive() && !p.isSpectator())) bodies.add(player.getBoundingBox().inflate(.1));
        if (level.getEntity(layout.dragon()) instanceof net.minecraft.world.entity.boss.enderdragon.EnderDragon dragon) {
            for (var part : dragon.getSubEntities()) if (part.getBoundingBox().intersects(region)) bodies.add(part.getBoundingBox());
        }
        return bodies;
    }

    private static boolean intersects(List<AABB> boxes, BlockPos pos) {
        if (boxes.isEmpty()) return false;
        var block = new AABB(pos);
        for (var box : boxes) if (box.intersects(block)) return true;
        return false;
    }

    private boolean record(ServerLevel level, Stage phase, Placement e) {
        BlockPos pos = e.pos();
        BlockState before = level.getBlockState(pos);
        if (before == e.state()) return false;
        long key = pos.asLong();
        var prior = journal.get(key);
        // On replay an earlier stage never replaces a later stage already on disk.
        if (prior != null && before == prior.after() && phase != Stage.CROWNS) return false;
        boolean natural = before.isAir() || before.is(Blocks.END_STONE) || before.is(Blocks.FIRE);
        boolean permitted = switch (phase) {
            case RETIRE -> before.is(e.retired().getBlock()) || before.is(Blocks.OBSIDIAN)
                    && !e.retired().is(Blocks.BEDROCK) && !e.retired().is(Blocks.IRON_BARS) && !e.retired().is(Blocks.FIRE);
            case ISLAND -> before.isAir();
            case SPIRES -> natural;
            case CROWNS -> natural || prior != null && prior.after() == before;
            default -> false;
        };
        if (phase == Stage.ISLAND && layout.continuousFloor() && !before.isAir()
                && before.isFaceSturdy(level, pos, net.minecraft.core.Direction.UP)) return false;
        if (level.isOutsideBuildHeight(pos) || level.getBlockEntity(pos) != null || !permitted
                || !level.getWorldBorder().isWithinBounds(pos) || before.is(Blocks.END_PORTAL) || before.is(Blocks.END_GATEWAY)) {
            if (e.required() && (prior == null || before != prior.after())) blocked(pos, before);
            return false;
        }
        if (prior != null && before != prior.after() && before != prior.before()) {
            if (e.required()) blocked(pos, before);
            return false;
        }
        journal.put(key, new BlockEdit(prior == null ? before : prior.before(), e.state()));
        return true;
    }

    private void blocked(BlockPos pos, BlockState state) {
        failed = true;
        obstruction = "Blocked at " + pos.toShortString() + " by " + state.getBlock();
    }

    private void removeOldCrystals(ServerLevel level, ChunkPos chunk) {
        var old = EternityArenaLayout.order(SpikeFeature.getSpikesForLevel(level));
        for (int i = 0; i < old.size(); i++) {
            var spike = old.get(i);
            if (layout.continuousFloor() && !layout.contains(spike.getCenterX() + .5, spike.getCenterZ() + .5)) continue;
            var pos = new BlockPos(spike.getCenterX(), spike.getHeight() + 1, spike.getCenterZ());
            if (!chunk.equals(new ChunkPos(pos))) continue;
            for (EndCrystal entity : crystals(level, pos)) {
                if (!entity.showsBottom() || entity.getPersistentData().hasUUID(OWNER)) continue;
                oldCrystals |= 1 << i;
                checkpoint(level);
                entity.discard();
            }
        }
    }

    private boolean placeCrystals(ServerLevel level) {
        if (legacySlots) initialized |= ALL & ~oldCrystals;
        var chunks = new LinkedHashSet<ChunkPos>();
        for (var tower : layout.towers()) if ((initialized & 1 << tower.index()) == 0 && chunks.size() < TICKETS)
            chunks.add(new ChunkPos(tower.crystal()));
        retain(level, chunks);
        for (var tower : layout.towers()) {
            int mask = 1 << tower.index();
            if ((initialized & mask) != 0 || !chunks.contains(new ChunkPos(tower.crystal()))
                    || !loaded(level, new ChunkPos(tower.crystal()))) continue;
            if (!spawn(level, tower, false)) return false;
            initialized |= mask;
            living |= mask;
            setDirty();
        }
        return initialized == ALL;
    }

    private boolean spawn(ServerLevel level, EternityArenaLayout.Tower tower, boolean replacing) {
        var pos = tower.crystal();
        for (EndCrystal c : crystals(level, pos)) {
            if (isOwned(c) && c.getPersistentData().getInt(SLOT) == tower.index()) return true;
            // Player Crystals are neither converted nor displaced.
            if (!replacing) blocked(pos, level.getBlockState(pos));
            return false;
        }
        if (!level.getBlockState(pos.below()).is(Blocks.BEDROCK) || !level.getBlockState(pos).isAir()
                && !level.getBlockState(pos).is(Blocks.FIRE)) {
            if (!replacing) blocked(pos, level.getBlockState(pos.below()));
            return false;
        }
        if (!level.getEntitiesOfClass(net.minecraft.world.entity.LivingEntity.class,
                new AABB(pos).inflate(.55, 1, .55), net.minecraft.world.entity.LivingEntity::isAlive).isEmpty()) return false;
        var crystal = EntityType.END_CRYSTAL.create(level);
        if (crystal == null) return false;
        crystal.moveTo(pos.getX() + .5, pos.getY(), pos.getZ() + .5, 0, 0);
        var tag = crystal.getPersistentData();
        tag.putUUID(OWNER, layout.encounter());
        tag.putInt(SLOT, tower.index());
        tag.putBoolean(RESTORE, replacing);
        if (altar) crystal.setData(BEDAttachments.CHAIN_ANCHOR, IslandAltar.anchor(layout.podium(), tower.spike()).asLong());
        if (level.isEmptyBlock(pos)) {
            var fire = net.minecraft.world.level.block.BaseFireBlock.getState(level, pos);
            if (!journal.containsKey(pos.asLong())) journal.put(pos.asLong(), new BlockEdit(AIR, fire));
            checkpoint(level);
            write(level, pos, fire, WRITE);
        }
        return level.addFreshEntity(crystal);
    }

    private static List<EndCrystal> crystals(ServerLevel level, BlockPos pos) {
        Vec3 center = Vec3.atBottomCenterOf(pos);
        return level.getEntitiesOfClass(EndCrystal.class, new AABB(pos).inflate(.5, 1, .5),
                c -> !c.isRemoved() && c.position().distanceToSqr(center) < .7);
    }

    public boolean isOwned(EndCrystal crystal) {
        var tag = crystal.getPersistentData();
        int slot = tag.getInt(SLOT);
        return layout != null && tag.hasUUID(OWNER) && layout.encounter().equals(tag.getUUID(OWNER))
                && slot >= 0 && slot < EternityArenaLayout.COUNT
                && crystal.position().distanceToSqr(Vec3.atBottomCenterOf(layout.towers().get(slot).crystal())) < .7;
    }

    public int alive() { return Integer.bitCount(living); }

    public List<EndCrystal> loadedCrystals(ServerLevel level) {
        if (!committed()) return List.of();
        var result = new ArrayList<EndCrystal>(EternityArenaLayout.COUNT);
        for (var tower : layout.towers()) {
            if ((living & 1 << tower.index()) == 0 || !ChunkAvailability.hasChunk(level, tower.crystal())) continue;
            for (var crystal : crystals(level, tower.crystal())) if (isOwned(crystal)) result.add(crystal);
        }
        return result;
    }

    public void reconcileCrystals(ServerLevel level) {
        if (!committed() || level.getGameTime() % 40 != 0) return;
        int before = living;
        for (var tower : layout.towers()) {
            int bit = 1 << tower.index();
            if ((living & bit) != 0 && loaded(level, new ChunkPos(tower.crystal()))
                    && crystals(level, tower.crystal()).stream().noneMatch(this::isOwned)) living &= ~bit;
        }
        if (before != living) setDirty();
    }

    public void destroyed(ServerLevel level, EndCrystal crystal) {
        if (!isOwned(crystal)) return;
        int bit = 1 << crystal.getPersistentData().getInt(SLOT);
        living &= ~bit;
        if (!committed) initialized &= ~bit;
        if (crystal.getPersistentData().getBoolean(RESTORE)) {
            restored |= bit;
            pendingRestore &= ~bit;
        }
        checkpoint(level);
    }

    public List<EndSpike> startRestoration(ServerLevel level) {
        if (!committed()) return List.of();
        pendingRestore = ALL & ~living & ~restored;
        recoveryAt = level.getGameTime() + 280;
        checkpoint(level);
        return pending(level);
    }

    public List<EndSpike> pending(ServerLevel level) {
        if (!committed() || level.getGameTime() >= recoveryAt) return List.of();
        return layout.towers().stream().filter(t -> (pendingRestore & 1 << t.index()) != 0).map(EternityArenaLayout.Tower::spike).toList();
    }

    public long restoreUntil() { return recoveryAt; }

    public boolean restore(ServerLevel level, EndSpike spike) {
        var t = layout == null ? null : layout.tower(spike);
        if (t == null) return true;
        int bit = 1 << t.index();
        if (!committed() || (pendingRestore & bit) == 0 || (restored & bit) != 0 || level.getGameTime() >= recoveryAt) return true;
        if (!loaded(level, new ChunkPos(t.crystal()))) return false;
        living |= bit;
        if (!spawn(level, t, true)) { living &= ~bit; return false; }
        for (var entry : cap(t.spike()).entrySet()) {
            var pos = entry.getKey();
            var previous = journal.get(pos.asLong());
            if (entry.getValue().is(Blocks.IRON_BARS) && previous != null && previous.after() == entry.getValue()
                    && ChunkAvailability.hasChunk(level, pos) && level.isEmptyBlock(pos)) write(level, pos, entry.getValue(), WRITE);
        }
        restored |= bit;
        living |= bit;
        pendingRestore &= ~bit;
        checkpoint(level);
        return true;
    }

    public void joined(ServerLevel level, EndCrystal crystal) {
        if (!crystal.getPersistentData().hasUUID(OWNER)) return;
        if (!isOwned(crystal) || rollingBack) { crystal.discard(); return; }
        var tower = layout.towers().get(crystal.getPersistentData().getInt(SLOT));
        int bit = 1 << tower.index();
        if (committed && (initialized & bit) != 0 && (living & bit) == 0) { crystal.discard(); return; }
        var existing = crystals(level, tower.crystal());
        if (existing.stream().anyMatch(c -> c != crystal && isOwned(c))) { crystal.discard(); return; }
        initialized |= bit;
        living |= bit;
        if (crystal.getPersistentData().getBoolean(RESTORE)) {
            restored |= bit;
            pendingRestore &= ~bit;
        }
        setDirty();
    }

    public boolean rollback(ServerLevel level, UUID encounter, boolean won) {
        if (!belongs(encounter)) return true;
        if (!rollingBack) {
            rollingBack = true;
            release(level);
            checkpoint(level);
        }
        if (removeAt < layout.towers().size()) {
            var tower = layout.towers().get(removeAt);
            var chunk = new ChunkPos(tower.crystal());
            retain(level, Set.of(chunk));
            if (!loaded(level, chunk)) return false;
            for (var c : crystals(level, tower.crystal())) if (isOwned(c)) c.discard();
            removeAt++;
            return false;
        }
        if (reverse == null) {
            reverse = new ArrayList<>(journal.entrySet());
            reverse.sort(Comparator.comparingLong(entry -> new ChunkPos(BlockPos.of(entry.getKey())).toLong()));
        }
        if (reverseAt < reverse.size()) {
            var chunk = new ChunkPos(BlockPos.of(reverse.get(reverseAt).getKey()));
            retain(level, Set.of(chunk));
            if (!loaded(level, chunk)) return false;
            for (int i = 0; i < BUDGET && reverseAt < reverse.size(); i++) {
                var entry = reverse.get(reverseAt);
                var pos = BlockPos.of(entry.getKey());
                if (!chunk.equals(new ChunkPos(pos))) break;
                var edit = entry.getValue();
                if (rollbackMatches(level.getBlockState(pos), edit.after(),
                        level.getBlockEntity(pos) != null)) write(level, pos, edit.before(), WRITE);
                reverseAt++;
            }
            return false;
        }
        var old = EternityArenaLayout.order(SpikeFeature.getSpikesForLevel(level));
        while (!won && returnAt < old.size()) {
            int i = returnAt;
            if ((oldCrystals & 1 << i) == 0) { returnAt++; continue; }
            var spike = old.get(i);
            var pos = new BlockPos(spike.getCenterX(), spike.getHeight() + 1, spike.getCenterZ());
            var chunk = new ChunkPos(pos);
            retain(level, Set.of(chunk));
            if (!loaded(level, chunk)) return false;
            if (level.getBlockState(pos.below()).is(Blocks.BEDROCK) && crystals(level, pos).isEmpty()) {
                var crystal = EntityType.END_CRYSTAL.create(level);
                if (crystal != null) {
                    crystal.moveTo(pos.getX() + .5, pos.getY(), pos.getZ() + .5, 0, 0);
                    level.addFreshEntity(crystal);
                }
            }
            returnAt++;
            return false;
        }
        level.getChunkSource().save(true);
        release(level);
        layout = null;
        journal.clear();
        reverse = null;
        work = List.of();
        planned = null;
        floorBatch = null;
        stage = batch = cursor = oldCrystals = initialized = living = restored = pendingRestore = removeAt = returnAt = reverseAt = 0;
        recoveryAt = 0;
        committed = failed = rollingBack = legacySlots = false;
        obstruction = "";
        checkpoint(level);
        return true;
    }

    static boolean rollbackMatches(BlockState current, BlockState installed, boolean hasBlockEntity) {
        return !hasBlockEntity && (current == installed
                || current.is(installed.getBlock()) && (installed.is(Blocks.IRON_BARS) || installed.is(Blocks.FIRE)));
    }

    private static boolean loaded(ServerLevel level, ChunkPos chunk) {
        return level.getChunkSource().getChunkNow(chunk.x, chunk.z) != null && level.areEntitiesLoaded(chunk.toLong());
    }

    private void retain(ServerLevel level, Set<ChunkPos> upcoming) {
        tickets.removeIf(chunk -> {
            if (upcoming.contains(chunk)) return false;
            level.getChunkSource().removeRegionTicket(BUILD, chunk, 2, layout.encounter());
            return true;
        });
        for (var chunk : upcoming) {
            level.getChunkSource().addRegionTicket(BUILD, chunk, 2, layout.encounter());
            tickets.add(chunk);
        }
    }

    private void release(ServerLevel level) { retain(level, Set.of()); }
    private void checkpoint(ServerLevel level) { setDirty(); level.getDataStorage().save(); }

    @Override public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        if (layout == null) return tag;
        tag.put("Layout", layout.save());
        tag.putBoolean("Committed", committed);
        tag.putBoolean("Rollback", rollingBack);
        tag.putBoolean("Failed", failed);
        tag.putBoolean("Decorated", decorated);
        tag.putBoolean("Shards", shards);
        tag.putBoolean("Altar", altar);
        tag.putBoolean("LegacySlots", legacySlots);
        tag.putIntArray("Crystals", new int[]{oldCrystals, initialized, living, restored, pendingRestore});
        tag.putLong("RestoreUntil", recoveryAt);
        var ids = new LinkedHashMap<BlockState, Integer>();
        long[] positions = new long[journal.size()];
        int[] states = new int[journal.size() * 2];
        int index = 0;
        for (var entry : journal.entrySet()) {
            positions[index] = entry.getKey();
            states[index * 2] = ids.computeIfAbsent(entry.getValue().before(), state -> ids.size());
            states[index * 2 + 1] = ids.computeIfAbsent(entry.getValue().after(), state -> ids.size());
            index++;
        }
        var palette = new ListTag();
        ids.keySet().forEach(state -> palette.add(NbtUtils.writeBlockState(state)));
        tag.put("Palette", palette);
        tag.putLongArray("Positions", positions);
        tag.putIntArray("States", states);
        return tag;
    }

    static EternityArena load(CompoundTag tag, HolderLookup.Provider registries) {
        var arena = new EternityArena();
        if (!tag.contains("Layout")) return arena;
        arena.layout = EternityArenaLayout.load(tag.getCompound("Layout"));
        arena.committed = tag.getBoolean("Committed");
        arena.rollingBack = tag.getBoolean("Rollback");
        arena.failed = tag.getBoolean("Failed");
        arena.decorated = tag.getBoolean("Decorated");
        arena.shards = tag.getBoolean("Shards");
        arena.altar = tag.getBoolean("Altar");
        arena.legacySlots = tag.getBoolean("LegacySlots");
        int[] c = tag.getIntArray("Crystals");
        if (c.length == 5) {
            arena.oldCrystals = c[0]; arena.initialized = c[1]; arena.living = c[2]; arena.restored = c[3]; arena.pendingRestore = c[4];
        }
        if (!arena.committed && !arena.rollingBack) { arena.initialized = 0; arena.living = 0; }
        arena.recoveryAt = tag.getLong("RestoreUntil");
        var palette = new ArrayList<BlockState>();
        var blocks = registries.lookupOrThrow(Registries.BLOCK);
        for (Tag row : tag.getList("Palette", Tag.TAG_COMPOUND)) palette.add(NbtUtils.readBlockState(blocks, (CompoundTag)row));
        long[] positions = tag.getLongArray("Positions");
        int[] states = tag.getIntArray("States");
        if (states.length == positions.length * 2) for (int i = 0; i < positions.length; i++) {
            int before = states[2 * i], after = states[2 * i + 1];
            if (before >= 0 && before < palette.size() && after >= 0 && after < palette.size())
                arena.journal.put(positions[i], new BlockEdit(palette.get(before), palette.get(after)));
        }
        return arena;
    }
}
