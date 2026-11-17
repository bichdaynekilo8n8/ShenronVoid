package com.bich.shenron.client.model;

import com.bich.shenron.entity.ShenronBossEntity;
import net.minecraft.resources.ResourceLocation;
import software.bernie.geckolib.animation.AnimationState;
import software.bernie.geckolib.model.GeoModel;

import java.util.Locale;
import com.bich.shenron.combat.ShenronPhase5Rules;
import com.bich.shenron.client.animation.ShenronPhase5Pose;

/**
 * Void Armor Geometry & flowing UV-atlas for GeckoLib 4.x.
 *
 * Does not alter AI, damage, Shield regeneration or GeckoLib controllers.
 * Geometry is in Blockbench-compatible shenron_phase1/phase2.geo.json.
 * This uses a 24-frame full-texture loop rather than a custom GLSL program:
 * it works alongside AutoGlowingGeoLayer on GeckoLib 4.8.4.
 */
public class ShenronGeoModel extends GeoModel<ShenronBossEntity> {
    private final com.bich.shenron.client.animation.ShenronAwakeningGazePose awakeningGaze =
            new com.bich.shenron.client.animation.ShenronAwakeningGazePose();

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
    public ResourceLocation getModelResource(ShenronBossEntity entity) {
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
    public ResourceLocation getTextureResource(ShenronBossEntity entity) {
        if (entity.isDeathLanding() || entity.isDeathCinematic()) {
            // Original Shenron player skin, not any armor/flowing-shield atlas.
            return ORIGINAL_SKIN;
        }
        if (entity.isPhaseFiveAwakening() && entity.getPhaseFiveAwakeningTicks() < 100)
            return SOVEREIGN_FRACTURED;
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

    @Override
    public void handleAnimations(ShenronBossEntity entity, long instanceId,
                                 AnimationState<ShenronBossEntity> state, float partial) {
        awakeningGaze.restore();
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
        long generation=com.bich.shenron.client.renderer.layer.AbyssalAwakeningVfx.generation();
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
        }
    }

    @Override
    public void setCustomAnimations(ShenronBossEntity entity, long instanceId,
                                    AnimationState<ShenronBossEntity> animationState) {
        super.setCustomAnimations(entity, instanceId, animationState);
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

        // Layered controllers may momentarily combine two poses. A soft
        // anatomical limit keeps the usual movement upright.
        // Awakening is a hand-authored full-body cinematic pose. Its values are
        // already anatomically bounded; clamping it here flattened the kneel,
        // shoulder spread and roar into a stiff robot-like motion.
        var sword=com.bich.shenron.entity.ShenronGiantSwordEntity.findFor(entity);
        if (!entity.hasCinematicPose() && !entity.isDeathCinematic()
                && !entity.isDeathCharging() && sword==null) stabilizeHumanoidRig();
        if (entity.isDeathCharging()) applyDeathChargePose(entity, partial);
        if (entity.isDeathCinematic()) applyLyingDeathPose(entity, partial);
        if (entity.isPhaseFiveAwakening()) {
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
            poseRotation("right_arm",2.3F*lift,0,-.15F*lift);
            poseRotation("left_arm",2.3F*lift,0,.15F*lift);
            poseRotation("right_elbow",.3F*lift,0,0);
            poseRotation("left_elbow",.3F*lift,0,0);
        }
        double scytheAge=entity.scytheAge((float)animationState.getPartialTick());
        if(scytheAge>=0&&scytheAge<148&&!entity.isDeathCinematic()&&!entity.isDeathCharging()){
            com.bich.shenron.client.animation.ShenronSwordPoseApplier.apply(this,
                    com.bich.shenron.combat.ShenronScythe.poseTime(scytheAge),-4,1);
            var shoulder=getAnimationProcessor().getBone("right_shoulder");
            if(shoulder!=null)shoulder.setRotZ((float)com.bich.shenron.combat.ShenronScythe.roll(scytheAge));
        }
        if(sword!=null && !entity.isAwakening() && !entity.isDeathCinematic() && !entity.isDeathCharging())
            com.bich.shenron.client.animation.ShenronSwordPoseApplier.apply(this,
                    sword.poseTime((float)animationState.getPartialTick()),sword.floorPixels(),
                    sword.poseWeight((float)animationState.getPartialTick()));
    }

    private void applyAnnihilationPose(ShenronBossEntity entity, float partialTick) {
        float tick = entity.getAnnihilationChargeTicks() + partialTick;
        float lift = ShenronPhase5Rules.between(tick, 0.0F, 23.0F);
        float pressure = ShenronPhase5Rules.between(tick, 30.0F, 210.0F);
        float breathing = (float) Math.sin(tick * 0.085F) * 0.035F;
        poseRotation("right_shoulder", -0.16F * lift, 0.13F * lift, -0.22F * lift);
        poseRotation("right_arm", (-2.32F - breathing) * lift, -0.08F * lift, -0.18F * lift);
        poseRotation("right_elbow", -0.19F * lift, 0.0F, 0.0F);
        poseRotation("right_forearm", -0.15F * lift, 0.0F, -0.03F * lift);
        poseRotation("right_wrist", 0.28F * lift, 0.0F, 0.0F);
        poseRotation("right_hand", -0.08F * lift, 0.0F, 0.0F);
        poseRotation("left_shoulder", 0.10F * lift, 0.0F, 0.20F * lift);
        poseRotation("left_arm", (0.31F + breathing) * lift, 0.10F * lift, 0.18F * lift);
        poseRotation("chest", (-0.08F - 0.075F * pressure) * lift, 0.0F, 0.0F);
        poseRotation("head", (-0.20F - 0.16F * pressure) * lift, 0.0F, 0.0F);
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
        float backAngle = 0.20F + 0.18F * recoil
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

    private void stabilizeHumanoidRig() {
        clampBone("root", -3, 3, -5, 5, -3, 3);
        clampBone("pelvis", -12, 12, -18, 18, -10, 10);
        clampBone("waist", -12, 12, -45, 45, -12, 12);
        clampBone("body", -30, 30, -52, 52, -20, 20);
        clampBone("chest", -32, 24, -20, 20, -12, 12);
        clampBone("neck", -25, 25, -35, 35, -18, 18);
        clampBone("head", -45, 45, -60, 60, -25, 25);
        clampBone("jaw", 0, 40, -8, 8, -8, 8);

        clampBone("right_shoulder", -25, 25, -35, 35, -40, 40);
        clampBone("left_shoulder", -25, 25, -35, 35, -40, 40);
        clampBone("right_arm", -140, 75, -70, 70, -85, 85);
        clampBone("left_arm", -140, 75, -70, 70, -85, 85);
        clampBone("right_elbow", 0, 138, -10, 10, -10, 10);
        clampBone("left_elbow", 0, 138, -10, 10, -10, 10);
        clampBone("right_wrist", -45, 35, -25, 25, -25, 25);
        clampBone("left_wrist", -45, 35, -25, 25, -25, 25);

        clampBone("right_hip", -15, 15, -20, 20, -15, 15);
        clampBone("left_hip", -15, 15, -20, 20, -15, 15);
        clampBone("right_leg", -40, 45, -25, 25, -20, 20);
        clampBone("left_leg", -40, 45, -25, 25, -20, 20);
        clampBone("right_knee", 0, 95, -8, 8, -8, 8);
        clampBone("left_knee", 0, 95, -8, 8, -8, 8);
        clampBone("right_ankle", -45, 35, -15, 15, -15, 15);
        clampBone("left_ankle", -45, 35, -15, 15, -15, 15);
    }

    private void clampBone(String name,
                           float minX, float maxX,
                           float minY, float maxY,
                           float minZ, float maxZ) {
        var bone = getAnimationProcessor().getBone(name);
        if (bone == null) {
            return;
        }

        bone.setRotX(softLimit(bone.getRotX(), minX * DEG_TO_RAD, maxX * DEG_TO_RAD));
        bone.setRotY(softLimit(bone.getRotY(), minY * DEG_TO_RAD, maxY * DEG_TO_RAD));
        bone.setRotZ(softLimit(bone.getRotZ(), minZ * DEG_TO_RAD, maxZ * DEG_TO_RAD));
    }

    private static float softLimit(float value, float minimum, float maximum) {
        float limit = value < 0 ? -minimum : maximum;
        if (limit <= 0) return 0;
        float magnitude = Math.abs(value);
        float threshold = limit * 0.75F;
        if (magnitude <= threshold) return value;
        float excess = (magnitude - threshold) / (limit - threshold);
        float softened = threshold + (limit - threshold) * (float) Math.tanh(excess);
        return Math.copySign(softened, value);
    }
}
