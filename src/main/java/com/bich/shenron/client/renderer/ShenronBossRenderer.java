
package com.bich.shenron.client.renderer;

import com.bich.shenron.client.model.ShenronGeoModel;
import com.bich.shenron.client.renderer.layer.VoidEnergyShaderLayer;
import com.bich.shenron.client.renderer.layer.CovenantGripLayer;
import com.bich.shenron.client.renderer.layer.ShenronDragonDeathLayer;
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
    private final com.bich.shenron.client.renderer.layer.SovereignWheelLayer sovereignWheel =
            new com.bich.shenron.client.renderer.layer.SovereignWheelLayer(this);
    private final DeferredBoneRender deferredBoneRender = new DeferredBoneRender();
    private final com.bich.shenron.client.renderer.layer.ShenronScytheLayer scytheLayer;
    private final float ordinaryShadowRadius;
    private final com.bich.shenron.client.renderer.layer.SilverAwakeningVfx silverVfx;
    private final com.bich.shenron.client.renderer.layer.InvocationAnchorLayer<ShenronBossEntity> invocationAnchors;
    private final com.bich.shenron.client.renderer.layer.AbyssalAwakeningVfx abyssalVfx;
    private final CovenantSwordRenderer.PortalClip covenantClip = new CovenantSwordRenderer.PortalClip();
    private boolean clippingCovenant;
    @Override
    public boolean shouldRender(ShenronBossEntity entity, Frustum frustum,
                                double cameraX, double cameraY, double cameraZ) {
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
        if (super.shouldRender(entity, frustum, cameraX, cameraY, cameraZ)) return true;
        double distance = entity.distanceToSqr(cameraX, cameraY, cameraZ);
        return com.bich.shenron.client.renderer.layer.SovereignWheelLayer.visible(entity)
                && distance < com.bich.shenron.client.renderer.layer.SovereignWheelLayer.RANGE_SQUARED
                && entity.shouldRenderAtSqrDistance(distance)
                && frustum.isVisible(entity.getBoundingBox().inflate(3.25 * entity.getScale()));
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
        if (entity.isPhase5() && entity.isDeathCinematic()) return Color.ofRGBA(245,240,255,255);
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

    @Override
    public void render(ShenronBossEntity entity, float entityYaw, float partialTick,
                       PoseStack poseStack, MultiBufferSource buffers, int packedLight) {
        sovereignWheel.reset();
        partialTick = com.bich.shenron.client.animation.FramePoseCache.partial(entity, partialTick);
        if (entity.isPhase4() && !entity.isPhaseFourSummoning()) return;
        this.deathPartial=partialTick;
        if (entity.isPhase5() && (entity.isDeathCinematic() || entity.isDeathCharging()))
            this.deathModelInverse.set(poseStack.last().pose()).invert();
        this.shadowRadius=entity.isCovenantSummoning()||entity.isPhaseFourSummoning()||entity.isDeathCinematic()?0:ordinaryShadowRadius;
        if (entity.isShadowClone()) buffers = ShadowOpacity.translucent(buffers);

        com.bich.shenron.client.temporal.TemporalAfterimages.render(entity, partialTick, buffers);
        var capture = com.bich.shenron.client.temporal.TemporalAfterimages.begin(entity, partialTick,
                getTextureLocation(entity));
        MultiBufferSource bodyBuffers = capture == null ? buffers : capture.buffers(buffers,
                getRenderType(entity, getTextureLocation(entity), buffers, partialTick));
        deferredBoneRender.beginFrame();
        silverVfx.begin(entity,partialTick,poseStack,buffers);
        invocationAnchors.begin(entity,partialTick,poseStack);
        abyssalVfx.begin(entity,partialTick,poseStack,buffers);
        scytheLayer.begin(entity,partialTick,poseStack,buffers);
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
            if (capture != null) capture.finish();
        } catch (RuntimeException | Error exception) {
            sovereignWheel.reset();
            deferredBoneRender.discard();
            throw exception;
        } finally {
            clippingCovenant = false;
        }
        // Only now may extra bone geometry switch RenderTypes and close batches.
        try {
            deferredBoneRender.flush();
            if (ShaderPackState.shadowPass()) return;
            sovereignWheel.flush(entity, partialTick, buffers);
        } finally {
            sovereignWheel.reset();
        }
        ShenronFinalRageAuraRenderer.render(entity, partialTick, poseStack, buffers);
        ShenronSovereignRenderer.render(entity, partialTick, poseStack, buffers);
        ShenronOrbitalShieldRenderer.render(entity, partialTick, poseStack, buffers);
        if (entity.isDeathCinematic() && !entity.isPhase5()) {
            ShenronDragonDeathRays.render(poseStack, buffers,
                    entity.getDeathCinematicTicks() + partialTick);
        }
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
            opacity=com.bich.shenron.client.animation.ShenronSovereignDeathPose.alpha("body",progress,point.y*units);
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
        this.addRenderLayer(sovereignWheel);
        this.addRenderLayer(new CovenantGripLayer(this, deferredBoneRender));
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
                if (ShaderPackState.shadowPass()) return;
                if (boss.isLastCovenant() || boss.isCovenantSummoning()) {
                    super.render(stack, boss, model, base, buffers, buffer, partial, light, overlay);
                    return;
                }
                if (!boss.isSilverAwakening() && !boss.isPhase3Awakening()) {
                    var type = getRenderType(boss, buffers);
                    if (type != null) getRenderer().reRender(model, stack, buffers, boss, type,
                            buffers.getBuffer(type), partial, CinematicMaterials.emissiveLight(), overlay,
                            getRenderer().getRenderColor(boss, partial, light).argbInt());
                    return;
                }
                double weight=boss.isPhase3Awakening()?com.bich.shenron.combat.AbyssalAwakeningRules.glowWeight(boss.getCinematicTicks(partial))
                        :com.bich.shenron.combat.SilverAwakeningRules.envelope(boss.getCinematicTicks(partial),0,8,194,200);
                if(weight>=1)return;
                RenderType type=getRenderType(boss,buffers);if(type==null)return;
                getRenderer().reRender(model,stack,buffers,boss,type,buffers.getBuffer(type),partial,CinematicMaterials.emissiveLight(),overlay,
                        (Math.round((float)(255*(1-weight)))<<24)|0xFFFFFF);
            }
            @Override
            protected RenderType getRenderType(
                    ShenronBossEntity boss, MultiBufferSource bufferSource) {
                if (boss.isLastCovenant()) return RenderType.entityTranslucentEmissive(
                        software.bernie.geckolib.cache.texture.AutoGlowingTexture.getEmissiveResource(getTextureResource(boss)));
                if (boss.isDeathCharging() || boss.isDeathCinematic() || boss.isDeathLanding()) return null;
                if (boss.isPhase4()
                        || (!boss.hasShield() && !boss.isDeathCharging() && !boss.isPhaseFiveAwakening())
                        || boss.isDeathCinematic()
                        || (boss.isPhaseFiveAwakening() && boss.getPhaseFiveAwakeningTicks() < 100)) {
                    return null;
                }
                if (boss.isInvisible() || net.minecraft.client.Minecraft.getInstance().shouldEntityAppearGlowing(boss))
                    return super.getRenderType(boss, bufferSource);
                if (boss.isShadowClone() || ShaderPackState.active()) return CinematicMaterials.glow(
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
        this.addRenderLayer(new ShenronDragonDeathLayer(this));
        this.addRenderLayer(new com.bich.shenron.client.renderer.layer.ShenronSovereignCoreLayer(this, deferredBoneRender));
    }
}
