package com.bich.shenron.client.renderer;

import static com.bich.shenron.client.renderer.PhotonSkillVfx.*;
import static com.bich.shenron.client.renderer.PhotonSkillVfx.Asset.*;
import static com.bich.shenron.client.renderer.PhotonSkillVfx.Priority.*;

import com.bich.shenron.ShenronMod;
import com.bich.shenron.entity.ShenronSilverTornadoEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import static com.bich.shenron.combat.ShenronPhase3HazardRules.TORNADO_ABOVE_BASE;
import static com.bich.shenron.combat.ShenronPhase3HazardRules.TORNADO_BELOW_BASE;
import static com.bich.shenron.combat.ShenronPhase3HazardRules.TORNADO_HALF_WIDTH;

/** Phase 3 tornado VFX follows the tracked hazard and its combat clock. */
public final class Sandstorm_Renderer extends EntityRenderer<ShenronSilverTornadoEntity> {
    private static final ResourceLocation TEXTURE = ResourceLocation.fromNamespaceAndPath(
            ShenronMod.MODID, "textures/entity/sandstorm_silver.png");
    public Sandstorm_Renderer(EntityRendererProvider.Context context) {
        super(context);
    }

    @Override
    public boolean shouldRender(ShenronSilverTornadoEntity tornado, Frustum frustum,
                                double cameraX, double cameraY, double cameraZ) {
        double distanceSqr = tornado.distanceToSqr(cameraX, cameraY, cameraZ);
        Vec3 base = tornado.position();
        double width = TORNADO_HALF_WIDTH + 0.20;
        return tornado.shouldRenderAtSqrDistance(distanceSqr) && frustum.isVisible(new AABB(
                base.x - width, base.y - TORNADO_BELOW_BASE, base.z - width,
                base.x + width, base.y + TORNADO_ABOVE_BASE, base.z + width));
    }

    @Override
    public void render(ShenronSilverTornadoEntity tornado, float yaw, float partial, PoseStack pose,
                       MultiBufferSource buffers, int light) {
        Vec3 at = tornado.getPosition(partial);
        double age = tornado.visualAge(partial);
        double alpha = Math.clamp(age / 9, .24, 1);
        model(TORNADO, tornado.getUUID(), at, Vec3.directionFromRotation(0, (float) (age * 9)),
                TORNADO_HALF_WIDTH, TORNADO_ABOVE_BASE, TORNADO_HALF_WIDTH, alpha, age, BODY);
        ground(TORNADO_DUST, tornado.getUUID(), at.add(0, .04, 0), TORNADO_HALF_WIDTH, TORNADO_HALF_WIDTH, alpha, age, CUE);
        model(TORNADO_EDGE, tornado.getUUID(), at.subtract(0, TORNADO_BELOW_BASE, 0), FORWARD,
                TORNADO_HALF_WIDTH, TORNADO_ABOVE_BASE + TORNADO_BELOW_BASE, TORNADO_HALF_WIDTH,
                .7 * alpha, age, CUE);
        super.render(tornado, yaw, partial, pose, buffers, light);
    }

    @Override public ResourceLocation getTextureLocation(ShenronSilverTornadoEntity entity) { return TEXTURE; }
}
