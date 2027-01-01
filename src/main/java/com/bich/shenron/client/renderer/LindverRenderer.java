package com.bich.shenron.client.renderer;

import com.bich.shenron.client.model.LindverGeoModel;
import com.bich.shenron.combat.LindverEarlySkillRules;
import com.bich.shenron.entity.LindverEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.resources.ResourceLocation;
import software.bernie.geckolib.util.Color;

/** Render only Lindver as the winged Ender-themed figure, never vanilla Wardens. */
public final class LindverRenderer extends LindverRigRenderer<LindverEntity> {
    @Override public boolean shouldShowName(LindverEntity entity){return !entity.isLinkedMaterializing()&&!entity.isPhaseFourFarewell()&&super.shouldShowName(entity);}
    private final CastingSocketLayer<LindverEntity> socketLayer = new CastingSocketLayer<>(this);
    private final com.bich.shenron.client.renderer.layer.DeferredBoneRender invocationDeferred=new com.bich.shenron.client.renderer.layer.DeferredBoneRender();
    private final LindverRigSockets<LindverEntity> rigSockets = new LindverRigSockets<>(this);
    private static final class Model extends LindverGeoModel {
        private final com.bich.shenron.client.animation.FramePoseCache poses = new com.bich.shenron.client.animation.FramePoseCache();

        @Override public void handleAnimations(LindverEntity entity, long id,
                software.bernie.geckolib.animation.AnimationState<LindverEntity> state, float partial) {
            if (poses.replay(entity, getAnimationProcessor().getRegisteredBones())) return;
            super.handleAnimations(entity, id, state, partial);
            poses.save(entity);
        }
    }

    public LindverRenderer(EntityRendererProvider.Context context) {
        super(context, new Model());
        this.shadowRadius = 0.8F;
        this.addRenderLayer(socketLayer);
        this.addRenderLayer(new com.bich.shenron.client.renderer.layer.ShenronCinematicAnchorLayer<>(this, invocationDeferred));
        this.addRenderLayer(new com.bich.shenron.client.renderer.layer.ShenronPhaseMaterialLayer<>(this));
        this.addRenderLayer(new com.bich.shenron.client.renderer.layer.LindverEmissiveLayer(this));
        addRenderLayer(rigSockets);
        addRenderLayer(new LindverAfterimages(this));
    }

    @Override
    protected void applyRotations(LindverEntity entity, PoseStack poseStack,
                                  float ageInTicks, float yaw, float partialTick, float scale) {
        if (entity.getEarlySkillPose() == LindverEarlySkillRules.POSE_AIR_SLASH && entity.isAlive()) {
            super.applyRotations(entity, poseStack, ageInTicks, entity.getVisualAirSlashYaw(partialTick), partialTick, scale);
            return;
        }
        if (entity.getUltimateLaserPhase() != 0 && !entity.isDeadOrDying()) {
            var direction = entity.getVisualUltimateLaserDirection(partialTick);
            float aimYaw = (float) Math.toDegrees(Math.atan2(-direction.x, direction.z));
            poseStack.mulPose(com.mojang.math.Axis.YP.rotationDegrees(180.0F - aimYaw));
            return;
        }
        if (entity.isPhaseFourFarewell()) {
            poseStack.mulPose(com.mojang.math.Axis.YP.rotationDegrees(180.0F - yaw));
            return;
        }
        super.applyRotations(entity, poseStack, ageInTicks, yaw, partialTick, scale);
    }

    @Override
    public RenderType getRenderType(LindverEntity entity, ResourceLocation texture,
                                    MultiBufferSource buffers, float partialTick) {
        // Materialization needs real alpha; normal combat keeps crisp cutout edges.
        return (entity.isPhaseFiveShadow() || entity.isSummoning() || entity.isPhaseFourFarewell())
                ? RenderType.entityTranslucent(texture)
                : RenderType.entityCutoutNoCull(texture);
    }

    @Override
    public Color getRenderColor(LindverEntity entity, float partialTick, int packedLight) {
        if (isPhantom(entity))
            return Color.ofRGBA(127, 148, 185, (int) (225 * phantomOpacity(entity, partialTick)));
        if (entity.isPhaseFiveShadow()) return Color.ofRGBA(255, 255, 255, 255);
        if (entity.isPhaseFourFarewell()) {
            float opacity = com.bich.shenron.combat.ShenronPhase5Rules.farewellOpacity(
                    entity.getFarewellTicks() + partialTick);
            return Color.ofRGBA(216, 229, 250, Math.round(opacity * 255.0F));
        }
        if (!entity.isSummoning())
            return super.getRenderColor(entity, partialTick, packedLight);
        float progress = entity.getSummonProgress(partialTick);
        progress = progress * progress * (3.0F - 2.0F * progress);
        int alpha = Math.max(entity.isLinkedMaterializing()?0:8, Math.min(255, Math.round(progress * 255.0F)));
        float silhouette=entity.isLinkedMaterializing()?com.bich.shenron.combat.LindverInvocationRules.silhouette(entity.getMaterializationTicks(partialTick)):0;
        return Color.ofRGBA(Math.round(225+(29-225)*silhouette),Math.round(236+(39-236)*silhouette),Math.round(255+(58-255)*silhouette),alpha);
    }

