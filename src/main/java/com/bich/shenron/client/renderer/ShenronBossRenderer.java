
package com.bich.shenron.client.renderer;

import com.bich.shenron.client.model.ShenronGeoModel;
import com.bich.shenron.client.renderer.layer.VoidEnergyShaderLayer;
import com.bich.shenron.entity.ShenronBossEntity;

import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.resources.ResourceLocation;

import software.bernie.geckolib.renderer.GeoEntityRenderer;
import software.bernie.geckolib.renderer.layer.AutoGlowingGeoLayer;
import software.bernie.geckolib.util.Color;

public class ShenronBossRenderer
        extends GeoEntityRenderer<ShenronBossEntity> {

    @Override
    public RenderType getRenderType(ShenronBossEntity entity, ResourceLocation texture,
                                    MultiBufferSource bufferSource, float partialTick) {
        if (entity.isShadowClone()) return RenderType.entityTranslucent(texture);
        return super.getRenderType(entity, texture, bufferSource, partialTick);
    }

    @Override
    public Color getRenderColor(ShenronBossEntity entity, float partialTick, int packedLight) {
        // GeckoLib 4.8.x requires Color, not a packed ARGB int.
        // Ghost clones have a silver-blue tint with about 38% alpha.
        return entity.isPhase3Clone()
                ? Color.ofRGBA(232, 205, 255, 128)
                : entity.isShadowClone()
                ? Color.ofRGBA(200, 212, 232, 96)
                : super.getRenderColor(entity, partialTick, packedLight);
    }

    public ShenronBossRenderer(
            EntityRendererProvider.Context context) {

        super(context, new ShenronGeoModel());

        this.withScale(1.2F, 1.2F);

        // GeckoLib 4.8.4 rejects fully transparent glowmask images.
        // Disable the glow pass when Void Armor is broken.
        this.addRenderLayer(new AutoGlowingGeoLayer<ShenronBossEntity>(this) {
            @Override
            protected RenderType getRenderType(
                    ShenronBossEntity boss, MultiBufferSource bufferSource) {
                if (!boss.hasShield()) {
                    return null;
                }
                return super.getRenderType(boss, bufferSource);
            }
        });

        // Layer 2 va 3: Void Energy Shader
        this.addRenderLayer(
                new VoidEnergyShaderLayer(this)
        );
    }
}
