package com.bich.shenron.client.model;

import com.bich.shenron.entity.ShenronBossEntity;
import net.minecraft.resources.ResourceLocation;
import software.bernie.geckolib.animation.AnimationState;
import software.bernie.geckolib.model.GeoModel;

import java.util.Locale;
import com.bich.shenron.combat.ShenronPhase5Rules;
import com.bich.shenron.client.animation.ShenronPhase5Pose;
import com.bich.shenron.combat.ScythePose;
import com.bich.shenron.combat.ShenronSwordPose;
import com.bich.shenron.combat.ShenronSwordRules;
import com.bich.shenron.combat.ThroatGrabPose;
import com.bich.shenron.combat.VoidCelestialJudgment;
import com.bich.shenron.client.renderer.VoidCelestialJudgmentRenderer;
import net.minecraft.util.Mth;

/**
 * Void Armor Geometry & flowing UV-atlas for GeckoLib 4.x.
 *
 * Does not alter AI, damage, Shield regeneration or GeckoLib controllers.
 * Geometry is in Blockbench-compatible shenron_phase1/phase2.geo.json.
 * This uses a 24-frame full-texture loop rather than a custom GLSL program:
 * it works alongside AutoGlowingGeoLayer on GeckoLib 4.8.4.
 */
public class ShenronGeoModel extends GeoModel<ShenronBossEntity> {
    private final com.bich.shenron.client.animation.ProceduralPoseSnapshot proceduralPose =
            new com.bich.shenron.client.animation.ProceduralPoseSnapshot();
    private final com.bich.shenron.client.animation.ShenronAwakeningGazePose awakeningGaze =
            new com.bich.shenron.client.animation.ShenronAwakeningGazePose();

    private final com.bich.shenron.client.animation.ShenronSovereignDeathPose sovereignDeath =
            new com.bich.shenron.client.animation.ShenronSovereignDeathPose();

    private static final class EntryPose {
        float[][] last,entry;int ritual;
    }
    private final java.util.Map<ShenronBossEntity,EntryPose> p3EntryPoses=new java.util.WeakHashMap<>();
    private long p3Generation=-1;

    private static final String MODID = "shenronvoid";
    private static final int FLOW_FRAMES = 24;
    private static final float CRACK_THRESHOLD = 0.30F;
    private static final float DEG_TO_RAD = (float) (Math.PI / 180.0D);

    // Keep this path in sync with assets/shenronvoid/geo/entity. The previous
    // shenron_day19_phase1.geo.json did not exist and crashed GeckoLib during rendering.
    private static final ResourceLocation MODEL_PHASE1 = ResourceLocation.fromNamespaceAndPath(
            MODID, "geo/entity/shenron_phase1.geo.json");

    private static final ResourceLocation MODEL_PHASE2 = ResourceLocation.fromNamespaceAndPath(
            MODID, "geo/entity/shenron_day19_phase2.geo.json");

    // Dedicated skin-only geometry. It is mechanically derived from the two
    // existing Blockbench rigs, retains ALL humanoid joints, and has none of
    // the void armor / floating armor bones. It also uses the true 64x64
    // player UV mapping, independent of the 128x128 shield animation atlas.
    private static final ResourceLocation DEATH_BODY_PHASE1 = ResourceLocation.fromNamespaceAndPath(
            MODID, "geo/entity/shenron_death_body_phase1.geo.json");
    private static final ResourceLocation DEATH_BODY_PHASE2 = ResourceLocation.fromNamespaceAndPath(
            MODID, "geo/entity/shenron_death_body_phase2.geo.json");
    private static final ResourceLocation ORIGINAL_SKIN = ResourceLocation.fromNamespaceAndPath(
            MODID, "textures/entity/shenron_phase1.png");

    private static final ResourceLocation SOVEREIGN_MODEL = ResourceLocation.fromNamespaceAndPath(
            MODID, "geo/entity/shenron_sovereign.geo.json");
    private static final ResourceLocation SOVEREIGN_DORMANT = ResourceLocation.fromNamespaceAndPath(
            MODID, "textures/entity/shenron_sovereign_dormant.png");
    private static final ResourceLocation[] MATERIALIZATION = phaseFrames("materialize");
    private static final ResourceLocation[] ABYSS_BODY = phaseFrames("abyss_body");
    private static final ResourceLocation[] RAGE_BODY = phaseFrames("rage_body");

    private static ResourceLocation[] phaseFrames(String name) {
        var frames = new ResourceLocation[8];
        for (int frame = 0; frame < frames.length; frame++)
            frames[frame] = ResourceLocation.fromNamespaceAndPath(MODID,
                    "textures/vfx/transitions/" + name + "_" + frame + ".png");
        return frames;
    }

    private static final ResourceLocation SOVEREIGN_FRACTURED = ResourceLocation.fromNamespaceAndPath(
            MODID, "textures/entity/shenron_sovereign_fractured.png");
    private static final ResourceLocation SOVEREIGN_TEXTURE = ResourceLocation.fromNamespaceAndPath(
            MODID, "textures/entity/shenron_sovereign.png");

    private static final ResourceLocation ANIMATIONS = ResourceLocation.fromNamespaceAndPath(
            MODID, "animations/entity/shenron_phase1.animation.json");

