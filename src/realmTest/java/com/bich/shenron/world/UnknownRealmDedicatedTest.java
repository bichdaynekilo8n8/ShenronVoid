package com.bich.shenron.world;

import com.bich.shenron.ShenronMod;
import com.bich.shenron.world.altar.ShenronMusicPacket;
import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.game.ServerboundAcceptTeleportationPacket;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.dedicated.DedicatedServer;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.server.players.PlayerList;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import com.bich.shenron.world.shattered.ShatteredChunkGenerator;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.lang.reflect.Field;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/** Real DedicatedServer/player/world/command/save/respawn pipelines; no network client is simulated. */
@EventBusSubscriber(modid=ShenronMod.MODID)
public final class UnknownRealmDedicatedTest {
    private static final UUID A=UUID.fromString("794e090a-7128-49b3-a42b-c99d09a22702");
    private static final UUID B=UUID.fromString("794e090a-7128-49b3-a42b-c99d09a22703");
    private static MinecraftServer server;
    private static Checkpoint checkpoint;
    private static ServerPlayer a,b;
    private static CompletableFuture<Void> reload;
    private static boolean verticalVerified;
    private static int step,waitTicks,checks;

    @SubscribeEvent public static void started(ServerStartedEvent event) {
        if(!Boolean.getBoolean("shenron.unknownRealmSmoke"))return;
        server=event.getServer();
        try {
            check(server instanceof DedicatedServer,"dedicated server boot");
            checkpoint=server.overworld().getDataStorage().computeIfAbsent(new SavedData.Factory<>(Checkpoint::new,
                    (tag,registries)->{var c=new Checkpoint();c.stage=tag.getInt("Stage");c.a=point(tag.getCompound("A"));c.b=point(tag.getCompound("B"));return c;}),"unknown_realm_gd02_verification");
            registry();
            if(checkpoint.stage==0)firstBoot();else if(checkpoint.stage==1)secondBoot();else {
                ShenronMod.LOGGER.info("UNKNOWN_REALM_GD02_ALREADY_VERIFIED checks={}",checks);server.halt(false);
            }
        } catch(Throwable error){fail(error);}
    }

