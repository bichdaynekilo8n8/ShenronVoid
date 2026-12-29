package com.bich.shenron.odm;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import software.bernie.geckolib.cache.object.BakedGeoModel;
import software.bernie.geckolib.renderer.GeoArmorRenderer;

public class ODMHarnessArmorRenderer extends GeoArmorRenderer<ODMHarnessItem> {
   public ODMHarnessArmorRenderer() {
      super(new ODMHarnessArmorModel());
      addRenderLayer(new HarnessGearRenderLayer(this));
   }

   @Override
   protected void applyBoneVisibilityBySlot(EquipmentSlot slot) {
      setAllVisible(true);
   }

   @Override
   public void preRender(PoseStack pose, ODMHarnessItem item, BakedGeoModel model, MultiBufferSource buffers,
                         VertexConsumer out, boolean reRender, float partial, int light, int overlay, int tint) {
      super.preRender(pose, item, model, buffers, out, reRender, partial, light, overlay, tint);
      if (!(currentEntity instanceof LivingEntity wearer)) return;
      // Move the transparent strap shells just outside standard chest and leg armor.
      boolean chestArmor = !wearer.getItemBySlot(EquipmentSlot.CHEST).isEmpty();
      float legs = wearer.getItemBySlot(EquipmentSlot.LEGS).isEmpty() ? 1 : 1.08F;
      OdmCurioRenderer.fit(body, chestArmor ? 1.19F : 1, chestArmor ? 1.35F : 1);
      OdmCurioRenderer.fit(leftLeg, legs, legs);
      OdmCurioRenderer.fit(rightLeg, legs, legs);
   }

   HumanoidModel<?> wearerModel() { return baseModel; }
}
