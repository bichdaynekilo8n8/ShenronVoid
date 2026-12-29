package com.bich.shenron.client.renderer;

import com.bich.shenron.client.model.ShenronGiantSwordGeoModel;
import com.bich.shenron.entity.ShenronGiantSwordEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import software.bernie.geckolib.renderer.GeoEntityRenderer;

/** The tracked caster renders the sword in its hand. This entity supplies the cast state. */
public final class ShenronGiantSwordRenderer extends GeoEntityRenderer<ShenronGiantSwordEntity> {

    public ShenronGiantSwordRenderer(EntityRendererProvider.Context context) {
        super(context, new ShenronGiantSwordGeoModel());
    }

    @Override
    public void render(ShenronGiantSwordEntity sword, float yaw, float partialTick,
                       PoseStack poseStack, MultiBufferSource buffers, int packedLight) {
        // The hand layer draws the sole blade at giant_sword_grip.
    }
}
