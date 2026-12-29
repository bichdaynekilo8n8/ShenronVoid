package com.bich.shenron.client.renderer.layer;

import com.bich.shenron.ShenronMod;
import com.bich.shenron.client.renderer.ShenronGiantShadowRenderer;
import com.bich.shenron.entity.ShenronGiantShadowEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import software.bernie.geckolib.cache.object.BakedGeoModel;
import software.bernie.geckolib.cache.object.GeoBone;
import software.bernie.geckolib.renderer.GeoRenderer;
import software.bernie.geckolib.renderer.layer.GeoRenderLayer;
import software.bernie.geckolib.util.RenderUtil;

import static com.bich.shenron.client.renderer.ShenronVfxGeometry.*;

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
                var out = buffers.getBuffer(SILVER);
                if (eye) eyes(out, copy, opacity);
                else trim(out, copy, opacity, chest);
            });
        } finally {
            pose.popPose();
        }
    }

    private static void eyes(VertexConsumer out, PoseStack stack, double alpha) {
        slit(out, stack, .080, .019, -.011, color(alpha * .82, 0x9D47E9));
        slit(out, stack, .061, .010, -.013, color(alpha, 0xF4DDFF));
    }

    private static void slit(VertexConsumer out, PoseStack stack, double width, double height, double depth, int dye) {
        var a = new Vec3(-width, -.005, depth);
        var b = new Vec3(0, height, depth);
        var c = new Vec3(width, .003, depth);
        var d = new Vec3(0, -height, depth);
        tri(out, stack, a, b, c, dye);
        tri(out, stack, a, c, d, dye);
    }

    private static void trim(VertexConsumer out, PoseStack stack, double alpha, boolean chest) {
        double half = chest ? .266 : .158, z = chest ? -.213 : -.188;
        double y = chest ? .278 : .143;
        for (int side = -1; side <= 1; side += 2) {
            Vec3 a = new Vec3(side * half * .30, y, z);
            Vec3 b = new Vec3(side * half, y, z);
            Vec3 c = b.add(0, -.098, 0);
            line(out, stack, a, b, .012, color(alpha * .46, 0x7E58B4));
            line(out, stack, b, c, .010, color(alpha * .53, 0xC0A5EC));
            line(out, stack, a.lerp(b, .22), b, .004, color(alpha * .96, 0xEBE2FF));
        }
    }
}
