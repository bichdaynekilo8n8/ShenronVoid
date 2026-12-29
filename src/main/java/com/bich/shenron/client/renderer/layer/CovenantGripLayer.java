package com.bich.shenron.client.renderer.layer;

import com.bich.shenron.client.renderer.CovenantSwordRenderer;
import com.bich.shenron.client.renderer.CinematicRenderPipeline;
import com.bich.shenron.client.renderer.ShenronVfxGeometry;
import com.bich.shenron.entity.ShenronBossEntity;
import com.bich.shenron.world.altar.CovenantTimeline;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.world.phys.Vec3;
import software.bernie.geckolib.cache.object.GeoBone;
import software.bernie.geckolib.renderer.GeoRenderer;
import software.bernie.geckolib.renderer.layer.GeoRenderLayer;
import software.bernie.geckolib.util.RenderUtil;

import static com.bich.shenron.client.renderer.CinematicRenderPipeline.COVENANT_SILVER;

/** Reads the final Gecko transforms during the ritual's normal entity render. */
public final class CovenantGripLayer extends GeoRenderLayer<ShenronBossEntity> {
    private final DeferredBoneRender deferred;

    public CovenantGripLayer(GeoRenderer<ShenronBossEntity> renderer, DeferredBoneRender deferred) {
        super(renderer);
        this.deferred = deferred;
    }

    @Override
    public void renderForBone(PoseStack pose, ShenronBossEntity boss, GeoBone bone, RenderType type,
                              MultiBufferSource buffers, VertexConsumer vertices, float partial, int light, int overlay) {
        if (!CinematicRenderPipeline.mainView()) return;
        CovenantSwordRenderer.captureGrip(boss, pose, bone, partial);
        if (!boss.isCovenantSummoning()) return;
        if (!"head".equals(bone.getName())) return;
        double age = boss.covenantAge(partial);
        double glow = CovenantTimeline.envelope(age, CovenantTimeline.EMERGE + 17, CovenantTimeline.EMERGE + 37,
                CovenantTimeline.SILENCE + 4, CovenantTimeline.END);
        if (glow <= 0) return;
        pose.pushPose();
        RenderUtil.translateToPivotPoint(pose, bone);
        deferred.enqueue(pose, stack -> {
            var out = buffers.getBuffer(COVENANT_SILVER);
            for (double x : new double[]{-.125, .125}) {
                eye(out, stack, x, .057, .021, -.258, ShenronVfxGeometry.color(glow * .60, 0x38DCFF));
                eye(out, stack, x, .042, .009, -.260, ShenronVfxGeometry.color(glow, 0xE4FFFF));
            }
        });
        pose.popPose();
    }

    private static void eye(VertexConsumer out, PoseStack stack, double x, double width, double height, double z, int color) {
        var lowerLeft = new Vec3(x - width, .258 - height, z);
        var upperLeft = new Vec3(x - width, .258 + height, z);
        var lowerRight = new Vec3(x + width, .258 - height, z);
        var upperRight = new Vec3(x + width, .258 + height, z);
        ShenronVfxGeometry.tri(out, stack, lowerLeft, upperLeft, lowerRight, color);
        ShenronVfxGeometry.tri(out, stack, upperLeft, upperRight, lowerRight, color);
    }
}
