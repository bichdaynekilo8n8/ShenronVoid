package com.bich.shenron.client.model;

import com.bich.shenron.client.animation.LindverFarewellPose;
import com.bich.shenron.combat.LindverEarlySkillRules;
import com.bich.shenron.combat.LindverLateSkillRules;
import com.bich.shenron.combat.LindverMidSkillRules;
import com.bich.shenron.combat.LindverMovementPolicy;
import com.bich.shenron.combat.LindverUltimateLaserRules;
import com.bich.shenron.temporal.TemporalEntityTime;
import com.bich.shenron.entity.LindverEntity;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import software.bernie.geckolib.model.GeoModel;
import software.bernie.geckolib.animation.AnimationState;
import software.bernie.geckolib.cache.object.GeoBone;
import software.bernie.geckolib.constant.DataTickets;
import software.bernie.geckolib.loading.math.MolangQueries;

/** The extracted, dedicated YSM body/polearm rig, with a GeckoLib controller. */
public class LindverGeoModel extends GeoModel<LindverEntity> {
    static {
        // GeckoLib 4.8.4's life_time uses GeoModel.animTime. The wing curves need the motion of this actor.
        MolangQueries.setActorVariable("query.lindver_flight_time", actor ->
                actor.animatable() instanceof LindverEntity lindver
                        ? lindver.getSecondaryMotion().flightTime((float) actor.animationState().getPartialTick()) : 0);
    }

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
    @Deprecated
    public ResourceLocation getModelResource(LindverEntity entity) {
        return GEO;
    }