    // Because all geo files now use 128x128 UV coordinates, the broken-shield
    // skin also needs a 128x128 canvas (original 64x64 skin is intact at 0,0).
    private static final ResourceLocation BROKEN = ResourceLocation.fromNamespaceAndPath(
            MODID, "textures/entity/shenron_void_broken.png");

    private static final ResourceLocation[] SHIELD_FRAMES = createFrames("shield");
    private static final ResourceLocation[] CRACK_FRAMES = createFrames("cracked");

    private static final String[] ARMOR_BONES = {
            "void_armor_chest", "void_armor_back", "void_armor_waist",
            "void_armor_right_pauldron", "void_armor_left_pauldron",
            "void_armor_right_gauntlet", "void_armor_left_gauntlet",
            "void_armor_right_greave", "void_armor_left_greave",
            "void_armor_crown", "void_armor_crest"
    };

    // These are the actual humanoid body parts, shared by the Phase 1 and
    // Phase 2 geometry. The death pose must never hide them with the armor.
    private static final String[] BODY_BONES = {
            "root", "pelvis", "waist", "body", "chest", "neck", "head",
            "headwear", "jaw", "right_shoulder", "right_arm", "right_elbow",
            "right_forearm", "right_wrist", "right_hand", "left_shoulder",
            "left_arm", "left_elbow", "left_forearm", "left_wrist", "left_hand",
            "right_hip", "right_leg", "right_knee", "right_lower_leg",
            "right_ankle", "right_foot", "right_toe", "left_hip", "left_leg",
            "left_knee", "left_lower_leg", "left_ankle", "left_foot", "left_toe"
    };

    private static ResourceLocation[] createFrames(String variant) {
        ResourceLocation[] frames = new ResourceLocation[FLOW_FRAMES];
        for (int i = 0; i < frames.length; i++) {
            frames[i] = ResourceLocation.fromNamespaceAndPath(
                    MODID,
                    String.format(Locale.ROOT, "textures/entity/shenron_void_%s_%02d.png", variant, i)
            );
        }
        return frames;
    }

    @Override
    @Deprecated
    public ResourceLocation getModelResource(ShenronBossEntity entity) {
        if (entity.isPhase5()) return SOVEREIGN_MODEL;
        if (entity.isDeathCinematic() || entity.isDeathLanding()) {
            return entity.isPhase2() ? DEATH_BODY_PHASE2 : DEATH_BODY_PHASE1;
        }
        // The Phase-5 mesh must survive Final Rage and Shield break. Combat
        // eligibility is not a presentation state (Final Rage disables skills).
        if (entity.isPhase5()) return SOVEREIGN_MODEL;
        // Phase 4 is normally invisible, but its seven-second invocation must
        // retain the Phase-3/Phase-2 armored rig instead of snapping to Phase 1.
        return entity.isPhase2() || entity.isPhase4() ? MODEL_PHASE2 : MODEL_PHASE1;
    }

    @Override
    @Deprecated
    public ResourceLocation getTextureResource(ShenronBossEntity entity) {
        if (entity.isPhase5() && (entity.isDeathCharging() || entity.isDeathCinematic())) return SOVEREIGN_FRACTURED;
        if (entity.isDeathLanding() || entity.isDeathCinematic()) {
            // Original Shenron player skin, not any armor/flowing-shield atlas.
            return ORIGINAL_SKIN;
        }
        if (entity.isPhaseFiveAwakening() && entity.getPhaseFiveAwakeningTicks() < 100) {
            double reveal = (entity.getCinematicTicks(0) - 60) / 40.0;
            return MATERIALIZATION[Math.clamp((int)Math.round(reveal * 7), 0, 7)];
        }
        if (entity.isFinalRage()) {
            double age = 1 + 6 * com.bich.shenron.combat.ShenronPhase5Rules.between(entity.getFinalRageTicks(), 200, 884);
            return RAGE_BODY[Math.clamp((int)Math.round(age), 0, 7)];
        }
        if (entity.isPhase3Awakening()) {
            float elapsed = entity.getCinematicTicks(0);
            double depth = com.bich.shenron.combat.ShenronPhase5Rules.between(elapsed, 32, 288)
                    * (1 - .29 * com.bich.shenron.combat.ShenronPhase5Rules.between(elapsed, 383, 400));
            return ABYSS_BODY[Math.clamp((int)Math.round(depth * 7), 0, 7)];
        }
        if (entity.isPhaseFiveAwakening() && entity.getPhaseFiveAwakeningTicks() < 380)
            return SOVEREIGN_DORMANT;
        if (entity.isPhase5())
            // Both textures share the sovereign 128x128 UV layout. Using the
            // old Phase-1 broken skin on this rig made black/misaligned squares.
            return entity.hasShield() && !entity.isDeathCharging()
                    ? SOVEREIGN_TEXTURE : SOVEREIGN_FRACTURED;
        if (entity.isDeathCharging()) {
            // Keep the fractured armor visible until the damaging implosion.
            return CRACK_FRAMES[Math.floorMod(entity.tickCount, FLOW_FRAMES)];
        }
        // Phase-3 shadows have zero gameplay Shield but retain Phase-3 armor.
        if (entity.isPhase3Clone()) {
            return SHIELD_FRAMES[Math.floorMod(entity.tickCount, FLOW_FRAMES)];
        }
        if (!entity.hasShield()) {
            return BROKEN;
        }

        int index = Math.floorMod((entity.isSilverAwakening()||entity.isPhase3Awakening())?(int)entity.getCinematicTicks(0):entity.tickCount, FLOW_FRAMES);
        return entity.getShieldRatio() <= CRACK_THRESHOLD
                ? CRACK_FRAMES[index]
                : SHIELD_FRAMES[index];
    }

