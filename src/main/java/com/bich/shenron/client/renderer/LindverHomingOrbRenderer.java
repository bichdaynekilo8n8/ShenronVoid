package com.bich.shenron.client.renderer;

import com.bich.shenron.entity.LindverHomingOrbEntity;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.resources.ResourceLocation;

/**
 * Skill 10's energy globes are intentionally particle-rendered in their own
 * entity tick; this lightweight renderer prevents missing-model quads.
 */
public final class LindverHomingOrbRenderer extends EntityRenderer<LindverHomingOrbEntity> {
    private static final ResourceLocation PARTICLES = ResourceLocation.fromNamespaceAndPath(
            "minecraft", "textures/particle/particles.png");

    public LindverHomingOrbRenderer(EntityRendererProvider.Context context) {
        super(context);
        this.shadowRadius = 0.0F;
    }

    @Override
    public ResourceLocation getTextureLocation(LindverHomingOrbEntity entity) {
        return PARTICLES;
    }
}
