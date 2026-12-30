package com.bich.shenron.client.renderer.layer;

import com.bich.shenron.ShenronMod;
import com.bich.shenron.client.renderer.ShenronGiantShadowRenderer;
import com.bich.shenron.entity.ShenronGiantShadowEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.bich.shenron.client.renderer.SkillMeshes;
import com.bich.shenron.client.renderer.SkillMeshes.Asset;
import com.bich.shenron.client.renderer.SkillMeshes.Priority;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import software.bernie.geckolib.cache.object.BakedGeoModel;
import software.bernie.geckolib.cache.object.GeoBone;
import software.bernie.geckolib.renderer.GeoRenderer;
import software.bernie.geckolib.renderer.layer.GeoRenderLayer;
import software.bernie.geckolib.util.RenderUtil;

import static com.bich.shenron.client.renderer.ShenronVfxGeometry.color;

/** UV-matched fractures and rig-local silver edges on the animated armor. */
public final class SovereignPhantomLayer extends GeoRenderLayer<ShenronGiantShadowEntity> {
    private static final RenderType FRACTURES = RenderType.entityTranslucentEmissive(
            ResourceLocation.fromNamespaceAndPath(ShenronMod.MODID,
                    "textures/entity/shenron_sovereign_fractured_glowmask.png"), false);
    private final DeferredBoneRender deferred;

    public SovereignPhantomLayer(GeoRenderer<ShenronGiantShadowEntity> renderer, DeferredBoneRender deferred) {
        super(renderer);
        this.deferred = deferred;
    }

    @Override
    public void render(PoseStack pose, ShenronGiantShadowEntity entity, BakedGeoModel model, RenderType type,
                       MultiBufferSource buffers, VertexConsumer vertices, float partial, int light, int overlay) {
        double alpha = ShenronGiantShadowRenderer.bodyOpacity(entity, partial);
        if (alpha < .025) return;
        double time = entity.elapsed(partial);
        double flare = .60 + .18 * Math.sin(time * .105);
        getRenderer().reRender(model, pose, buffers, entity, FRACTURES, buffers.getBuffer(FRACTURES),
                partial, LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY, color(alpha * flare, 0xB38DEB));
    }

    @Override
    public void renderForBone(PoseStack pose, ShenronGiantShadowEntity entity, GeoBone bone, RenderType type,
                              MultiBufferSource buffers, VertexConsumer vertices, float partial, int light, int overlay) {
        if (bone.isHidden()) return;
        String name = bone.getName();
        boolean eye = name.startsWith("sovereign_eye_");
        boolean pauldron = name.endsWith("_pauldron"), chest = name.equals("void_armor_chest");
        if (!eye && !pauldron && !chest) return;
        double opacity = ShenronGiantShadowRenderer.bodyOpacity(entity, partial);
        if (opacity < .025) return;
        pose.pushPose();
        try {
            RenderUtil.translateToPivotPoint(pose, bone);
            deferred.enqueue(pose, copy -> {
                var point = SkillMeshes.socket(copy, 0, -.005, -.013);
                double radius = eye ? .084 : chest ? .47 : .29;
                SkillMeshes.model(eye ? Asset.INHERITED_CORE : Asset.SILVER_SHARDS,
                        new SkillMeshes.Key(entity.getUUID(), name.hashCode(), 0), point, entity.getLookAngle(),
                        radius, radius * .34, radius * .43, opacity, entity.tickCount + partial, Priority.BODY);
            });
        } finally {
            pose.popPose();
        }
    }
}
