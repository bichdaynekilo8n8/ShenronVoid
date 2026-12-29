package com.bich.shenron.world.fracture;

import com.bich.shenron.ShenronMod;
import com.bich.shenron.registry.ModSounds;
import com.bich.shenron.world.UnknownRealm;
import com.bich.shenron.world.fracture.GatewayRitualTimeline.Phase;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.GlobalPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;

import static com.bich.shenron.world.fracture.GatewayGeometry.Site;
import static com.bich.shenron.world.fracture.UnknownGatewayPacket.Stage.*;

@EventBusSubscriber(modid = ShenronMod.MODID)

public final class UnknownGateway {
    public static final int DURATION = 1500;
    public static final int REOPEN_DURATION = 720;
    public static final int VIEW = 240;
    public static final int QUIET_RADIUS = 120;
    static final int LEGACY_DURATION = 300;
    private static final int PREVIEW_TICKS = 240;
    private static final String COOLDOWN = "ShenronUnknownGatewayCooldown";
    private static final Map<MinecraftServer, Runtime> RUNTIMES = new WeakHashMap<>();

    private record Preview(Site site, List<BlockPos> pads, boolean close, long started, UUID seal) { }
    private record Failure(Site site, List<BlockPos> pads, long started, long seed, int at, int ritualDuration) { }
    private record Viewer(LevelKey level, UnknownGatewayPacket packet, long sentAt) { }
    private enum LevelKey { OVERWORLD, REALM, OTHER }

    private static final class Runtime {
        final Map<UUID, Viewer> viewers = new HashMap<>();
        final Map<UUID, Preview> previews = new HashMap<>();
        ImmersiveGatewayBridge.Link live = new ImmersiveGatewayBridge.Link();
        ImmersiveGatewayBridge.Link forming = new ImmersiveGatewayBridge.Link();
        Failure failure;
        long thunderAt = -1;
        long lastThunderAt = -1;
        long exitProbeAt;
        Site overworld;
        Site emergencyExit;

        // Only the active IP pair owns the return aperture while it exists, including its closing animation.
        void refreshExit(ServerLevel realm, long now, boolean closing) {
            if (live.attached() || realm == null || realm.players().isEmpty()) {
                emergencyExit = null;
                exitProbeAt = 0;
                return;
            }
            if (emergencyExit != null && GatewayGeometry.fits(realm, emergencyExit)) return;
            // IP retires an almost-zero-width aperture a few ticks before CLOSE.
            // Finish that transition before advertising a new return route.
            if (emergencyExit == null && (closing || now < exitProbeAt)) return;
            emergencyExit = GatewayGeometry.legacyExit(realm, UnknownRealm.arrival(realm));
            exitProbeAt = now + 60;
        }
    }

    private UnknownGateway() { }

    private static Runtime runtime(MinecraftServer server) {
        return RUNTIMES.computeIfAbsent(server, ignored -> new Runtime());
    }

