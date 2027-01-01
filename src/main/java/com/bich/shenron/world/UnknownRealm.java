package com.bich.shenron.world;

import com.bich.shenron.ShenronMod;
import com.bich.shenron.combat.ServerWorldTasks;
import com.bich.shenron.world.altar.ShatteredAltarData;
import com.bich.shenron.world.altar.ShatteredAltarGeneration;
import com.bich.shenron.world.altar.VoidColosseum;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.portal.DimensionTransition;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.entity.EntityTravelToDimensionEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.entity.player.PlayerRespawnPositionEvent;
import net.neoforged.neoforge.event.level.LevelEvent;

import java.util.Set;

/** Data-driven void dimension, safe altar arrival and server-owned player travel. */
@EventBusSubscriber(modid = ShenronMod.MODID)
public final class UnknownRealm {
    public static final ResourceKey<Level> KEY = ResourceKey.create(Registries.DIMENSION,
            ResourceLocation.fromNamespaceAndPath(ShenronMod.MODID, "the_unknown_realm"));
    public static final BlockPos SPAWN = VoidColosseum.ARRIVAL;
    private static final BlockPos LEGACY_SPAWN = new BlockPos(0, 1, 0);
    public static final String PLAYER_DATA = "ShenronVoidUnknownRealm";
    private record GatewayOrigin(ServerPlayer player, ReturnPoint point) { }
    private static final ThreadLocal<GatewayOrigin> GATEWAY_ORIGIN = new ThreadLocal<>();

    private UnknownRealm() { }

    @SubscribeEvent public static void load(LevelEvent.Load event) {
        if (event.getLevel() instanceof ServerLevel level && level.dimension().equals(KEY))
            ServerWorldTasks.enqueue(level, () -> initialize(level));
    }

    public static void initialize(ServerLevel level) {
        if (!level.dimension().equals(KEY)) throw new IllegalArgumentException("Not The Unknown Realm");
        var data = UnknownRealmPlatformData.get(level);
        ShatteredAltarData.get(level).selectLayout(data.initialized);
        ShatteredAltarGeneration.ensureArrival(level);
        if (!data.initialized) {
            // Non-Overworld LevelData is derived from the Overworld. Do not call
            // setDefaultSpawnPos: it cannot persist a separate spawn and broadcasts globally.
            // SPAWN is the dimension-local debug arrival point used by enter/reconnect below.
            data.initialized();
            ShenronMod.LOGGER.info("[UnknownRealm] Arena arrival initialized: {}, min_y={}, height={}, spawn={}",
                    KEY.location(),level.getMinBuildHeight(),level.getHeight(),arrival(level));
        }
    }

    public static BlockPos arrival(ServerLevel level) {
        return VoidColosseum.isColosseum(ShatteredAltarData.get(level).layoutVersion()) ? SPAWN : LEGACY_SPAWN;
    }

    public static boolean safe(ServerLevel level, Vec3 point) {
        return safe(level,point,false);
    }

    private static boolean safe(ServerLevel level,Vec3 point,boolean blocksOnly) {
        if (!Double.isFinite(point.x) || !Double.isFinite(point.y) || !Double.isFinite(point.z)) return false;
        BlockPos feet=BlockPos.containing(point);
        var body = new AABB(point.x-.31,point.y,point.z-.31,point.x+.31,point.y+1.85,point.z+.31);
        if (feet.getY()<=level.getMinBuildHeight() || feet.getY()+2>=level.getMaxBuildHeight()
                || !level.getWorldBorder().isWithinBounds(body)) return false;
        BlockPos floor=feet.below(); BlockState support=level.getBlockState(floor);
        return support.isFaceSturdy(level,floor,Direction.UP) && harmless(support)
                && harmless(level.getBlockState(feet)) && harmless(level.getBlockState(feet.above()))
                && (blocksOnly ? !level.getBlockCollisions(null,body).iterator().hasNext() : level.noCollision(body));
    }

