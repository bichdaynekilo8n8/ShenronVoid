package com.bich.shenron.hud;

import com.bich.shenron.ShenronMod;
import com.bich.shenron.hud.client.LindverHudClientState;
import net.minecraft.server.level.ServerBossEvent;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

/** The audience is the boss bar's viewers, independent of entity tracking range. */
@EventBusSubscriber(modid = ShenronMod.MODID, bus = EventBusSubscriber.Bus.MOD)
public final class LindverHudPackets {
    public static final String PHASE_FOUR_MARKER = "boss.shenronvoid.lindver_phase4";
    private LindverHudPackets() {}

    @SubscribeEvent
    public static void register(RegisterPayloadHandlersEvent event) {
        event.registrar("lindver_hud_2").playToClient(LindverHudSyncPayload.TYPE,
                LindverHudSyncPayload.STREAM_CODEC,
                (payload, context) -> LindverHudClientState.accept(payload));
    }

    public static void send(ServerPlayer viewer, ServerBossEvent bar,
                            float armor, float maximum, int laserPhase) {
        PacketDistributor.sendToPlayer(viewer, new LindverHudSyncPayload(
                bar.getId(), armor, maximum, laserPhase, true));
    }

    public static void stop(ServerPlayer viewer, ServerBossEvent bar) {
        PacketDistributor.sendToPlayer(viewer, new LindverHudSyncPayload(
                bar.getId(), 0, 0, 0, false));
    }
}
