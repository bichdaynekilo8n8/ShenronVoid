package com.bich.shenron.client.model;

import com.bich.shenron.entity.ShenronBossEntity;
import net.minecraft.resources.ResourceLocation;
import software.bernie.geckolib.animation.AnimationState;
import software.bernie.geckolib.model.GeoModel;

import java.util.Locale;

/**
 * Void Armor Geometry & flowing UV-atlas for GeckoLib 4.x.
 *
 * Does not alter AI, damage, Shield regeneration or GeckoLib controllers.
 * Geometry is in Blockbench-compatible shenron_phase1/phase2.geo.json.
 * This uses a 24-frame full-texture loop rather than a custom GLSL program:
 * it works alongside AutoGlowingGeoLayer on GeckoLib 4.8.4.
 */
public class ShenronGeoModel extends GeoModel<ShenronBossEntity> {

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
        return entity.isPhase2() ? MODEL_PHASE2 : MODEL_PHASE1;
    }

    @Override
    public ResourceLocation getTextureResource(ShenronBossEntity entity) {
        if (!entity.hasShield()) {
            return BROKEN;
        }

        int index = Math.floorMod(entity.tickCount, FLOW_FRAMES);
        return entity.getShieldRatio() <= CRACK_THRESHOLD
                ? CRACK_FRAMES[index]
                : SHIELD_FRAMES[index];
    }

    @Override
    public ResourceLocation getAnimationResource(ShenronBossEntity entity) {
        return ANIMATIONS;
    }

    @Override
    public void setCustomAnimations(ShenronBossEntity entity, long instanceId,
                                    AnimationState<ShenronBossEntity> animationState) {
        super.setCustomAnimations(entity, instanceId, animationState);

        // Shield amount is entity data synced to the client by Day14-17.
        boolean visible = entity.hasShield();
        for (String name : ARMOR_BONES) {
            var bone = getAnimationProcessor().getBone(name);
            if (bone != null) {
                bone.setHidden(!visible);
            }
        }

        float partial = (float) animationState.getPartialTick();
        float tick = entity.tickCount + partial;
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

        // Layered controllers may momentarily combine two poses. A soft
        // anatomical limit keeps the model upright without the visible snap
        // caused by a hard clamp at the end of an animation frame.
        // Awakening is a hand-authored full-body cinematic pose. Its values are
        // already anatomically bounded; clamping it here flattened the kneel,
        // shoulder spread and roar into a stiff robot-like motion.
        if (!entity.isAwakening()) stabilizeHumanoidRig();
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
