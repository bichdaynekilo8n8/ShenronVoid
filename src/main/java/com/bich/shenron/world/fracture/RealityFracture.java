package com.bich.shenron.world.fracture;

import com.bich.shenron.world.ChunkAvailability;
import com.bich.shenron.ShenronMod;
import com.bich.shenron.registry.ModItems;
import com.bich.shenron.registry.ModSounds;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.GlobalPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.entity.decoration.ItemFrame;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.dimension.end.EndDragonFight;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.common.util.TriState;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import net.neoforged.neoforge.event.entity.item.ItemTossEvent;
import net.neoforged.neoforge.event.entity.living.LivingDropsEvent;
import net.neoforged.neoforge.event.entity.player.ItemEntityPickupEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.tick.EntityTickEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.util.UUID;

import static com.bich.shenron.world.fracture.FractureData.Custody.*;

@EventBusSubscriber(modid = ShenronMod.MODID)
public final class RealityFracture {
    private static final int LOSS_GRACE = 100;
    private static final int OFFLINE_RECALL = 24_000;
    private static final String PICKUP_AT = "ShenronRelicPickupAt";

    private RealityFracture() { }

    public static void duringDeath(EnderDragon dragon) {
        if (!(dragon.level() instanceof ServerLevel end) || !end.dimension().equals(Level.END)
                || dragon.getType() != EntityType.ENDER_DRAGON || dragon.isRemoved()) return;
        EndDragonFight fight = end.getDragonFight();
        if (fight == null || !dragon.getUUID().equals(fight.getDragonUUID()) || fight.saveData().dragonKilled()) return;
        var data = FractureData.get(end.getServer());
        if (data.fractured) return;
        if (!dragon.getUUID().equals(data.dyingDragon)) {
            data.dyingDragon = dragon.getUUID();
            data.impactSite = null;
            data.setDirty();
        }
        if (data.impactSite == null && dragon.dragonDeathTime % 40 == 0) {
            var candidate = impactSite(end, fight);
            if (candidate != null) {
                data.impactSite = GlobalPos.of(Level.END, candidate);
                data.setDirty();
            }
        }
        if (dragon.dragonDeathTime == FractureTimeline.SKY - 1) {
            data.dragonEcho = dragon.position().add(0, 2.1, 0);
            data.dragonYaw = dragon.getYRot();
        }
    }

    public static void afterDeath(EnderDragon dragon) {
        if (!(dragon.level() instanceof ServerLevel end) || !end.dimension().equals(Level.END)
                || dragon.getType() != EntityType.ENDER_DRAGON || dragon.dragonDeathTime != FractureTimeline.SKY || !dragon.isRemoved()) return;
        EndDragonFight fight = end.getDragonFight();
        if (fight == null || !dragon.getUUID().equals(fight.getDragonUUID()) || !fight.saveData().dragonKilled()) return;
        var data = FractureData.get(end.getServer());
        if (data.fractured) {
            GuardiansOfReality.dragon(end, dragon, data);
            return;
        }
        if (!dragon.getUUID().equals(data.dyingDragon)) return;
        var resting = data.impactSite == null ? null : data.impactSite.pos();
        if (resting == null || !impactSafe(end, resting)) resting = impactSite(end, fight);
        data.dragonDefeated = data.fractured = true;
        data.dyingDragon = null;
        data.relicId = UUID.randomUUID();
        data.impactSite = resting == null ? null : GlobalPos.of(Level.END, resting);
        data.custody(PENDING, null, null, data.impactSite);
        data.fractureStarted = end.getGameTime();
        GuardiansOfReality.openingDragon(dragon, end, data);
        data.checkpoint(end.getServer());
        FracturePacket.broadcast(end.getServer(), data);
    }