    @Override
    public ResourceLocation getAnimationResource(ShenronBossEntity entity) {
        return ANIMATIONS;
    }

    private final com.bich.shenron.client.animation.FramePoseCache poses = new com.bich.shenron.client.animation.FramePoseCache();

    @Override
    public void handleAnimations(ShenronBossEntity entity, long instanceId,
                                 AnimationState<ShenronBossEntity> state, float partial) {
        if (poses.replay(entity, getAnimationProcessor().getRegisteredBones())) return;
        compose(entity, instanceId, state, partial);
        poses.save(entity);
    }

    private void compose(ShenronBossEntity entity, long instanceId,
                         AnimationState<ShenronBossEntity> state, float partial) {
        if (proceduralPose.isRepeat(instanceId, entity.tickCount + entity.temporalRenderPartial(partial),
                getAnimationProcessor().getRegisteredBones())) return;
        sovereignDeath.restore();
        awakeningGaze.restore();
        proceduralPose.restore();
        try {
        if(entity.cinematicPoseBoundary()){
            for(String name:BODY_BONES){
                var bone=getAnimationProcessor().getBone(name);if(bone==null)continue;
                var rest=bone.getInitialSnapshot();if(rest==null)continue;
                bone.setRotX(rest.getRotX());bone.setRotY(rest.getRotY());bone.setRotZ(rest.getRotZ());
                bone.setPosX(rest.getOffsetX());bone.setPosY(rest.getOffsetY());bone.setPosZ(rest.getOffsetZ());
                bone.setScaleX(rest.getScaleX());bone.setScaleY(rest.getScaleY());bone.setScaleZ(rest.getScaleZ());
            }
        }
        // Preserve a continuous animation clock across 1x -> 3x -> 1x boundaries.
        state.setData(software.bernie.geckolib.constant.DataTickets.TICK,
                (double) entity.tickCount + entity.temporalRenderPartial(partial) - partial);
        super.handleAnimations(entity, instanceId, state, partial);
        long generation=com.bich.shenron.client.renderer.ShenronCinematicVfx.generation();
        if(p3Generation!=generation){p3EntryPoses.clear();p3Generation=generation;}
        if(!entity.isPhase3Awakening()&&!entity.isPhaseFourSummoning()&&entity.getCombatPhase()!=2&&entity.getCombatPhase()!=3){p3EntryPoses.remove(entity);return;}
        // One presentation owner: blend from this entity's last visible pose, never another boss's cached rig.
        // Late tracking after t8 samples the authored clip directly instead of replaying the entry blend.
        if(p3EntryPoses.size()>32)p3EntryPoses.clear();
        EntryPose saved=p3EntryPoses.computeIfAbsent(entity,ignored->new EntryPose());
        if(entity.isPhase3Awakening()||entity.isPhaseFourSummoning()){
            double t=entity.getCinematicTicks(partial);
            int kind=entity.isPhaseFourSummoning()?4:3;int blend=kind==4?6:8;
            if(saved.ritual!=kind){saved.entry=t<blend?saved.last:null;if(saved.entry!=null)saved.last=null;}
            if(saved.entry!=null&&t<blend){
                float weight=(float)com.bich.shenron.combat.AbyssalAwakeningRules.h(t/blend);
                for(int i=0;i<BODY_BONES.length;i++){
                    var bone=getAnimationProcessor().getBone(BODY_BONES[i]);float[] from=saved.entry[i];
                    if(bone==null||from==null)continue;
                    bone.setRotX(from[0]+(bone.getRotX()-from[0])*weight);
                    bone.setRotY(from[1]+(bone.getRotY()-from[1])*weight);
                    bone.setRotZ(from[2]+(bone.getRotZ()-from[2])*weight);
                    bone.setPosX(from[3]+(bone.getPosX()-from[3])*weight);
                    bone.setPosY(from[4]+(bone.getPosY()-from[4])*weight);
                    bone.setPosZ(from[5]+(bone.getPosZ()-from[5])*weight);
                }
            }else saved.entry=null;
        }else saved.entry=null;
        saved.ritual=entity.isPhaseFourSummoning()?4:entity.isPhase3Awakening()?3:0;
        if(saved.last==null)saved.last=new float[BODY_BONES.length][];
        for(int i=0;i<BODY_BONES.length;i++){
            var b=getAnimationProcessor().getBone(BODY_BONES[i]);
            if(b!=null){
                if(saved.last[i]==null)saved.last[i]=new float[6];float[] v=saved.last[i];
                v[0]=b.getRotX();v[1]=b.getRotY();v[2]=b.getRotZ();v[3]=b.getPosX();v[4]=b.getPosY();v[5]=b.getPosZ();
            }
        }
        } finally {
            // Run after P3/P4 entry blending and the absolute P5 pose, including early returns.
            awakeningGaze.apply(this, entity, partial);
            if (!entity.isCombatSuppressed() && entity.throatGrabAge(0) >= 0) {
                double age = entity.throatGrabAge(entity.temporalRenderPartial(partial) - 1);
                if (age < ThroatGrabPose.DURATION) applyThroatGrab(age);
            }
            if (entity.isPhase5() && (entity.isDeathCharging() || entity.isDeathCinematic()))
                sovereignDeath.apply(this, entity, partial);
        }
    }