    private static void registry() {
        ServerLevel realm=server.getLevel(UnknownRealm.KEY);
        check(realm!=null,"dimension exists in live level registry");
        check(server.registryAccess().registryOrThrow(Registries.DIMENSION_TYPE).containsKey(UnknownRealm.KEY.location()),"dimension_type registry entry");
        check(server.registryAccess().registryOrThrow(Registries.BIOME).containsKey(UnknownRealm.KEY.location()),"biome registry entry");
        check(realm.getChunkSource().getGenerator() instanceof ShatteredChunkGenerator,"shattered void generator");
        check(((ShatteredChunkGenerator) realm.getChunkSource().getGenerator()).layoutVersion()
                == (Boolean.getBoolean("shenron.mosslornMigration") ? 3 : com.bich.shenron.world.city.ShatteredCityLayout.VERSION),
                "saved Mosslorn planner is active");
        check(realm.getMinBuildHeight()==-64&&realm.getHeight()==448&&realm.getMaxBuildHeight()==384
                &&realm.dimensionType().logicalHeight()==448,"requested vertical bounds");
        var generator = realm.getChunkSource().getGenerator();
        check(generator.getMinY()==realm.getMinBuildHeight()&&generator.getGenDepth()==realm.getHeight(),
                "generator and dimension share build limits");
        check(VerticalSpaceLoop.BOTTOM==realm.getMinBuildHeight()&&VerticalSpaceLoop.TOP==realm.getMaxBuildHeight()-8,
                "vertical seam stays above all playable islands");
        check(realm.dimensionType().fixedTime().orElse(-1)==18000&&!realm.dimensionType().hasSkyLight(),"fixed time, no skylight");
        check(!realm.dimensionType().bedWorks()&&!realm.dimensionType().respawnAnchorWorks(),"no void-dimension respawn anchors");
        for(var key:List.of(Level.OVERWORLD,Level.NETHER,Level.END))check(server.getLevel(key)!=null,"vanilla dimension remains available: "+key.location());
        check(server.overworld().getMinBuildHeight()==-64&&server.overworld().getHeight()==384,"Overworld bounds unchanged");
        check(server.getLevel(Level.NETHER).getHeight()==256&&server.getLevel(Level.END).getHeight()==256,"Nether/End bounds unchanged");
        BlockPos vanillaSpawn=server.overworld().getSharedSpawnPos();
        UnknownRealm.initialize(realm);
        check(server.overworld().getSharedSpawnPos().equals(vanillaSpawn),"Realm initialization never changes the vanilla world spawn");
        check(UnknownRealm.safe(realm,Vec3.atBottomCenterOf(UnknownRealm.arrival(realm))),"safe debug arrival floor");
        if(Boolean.getBoolean("shenron.altarSmoke"))ShatteredAltarDedicatedAssertions.verify(realm,checkpoint.stage);
        if(Boolean.getBoolean("shenron.citySmoke"))ShatteredCityDedicatedAssertions.verify(realm,checkpoint.stage);
        if(Boolean.getBoolean("shenron.mosslornMigration"))ShatteredCityDedicatedAssertions.verifyMigration(realm,checkpoint.stage);
        var chunk=realm.getChunk(31,0);
        for(var section:chunk.getSections())check(section.hasOnlyAir(),"protected gap beside the unchanged central city contains only air");
        check(realm.getBiome(new BlockPos(496,70,0)).is(ResourceKey.create(Registries.BIOME,UnknownRealm.KEY.location())),"generator uses the registered biome");
        ShenronMod.LOGGER.info("UNKNOWN_REALM_REGISTRY_PASS stage={} min_y={} height={} void=true",
                checkpoint.stage,realm.getMinBuildHeight(),realm.getHeight());
    }

