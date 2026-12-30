package com.bich.shenron.client.renderer;

import com.bich.shenron.ShenronMod;
import com.bich.shenron.client.animation.Sandstorm_Animation;
import com.bich.shenron.combat.AbyssVortexRules;
import com.bich.shenron.entity.ShenronAbyssVortexEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.resources.ResourceLocation;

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
        // The ribbon is taller/wider than the visual entity's small hitbox.
        return tornado.shouldRenderAtSqrDistance(distanceSqr)
                && frustum.isVisible(tornado.getBoundingBox().inflate(30D, 4D, 30D));
    }

    @Override
    public void render(ShenronAbyssVortexEntity tornado, float yaw, float partialTick,
                       PoseStack poseStack, MultiBufferSource buffers, int light) {
        float age = (float)tornado.age(partialTick);
        float visible = (float)tornado.visibility(partialTick);
        if (visible <= 0.0F || ShaderPackState.shadowPass()) return;
        var at = tornado.getPosition(partialTick);
        double floor = ShenronAbyssVortexEntity.ground(tornado.level(), at.x, at.z);
        if (Double.isFinite(floor)) at = new net.minecraft.world.phys.Vec3(at.x, floor, at.z);
        double radius = AbyssVortexRules.coreRadius(HEIGHT);
        double rotation = Sandstorm_Animation.rotation(age, 0);
        var axis = new net.minecraft.world.phys.Vec3(Math.sin(rotation), 0, Math.cos(rotation));
        SkillMeshes.model(SkillMeshes.Asset.VORTEX_CORE, tornado.getUUID(), at, axis,
                radius, HEIGHT, radius, visible, age, SkillMeshes.Priority.CUE);
        SkillMeshes.model(SkillMeshes.Asset.VORTEX_PLASMA, tornado.getUUID(), at, axis.reverse(),
                radius * 1.12, HEIGHT, radius * 1.12, visible * .68, age, SkillMeshes.Priority.BODY);
        SkillMeshes.model(SkillMeshes.Asset.VORTEX_FRAGMENTS, tornado.getUUID(), at.add(0, HEIGHT * .4, 0),
                axis, radius, HEIGHT * .4, radius, visible, age, SkillMeshes.Priority.DECORATION);
        super.render(tornado, yaw, partialTick, poseStack, buffers, light);
    }

    @Override
    public ResourceLocation getTextureLocation(ShenronAbyssVortexEntity tornado) { return TEXTURE; }
}
