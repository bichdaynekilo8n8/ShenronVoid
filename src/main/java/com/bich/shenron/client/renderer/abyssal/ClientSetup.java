package com.bich.shenron.client.renderer.abyssal;

import com.bich.shenron.world.fracture.abyssal.*;

import net.neoforged.neoforge.client.event.RegisterParticleProvidersEvent;
import net.neoforged.neoforge.client.event.EntityRenderersEvent.RegisterLayerDefinitions;
import net.neoforged.neoforge.client.event.EntityRenderersEvent.RegisterRenderers;
import net.neoforged.bus.api.SubscribeEvent;

import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.api.distmarker.Dist;

@EventBusSubscriber(modid = "shenronvoid", value = Dist.CLIENT)
public final class ClientSetup {
   @SubscribeEvent
   public static void registerLayerDefinitions(RegisterLayerDefinitions event) {
      event.registerLayerDefinition(WRModelLayers.SCULK_SPIKE, SculkSpikeModel::createBodyLayer);
   }

   @SubscribeEvent
   public static void registerRenderers(RegisterRenderers event) {
      event.registerEntityRenderer(WREntities.SCULK_SPAWN.get(), SculkSpawnRenderer::new);
      event.registerEntityRenderer(WREntities.SCULK_SPIKE.get(), SculkSpikeRenderer::new);
      event.registerEntityRenderer(WREntities.SONIC_WAVE.get(), ctx -> new FxRenderer<>(ctx, "sonic_wave", true));
      event.registerEntityRenderer(WREntities.ECHO_PULSE.get(), net.minecraft.client.renderer.entity.NoopRenderer::new);
      event.registerEntityRenderer(WREntities.LEAP_MARKER.get(), net.minecraft.client.renderer.entity.NoopRenderer::new);
      event.registerEntityRenderer(WREntities.SOUL_ORB.get(), net.minecraft.client.renderer.entity.NoopRenderer::new);
      event.registerEntityRenderer(WREntities.SHOCKWAVE.get(), net.minecraft.client.renderer.entity.NoopRenderer::new);
      event.registerEntityRenderer(WREntities.SCULK_MOUND.get(), ctx -> new FxRenderer<>(ctx, "sculk_mound", false));
      event.registerEntityRenderer(WREntities.SCULK_HAND.get(), ctx -> new FxRenderer<>(ctx, "sculk_hand", false));
      event.registerEntityRenderer(WREntities.SHRIEKER_TOTEM.get(), ShriekerTotemRenderer::new);
   }

   @SubscribeEvent
   public static void registerParticles(RegisterParticleProvidersEvent event) {
      event.registerSpriteSet(WRParticles.SOUL_WISP.get(), SoulWispParticle.Provider::new);
   }

   private ClientSetup() {
   }
}