    public static boolean safeGatewayLanding(ServerLevel level, Vec3 point) {
        if (safe(level,point,true)) return true;
        if (level.dimension()!=Level.OVERWORLD) return false;
        var feet=BlockPos.containing(point);
        if (level.isOutsideBuildHeight(feet.above(2)) || level.isOutsideBuildHeight(feet.below())) return false;
        var below=level.getBlockState(feet.below());
        var body=new AABB(point.x-.31,point.y,point.z-.31,point.x+.31,point.y+1.85,point.z+.31);
        return below.is(Blocks.WATER) && below.getFluidState().isSource()
                && level.getBlockState(feet).isAir() && level.getBlockState(feet.above()).isAir()
                && level.getWorldBorder().isWithinBounds(body) && !level.getBlockCollisions(null,body).iterator().hasNext();
    }

    private static boolean harmless(BlockState state) {
        return state.getFluidState().isEmpty() && !state.is(BlockTags.FIRE) && !state.is(Blocks.MAGMA_BLOCK)
                && !state.is(Blocks.CACTUS) && !state.is(Blocks.CAMPFIRE) && !state.is(Blocks.SOUL_CAMPFIRE)
                && !state.is(Blocks.SWEET_BERRY_BUSH) && !state.is(Blocks.WITHER_ROSE) && !state.is(Blocks.POWDER_SNOW);
    }

    private static Vec3 nearby(ServerLevel level, Vec3 origin, int radius) {
        if (safe(level,origin)) return origin;
        BlockPos center=BlockPos.containing(origin);
        for(int r=0;r<=radius;r++) for(int x=-r;x<=r;x++) for(int z=-r;z<=r;z++) {
            if(Math.max(Math.abs(x),Math.abs(z))!=r)continue;
            for(int step=0;step<=16;step++) {
                int dy=(step+1)/2*(step%2==0?-1:1);
                Vec3 candidate=Vec3.atBottomCenterOf(center.offset(x,dy,z));
                if(safe(level,candidate))return candidate;
            }
        }
        return null;
    }

