package com.bich.shenron.client.model;

import com.bich.shenron.entity.LindverEntity;
import com.bich.shenron.combat.LindverEarlySkillRules;
import com.bich.shenron.combat.LindverMidSkillRules;
import net.minecraft.resources.ResourceLocation;
import software.bernie.geckolib.model.GeoModel;
import software.bernie.geckolib.animation.AnimationState;
import software.bernie.geckolib.constant.DataTickets;
import software.bernie.geckolib.model.data.EntityModelData;
import net.minecraft.util.Mth;

/** The extracted, dedicated YSM body/polearm rig, with a GeckoLib controller. */
public final class LindverGeoModel extends GeoModel<LindverEntity> {
    private final com.bich.shenron.client.animation.ProceduralPoseSnapshot proceduralPose =
            new com.bich.shenron.client.animation.ProceduralPoseSnapshot();

    @Override
    public void handleAnimations(LindverEntity entity, long instanceId,
                                 AnimationState<LindverEntity> state, float partial) {
        Double tick = state.getData(DataTickets.TICK);
        if (proceduralPose.isRepeat(instanceId, (tick == null ? entity.tickCount : tick) + partial,
                getAnimationProcessor().getRegisteredBones())) return;
        proceduralPose.restore();
        super.handleAnimations(entity, instanceId, state, partial);
    }
    private static final ResourceLocation GEO = ResourceLocation.fromNamespaceAndPath(
            "shenronvoid", "geo/entity/lindver.geo.json");
    private static final ResourceLocation TEXTURE = ResourceLocation.fromNamespaceAndPath(
            "shenronvoid", "textures/entity/lindver.png");
    private static final ResourceLocation ANIMATIONS = ResourceLocation.fromNamespaceAndPath(
            "shenronvoid", "animations/entity/lindver.animation.json");

    @Override
    public ResourceLocation getModelResource(LindverEntity entity) {
        return GEO;
    }

    @Override
    public ResourceLocation getTextureResource(LindverEntity entity) {
        return TEXTURE;
    }

    @Override
    public ResourceLocation getAnimationResource(LindverEntity entity) {
        return ANIMATIONS;
    }

