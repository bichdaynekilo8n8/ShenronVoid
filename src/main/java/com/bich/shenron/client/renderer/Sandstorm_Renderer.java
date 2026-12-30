package com.bich.shenron.client.renderer;

import com.bich.shenron.ShenronMod;
import com.bich.shenron.client.animation.Sandstorm_Animation;
import com.bich.shenron.entity.ShenronSilverTornadoEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;


import com.bich.shenron.client.renderer.SkillMeshes.*;
import static com.bich.shenron.combat.ShenronPhase3HazardRules.TORNADO_ABOVE_BASE;
import static com.bich.shenron.combat.ShenronPhase3HazardRules.TORNADO_BELOW_BASE;
import static com.bich.shenron.combat.ShenronPhase3HazardRules.TORNADO_DAMAGE_INTERVAL;
import static com.bich.shenron.combat.ShenronPhase3HazardRules.TORNADO_HALF_WIDTH;

/** Phase 3 tornado mesh. All trails and debris share the lifetime of the tracked entity. */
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
    public void render(ShenronSilverTornadoEntity tornado, float yaw, float partialTick,
                       PoseStack stack, MultiBufferSource buffers, int light) {
        float age = tornado.visualAge(partialTick);
        double visible = Sandstorm_Animation.visibility(age, ShenronSilverTornadoEntity.DURATION_TICKS);
        Vec3 base = tornado.getPosition(partialTick);
        double angle = age * .16 + (tornado.getUUID().getLeastSignificantBits() & 1023) * Math.TAU / 1024;
        double height = TORNADO_ABOVE_BASE + TORNADO_BELOW_BASE;
        double radius = TORNADO_HALF_WIDTH;
        double pulse = Math.exp(-(age % TORNADO_DAMAGE_INTERVAL) * .55);
        var origin = base.add(0, -TORNADO_BELOW_BASE, 0);
        var axis = new Vec3(Math.sin(angle), 0, Math.cos(angle));
        SkillMeshes.model(Asset.TORNADO, tornado.getUUID(), origin, axis,
                radius, height, radius, visible, age, Priority.BODY);
        SkillMeshes.model(Asset.TORNADO_EDGE, tornado.getUUID(), origin, SkillMeshes.FORWARD,
                radius, height, radius, .36 + .29 * pulse, age, Priority.CUE);
        SkillMeshes.ground(Asset.TORNADO_DUST, tornado.getUUID(), base.add(0, .05, 0),
                radius, radius, .66 + .27 * pulse, age, Priority.BODY);
        super.render(tornado, yaw, partialTick, stack, buffers, light);
    }

    @Override
    public ResourceLocation getTextureLocation(ShenronSilverTornadoEntity tornado) {
        return TEXTURE;
    }
}