    @Override
    @Deprecated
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
        float partial = (float) animationState.getPartialTick();
        var motion = entity.getSecondaryMotion();
        int late = entity.getLateSkillPose(), mid = entity.getMidSkillPose();
        boolean aerial = late >= LindverLateSkillRules.AERIAL_ORBIT && late <= LindverLateSkillRules.AERIAL_SHOT;
        boolean dive = mid >= LindverMidSkillRules.DIVE_FLIGHT && mid <= LindverMidSkillRules.DIVE_LAND;
        boolean impale = late >= LindverLateSkillRules.IMPALE_RUSH && late <= LindverLateSkillRules.IMPALE_THROW;
        boolean locomotion = entity.usesLocomotionOffsets();
        boolean cinematic = entity.isDeadOrDying() || entity.isSummoning() || entity.isPhaseFourFarewell()
                || entity.getUltimateLaserPhase() != 0;
        boolean freeLook = !cinematic && (aerial || locomotion
                && entity.getMovementState() != LindverMovementPolicy.State.SKILL);
        boolean flightBody = !cinematic && (aerial || dive || impale
                || locomotion && (entity.rendersFlightWings() || motion.settling()));
        var head = authored.head;
        if (head != null) {
            head.setRotY(freeLook ? motion.headYaw(partial) : 0);
            head.setRotX(freeLook ? motion.headPitch(partial) : 0);
        }
        boolean farewellPose = entity.isPhaseFourFarewell();
        boolean protectedTail = cinematic || entity.rendersWingParry();
        for (int i = 0; i < authored.tail.length; i++) {
            if (!protectedTail)
                addRotation(authored.tail[i], motion.tailPitch(i, partial), motion.tailYaw(i, partial), motion.tailRoll(i, partial));
        }
        if (!cinematic && !entity.rendersWingParry()) {
            boolean stance = locomotion || entity.rendersFlightWings();
            float power = entity.powerAuraWingPulse(partial);
            float load = impale ? motion.longitudinalLoad(partial) * .13F : 0;
            for (int i = 0; i < authored.leftWing.length; i++) {
                float pitch = (stance ? motion.wingPitch(i, partial) : 0) + (power + load) * (1 - i * .17F);
                // The local span axes point the same way in the base rig. Mirroring reverses Y and Z.
                addRotation(authored.leftWing[i], pitch, stance ? motion.wingYaw(i, 1, partial) : 0,
                        stance ? motion.wingRoll(i, 1, partial) : 0);
                addRotation(authored.rightWing[i], pitch, stance ? motion.wingYaw(i, -1, partial) : 0,
                        stance ? motion.wingRoll(i, -1, partial) : 0);
            }
        }
        // Aim the complete authored stance along the same visual bearing as the warning/laser.
        var root = authored.root;
        if (root != null && entity.getUltimateLaserPhase() != 0 && !entity.isDeadOrDying()) {
            root.setRotX((float) -Math.asin(Mth.clamp(entity.getVisualUltimateLaserDirection(partial).y, -1.0D, 1.0D)));
        } else if (root != null && flightBody && late != LindverLateSkillRules.IMPALE_HOLD) {
            float weight = impale ? .24F : dive ? .48F : 1;
            float recoil = impale ? motion.longitudinalLoad(partial) * -.18F : 0;
            addRotation(root, motion.bodyPitch(partial) * weight + recoil, 0, motion.bodyRoll(partial) * weight);
            if (!aerial && !impale) root.setPosY(root.getPosY() + motion.bodyLift(partial) * weight);
        }
        if (!entity.isDeadOrDying() && !entity.isSummoning() && !farewellPose && !entity.rendersWingParry())
            applyLaserMotion(entity, partial);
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
        if (late == LindverLateSkillRules.IMPALE_HOLD) {
            com.bich.shenron.client.animation.LindverWeaponPose.aimImpale(
                    getAnimationProcessor().getBone(com.bich.shenron.entity.LindverWeaponDefinition.ROOT_BONE),
                    getAnimationProcessor().getBone(com.bich.shenron.entity.LindverWeaponDefinition.GRIP_BONE));
        }
        // Scale the ACTUAL claw mesh at the wrist. Reset every frame when the
        // skill ends so model state cannot stick across renders or reloads.
        float enlargement = entity.isDeadOrDying() ? 1.0F
                : entity.getVisualClawScale((float) animationState.getPartialTick());
        setScale(authored.claw, enlargement);
    }

    private void applyLaserMotion(LindverEntity entity, float partial) {
        long start = entity.getUltimateLaserStart();
        int phase = entity.getUltimateLaserPhase();
        if (phase == 0 && start == 0) return;
        double age = TemporalEntityTime.time(entity) - start + partial;
        int end = LindverUltimateLaserRules.TOTAL_TICKS;
        if (age < 0 || age >= end + 10 || phase == 0 && age < end) return;
        double open = phase == 0 ? .36 * (1 - (age - end) / 10)
                : Math.clamp(age / LindverUltimateLaserRules.CHARGE_TICKS, 0, 1);
        if (phase == 2) open *= .36 + .64 * Math.clamp((end - age) / 9, 0, 1);
        double fire = age - LindverUltimateLaserRules.CHARGE_TICKS;
        double recoil = phase == 2 && fire >= 0
                ? Math.exp(-(fire % 10) * .67) * Math.clamp((end - age) / 9, 0, 1) : 0;
        if (authored.root != null && recoil > 0)
            authored.root.setPosZ(authored.root.getPosZ() + com.bich.shenron.combat.LindverUltimateLaserSystem.rootRecoil(age));
        if (authored.root != null && phase == 0) {
            float blend = (float) (1 - (age - end) / 10);
            float pitch = (float) -Math.asin(Mth.clamp(entity.getVisualUltimateLaserDirection(partial).y, -1, 1));
            authored.root.setRotX(Mth.lerp(blend, authored.root.getRotX(), pitch));
        }
        for (int i = 0; i < authored.leftWing.length; i++) {
            float lift = (float) ((-.11 * open + .12 * recoil) / (1 + i * .65));
            float spread = (float) (.085 * open / (1 + i * .6));
            addRotation(authored.leftWing[i], lift, spread, 0);
            addRotation(authored.rightWing[i], lift, -spread, 0);
        }
        for (int i = 0; i < authored.tail.length; i++) {
            double delayed = fire - i * .32;
            double echo = phase == 2 && delayed > 0 ? Math.exp(-(delayed % 10) * .58)
                    * Math.clamp((end - age) / 9, 0, 1) : 0;
            addRotation(authored.tail[i], (float) ((.014 * open - .034 * echo) * (1 - i * .043)), 0, 0);
        }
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