    private static void firstBoot() throws Exception {
        checkpoint.a=natural(16);checkpoint.b=natural(48);
        a=player(A,"RealmAlpha",server.overworld(),checkpoint.a,false);
        b=player(B,"RealmBeta",server.overworld(),checkpoint.b,false);
        boolean denied=false;
        try{command(a,"svrealm enter",0);}catch(com.mojang.brigadier.exceptions.CommandSyntaxException expected){denied=true;}
        check(denied&&a.serverLevel()==server.overworld(),"non-OP cannot enter with debug command");
        check(command(a,"execute in shenronvoid:the_unknown_realm run tp @s 0 70 0",4)>0,"exact requested vanilla execute/tp command");
        // Vanilla Vec3 command arguments center integer X/Z coordinates on the block.
        check(a.serverLevel()==server.getLevel(UnknownRealm.KEY)&&a.position().distanceToSqr(new Vec3(.5,70,.5))<.01,
                "vanilla tp reaches live dimension: "+a.level().dimension().location()+" "+a.position());
        if (Boolean.getBoolean("shenron.citySmoke")) {
            var plan = com.bich.shenron.world.city.ShatteredCityGeneration.plan(a.serverLevel());
            for (int[] point : new int[][]{{412, 290, 5}, {830, 623, 11}, {170, 818, 12}, {690, 918, 15}}) {
                var target = plan.sourcePoint(point[0], 129, point[1], point[2]);
                var before = a.serverLevel();
                double flyover = VerticalSpaceLoop.TOP - 1;
                a.teleportTo(before, target.x() + .5, flyover, target.z() + .5, 0, 0);
                acknowledge(a);
                before.getChunk(target.x() >> 4, target.z() >> 4);
                check(a.serverLevel() == before && a.getX() == target.x() + .5 && a.getZ() == target.z() + .5
                                && a.getY() == flyover,
                        "rapid jumps between unconnected city districts");
            }
            a.teleportTo(a.serverLevel(), .5, 70, .5, 0, 0);
            acknowledge(a);
        }
        check(command(b,"svrealm enter",2)==1,"debug enter OP2");
        if (Boolean.getBoolean("shenron.citySmoke")) {
            check(b.position().distanceToSqr(Vec3.atBottomCenterOf(UnknownRealm.SPAWN)) < .01, "arrival at the central arena");
            check(command(b, "svcity", 2) == 1, "city locator works from the central arena");
            var original = b.position();
            check(command(b, "tp @s -4000 172 4300", 4) == 1, "reach the remote archipelago");
            check(command(b, "svcity", 2) == 1, "city locator works outside the central Mosslorn");
            check(command(b, "svcity stats", 2) == 1, "vertical statistics work without travel");
            check(command(b, "tp @s " + original.x + " " + original.y + " " + original.z, 4) == 1,
                    "return from the archipelago without changing the gateway return data");
        }
        check(a.getPersistentData().getCompound(UnknownRealm.PLAYER_DATA).getDouble("X")!=b.getPersistentData().getCompound(UnknownRealm.PLAYER_DATA).getDouble("X"),"independent per-player return data");
        check(command(a,"svrealm leave",0)==1,"non-OP can leave safely");
        check(a.serverLevel()==server.overworld()&&a.position().distanceToSqr(checkpoint.a)<.01,"A returns to its exact origin");
        check(b.level().dimension().equals(UnknownRealm.KEY),"A exit never moves B");
        check(command(a,"svrealm enter",2)==1,"re-entry");
        if (Boolean.getBoolean("shenron.verticalLoopSmoke")) VerticalSpaceLoopDedicatedAssertions.start(a, b);
        a.setGameMode(GameType.SURVIVAL);a.hurt(a.damageSources().genericKill(),Float.MAX_VALUE);
        check(a.isDeadOrDying(),"actual player death in Realm");
        a=server.getPlayerList().respawn(a,false,Entity.RemovalReason.KILLED);a.connection.player=a;acknowledge(a);
        check(a.serverLevel()==server.overworld()&&a.position().distanceToSqr(checkpoint.a)<.01,"native PlayerList death/respawn returns to origin");
        check(!a.getPersistentData().contains(UnknownRealm.PLAYER_DATA),"respawn consumes return state once");
        server.getLevel(UnknownRealm.KEY).setBlock(new BlockPos(5,69,5),Blocks.GOLD_BLOCK.defaultBlockState(),3);
        if (Boolean.getBoolean("shenron.noOxygenSmoke")) {
            var oxygenA = player(UUID.fromString("794e090a-7128-49b3-a42b-c99d09a22709"), "OxygenAlpha", server.overworld(), checkpoint.a, false);
            var oxygenB = player(UUID.fromString("794e090a-7128-49b3-a42b-c99d09a22710"), "OxygenBeta", server.overworld(), checkpoint.b, false);
            NoOxygenDedicatedAssertions.start(oxygenA, oxygenB);
        }
        if (Boolean.getBoolean("shenron.musicSmoke")) UnknownRealmMusicDedicatedAssertions.start(a, b);
        reload=server.reloadResources(server.getPackRepository().getSelectedIds());step=1;
    }

