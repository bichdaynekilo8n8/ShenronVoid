package com.bich.shenron.world.fracture;

import com.bich.shenron.ShenronMod;
import com.bich.shenron.registry.ModSounds;
import com.bich.shenron.world.UnknownRealm;
import com.bich.shenron.world.fracture.GatewayRitualTimeline.Phase;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.AABB;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.entity.EntityTeleportEvent;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;

import static com.bich.shenron.world.fracture.GatewayGeometry.Site;
import static com.bich.shenron.world.fracture.UnknownGatewayPacket.Stage.*;

@EventBusSubscriber(modid = ShenronMod.MODID)
public final class UnknownGateway {
    public static final int DURATION = 900;
    public static final int REOPEN_DURATION = 360;
    public static final int VIEW = 240;
    public static final int QUIET_RADIUS = 120;
    private static final int TRANSFER_COVER = 5;
    private static final int TRANSFER_TIMEOUT = 60;
    private static final String COOLDOWN = "ShenronUnknownGatewayCooldown";
    private static final Map<MinecraftServer, Runtime> RUNTIMES = new WeakHashMap<>();

    private record Failure(Site site, long started, long seed, int at, boolean cancelled, boolean offHand,
                           boolean night, UUID opener, Vec3 launch) { }
    private record Viewer(LevelKey level, UnknownGatewayPacket packet, long sentAt) { }
    private enum LevelKey { OVERWORLD, REALM, OTHER }

    private record Position(ServerPlayer player, ServerLevel level, Vec3 feet, long tick) { }
    private record Transfer(ServerPlayer player, ServerLevel from, Site site, long started,
                            boolean returning, GlobalPos target, GatewayArrivalTicket ticket) { }

    private static final class Runtime {
        final Map<UUID, Viewer> viewers = new HashMap<>();
        final Map<UUID, Position> positions = new HashMap<>();
        final Map<UUID, Transfer> transfers = new HashMap<>();
        final GatewayArrivalTicket arrival = new GatewayArrivalTicket();
        Failure failure;
        long lastAction = Long.MIN_VALUE;
        long exitProbeAt;
        Site overworld;
        Site emergencyExit;

        void refreshExit(ServerLevel realm, long now) {
            if (realm == null || realm.players().isEmpty()) {
                emergencyExit = null;
                exitProbeAt = 0;
                return;
            }
            if (emergencyExit != null && GatewayGeometry.fits(realm, emergencyExit)) return;
            emergencyExit = null;
            if (now < exitProbeAt) return;
            emergencyExit = GatewayGeometry.returnExit(realm, UnknownRealm.arrival(realm));
            exitProbeAt = now + 60;
        }
    }

    private UnknownGateway() { }

    private static Runtime runtime(MinecraftServer server) {
        return RUNTIMES.computeIfAbsent(server, ignored -> new Runtime());
    }

    public static void use(ServerPlayer player, ItemStack stack) {
        var level=player.serverLevel();
        var data=FractureData.get(player.server);
        if (!data.returned || !player.isShiftKeyDown() || !eligible(player)) return;
        if (!data.collected || !RealityFracture.canonical(data,player,stack)
                || RealityFracture.carriedRelic(data,player)!=stack) {
            feedback(player,"relic");
            return;
        }
        if (!RelicEnergy.awakened(data.energyMask)) {
            var missing=RelicEnergy.LIST.stream().filter(energy -> !energy.present(data.energyMask))
                    .map(RelicEnergy::displayName).toList();
            player.displayClientMessage(Component.translatable("message.shenronvoid.gateway.missing_energy",
                    net.minecraft.network.chat.ComponentUtils.formatList(missing,energy -> energy)),true);
            return;
        }
        if (data.convergence!=null) { feedback(player,"converging"); return; }
        var runtime=runtime(player.server);
        var overworld=player.server.overworld();
        long now=overworld.getGameTime();
        if (now==runtime.lastAction) return;
        runtime.lastAction=now;
        if (data.gatewayClosingAt>=0) { feedback(player,"closing"); return; }
        if (opening(data)) {
            collapse(overworld,data,runtime,reserved(data),ritualAge(data,now),now,true,"cancelled");
            return;
        }
        if (data.portal!=null) {
            beginClose(player.server,data,runtime,now);
            feedback(player,"closing");
            return;
        }
        if (level != overworld) { feedback(player, "overworld"); return; }
        if (player.server.getLevel(UnknownRealm.KEY) == null) { feedback(player, "destination"); return; }
        var site = GatewayGeometry.inFront(level, player.blockPosition(), player.getDirection(), player);
        if (site == null) { feedback(player, "space"); return; }
        beginRitual(player, data, runtime, site, stack, now);
    }