    private void applyThroatGrab(double age) {
        var frame = ThroatGrabPose.sample(age);
        float weight = frame.weight();
        for (var joint : frame.joints()) {
            var bone = getAnimationProcessor().getBone(joint.name());
            if (bone == null) continue;
            bone.setRotX(blendAngle(bone.getRotX(), joint.pitch(), weight));
            bone.setRotY(blendAngle(bone.getRotY(), joint.yaw(), weight));
            bone.setRotZ(blendAngle(bone.getRotZ(), joint.roll(), weight));
            bone.setPosX(bone.getPosX() * (1 - weight));
            bone.setPosY(bone.getPosY() * (1 - weight));
            bone.setPosZ(bone.getPosZ() * (1 - weight));
            bone.setScaleX(Mth.lerp(weight, bone.getScaleX(), 1));
            bone.setScaleY(Mth.lerp(weight, bone.getScaleY(), 1));
            bone.setScaleZ(Mth.lerp(weight, bone.getScaleZ(), 1));
        }
    }

    @Override
    public void setCustomAnimations(ShenronBossEntity entity, long instanceId,
                                    AnimationState<ShenronBossEntity> animationState) {
        super.setCustomAnimations(entity, instanceId, animationState);
        proceduralPose.capture(getAnimationProcessor().getRegisteredBones());
        if(entity.isPhaseFourSummoning()&&entity.isInvocationPaused()&&entity.getPhaseFourSummonTicks()==100){
            var chest=getAnimationProcessor().getBone("chest");
            if(chest!=null)chest.setRotX(chest.getRotX()+.6F*DEG_TO_RAD*(float)Math.sin(
                    (entity.level().getGameTime()+animationState.getPartialTick())*.12));
        }

        // Death must show SHENRON'S BODY, not the void armor shell. All
        // armor meshes and orbiting blades are separate bones in both geo
        // models; hide them for the entire prone/levitation/dissolve scene.
        boolean visible = !entity.isDeathCinematic()
                && (entity.isDeathCharging() || entity.isDeathLanding()
                || entity.hasShield() || entity.isPhase3Clone() || entity.isPhase5());
        if (entity.isDeathCinematic()) {
            for (String name : BODY_BONES) {
                var bodyBone = getAnimationProcessor().getBone(name);
                if (bodyBone != null) {
                    bodyBone.setHidden(false);
                    // Older death animations keyframed the body/head scales
                    // almost to zero. Explicitly restore every body bone,
                    // otherwise cached GeckoLib poses can stay invisible.
                    bodyBone.setScaleX(1.0F);
                    bodyBone.setScaleY(1.0F);
                    bodyBone.setScaleZ(1.0F);
                }
            }
        }
        for (String name : ARMOR_BONES) {
            var bone = getAnimationProcessor().getBone(name);
            if (bone != null) {
                bone.setHidden(!visible);
            }
        }

        float partial = entity.hasCinematicPose() ? (float)animationState.getPartialTick()
                : entity.temporalRenderPartial((float) animationState.getPartialTick());
        if (entity.isCovenantSummoning()) applyCovenantPose(entity.covenantAge(partial));
        float tick = (entity.isSilverAwakening()||entity.isPhase3Awakening())?entity.getCinematicTicks(partial):entity.tickCount + partial;
        float speed = entity.getShieldRatio() <= CRACK_THRESHOLD ? 0.20F : 0.105F;
        float radius = entity.getShieldRatio() <= CRACK_THRESHOLD ? 9.3F : 7.6F;

        // Eight 3D blades have their own positions and rotate every frame.
        // They are parented to pelvis so movement/attack animations move them.
        for (int i = 0; i < 8; i++) {
            var bone = getAnimationProcessor().getBone(String.format(Locale.ROOT, "void_armor_orbit_%02d", i));
            if (bone == null) {
                continue;
            }

            bone.setHidden(!visible);
            float angle = tick * speed + (float) (i * Math.PI * 2.0D / 8.0D);

            bone.setPosX((float) Math.cos(angle) * radius);
            bone.setPosZ((float) Math.sin(angle) * radius);
            bone.setPosY((float) Math.sin(angle * 2.0F) * 2.4F);
            bone.setRotY(-angle + 0.65F);
            bone.setRotX(0.24F + (float) Math.sin(tick * 0.13F + i) * 0.19F);
            bone.setRotZ((float) Math.cos(tick * 0.12F + i) * 0.32F);
        }

        var crest = getAnimationProcessor().getBone("void_armor_crest");
        if (crest != null) {
            crest.setPosY(visible ? (float) Math.sin(tick * 0.11F) * 0.24F : 0.0F);
        }

        var orb = getAnimationProcessor().getBone("death_soul_orb");
        if (orb != null) {
            orb.setHidden(true);
        }

        // Local Euler limits cannot constrain a global pose. Preserve authored
        // bends (GeckoLib negates Bedrock X/Y) instead of flattening every elbow.
        var sword=com.bich.shenron.entity.ShenronGiantSwordEntity.findFor(entity);
        if (entity.isDeathCharging() && !entity.isPhase5()) applyDeathChargePose(entity, partial);
        if (entity.isDeathCinematic() && !entity.isPhase5()) applyLyingDeathPose(entity, partial);
        if (entity.isPhaseFiveAwakening() && !entity.punishmentPose()) {
            float ritualTick = entity.getCinematicTicks(partial);
            for (int i = 0; i < ShenronPhase5Pose.BONES.length; i++) {
                var bone = getAnimationProcessor().getBone(ShenronPhase5Pose.BONES[i]);
                if (bone == null) continue;
                bone.setRotX(ShenronPhase5Pose.rotation(i, 0, ritualTick));
                bone.setRotY(ShenronPhase5Pose.rotation(i, 1, ritualTick));
                bone.setRotZ(ShenronPhase5Pose.rotation(i, 2, ritualTick));
                // Preserve the authored root lowering; zeroing every position erased the kneel.
                bone.setPosX(ShenronPhase5Pose.position(i, 0, ritualTick));
                bone.setPosY(ShenronPhase5Pose.position(i, 1, ritualTick));
                bone.setPosZ(ShenronPhase5Pose.position(i, 2, ritualTick));
            }
        }
        if (entity.isPhase5() && !entity.isDeathCinematic() && !entity.isDeathLanding())
            applySovereignArmor(entity, partial);
        // Synced charge age provides a stable hand pose even for late-tracking clients.
        if (entity.isAnnihilationCharging()) applyAnnihilationPose(entity, partial);
        var celestial=com.bich.shenron.combat.CelestialAnnihilation.scene(entity);
        if(celestial!=null&&celestial.active(entity.level().getGameTime())){
            double age=entity.level().getGameTime()-celestial.start()+partial;
            float lift=(float)(com.bich.shenron.combat.ShenronSwordRules.between(age,0,40)
                    *(1-com.bich.shenron.combat.ShenronSwordRules.between(age,550,600)));
            float gather=(float)com.bich.shenron.combat.ShenronSwordRules.between(age,60,180);
            float direct=(float)com.bich.shenron.combat.ShenronSwordRules.between(age,260,440);
            float resolve=(float)com.bich.shenron.combat.ShenronSwordRules.between(age,480,550);
            float breath=(float)Math.sin(age*.075)*.025F;
            // One hand sustains the invocation while the other gathers, directs
            // and releases it. The 600t scene clock and all effects stay unchanged.
            poseRotation("right_arm",(2.05F+.18F*gather+breath)*lift,
                    -.08F*lift,.12F*lift);
            poseRotation("left_arm",(.55F+.65F*gather-.35F*direct+.20F*resolve-breath)*lift,
                    (.12F-.18F*direct)*lift,(-.25F-.45F*direct+.25F*resolve)*lift);
            poseRotation("right_elbow",(-.22F-.12F*gather)*lift,0,0);
            poseRotation("left_elbow",(-.35F-.60F*gather+.50F*direct)*lift,0,0);
        }
        double judgmentAge = VoidCelestialJudgmentRenderer.age(entity, (float) animationState.getPartialTick());
        if (judgmentAge >= 0 && judgmentAge < VoidCelestialJudgment.END && entity.isAlive()
                && !entity.isAwakening() && !entity.isDeathCharging() && !entity.isDeathCinematic() && !entity.isDeathLanding()) {
            applyJudgmentPose(judgmentAge);
        }
        double scytheAge=entity.scytheAge((float)animationState.getPartialTick());
        if (scytheAge >= 0 && scytheAge < ScythePose.END && entity.isAlive()
                && !entity.isAwakening() && !entity.isDeathCinematic() && !entity.isDeathCharging() && !entity.isDeathLanding()) {
            var pose = ShenronSwordPose.sampleScythe(scytheAge);
            for (var joint : pose.joints()) {
                blendRotation(joint.bone(), joint.pitch(), joint.yaw(), joint.roll(), pose.weight());
            }
        }
        if(sword!=null && !entity.isAwakening() && !entity.isDeathCinematic() && !entity.isDeathCharging())
            com.bich.shenron.client.animation.ShenronSwordPoseApplier.apply(this,
                    sword.poseTime((float)animationState.getPartialTick()),sword.floorPixels(),
                    sword.poseWeight((float)animationState.getPartialTick()));
    }