    private static void secondBoot() throws Exception {
        if (Boolean.getBoolean("shenron.altarRepairSmoke")) AltarReconstructionRestartAssertions.checkBeforeTicks(server.getLevel(UnknownRealm.KEY));
        check(server.getLevel(UnknownRealm.KEY).getBlockState(new BlockPos(5,69,5)).is(Blocks.GOLD_BLOCK),"platform/player edits survive real server restart");
        a=player(A,"RealmAlpha",server.overworld(),checkpoint.a,true);
        b=player(B,"RealmBeta",server.getLevel(UnknownRealm.KEY),Vec3.atBottomCenterOf(UnknownRealm.SPAWN),true);
        check(a.serverLevel()==server.overworld()&&b.level().dimension().equals(UnknownRealm.KEY),"player.dat reconnect preserves separate dimensions");
        check(UnknownRealm.safe(b.serverLevel(),b.position()),"safe Realm reconnect retains a safe position");
        check(command(b,"svrealm leave",0)==1&&b.position().distanceToSqr(checkpoint.b)<.01,"return origin survives disconnect and full server restart");
        check(command(b,"svrealm enter",2)==1,"B enters again");
        var airborne = new Vec3(149.5, VerticalSpaceLoop.TOP - 10, 8.5);
        var momentum = new Vec3(.125, -12.75, .0625);
        b.teleportTo(b.serverLevel(),airborne.x,airborne.y,airborne.z,33,-14);
        acknowledge(b);
        b.setDeltaMovement(momentum);
        server.getPlayerList().remove(b);
        b=player(B,"RealmBeta",server.getLevel(UnknownRealm.KEY),Vec3.atBottomCenterOf(UnknownRealm.SPAWN),true);
        check(b.level().dimension().equals(UnknownRealm.KEY)&&b.position().equals(airborne),"airborne reconnect retains position inside loop");
        check(b.getDeltaMovement().equals(momentum)&&b.getYRot()==33&&b.getXRot()==-14,"airborne reconnect retains momentum and look");
        if (Boolean.getBoolean("shenron.verticalLoopSmoke")) {
            b.absMoveTo(airborne.x, -132, airborne.z, 33, -14);
            server.getPlayerList().remove(b);
            b=player(B,"RealmBeta",server.getLevel(UnknownRealm.KEY),Vec3.atBottomCenterOf(UnknownRealm.SPAWN),true);
            acknowledge(b);
            check(b.position().equals(new Vec3(airborne.x, -132 + VerticalSpaceLoop.SPAN, airborne.z))&&b.getDeltaMovement().equals(momentum),
                    "reconnect below the loop wraps once and restores momentum");
            b.absMoveTo(airborne.x, VerticalSpaceLoop.TOP + 1.25, airborne.z, 33, -14);
            server.getPlayerList().remove(b);
            b=player(B,"RealmBeta",server.getLevel(UnknownRealm.KEY),Vec3.atBottomCenterOf(UnknownRealm.SPAWN),true);
            acknowledge(b);
            check(b.position().equals(new Vec3(airborne.x, VerticalSpaceLoop.BOTTOM + 1.25, airborne.z))
                    &&b.getDeltaMovement().equals(momentum), "reconnect above the loop wraps once and restores momentum");
            ShenronMod.LOGGER.info("VERTICAL_LOOP_GD06_RESTART_PASS airborne=true below_seam=true above_seam=true momentum=true");
        }
        var obstructed = new BlockPos(149, 85, 8);
        var realm = b.serverLevel();
        realm.setBlock(obstructed, Blocks.STONE.defaultBlockState(), 3);
        b.absMoveTo(149.5, 85, 8.5, 0, 0);
        server.getPlayerList().remove(b);
        b=player(B,"RealmBeta",realm,Vec3.atBottomCenterOf(UnknownRealm.SPAWN),true);
        acknowledge(b);
        check(UnknownRealm.safe(realm,b.position()),"obstructed reconnect repairs arrival once");
        realm.removeBlock(obstructed,false);
        check(command(b,"svrealm leave",0)==1&&b.position().distanceToSqr(checkpoint.b)<.01,"reconnect preserves original return location");
        check(command(a,"svrealm enter",2)==1,"A enters for unsafe-return check");
        var blocked=BlockPos.containing(checkpoint.a);
        server.overworld().setBlock(blocked,Blocks.STONE.defaultBlockState(),3);
        server.overworld().setBlock(blocked.above(),Blocks.STONE.defaultBlockState(),3);
        check(command(a,"svrealm leave",0)==1&&UnknownRealm.safe(a.serverLevel(),a.position()),"blocked origin returns to nearby safe ground");
        step=2;
    }

