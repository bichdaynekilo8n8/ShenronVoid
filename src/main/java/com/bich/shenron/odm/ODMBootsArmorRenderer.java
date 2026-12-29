package com.bich.shenron.odm;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import software.bernie.geckolib.cache.object.BakedGeoModel;
import software.bernie.geckolib.renderer.GeoArmorRenderer;

final class ODMBootsArmorRenderer extends GeoArmorRenderer<ODMBootsItem> {
    ODMBootsArmorRenderer() { super(new ODMBootsArmorModel()); }

    @Override
    public void preRender(PoseStack pose, ODMBootsItem item, BakedGeoModel model, MultiBufferSource buffers,
                          VertexConsumer out, boolean reRender, float partial, int light, int overlay, int tint) {
        super.preRender(pose, item, model, buffers, out, reRender, partial, light, overlay, tint);
        float width = currentEntity instanceof LivingEntity wearer && !wearer.getItemBySlot(EquipmentSlot.FEET).isEmpty()
                ? 1.24F : 1;
        OdmCurioRenderer.fit(leftBoot, width, width);
        OdmCurioRenderer.fit(rightBoot, width, width);
    }
}
