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
import net.minecraft.world.level.levelgen.feature.SpikeFeature;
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
    public static void awaken(ServerLevel level, EnderDragon dragon) {
        if (!active(dragon) || level.getDragonFight() == null) return;
        var portal = ((EnderDragonFightAccessor)level.getDragonFight()).betterenderdragon$exitPortalLocation();
        if (portal != null) IslandAltar.place(level, portal);
        for (var spike : SpikeFeature.getSpikesForLevel(level)) IslandTowers.decorate(level, spike);
    }
}