    public static void use(ServerPlayer player, BlockPos surface, ItemStack stack) {
        var level = player.serverLevel();
        var data = FractureData.get(player.server);
        if (!data.returned) return;
        if (!player.isShiftKeyDown() || level.dimension() != Level.OVERWORLD || !eligible(player)
                || !player.canInteractWithBlock(surface, 1)) {
            feedback(player, "overworld");
            return;
        }
        if (!data.collected || !RealityFracture.canonical(data, player, stack)
                || RealityFracture.carriedRelic(data, player) != stack) {
            feedback(player, "relic");
            return;
        }
        if (!RelicEnergy.awakened(data.energyMask)) {
            var missing = RelicEnergy.LIST.stream().filter(energy -> !energy.present(data.energyMask))
                    .map(RelicEnergy::displayName).toList();
            player.displayClientMessage(Component.translatable("message.shenronvoid.gateway.missing_energy",
                    net.minecraft.network.chat.ComponentUtils.formatList(missing, energy -> energy)), true);
            return;
        }
        if (data.convergence != null) { feedback(player, "converging"); return; }
        if (opening(data) || data.gatewayClosingAt >= 0) { feedback(player, "ritual"); return; }

        var runtime = runtime(player.server);
        var base = surface.above();
        long now = level.getGameTime();
        boolean close = data.portal != null && data.portal.pos().equals(base);
        var view = runtime.previews.get(player.getUUID());
        if (view != null && view.site.base().equals(base) && view.close == close
                && view.seal.equals(data.seal) && now - view.started < PREVIEW_TICKS) {
            if (now - view.started < 5) return;
            if (close) {
                beginClose(player.server, data, runtime, now);
                feedback(player, "closing");
                return;
            }
            runtime.previews.clear();
            if (!valid(level, view.site, view.pads)) {
                feedback(player, "obstructed");
                reconcile(player, data, runtime, now);
                return;
            }
            data.ritual = GlobalPos.of(Level.OVERWORLD, base);
            data.reservedGateway = data.ritual;
            data.ritualFacing = view.site.facing();
            data.ritualPads = view.pads;
            data.ritualStarted = now;
            data.ritualDuration = data.opened ? REOPEN_DURATION : DURATION;
            data.ritualOpener = player.getUUID();
            data.ritualOffHand = player.getOffhandItem() == stack;
            data.ritualSeed = level.getSeed() ^ base.asLong() ^ Long.rotateLeft(now, 23);
            runtime.failure = null;
            data.checkpoint(player.server);
            reconcileAll(player.server, data, runtime, now);
            return;
        }

        var site = new Site(base, close ? data.gatewayFacing : player.getDirection().getOpposite(), close && data.gatewayLegacy);
        var pads = close ? List.<BlockPos>of() : GatewayGeometry.pads(level, site);
        if (!close && pads.size() != GatewayGeometry.POINTS) {
            runtime.previews.put(player.getUUID(), new Preview(site, pads, false, now, data.seal));
            feedback(player, "space");
            reconcile(player, data, runtime, now);
            return;
        }
        runtime.previews.put(player.getUUID(), new Preview(site, pads, close, now, data.seal));
        feedback(player, close ? "confirm_close" : data.portal == null ? "preview" : "preview_move");
        reconcile(player, data, runtime, now);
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
        if (data.portal != null && data.portal.pos().equals(site.base())) return "exists";
        var realm = server.getLevel(UnknownRealm.KEY);
        if (realm == null) return "destination";
        var runtime = runtime(server);
        runtime.forming.preload(realm);
        // The normal ritual warms this chunk over hundreds of ticks. A direct open has no lead time.
        if (!runtime.forming.landingReady()) realm.getChunkAt(UnknownRealm.arrival(realm));
        if (!runtime.forming.landingReady()) {
            runtime.forming.close();
            return "destination";
        }
        activate(level, data, runtime, site, level.getGameTime(), false);
        return null;
    }

    static String closeDirect(MinecraftServer server) {
        var data = FractureData.get(server);
        if (opening(data) || data.gatewayClosingAt >= 0) return "busy";
        if (data.portal == null) return "absent";
        beginClose(server, data, runtime(server), server.overworld().getGameTime());
        return null;
    }

