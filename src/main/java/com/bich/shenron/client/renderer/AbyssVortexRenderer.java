package com.bich.shenron.client.renderer;

import static com.bich.shenron.client.renderer.PhotonSkillVfx.*;
import static com.bich.shenron.client.renderer.PhotonSkillVfx.Asset.*;
import static com.bich.shenron.client.renderer.PhotonSkillVfx.Priority.*;

import com.bich.shenron.ShenronMod;
import com.bich.shenron.combat.AbyssVortexRules;
import com.bich.shenron.entity.ShenronAbyssVortexEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** Skill 35: giant ground-anchored 3D funnel, rotating ribbons and harmless lightning. */
public final class AbyssVortexRenderer extends EntityRenderer<ShenronAbyssVortexEntity> {
    private static final ResourceLocation TEXTURE = ResourceLocation.fromNamespaceAndPath(
            ShenronMod.MODID, "textures/entity/sandstorm_silver.png");
    private static final float HEIGHT = (float) AbyssVortexRules.HEIGHT;

    public AbyssVortexRenderer(EntityRendererProvider.Context context) { super(context); }

    @Override
    public boolean shouldRender(ShenronAbyssVortexEntity tornado, Frustum frustum,
                                double cameraX, double cameraY, double cameraZ) {
        double distanceSqr = tornado.distanceToSqr(cameraX, cameraY, cameraZ);
        double radius = AbyssVortexRules.coreRadius(HEIGHT) * 1.05;
        Vec3 at = tornado.position();
        return tornado.shouldRenderAtSqrDistance(distanceSqr)
                && frustum.isVisible(new AABB(at.subtract(radius, .05, radius), at.add(radius, HEIGHT, radius)));
    }

    @Override
    public void render(ShenronAbyssVortexEntity vortex, float yaw, float partial, PoseStack pose,
                       MultiBufferSource buffers, int light) {
        double age = vortex.age(partial);
        double scale = AbyssVortexRules.envelope(age, AbyssVortexRules.DURATION - age);
        Vec3 at = vortex.getPosition(partial);
        double radius = AbyssVortexRules.coreRadius(HEIGHT) * scale;
        model(VORTEX_CORE, vortex.getUUID(), at, FORWARD, radius, HEIGHT * scale, radius, .92 * scale, age, BODY);
        model(VORTEX_PLASMA, vortex.getUUID(), at, Vec3.directionFromRotation(0, (float) (age * 4)),
                radius * 1.04, HEIGHT * scale, radius * 1.04, .7 * scale, age, BODY);
        for (int lane = 0; lane < 3; lane++) {
            double work = ((age + lane * 11) % 33) / 33;
            double height = HEIGHT * work;
            double reach = AbyssVortexRules.coreRadius(height) + (1 - work) * 10;
            double angle = age * .22 + lane * 2.094;
            Vec3 fragment = at.add(Math.cos(angle) * reach * scale, height * scale, Math.sin(angle) * reach * scale);
            double fade = Math.sin(Math.PI * work) * scale;
            model(VORTEX_FRAGMENTS, new Key(vortex.getUUID(), 0, lane), fragment,
                    Vec3.directionFromRotation((float) (angle * 8), (float) (angle * 50)),
                    .75, .58, .7, fade, age, DECORATION);
        }
        FractureLens.skill(at.add(0, HEIGHT * scale * .42, 0), radius, .53 * scale, age, true);
        super.render(vortex, yaw, partial, pose, buffers, light);
    }

    @Override public ResourceLocation getTextureLocation(ShenronAbyssVortexEntity entity) { return TEXTURE; }
}
