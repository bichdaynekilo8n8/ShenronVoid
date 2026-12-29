package com.bich.shenron.client.renderer;

import com.bich.shenron.client.model.ShenronGiantShadowModel;
import com.bich.shenron.client.renderer.layer.ShenronGiantShadowSwordLayer;
import com.bich.shenron.client.renderer.layer.DeferredBoneRender;
import com.bich.shenron.client.renderer.layer.SovereignPhantomLayer;
import com.bich.shenron.combat.ShenronShadowRules;
import com.bich.shenron.combat.ShenronSwordRules;
import com.bich.shenron.entity.ShenronGiantShadowEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import software.bernie.geckolib.renderer.GeoEntityRenderer;
import software.bernie.geckolib.util.Color;

import static com.bich.shenron.client.renderer.ShenronVfxGeometry.*;

/** Absolute 18.0 model scale (15 times Shenron's usual renderer scale of 1.2). */
public final class ShenronGiantShadowRenderer extends GeoEntityRenderer<ShenronGiantShadowEntity> {
    private final DeferredBoneRender deferredBoneRender = new DeferredBoneRender();
    public ShenronGiantShadowRenderer(EntityRendererProvider.Context context) {
        super(context, new ShenronGiantShadowModel());
        withScale(ShenronShadowRules.GIANT_SCALE, ShenronShadowRules.GIANT_SCALE);
        shadowRadius = 0;
        addRenderLayer(new ShenronGiantShadowSwordLayer(this, deferredBoneRender));
        addRenderLayer(new SovereignPhantomLayer(this, deferredBoneRender));
    }
    @Override public RenderType getRenderType(ShenronGiantShadowEntity entity, ResourceLocation texture,
                                               MultiBufferSource buffers, float partial) {
        return RenderType.entityTranslucent(texture);
    }
    @Override public Color getRenderColor(ShenronGiantShadowEntity entity, float partial, int light) {
        return Color.ofRGBA(171, 151, 199, (int) (255 * bodyOpacity(entity, partial)));
    }

    public static double bodyOpacity(ShenronGiantShadowEntity entity, float partial) {
        var viewer = Minecraft.getInstance().gameRenderer.getMainCamera().getPosition().subtract(entity.position());
        double proximity = viewer.y < -3 || viewer.y > 45 ? 1
                : .26 + .74 * ShenronSwordRules.between(viewer.horizontalDistance(), 6, 24);
        double arrival = .05 + .95 * ShenronSwordRules.between(entity.elapsed(partial), 0, 34);
        return .80 * (entity.opacity(partial) * 2) * proximity * arrival;
    }
    @Override public void render(ShenronGiantShadowEntity entity,float yaw,float partial,
            com.mojang.blaze3d.vertex.PoseStack stack,MultiBufferSource buffers,int light){
        if (entity.opacity(partial) <= 0) return;
        deferredBoneRender.beginFrame();
        try {
            super.render(entity,yaw,partial,stack,buffers,
                    LightTexture.pack(Math.max(7, LightTexture.block(light)), LightTexture.sky(light)));
        } catch (RuntimeException | Error exception) {
            deferredBoneRender.discard();
            throw exception;
        }
        deferredBoneRender.flush();
        aura(entity, partial, stack, buffers);
    }

    private static void aura(ShenronGiantShadowEntity entity, float partial,
                             com.mojang.blaze3d.vertex.PoseStack stack, MultiBufferSource buffers) {
        double time = entity.elapsed(partial);
        double distance = Minecraft.getInstance().gameRenderer.getMainCamera().getPosition().distanceToSqr(entity.position());
        if (distance > 176 * 176) return;
        boolean detail = distance < 100 * 100 && Minecraft.getInstance().options.particles().get().getId() == 0;
        double arrival = ShenronSwordRules.between(time, 0, 17);
        double alpha = bodyOpacity(entity, partial) * arrival;
        double summon = 1 - ShenronSwordRules.between(time, 18, 48);
        var out = buffers.getBuffer(SILVER);
        stack.pushPose();
        stack.translate(0, .07, 0);
        ring(out, stack, 8 + 5 * summon, .21, detail ? 52 : 28, 0, color(alpha * .81, 0x3B165F));
        ring(out, stack, 7.7 + 4.8 * summon, .061, detail ? 52 : 28, 0, color(alpha * (.63 + .22 * summon), 0xCEAFFB));
        for (int strand = 0; strand < 3; strand++) {
            Vec3 last = null;
            int steps = detail ? 24 : 12;
            for (int i = 0; i <= steps; i++) {
                double u = i / (double) steps;
                double angle = strand * Math.TAU / 3 - time * .051 + u * 4.35;
                double radius = (10.8 + summon * 3) * (1 - .57 * u);
                Vec3 next = new Vec3(Math.cos(angle) * radius, u * (26 + 6 * summon), Math.sin(angle) * radius);
                if (last != null) {
                    line(out, stack, last, next, .14 + .36 * summon,
                            color(alpha * (.26 + .17 * summon) * (1 - .62 * u), 0x33164F));
                    line(out, stack, last, next, .049, color(alpha * (.29 + .38 * summon) * (1 - .73 * u), 0x9664CF));
                }
                last = next;
            }
        }
        stack.popPose();
    }
    @Override public boolean shouldRender(ShenronGiantShadowEntity entity, Frustum frustum,
                                           double x, double y, double z) {
        // Include the raised sword as well as the 35-block-tall body.
        return entity.shouldRenderAtSqrDistance(entity.distanceToSqr(x, y, z))
                && frustum.isVisible(entity.getBoundingBox().inflate(160));
    }
    @Override protected void applyRotations(ShenronGiantShadowEntity entity,
            com.mojang.blaze3d.vertex.PoseStack stack,float age,float yaw,float partial,float nativeScale) {
        super.applyRotations(entity,stack,age,entity.getYRot(),partial,nativeScale);
    }

}