    @SubscribeEvent(priority = net.neoforged.bus.api.EventPriority.LOWEST)
    public static void tick(ServerTickEvent.Post event) {
        if(event.getServer()!=server||step==0)return;
        try {
            if(step==1){
                boolean oxygenDone = !Boolean.getBoolean("shenron.noOxygenSmoke") || NoOxygenDedicatedAssertions.advance();
                boolean musicDone = !Boolean.getBoolean("shenron.musicSmoke") || UnknownRealmMusicDedicatedAssertions.advance();
                if(!reload.isDone()){if(++waitTicks>2400)throw new AssertionError("resource reload timed out");return;}
                if (Boolean.getBoolean("shenron.verticalLoopSmoke") && !verticalVerified) {
                    verticalVerified = VerticalSpaceLoopDedicatedAssertions.finished(b);
                    if (!verticalVerified) return;
                }
                if (!oxygenDone || !musicDone) return;
                reload.join();check(server.getLevel(UnknownRealm.KEY)!=null,"dimension remains available after real resource reload");
                if (Boolean.getBoolean("shenron.citySmoke")) ShatteredCityDedicatedAssertions.verifyAfterReload(server.getLevel(UnknownRealm.KEY));
                check(command(b,"svrealm info",2)==1,"commands remain registered after reload");
                check(a.serverLevel()==server.overworld()&&b.level().dimension().equals(UnknownRealm.KEY),"no respawn/teleport loop across ticks");
                if (Boolean.getBoolean("shenron.altarRepairSmoke")) AltarReconstructionRestartAssertions.breakBeforeShutdown(server.getLevel(UnknownRealm.KEY));
                checkpoint.stage=1;checkpoint.setDirty();server.getPlayerList().saveAll();
                server.saveEverything(true,true,true);step=0;
                ShenronMod.LOGGER.info("UNKNOWN_REALM_GD02_FIRST_BOOT_PASS checks={} restart_required=true network_client=UNVERIFIED",checks);
                server.halt(false);
            }else if(step==2&&++waitTicks>=20){
                if (Boolean.getBoolean("shenron.altarRepairSmoke")
                        && !AltarReconstructionRestartAssertions.finished(server.getLevel(UnknownRealm.KEY), waitTicks)) return;
                check(a.serverLevel()==server.overworld()&&b.serverLevel()==server.overworld(),"no entry/exit loop after reconnect and return");
                checkpoint.stage=2;checkpoint.setDirty();server.saveEverything(true,true,true);step=0;
                ShenronMod.LOGGER.info("UNKNOWN_REALM_GD02_RESTART_PASS checks={} death_respawn=true reconnect=true multiplayer_state=true network_client=UNVERIFIED",checks);
                server.halt(false);
            }
        }catch(Throwable error){fail(error);}
    }

    static int command(ServerPlayer player,String command,int permission) throws Exception {
        int result=server.getCommands().getDispatcher().execute(command,player.createCommandSourceStack().withPermission(permission).withSuppressedOutput());
        acknowledge(player);return result;
    }

    static void acknowledge(ServerPlayer player) throws Exception {
        Field position=ServerGamePacketListenerImpl.class.getDeclaredField("awaitingPositionFromClient");position.setAccessible(true);
        if(position.get(player.connection)==null)return;
        Field id=ServerGamePacketListenerImpl.class.getDeclaredField("awaitingTeleport");id.setAccessible(true);
        player.connection.handleAcceptTeleportPacket(new ServerboundAcceptTeleportationPacket(id.getInt(player.connection)));
    }

