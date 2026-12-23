package com.bich.shenron.client.renderer;

import com.bich.shenron.client.model.LindverGeoModel;
import com.bich.shenron.combat.LindverEarlySkillRules;
import com.bich.shenron.entity.LindverEntity;
import com.bich.shenron.entity.LindverWeaponDefinition;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.world.phys.Vec3;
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
    private final com.bich.shenron.client.renderer.layer.InvocationAnchorLayer<LindverEntity> invocationAnchors;
    private final ShadowChainHandLayer<LindverEntity> chainHand = new ShadowChainHandLayer<>(this);
    private final LindverPowerAuraLayer powerAura = new LindverPowerAuraLayer(this);
    private final LindverClawTrailLayer clawTrail = new LindverClawTrailLayer(this);
    private final LindverImpaleLayer impaleTrail = new LindverImpaleLayer(this);
    private final LindverPhantomLayer phantom = new LindverPhantomLayer(this, invocationDeferred);
    public LindverRenderer(EntityRendererProvider.Context context) {
        super(context, new LindverGeoModel());
        this.shadowRadius = 0.8F;
        this.addRenderLayer(socketLayer);
        invocationAnchors=new com.bich.shenron.client.renderer.layer.InvocationAnchorLayer<>(this,invocationDeferred);this.addRenderLayer(invocationAnchors);
        this.addRenderLayer(new com.bich.shenron.client.renderer.layer.LindverFarewellLayer(this));
        addRenderLayer(chainHand);
        addRenderLayer(phantom);
        addRenderLayer(powerAura);
        addRenderLayer(clawTrail);
        addRenderLayer(impaleTrail);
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
        if (LindverPhantomRenderer.applies(entity))
            return Color.ofRGBA(120, 84, 164, (int) (247 * LindverPhantomRenderer.appearance(entity, partialTick)));
        if (entity.isPhaseFiveShadow()) return Color.ofRGBA(255, 255, 255, 255);
        if (entity.isPhaseFourFarewell()) {
            float opacity = com.bich.shenron.combat.ShenronPhase5Rules.farewellOpacity(
                    entity.getFarewellTicks() + partialTick);
            return Color.ofRGBA(218, 222, 255, Math.round(opacity * 255.0F));
        }
        if (!entity.isSummoning())
            return super.getRenderColor(entity, partialTick, packedLight);
        float progress = entity.getSummonProgress(partialTick);
        progress = progress * progress * (3.0F - 2.0F * progress);
        int alpha = Math.max(entity.isLinkedMaterializing()?0:8, Math.min(255, Math.round(progress * 255.0F)));
        float silhouette=entity.isLinkedMaterializing()?com.bich.shenron.combat.LindverInvocationRules.silhouette(entity.getMaterializationTicks(partialTick)):0;
        return Color.ofRGBA(Math.round(226+(38-226)*silhouette),Math.round(208+(24-208)*silhouette),Math.round(255+(61-255)*silhouette),alpha);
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
        if (entity.isPhaseFiveShadow()) {
            Vec3 at = entity.getPosition(partialTick);
            boolean ultimate = entity.isPhaseFiveUltimateShadow();
            double age = entity.getPhantomBorn() >= 0
                    ? entity.level().getGameTime() - entity.getPhantomBorn() + partialTick : entity.tickCount + partialTick;
            double arrival = 1 - Math.clamp(age / (ultimate ? 50 : 24), 0, 1);
            if (ultimate) PhotonSkillVfx.model(PhotonSkillVfx.Asset.ULTIMATE_GATE, entity.getUUID(),
                    at, PhotonSkillVfx.FORWARD, 3.8, 4.5, 3.8, arrival, age, PhotonSkillVfx.Priority.CUE);
            else PhotonSkillVfx.ground(PhotonSkillVfx.Asset.LINDVER_GATE, entity.getUUID(),
                    at.add(0, .041, 0), 2.8, 2.8, arrival, age, PhotonSkillVfx.Priority.CUE);
            PhotonSkillVfx.model(PhotonSkillVfx.Asset.SHADOW_COAT, entity.getUUID(), at,
                    PhotonSkillVfx.FORWARD, 1.08, entity.getBbHeight() * 1.02, 1.08,
                    .32 + .45 * arrival, age, PhotonSkillVfx.Priority.BODY);
        }
        boolean abyssalPhantom = LindverPhantomRenderer.applies(entity);
        if (entity.isPhaseFiveShadow() && !abyssalPhantom) buffers = ShadowOpacity.translucent(buffers);
        float progress = entity.getSummonProgress(partialTick);

        progress = progress * progress * (3.0F - 2.0F * progress);

        float scale = entity.isSummoning()&&!entity.isPhaseFourFarewell()&&!entity.isPhaseFiveShadow()
                ? 0.72F + 0.28F * progress
                : 1.0F;

        invocationDeferred.beginFrame();invocationAnchors.begin(entity,partialTick,poseStack);
        this.shadowRadius=entity.isLinkedMaterializing()?.8F*progress:.8F;
        if (abyssalPhantom) this.shadowRadius *= (float) (.55 * LindverPhantomRenderer.appearance(entity, partialTick));
        if(entity.isPhaseFourFarewell())this.shadowRadius*=com.bich.shenron.combat.ShenronPhase5Rules.farewellOpacity(entity.getFarewellTicks()+partialTick);
        poseStack.pushPose();
        var socket = entity.getUltimateLaserPhase() != 0
                || entity.getEarlySkillPose() == LindverEarlySkillRules.POSE_DRAGON_CHARGE
                || entity.getEarlySkillPose() == LindverEarlySkillRules.POSE_DRAGON_RELEASE
                ? com.bich.shenron.combat.CastingSockets.Socket.MOUTH
                : entity.getLateSkillPose() == com.bich.shenron.combat.LindverLateSkillRules.BARRAGE_HOVER
                    || entity.getLateSkillPose() == com.bich.shenron.combat.LindverLateSkillRules.BARRAGE_RISE
                    ? com.bich.shenron.combat.CastingSockets.Socket.CHEST : null;
        socketLayer.begin(entity, poseStack, partialTick, socket);
        phantom.begin(entity, partialTick, poseStack);
        chainHand.begin(entity, partialTick, poseStack, entity.getEarlySkillPose() == LindverEarlySkillRules.POSE_SHADOW_CHAIN);
        var aura = LindverPowerAuraRenderer.visibleAura(entity);
        boolean aerial = LindverAerialAssaultRenderer.collectWings(entity);
        powerAura.begin(entity, poseStack, aura != null || aerial);
        clawTrail.begin(entity, partialTick, poseStack);
        impaleTrail.begin(entity, partialTick, poseStack);

        poseStack.scale(scale, scale, scale);

        // Rig audit: face/eyes point toward model -Z; Root has no Y rotation.
        // GeckoLib already applies (180 - bodyYaw). A second 180 here reverses
        // both the face and forward locomotion relative to the server's hit arc.

        try {super.render(
                entity,
                yaw,
                partialTick,
                poseStack,
                buffers,
                packedLight
        );
        socketLayer.finish(partialTick, poseStack, buffers);
        LindverHomingOrbRenderer.observeCharge(entity, partialTick);
        phantom.finish();
        clawTrail.finish(partialTick);
        } catch(RuntimeException|Error error){invocationDeferred.discard();powerAura.take();clawTrail.reset();throw error;}
        finally{socketLayer.reset();impaleTrail.reset();poseStack.popPose();}
        var wingJoints = powerAura.take();
        if (aura != null) LindverPowerAuraRenderer.collect(entity, aura, partialTick, wingJoints);
        if (aerial && wingJoints != null)
            LindverAerialAssaultRenderer.wings(entity, partialTick, aura == null ? wingJoints : wingJoints.clone());
        if (ShaderPackState.shadowPass()) {
            invocationDeferred.discard();
            return;
        }
        invocationDeferred.flush();
        if (entity.isSummoning() || abyssalPhantom) {
            long visualTick = com.bich.shenron.temporal.TemporalEntityTime.time(entity);
            if (visualTick % 14 == 0) PhotonCombatVfx.play(PhotonCombatVfx.Cue.AURA, entity.getUUID(), visualTick,
                    entity.getPosition(partialTick).add(0, 0.45, 0), null);
        }
        if (entity.getEarlySkillPose() == LindverEarlySkillRules.POSE_AIR_SLASH) {
            var weapon = getGeoModel().getAnimationProcessor()
                    .getBone(LindverWeaponDefinition.ROOT_BONE);
            LindverAirSlashRenderer.charge(entity, partialTick, weapon, modelRenderTranslations, poseStack, buffers);
        }
        LindverUltimateLaserRenderer.render(entity, partialTick, poseStack, buffers);
        if (entity.isPhaseFourFarewell())
            ShenronSovereignRenderer.renderFarewell(entity, partialTick, poseStack, buffers);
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
                && frustum.isVisible(LindverUltimateLaserRenderer.bounds(entity)))
                || super.shouldRender(entity, frustum, cameraX, cameraY, cameraZ)
                || LindverPowerAuraRenderer.waveVisible(entity, frustum, cameraX, cameraY, cameraZ)
                || frustum.isVisible(entity.getBoundingBox().inflate(4.0D, 2.0D, 4.0D));
    }
}