    @Override
    public void render(
            LindverEntity entity,
            float yaw,
            float partialTick,
            PoseStack poseStack,
            MultiBufferSource buffers,
            int packedLight
    ) {
        partialTick = com.bich.shenron.client.animation.FramePoseCache.partial(entity, partialTick);
        boolean abyssalPhantom = isPhantom(entity);
        if (entity.isPhaseFiveShadow() && !abyssalPhantom) buffers = ShadowOpacity.translucent(buffers);
        float progress = entity.getSummonProgress(partialTick);

        progress = progress * progress * (3.0F - 2.0F * progress);

        float scale = entity.isSummoning()&&!entity.isPhaseFourFarewell()&&!entity.isPhaseFiveShadow()
                ? 0.72F + 0.28F * progress
                : 1.0F;

        invocationDeferred.beginFrame();
        this.shadowRadius=entity.isLinkedMaterializing()?.8F*progress:.8F;
        if (abyssalPhantom) this.shadowRadius *= (float) (.55 * phantomOpacity(entity, partialTick));
        if(entity.isPhaseFourFarewell())this.shadowRadius*=com.bich.shenron.combat.ShenronPhase5Rules.farewellOpacity(entity.getFarewellTicks()+partialTick);
        poseStack.pushPose();
        int early = entity.getEarlySkillPose();
        int late = entity.getLateSkillPose();
        var socket = entity.getUltimateLaserPhase() != 0 || early == LindverEarlySkillRules.POSE_DRAGON_CHARGE
                || early == LindverEarlySkillRules.POSE_DRAGON_RELEASE
                ? com.bich.shenron.combat.CastingSockets.Socket.MOUTH
                : switch (late) {
                    case com.bich.shenron.combat.LindverLateSkillRules.BARRAGE_RISE,
                         com.bich.shenron.combat.LindverLateSkillRules.BARRAGE_HOVER ->
                            com.bich.shenron.combat.CastingSockets.Socket.CHEST;
                    case com.bich.shenron.combat.LindverLateSkillRules.IMPALE_RUSH,
                         com.bich.shenron.combat.LindverLateSkillRules.IMPALE_HOLD ->
                            com.bich.shenron.combat.CastingSockets.Socket.PALM_R;
                    default -> null;
                };
        socketLayer.begin(entity, poseStack, partialTick, socket, getRenderOffset(entity, partialTick));
        rigSockets.begin(entity, partialTick, poseStack);

        poseStack.scale(scale, scale, scale);

        // Rig audit: face/eyes point toward model -Z; Root has no Y rotation.
        // GeckoLib already applies (180 - bodyYaw). A second 180 here reverses
        // both the face and forward locomotion relative to the server's hit arc.

        try {
            super.render(entity, yaw, partialTick, poseStack, buffers, packedLight);
            socketLayer.finish(partialTick, poseStack, buffers);
        } catch (RuntimeException | Error error) {
            invocationDeferred.discard();
            throw error;
        } finally {
            rigSockets.end();
            socketLayer.reset();
            poseStack.popPose();
        }
        if (ShaderPackState.shadowPass()) invocationDeferred.discard();
        else invocationDeferred.flush();
    }

    private static boolean isPhantom(LindverEntity entity) {
        return entity.isPhaseFiveShadow() && !entity.isPhaseFiveUltimateShadow();
    }

    private static double phantomOpacity(LindverEntity entity, float partial) {
        if (entity.getPhantomBorn() < 0) return 1;
        double t = Math.clamp((entity.level().getGameTime() - entity.getPhantomBorn() + partial) / 12, 0, 1);
        return .12 + .88 * t * t * (3 - 2 * t);
    }

    @Override
    public boolean shouldRender(LindverEntity entity, Frustum frustum,
                                double cameraX, double cameraY, double cameraZ) {
        if(entity.isLinkedMaterializing()){
            var owner=entity.getInvocationOwner();
            if(owner!=null&&entity.distanceToSqr(cameraX,cameraY,cameraZ)<=128*128)
                return frustum.isVisible(new net.minecraft.world.phys.AABB(owner.position(),entity.position()).inflate(4));
        }
        // Large wings may extend beyond the narrow humanoid collision box.
        return (entity.getUltimateLaserPhase() != 0
                && frustum.isVisible(LindverUltimateLaserVfx.bounds(entity)))
                || super.shouldRender(entity, frustum, cameraX, cameraY, cameraZ)
                || frustum.isVisible(entity.getBoundingBox().inflate(4.0D, 2.0D, 4.0D));
    }
}
