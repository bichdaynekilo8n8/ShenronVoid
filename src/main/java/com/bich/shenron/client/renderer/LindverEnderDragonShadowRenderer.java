package com.bich.shenron.client.renderer;

import com.bich.shenron.client.model.LindverEnderDragonShadowModel;
import com.bich.shenron.entity.LindverEnderDragonShadowEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;

/** Translucent violet/black dragon energy. Does not delegate to EnderDragonRenderer. */
public final class LindverEnderDragonShadowRenderer extends EntityRenderer<LindverEnderDragonShadowEntity> {
    private static final ResourceLocation DRAGON = ResourceLocation.fromNamespaceAndPath(
            "minecraft", "textures/entity/enderdragon/dragon.png");
    private static final ResourceLocation EYES = ResourceLocation.fromNamespaceAndPath(
            "minecraft", "textures/entity/enderdragon/dragon_eyes.png");
    private final LindverEnderDragonShadowModel model;

    public LindverEnderDragonShadowRenderer(EntityRendererProvider.Context context) {
        super(context);
        model = new LindverEnderDragonShadowModel(context.bakeLayer(ModelLayers.ENDER_DRAGON));
        shadowRadius = 0.0F;
    }

    @Override
    public void render(LindverEnderDragonShadowEntity shadow, float yaw, float partialTick,
                       PoseStack poses, MultiBufferSource buffers, int packedLight) {
        float opacity = Math.min(1F, shadow.getOpacity(partialTick) / .56F) * ShadowOpacity.MULTIPLIER;
        if (opacity <= 0.0F || ShaderPackState.shadowPass()) return;
        poses.pushPose();
        // The baked model faces -Z; these rotations align it with the server's fixed flight vector.
        poses.mulPose(Axis.YP.rotationDegrees(180.0F - shadow.getYRot()));
        poses.mulPose(Axis.XP.rotationDegrees(-shadow.getXRot()));
        float scale = LindverEnderDragonShadowEntity.VISUAL_SCALE;
        poses.scale(-scale, -scale, scale);
        poses.translate(0.0D, -1.0D, -1.5D);
        float age = shadow.getVisualAge(partialTick);
        int alpha = (int) (opacity * 255.0F);
        model.render(poses, buffers.getBuffer(RenderType.entityTranslucent(DRAGON)),
                packedLight, (alpha << 24) | 0x7D6B91, age);
        // Use a translucent emissive pass so eyes fade with the body instead of remaining opaque.
        model.render(poses, buffers.getBuffer(RenderType.entityTranslucentEmissive(EYES)),
                LightTexture.FULL_BRIGHT, ((int)(alpha * CinematicMaterials.emission()) << 24) | 0xBCA8D3, age);
        if (shadow.isInherited()) {
            Vec3 at = shadow.getPosition(partialTick);
            Vec3 axis = Vec3.directionFromRotation(shadow.getXRot(), shadow.getYRot());
            if (shadow.isDissolving()) {
                PhotonSkillVfx.model(PhotonSkillVfx.Asset.VORTEX_FRAGMENTS, shadow.getUUID(), at, axis,
                        4.4, 2.8, 5.4, opacity * 2, age, PhotonSkillVfx.Priority.BODY);
            } else {
                PhotonSkillVfx.model(PhotonSkillVfx.Asset.SHADOW_WEAPON, shadow.getUUID(), at, axis,
                        3.4, 1.4, 5.5, opacity * 1.6, age, PhotonSkillVfx.Priority.BODY);
            }
        } else if (!CinematicMaterials.reduced() && shadow.distanceToSqr(
                net.minecraft.client.Minecraft.getInstance().gameRenderer.getMainCamera().getPosition()) < 48 * 48) {
            var wind = buffers.getBuffer(ShenronVfxGeometry.SILVER);
            for (int side = -1; side <= 1; side += 2) {
                double wave = Math.sin(age * .48) * .24;
                var wing = new Vec3(side * 3.1, 1 + wave, 1.2);
                var wake = new Vec3(side * 3.9, 1.15 - wave, 5.8);
                ShenronVfxGeometry.boundedBolt(wind, poses, wing, wake, side * 17, 7,
                        .027, .12, ShenronVfxGeometry.color(.31 * opacity, 0xbb93ef));
            }
        }
        poses.popPose();
    }

    @Override
    public ResourceLocation getTextureLocation(LindverEnderDragonShadowEntity shadow) {
        return DRAGON;
    }
}