    private static BlockPos impactSite(ServerLevel end, EndDragonFight fight) {
        if (fight == null) return null;
        var fountain = fight.saveData().exitPortalLocation().orElse(BlockPos.ZERO);
        for (int radius : new int[]{6, 7, 8, 9, 11, 15, 20, 25}) {
            for (int i = 0; i < 16; i++) {
                double angle = i * Math.TAU / 16;
                var column = fountain.offset((int) Math.round(radius * Math.cos(angle)), 0, (int) Math.round(radius * Math.sin(angle)));
                if (!ChunkAvailability.hasChunk(end, column)) continue;
                var pos = end.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, column);
                if (impactSafe(end, pos)) return pos;
            }
        }
        return null;
    }

    private static boolean impactSafe(ServerLevel level, BlockPos pos) {
        if (!ChunkAvailability.hasChunk(level, pos) || pos.getY() <= level.getMinBuildHeight() + 1 || pos.getY() + 5 >= level.getMaxBuildHeight()) return false;
        for (int x = -1; x <= 1; x++) for (int z = -1; z <= 1; z++) {
            var foot = pos.offset(x, 0, z);
            if (!ChunkAvailability.hasChunk(level, foot) || !level.getWorldBorder().isWithinBounds(foot)) return false;
            var floor = foot.below();
            var state = level.getBlockState(floor);
            if (!state.isFaceSturdy(level, floor, Direction.UP) || !state.getFluidState().isEmpty()
                    || state.is(Blocks.MAGMA_BLOCK)) return false;
            for (int y = 0; y < 4; y++) if (!level.getBlockState(foot.above(y)).isAir()) return false;
        }
        return true;
    }

    private static void tickCinematic(MinecraftServer server, FractureData data, long now) {
        if (data.fractureStarted < 0 || data.collected) return;
        var end = server.getLevel(Level.END);
        if (end == null) return;
        long age = now - data.fractureStarted;
        if (!data.celebrated && age >= FractureTimeline.VICTORY) {
            data.celebrated = true;
            for (UUID id : data.victors) FractureAdvancement.END_OF_AN_ERA.grant(server, data, id);
            data.victors.clear();
            data.setDirty();
        }
        if (age < FractureTimeline.CLAIM || data.custody != PENDING || now < data.nextAttempt
                || data.location != null && !data.location.dimension().equals(Level.END)) return;
        if (data.location != null && !ChunkAvailability.hasChunk(end, data.location.pos())) return;
        if (data.location == null || !impactSafe(end, data.location.pos())) {
            var replacement = impactSite(end, end.getDragonFight());
            if (replacement == null) {
                recover(server, data);
                data.checkpoint(server);
                return;
            }
            data.impactSite = GlobalPos.of(Level.END, replacement);
            data.observed(data.impactSite);
        }
        issue(end, data);
        if (data.custody == DROPPED) {
            data.checkpoint(server);
            FracturePacket.broadcast(server, data);
        }
    }

    public static boolean isRelic(ItemStack stack) { return stack.is(ModItems.SKYFRACTURE_RELIC.get()); }

    private static boolean authentic(FractureData data, ItemStack stack) {
        return isRelic(stack) && data.relicId != null && data.seal != null
                && data.relicId.equals(stack.get(RelicComponents.ID.get())) && data.seal.equals(stack.get(RelicComponents.SEAL.get()));
    }

    private static ItemStack seal(FractureData data, ItemStack stack) {
        if (data.returned) stack.remove(RelicComponents.VEILED.get());
        else stack.set(RelicComponents.VEILED.get(), true);
        stack.set(RelicComponents.ID.get(), data.relicId);
        stack.set(RelicComponents.SEAL.get(), data.seal);
        stack.set(RelicComponents.ENERGY.get(), data.energyMask);
        stack.setCount(1);
        return stack;
    }

    /** Issue or recall the world's one relic. Validate custody and capacity before rotating its seal. */
    static String grantRelic(ServerPlayer player, boolean fullyCharged) {
        var data = FractureData.get(player.server);
        if (data.holder != null && !player.getUUID().equals(data.holder)) return "owned";
        if (data.returnStart >= 0 || data.dyingDragon != null && !data.fractured
                || data.fractured && !data.collected && data.fractureStarted >= 0
                && player.server.overworld().getGameTime() - data.fractureStarted < FractureTimeline.CLAIM)
            return "cinematic";
        var stack = data.custody == HELD ? findHeld(data, player) : ItemStack.EMPTY;
        if (stack.isEmpty() && player.getInventory().getFreeSlot() < 0) return "full";
        if (data.relicId == null) data.relicId = UUID.randomUUID();
        var oldDrop = data.custody == DROPPED ? data.entity : null;
        boolean unlock = !data.returned;
        data.fractured = data.created = data.collected = data.returned = true;
        if (fullyCharged) data.energyMask = RelicEnergy.ALL;
        if (stack.isEmpty()) {
            data.custody(HELD, player.getUUID(), null, at(player));
            stack = new ItemStack(ModItems.SKYFRACTURE_RELIC.get());
            player.getInventory().setItem(player.getInventory().getFreeSlot(), stack);
        }
        seal(data, stack);
        if (oldDrop != null) {
            for (var level : player.server.getAllLevels()) {
                if (level.getEntity(oldDrop) instanceof ItemEntity drop && isRelic(drop.getItem()))
                    drop.discard();
            }
        }
        player.getInventory().setChanged();
        player.containerMenu.broadcastChanges();
        FractureAdvancement.CHOSEN_FRAGMENT.grant(player);
        data.checkpoint(player.server);
        FracturePacket.broadcast(player.server, data);
        return unlock ? "unlocked" : "granted";
    }

    private static boolean canonical(FractureData data, ItemEntity drop) {
        return data.custody == DROPPED && drop.getUUID().equals(data.entity) && authentic(data, drop.getItem());
    }

    static boolean canonical(FractureData data, ServerPlayer player, ItemStack stack) {
        return data.custody == HELD && player.getUUID().equals(data.holder) && authentic(data, stack);
    }

    static ItemStack carriedRelic(FractureData data, ServerPlayer player) {
        if (data.custody != HELD || !player.getUUID().equals(data.holder)) return ItemStack.EMPTY;
        var inventory = player.getInventory();
        for (int i = 0; i < inventory.getContainerSize(); i++) {
            var stack = inventory.getItem(i);
            if (authentic(data, stack)) return stack;
        }
        return ItemStack.EMPTY;
    }

    private static GlobalPos at(Entity actor) { return GlobalPos.of(actor.level().dimension(), actor.blockPosition()); }

    private static void protect(ItemEntity drop, long now, int delay) {
        drop.setInvulnerable(true);
        drop.setUnlimitedLifetime();
        drop.setNeverPickUp();
        if (!drop.getPersistentData().contains(PICKUP_AT)) drop.getPersistentData().putLong(PICKUP_AT, now + delay);
    }

    private static void issue(ServerLevel level, FractureData data) {
        Vec3 at = Vec3.atBottomCenterOf(data.location.pos()).add(0, .4, 0);
        UUID id = UUID.randomUUID();
        data.custody(DROPPED, null, id, data.location);
        var drop = new ItemEntity(level, at.x, at.y, at.z, seal(data, new ItemStack(ModItems.SKYFRACTURE_RELIC.get())), 0, 0, 0);
        drop.setUUID(id);
        if (data.location.dimension().equals(Level.END) && !data.collected && data.fractureStarted >= 0)
            drop.setNoGravity(true);
        protect(drop, level.getGameTime(), data.collected ? 8 : 0);
        if (!level.addFreshEntity(drop)) {
            data.custody(PENDING, null, null, data.location);
            data.nextAttempt = level.getServer().overworld().getGameTime() + 40;
        } else if (!data.created) {
            data.created = true;
            data.setDirty();
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void join(EntityJoinLevelEvent event) {
        if (!(event.getLevel() instanceof ServerLevel level) || !(event.getEntity() instanceof ItemEntity drop)
                || !isRelic(drop.getItem())) return;
        var data = FractureData.get(level.getServer());
        if (!canonical(data, drop)) {
            event.setCanceled(true);
            return;
        }
        for (ServerLevel other : level.getServer().getAllLevels()) {
            if (other != level && other.getEntity(drop.getUUID()) instanceof ItemEntity existing && canonical(data, existing)) {
                event.setCanceled(true);
                return;
            }
        }
        seal(data, drop.getItem());
        protect(drop, level.getGameTime(), data.collected ? 8 : 0);
        data.observed(at(drop));
    }

    @SubscribeEvent
    public static void leave(EntityLeaveLevelEvent event) {
        if (!(event.getLevel() instanceof ServerLevel level) || level.getServer().overworld() == null) return;
        if (event.getEntity() instanceof ServerPlayer || event.getEntity() instanceof LivingEntity boss
                && GuardiansOfReality.source(boss) != null)
            FractureData.get(level.getServer()).channel.leave(event.getEntity());
        if (!(event.getEntity() instanceof ItemEntity drop) || !isRelic(drop.getItem())) return;
        var data = FractureData.get(level.getServer());
        if (canonical(data, drop)) data.observed(at(drop));
    }

    @SubscribeEvent(priority = EventPriority.LOWEST, receiveCanceled = true)
    public static void toss(ItemTossEvent event) {
        if (!(event.getPlayer() instanceof ServerPlayer player) || !isRelic(event.getEntity().getItem())) return;
        var data = FractureData.get(player.server);
        ItemEntity drop = event.getEntity();
        event.setCanceled(true);
        if (canonical(data, player, drop.getItem()) && findHeld(data, player).isEmpty())
            data.custody(RETURNING, player.getUUID(), null, at(player));
    }

    @SubscribeEvent
    public static void transfer(PlayerInteractEvent.EntityInteract event) {
        if (!(event.getTarget() instanceof net.minecraft.world.entity.player.Player) || !event.getEntity().isShiftKeyDown()
                || !isRelic(event.getItemStack())) return;
        event.setCanceled(true);
        event.setCancellationResult(InteractionResult.sidedSuccess(event.getLevel().isClientSide));
        if (event.getEntity() instanceof ServerPlayer from && event.getTarget() instanceof ServerPlayer to) {
            var data = FractureData.get(from.server);
            if (transfer(data, from, to, event.getItemStack())) {
                from.displayClientMessage(Component.translatable("message.shenronvoid.fracture.transferred", to.getDisplayName()), true);
                to.displayClientMessage(Component.translatable("message.shenronvoid.fracture.received", from.getDisplayName()), true);
            } else from.displayClientMessage(Component.translatable("message.shenronvoid.fracture.transfer_unavailable"), true);
        }
    }

    static boolean transfer(FractureData data, ServerPlayer from, ServerPlayer to, ItemStack stack) {
        if (from == to || to instanceof FakePlayer || !from.isAlive() || !to.isAlive() || from.isSpectator() || to.isSpectator()
                || from.level() != to.level() || from.distanceToSqr(to) > 25 || !canonical(data, from, stack)
                || carriedRelic(data, from) != stack) return false;
        int free = to.getInventory().getFreeSlot();
        if (free < 0) return false;
        data.channel.leave(from);
        var moved = stack.copy();
        stack.setCount(0);
        from.getInventory().setChanged();
        data.custody(HELD, to.getUUID(), null, at(to));
        to.getInventory().setItem(free, seal(data, moved));
        to.getInventory().setChanged();
        if (data.returned) FractureAdvancement.CHOSEN_FRAGMENT.grant(to);
        GuardianScenes.retarget(from.serverLevel(), data);
        return true;
    }

    @SubscribeEvent(priority = EventPriority.LOWEST, receiveCanceled = true)
    public static void deathDrops(LivingDropsEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        var data = FractureData.get(player.server);
        if (data.custody != HELD || !player.getUUID().equals(data.holder)) return;
        if (event.getDrops().removeIf(drop -> authentic(data, drop.getItem()))) {
            data.custody(RETURNING, player.getUUID(), null, at(player));
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void pickup(ItemEntityPickupEvent.Pre event) {
        var drop = event.getItemEntity();
        if (!isRelic(drop.getItem())) return;
        boolean eligible = event.getPlayer() instanceof ServerPlayer player && !(player instanceof FakePlayer)
                && player.level() == drop.level() && player.isAlive() && !player.isSpectator() && player.getInventory().getFreeSlot() >= 0
                && canonical(FractureData.get(player.server), drop)
                && player.level().getGameTime() >= drop.getPersistentData().getLong(PICKUP_AT);
        if (!eligible) event.setCanPickup(TriState.FALSE);
        else if (!event.canPickup().isFalse()) event.setCanPickup(TriState.TRUE);
    }

    @SubscribeEvent
    public static void pickedUp(ItemEntityPickupEvent.Post event) {
        if (!(event.getPlayer() instanceof ServerPlayer player)) return;
        var data = FractureData.get(player.server);
        if (data.custody != DROPPED || !event.getItemEntity().getUUID().equals(data.entity)
                || !authentic(data, event.getOriginalStack())) return;
        ItemStack stack = findHeld(data, player);
        if (stack.isEmpty()) return;
        data.custody(HELD, player.getUUID(), null, at(player));
        seal(data, stack);
        if (data.returned) FractureAdvancement.CHOSEN_FRAGMENT.grant(player);
        if (!data.collected) {
            data.collected = true;
            data.setDirty();

            var origin = event.getItemEntity().position().add(0, .45, 0);
            FracturePacket.broadcastProgress(player.server, data, player.serverLevel(), new FracturePacket.Effect(
                    FracturePacket.Kind.CLAIM, origin, player.getId(), player.position().add(0, 1.15, 0), null, 1,
                    player.level().getGameTime(),0,data.energyMask));
            data.checkpoint(player.server);
        }
    }

    public static void inventoryTick(ItemStack stack, Entity owner) {
        if (!(owner instanceof ServerPlayer player)) return;
        var data = FractureData.get(player.server);
        if (!canonical(data, player, stack)) stack.setCount(0);
        else if (stack.getOrDefault(RelicComponents.VEILED.get(), false) == data.returned || stack.getCount() != 1 || stack.getOrDefault(RelicComponents.ENERGY.get(), 0) != data.energyMask) seal(data, stack);
    }

    public static boolean droppedTick(ItemEntity drop) {
        if (!(drop.level() instanceof ServerLevel level)) return false;
        var data = FractureData.get(level.getServer());
        if (!canonical(data, drop)) {
            drop.discard();
            return true;
        }
        if (data.returned && drop.getItem().has(RelicComponents.VEILED.get()))
            drop.setItem(seal(data, drop.getItem().copy()));
        if (drop.getY() < level.getMinBuildHeight() - 24) {
            recover(level.getServer(), data);
            drop.discard();
            return true;
        }
        return false;
    }

    @SubscribeEvent
    public static void trackMovement(EntityTickEvent.Post event) {
        if (!(event.getEntity() instanceof ItemEntity drop) || !(drop.level() instanceof ServerLevel level)
                || !isRelic(drop.getItem()) || drop.isRemoved()) return;
        var data = FractureData.get(level.getServer());
        if (!canonical(data, drop)) return;
        if (drop.tickCount % 20 == 0 || data.location == null || !data.location.dimension().equals(level.dimension())
                || new ChunkPos(data.location.pos()).toLong() != drop.chunkPosition().toLong()) data.observed(at(drop));
    }

    private static ItemStack findHeld(FractureData data, ServerPlayer player) {
        var inventory = player.getInventory();
        ItemStack first = ItemStack.EMPTY;
        for (int i = 0; i < inventory.getContainerSize(); i++) {
            var stack = inventory.getItem(i);
            if (!authentic(data, stack)) continue;
            if (first.isEmpty()) first = stack;
            else if (first != stack) stack.setCount(0);
        }
        var cursor = player.containerMenu.getCarried();
        if (!authentic(data, cursor)) return first;
        if (first.isEmpty()) return cursor;
        if (first != cursor) player.containerMenu.setCarried(ItemStack.EMPTY);
        return first;
    }

    @SubscribeEvent
    public static void tick(ServerTickEvent.Post event) {
        var server = event.getServer();
        long now = server.overworld().getGameTime();
        var data = FractureData.get(server);
        data.channel.tick(server, data, now);
        tickCinematic(server, data, now);
        FalseVictory.tick(server, data, now);
        if (data.returned || data.portal != null || data.gatewayActivatedAt >= 0) UnknownGateway.tick(server, data, now);
        if (data.returned) GuardiansOfReality.tick(server, data, now);
        else if (!data.journalsChecked || !data.domains.isEmpty() || !data.returns.isEmpty()) DomainLifecycle.tick(server, data, now);
        if (data.returned && data.returnStart < 0) {
            for (var realm : PhenomenonRules.Realm.values()) {
                var level = server.getLevel(realm.key());
                if (level == null) continue;
                if (now % 10 == 0) RealityPhenomena.tick(level, data, now);
                EnvironmentalHazards.tick(level, data, realm, now);
            }
        }
        if (now % 20 != 0) return;
        switch (data.custody) {
            case UNISSUED -> { }
            case PENDING -> {
                if (data.fractureStarted >= 0 && !data.collected
                        && (data.location == null || data.location.dimension().equals(Level.END))) return;
                if (data.location == null || now < data.nextAttempt) return;
                var level = server.getLevel(data.location.dimension());
                if (level != null && ChunkAvailability.hasChunk(level, data.location.pos())) {
                    boolean previouslyCreated = data.created;
                    issue(level, data);
                    if (!previouslyCreated && data.created) FracturePacket.broadcast(server, data);
                }
            }
            case DROPPED -> {
                if (data.location == null) return;
                var level = server.getLevel(data.location.dimension());
                boolean loaded = level != null && level.areEntitiesLoaded(ChunkPos.asLong(data.location.pos()))
                        && level.isPositionEntityTicking(data.location.pos());
                if (!loaded || level.getEntity(data.entity) instanceof ItemEntity drop && canonical(data, drop)) {
                    data.missingSince = -1;
                } else if (missing(data, now)) {
                    for (var other : server.getAllLevels()) {
                        if (other.getEntity(data.entity) instanceof ItemEntity displaced && canonical(data, displaced)) {
                            data.observed(at(displaced));
                            data.missingSince = -1;
                            return;
                        }
                    }
                    recover(server, data);
                }
            }
            case HELD, RETURNING -> {
                ServerPlayer player = server.getPlayerList().getPlayer(data.holder);
                if (player == null) {
                    if (data.holderOfflineSince < 0) {
                        data.holderOfflineSince = now;
                        data.setDirty();
                    } else if (now - data.holderOfflineSince >= OFFLINE_RECALL
                            && server.getPlayerList().getPlayers().stream().anyMatch(p -> p.isAlive() && !p.isSpectator() && !(p instanceof FakePlayer))) {
                        recover(server, data);
                        data.checkpoint(server);
                    }
                    data.missingSince = -1;
                    return;
                }
                if (data.holderOfflineSince >= 0) {
                    data.holderOfflineSince = -1;
                    data.setDirty();
                }
                if (!player.isAlive() || player.isSpectator()) {
                    data.missingSince = -1;
                    return;
                }
                if (data.custody == RETURNING) {
                    if (player.getInventory().getFreeSlot() >= 0) {
                        data.custody(HELD, player.getUUID(), null, at(player));
                        if (!player.getInventory().add(seal(data, new ItemStack(ModItems.SKYFRACTURE_RELIC.get())))) {
                            data.custody(RETURNING, player.getUUID(), null, at(player));
                        } else if (data.returned) {
                            FractureAdvancement.CHOSEN_FRAGMENT.grant(player);
                            GuardianScenes.returned(player, data);
                            GuardianScenes.sync(player, data, now);
                        }
                    }
                } else if (!findHeld(data, player).isEmpty()) {
                    data.observed(at(player));
                    data.missingSince = -1;
                } else if (missing(data, now)) {
                    data.custody(RETURNING, player.getUUID(), null, at(player));
                }
            }
        }
    }

    private static boolean missing(FractureData data, long now) {
        if (data.missingSince < 0) data.missingSince = now;
        return now - data.missingSince >= LOSS_GRACE;
    }

    private static void recover(MinecraftServer server, FractureData data) {
        var overworld = server.overworld();
        var spawn = overworld.getSharedSpawnPos();
        // Request only the spawn chunk if the world uses a zero spawn chunk radius.
        var pos = overworld.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, spawn);
        data.custody(PENDING, null, null, GlobalPos.of(Level.OVERWORLD, pos));
        issue(overworld, data);
        FracturePacket.broadcast(server, data);
        if (data.custody == DROPPED) server.getPlayerList().broadcastSystemMessage(
                Component.translatable("message.shenronvoid.fracture.recovered", pos.getX(), pos.getY(), pos.getZ()), false);
    }

    @SubscribeEvent
    public static void checkCursor(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || player.tickCount % 20 != 0) return;
        var cursor = player.containerMenu.getCarried();
        if (isRelic(cursor) && !canonical(FractureData.get(player.server), player, cursor)) player.containerMenu.setCarried(ItemStack.EMPTY);
    }

    @SubscribeEvent
    public static void frame(PlayerInteractEvent.EntityInteract event) {
        if (event.getTarget() instanceof ItemFrame && isRelic(event.getItemStack())) event.setCanceled(true);
    }

    @SubscribeEvent public static void login(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            var data = FractureData.get(player.server);
            if (player.getUUID().equals(data.holder) && data.holderOfflineSince >= 0) {
                data.holderOfflineSince = -1;
                data.setDirty();
            }
            var inventory = player.getInventory();
            for (int slot = 0; slot < inventory.getContainerSize(); slot++) {
                var stack = inventory.getItem(slot);
                if (isRelic(stack) && !canonical(data, player, stack)) inventory.setItem(slot, ItemStack.EMPTY);
            }
            FractureAdvancement.deliver(player, data);
            if (data.returned && data.collected && !carriedRelic(data, player).isEmpty()) FractureAdvancement.CHOSEN_FRAGMENT.grant(player);
        }
        sync(event);
    }

    @SubscribeEvent public static void unload(net.neoforged.neoforge.event.level.LevelEvent.Unload event) {
        if (event.getLevel() instanceof ServerLevel level) RealityPhenomena.unload(level);
    }

    @SubscribeEvent public static void logout(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            var data = FractureData.get(player.server);
            data.channel.leave(player);
            if (player.getUUID().equals(data.holder)) {
                data.holderOfflineSince = player.server.overworld().getGameTime();
                data.setDirty();
            }
        }
    }
    @SubscribeEvent public static void dimension(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (event.getFrom() == Level.END && event.getTo() == Level.OVERWORLD
                && event.getEntity() instanceof ServerPlayer player && player.seenCredits)
            FalseVictory.credits(player);
        sync(event);
    }

    @SubscribeEvent public static void respawn(PlayerEvent.PlayerRespawnEvent event) {
        if (event.isEndConquered() && event.getEntity() instanceof ServerPlayer player)
            FalseVictory.credits(player);
        sync(event);
    }

    private static void sync(PlayerEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            var data = FractureData.get(player.server);
            GuardianScenes.returned(player, data);
            FracturePacket.send(player, data);
            UnknownGateway.sync(player, data);
        }
    }
}