    private void applyJudgmentPose(double age) {
        float weight = (float) (ShenronSwordRules.between(age, 0, 18)
                * (1 - ShenronSwordRules.between(age, VoidCelestialJudgment.IMPACT, VoidCelestialJudgment.END)));
        float gather = (float) ShenronSwordRules.between(age, VoidCelestialJudgment.TELEGRAPH, 36);
        float release = (float) ShenronSwordRules.between(age, 36, 42);
        float pulse = (float) Math.sin((age - VoidCelestialJudgment.FIRE) * .9) * release
                * (float) (1 - ShenronSwordRules.between(age, 49, VoidCelestialJudgment.IMPACT));
        blendRotation("body", -.09F - .12F * gather + .32F * release, .14F * (1 - release), 0, weight);
        blendRotation("head", -.28F - .22F * gather + .42F * release, -.14F * (1 - release), 0, weight);
        blendRotation("right_arm", 2.42F + .23F * gather - 1.08F * release + .08F * pulse, -.14F, .24F, weight);
        blendRotation("right_elbow", .28F + .25F * gather - .32F * release, 0, 0, weight);
        blendRotation("right_wrist", -.2F + .38F * release, 0, -.12F, weight);
        blendRotation("left_arm", 1.66F + .46F * gather - .81F * release, .15F, -.35F, weight);
        blendRotation("left_elbow", .4F + .28F * gather - .38F * release, 0, 0, weight);
    }

