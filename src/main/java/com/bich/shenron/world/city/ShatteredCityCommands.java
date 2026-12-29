package com.bich.shenron.world.city;

import com.bich.shenron.ShenronMod;
import com.bich.shenron.world.UnknownRealm;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

/** Read-only operator locator for navigating the city with existing travel mechanics. */
@EventBusSubscriber(modid = ShenronMod.MODID)
public final class ShatteredCityCommands {
    private ShatteredCityCommands() { }

    @SubscribeEvent
    public static void register(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("svcity").requires(source -> source.hasPermission(2))
                .then(Commands.literal("stats").executes(context -> {
                    var source = context.getSource();
                    var realm = source.getServer().getLevel(UnknownRealm.KEY);
                    if (realm == null || !ShatteredCityGeneration.hasArchipelago(realm)) {
                        source.sendFailure(Component.literal("Mosslorn generator unavailable"));
                        return 0;
                    }
                    var text = statistics(realm, source.getLevel() == realm ? source.getPosition() : Vec3.ZERO);
                    source.sendSuccess(() -> Component.literal(text), false);
                    return 1;
                })).executes(context -> {
            var realm = context.getSource().getServer().getLevel(UnknownRealm.KEY);
            if (realm == null) {
                context.getSource().sendFailure(Component.literal("Unknown Realm is not loaded"));
                return 0;
            }
            var here = context.getSource().getLevel() == realm ? context.getSource().getPosition() : Vec3.ZERO;
            var plan = ShatteredCityGeneration.plan(realm);
            if (Math.max(Math.abs(here.x), Math.abs(here.z)) > ShatteredCityLayout.CITY_LIMIT
                    && ShatteredCityGeneration.hasArchipelago(realm)) {
                var tile = ShatteredCityGeneration.nearestTile(realm, Mth.floor(here.x), Mth.floor(here.z), here.y);
                double centralDistance = centralDistance(realm, plan, here);
                if (tile == null && !Double.isFinite(centralDistance)) {
                    context.getSource().sendFailure(Component.literal("No nearby Mosslorn island inside the world border"));
                    return 0;
                }
                if (tile != null && tile.distanceSquared() < centralDistance) {
                    var island = tile.island();
                    var p = island.marker();
                    var bounds = island.selectedBounds();
                    int distance = (int) Math.sqrt(tile.distanceSquared());
                    String status = switch (ShatteredCityGeneration.tileStatus(realm, tile)) {
                        case PLANNED -> "planned tile, chunk not loaded";
                        case NBT_BLOCKS_FOUND -> "matching Mosslorn blocks in loaded tile";
                        case NO_MATCH_IN_LOADED_CHUNK -> "loaded tile has no matching samples";
                    };
                    context.getSource().sendSuccess(() -> Component.literal("Endless Mosslorn V" + ShatteredCityGeneration.layoutVersion(realm)
                            + " | " + island.style().title + " | " + island.size() + " | " + island.name()
                            + " | id " + Long.toUnsignedString(island.id(), 16)
                            + " | marker " + p.x() + ", " + p.y() + ", " + p.z()
                            + " | bounds Y " + bounds.minY() + ".." + bounds.maxY()
                            + " | nearest tile " + tile.cx() + ", " + tile.cz() + " (" + distance + " blocks) | " + status), false);
                    return 1;
                }
            }
            var library = plan.sourcePoint(770, 129, 610, 11);
            var rail = plan.sourcePoint(179, 129, 804, 12);
            var bridge = plan.sourcePoint(603, 129, 665, 10);
            context.getSource().sendSuccess(() -> Component.literal("Endless Mosslorn V" + ShatteredCityGeneration.layoutVersion(realm) + " | center " + plan.centerX() + ", " + plan.centerZ()
                    + " | Shenron Arena | central city"
                    + "\nLibrary " + marker(library) + " | Rail district " + marker(rail) + " | Broken bridge " + marker(bridge)
                    + "\nCreative flyover: /execute in shenronvoid:the_unknown_realm run tp @s " + library.x() + " 205 " + library.z()), false);
            return 1;
        }));
    }

    // Bounded, read-only sample. Owners count once even across region boundaries.
    private static String statistics(ServerLevel realm, Vec3 here) {
        long start = System.nanoTime();
        int rx = ShatteredCityLayout.regionAt(Mth.floor(here.x));
        int rz = ShatteredCityLayout.regionAt(Mth.floor(here.z));
        int version = ShatteredCityGeneration.layoutVersion(realm);
        int[] bands = new int[6];
        var islands = new java.util.ArrayList<ShatteredCityLayout.Island>();
        int occupied = 0, total = 0, invalid = 0, conflicts = 0;
        for (int x = rx-1; x <= rx+1; x++) for (int z = rz-1; z <= rz+1; z++) {
            var plan = ShatteredCityGeneration.region(realm, x, z);
            islands.addAll(plan.islands());
            for (int cx = x*32-16; cx < x*32+16; cx++) for (int cz = z*32-16; cz < z*32+16; cz++) {
                if (ShatteredCityLayout.centralChunk(cx, cz) || Math.abs(cx*16+8) >= ShatteredCityLayout.WORLD_LIMIT
                        || Math.abs(cz*16+8) >= ShatteredCityLayout.WORLD_LIMIT) continue;
                total++;
                if (!plan.at(cx, cz).isEmpty()) occupied++;
            }
        }
        int gap = version <= ShatteredCityLayout.LEGACY_VERSION ? 16 : ShatteredCityLayout.ISLAND_VERTICAL_GAP;
        int sum = 0, max = 0, over60 = 0;
        for (var a : islands) {
            var p = a.marker();
            bands[ShatteredCityLayout.markerBand(p.y())]++;
            if (!a.bounds().withinWorld()) invalid++;
            long best = Long.MAX_VALUE;
            int delta = 0;
            for (var b : islands) {
                if (a == b) continue;
                if (a.id() < b.id() && ShatteredCityLayout.conflicts(a, b, 0, gap)) conflicts++;
                var q = b.marker();
                long dx = p.x() - q.x(), dz = p.z() - q.z();
                if (dx*dx + dz*dz < best) {
                    best = dx*dx + dz*dz;
                    delta = Math.abs(p.y() - q.y());
                }
            }
            sum += delta;
            max = Math.max(max, delta);
            if (delta >= 60) over60++;
        }
        int n = Math.max(1, islands.size());
        var percentages = java.util.Arrays.stream(bands).mapToObj(k -> Math.round(100.0*k/n) + "%").toList();
        return String.format(java.util.Locale.ROOT,
                "Mosslorn V%d | 3x3 regions | %d islands | %.1f%% terrain | %.1f ms planning + audit%n"
                + "Abyss / low / middle / high / sky / extreme %s%n"
                + "Nearest dY mean %.1f, max %d, >=60 %.1f%% | collisions %d | outside bounds %d",
                version, islands.size(), 100.0*occupied/Math.max(1,total), (System.nanoTime()-start)/1e6,
                percentages, (double)sum/n, max, 100.0*over60/n, conflicts, invalid);
    }

    private static double centralDistance(ServerLevel level, ShatteredCityLayout.Plan plan, Vec3 position) {
        var border = level.getWorldBorder();
        double best = Double.POSITIVE_INFINITY;
        for (var at : plan.placements().values()) {
            var placement = at.getFirst();
            int x = placement.cx() * 16, z = placement.cz() * 16;
            if (x < border.getMinX() || x + 16 > border.getMaxX() || z < border.getMinZ() || z + 16 > border.getMaxZ()) continue;
            double dx = position.x - Math.clamp(position.x, x, x + 16);
            double dz = position.z - Math.clamp(position.z, z, z + 16);
            best = Math.min(best, dx * dx + dz * dz);
        }
        return best;
    }

    private static String marker(ShatteredCityLayout.Point point) {
        return point.x() + ", " + point.z();
    }
}
