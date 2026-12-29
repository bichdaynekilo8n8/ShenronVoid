package com.bich.shenron.combat;

import com.bich.shenron.ShenronMod;
import com.bich.shenron.temporal.TemporalDominion;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.level.LevelEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

/** Applies vertical support from the raised floor, through ordinary entity movement. */
@EventBusSubscriber(modid = ShenronMod.MODID)
public final class EarthshatterRiders {
    private static final double SEARCH = EarthshatterWave.Profile.SOVEREIGN.radius() + 1;
    private static final double CONTACT_SLOP = .12;
    private static final Map<ServerLevel, List<EarthshatterSource>> ACTIVE = new IdentityHashMap<>();

    private EarthshatterRiders() { }

    public static void start(ServerLevel level, EarthshatterSource sword) {
        ACTIVE.computeIfAbsent(level, ignored -> new ArrayList<>()).add(sword);
    }

    @SubscribeEvent
    public static void afterServerTick(ServerTickEvent.Post event) {
        if (ACTIVE.isEmpty()) return;
        for (ServerLevel level : event.getServer().getAllLevels()) {
            var swords = ACTIVE.get(level);
            if (swords == null) continue;
            swords.removeIf(sword -> sword.earthshatterOwner(sword.groundImpact()) == null);
            if (swords.isEmpty()) {
                ACTIVE.remove(level);
                continue;
            }
            for (ServerPlayer player : level.players()) {
                // Carry the player after vanilla has processed the movement packets for this tick.
                if (canRide(player) && ride(player, swords, 0) && player.connection != null) player.connection.resetPosition();
            }
        }
    }

    @SubscribeEvent
    public static void unload(LevelEvent.Unload event) {
        if (event.getLevel() instanceof ServerLevel level) ACTIVE.remove(level);
    }

    @SubscribeEvent
    public static void afterPlayerTick(PlayerTickEvent.Post event) {
        var player = event.getEntity();
        if (!player.isLocalPlayer() || !canRide(player)) return;
        var nearby = EarthshatterSource.nearby(player.level(), player.getBoundingBox().inflate(SEARCH, 12, SEARCH));
        // LocalPlayer sends movement before ClientLevel increments its game time.
        ride(player, nearby, 1);
    }

    private static boolean canRide(Player player) {
        return player.isAlive() && !player.isCreative() && !player.isSpectator() && !player.isPassenger()
                && !player.isSleeping() && !player.getAbilities().flying && !player.isFallFlying()
                && !player.isInWaterOrBubble() && !player.isInLava();
    }

    private static boolean ride(Player player, List<EarthshatterSource> swords, float clockOffset) {
        var level = player.level();
        var box = player.getBoundingBox();
        // The server's delta movement can retain an old jump impulse between movement packets.
        double riseSpeed = level.isClientSide ? player.getDeltaMovement().y : player.getKnownMovement().y;
        if (!player.onGround() && riseSpeed > .05) return false;
        double feet = box.minY;
        double support = Double.NEGATIVE_INFINITY;
        for (var sword : swords) {
            var impact = sword.groundImpact();
            var owner = sword.earthshatterOwner(impact);
            double rideRadius = sword.earthshatterProfile().radius() + 1;
            if (owner == null || Math.abs(feet - impact.point().y) > 6
                    || player.position().subtract(impact.point()).horizontalDistanceSqr() > rideRadius * rideRadius
                    || !owner.isValidCombatTarget(player)
                    || TemporalDominion.skip(player)) continue;
            double age = sword.earthshatterAge(impact, clockOffset);
            double previousAge = sword.earthshatterAge(impact, clockOffset - 1);
            var surface = sword.earthshatterSurface(impact, owner);
            for (int x = Mth.floor(box.minX); x <= Mth.floor(Math.nextDown(box.maxX)); x++) {
                for (int z = Mth.floor(box.minZ); z <= Mth.floor(Math.nextDown(box.maxZ)); z++) {
                    var tile = surface.tile(x, z);
                    if (tile == null || !tile.isPresent(level)) continue;
                    double base = tile.pos().getY() + 1;
                    double before = tile.top(previousAge, player.getX(), player.getZ());
                    double now = tile.top(age, player.getX(), player.getZ());
                    if (now <= base && before <= base || feet < base - CONTACT_SLOP) continue;
                    // Either feet already rest on this surface, or the player is landing on it.
                    boolean touching = feet >= Math.min(before, now) - CONTACT_SLOP
                            && feet <= Math.max(before, now) + CONTACT_SLOP;
                    boolean landed = player.yo >= now && feet <= now && feet >= now - .65;
                    if (touching || landed) support = Math.max(support, now);
                }
            }
        }
        if (!Double.isFinite(support)) return false;
        double delta = support - feet;
        if (Math.abs(delta) > 1.0E-6) player.move(MoverType.SELF, new Vec3(0, delta, 0));
        if (Math.abs(player.getY() - support) < .002) {
            player.setOnGround(true);
            player.setDeltaMovement(player.getDeltaMovement().multiply(1, 0, 1));
            player.resetFallDistance();
        }
        return Math.abs(player.getY() - feet) > 1.0E-6;
    }
}
