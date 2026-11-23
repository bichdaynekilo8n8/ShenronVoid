package com.bich.shenron.client.renderer.layer;

import com.bich.shenron.entity.ShenronBossEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import software.bernie.geckolib.cache.object.BakedGeoModel;
import software.bernie.geckolib.renderer.GeoRenderer;
import software.bernie.geckolib.renderer.layer.GeoRenderLayer;

/**
 * Apply the same vanilla dragon explosion shader to Shenron's GeckoLib mesh,
 * with a neutral silver tint instead of custom armor-breaking keyframes.
 */
public final class ShenronDragonDeathLayer extends GeoRenderLayer<ShenronBossEntity> {
    private static final ResourceLocation DRAGON_EXPLOSION =
            ResourceLocation.withDefaultNamespace("textures/entity/enderdragon/dragon_exploding.png");
    private static final int FULL_BRIGHT = 0xF000F0;

    public ShenronDragonDeathLayer(GeoRenderer<ShenronBossEntity> renderer) {
        super(renderer);
    }

    @Override
    public void render(PoseStack poseStack, ShenronBossEntity boss,
                       BakedGeoModel bakedModel, RenderType baseRenderType,
                       MultiBufferSource bufferSource, VertexConsumer baseBuffer,
                       float partialTick, int packedLight, int packedOverlay) {
        if (boss.isPhase5() || !boss.isDeathCinematic() || baseBuffer == null) return;

        // The vanilla explosion shader is intentionally delayed so it cannot
        // mask the character during the long prone fall and levitation.
        float progress = Mth.clamp(
                (boss.getDeathCinematicTicks() + partialTick - 360.0F)
                        / 40.0F, 0.0F, 1.0F);
        int alpha = Mth.clamp(Math.round(progress * 255.0F), 0, 255);
        if (alpha == 0) return;

        RenderType explosion = RenderType.dragonExplosionAlpha(DRAGON_EXPLOSION);
        int silverWhite = (alpha << 24) | 0xF4F8FF;
        getRenderer().reRender(bakedModel, poseStack, bufferSource, boss,
                explosion, bufferSource.getBuffer(explosion),
                partialTick, FULL_BRIGHT, packedOverlay, silverWhite);
    }
}