    private void blendRotation(String name, float pitch, float yaw, float roll, float weight) {
        var bone = getAnimationProcessor().getBone(name);
        if (bone == null) return;
        bone.setRotX(blendAngle(bone.getRotX(), pitch, weight));
        bone.setRotY(blendAngle(bone.getRotY(), yaw, weight));
        bone.setRotZ(blendAngle(bone.getRotZ(), roll, weight));
    }

    private static float blendAngle(float from, float to, float weight) {
        return from + Mth.wrapDegrees((to - from) * Mth.RAD_TO_DEG) * Mth.DEG_TO_RAD * weight;
    }

    private void applyAnnihilationPose(ShenronBossEntity entity, float partialTick) {
        float tick = entity.getAnnihilationChargeTicks() + partialTick;
        float lift = ShenronPhase5Rules.between(tick, 0.0F, 23.0F);
        float pressure = ShenronPhase5Rules.between(tick, 30.0F, 210.0F);
        float breathing = (float) Math.sin(tick * 0.085F) * 0.035F;
        float gather = ShenronPhase5Rules.between(tick, 55, 125);
        float resolve = ShenronPhase5Rules.between(tick, 180, 238);
        // Baked Gecko rotations negate Bedrock X/Y. Keep the raised hand in
        // front of the body; the old negative pitch bent the arm behind it.
        poseRotation("right_shoulder", 0.16F * lift, -0.13F * lift, -0.22F * lift);
        poseRotation("right_arm", (2.20F + 0.12F * pressure + breathing) * lift,
                (0.08F + 0.07F * gather - 0.06F * resolve) * lift, -0.18F * lift);
        poseRotation("right_elbow", -0.19F * lift, 0.0F, 0.0F);
        poseRotation("right_forearm", -0.15F * lift, 0.0F, -0.03F * lift);
        poseRotation("right_wrist", 0.28F * lift, 0.0F, 0.0F);
        poseRotation("right_hand", -0.08F * lift, 0.0F, 0.0F);
        poseRotation("left_shoulder", 0.10F * lift, 0.0F, 0.20F * lift);
        poseRotation("left_arm", (-0.31F - 0.26F * gather + 0.18F * resolve - breathing) * lift,
                -0.10F * lift, (0.18F + 0.12F * gather) * lift);
        poseRotation("left_elbow", (-0.18F - 0.48F * gather + 0.24F * resolve) * lift, 0, 0);
        poseRotation("chest", (-0.08F - 0.075F * pressure + breathing * 0.35F) * lift,
                0.05F * gather * (1-resolve), -0.025F * gather);
        poseRotation("head", (-0.20F - 0.16F * pressure) * lift, -0.05F * gather, 0.0F);
        poseRotation("body", -0.045F * lift, 0.0F, 0.0F);
    }

    private void applySovereignArmor(ShenronBossEntity entity, float partial) {
        boolean ritual = entity.isPhaseFiveAwakening();
        float t = ritual ? entity.getCinematicTicks(partial) : 400;
        boolean armored = !entity.isDeathCinematic() && !entity.isDeathLanding()
                && (ritual || entity.hasShield() || entity.isDeathCharging() || entity.isPhase5());
        for (String name : ARMOR_BONES) {
            var bone = getAnimationProcessor().getBone(name);
            if (bone == null) continue;
            int order = ShenronPhase5Rules.armorOrder(name);
            float lock = ShenronPhase5Rules.armorAssembly(name, t);
            boolean broken = ritual && t < 100;
            boolean arriving = ritual && t >= 160 + order * 4 && lock < 1;
            bone.setHidden(!armored || (ritual && !broken && !arriving && lock <= 0));
            float distance = broken ? 1.5F + 7 * ShenronPhase5Rules.between(t, 62, 100)
                    : 30 * (1-lock);
            float side = name.contains("left") ? 1 : name.contains("right") ? -1
                    : (order % 2 == 0 ? 1 : -1);
            bone.setPosX(side * distance);
            bone.setPosY(broken ? distance * .18F : distance * (.25F + order * .08F));
            bone.setPosZ((order % 2 == 0 ? 1 : -1) * distance * .55F);
            bone.setRotX((1-lock) * .22F);
            bone.setRotY(side * (1-lock) * .50F);
            bone.setRotZ(side * (1-lock) * .18F);
            float size = broken ? 1 - .65F * ShenronPhase5Rules.between(t, 62, 100)
                    : arriving ? .35F + .65F * lock : 1;
            bone.setScaleX(size); bone.setScaleY(size); bone.setScaleZ(size);
        }
        // Reuse the original eight orbit blades, emerging smoothly once armor is assembled.
        for (int i = 0; i < 8; i++) {
            var bone = getAnimationProcessor().getBone(String.format(Locale.ROOT, "void_armor_orbit_%02d", i));
            if (bone == null) continue;
            float appear = ShenronPhase5Rules.between(t, 208, 240);
            bone.setHidden(!armored || appear <= 0);
            float angle = (ritual ? t : entity.tickCount + partial) * .055F + i * (float)Math.PI / 4;
            bone.setPosX((float)Math.cos(angle) * 12);
            bone.setPosZ((float)Math.sin(angle) * 12);
            bone.setPosY((float)Math.sin(angle * 2) * 2);
            bone.setRotX(.16F); bone.setRotY(-angle); bone.setRotZ(.25F);
            bone.setScaleX(appear); bone.setScaleY(appear); bone.setScaleZ(appear);
        }
        for (String name : new String[]{"sovereign_horn_left", "sovereign_horn_right"}) {
            var horn = getAnimationProcessor().getBone(name);
            if (horn != null) horn.setHidden(!armored || (ritual && t >= 100 && t < 196));
        }
        var core = getAnimationProcessor().getBone("sovereign_core");
        if (core != null) {
            core.setHidden(entity.isDeathCinematic() || entity.isDeathLanding() || t < 98);
            float scale = ritual ? com.bich.shenron.combat.ShenronCinematicPresentation.sovereignCoreScale(t) : 1;
            core.setScaleX(scale); core.setScaleY(scale); core.setScaleZ(scale);
        }
        for (String name : new String[]{"sovereign_eye_left", "sovereign_eye_right"}) {
            var eye = getAnimationProcessor().getBone(name);
            if (eye != null) {
                eye.setHidden(!armored || t < 380);
                eye.setScaleY(ritual ? ShenronPhase5Rules.between(t, 380, 384) : 1);
            }
        }
    }

