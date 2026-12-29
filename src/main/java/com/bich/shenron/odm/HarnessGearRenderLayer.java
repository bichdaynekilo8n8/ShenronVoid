package com.bich.shenron.odm;

import net.minecraft.world.item.ItemStack;
import net.minecraft.client.renderer.RenderType;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.entity.EquipmentSlot;
import software.bernie.geckolib.cache.object.BakedGeoModel;
import software.bernie.geckolib.renderer.GeoArmorRenderer;
import software.bernie.geckolib.renderer.layer.GeoRenderLayer;

public class HarnessGearRenderLayer extends GeoRenderLayer<ODMHarnessItem> {
   private final ODMHarnessArmorRenderer armorRenderer;
   private ODMGearRenderer gearRenderer;
   private ODMAPGRenderer apgRenderer;

   public HarnessGearRenderLayer(ODMHarnessArmorRenderer renderer) {
      super(renderer);
      this.armorRenderer = renderer;
   }

   public void render(
      PoseStack poseStack,
      ODMHarnessItem animatable,
      BakedGeoModel bakedModel,
      RenderType renderType,
      MultiBufferSource bufferSource,
      VertexConsumer buffer,
      float partialTick,
      int packedLight,
      int packedOverlay
   ) {
      ItemStack gear = OdmHarness.getGear(this.armorRenderer.getCurrentStack());
      if (gear.isEmpty()) return;
      GeoArmorRenderer<?> renderer;
      if (OdmItems.isAPG(gear.getItem())) {
         if (apgRenderer == null) apgRenderer = new ODMAPGRenderer();
         renderer = apgRenderer;
      } else {
         if (gearRenderer == null) gearRenderer = new ODMGearRenderer();
         renderer = gearRenderer;
      }
      renderer.prepForRender(armorRenderer.getCurrentEntity(), gear, EquipmentSlot.LEGS, armorRenderer.wearerModel(),
            bufferSource, partialTick, 0, 0, 0, 0);
      try {
         OdmCurioRenderer.renderPrepared(renderer, poseStack, bufferSource, partialTick, packedLight, packedOverlay, true);
      } finally {
         renderer.doPostRenderCleanup();
      }
   }
}
