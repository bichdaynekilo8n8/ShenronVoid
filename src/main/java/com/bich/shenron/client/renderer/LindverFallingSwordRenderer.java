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


/** One downward-pointing 3D sword, growing during a six-second ritual. */
public final class LindverFallingSwordRenderer
        extends GeoEntityRenderer<LindverFallingSwordEntity> {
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
            Vec3 at = sword.getPosition(partialTick);
            var ground = new Vec3(at.x, sword.getVisualLandingY(partialTick) + .068, at.z);
            if (sword.hasImpacted()) {
                double age = sword.getDissolveAge() + partialTick;
                double radius = .8 + age * .32;
                SkillMeshes.ground(SkillMeshes.Asset.SWORD_FAULT, sword.getUUID(), ground, radius, radius,
                        Math.clamp(1 - age / 12, 0, 1), age, SkillMeshes.Priority.CUE);
            } else {
                SkillMeshes.model(SkillMeshes.Asset.CURSE_EDGE, sword.getUUID(), ground, SkillMeshes.FORWARD,
                        5, .38, 5, .38 + .56 * progress, sword.tickCount + partialTick, SkillMeshes.Priority.CUE);
                double radius = 1.35 - .9 * progress;
                SkillMeshes.ground(SkillMeshes.Asset.LINDVER_SIGIL, sword.getUUID(), ground, radius, radius,
                        .38 + .56 * progress, sword.tickCount + partialTick, SkillMeshes.Priority.CUE);
            }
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