    private static ReturnPoint overworldSpawn(MinecraftServer server) {
        ServerLevel level=server.overworld();BlockPos spawn=gatewayEmergencyTarget(server).pos();
        Vec3 close=nearby(level,Vec3.atBottomCenterOf(spawn),16);
        if(close!=null)return new ReturnPoint(Level.OVERWORLD,close,0,0);
        for(int r=0;r<=64;r++) for(int x=-r;x<=r;x++) for(int z=-r;z<=r;z++) {
            if(Math.max(Math.abs(x),Math.abs(z))!=r)continue;
            Vec3 candidate=Vec3.atBottomCenterOf(level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,spawn.offset(x,0,z)));
            if(safe(level,candidate))return new ReturnPoint(Level.OVERWORLD,candidate,0,0);
        }
        throw new IllegalStateException("No safe return position near the Overworld spawn");
    }

    /** Called before vanilla changeDimension, including /execute in ... run tp. */
    private static boolean rememberOrigin(ServerPlayer player) {
        if(player.level().dimension().equals(KEY))return true;
        var gateway = GATEWAY_ORIGIN.get();
        if (gateway != null && gateway.player == player) {
            player.getPersistentData().put(PLAYER_DATA, gateway.point.save());
            return true;
        }
        Vec3 point=nearby(player.serverLevel(),player.position(),12);
        try {
            ReturnPoint origin=point==null?overworldSpawn(player.getServer())
                    :new ReturnPoint(player.level().dimension(),point,player.getYRot(),player.getXRot());
            player.getPersistentData().put(PLAYER_DATA,origin.save());return true;
        } catch(IllegalStateException failure) {
            player.sendSystemMessage(Component.translatable("message.shenronvoid.realm.no_origin"));
            ShenronMod.LOGGER.error("[UnknownRealm] Cannot record return point for {}",player.getUUID(),failure);
            return false;
        }
    }

    @SubscribeEvent public static void travel(EntityTravelToDimensionEvent event) {
        if(event.getEntity() instanceof ServerPlayer player && event.getDimension().equals(KEY)
                && !player.level().dimension().equals(KEY) && !rememberOrigin(player))event.setCanceled(true);
    }

    public static boolean gatewayArrivalReady(ServerLevel level) {
        var center = arrival(level);
        if (!loadedAround(level, center, 9)) return false;
        return nearby(level, Vec3.atBottomCenterOf(center), 8) != null;
    }

    /** Operator placement can request the small landing area immediately. Rituals use tickets. */
    public static boolean prepareGatewayArrival(ServerLevel level) {
        initialize(level);
        var center = arrival(level);
        for (int x = (center.getX() - 9) >> 4; x <= (center.getX() + 9) >> 4; x++) {
            for (int z = (center.getZ() - 9) >> 4; z <= (center.getZ() + 9) >> 4; z++) level.getChunk(x, z);
        }
        return gatewayArrivalReady(level);
    }

    private static boolean loadedAround(ServerLevel level, BlockPos center, int radius) {
        for (int x = (center.getX() - radius) >> 4; x <= (center.getX() + radius) >> 4; x++) {
            for (int z = (center.getZ() - radius) >> 4; z <= (center.getZ() + radius) >> 4; z++) {
                if (level.getChunkSource().getChunkNow(x, z) == null) return false;
            }
        }
        return true;
    }

    public static GlobalPos gatewayReturnTarget(ServerPlayer player) {
        var saved = ReturnPoint.load(player.getPersistentData().getCompound(PLAYER_DATA));
        var level = saved == null ? null : player.getServer().getLevel(saved.dimension);
        if (level != null && level.getWorldBorder().isWithinBounds(BlockPos.containing(saved.position)))
            return GlobalPos.of(saved.dimension, BlockPos.containing(saved.position));
        return gatewayEmergencyTarget(player.getServer());
    }

    public static GlobalPos gatewayEmergencyTarget(MinecraftServer server) {
        var level = server.overworld();
        var spawn = level.getSharedSpawnPos();
        return GlobalPos.of(Level.OVERWORLD, level.getWorldBorder().clampToBounds(spawn.getX(), spawn.getY(), spawn.getZ()));
    }

    public static boolean gatewayReturnReady(MinecraftServer server, GlobalPos target) {
        var level = server.getLevel(target.dimension());
        return level != null && loadedAround(level, target.pos(), 13);
    }

    private static ReturnPoint gatewayReturnPoint(ServerPlayer player, GlobalPos target) {
        var level = player.getServer().getLevel(target.dimension());
        var saved = ReturnPoint.load(player.getPersistentData().getCompound(PLAYER_DATA));
        boolean matches = saved != null && saved.dimension.equals(target.dimension())
                && BlockPos.containing(saved.position).equals(target.pos());
        Vec3 origin = matches ? saved.position : Vec3.atBottomCenterOf(target.pos());
        if (level==null) return null;
        Vec3 point = safeGatewayLanding(level,origin) ? origin : nearby(level, origin, 12);
        if (point == null && target.equals(gatewayEmergencyTarget(player.getServer()))) {
            for (var pos : BlockPos.spiralAround(target.pos(), 12, Direction.EAST, Direction.SOUTH)) {
                var surface = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, pos);
                var candidate = Vec3.atBottomCenterOf(surface);
                if (safe(level, candidate)) {
                    point = candidate;
                    break;
                }
            }
        }
        return point == null ? null : new ReturnPoint(target.dimension(), point,
                matches ? saved.yaw : 0, matches ? saved.pitch : 0);
    }

    /** Gateway return uses only the destination area covered by its preload lease. */
    public static boolean leave(ServerPlayer player, GlobalPos target) {
        if (!player.level().dimension().equals(KEY) || !gatewayReturnReady(player.getServer(), target)) return false;
        var point = gatewayReturnPoint(player, target);
        if (point == null) return false;
        boolean moved = teleport(player, player.getServer().getLevel(point.dimension), point.position, point.yaw, point.pitch, true);
        if (moved) player.getPersistentData().remove(PLAYER_DATA);
        return moved;
    }

    public static boolean gatewayReturnSafe(ServerPlayer player, GlobalPos target) {
        return gatewayReturnPoint(player, target) != null;
    }

    public static boolean enter(ServerPlayer player) {
        return enter(player, null);
    }

    public static boolean enter(ServerPlayer player, Vec3 gatewayLanding) {
        ServerLevel level=player.getServer().getLevel(KEY);
        if(level==null){player.sendSystemMessage(Component.translatable("message.shenronvoid.realm.unavailable"));return false;}
        initialize(level);
        Vec3 spawn=nearby(level,Vec3.atBottomCenterOf(arrival(level)),8);
        if(spawn==null) {
            player.sendSystemMessage(Component.translatable("message.shenronvoid.realm.no_arrival"));
            return false;
        }
        ServerLevel origin = player.serverLevel();
        ReturnPoint preferred = gatewayLanding != null && !origin.dimension().equals(KEY) && safeGatewayLanding(origin, gatewayLanding)
                ? new ReturnPoint(origin.dimension(), gatewayLanding, player.getYRot(), player.getXRot()) : null;
        var previous = player.getPersistentData().get(PLAYER_DATA);
        var previousOverride = GATEWAY_ORIGIN.get();
        if (preferred != null) GATEWAY_ORIGIN.set(new GatewayOrigin(player, preferred));
        boolean moved = false;
        try {
            moved = teleport(player,level,spawn,0,0);
        } finally {
            if (previousOverride == null) GATEWAY_ORIGIN.remove();
            else GATEWAY_ORIGIN.set(previousOverride);
            if (!moved && player.serverLevel() == origin) {
                if (previous == null) player.getPersistentData().remove(PLAYER_DATA);
                else player.getPersistentData().put(PLAYER_DATA, previous);
            }
        }
        return moved;
    }

    public static boolean leave(ServerPlayer player) {
        if(!player.level().dimension().equals(KEY))return false;
        return returnToSafety(player);
    }

    private static boolean returnToSafety(ServerPlayer player) {
        try {
            ReturnPoint saved=resolveReturn(player);
            boolean moved=teleport(player,player.getServer().getLevel(saved.dimension),saved.position,saved.yaw,saved.pitch);
            if(moved)player.getPersistentData().remove(PLAYER_DATA);
            return moved;
        } catch(IllegalStateException failure) {
            player.sendSystemMessage(Component.translatable("message.shenronvoid.realm.no_return"));
            ShenronMod.LOGGER.error("[UnknownRealm] Safe return failed for {}",player.getUUID(),failure);return false;
        }
    }

    private static ReturnPoint resolveReturn(ServerPlayer player) {
        ReturnPoint saved=ReturnPoint.load(player.getPersistentData().getCompound(PLAYER_DATA));
        ServerLevel destination=saved==null?null:player.getServer().getLevel(saved.dimension);
        Vec3 position=destination==null?null:nearby(destination,saved.position,12);
        return position==null?overworldSpawn(player.getServer()):new ReturnPoint(saved.dimension,position,saved.yaw,saved.pitch);
    }

    private static boolean teleport(ServerPlayer player,ServerLevel destination,Vec3 position,float yaw,float pitch) {
        return teleport(player,destination,position,yaw,pitch,false);
    }

    private static boolean teleport(ServerPlayer player,ServerLevel destination,Vec3 position,float yaw,float pitch,boolean gateway) {
        if (!(gateway ? safeGatewayLanding(destination,position) : safe(destination,position))
                || !destination.noCollision(player,player.getBoundingBox().move(position.subtract(player.position())))) return false;
        player.teleportTo(destination,position.x,position.y,position.z,Set.of(),yaw,pitch);
        boolean moved=player.serverLevel()==destination && player.position().distanceToSqr(position)<.01;
        if(moved){player.setDeltaMovement(Vec3.ZERO);player.fallDistance=0;}
        return moved;
    }

    @SubscribeEvent public static void clone(PlayerEvent.Clone event) {
        CompoundTag original=event.getOriginal().getPersistentData();
        if(event.isWasDeath() && event.getOriginal().level().dimension().equals(KEY))
            event.getEntity().getPersistentData().remove(PLAYER_DATA);
        else if(original.contains(PLAYER_DATA))event.getEntity().getPersistentData().put(PLAYER_DATA,original.getCompound(PLAYER_DATA).copy());
    }

    @SubscribeEvent public static void respawn(PlayerRespawnPositionEvent event) {
        if(event.isFromEndFight() || !(event.getEntity() instanceof ServerPlayer player)
                || !player.level().dimension().equals(KEY))return;
        // Choose the destination before PlayerList creates the new player: no post-respawn
        // cross-dimension teleport, stale connection.player reference, or respawn loop.
        ReturnPoint point=resolveReturn(player);
        event.setDimensionTransition(new DimensionTransition(player.getServer().getLevel(point.dimension),
                point.position,Vec3.ZERO,point.yaw,point.pitch,DimensionTransition.DO_NOTHING));
    }

    @SubscribeEvent public static void login(PlayerEvent.PlayerLoggedInEvent event) {
        if(event.getEntity() instanceof ServerPlayer player && player.level().dimension().equals(KEY)) {
            initialize(player.serverLevel());
            if(!VerticalSpaceLoop.resume(player) && !enter(player)) leave(player);
        }
    }

    @SubscribeEvent public static void commands(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("svrealm")
                .then(Commands.literal("enter").requires(s->s.hasPermission(2))
                        .executes(c->enter(c.getSource().getPlayerOrException())?1:0)
                        .then(Commands.argument("players",EntityArgument.players()).executes(c->{int count=0;
                            for(var p:EntityArgument.getPlayers(c,"players"))if(enter(p))count++;return count;})))
                .then(Commands.literal("leave").executes(c->leave(c.getSource().getPlayerOrException())?1:0)
                        .then(Commands.argument("players",EntityArgument.players()).requires(s->s.hasPermission(2)).executes(c->{int count=0;
                            for(var p:EntityArgument.getPlayers(c,"players"))if(leave(p))count++;return count;})))
                .then(Commands.literal("info").requires(s->s.hasPermission(2)).executes(c->{
                    var level=c.getSource().getServer().getLevel(KEY);
                    if(level==null){c.getSource().sendFailure(Component.literal("Dimension registry entry missing: "+KEY.location()));return 0;}
                    c.getSource().sendSuccess(()->Component.literal(KEY.location()+" min_y="+level.getMinBuildHeight()+" height="+level.getHeight()+" spawn="+arrival(level)),false);return 1;})));
    }

    private record ReturnPoint(ResourceKey<Level> dimension,Vec3 position,float yaw,float pitch) {
        CompoundTag save(){var tag=new CompoundTag();tag.putString("Dimension",dimension.location().toString());
            tag.putDouble("X",position.x);tag.putDouble("Y",position.y);tag.putDouble("Z",position.z);tag.putFloat("Yaw",yaw);tag.putFloat("Pitch",pitch);return tag;}
        static ReturnPoint load(CompoundTag tag){
            ResourceLocation id=ResourceLocation.tryParse(tag.getString("Dimension"));
            if(id==null||id.equals(KEY.location())||!tag.contains("X")||!tag.contains("Y")||!tag.contains("Z"))return null;
            double x=tag.getDouble("X"),y=tag.getDouble("Y"),z=tag.getDouble("Z");
            float yaw=tag.getFloat("Yaw"),pitch=tag.getFloat("Pitch");
            if(!Double.isFinite(x)||!Double.isFinite(y)||!Double.isFinite(z)||!Float.isFinite(yaw)||!Float.isFinite(pitch))return null;
            return new ReturnPoint(ResourceKey.create(Registries.DIMENSION,id),new Vec3(x,y,z),yaw,pitch);
        }
    }
}
