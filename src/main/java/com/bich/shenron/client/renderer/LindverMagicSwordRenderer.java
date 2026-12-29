package com.bich.shenron.client.renderer;

import com.bich.shenron.client.model.LindverMagicSwordGeoModel;
import com.bich.shenron.entity.LindverMagicSwordEntity;
import com.bich.shenron.entity.LindverWeaponDefinition;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.util.Mth;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.resources.ResourceLocation;
import software.bernie.geckolib.renderer.GeoEntityRenderer;

/** Small luminous 3D swords, oriented along the actual (non-homing) flight ray. */
public final class LindverMagicSwordRenderer
        extends GeoEntityRenderer<LindverMagicSwordEntity> {
    public LindverMagicSwordRenderer(EntityRendererProvider.Context context) {
        super(context, new LindverMagicSwordGeoModel());
        this.shadowRadius = 0.0F;
    }

    @Override
    protected void applyRotations(LindverMagicSwordEntity sword, PoseStack stack,
                                  float ageInTicks, float rotationYaw,
                                  float partialTick, float nativeScale) {
        // The original blade points along local +Y, so tip first means -90 X.
        // Minecraft yaw=0 points +Z; negative pitch points upward.
        stack.mulPose(Axis.YP.rotationDegrees(180.0F - Mth.rotLerp(partialTick, sword.yRotO, sword.getFacingYaw())));
        stack.mulPose(Axis.XP.rotationDegrees(-90.0F - Mth.lerp(partialTick, sword.xRotO, sword.getFacingPitch())));
        if (!sword.isLaunched())
            stack.mulPose(Axis.YP.rotationDegrees((sword.tickCount + partialTick) * 8.0F + sword.getSlot() * 45.0F));
        // The server sweeps the projectile POSITION. Keep the visible leading tip there.
        stack.translate(0.0D, -LindverWeaponDefinition.NATIVE_TIP, 0.0D);
    }

    @Override
    public void render(LindverMagicSwordEntity sword, float yaw, float partialTick,
                       PoseStack stack, MultiBufferSource buffers, int light) {
        stack.pushPose();
        float scale = LindverWeaponDefinition.STORM_SCALE;
        stack.scale(scale, scale, scale);
        try { super.render(sword, yaw, partialTick, stack, buffers, light); }
        finally { stack.popPose(); }
        if (sword.usesShenronCombatVisuals() || !CinematicRenderPipeline.mainView() || sword.isInvisible()) return;
        var eye = BossCombatVfx.eye(sword, partialTick);
        if (sword.isLaunched()) {
            BossCombatVfx.projectileTrail(stack, buffers, sword, partialTick, eye, net.minecraft.world.phys.Vec3.ZERO,
                    SharedVfx.Profile.SHADOW, .21);
        } else {
            BossCombatVfx.flash(stack, buffers, eye, net.minecraft.world.phys.Vec3.ZERO,
                    SharedVfx.Profile.SHADOW, .28, .30);
        }
    }

    @Override
    public RenderType getRenderType(LindverMagicSwordEntity sword, ResourceLocation texture,
                                    MultiBufferSource buffers, float partialTick) {
        return RenderType.entityCutoutNoCull(texture);
    }

    @Override
    public boolean shouldRender(LindverMagicSwordEntity sword, Frustum frustum,
                                double cameraX, double cameraY, double cameraZ) {
        // The 3D mesh extends beyond this projectile's deliberately tiny hitbox.
        return sword.shouldRenderAtSqrDistance(sword.distanceToSqr(cameraX, cameraY, cameraZ))
                && frustum.isVisible(sword.getBoundingBox().inflate(2.3));
    }
}
