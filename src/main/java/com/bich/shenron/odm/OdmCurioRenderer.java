package com.bich.shenron.odm;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.ItemRenderer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import software.bernie.geckolib.animatable.GeoItem;
import software.bernie.geckolib.cache.object.GeoBone;
import software.bernie.geckolib.renderer.GeoArmorRenderer;
import top.theillusivec4.curios.api.SlotContext;
import top.theillusivec4.curios.api.client.ICurioRenderer;

/** Renders on Curios' layer using the animated player model shared by GeckoLib and PAL. */
final class OdmCurioRenderer implements ICurioRenderer {
    private final GeoArmorRenderer<?> renderer;
    private final String identifier;
    private final EquipmentSlot modelPart;

    OdmCurioRenderer(GeoArmorRenderer<?> renderer, String identifier, EquipmentSlot modelPart) {
        this.renderer = renderer;
        this.identifier = identifier;
        this.modelPart = modelPart;
    }

    @Override
    public <T extends LivingEntity, M extends EntityModel<T>> void render(ItemStack stack, SlotContext context,
            PoseStack pose, RenderLayerParent<T, M> parent, MultiBufferSource buffers, int light, float limbSwing,
            float limbSwingAmount, float partial, float age, float yaw, float pitch) {
        if (!OdmHarness.accepts(context, identifier) || !(parent.getModel() instanceof HumanoidModel<?> humanoid)) return;
        renderer.prepForRender(context.entity(), stack, modelPart, humanoid, buffers, partial, limbSwing,
                limbSwingAmount, yaw, pitch);
        try {
            renderPrepared(renderer, pose, buffers, partial, light, 0, false);
        } finally {
            renderer.doPostRenderCleanup();
        }
    }

    static <I extends Item & GeoItem> void renderPrepared(GeoArmorRenderer<I> renderer, PoseStack pose,
            MultiBufferSource buffers, float partial, int light, int overlay, boolean contained) {
        I item = renderer.getAnimatable();
        var type = renderer.getRenderType(item, renderer.getTextureLocation(item), buffers, partial);
        if (type == null) return;
        var out = ItemRenderer.getArmorFoilBuffer(buffers, type, renderer.getCurrentStack().hasFoil());
        if (contained) {
            var model = renderer.getGeoModel();
            renderer.reRender(model.getBakedModel(model.getModelResource(item, renderer)), pose, buffers, item,
                    type, out, partial, light, overlay, -1);
        } else {
            renderer.defaultRender(pose, item, buffers, type, out, 0, partial, light);
        }
    }

    static void fit(GeoBone bone, float x, float z) {
        if (bone == null) return;
        bone.setScaleX(x);
        bone.setScaleZ(z);
    }
}