    private static void beginRitual(ServerPlayer player,FractureData data,Runtime runtime,Site site,ItemStack stack,long now) {
        data.ritual=GlobalPos.of(Level.OVERWORLD,site.base());
        data.reservedGateway=data.ritual;
        data.ritualFacing=site.facing();
        data.ritualHeight=site.height();
        data.ritualStarted=now;
        data.ritualPausedAt=-1;
        data.ritualDuration=data.opened?REOPEN_DURATION:DURATION;
        data.ritualOpener=player.getUUID();
        data.ritualOffHand=player.getOffhandItem()==stack;
        data.ritualNight = night(player.serverLevel());
        boolean right = (player.getMainArm() == net.minecraft.world.entity.HumanoidArm.RIGHT) != data.ritualOffHand;
        Vec3 forward = Vec3.atLowerCornerOf(player.getDirection().getNormal());
        data.ritualHand = player.getEyePosition().add(0, -.48, 0)
                .add(new Vec3(-forward.z, 0, forward.x).scale(right ? .37 : -.37)).add(forward.scale(.34));
        data.ritualWeatherBeat = -1;
        data.ritualSeed=player.serverLevel().getSeed() ^ site.base().asLong() ^ Long.rotateLeft(now,23);
        runtime.failure=null;
        data.checkpoint(player.server);
        reconcileAll(player.server,data,runtime,now);
    }

    private static boolean night(ServerLevel level) {
        long time = Math.floorMod(level.getDayTime(), 24000);
        return time >= 13000 && time <= 23000;
    }

    static String debug(ServerPlayer player, Phase phase) {
        var level = player.serverLevel();
        if (level.dimension() != Level.OVERWORLD) return "dimension";
        var site = GatewayGeometry.inFront(level, player.blockPosition(), player.getDirection(), player);
        if (site == null) return "space";
        long now = level.getGameTime();
        int age = GatewayRitualTimeline.at(DURATION, phase);
        var snapshot = scene(site, OPENING, age, DURATION, 0, site.base().asLong() ^ now, now-age,
                false, false, 0, night(level), player.getEyePosition().add(0,-.48,0));
        UnknownGatewayPacket.debug(player, snapshot);
        return null;
    }

    private static void feedback(ServerPlayer player, String reason) {
        player.displayClientMessage(Component.translatable("message.shenronvoid.gateway." + reason), true);
    }

    private static boolean opening(FractureData data) {
        return data.ritualStarted >= 0 && data.ritual != null && data.reservedGateway != null;
    }

    // Operator placement skips the Relic ritual, never the aperture or destination checks.
    static String openDirect(ServerLevel level, Site site) {
        var server = level.getServer();
        var data = FractureData.get(server);
        if (opening(data) || data.gatewayClosingAt >= 0) return "busy";
        if (site == null || !GatewayGeometry.fits(level, site)) return "space";
        if (data.portal != null) return "exists";
        var realm = server.getLevel(UnknownRealm.KEY);
        if (realm == null) return "destination";
        var runtime = runtime(server);
        runtime.arrival.preload(realm);
        try {
            // Operator placement has no ritual lead time.
            if (!runtime.arrival.landingReady() && !UnknownRealm.prepareGatewayArrival(realm)) return "destination";
            activate(level, data, runtime, site, level.getGameTime(), false);
            return null;
        } finally {
            runtime.arrival.close();
        }
    }

    static String closeDirect(MinecraftServer server) {
        var data = FractureData.get(server);
        if (data.gatewayClosingAt >= 0) return "busy";
        if (opening(data)) {
            var runtime=runtime(server);
            long now=server.overworld().getGameTime();
            collapse(server.overworld(),data,runtime,reserved(data),ritualAge(data,now),now,true,"cancelled");
            return null;
        }
        if (data.portal == null) return "absent";
        beginClose(server, data, runtime(server), server.overworld().getGameTime());
        return null;
    }

