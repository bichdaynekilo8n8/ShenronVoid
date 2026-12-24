
package com.bich.shenron.client.renderer;

import com.bich.shenron.client.model.ShenronGeoModel;
import com.bich.shenron.client.renderer.layer.VoidEnergyShaderLayer;
import com.bich.shenron.client.renderer.layer.LastCovenantActorLayer;
import com.bich.shenron.client.renderer.layer.ShenronHeldSwordLayer;
import com.bich.shenron.client.renderer.layer.DeferredBoneRender;
import com.bich.shenron.entity.ShenronBossEntity;
import com.bich.shenron.world.altar.CovenantTimeline;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;

import software.bernie.geckolib.renderer.GeoEntityRenderer;
import software.bernie.geckolib.renderer.layer.AutoGlowingGeoLayer;
import software.bernie.geckolib.util.Color;

public class ShenronBossRenderer
        extends GeoEntityRenderer<ShenronBossEntity> {
    @Override public boolean shouldShowName(ShenronBossEntity entity){return !entity.isCovenantSummoning()&&!entity.isPhaseFourSummoning()&&super.shouldShowName(entity);}
    private final DeferredBoneRender deferredBoneRender = new DeferredBoneRender();
    private final com.bich.shenron.client.renderer.layer.ShenronScytheLayer scytheLayer;
    private final float ordinaryShadowRadius;
    private final com.bich.shenron.client.renderer.layer.SilverAwakeningVfx silverVfx;
    private final com.bich.shenron.client.renderer.layer.InvocationAnchorLayer<ShenronBossEntity> invocationAnchors;
    private final com.bich.shenron.client.renderer.layer.AbyssalAwakeningVfx abyssalVfx;
    private final CovenantSwordRenderer.PortalClip covenantClip = new CovenantSwordRenderer.PortalClip();
    private boolean clippingCovenant;
    private final com.bich.shenron.client.renderer.layer.CovenantGripLayer covenantGrip =
            new com.bich.shenron.client.renderer.layer.CovenantGripLayer(this);

    @Override
    public boolean shouldRender(ShenronBossEntity entity, Frustum frustum,
                                double cameraX, double cameraY, double cameraZ) {
        if (entity.isLastCovenant()) {
            var snapshot = LastCovenantPhotonVfx.snapshot(entity);
            var current = entity.getBoundingBox().inflate(12, 13, 12);
            if (snapshot != null && snapshot.departure() != null && entity.getDeathCinematicTicks() < 64)
                current = current.minmax(new net.minecraft.world.phys.AABB(snapshot.departure(), snapshot.departure()).inflate(4));
            return current.distanceToSqr(new Vec3(cameraX, cameraY, cameraZ)) <= 144 * 144 && frustum.isVisible(current);
        }
        if (entity.punishmentActive()) return frustum.isVisible(entity.getBoundingBox().inflate(
                com.bich.shenron.combat.HeavenlyPunishment.RADIUS.get(), 128, com.bich.shenron.combat.HeavenlyPunishment.RADIUS.get()));
        if (entity.isCovenantSummoning())
            return CovenantTimeline.visibleFrom(entity.altarLayout(), new Vec3(cameraX, cameraY, cameraZ))
                    && frustum.isVisible(entity.getBoundingBox().expandTowards(0, CovenantTimeline.PORTAL_HEIGHT, 0)
                    .inflate(CovenantTimeline.ARRIVAL_DISTANCE + 1.5, 1, CovenantTimeline.ARRIVAL_DISTANCE + 1.5));
        if (entity.isPhase4() && !entity.isPhaseFourSummoning()) return false;
        if(entity.isPhaseFourSummoning()){
            var body=entity.getInvocationBody();var site=entity.getInvocationGround();
            var end=body!=null?body.position():site==null?entity.position():net.minecraft.world.phys.Vec3.atBottomCenterOf(site);
            return entity.distanceToSqr(cameraX,cameraY,cameraZ)<=128*128
                    &&frustum.isVisible(new net.minecraft.world.phys.AABB(entity.position(),end).inflate(4));
        }
        if(entity.isPhase3Awakening())return entity.distanceToSqr(cameraX,cameraY,cameraZ)<=98*98
                && frustum.isVisible(entity.getBoundingBox().inflate(11*1.2*entity.getScale()+.5));
        if(entity.isSilverAwakening())return entity.distanceToSqr(cameraX,cameraY,cameraZ)<=96*96
                && frustum.isVisible(entity.getBoundingBox().inflate(3.5*entity.getScale()));
        if (com.bich.shenron.temporal.TemporalDominion.active(entity))
            return frustum.isVisible(entity.getBoundingBox().inflate(36));
        if(com.bich.shenron.entity.ShenronGiantSwordEntity.findFor(entity)!=null)
            return entity.shouldRenderAtSqrDistance(entity.distanceToSqr(cameraX,cameraY,cameraZ))
                    && frustum.isVisible(entity.getBoundingBox().inflate(12*entity.getScale()));
        if (entity.scytheAge(0)>=0 && entity.scytheAge(0)<148) return entity.distanceToSqr(cameraX,cameraY,cameraZ)<128*128&&frustum.isVisible(entity.getBoundingBox().inflate(40));
        if (entity.hasOrbitalShields() && com.bich.shenron.combat.ShenronOrbitalShields.valid(entity))
            return frustum.isVisible(entity.getBoundingBox().inflate(Math.max(5.0D,
                    com.bich.shenron.combat.ShenronOrbitalShields.radius(entity) + 1.0D)));
        if (entity.isPhaseFiveAwakening())
            return frustum.isVisible(entity.getBoundingBox().inflate(34, 18, 34));
        // The lying model spans horizontally and then floats 10 blocks above
        // the original hitbox. Vanilla frustum culling can otherwise remove
        // the whole actor while its body is still on screen. Never force it
        // to render across the entire dimension during the long finale.
        if (entity.isDeathCharging() || entity.isDeathCinematic())
            return entity.distanceToSqr(cameraX, cameraY, cameraZ) <= 192.0D * 192.0D
                    && frustum.isVisible(entity.getBoundingBox().inflate(16, 20, 16));
        if (entity.isFinalRage())
            return frustum.isVisible(entity.getBoundingBox().inflate(4));
        return super.shouldRender(entity, frustum, cameraX, cameraY, cameraZ);
    }

    @Override
    protected void applyRotations(ShenronBossEntity entity, PoseStack poseStack,
                                  float ageInTicks, float rotationYaw,
                                  float partialTick, float nativeScale) {
        if(entity.scytheAge(0)>=0&&entity.scytheAge(0)<148)rotationYaw=entity.getScytheYaw();
        if (entity.throatGrabAge(0) >= 0 && entity.throatGrabAge(0) < com.bich.shenron.combat.ThroatGrabPose.DURATION)
            rotationYaw = net.minecraft.util.Mth.rotLerp(partialTick, entity.yRotO, entity.getYRot());
        var sword=com.bich.shenron.entity.ShenronGiantSwordEntity.findFor(entity);
        if(sword!=null)rotationYaw=sword.getFacingYaw();
        if (entity.isDeathCinematic()) {
            // The GeckoLib base renderer can also apply vanilla deathTime's
            // 90-degree roll. Our root bone already owns the entire gradual
            // lying-down pose, so a second rotation hides it below terrain.
            poseStack.mulPose(Axis.YP.rotationDegrees(180.0F - rotationYaw));
            return;
        }
        super.applyRotations(entity, poseStack, ageInTicks, rotationYaw,
                partialTick, nativeScale);
    }

    @Override
    public net.minecraft.world.phys.Vec3 getRenderOffset(ShenronBossEntity entity, float partial) {
        if (entity.isCovenantSummoning())
            return CovenantTimeline.arrivalOffset(entity.covenantAge(partial),
                    net.minecraft.util.Mth.rotLerp(partial, entity.yBodyRotO, entity.yBodyRot));
        if (entity.isLastCovenant()) {
            var snapshot = LastCovenantPhotonVfx.snapshot(entity);
            if (snapshot != null) {
                float age = com.bich.shenron.client.animation.ShenronSovereignDeathPose.time(entity, partial);
                return snapshot.body(age).subtract(entity.getPosition(partial));
            }
        }
        return super.getRenderOffset(entity, partial);
    }

    @Override
    public RenderType getRenderType(ShenronBossEntity entity, ResourceLocation texture,
                                    MultiBufferSource bufferSource, float partialTick) {
        if (entity.isCovenantSummoning() && CovenantTimeline.materialization(entity.covenantAge(partialTick)) < .999)
            return RenderType.entityTranslucent(texture);
        // Shenron cross-fades out while Lindver materializes. Render selection
        // belongs here; applyRotations() is void and must only transform poses.
        if ((entity.isPhase5() && (entity.isDeathCharging() || entity.isDeathCinematic()))
                || entity.isPhaseFourSummoning() || entity.isPhaseFiveAwakening()) {
            return RenderType.entityTranslucent(texture);
        }
        if (entity.isDeathCinematic()) {
            // The body must remain solid and visible throughout the prone
            // fall and ascent. Transparency begins only during the finale.
            return entity.getDeathCinematicTicks() < 360
                    ? RenderType.entityCutoutNoCull(texture)
                    : RenderType.entityTranslucent(texture);
        }
        if (entity.isShadowClone()) {
            return RenderType.entityTranslucent(texture);
        }
        return super.getRenderType(entity, texture, bufferSource, partialTick);
    }

    @Override
    public Color getRenderColor(ShenronBossEntity entity, float partialTick, int packedLight) {
        if (entity.isCovenantSummoning()) return Color.ofRGBA(255, 255, 255,
                (int) Math.round(255 * CovenantTimeline.materialization(entity.covenantAge(partialTick))));
        if (entity.isPhase5Mirror()) return Color.ofRGBA(218, 224, 255,
                Math.round(208 * Phase5MirrorRenderer.materialization(entity, partialTick)));
        if (entity.isFinalRage()) return Color.ofRGBA(255, 155, 190, 255);
        if (entity.isPhaseFiveAwakening()) {
            float opacity = com.bich.shenron.combat.ShenronPhase5Rules.materializationOpacity(
                    entity.getCinematicTicks(partialTick));
            return Color.ofRGBA(236, 235, 255, Math.round(255.0F * opacity));
        }
        if (entity.isPhaseFourSummoning()) {
            int alpha=Math.round(255*com.bich.shenron.combat.LindverInvocationRules.ownerAlpha(entity.getCinematicTicks(partialTick)));
            return Color.ofRGBA(236, 223, 255, alpha);
        }
        if (entity.isDeathCharging()) {
            float progress = Math.min(1.0F,
                    (entity.getDeathChargeTicks() + partialTick) / 200.0F);
            float pulse = 0.5F + 0.5F * (float) Math.sin((entity.tickCount + partialTick) * 0.38F);
            int green = Math.round(240.0F + progress * 15.0F);
            int blue = Math.round(245.0F + pulse * 10.0F);
            return Color.ofRGBA(255, green, blue, 255);
        }
        if (entity.isLastCovenant()) {
            float age = com.bich.shenron.client.animation.ShenronSovereignDeathPose.time(entity, partialTick);
            var scene = LastCovenantPhotonVfx.snapshot(entity);
            float opacity = scene != null && scene.departure() != null
                    ? com.bich.shenron.entity.ShenronDeathCinematic.recallBodyAlpha(age) : 1;
            float tone = com.bich.shenron.entity.ShenronDeathCinematic.smooth(age, 540, 608);
            return Color.ofRGBA(226 + Math.round(10 * tone), 212 + Math.round(20 * tone),
                    249 - Math.round(8 * tone), Math.round(255 * opacity));
        }
        if (entity.isDeathCinematic()) {
            float deathTick = entity.getDeathCinematicTicks() + partialTick;
            if (deathTick < 360.0F) {
                return Color.ofRGBA(255, 255, 255, 255);
            }
            float fade = Math.max(0.0F, Math.min(1.0F,
                    (deathTick - 360.0F) / 40.0F));
            int alpha = deathTick >= 400.0F
                    ? 0 : Math.max(45, Math.round(255.0F * (1.0F - fade)));
            return Color.ofRGBA(245, 250, 255, alpha);
        }
        // A phase-2 shadow condenses from a faint outline into a visible spectral
        // duplicate. Use GeckoLib's own translucent model instead of a second
        // incompatible LivingEntityRenderer (The Obliterator-style fade).
        if (entity.isShadowClone() && !entity.isPhase3Clone() && !entity.isPhase5Mirror()) {
            float age = Math.max(0.0F, entity.tickCount + partialTick);
            float arrival = Math.min(1.0F, age / 16.0F);
            arrival = arrival * arrival * (3.0F - 2.0F * arrival);
            float pulse = 0.93F + 0.07F * (float) Math.sin(age * 0.13F);
            int alpha = Math.round((18.0F + 166.0F * arrival) * pulse);
            return Color.ofRGBA(175, 209, 232, Math.max(8, Math.min(190, alpha)));
        }
        if (entity.isPhase3Clone()) {
            // Emerald ghost armor fades in without a second render pass.
            float age = Math.max(0.0F, entity.tickCount + partialTick);
            float fade = Math.min(1.0F, age / 18.0F);
            fade = fade * fade * (3.0F - 2.0F * fade);
            float pulse = 0.92F + 0.08F * (float) Math.sin(age * 0.17F);
            int opacity = Math.round((10.0F + 176.0F * fade) * pulse);
            return Color.ofRGBA(119, 242, 188, Math.max(8, Math.min(198, opacity)));
        }
        return super.getRenderColor(entity, partialTick, packedLight);
    }

    private final LastCovenantActorLayer deathSockets = new LastCovenantActorLayer(this);
    private final CastingSocketLayer<ShenronBossEntity> socketLayer = new CastingSocketLayer<>(this);
    private final InheritedHealLayer inheritedHeal = new InheritedHealLayer(this);

    @Override
    public void render(ShenronBossEntity entity, float entityYaw, float partialTick,
                       PoseStack poseStack, MultiBufferSource buffers, int packedLight) {
        if (entity.punishmentActive()) HeavenlyPunishmentRenderer.render(entity,partialTick,poseStack,buffers);
        if (entity.isPhase4() && !entity.isPhaseFourSummoning()) return;
        if (!entity.isInvisible() && entity.isAlive() && !entity.isCombatSuppressed()) {
            Vec3 feet = entity.getPosition(partialTick);
            if (entity.isShadowClone() && !entity.isPhase5Mirror()) {
                double age = entity.tickCount + partialTick;
                double fade = Math.clamp(1 - age / 36, 0, 1);
                boolean advanced = entity.isPhase3Clone();
                var gate = advanced ? PhotonSkillVfx.Asset.CLONE_BIRTH : PhotonSkillVfx.Asset.SHADOW_GATE;
                if (advanced) PhotonSkillVfx.model(gate, entity.getUUID(), feet, PhotonSkillVfx.FORWARD,
                        .9 + fade, entity.getBbHeight(), .9 + fade, fade, age, PhotonSkillVfx.Priority.CUE);
                else PhotonSkillVfx.ground(gate, entity.getUUID(), feet.add(0, .047, 0),
                        1 + fade, 1 + fade, fade, age, PhotonSkillVfx.Priority.CUE);
                PhotonSkillVfx.model(advanced ? PhotonSkillVfx.Asset.CLONE_FOG : PhotonSkillVfx.Asset.SHADOW_MANTLE,
                        entity.getUUID(), feet, PhotonSkillVfx.FORWARD, .67, entity.getBbHeight() * .95,
                        .67, .38 + .36 * fade, age, PhotonSkillVfx.Priority.BODY);
            }
            double grab = entity.throatGrabAge(entity.temporalRenderPartial(partialTick));
            if (grab >= 0 && grab < com.bich.shenron.combat.ThroatGrabPose.THROW && !entity.getPassengers().isEmpty()) {
                float yaw = net.minecraft.util.Mth.rotLerp(partialTick, entity.yRotO, entity.getYRot());
                Vec3 palm = entity.throatGrabPalm(feet, yaw, grab);
                var passenger = entity.getFirstPassenger();
                if (passenger instanceof net.minecraft.world.entity.LivingEntity victim) {
                    Vec3 neck = victim.getPosition(partialTick).add(0, com.bich.shenron.combat.ThroatGrabPose.throatHeight(victim), 0);
                    PhotonSkillVfx.beam(PhotonSkillVfx.Asset.GRASP_LINK, entity.getUUID(), palm, neck,
                            .15, .85, grab, PhotonSkillVfx.Priority.CUE);
                    double grip = .28 * entity.getScale();
                    PhotonSkillVfx.surface(PhotonSkillVfx.Asset.GRASP_CONTACT, entity.getUUID(), neck,
                            entity.getLookAngle().reverse(), grip, grip, .84, grab, PhotonSkillVfx.Priority.CUE);
                }
            }
            if (entity.isAnnihilationCharging()) {
                double age = entity.getAnnihilationChargeTicks() + entity.temporalRenderPartial(partialTick);
                var socket = CastingSocketLayer.point(entity, com.bich.shenron.combat.CastingSockets.Socket.PALM_R,
                        partialTick, feet.add(0, entity.getBbHeight() * .64, 0));
                double t = Math.clamp(age / com.bich.shenron.combat.ShenronPhase5AbsoluteAnnihilation.CHARGE_TICKS, 0, 1);
                double r = .20 + 3.6 * t * t;
                PhotonSkillVfx.model(PhotonSkillVfx.Asset.ANNIHILATION_CORE, entity.getUUID(), socket,
                        entity.getLookAngle(), r, r, r, .96, age, PhotonSkillVfx.Priority.CUE);
                PhotonSkillVfx.model(PhotonSkillVfx.Asset.ANNIHILATION_INTAKE, entity.getUUID(), socket,
                        Vec3.directionFromRotation(31, (float) (age * 6)), 1.8 + r, 1.9 + r, 1.8 + r,
                        .8 * t, age, PhotonSkillVfx.Priority.BODY);
            }
        }
        this.deathPartial=partialTick;
        if (entity.isLastCovenant() || entity.isDeathCharging())
            this.deathModelInverse.set(poseStack.last().pose()).invert();
        deathSockets.begin(entity, poseStack, partialTick, entity.getPosition(partialTick).add(getRenderOffset(entity, partialTick)));
        this.shadowRadius=entity.isCovenantSummoning()||entity.isPhaseFourSummoning()||entity.isDeathCinematic()?0:ordinaryShadowRadius;
        if (entity.isShadowClone()) buffers = ShadowOpacity.translucent(buffers);

        com.bich.shenron.client.temporal.TemporalAfterimages.render(entity, partialTick, buffers);
        var capture = com.bich.shenron.client.temporal.TemporalAfterimages.begin(entity, partialTick,
                getTextureLocation(entity));
        MultiBufferSource bodyBuffers = capture == null ? buffers : capture.buffers(buffers,
                getRenderType(entity, getTextureLocation(entity), buffers, partialTick));
        deferredBoneRender.beginFrame();
        inheritedHeal.begin(entity, poseStack, entity.getPosition(partialTick).add(getRenderOffset(entity, partialTick)));
        socketLayer.begin(entity, poseStack, partialTick, entity.isAnnihilationCharging()
                ? com.bich.shenron.combat.CastingSockets.Socket.PALM_R : entity.socketCast().socket);
        silverVfx.begin(entity,partialTick,poseStack,buffers);
        invocationAnchors.begin(entity,partialTick,poseStack);
        abyssalVfx.begin(entity,partialTick,poseStack,buffers);
        scytheLayer.begin(entity,partialTick,poseStack,buffers);
        covenantGrip.begin(entity, poseStack, partialTick, getRenderOffset(entity, partialTick));
        if (entity.isCovenantSummoning()) {
            double age = entity.covenantAge(partialTick);
            double feet = entity.getPosition(partialTick).y - com.bich.shenron.world.altar.AltarEncounter.anchor().y
                    + CovenantTimeline.descent(age);
            double clearance = CovenantTimeline.PORTAL_HEIGHT - feet;
            if (age >= CovenantTimeline.EMERGE && clearance < entity.getBbHeight() * 1.5) {
                clippingCovenant = true;
                covenantClip.set(poseStack.last().pose(), clearance);
            }
        }
        try {
            if (!entity.isPhaseFiveAwakening() || entity.getPhaseFiveAwakeningTicks() >= 60)
                super.render(entity, entityYaw, partialTick, poseStack, bodyBuffers, packedLight);
            inheritedHeal.finish(partialTick);
            socketLayer.finish(partialTick, poseStack, buffers);
            if (capture != null) capture.finish();
        } catch (RuntimeException | Error exception) {
            deferredBoneRender.discard();
            throw exception;
        } finally {
            clippingCovenant = false;
            inheritedHeal.reset();
            socketLayer.reset();
        }
        // Only now may extra bone geometry switch RenderTypes and close batches.
        if (ShaderPackState.shadowPass()) {
            deferredBoneRender.discard();
            return;
        }
        deferredBoneRender.flush();
        CastingChargeRenderer.render(entity, partialTick);
        if (entity.isAlive() && !entity.isInvisible() && !entity.isCombatSuppressed() && entity.hasShield()) {
            Vec3 body = CastingSocketLayer.point(entity, com.bich.shenron.combat.CastingSockets.Socket.BODY, partialTick, null);
            if (body != null) {
                double radius = entity.getBbWidth() * .70;
                double time = entity.level().getGameTime() + partialTick;
                PhotonSkillVfx.model(PhotonSkillVfx.Asset.SILVER_WARD, entity.getUUID(), body,
                        Vec3.directionFromRotation(0, (float) (time * 3)), radius, entity.getBbHeight() * .38, radius,
                        .21 * entity.getShieldRatio(), time, PhotonSkillVfx.Priority.DECORATION);
            }
        }
        ShenronFinalRageAuraRenderer.render(entity, partialTick, poseStack, buffers);
        ShenronSovereignRenderer.render(entity, partialTick, poseStack, buffers);
        ShenronOrbitalShieldRenderer.render(entity, partialTick, poseStack, buffers);
    }

    @Override
    public void createVerticesOfQuad(software.bernie.geckolib.cache.object.GeoQuad quad, org.joml.Matrix4f pose,
                                     org.joml.Vector3f normal, com.mojang.blaze3d.vertex.VertexConsumer out,
                                     int light, int overlay, int color) {
        if (clippingCovenant) covenantClip.emit(quad, pose, normal, out, light, overlay, color);
        else super.createVerticesOfQuad(quad, pose, normal, out, light, overlay, color);
    }

    @Override
    public void renderCubesOfBone(PoseStack stack, software.bernie.geckolib.cache.object.GeoBone bone,
            com.mojang.blaze3d.vertex.VertexConsumer buffer, int light, int overlay, int colour) {
        ShenronBossEntity actor = getAnimatable();
        if (actor == null || !actor.isPhase5() || (!actor.isDeathCharging() && !actor.isDeathCinematic())) {
            super.renderCubesOfBone(stack,bone,buffer,light,overlay,colour);return;
        }
        if(bone.isHidden())return;
        float t=com.bich.shenron.client.animation.ShenronSovereignDeathPose.time(actor,deathPartial);
        float progress=com.bich.shenron.client.animation.ShenronSovereignDeathPose.progress(actor,t);
        String name=bone.getName();
        boolean dissolve=progress>0&&!name.startsWith("void_armor")
                &&!name.startsWith("sovereign_")&&!name.equals("head");
        float alpha=dissolve?1:com.bich.shenron.client.animation.ShenronSovereignDeathPose.alpha(name,progress,bone.getPivotY());
        if (name.startsWith("void_armor") && !name.contains("crown") && !name.contains("crest")) {
            int order = Math.max(0, com.bich.shenron.combat.ShenronPhase5Rules.armorOrder(name));
            alpha *= 1 - .76F * com.bich.shenron.entity.ShenronDeathCinematic.smooth(t,
                    472 + order * 3, 539 + order * 2);
        }
        int a=Math.clamp(Math.round((colour>>>24)*alpha),0,255);
        if(a==0)return;
        var vertices=dissolve?new DissolveVertices(buffer,deathModelInverse,progress,
                16F/(1.2F*actor.getScale())):buffer;
        for(var cube:bone.getCubes()) {
            stack.pushPose();
            try {
                renderCube(stack,cube,vertices,light,overlay,(colour&0xFFFFFF)|(a<<24));
            }
            finally { stack.popPose(); }
        }
    }
    private static final RenderType DEATH_FRACTURES = RenderType.entityTranslucentEmissive(
            ResourceLocation.fromNamespaceAndPath(com.bich.shenron.ShenronMod.MODID,
                    "textures/vfx/cinematic/death/armor_mask.png"), false);

    private void renderDeathFractures(ShenronBossEntity boss, software.bernie.geckolib.cache.object.BakedGeoModel model,
                                      PoseStack stack, MultiBufferSource buffers, float partial, int overlay) {
        float age = com.bich.shenron.client.animation.ShenronSovereignDeathPose.time(boss, partial);
        float gain = com.bich.shenron.entity.ShenronDeathCinematic.smooth(age, 68, 162)
                * (1 - .70F * com.bich.shenron.entity.ShenronDeathCinematic.smooth(age, 430, 548));
        if (gain <= .01F) return;
        int rgba = Math.round(137 * gain * (float) CinematicMaterials.emission()) << 24 | 0xD9C2FF;
        reRender(model, stack, buffers, boss, DEATH_FRACTURES, buffers.getBuffer(DEATH_FRACTURES),
                partial, net.minecraft.client.renderer.LightTexture.FULL_BRIGHT, overlay, rgba);
    }

    private float deathPartial;
    private final org.joml.Matrix4f deathModelInverse=new org.joml.Matrix4f();
    /** Alpha is evaluated at each posed vertex in entity space, so the dissolve boundary
     * cuts through the torso and limbs together instead of leaving floating body parts. */
    private static final class DissolveVertices implements com.mojang.blaze3d.vertex.VertexConsumer {
        private final com.mojang.blaze3d.vertex.VertexConsumer target;
        private final org.joml.Matrix4f inverse;
        private final org.joml.Vector3f point=new org.joml.Vector3f();
        private final float progress,units;
        private float opacity=1;
        private DissolveVertices(com.mojang.blaze3d.vertex.VertexConsumer target,org.joml.Matrix4f inverse,float progress,float units){
            this.target=target;this.inverse=inverse;this.progress=progress;this.units=units;
        }
        @Override public com.mojang.blaze3d.vertex.VertexConsumer addVertex(float x,float y,float z){
            inverse.transformPosition(point.set(x,y,z));
            float grain = (float) (Math.sin(point.x * 39 + point.z * 23) * .58
                    + Math.sin(point.z * 53 - point.x * 19) * .32);
            opacity=com.bich.shenron.client.animation.ShenronSovereignDeathPose.alpha("body",progress,point.y*units + grain);
            target.addVertex(x,y,z);return this;
        }
        @Override public com.mojang.blaze3d.vertex.VertexConsumer setColor(int r,int g,int b,int a){target.setColor(r,g,b,Math.round(a*opacity));return this;}
        @Override public com.mojang.blaze3d.vertex.VertexConsumer setUv(float u,float v){target.setUv(u,v);return this;}
        @Override public com.mojang.blaze3d.vertex.VertexConsumer setUv1(int u,int v){target.setUv1(u,v);return this;}
        @Override public com.mojang.blaze3d.vertex.VertexConsumer setUv2(int u,int v){target.setUv2(u,v);return this;}
        @Override public com.mojang.blaze3d.vertex.VertexConsumer setNormal(float x,float y,float z){target.setNormal(x,y,z);return this;}
    }

    public ShenronBossRenderer(
            EntityRendererProvider.Context context) {

        super(context, new ShenronGeoModel());
        ordinaryShadowRadius=this.shadowRadius;

        this.withScale(1.2F, 1.2F);
        this.addRenderLayer(socketLayer);
        this.addRenderLayer(inheritedHeal);
        this.addRenderLayer(covenantGrip);
        silverVfx=new com.bich.shenron.client.renderer.layer.SilverAwakeningVfx(this,deferredBoneRender);
        this.addRenderLayer(silverVfx);
        invocationAnchors=new com.bich.shenron.client.renderer.layer.InvocationAnchorLayer<>(this,deferredBoneRender);
        this.addRenderLayer(invocationAnchors);
        abyssalVfx=new com.bich.shenron.client.renderer.layer.AbyssalAwakeningVfx(this,deferredBoneRender);
        this.addRenderLayer(abyssalVfx);

        // The vanilla explosion layer owns the death effect; normal armor
        // glow never overlays the dragon explosion shader.
        this.addRenderLayer(new AutoGlowingGeoLayer<ShenronBossEntity>(this) {
            @Override public void render(PoseStack stack,ShenronBossEntity boss,
                    software.bernie.geckolib.cache.object.BakedGeoModel model,RenderType base,
                    MultiBufferSource buffers,com.mojang.blaze3d.vertex.VertexConsumer buffer,
                    float partial,int light,int overlay){
                if (boss.isLastCovenant()) {
                    if (!ShaderPackState.shadowPass())
                        renderDeathFractures(boss, model, stack, buffers, partial, overlay);
                    return;
                }
                if(!boss.isSilverAwakening()&&!boss.isPhase3Awakening()){super.render(stack,boss,model,base,buffers,buffer,partial,light,overlay);return;}
                double weight=boss.isPhase3Awakening()?com.bich.shenron.combat.AbyssalAwakeningRules.glowWeight(boss.getCinematicTicks(partial))
                        :com.bich.shenron.combat.SilverAwakeningRules.envelope(boss.getCinematicTicks(partial),0,8,194,200);
                if(weight>=1)return;
                RenderType type=getRenderType(boss,buffers);if(type==null)return;
                getRenderer().reRender(model,stack,buffers,boss,type,buffers.getBuffer(type),partial,0xF000F0,overlay,
                        (Math.round((float)(255*(1-weight)))<<24)|0xFFFFFF);
            }
            @Override
            protected RenderType getRenderType(
                    ShenronBossEntity boss, MultiBufferSource bufferSource) {
                if (boss.isDeathCharging() || boss.isDeathCinematic() || boss.isDeathLanding()) return null;
                if (boss.isCovenantSummoning() || boss.isPhase4()
                        || (!boss.hasShield() && !boss.isDeathCharging() && !boss.isPhaseFiveAwakening())
                        || boss.isDeathCinematic()
                        || (boss.isPhaseFiveAwakening() && boss.getPhaseFiveAwakeningTicks() < 100)) {
                    return null;
                }
                if (boss.isShadowClone()) return RenderType.entityTranslucentEmissive(
                        software.bernie.geckolib.cache.texture.AutoGlowingTexture.getEmissiveResource(getTextureResource(boss)));
                return super.getRenderType(boss, bufferSource);
            }
        });

        // Layer 2 va 3: Void Energy Shader
        this.addRenderLayer(
                new VoidEnergyShaderLayer(this)
        );
        // The giant sword is rendered on the right_item hand bone, so it can
        // never drift or launch out of Shenron's grip during the vertical cleave.
        this.addRenderLayer(new ShenronHeldSwordLayer(this, deferredBoneRender));
        this.scytheLayer=new com.bich.shenron.client.renderer.layer.ShenronScytheLayer(this,deferredBoneRender);
        this.addRenderLayer(scytheLayer);
        this.addRenderLayer(deathSockets);
        this.addRenderLayer(new com.bich.shenron.client.renderer.layer.ShenronSovereignCoreLayer(this, deferredBoneRender));
    }
}
