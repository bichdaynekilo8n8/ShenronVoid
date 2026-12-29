package com.bich.shenron;

import com.bich.shenron.client.event.ModClientEvents;
import com.bich.shenron.odm.ODMClient;
import net.minecraft.client.Minecraft;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.client.gui.ConfigurationScreen;
import net.neoforged.neoforge.client.gui.IConfigScreenFactory;

// This class will not load on dedicated servers. Accessing client side code from here is safe.
@Mod(value = ShenronMod.MODID, dist = Dist.CLIENT)
public class ShenronModClient {
    public ShenronModClient(IEventBus modEventBus, ModContainer container) {
        container.registerConfig(net.neoforged.fml.config.ModConfig.Type.CLIENT,
                com.bich.shenron.client.event.UnknownRealmAtmosphereConfig.SPEC, "shenronvoid-realm-atmosphere-client.toml");
        modEventBus.addListener(com.bich.shenron.client.event.UnknownRealmEffects::register);
        modEventBus.addListener(com.bich.shenron.client.renderer.CinematicRenderPipeline::registerReload);
        com.bich.shenron.reborn.client.BetterEnderDragonClient.register(modEventBus);
        modEventBus.addListener(ModClientEvents::registerRenderers);
        modEventBus.addListener(com.bich.shenron.client.renderer.GuardianModels::addLayers);
        modEventBus.addListener(com.bich.shenron.client.renderer.GuardianModels::registerReload);
        modEventBus.addListener(ModClientEvents::registerParticles);
        ODMClient.register(modEventBus);
        modEventBus.addListener(ShenronModClient::onClientSetup);
        modEventBus.addListener(com.bich.shenron.client.renderer.layer.SilverAwakeningVfx::reloadListeners);
        modEventBus.addListener(com.bich.shenron.client.renderer.layer.AbyssalAwakeningVfx::reloadListeners);
        modEventBus.addListener(com.bich.shenron.client.renderer.LindverInvocationRenderer::reloadListeners);
        // Allows NeoForge to create a config screen for this mod's configs.
        // The config screen is accessed by going to the Mods screen > clicking on your mod > clicking on config.
        // Do not forget to add translations for your config options to the en_us.json file.
        container.registerExtensionPoint(IConfigScreenFactory.class, ConfigurationScreen::new);
    }

    static void onClientSetup(FMLClientSetupEvent event) {
        // Some client setup code
        ShenronMod.LOGGER.info("HELLO FROM CLIENT SETUP");
        ShenronMod.LOGGER.info("MINECRAFT NAME >> {}", Minecraft.getInstance().getUser().getName());
    }
}
