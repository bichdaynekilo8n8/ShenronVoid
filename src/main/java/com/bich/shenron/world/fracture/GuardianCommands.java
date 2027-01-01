package com.bich.shenron.world.fracture;

import com.bich.shenron.world.ChunkAvailability;
import com.bich.shenron.mixin.reborn.EnderDragonFightAccessor;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.commands.arguments.coordinates.BlockPosArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.entity.boss.enderdragon.phases.EnderDragonPhase;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.FakePlayer;

import java.util.function.BiFunction;

public final class GuardianCommands {
    private static final String KEY = "commands.shenronvoid.guardian.";

    private GuardianCommands() {}

    public static void register(LiteralArgumentBuilder<CommandSourceStack> root,
                                LiteralArgumentBuilder<CommandSourceStack> summon) {
        root.then(target("relic", (s, p) -> relic(s, p, false))
                .then(target("full", (s, p) -> relic(s, p, true))));
        root.then(Commands.literal("gateway")
                .then(openGateway("open"))
                .then(debugGateway())
                .then(Commands.literal("close").executes(c -> closeGateway(c.getSource()))));
        summon.then(openGateway("gateway"));
        root.then(Commands.literal("close").then(Commands.literal("gateway")
                .executes(c -> closeGateway(c.getSource()))));
        summon.then(target("warden", (s, p) -> summon(s, p, RelicEnergy.ABYSSAL)));
        summon.then(target("wither", (s, p) -> summon(s, p, RelicEnergy.DESTRUCTION)));
        summon.then(target("ender_dragon", (s, p) -> summon(s, p, RelicEnergy.ETERNITY)));
    }

    private static LiteralArgumentBuilder<CommandSourceStack> debugGateway() {
        var debug = Commands.literal("phase").requires(source -> source.hasPermission(2));
        for (var phase : GatewayRitualTimeline.Phase.values()) {
            debug.then(Commands.literal(phase.name().toLowerCase(java.util.Locale.ROOT)).executes(context -> {
                var source = context.getSource();
                String error = UnknownGateway.debug(source.getPlayerOrException(), phase);
                if (error != null) return gatewayError(source, error);
                source.sendSuccess(() -> Component.literal("Gateway cinematic " + phase.name()), false);
                return 1;
            }));
        }
        return debug;
    }

    private static LiteralArgumentBuilder<CommandSourceStack> openGateway(String name) {
        return Commands.literal(name).executes(c -> openGateway(c.getSource(), null))
                .then(Commands.argument("pos", BlockPosArgument.blockPos()).executes(c ->
                        openGateway(c.getSource(), BlockPosArgument.getLoadedBlockPos(c, "pos"))));
    }

    private static int openGateway(CommandSourceStack source, BlockPos pos) {
        var level = source.getLevel();
        if (level.dimension() != Level.OVERWORLD) return gatewayError(source, "dimension");
        var forward = Direction.fromYRot(source.getRotation().y);
        var site = pos == null ? GatewayGeometry.inFront(level, BlockPos.containing(source.getPosition()), forward)
                : GatewayGeometry.adapt(level,pos,forward.getOpposite());
        String error = UnknownGateway.openDirect(level, site);
        if (error != null) return gatewayError(source, error);
        source.sendSuccess(() -> Component.translatable("commands.shenronvoid.gateway.opened",
                site.base().getX(), site.base().getY(), site.base().getZ()), true);
        return 1;
    }

    private static int closeGateway(CommandSourceStack source) {
        String error = UnknownGateway.closeDirect(source.getServer());
        if (error != null) return gatewayError(source, error);
        source.sendSuccess(() -> Component.translatable("message.shenronvoid.gateway.closing"), true);
        return 1;
    }

    private static int gatewayError(CommandSourceStack source, String key) {
        source.sendFailure(Component.translatable("commands.shenronvoid.gateway." + key));
        return 0;
    }

    private static LiteralArgumentBuilder<CommandSourceStack> target(String name,
            BiFunction<CommandSourceStack, ServerPlayer, Integer> action) {
        return Commands.literal(name)
                .executes(c -> action.apply(c.getSource(), c.getSource().getPlayerOrException()))
                .then(Commands.argument("player", EntityArgument.player())
                        .executes(c -> action.apply(c.getSource(), EntityArgument.getPlayer(c, "player"))));
    }

    private static int fail(CommandSourceStack source, String key) {
        source.sendFailure(Component.translatable(KEY + key));
        return 0;
    }

    private static boolean unavailable(ServerPlayer p) {
        return !p.isAlive() || p.isSpectator() || p instanceof FakePlayer;
    }

