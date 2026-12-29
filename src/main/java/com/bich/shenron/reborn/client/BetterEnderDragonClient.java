package com.bich.shenron.reborn.client;

import com.bich.shenron.reborn.client.render.*;
import com.bich.shenron.client.renderer.abyssal.AbyssalBossBar;
import com.bich.shenron.reborn.entity.BEDEntities;
import com.bich.shenron.reborn.network.*;
import net.minecraft.client.renderer.entity.NoopRenderer;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.*;
import net.neoforged.neoforge.common.NeoForge;

public final class BetterEnderDragonClient {
    private BetterEnderDragonClient() {}
    public static void register(IEventBus bus) {
        bus.addListener(BetterEnderDragonClient::renderers);
        bus.addListener(NebulaSky::register);
        bus.addListener(BetterEnderDragonClient::reload);
        bus.addListener(AbyssalBossBar::registerReload);
        NeoForge.EVENT_BUS.addListener(DragonRenderer::tickFlight);
        NeoForge.EVENT_BUS.addListener(DragonRenderer::onProjectile);
        NeoForge.EVENT_BUS.addListener(CameraShake::onCamera);
        NeoForge.EVENT_BUS.addListener(ScreenFx::onSound);
        NeoForge.EVENT_BUS.addListener(BossMusic::onSelectMusic);
        NeoForge.EVENT_BUS.addListener(ZiplineClient::onInteract);
        NeoForge.EVENT_BUS.addListener(BetterEnderDragonClient::logout);
    }
    private static void renderers(EntityRenderersEvent.RegisterRenderers e) {
        e.registerEntityRenderer(BEDEntities.PLASMA_BOLT.get(), PlasmaBoltRenderer::new);
        e.registerEntityRenderer(BEDEntities.VOID_ORB.get(), VoidOrbRenderer::new);
        e.registerEntityRenderer(BEDEntities.SKY_BEAM.get(), SkyBeamRenderer::new);
        e.registerEntityRenderer(BEDEntities.ZIPLINE_HANDLE.get(), NoopRenderer::new);
    }
    private static void reload(RegisterClientReloadListenersEvent event) {
        event.registerReloadListener((ResourceManagerReloadListener) resources -> clear());
    }
    private static void logout(ClientPlayerNetworkEvent.LoggingOut event) { clear(); BossMusic.disconnect(); }
    private static void clear() {
        DragonRenderer.resetFlight();
        ScreenFx.reset();
        CrystalChains.reset();
        CameraShake.reset();
        BossMusic.reset();
    }
    public static void receive(CustomPacketPayload payload) {
        switch (payload) {
            case BurstPayload p -> BurstParticles.receive(p);
            case ShakePayload p -> CameraShake.start(p);
            case ScreenFxPayload p -> ScreenFx.onPayload(p);
            case ChainBreakPayload p -> CrystalChains.snap(p);
            default -> throw new IllegalArgumentException("Unknown Reborn effect");
        }
    }
}