    /**
     * The model faces local -Z. Rotating +X tilts a standing figure toward
     * local +Z (backwards), while -X would make it fall face-first. Preserve
     * the two feet as the pivot so limbs never flip or roll on the ground.
     */
    private void applyDeathChargePose(ShenronBossEntity entity, float partialTick) {
        float ticks = entity.getDeathChargeTicks() + partialTick;
        float gather = smooth01(ticks / 90.0F);
        float compress = smooth01((ticks - 135.0F) / 65.0F);
        float pulse = (float) Math.sin(ticks * (0.15F + 0.20F * compress))
                * (0.01F + 0.03F * compress);
        float arch = 0.07F + 0.12F * gather + 0.04F * compress;
        var root = getAnimationProcessor().getBone("root");
        if (root != null) {
            root.setRotX(arch);
            root.setRotY(0.0F);
            root.setRotZ(0.0F);
            root.setPosZ(-19.0F * (float) Math.sin(arch));
        }
        poseRotation("chest", -0.04F - 0.10F * compress, 0.0F, 0.0F);
        poseRotation("head", -0.10F - 0.12F * compress, 0.0F, 0.0F);
        poseRotation("right_arm", 0.50F + 0.45F * gather + 0.04F * compress + pulse,
                0.0F, -0.28F);
        poseRotation("left_arm", 0.50F + 0.45F * gather + 0.04F * compress - pulse,
                0.0F, 0.28F);
        poseRotation("right_elbow", 0.70F + 0.18F * gather - 0.10F * compress,
                0.0F, 0.0F);
        poseRotation("left_elbow", 0.70F + 0.18F * gather - 0.10F * compress,
                0.0F, 0.0F);
        poseRotation("right_wrist", -0.12F, 0.0F, 0.0F);
        poseRotation("left_wrist", -0.12F, 0.0F, 0.0F);
        poseRotation("right_knee", 0.08F + 0.18F * compress, 0.0F, 0.0F);
        poseRotation("left_knee", 0.12F + 0.20F * compress, 0.0F, 0.0F);
    }