    private static void beginClose(MinecraftServer server, FractureData data, Runtime runtime, long now) {
        runtime.failure = null;
        data.gatewayClosingAt = now;
        runtime.refreshExit(server.getLevel(UnknownRealm.KEY), now);
        data.checkpoint(server);
        reconcileAll(server, data, runtime, now);
    }

    static boolean suppresses(ServerLevel level, Vec3 at) {
        if (level.dimension() != Level.OVERWORLD) return false;
        var data = FractureData.get(level.getServer());
        return opening(data) && data.ritualPausedAt < 0
                && at.distanceToSqr(Vec3.atBottomCenterOf(data.reservedGateway.pos())) <= QUIET_RADIUS * QUIET_RADIUS;
    }

    static void tick(MinecraftServer server, FractureData data, long now) {
        // A command gateway also needs a return path after closing, even before story progression.
        if (!data.opened && data.portal == null && data.gatewayActivatedAt < 0 && !opening(data)
                && (!data.collected || !RelicEnergy.awakened(data.energyMask) || data.convergence != null)) return;
        var runtime = runtime(server);
        var overworld = server.overworld();
        var realm = server.getLevel(UnknownRealm.KEY);
        if (runtime.failure != null && now - runtime.failure.started >= GatewayRitualTimeline.FAILURE) runtime.failure = null;
        if (opening(data)) tickRitual(overworld, data, runtime, realm, now);
        boolean travel = data.opened || data.portal != null || data.gatewayActivatedAt >= 0;
        boolean closed = data.gatewayClosingAt >= 0 && now - data.gatewayClosingAt >= GatewayRitualTimeline.CLOSE;
        if (closed) {
            runtime.overworld = null;
            data.portal = null;
            data.gatewayClosingAt = -1;
            data.checkpoint(server);
        }
        if (closed || now % 10 == 0) {
            if (data.portal==null || data.gatewayClosingAt>=0) runtime.overworld=null;
            else {
                var saved=data.gatewayHeight==0
                        ? GatewayGeometry.adapt(overworld,data.portal.pos(),data.gatewayFacing)
                        : savedSite(data);
                runtime.overworld=saved!=null && GatewayGeometry.fits(overworld,saved) ? saved : null;
                if (data.gatewayHeight==0 && runtime.overworld!=null) {
                    data.gatewayHeight=saved.height();
                    data.setDirty();
                }
            }
            if (travel) runtime.refreshExit(realm, now);
            reconcileAll(server, data, runtime, now);
        }
        if (travel) {
            boolean entrance = runtime.overworld != null && data.gatewayClosingAt < 0;
            boolean exit = realm != null && runtime.emergencyExit != null;
            if (entrance && now > data.gatewayActivatedAt) crossings(runtime, overworld, runtime.overworld, now, false);
            if (exit) crossings(runtime, realm, runtime.emergencyExit, now, true);
            finishTransfers(server, data, runtime, now);
            runtime.positions.clear();
            if (entrance) samplePositions(runtime, overworld, now);
            if (exit) samplePositions(runtime, realm, now);
        }
    }

    private static Site savedSite(FractureData data) {
        return new Site(data.portal.pos(),data.gatewayFacing,
                data.gatewayHeight==0?GatewayGeometry.HEIGHT:data.gatewayHeight);
    }

    private static Site reserved(FractureData data) {
        return new Site(data.reservedGateway.pos(),data.ritualFacing,
                data.ritualHeight==0?GatewayGeometry.MIN_HEIGHT:data.ritualHeight);
    }

    private static int ritualAge(FractureData data,long now) {
        return (int)Math.clamp((data.ritualPausedAt<0?now:data.ritualPausedAt)-data.ritualStarted,0,data.ritualDuration);
    }