    @SuppressWarnings("unchecked")
    static ServerPlayer player(UUID uuid,String name,ServerLevel initial,Vec3 position,boolean load) throws Exception {
        var profile=new GameProfile(uuid,name);
        var player=new ServerPlayer(server,initial,profile,ClientInformation.createDefault());
        player.setPos(position);
        if(load){
            CompoundTag saved=server.getPlayerList().load(player).orElseThrow(()->new AssertionError("player.dat missing"));
            var id=ResourceLocation.parse(saved.getString("Dimension"));
            player.setServerLevel(server.getLevel(ResourceKey.create(Registries.DIMENSION,id)));
        }
        // Real ServerPlayer/packet listener, with outbound packets queued in an embedded channel. This tests
        // server gameplay pipelines; it intentionally does not claim a client login handshake.
        var connection=new Connection(PacketFlow.SERVERBOUND);
        new EmbeddedChannel(connection);
        if (Boolean.getBoolean("shenron.musicSmoke")) {
            var id = ShenronMusicPacket.TYPE.id();
            net.neoforged.neoforge.network.registration.ChannelAttributes.setPayloadSetup(connection,
                    new net.neoforged.neoforge.network.registration.NetworkPayloadSetup(Map.of(
                            net.minecraft.network.ConnectionProtocol.PLAY,
                            Map.of(id, new net.neoforged.neoforge.network.registration.NetworkChannel(id,
                                    com.bich.shenron.world.altar.ShenronMusicPacket.PROTOCOL)))));
        }
        new ServerGamePacketListenerImpl(server,connection,player,CommonListenerCookie.createInitial(profile,false)) {
            @Override
            public void send(net.minecraft.network.protocol.Packet<?> packet, net.minecraft.network.PacketSendListener listener) {
                if (!(packet instanceof net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket custom)
                        || custom.payload() instanceof ShenronMusicPacket) {
                    super.send(packet, listener);
                }
            }
        };
        Field players=PlayerList.class.getDeclaredField("players");players.setAccessible(true);
        ((List<ServerPlayer>)players.get(server.getPlayerList())).add(player);
        Field byId=PlayerList.class.getDeclaredField("playersByUUID");byId.setAccessible(true);
        ((Map<UUID,ServerPlayer>)byId.get(server.getPlayerList())).put(uuid,player);
        player.serverLevel().addNewPlayer(player);player.setGameMode(GameType.CREATIVE);
        NeoForge.EVENT_BUS.post(new PlayerEvent.PlayerLoggedInEvent(player));
        return player;
    }

    private static Vec3 natural(int offset) {
        ServerLevel level=server.overworld();BlockPos spawn=level.getSharedSpawnPos().offset(offset,0,0);
        for(int x=0;x<32;x++)for(int z=0;z<32;z++){
            Vec3 point=Vec3.atBottomCenterOf(level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,spawn.offset(x,0,z)));
            if(UnknownRealm.safe(level,point))return point;
        }
        throw new AssertionError("No natural safe fixture near Overworld spawn");
    }
    private static void check(boolean value,String reason){if(!value)throw new AssertionError(reason);checks++;}
    private static void fail(Throwable error){ShenronMod.LOGGER.error("UNKNOWN_REALM_GD02_FAIL step="+step,error);step=0;server.halt(false);throw new AssertionError(error);}
    private static Vec3 point(CompoundTag tag){return new Vec3(tag.getDouble("X"),tag.getDouble("Y"),tag.getDouble("Z"));}
    private static CompoundTag point(Vec3 position){var tag=new CompoundTag();tag.putDouble("X",position.x);tag.putDouble("Y",position.y);tag.putDouble("Z",position.z);return tag;}
    private static final class Checkpoint extends SavedData {
        int stage;Vec3 a=Vec3.ZERO,b=Vec3.ZERO;
        @Override public CompoundTag save(CompoundTag tag,HolderLookup.Provider registries){tag.putInt("Stage",stage);tag.put("A",point(a));tag.put("B",point(b));return tag;}
    }
}