    private static void beginClose(MinecraftServer server, FractureData data, Runtime runtime, long now) {
        runtime.previews.clear();
        runtime.failure = null;
        data.gatewayClosingAt = now;
        if (runtime.live.attached()) runtime.live.update(server.overworld(),
                new Site(data.portal.pos(), data.gatewayFacing, data.gatewayLegacy), 1, false);
        runtime.refreshExit(server.getLevel(UnknownRealm.KEY), now, true);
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
        if (!data.opened && data.gatewayActivatedAt < 0 && !opening(data)
                && (!data.collected || !RelicEnergy.awakened(data.energyMask) || data.convergence != null)) return;
        var runtime = runtime(server);
        var overworld = server.overworld();
        var realm = server.getLevel(UnknownRealm.KEY);
        if (runtime.failure != null && now - runtime.failure.started >= GatewayRitualTimeline.FAILURE) runtime.failure = null;
        if (opening(data)) tickRitual(overworld, data, runtime, realm, now);
        boolean travel = data.opened || data.gatewayActivatedAt >= 0;
        boolean closed = data.gatewayClosingAt >= 0 && now - data.gatewayClosingAt >= GatewayRitualTimeline.CLOSE;
        if (closed) {
            runtime.live.close();
            runtime.overworld = null;
            data.portal = null;
            data.gatewayClosingAt = -1;
            data.checkpoint(server);
        }
        if (closed || now % 10 == 0) {
            runtime.previews.entrySet().removeIf(entry -> {
                var player = server.getPlayerList().getPlayer(entry.getKey());
                return player == null || player.level() != overworld || now - entry.getValue().started >= PREVIEW_TICKS
                        || !entry.getValue().seal.equals(data.seal);
            });
            var saved = data.portal == null ? null : new Site(data.portal.pos(), data.gatewayFacing, data.gatewayLegacy);
            runtime.overworld = saved != null && GatewayGeometry.fits(overworld, saved) ? saved : null;
            boolean nearby = runtime.overworld != null && (overworld.players().stream().anyMatch(p -> sees(p, saved.base()))
                    || realm != null && realm.players().stream().anyMatch(p -> sees(p,
                            runtime.live.arrival() == null ? UnknownRealm.arrival(realm) : runtime.live.arrival().base())));
            if (nearby && immersiveAvailable()) {
                runtime.live.preload(realm);
                double spread = data.gatewayClosingAt < 0 ? 1 : 1 - GatewayRitualTimeline.ease(now - data.gatewayClosingAt, 0, GatewayRitualTimeline.CLOSE);
                runtime.live.update(overworld, saved, spread, data.gatewayClosingAt < 0);
            } else runtime.live.close();
            if (travel) runtime.refreshExit(realm, now, data.gatewayClosingAt >= 0);
            reconcileAll(server, data, runtime, now);
        }
        if (travel) {
            if (!runtime.live.attached()) {
                if (runtime.overworld != null && data.gatewayClosingAt < 0)
                    crossings(overworld, runtime.overworld, now, false);
                if (realm != null && runtime.emergencyExit != null) crossings(realm, runtime.emergencyExit, now, true);
            }
            if (data.gatewayClosingAt < 0) thunder(overworld, runtime, now);
        }
    }

    private static Site reserved(FractureData data) {
        return new Site(data.reservedGateway.pos(), data.ritualFacing, data.ritualDuration == LEGACY_DURATION);
    }

    private static boolean valid(ServerLevel level, Site site, List<BlockPos> pads) {
        if (!GatewayGeometry.fits(level, site)) return false;
        if (site.legacy()) return true;
        return pads.size() == GatewayGeometry.POINTS && pads.stream().allMatch(pad -> GatewayGeometry.padFits(level, pad));
    }

