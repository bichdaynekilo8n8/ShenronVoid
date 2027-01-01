package com.bich.shenron.reborn;

import com.bich.shenron.mixin.reborn.EnderDragonFightAccessor;
import com.bich.shenron.reborn.entity.BEDEntities;
import com.bich.shenron.reborn.monster.*;
import com.bich.shenron.reborn.network.*;
import com.bich.shenron.reborn.world.*;
import com.bich.shenron.world.fracture.GuardianAppearance;
import com.bich.shenron.world.fracture.GuardiansOfReality;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.level.Level;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.levelgen.feature.EndPodiumFeature;
import net.minecraft.world.level.levelgen.Heightmap;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import org.slf4j.Logger;

public final class BetterEnderDragon {
    public static final Logger LOGGER = com.mojang.logging.LogUtils.getLogger();
    private BetterEnderDragon() {}
    public static void register(IEventBus bus, ModContainer container) {
        container.registerConfig(ModConfig.Type.SERVER, BEDConfig.SPEC, "shenronvoid-reborn-server.toml");
        BEDAttachments.register(bus);
        BEDEntities.register(bus);
        BEDSounds.register(bus);
        Holds.register();
        DragonPhase2.register();
        DragonEvents.register();
        NeoForge.EVENT_BUS.addListener(AltarGuard::onDetonate);
        NeoForge.EVENT_BUS.addListener(Zipline::onDamage);
        NeoForge.EVENT_BUS.addListener(BetterEnderDragon::crystalJoined);
        NeoForge.EVENT_BUS.addListener(net.neoforged.bus.api.EventPriority.LOWEST, BetterEnderDragon::playerBreak);
        NeoForge.EVENT_BUS.addListener(net.neoforged.bus.api.EventPriority.LOWEST, BetterEnderDragon::playerPlace);
        bus.addListener(BetterEnderDragon::network);
    }
    private static void network(RegisterPayloadHandlersEvent event) {
        var r = event.registrar("1");
        r.playToClient(BurstPayload.TYPE, BurstPayload.STREAM_CODEC, (p, c) -> receive(p));
        r.playToClient(ShakePayload.TYPE, ShakePayload.STREAM_CODEC, (p, c) -> receive(p));
        r.playToClient(ChainBreakPayload.TYPE, ChainBreakPayload.STREAM_CODEC, (p, c) -> receive(p));
        r.playToClient(ScreenFxPayload.TYPE, ScreenFxPayload.STREAM_CODEC, (p, c) -> receive(p));
        r.playToServer(ZiplinePayload.TYPE, ZiplinePayload.STREAM_CODEC, (p, c) -> {
            if (c.player() instanceof ServerPlayer player) Zipline.tryStart(player, p.crystalId());
        });
    }
    private static void receive(CustomPacketPayload payload) {
        com.bich.shenron.reborn.client.BetterEnderDragonClient.receive(payload);
    }
    public static boolean visible(EnderDragon dragon) {
        if (dragon.level().dimension() != Level.END || GuardianAppearance.started(dragon) < 0 || !MonsterKind.ENDER_DRAGON.enabled()) return false;
        return dragon.level().getGameTime() >= spawnStart(dragon);
    }
    public static long spawnStart(EnderDragon dragon) {
        return GuardianAppearance.awakeningEnd(dragon) - MonsterKind.ENDER_DRAGON.spawnTicks();
    }
    public static boolean active(EnderDragon dragon) {
        return dragon.level() instanceof ServerLevel level && level.dimension() == Level.END
                && GuardianAppearance.started(dragon) >= 0 && MonsterKind.ENDER_DRAGON.enabled() && GuardiansOfReality.reborn(dragon);
    }
    public static boolean active(ServerLevel level) {
        var fight = level.getDragonFight();
        return fight != null && fight.getDragonUUID() != null && level.getEntity(fight.getDragonUUID()) instanceof EnderDragon dragon && active(dragon);
    }
    public static void restore(EnderDragon dragon, boolean ready) {
        if (ready && dragon.level() instanceof ServerLevel level) {
            ServerData.resume(dragon, level);
            return;
        }
        DragonSkills.cleanup(dragon);
        dragon.removeData(BEDAttachments.SERVER);
        dragon.removeData(BEDAttachments.PHASE2);
        dragon.removeData(BEDAttachments.STATE);
        dragon.removeData(BEDAttachments.LASER);
    }
    public static BlockPos podium(ServerLevel level, BlockPos fightOrigin) {
        if (level.getDragonFight() instanceof EnderDragonFightAccessor fight) {
            var portal = fight.betterenderdragon$exitPortalLocation();
            if (portal != null) return portal;
        }
        var ground = EndPodiumFeature.getLocation(fightOrigin);
        if (!level.hasChunkAt(ground)) return null;
        return level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, ground).below();
    }

    private static void crystalJoined(net.neoforged.neoforge.event.entity.EntityJoinLevelEvent event) {
        if (event.getLevel() instanceof ServerLevel level && level.dimension() == Level.END
                && event.getEntity() instanceof net.minecraft.world.entity.boss.enderdragon.EndCrystal crystal) {
            var arena = EternityArena.get(level);
            arena.joined(level, crystal);
            if (crystal.isRemoved()) event.setCanceled(true);
        }
    }

    private static void playerBreak(net.neoforged.neoforge.event.level.BlockEvent.BreakEvent event) {
        if (event.getLevel() instanceof ServerLevel level && level.dimension() == Level.END)
            EternityArena.get(level).playerEdited(event.getPos());
    }

    private static void playerPlace(net.neoforged.neoforge.event.level.BlockEvent.EntityPlaceEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer) || !(event.getLevel() instanceof ServerLevel level)
                || level.dimension() != Level.END) return;
        var arena = EternityArena.get(level);
        if (event instanceof net.neoforged.neoforge.event.level.BlockEvent.EntityMultiPlaceEvent multi)
            multi.getReplacedBlockSnapshots().forEach(snapshot -> arena.playerEdited(snapshot.getPos()));
        else arena.playerEdited(event.getPos());
    }
}