    /** Controlled back fall, asymmetric relaxed limbs, then levitating dissolve. */
    private void applyLyingDeathPose(ShenronBossEntity entity, float partialTick) {
        var root = getAnimationProcessor().getBone("root");
        if (root == null) return;
        float ticks = entity.getDeathCinematicTicks() + partialTick;
        float recoil = smooth01(ticks / 28.0F);
        float fall = smooth01((ticks - 25.0F) / 85.0F);
        float rest = smooth01((ticks - 110.0F) / 50.0F);
        float lift = smooth01((ticks - 160.0F) / 140.0F);
        float release = smooth01((ticks - 300.0F) / 100.0F);
        float tense = 1.0F - recoil;
        // Start near the final charge pose. First recoil backward 10 degrees,
        // THEN complete the 90-degree fall. This removes the old instant snap.
        float backAngle = 0.23F + 0.15F * recoil
                + ((float) Math.PI / 2.0F - 0.38F) * fall;
        root.setRotX(backAngle);
        root.setRotY(0.0F);
        root.setRotZ(0.0F);
        root.setPosX(0.0F);
        root.setPosY(0.0F);
        // Exact sine offset: the torso stays centered at every intermediate
        // angle, not only when fully upright or already lying flat.
        root.setPosZ(-19.0F * (float) Math.sin(backAngle));
        root.setScaleX(1.0F);
        root.setScaleY(1.0F);
        root.setScaleZ(1.0F);

        poseRotation("pelvis", -0.08F * fall, 0.0F, 0.0F);
        poseRotation("waist", 0.10F * fall, 0.0F, 0.0F);
        poseRotation("chest", -0.14F * tense + 0.07F * fall - 0.04F * lift,
                0.0F, 0.0F);
        poseRotation("neck", -0.09F * fall, 0.0F, 0.0F);
        poseRotation("head", -0.22F * tense - 0.12F * fall,
                0.18F * rest, 0.03F * fall);
        // Shoulders and elbows stay in their anatomical range; one arm
        // reaches farther outward as the back touches the ground.
        poseRotation("right_shoulder", 0.0F, 0.0F, -0.10F * fall);
        poseRotation("left_shoulder", 0.0F, 0.0F, 0.10F * fall);
        poseRotation("right_arm", 0.99F * tense
                        + (0.25F + 0.13F * lift - 0.12F * release) * fall,
                -0.07F * fall, -0.28F * tense + (-0.46F - 0.12F * release) * fall);
        poseRotation("left_arm", 0.99F * tense
                        + (0.40F + 0.10F * lift - 0.12F * release) * fall,
                0.07F * fall, 0.28F * tense + (0.35F + 0.15F * release) * fall);
        poseRotation("right_elbow", 0.78F * tense
                + (0.42F - 0.17F * lift) * fall, 0.0F, 0.0F);
        poseRotation("left_elbow", 0.78F * tense
                + (0.52F - 0.22F * lift) * fall, 0.0F, 0.0F);
        poseRotation("right_wrist", -0.12F * tense - 0.10F * fall,
                0.0F, -0.04F * fall);
        poseRotation("left_wrist", -0.12F * tense - 0.10F * fall,
                0.0F, 0.04F * fall);
        // A slightly bent left leg prevents a rigid, mirrored doll posture.
        poseRotation("right_hip", 0.0F, -0.03F * fall, 0.0F);
        poseRotation("left_hip", 0.0F, 0.07F * fall, 0.0F);
        poseRotation("right_leg", -0.06F * fall, 0.0F, -0.05F * fall);
        poseRotation("left_leg", 0.15F * fall, 0.0F, 0.08F * fall);
        poseRotation("right_knee", 0.26F * tense + 0.10F * fall, 0.0F, 0.0F);
        poseRotation("left_knee", 0.32F * tense
                + (0.40F - 0.10F * lift) * fall, 0.0F, 0.0F);
        poseRotation("right_ankle", -0.07F * fall, 0.0F, 0.0F);
        poseRotation("left_ankle", -0.13F * fall, 0.0F, 0.0F);
    }

    private void applyCovenantPose(double age) {
        float landing = (float) com.bich.shenron.world.altar.CovenantTimeline.landingPose(age);
        float arrival = (float) com.bich.shenron.world.altar.CovenantTimeline.envelope(age, 320, 345, 377, 400);
        float gait = (float) com.bich.shenron.world.altar.CovenantTimeline.envelope(age, 391, 400, 428, 443);
        float stride = (float) Math.sin((age - 392) * .32) * gait;
        float grasp = (float) com.bich.shenron.world.altar.CovenantTimeline.gripWeight(age);
        float pull = (float) com.bich.shenron.world.altar.CovenantTimeline.envelope(age, 443, 455, 460, 475);
        float recover = (float) ShenronSwordRules.between(age, 467, 499);
        float reach = (float) ShenronSwordRules.between(age, 417, 443) * (1 - recover);
        float gaze = (float) ShenronSwordRules.between(age, 470, 486);
        poseRotation("body", .26F * landing + .13F * reach - .12F * pull, -.12F * reach, 0);
        poseRotation("right_arm", .20F * arrival + .21F * stride + 1.25F * reach + .84F * pull + .32F * grasp * recover,
                .43F * reach, -.17F * arrival - .24F * pull - .20F * grasp);
        poseRotation("right_elbow", .30F * reach + .23F * pull, 0, 0);
        poseRotation("right_wrist", -.12F * grasp + .19F * pull, 0, -.19F * pull);
        poseRotation("left_arm", -.31F * arrival - .45F * landing - .23F * stride, 0, .30F * arrival + .15F * pull);
        poseRotation("head", -.18F * landing - .19F * reach + .12F * gaze * (1 - recover), .12F * reach, 0);
        var pelvis = getAnimationProcessor().getBone("pelvis");
        if (pelvis != null) pelvis.setPosY(pelvis.getPosY() - 3.2F * landing + .24F * Math.abs(stride));
        poseRotation("right_leg", -.44F * landing + .46F * stride, 0, 0);
        poseRotation("left_leg", .27F * landing - .46F * stride, 0, 0);
        poseRotation("right_knee", -.28F * landing - .30F * Math.max(0, stride), 0, 0);
        poseRotation("left_knee", -.29F * landing + .30F * Math.min(0, stride), 0, 0);
    }

    private void poseRotation(String name, float x, float y, float z) {
        var bone = getAnimationProcessor().getBone(name);
        if (bone == null) return;
        bone.setRotX(x);
        bone.setRotY(y);
        bone.setRotZ(z);
    }

    private static float smooth01(float value) {
        float t = Math.max(0.0F, Math.min(1.0F, value));
        return t * t * (3.0F - 2.0F * t);
    }

}
