package com.bich.shenron.client.model;

import com.bich.shenron.client.animation.LindverFarewellPose;
import com.bich.shenron.combat.LindverEarlySkillRules;
import com.bich.shenron.combat.LindverMidSkillRules;
import com.bich.shenron.combat.LindverWingFlightRules;
import com.bich.shenron.entity.LindverEntity;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import software.bernie.geckolib.model.GeoModel;
import software.bernie.geckolib.animation.AnimationState;
import software.bernie.geckolib.cache.object.GeoBone;
import software.bernie.geckolib.constant.DataTickets;
import software.bernie.geckolib.model.data.EntityModelData;

/** The extracted, dedicated YSM body/polearm rig, with a GeckoLib controller. */
public final class LindverGeoModel extends GeoModel<LindverEntity> {
    private final RigPose authored = new RigPose();
    private long lastInstance = Long.MIN_VALUE;
    private double lastTime = Double.NaN;

    @Override
    public void handleAnimations(LindverEntity entity, long instanceId,
                                 AnimationState<LindverEntity> state, float partial) {
        Double tick = state.getData(DataTickets.TICK);
        double time = (tick == null ? entity.tickCount : tick) + partial;
        boolean newRig = authored.bind();
        if (!newRig && instanceId == lastInstance && time == lastTime) return;
        lastInstance = instanceId;
        lastTime = time;
        authored.restore();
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
        authored.capture();
        if (entity.isLinkedMaterializing() && !entity.isDeadOrDying()) {
            setRotation(authored.head, 0, 0, 0);
            setRotation(authored.root, 0, 0, 0);
            for (GeoBone bone : authored.tail) setRotation(bone, 0, 0, 0);
            setScale(authored.claw, 1);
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
        LindverWingFlightRules.Mode flight = entity.getWingFlightMode();
        motion.update(entity.tickCount + animationState.getPartialTick(), flight.airborne(),
                entity.isDeadOrDying() || entity.isRemoved() || entity.isSummoning()
                        || entity.isInWaterOrBubble() || entity.isInLava() || entity.isPassenger(),
                dx * dx + dy * dy + dz * dz > 16, entity.isCombatAnimationActive()
                        || entity.getMovementState() == com.bich.shenron.combat.LindverMovementPolicy.State.SKILL,
                flight == LindverWingFlightRules.Mode.LAND, speed, dy,
                Mth.rotLerp(partial, entity.yBodyRotO, entity.yBodyRot),
                freeLook && data != null ? Mth.clamp(data.netHeadYaw(), -65, 65) : 0,
                freeLook && data != null ? Mth.clamp(data.headPitch(), -30, 30) : 0);
        var head = authored.head;
        if (head != null) {
            head.setRotY(entity.getUltimateLaserPhase() != 0 ? 0 : motion.headYaw());
            head.setRotX(entity.getUltimateLaserPhase() != 0 ? 0 : motion.headPitch());
        }
        boolean farewellPose = entity.isPhaseFourFarewell();
        for (int i = 0; i < authored.tail.length; i++) {
            setRotation(authored.tail[i], farewellPose ? 0 : motion.tailPitch(i),
                    farewellPose ? 0 : motion.tailYaw(i), farewellPose ? 0 : motion.tailRoll(i));
        }
        if (!farewellPose) {
            for (int i = 0; i < authored.leftWing.length; i++) {
                float pitch = motion.wingPitch(i);
                addRotation(authored.leftWing[i], pitch, motion.wingYaw(i, 1), motion.wingRoll(i, 1));
                addRotation(authored.rightWing[i], pitch, motion.wingYaw(i, -1), motion.wingRoll(i, -1));
            }
        }
        // Aim the complete authored stance along the same visual bearing as the warning/laser.
        var root = authored.root;
        if (root != null) {
            root.setRotX(entity.getUltimateLaserPhase() != 0 && !entity.isDeadOrDying()
                    ? (float) -Math.asin(Mth.clamp(entity.getVisualUltimateLaserDirection(partial).y, -1.0D, 1.0D)) : 0.0F);
        }
        if (farewellPose) {
            float farewell = Math.min(60.0F, entity.getFarewellTicks() + partial);
            for (int i = 0; i < authored.farewell.length; i++) {
                var bone = authored.farewell[i];
                if (bone == null) continue;
                bone.setRotX(LindverFarewellPose.rotation(i, 0, farewell));
                bone.setRotY(LindverFarewellPose.rotation(i, 1, farewell));
                bone.setRotZ(LindverFarewellPose.rotation(i, 2, farewell));
                bone.setPosX(LindverFarewellPose.position(i, 0, farewell));
                bone.setPosY(LindverFarewellPose.position(i, 1, farewell));
                bone.setPosZ(LindverFarewellPose.position(i, 2, farewell));
                bone.setScaleX(LindverFarewellPose.scale(i, 0, farewell));
                bone.setScaleY(LindverFarewellPose.scale(i, 1, farewell));
                bone.setScaleZ(LindverFarewellPose.scale(i, 2, farewell));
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
        // Scale the ACTUAL claw mesh at the wrist. Reset every frame when the
        // skill ends so model state cannot stick across renders or reloads.
        float enlargement = entity.isDeadOrDying() ? 1.0F
                : entity.getVisualClawScale((float) animationState.getPartialTick());
        setScale(authored.claw, enlargement);
    }

    private static void setRotation(GeoBone bone, float x, float y, float z) {
        if (bone == null) return;
        bone.setRotX(x);
        bone.setRotY(y);
        bone.setRotZ(z);
    }

    private static void addRotation(GeoBone bone, float x, float y, float z) {
        if (bone != null) setRotation(bone, bone.getRotX() + x, bone.getRotY() + y, bone.getRotZ() + z);
    }

    private static void setScale(GeoBone bone, float scale) {
        if (bone == null) return;
        bone.setScaleX(scale);
        bone.setScaleY(scale);
        bone.setScaleZ(scale);
    }

    /** GeckoLib reads the authored pose back during transitions. Preserve it in reusable storage. */
    private final class RigPose {
        private static final String[] WING_JOINTS = {"Root", "1", "2", "2_1"};
        private final GeoBone[] leftWing = new GeoBone[WING_JOINTS.length];
        private final GeoBone[] rightWing = new GeoBone[WING_JOINTS.length];
        private final GeoBone[] tail = new GeoBone[11];
        private final GeoBone[] farewell = new GeoBone[LindverFarewellPose.BONES.length];
        private GeoBone root, head, claw;
        private GeoBone[] bones = {};
        private float[] values = {};
        private boolean captured;

        private boolean bind() {
            var processor = getAnimationProcessor();
            GeoBone rootBone = processor.getBone("Root_Molang");
            if (root == rootBone && bones.length != 0) return false;
            root = rootBone;
            head = processor.getBone("Head_Molang");
            claw = processor.getBone("LeftClaw_Root");
            for (int i = 0; i < tail.length; i++) {
                tail[i] = processor.getBone((i == 0 ? "Tail" : "Tail" + (i + 1)) + "_Dynamics");
            }
            for (int i = 0; i < leftWing.length; i++) {
                leftWing[i] = processor.getBone("Left_Wing_" + WING_JOINTS[i]);
                rightWing[i] = processor.getBone("Right_Wing_" + WING_JOINTS[i]);
            }
            for (int i = 0; i < farewell.length; i++) farewell[i] = processor.getBone(LindverFarewellPose.BONES[i]);
            bones = processor.getRegisteredBones().toArray(GeoBone[]::new);
            values = new float[bones.length * 10];
            captured = false;
            return true;
        }

        private void capture() {
            int i = 0;
            for (GeoBone bone : bones) {
                values[i++] = bone.getRotX(); values[i++] = bone.getRotY(); values[i++] = bone.getRotZ();
                values[i++] = bone.getPosX(); values[i++] = bone.getPosY(); values[i++] = bone.getPosZ();
                values[i++] = bone.getScaleX(); values[i++] = bone.getScaleY(); values[i++] = bone.getScaleZ();
                values[i++] = bone.isHidden() ? 1 : 0;
            }
            captured = true;
        }

        private void restore() {
            if (!captured) return;
            int i = 0;
            for (GeoBone bone : bones) {
                bone.setRotX(values[i++]); bone.setRotY(values[i++]); bone.setRotZ(values[i++]);
                bone.setPosX(values[i++]); bone.setPosY(values[i++]); bone.setPosZ(values[i++]);
                bone.setScaleX(values[i++]); bone.setScaleY(values[i++]); bone.setScaleZ(values[i++]);
                bone.setHidden(values[i++] != 0);
            }
            captured = false;
        }
    }
}