    private static void tickRitual(ServerLevel level, FractureData data, Runtime runtime, ServerLevel realm, long now) {
        if (now < data.ritualStarted) return;
        var site = reserved(data);
        var carrier = data.ritualOpener == null ? null : level.getServer().getPlayerList().getPlayer(data.ritualOpener);
        if (carrier != null && (!carrier.isAlive() || carrier.level() != level
                || RealityFracture.carriedRelic(data, carrier).isEmpty())) {
            collapse(level, data, runtime, site, ritualAge(data, now), now, true, "cancelled");
            return;
        }
        if (!GatewayGeometry.loadedForRitual(level,site)) {
            if (data.ritualPausedAt < 0) {
                data.ritualPausedAt = now;
                data.setDirty();
                runtime.arrival.close();
                reconcileAll(level.getServer(), data, runtime, now);
            }
            return;
        }
        if (data.ritualPausedAt >= 0) {
            data.ritualStarted += Math.max(0, now - data.ritualPausedAt);
            data.ritualPausedAt = -1;
            data.setDirty();
            reconcileAll(level.getServer(), data, runtime, now);
        }
        if (data.ritualDuration != DURATION && data.ritualDuration != REOPEN_DURATION) {
            int duration=data.opened ? REOPEN_DURATION : DURATION;
            int priorAge=ritualAge(data,now);
            data.ritualStarted=now-Math.round(priorAge*(double)duration/Math.max(1,data.ritualDuration));
            data.ritualDuration=duration;
            data.ritualNight=night(level);
            data.setDirty();
        }
        if (data.ritualHeight==0) {
            // Old pad rituals resume at the corresponding fraction of the new choreography.
            var adapted=GatewayGeometry.adapt(level,site.base(),site.facing());
            if (adapted==null) {
                collapse(level,data,runtime,site,ritualAge(data,now),now,false,"obstructed");
                return;
            }
            int duration=data.opened?REOPEN_DURATION:DURATION;
            int priorAge=ritualAge(data,now);
            data.ritualStarted=now-Math.round(priorAge*(double)duration/Math.max(1,data.ritualDuration));
            data.ritualDuration=duration;
            data.ritualHeight=adapted.height();
            data.setDirty();
            site=adapted;
        }
        int elapsed=ritualAge(data,now);
        if ((elapsed%5==0 || elapsed==data.ritualDuration) && !GatewayGeometry.fits(level,site)) {
            collapse(level,data,runtime,site,elapsed,now,false,"obstructed");
            return;
        }
        GatewayStorm.tick(level, data, site, elapsed);
        if (elapsed>=GatewayRitualTimeline.at(data.ritualDuration,Phase.CONVERGENCE))
            runtime.arrival.preload(realm);
        if (elapsed < data.ritualDuration) return;
        if (!runtime.arrival.landingReady()) {
            if (realm == null || now - data.ritualStarted - data.ritualDuration > 120)
                collapse(level,data,runtime,site,elapsed,now,false,"destination");
            return;
        }

        activate(level, data, runtime, site, now, true);
    }

    private static void activate(ServerLevel level, FractureData data, Runtime runtime, Site site, long now, boolean ritual) {
        if (ritual) {
            if (!data.opened) data.openedAt = now;
            data.opened = true;
            if (data.ritualOpener != null) FractureAdvancement.DEFYING_REALITY.grant(level.getServer(), data, data.ritualOpener);
            clearRitual(data);
        }
        runtime.failure = null;
        data.gatewayActivatedAt = now;
        data.portal = GlobalPos.of(Level.OVERWORLD, site.base());
        data.gatewayFacing = site.facing();
        data.gatewayHeight = site.height();
        data.checkpoint(level.getServer());
        if (ritual) FracturePacket.broadcast(level.getServer(), data);
        runtime.arrival.close();
        runtime.overworld = site;
        runtime.refreshExit(level.getServer().getLevel(UnknownRealm.KEY), now);
        reconcileAll(level.getServer(), data, runtime, now);
    }

    private static void collapse(ServerLevel level,FractureData data,Runtime runtime,Site site,
                                 int elapsed,long now,boolean cancelled,String reason) {
        int canonical=(int)GatewayRitualTimeline.canonicalAge(Math.max(1,data.ritualDuration),elapsed);
        runtime.failure=new Failure(site,now,data.ritualSeed,canonical,cancelled,data.ritualOffHand,
                data.ritualNight,data.ritualOpener,data.ritualHand);
        var opener=data.ritualOpener;
        runtime.arrival.close();
        clearRitual(data);
        data.checkpoint(level.getServer());
        reconcileAll(level.getServer(),data,runtime,now);
        for (var viewer:level.getServer().getPlayerList().getPlayers())
            if (viewer.getUUID().equals(opener) || viewer.level()==level && sees(viewer,site.base())) feedback(viewer,reason);
    }

    private static void clearRitual(FractureData data) {
        data.ritual=null;
        data.reservedGateway=null;
        data.ritualStarted=-1;
        data.ritualPausedAt=-1;
        data.ritualOpener=null;
        data.ritualHeight=0;
        data.ritualHand=null;
        data.ritualWeatherBeat=-1;
    }

