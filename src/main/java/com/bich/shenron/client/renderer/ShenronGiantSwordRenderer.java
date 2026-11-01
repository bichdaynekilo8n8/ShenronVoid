package com.bich.shenron.client.renderer;

import com.bich.shenron.client.model.ShenronGiantSwordGeoModel;
import com.bich.shenron.entity.ShenronGiantSwordEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.resources.ResourceLocation;
import software.bernie.geckolib.renderer.GeoEntityRenderer;
import software.bernie.geckolib.renderer.layer.AutoGlowingGeoLayer;

/** Full 3D sword, model-driven. It never inflicts damage on the client. */
public final class ShenronGiantSwordRenderer extends GeoEntityRenderer<ShenronGiantSwordEntity> {

    public ShenronGiantSwordRenderer(EntityRendererProvider.Context context) {
        super(context, new ShenronGiantSwordGeoModel());
        // The asset's vertical axis is already +Y in Blockbench; no XYZ flip.
        this.addRenderLayer(new AutoGlowingGeoLayer<>(this));
    }

    @Override
    protected void applyRotations(ShenronGiantSwordEntity sword, PoseStack poseStack,
                                  float ageInTicks, float rotationYaw,
                                  float partialTick, float nativeScale) {
        // Match Minecraft/GeckoLib's front-facing convention exactly once.
        // The model's local -Z is forward; 180-yaw maps it to world target direction.
        poseStack.mulPose(Axis.YP.rotationDegrees(180.0F - sword.getFacingYaw()));
    }

    @Override
    public RenderType getRenderType(ShenronGiantSwordEntity sword, ResourceLocation texture,
                                    MultiBufferSource bufferSource, float partialTick) {
        // Opaque body, translucent glowmask on its separate render layer.
        return RenderType.entityCutoutNoCull(texture);
    }

    @Override
    public void render(ShenronGiantSwordEntity sword, float yaw, float partialTick,
                       PoseStack poseStack, MultiBufferSource buffers, int packedLight) {
        // The synchronized entity owns cast progress, not the visible mesh.
        // Rendering it here would duplicate the blade and make one copy float
        // away from the right hand. ShenronHeldSwordLayer renders that mesh
        // in the animated right_item bone instead.
    }

    @Override
    public boolean shouldRender(ShenronGiantSwordEntity sword, Frustum frustum,
                                double cameraX, double cameraY, double cameraZ) {
        // Entity collision is deliberately tiny; the upright sword is ~9 blocks high.
        // Culling solely against that collision box would make its tip flicker away.
        return sword.shouldRenderAtSqrDistance(
                sword.distanceToSqr(cameraX, cameraY, cameraZ));
    }
}
