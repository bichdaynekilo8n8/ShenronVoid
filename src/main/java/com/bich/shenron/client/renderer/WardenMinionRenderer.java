package com.bich.shenron.client.renderer;

import com.bich.shenron.client.model.WardenMinionModel;
import com.bich.shenron.combat.ShenronWardenSummon;
import com.bich.shenron.entity.WardenMinionEntity;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Pose;
import software.bernie.geckolib.renderer.GeoEntityRenderer;
import software.bernie.geckolib.renderer.layer.AutoGlowingGeoLayer;
import software.bernie.geckolib.util.Color;

public final class WardenMinionRenderer extends GeoEntityRenderer<WardenMinionEntity> {
    public WardenMinionRenderer(EntityRendererProvider.Context context) {
        super(context, new WardenMinionModel());
        withScale(1.50F);
        shadowRadius = .44F;
        addRenderLayer(new AutoGlowingGeoLayer<>(this));
    }

    @Override
    protected float getDeathMaxRotation(WardenMinionEntity entity) {
        return 0;
    }

    @Override
    public RenderType getRenderType(WardenMinionEntity entity, ResourceLocation texture,
                                    MultiBufferSource buffers, float partial) {
        if (opacity(entity, partial) < 1 && !entity.isInvisible()) return RenderType.entityTranslucent(texture);
        return super.getRenderType(entity, texture, buffers, partial);
    }

    @Override
    public Color getRenderColor(WardenMinionEntity entity, float partial, int light) {
        float opacity = opacity(entity, partial);
        return opacity == 1 || entity.isInvisible() ? super.getRenderColor(entity, partial, light)
                : Color.ofRGBA(219, 252, 245, Math.round(255 * opacity));
    }

    private static float opacity(WardenMinionEntity entity, float partial) {
        if (!ShenronWardenSummon.marked(entity) || ShaderPackState.shadowPass()) return 1;
        if (entity.isDeadOrDying()) return (float) (1 - ease(entity.deathTime + partial, 7, 20));
        // The original clip lifts the root to ground level at 3.25 seconds.
        if (entity.hasPose(Pose.EMERGING))
            return (float) (.20 + .80 * ease(entity.summoningPoseAge(partial), 5, 65));
        return 1;
    }
    private static double ease(double time, double start, double end) {
        double progress = Math.clamp((time - start) / (end - start), 0, 1);
        return progress * progress * (3 - 2 * progress);
    }
}