    @SubscribeEvent public static void shutdown(ServerStoppingEvent event) {
        var runtime = RUNTIMES.remove(event.getServer());
        if (runtime != null) {
            runtime.arrival.close();
            runtime.transfers.values().forEach(t -> t.ticket.close());
        }
    }

    @SubscribeEvent public static void logout(PlayerEvent.PlayerLoggedOutEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        var runtime = RUNTIMES.get(player.server);
        if (runtime == null) return;
        var id = player.getUUID();
        runtime.positions.remove(id);
        runtime.viewers.remove(id);
        cancelCarrier(player);
        var transfer = runtime.transfers.remove(id);
        if (transfer != null) transfer.ticket.close();
    }

    private static void cancelCarrier(ServerPlayer player) {
        var data = FractureData.get(player.server);
        if (!opening(data) || !player.getUUID().equals(data.ritualOpener)) return;
        var level = player.server.overworld();
        long now = level.getGameTime();
        collapse(level, data, runtime(player.server), reserved(data), ritualAge(data, now), now, true, "cancelled");
    }

    @SubscribeEvent public static void dimensionChanged(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) cancelCarrier(player);
    }

    @SubscribeEvent public static void teleport(EntityTeleportEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        var runtime = RUNTIMES.get(player.server);
        if (runtime != null) runtime.positions.remove(player.getUUID());
    }

    private static void samplePositions(Runtime runtime, ServerLevel level, long now) {
        for (var player : level.players()) {
            if (canCross(player)) runtime.positions.put(player.getUUID(), new Position(player, level, player.position(), now));
        }
    }

    private static boolean eligible(ServerPlayer player) {
        return player.isAlive() && !player.isSpectator() && !(player instanceof FakePlayer);
    }

    private static void crossings(Runtime runtime, ServerLevel level, Site site, long now, boolean returning) {
        for (var player : level.players()) {
            var id = player.getUUID();
            var before = runtime.positions.get(id);
            if (before == null || before.player != player || before.level != level || before.tick != now - 1
                    || !canCross(player) || runtime.transfers.containsKey(id)
                    || coolingDown(player, now)
                    || !GatewayGeometry.crosses(site, before.feet, player.position(), player.getBbHeight())) continue;
            if (!GatewayGeometry.fits(level, site)) return;
            var realm = level.getServer().getLevel(UnknownRealm.KEY);
            if (!returning && realm == null) return;
            GlobalPos target = returning ? UnknownRealm.gatewayReturnTarget(player)
                    : GlobalPos.of(UnknownRealm.KEY, UnknownRealm.arrival(realm));
            var ticket = new GatewayArrivalTicket();
            ticket.preload(level.getServer().getLevel(target.dimension()), target.pos());
            runtime.transfers.put(id, new Transfer(player, level, site, now, returning, target, ticket));
            UnknownGatewayPacket.transfer(player, UnknownGatewayPacket.Travel.START);
        }
    }

    private static boolean coolingDown(ServerPlayer player, long now) {
        long until = player.getPersistentData().getLong(COOLDOWN);
        return until > now && until <= now + 70;
    }

    private static boolean canCross(ServerPlayer player) {
        return eligible(player) && !player.isPassenger() && !player.isVehicle();
    }

    private static void finishTransfers(MinecraftServer server, FractureData data, Runtime runtime, long now) {
        var iterator = runtime.transfers.values().iterator();
        while (iterator.hasNext()) {
            var t = iterator.next();
            var player = t.player;
            boolean connected = server.getPlayerList().getPlayer(player.getUUID()) == player;
            var active = t.returning ? runtime.emergencyExit : data.gatewayClosingAt < 0 ? runtime.overworld : null;
            boolean valid = connected && player.serverLevel() == t.from && canCross(player) && t.site.equals(active)
                    && now - t.started < TRANSFER_TIMEOUT
                    && player.position().distanceToSqr(t.site.center()) < 18*18;
            boolean moved = false;
            if (valid) {
                if (now - t.started < TRANSFER_COVER
                        || (t.returning ? !UnknownRealm.gatewayReturnReady(server, t.target) : !t.ticket.landingReady())) continue;
                if (!GatewayGeometry.fits(t.from, t.site)) valid = false;
                else if (t.returning && !UnknownRealm.gatewayReturnSafe(player, t.target)
                        && !t.target.equals(UnknownRealm.gatewayEmergencyTarget(server))) {
                    var fallback = UnknownRealm.gatewayEmergencyTarget(server);
                    t.ticket.preload(server.overworld(), fallback.pos());
                    runtime.transfers.replace(player.getUUID(), new Transfer(player, t.from, t.site, t.started,
                            true, fallback, t.ticket));
                    continue;
                } else {
                    try {
                        moved = t.returning ? UnknownRealm.leave(player, t.target)
                                : UnknownRealm.enter(player, GatewayGeometry.landing(t.from, t.site));
                    } catch (RuntimeException failure) {
                        moved = player.serverLevel().dimension().equals(t.target.dimension());
                        ShenronMod.LOGGER.warn("Gateway transfer failed for {}", player.getUUID(), failure);
                    }
                }
            }
            t.ticket.close();
            iterator.remove();
            if (!connected) continue;
            if (moved) {
                player.getPersistentData().putLong(COOLDOWN, now + 70);
                crossed(player, t.returning);
            } else if (player.serverLevel() == t.from && player.isAlive()) feedback(player, "cross_failed");
            UnknownGatewayPacket.transfer(player, moved ? UnknownGatewayPacket.Travel.ARRIVE : UnknownGatewayPacket.Travel.CANCEL);
        }
    }

    private static void crossed(ServerPlayer player, boolean returning) {
        if (!returning) {
            FractureAdvancement.INTO_THE_UNKNOWN.grant(player);
            feedback(player, "return");
        }
        player.playNotifySound(ModSounds.GATEWAY_CROSS.get(), SoundSource.AMBIENT, .8F, 1);
    }

    private static void reconcileAll(MinecraftServer server, FractureData data, Runtime runtime, long now) {
        runtime.viewers.keySet().removeIf(id -> server.getPlayerList().getPlayer(id) == null);
        for (var player : server.getPlayerList().getPlayers()) reconcile(player, data, runtime, now);
    }

    static void sync(ServerPlayer player, FractureData data) {
        var runtime = runtime(player.server);
        var previous = runtime.viewers.remove(player.getUUID());
        long now = player.server.overworld().getGameTime();
        reconcile(player, data, runtime, now);
        if (previous != null && !runtime.viewers.containsKey(player.getUUID()))
            UnknownGatewayPacket.send(player, new UnknownGatewayPacket(null, 0));
    }

    private static void reconcile(ServerPlayer player, FractureData data, Runtime runtime, long now) {
        var level = player.serverLevel();
        LevelKey key = level.dimension() == Level.OVERWORLD ? LevelKey.OVERWORLD
                : level.dimension() == UnknownRealm.KEY ? LevelKey.REALM : LevelKey.OTHER;
        UnknownGatewayPacket.Scene scene = null;
        int resonance = 0;
        UnknownGatewayPacket.Scene existing = null;
        long recall=-1;
        if (player.getUUID().equals(data.holder)) {
            if (data.gatewayClosingAt>=0) recall=data.gatewayClosingAt;
            else if (runtime.failure!=null && runtime.failure.cancelled) recall=runtime.failure.started;
        }
        if (key==LevelKey.OVERWORLD) {
            if (opening(data) && sees(player,data.reservedGateway.pos())) {
                var carrier=data.ritualOpener==null?null:player.server.getPlayerList().getPlayer(data.ritualOpener);
                int actor=carrier!=null && carrier.level()==level && sees(carrier,data.reservedGateway.pos())?carrier.getId():0;
                scene=scene(reserved(data),OPENING,ritualAge(data,now),data.ritualDuration,actor,data.ritualSeed,
                        data.ritualStarted,data.ritualPausedAt>=0,data.ritualOffHand,0,data.ritualNight,data.ritualHand);
            } else if (runtime.failure!=null && sees(player,runtime.failure.site.base())) {
                var f=runtime.failure;
                var carrier=f.opener==null?null:player.server.getPlayerList().getPlayer(f.opener);
                int actor=carrier!=null && carrier.isAlive() && carrier.level()==level ? carrier.getId() : 0;
                scene=scene(f.site,f.cancelled?CANCELLED:FAILED,(int)Math.clamp(now-f.started,0,GatewayRitualTimeline.FAILURE),
                        GatewayRitualTimeline.FAILURE,actor,f.seed,f.started,false,f.offHand,f.at,f.night,f.launch);
            }
            Site active=data.portal!=null && data.gatewayClosingAt>=0?savedSite(data):runtime.overworld;
            if (active!=null && sees(player,active.base())) {
                var plate=idle(active,OPEN,data.gatewayClosingAt,now,data.gatewayActivatedAt);
                if (plate.stage()==CLOSING && data.holder!=null) {
                    var holder=player.server.getPlayerList().getPlayer(data.holder);
                    if (holder!=null && holder.isAlive() && holder.level()==level
                            && holder.distanceToSqr(active.center())<32*32) {
                        var held=RealityFracture.carriedRelic(data,holder);
                        if (!held.isEmpty() && (held==holder.getMainHandItem() || held==holder.getOffhandItem()))
                            plate=scene(active,CLOSING,plate.elapsed(),plate.duration(),holder.getId(),plate.seed(),
                                    plate.serverStart(),false,held==holder.getOffhandItem(),0);
                    }
                }
                if (scene==null) scene=plate;
                else existing=plate;
                if (data.gatewayClosingAt<0 && player.getUUID().equals(data.holder) && !RealityFracture.carriedRelic(data,player).isEmpty())
                    resonance=tier(player.position().distanceTo(active.center()));
            }
        } else if (key==LevelKey.REALM && runtime.emergencyExit!=null && sees(player,runtime.emergencyExit.base())) {
            scene=idle(runtime.emergencyExit,RETURN,-1,now,-1);
        }

        var old = runtime.viewers.get(player.getUUID());
        var packet = new UnknownGatewayPacket(scene,resonance,existing,recall);
        if (old == null ? scene != null || resonance != 0 || recall>=0
                : old.level != key || old.packet.resonance() != resonance || old.packet.recallAt()!=recall || !sameScene(old.packet.scene(), scene)
                || !sameScene(old.packet.existing(), existing)
                || scene != null && scene.stage() == OPENING && now - old.sentAt >= 40) {
            UnknownGatewayPacket.send(player, packet);
            if (scene == null && resonance == 0 && recall<0) runtime.viewers.remove(player.getUUID());
            else runtime.viewers.put(player.getUUID(), new Viewer(key, packet, now));
        }
    }

    private static boolean sameScene(UnknownGatewayPacket.Scene a,UnknownGatewayPacket.Scene b) {
        return a==null || b==null ? a==b : a.stage()==b.stage() && a.base().equals(b.base())
                && a.facing()==b.facing() && a.height()==b.height() && a.seed()==b.seed()
                && a.serverStart()==b.serverStart() && a.paused()==b.paused()
                && a.carrierId()==b.carrierId() && a.offHand()==b.offHand();
    }

    private static UnknownGatewayPacket.Scene idle(Site site,UnknownGatewayPacket.Stage stage,long closing,long now,long activated) {
        boolean close=closing>=0;
        int duration=close?GatewayRitualTimeline.CLOSE:250;
        long start=close?closing:activated;
        int elapsed=start<0?duration:(int)Math.clamp(now-start,0,duration);
        return scene(site,close?CLOSING:stage,elapsed,duration,0,
                site.base().asLong()^Long.rotateLeft(start,19),start,false,false,0);
    }

    private static UnknownGatewayPacket.Scene scene(Site site,UnknownGatewayPacket.Stage stage,int elapsed,int duration,
                                                    int carrier,long seed,long start,boolean paused,boolean hand,int collapseAt) {
        return scene(site,stage,elapsed,duration,carrier,seed,start,paused,hand,collapseAt,false,null);
    }

    private static UnknownGatewayPacket.Scene scene(Site site,UnknownGatewayPacket.Stage stage,int elapsed,int duration,
                                                    int carrier,long seed,long start,boolean paused,boolean hand,int collapseAt,
                                                    boolean night,Vec3 launch) {
        return new UnknownGatewayPacket.Scene(stage,site.base(),site.facing(),site.height(),elapsed,duration,
                carrier,seed,start,paused,hand,collapseAt,night,launch);
    }

    private static boolean sees(ServerPlayer player, BlockPos base) {
        return player.distanceToSqr(Vec3.atBottomCenterOf(base)) <= VIEW * VIEW;
    }

    static int tier(double distance) {
        if (distance < 2) return 5;
        if (distance < 5) return 4;
        if (distance < 12) return 3;
        if (distance < 25) return 2;
        return distance <= 50 ? 1 : 0;
    }
}