    private static int relic(CommandSourceStack source, ServerPlayer player, boolean fullyCharged) {
        if (unavailable(player)) return fail(source, "player");
        String result = RealityFracture.grantRelic(player, fullyCharged);
        if (!result.equals("granted") && !result.equals("unlocked")) return fail(source, result);
        source.sendSuccess(() -> Component.translatable(KEY + (fullyCharged ? "charged" : result),
                player.getDisplayName()), true);
        return 1;
    }

    private static int summon(CommandSourceStack source, ServerPlayer player, RelicEnergy energy) {
        if (unavailable(player)) return fail(source, "player");
        var level = player.serverLevel();
        if (level.dimension() != energy.realm()) return fail(source, energy.key());
        if (level.getDifficulty() == net.minecraft.world.Difficulty.PEACEFUL && energy.closed())
            return fail(source, "peaceful");
        var data = FractureData.get(player.server);
        if (data.returnStart >= 0 || data.dyingDragon != null && !data.fractured) return fail(source, "cinematic");
        if (GuardiansOfReality.busy(data, energy) || data.essences.containsKey(energy)
                || data.parties.containsKey(player.getUUID()) || data.returns.containsKey(player.getUUID())
                || data.domains.values().stream().anyMatch(d -> d.leased() && d.members.containsKey(player.getUUID())))
            return fail(source, "busy");

        Mob boss;
        if (energy == RelicEnergy.ETERNITY) {
            int radius = Math.min(128, DomainConfig.of(energy).radius.get());
            double x = player.getX() - .5, z = player.getZ() - .5;
            if (x * x + z * z > radius * radius) return fail(source, "island");
            boss = dragon(level);
            if (boss == null) return fail(source, "dragon");
        } else {
            boss = energy == RelicEnergy.ABYSSAL ? EntityType.WARDEN.create(level) : EntityType.WITHER.create(level);
            if (boss == null || !place(player, boss) || !level.addFreshEntity(boss)) return fail(source, "space");
        }
        if (!GuardiansOfReality.begin(player, boss, energy, data, boss.getBoundingBox().getCenter())) {
            if (energy.closed()) boss.discard();
            return fail(source, "busy");
        }
        source.sendSuccess(() -> Component.translatable(KEY + "summoned", GuardianEncounter.title(energy),
                player.getDisplayName()), true);
        return 1;
    }

    // Prefer the direction the player faces. Only search already loaded space, without breaking blocks.
    private static boolean place(ServerPlayer player, Mob boss) {
        var level = player.serverLevel();
        for (int distance : new int[]{6, 4, 8}) {
            for (int i = 0; i < 8; i++) {
                var direction = Vec3.directionFromRotation(0, player.getYRot() + i * 45);
                var point = player.position().add(direction.scale(distance));
                for (int dy : new int[]{0, 1, -1, 2, -2}) {
                    var pos = BlockPos.containing(point.x, point.y + dy, point.z);
                    if (!ChunkAvailability.hasChunk(level, pos) || level.isOutsideBuildHeight(pos)
                            || level.isOutsideBuildHeight(pos.above(3))) continue;
                    boss.moveTo(pos.getX() + .5, pos.getY(), pos.getZ() + .5, player.getYRot() + i * 45 + 180, 0);
                    var box = boss.getBoundingBox();
                    if (level.getWorldBorder().isWithinBounds(box) && level.noCollision(boss, box)
                            && level.isUnobstructed(boss) && !level.containsAnyLiquid(box)) return true;
                }
            }
        }
        return false;
    }

    // Use the arena's own dragon and UUID. Never replace a fight or interrupt a crystal ritual.
    private static EnderDragon dragon(ServerLevel level) {
        var fight = level.getDragonFight();
        if (fight == null) return null;
        var access = (EnderDragonFightAccessor) fight;
        var saved = fight.saveData();
        if (saved.needsStateScanning() || access.shenron$respawnStage() != null) return null;
        var id = fight.getDragonUUID();
        if (id != null && level.getEntity(id) instanceof EnderDragon current) {
            return !saved.dragonKilled() && current.isAlive()
                    && current.getPhaseManager().getCurrentPhase().getPhase() != EnderDragonPhase.DYING ? current : null;
        }
        if (!saved.dragonKilled() || !saved.previouslyKilled() || !level.getDragons().isEmpty()) return null;
        var created = access.shenron$createDragon();
        if (created == null || level.getEntity(created.getUUID()) != created) {
            access.shenron$setDragonId(id);
            return null;
        }
        access.shenron$setDragonKilled(false);
        fight.updateDragon(created);
        return created;
    }
}