    private static void tickRitual(ServerLevel level, FractureData data, Runtime runtime, ServerLevel realm, long now) {
        if (now < data.ritualStarted) return;
        var site = reserved(data);
        if (!GatewayGeometry.loadedForRitual(level, site, data.ritualPads)) {
            if (data.ritualPausedAt < 0) {
                data.ritualPausedAt = now;
                data.setDirty();
                runtime.forming.close();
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
        int elapsed = (int) Math.clamp(now - data.ritualStarted, 0, data.ritualDuration);
        if (elapsed % 10 == 0 || elapsed == data.ritualDuration) {
            if (!valid(level, site, data.ritualPads)) {
                failRitual(level, data, runtime, site, elapsed, now, "obstructed");
                return;
            }
        }
        if (elapsed >= GatewayRitualTimeline.at(data.ritualDuration, Phase.CONVERGENCE)) {
            runtime.forming.preload(realm);
            if (elapsed % 4 == 0 || elapsed == data.ritualDuration)
                runtime.forming.preview(level, site, GatewayRitualTimeline.aperture(data.ritualDuration, elapsed));
        }
        if (elapsed < data.ritualDuration) return;
        if (!runtime.forming.destinationSafe() && !runtime.forming.landingReady()) {
            if (realm == null || now - data.ritualStarted - data.ritualDuration > 120)
                failRitual(level, data, runtime, site, elapsed, now, "destination");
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
        runtime.previews.clear();
        runtime.failure = null;
        data.gatewayActivatedAt = now;
        data.portal = GlobalPos.of(Level.OVERWORLD, site.base());
        data.gatewayFacing = site.facing();
        data.gatewayLegacy = site.legacy();
        data.checkpoint(level.getServer());
        if (ritual) FracturePacket.broadcast(level.getServer(), data);
        runtime.live.close();
        runtime.live = runtime.forming;
        runtime.forming = new ImmersiveGatewayBridge.Link();
        runtime.overworld = site;
        runtime.thunderAt = -1;
        runtime.lastThunderAt = -1;
        if (!runtime.live.update(level, site, 1, true) && immersiveAvailable())
            ShenronMod.LOGGER.info("Unknown Gateway at {}: no safe immersive aperture. Safe travel fallback active.", site.base());
        if (!immersiveAvailable()) runtime.live.close();
        runtime.refreshExit(level.getServer().getLevel(UnknownRealm.KEY), now, false);
        reconcileAll(level.getServer(), data, runtime, now);
    }

    private static void failRitual(ServerLevel level, FractureData data, Runtime runtime, Site site,
                                   int elapsed, long now, String reason) {
        runtime.failure = new Failure(site, data.ritualPads, now, data.ritualSeed, elapsed, data.ritualDuration);
        runtime.forming.close();
        clearRitual(data);
        data.checkpoint(level.getServer());
        reconcileAll(level.getServer(), data, runtime, now);
        for (var viewer : level.players()) if (sees(viewer, site.base())) feedback(viewer, reason);
    }

    private static void clearRitual(FractureData data) {
        data.ritual = null;
        data.reservedGateway = null;
        data.ritualStarted = -1;
        data.ritualPausedAt = -1;
        data.ritualOpener = null;
        data.ritualPads = List.of();
    }

    private static void thunder(ServerLevel level, Runtime runtime, long now) {
        var site = runtime.overworld;
        if (site == null) { runtime.thunderAt = -1; return; }
        if (runtime.thunderAt < 0) runtime.thunderAt = now + 500 + level.random.nextInt(701);
        if (now < runtime.thunderAt) return;
        var center = Vec3.atBottomCenterOf(site.base());
        if (level.canSeeSky(site.base().above(3))
                && level.players().stream().anyMatch(p -> p.distanceToSqr(center) <= 50 * 50)) {
            runtime.thunderAt = now + 500 + level.random.nextInt(701);
            // Encode the most recent event separately. The cue is positional and delivered only once.
            runtime.lastThunderAt = now;
            reconcileAll(level.getServer(), FractureData.get(level.getServer()), runtime, now);
        } else runtime.thunderAt = now + 40;
    }

    public static boolean immersiveAvailable() { return ImmersiveGatewayBridge.available(); }

    public static boolean immersiveTag(String tag) { return ImmersiveGatewayPortals.TAG.equals(tag); }

    public static boolean immersiveEligible(Entity portal, Entity traveler) {
        if (!(traveler instanceof net.minecraft.world.entity.player.Player) || !traveler.isAlive()
                || traveler.isSpectator() || traveler.isPassenger() || traveler.isVehicle()) return false;
        if (!(traveler instanceof ServerPlayer player) || !(portal.level() instanceof ServerLevel origin)) return true;
        var data = FractureData.get(origin.getServer());
        var runtime = runtime(origin.getServer());
        return eligible(player) && data.gatewayClosingAt < 0 && data.portal != null && runtime.live.attached()
                && runtime.live.destinationSafe() && runtime.overworld != null
                && GatewayGeometry.portalApproach(origin.getServer().overworld(), runtime.overworld)
                && player.getPersistentData().getLong(COOLDOWN) <= origin.getGameTime();
    }

    public static void immersiveCrossed(Entity portal, Entity traveler) {
        if (!(traveler instanceof ServerPlayer player) || !(portal.level() instanceof ServerLevel origin)
                || player.serverLevel() == origin) return;
        var site = runtime(origin.getServer()).overworld;
        player.getPersistentData().putLong(COOLDOWN, origin.getGameTime() + 70);
        UnknownRealm.gatewayCrossed(player, origin, site == null || origin.dimension() == UnknownRealm.KEY
                ? null : GatewayGeometry.landing(origin, site));
        crossed(player, origin.dimension() == UnknownRealm.KEY);
    }

    @SubscribeEvent public static void removeSavedPortals(EntityJoinLevelEvent event) {
        if (!event.loadedFromDisk() || !(event.getLevel() instanceof ServerLevel level)
                || !ImmersiveGatewayBridge.available()) return;
        if (ImmersiveGatewayPortals.isManaged(event.getEntity())) event.setCanceled(true);
        else VanillaPortalFrames.onLoad(level, event.getEntity());
    }

    @SubscribeEvent public static void shutdown(ServerStoppingEvent event) {
        var runtime = RUNTIMES.remove(event.getServer());
        if (runtime != null) {
            runtime.live.close();
            runtime.forming.close();
        }
    }

    private static boolean eligible(ServerPlayer player) {
        return player.isAlive() && !player.isSpectator() && !(player instanceof FakePlayer);
    }

    private static boolean intersects(ServerPlayer player, Site site) {
        var center = Vec3.atBottomCenterOf(site.base());
        var box = player.getBoundingBox();
        boolean x = site.facing().getAxis() == Direction.Axis.X;
        double half = site.legacy() ? .89 : GatewayGeometry.HALF_WIDTH;
        double depth = site.legacy() ? .26 : .45;
        double dx = x ? depth : half, dz = x ? half : depth;
        double height = site.legacy() ? 2.65 : GatewayGeometry.HEIGHT;
        if (!box.intersects(new AABB(center.x - dx, center.y + .05, center.z - dz, center.x + dx, center.y + height, center.z + dz)))
            return false;
        if (site.legacy()) return true;
        var tangent = site.facing().getClockWise();
        var delta = player.position().subtract(center);
        double localX = x ? -delta.z * tangent.getStepZ() : -delta.x * tangent.getStepX();
        double y = Math.clamp(delta.y + Math.min(1, box.getYsize() * .55), .08, GatewayGeometry.HEIGHT);
        return Math.abs(localX - GatewayGeometry.drift(y)) <= GatewayGeometry.width(y) + .12;
    }

    private static void crossings(ServerLevel level, Site site, long now, boolean returning) {
        var travelers = level.getPlayers(p -> eligible(p) && !p.isPassenger() && !p.isVehicle()
                && p.getPersistentData().getLong(COOLDOWN) <= now && intersects(p, site));
        if (travelers.isEmpty() || !GatewayGeometry.fits(level, site)) return;
        Vec3 landing = returning ? null : GatewayGeometry.landing(level, site);
        if (!returning && landing == null) return;
        for (var player : travelers) {
            player.getPersistentData().putLong(COOLDOWN, now + 70);
            if (returning ? UnknownRealm.leave(player) : UnknownRealm.enter(player, landing)) crossed(player, returning);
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
        if (key == LevelKey.OVERWORLD) {
            var preview = runtime.previews.get(player.getUUID());
            if (opening(data) && sees(player, data.reservedGateway.pos())) {
                boolean paused = data.ritualPausedAt >= 0;
                int elapsed = (int) Math.clamp((paused ? data.ritualPausedAt : now) - data.ritualStarted, 0, data.ritualDuration - 1);
                var carrier = data.ritualOpener == null ? null : player.server.getPlayerList().getPlayer(data.ritualOpener);
                int projectionTarget = carrier != null && carrier.level() == level
                        && carrier.distanceToSqr(Vec3.atBottomCenterOf(data.reservedGateway.pos())) <= 72 * 72 ? carrier.getId() : 0;
                scene = new UnknownGatewayPacket.Scene(OPENING, data.reservedGateway.pos(), data.ritual.pos(),
                        data.ritualFacing, elapsed, data.ritualDuration, data.ritualPads, projectionTarget,
                        data.ritualDuration == LEGACY_DURATION, data.ritualSeed, paused, runtime.forming.attached(), true, data.ritualOffHand);
            } else if (runtime.failure != null && sees(player, runtime.failure.site.base())) {
                var fail = runtime.failure;
                scene = new UnknownGatewayPacket.Scene(FAILED, fail.site.base(), fail.site.base(),
                        fail.site.facing(), (int) Math.clamp(now - fail.started, 0, GatewayRitualTimeline.FAILURE),
                        GatewayRitualTimeline.FAILURE,
                        fail.pads, fail.at * DURATION / fail.ritualDuration, fail.site.legacy(), fail.seed, false, false, true, false);
            } else if (preview != null && now >= preview.started && now - preview.started < PREVIEW_TICKS
                    && sees(player, preview.site.base())) {
                scene = new UnknownGatewayPacket.Scene(preview.close ? CLOSE_PREVIEW : PREVIEW, preview.site.base(),
                        preview.site.base(), preview.site.facing(), (int) (now - preview.started), PREVIEW_TICKS, preview.pads, 0,
                        preview.site.legacy(), preview.started ^ preview.site.base().asLong(), false, false,
                        preview.close || valid(level, preview.site, preview.pads), false);
            }
            if (runtime.overworld != null && sees(player, runtime.overworld.base())) {
                var holder = data.gatewayClosingAt < 0 || data.holder == null ? null
                        : player.server.getPlayerList().getPlayer(data.holder);
                int recipient = holder != null && holder.level() == level ? holder.getId() : 0;
                var active = idle(runtime.overworld, OPEN, runtime.live.attached(), data.gatewayClosingAt,
                        now, runtime.lastThunderAt, data.gatewayActivatedAt, recipient);
                if (scene == null) scene = active;
                else if (scene.stage() != CLOSE_PREVIEW) existing = active;
                if (data.gatewayClosingAt < 0 && player.getUUID().equals(data.holder) && !RealityFracture.carriedRelic(data, player).isEmpty()) {
                    resonance = tier(player.position().distanceTo(Vec3.atBottomCenterOf(runtime.overworld.base())));

                }
            }
        } else if (key == LevelKey.REALM) {
            boolean paired = runtime.live.attached();
            Site exit = paired ? runtime.live.arrival() : runtime.emergencyExit;
            if (exit != null && sees(player, exit.base()))
                scene = idle(exit, RETURN, paired, paired ? data.gatewayClosingAt : -1,
                        now, -1, paired ? data.gatewayActivatedAt : -1, 0);
        }

        var old = runtime.viewers.get(player.getUUID());
        var packet = new UnknownGatewayPacket(scene, resonance, existing);
        if (old == null ? scene != null || resonance != 0
                : old.level != key || old.packet.resonance() != resonance || !sameScene(old.packet.scene(), scene)
                || !sameScene(old.packet.existing(), existing)
                || scene != null && scene.stage() == OPENING && now - old.sentAt >= 40) {
            UnknownGatewayPacket.send(player, packet);
            if (scene == null && resonance == 0) runtime.viewers.remove(player.getUUID());
            else runtime.viewers.put(player.getUUID(), new Viewer(key, packet, now));
        }
    }

    private static boolean sameScene(UnknownGatewayPacket.Scene a, UnknownGatewayPacket.Scene b) {
        return a == null || b == null ? a == b : a.stage() == b.stage() && a.base().equals(b.base())
                && a.facing() == b.facing() && a.carrierId() == b.carrierId() && a.pads().equals(b.pads())
                && a.seed() == b.seed() && a.paused() == b.paused() && a.immersive() == b.immersive()
                && a.valid() == b.valid() && a.offHand() == b.offHand();
    }

    private static UnknownGatewayPacket.Scene idle(Site site, UnknownGatewayPacket.Stage stage, boolean immersive,
                                                     long closing, long now, long thunder, long activated, int recipient) {
        boolean close = closing >= 0;
        int duration = close ? GatewayRitualTimeline.CLOSE : 250;
        int elapsed = activated < 0 && !close ? duration : (int) Math.clamp(now - (close ? closing : activated), 0, duration);
        return new UnknownGatewayPacket.Scene(close ? CLOSING : stage, site.base(), site.base(), site.facing(),
                elapsed, duration, List.of(),
                close ? recipient : thunder >= 0 && now - thunder <= 30 ? (int) thunder : 0, site.legacy(),
                site.base().asLong() ^ site.facing().ordinal(), false, immersive, true, false);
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