    @Override
    public void setCustomAnimations(LindverEntity entity, long instanceId,
                                    AnimationState<LindverEntity> animationState) {
        super.setCustomAnimations(entity, instanceId, animationState);
        proceduralPose.capture(getAnimationProcessor().getRegisteredBones());
        if(entity.isLinkedMaterializing()&&!entity.isDeadOrDying()){
            for(String name:new String[]{"Head_Molang","Root_Molang"}){
                var bone=getAnimationProcessor().getBone(name);
                if(bone!=null){bone.setRotX(0);bone.setRotY(0);bone.setRotZ(0);}
            }
            for(int i=0;i<11;i++){
                var bone=getAnimationProcessor().getBone((i==0?"Tail":"Tail"+(i+1))+"_Dynamics");
                if(bone!=null){bone.setRotX(0);bone.setRotY(0);bone.setRotZ(0);}
            }
            var claw=getAnimationProcessor().getBone("LeftClaw_Root");
            if(claw!=null){claw.setScaleX(1);claw.setScaleY(1);claw.setScaleZ(1);}
            return;
        }
        EntityModelData data = animationState.getData(DataTickets.ENTITY_MODEL_DATA);
        boolean freeLook = !entity.isDeadOrDying() && ((!entity.isCombatAnimationActive()
                && entity.getMovementState() != com.bich.shenron.combat.LindverMovementPolicy.State.SKILL)
                || entity.getLateSkillPose() == com.bich.shenron.combat.LindverLateSkillRules.AERIAL_ORBIT);
        float partial = (float) animationState.getPartialTick();
        double dx = entity.getX() - entity.xo, dy = entity.getY() - entity.yo, dz = entity.getZ() - entity.zo;
        double speed = Math.hypot(dx, dz);
        var motion = entity.getSecondaryMotion();
        motion.update(entity.tickCount + animationState.getPartialTick(),
                new com.bich.shenron.combat.LindverSecondaryMotion.Sample(
                        entity.getWingFlightMode().airborne(),
                        entity.isDeadOrDying() || entity.isRemoved() || entity.isSummoning()
                                || entity.isInWaterOrBubble() || entity.isInLava() || entity.isPassenger(),
                        dx*dx + dy*dy + dz*dz > 16,
                        speed, dy, Mth.rotLerp(partial, entity.yBodyRotO, entity.yBodyRot),
                        freeLook && data != null ? Mth.clamp(data.netHeadYaw(), -65, 65) : 0,
                        freeLook && data != null ? Mth.clamp(data.headPitch(), -30, 30) : 0));
        var head = getAnimationProcessor().getBone("Head_Molang");
        if (head != null) {
            head.setRotY(entity.getUltimateLaserPhase() != 0 ? 0 : motion.headYaw());
            head.setRotX(entity.getUltimateLaserPhase() != 0 ? 0 : motion.headPitch());
        }
        // Empty correction joints leave every authored Tail keyframe intact.
        // Set absolute local angles every render: never accumulate pose or share it across entities.
        for (int i = 0; i < 11; i++) {
            var tail = getAnimationProcessor().getBone((i == 0 ? "Tail" : "Tail" + (i + 1)) + "_Dynamics");
            if (tail != null) {
                tail.setRotX(entity.isPhaseFourFarewell() ? 0 : motion.tailPitch(i));
                tail.setRotY(entity.isPhaseFourFarewell() ? 0 : motion.tailYaw(i));
                tail.setRotZ(0);
            }
        }
        // Aim the complete authored stance along the same visual bearing as the warning/laser.
        var root = getAnimationProcessor().getBone("Root_Molang");
        if (root != null) {
            var direction = entity.getVisualUltimateLaserDirection(partial);
            root.setRotX(entity.getUltimateLaserPhase() != 0 && !entity.isDeadOrDying()
                    ? (float) -Math.asin(Mth.clamp(direction.y, -1.0D, 1.0D)) : 0.0F);
        }
        if (entity.isPhaseFourFarewell()) {
            float farewell = Math.min(60.0F, entity.getFarewellTicks() + partial);
            for (int i = 0; i < com.bich.shenron.client.animation.LindverFarewellPose.BONES.length; i++) {
                var bone = getAnimationProcessor().getBone(
                        com.bich.shenron.client.animation.LindverFarewellPose.BONES[i]);
                if (bone == null) continue;
                bone.setRotX(com.bich.shenron.client.animation.LindverFarewellPose.rotation(i, 0, farewell));
                bone.setRotY(com.bich.shenron.client.animation.LindverFarewellPose.rotation(i, 1, farewell));
                bone.setRotZ(com.bich.shenron.client.animation.LindverFarewellPose.rotation(i, 2, farewell));
                bone.setPosX(com.bich.shenron.client.animation.LindverFarewellPose.position(i, 0, farewell));
                bone.setPosY(com.bich.shenron.client.animation.LindverFarewellPose.position(i, 1, farewell));
                bone.setPosZ(com.bich.shenron.client.animation.LindverFarewellPose.position(i, 2, farewell));
                bone.setScaleX(com.bich.shenron.client.animation.LindverFarewellPose.scale(i, 0, farewell));
                bone.setScaleY(com.bich.shenron.client.animation.LindverFarewellPose.scale(i, 1, farewell));
                bone.setScaleZ(com.bich.shenron.client.animation.LindverFarewellPose.scale(i, 2, farewell));
            }
        }
        // Weapen is an independent AllBody_Molang child in the original rig.
        // During Air Slash and Skills 5/6 follow the animated grip. The snapshot above restores
        // the authored pose on the next frame/instance, including interruptions.
        int midPose = entity.getMidSkillPose();
        boolean weaponSkill = midPose == LindverMidSkillRules.STORM_RISE
                || midPose == LindverMidSkillRules.STORM_HOVER
                || midPose == LindverMidSkillRules.FALL_CHARGE
                || midPose == LindverMidSkillRules.FALL_RELEASE;
        boolean airSlash = entity.getEarlySkillPose() == LindverEarlySkillRules.POSE_AIR_SLASH;
        if ((airSlash || weaponSkill && !entity.isPhaseFiveShadow()) && !entity.isDeadOrDying() && !entity.isSummoning()
                && entity.getUltimateLaserPhase() == 0 && entity.getLateSkillPose() == 0) {
            com.bich.shenron.client.animation.LindverWeaponPose.attach(
                    getAnimationProcessor().getBone(com.bich.shenron.entity.LindverWeaponDefinition.ROOT_BONE),
                    getAnimationProcessor().getBone(com.bich.shenron.entity.LindverWeaponDefinition.GRIP_BONE));
        }
        var leftClaw = getAnimationProcessor().getBone("LeftClaw_Root");
        if (leftClaw == null) return;
        // Scale the ACTUAL claw mesh at the wrist. Reset every frame when the
        // skill ends so model state cannot stick across renders or reloads.
        float enlargement = entity.isDeadOrDying() ? 1.0F
                : entity.getVisualClawScale((float) animationState.getPartialTick());
        leftClaw.setScaleX(enlargement);
        leftClaw.setScaleY(enlargement);
        leftClaw.setScaleZ(enlargement);
    }
}
