package com.bich.shenron.client.renderer;

import com.bich.shenron.client.model.LindverFallingSwordGeoModel;
import com.bich.shenron.entity.LindverFallingSwordEntity;
import com.bich.shenron.entity.LindverWeaponDefinition;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import software.bernie.geckolib.renderer.GeoEntityRenderer;

import static com.bich.shenron.client.renderer.ShenronVfxGeometry.*;

/** One downward-pointing 3D sword, growing during a six-second ritual. */
public final class LindverFallingSwordRenderer
        extends GeoEntityRenderer<LindverFallingSwordEntity> {
    private static final Vec3 NW = new Vec3(-5, 0, -5), NE = new Vec3(5, 0, -5);
    private static final Vec3 SW = new Vec3(-5, 0, 5), SE = new Vec3(5, 0, 5);

    public LindverFallingSwordRenderer(EntityRendererProvider.Context context) {
        super(context, new LindverFallingSwordGeoModel());
        this.shadowRadius = 0.0F;
    }

    @Override
    protected void applyRotations(LindverFallingSwordEntity sword, PoseStack poseStack,
                                  float ageInTicks, float rotationYaw,
                                  float partialTick, float nativeScale) {
        // The mesh's blade is +Y. Turn it 180° so the TIP faces the ground.
        poseStack.mulPose(Axis.ZP.rotationDegrees(180.0F));
    }

    @Override
    public void render(LindverFallingSwordEntity sword, float yaw, float partialTick,
                       PoseStack poseStack, MultiBufferSource buffer, int packedLight) {
        float progress = sword.getChargeProgress(partialTick);
        if (!ShaderPackState.shadowPass() && sword.distanceToSqr(
                net.minecraft.client.Minecraft.getInstance().gameRenderer.getMainCamera().getPosition()) < 84 * 84) {
            poseStack.pushPose();
            poseStack.translate(0, sword.getVisualLandingY(partialTick) - sword.getPosition(partialTick).y + .068, 0);
            var out = buffer.getBuffer(SILVER);
            if (sword.hasImpacted()) {
                double age = sword.getDissolveAge() + partialTick;
                double fade = Math.clamp(1 - age / 12, 0, 1);
                ring(out, poseStack, .8 + age * .32, .054, 28, 0, color(fade, 0xf1cdff));
                ring(out, poseStack, .43 + age * .21, .086, 20, 0, color(fade * .72, 0xa15aef));
            } else {
                int edge = color(.38 + .56 * progress, 0xecc5ff);
                line(out, poseStack, NW, NE, .055, edge);
                line(out, poseStack, NE, SE, .055, edge);
                line(out, poseStack, SE, SW, .055, edge);
                line(out, poseStack, SW, NW, .055, edge);
                ring(out, poseStack, 1.35 - .9 * progress, .044, 24, 0, edge);
            }
            poseStack.popPose();
        }
        float scale = LindverWeaponDefinition.chargeScale(progress, LindverFallingSwordEntity.FULL_SCALE);
        float fade = 1.0F;
        if (sword.hasImpacted()) {
            // Tip remains embedded while the mesh shrinks into portal smoke.
            fade = Math.max(0.01F, 1.0F - (sword.getDissolveAge() + partialTick)
                    / LindverFallingSwordEntity.DISSOLVE_TICKS);
            scale *= fade;
        }
        poseStack.pushPose();
        if (sword.hasImpacted())
            poseStack.translate(0.0D,
                    -LindverFallingSwordEntity.BLADE_LENGTH * (1.0F - fade), 0.0D);
        // Keep the original polearm's scale/proportions; translate its grip instead
        // of stretching a short native blade to fit the old server marker.
        poseStack.translate(0.0D, LindverWeaponDefinition.fallingGripOffset(scale), 0.0D);
        scale *= LindverWeaponDefinition.FALLING_VISUAL_MULTIPLIER;
        poseStack.scale(scale, scale, scale);
        try { super.render(sword, yaw, partialTick, poseStack, buffer, packedLight); }
        finally { poseStack.popPose(); }
    }

    @Override
    public RenderType getRenderType(LindverFallingSwordEntity sword, ResourceLocation texture,
                                    MultiBufferSource buffers, float partialTick) {
        return RenderType.entityCutoutNoCull(texture);
    }

    @Override
    public boolean shouldRender(LindverFallingSwordEntity sword, Frustum frustum,
                                double cameraX, double cameraY, double cameraZ) {
        // A ~9-block blade exceeds the tiny tracker hitbox by a wide margin.
        return sword.shouldRenderAtSqrDistance(sword.distanceToSqr(
                cameraX, cameraY, cameraZ));
    }
}
