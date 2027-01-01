package com.bich.shenron.client.renderer;

import com.bich.shenron.ShenronMod;
import com.bich.shenron.client.event.AltarSigilResonance;
import com.bich.shenron.entity.ShenronSummoningCageEntity;
import com.bich.shenron.registry.ModItems;
import com.bich.shenron.world.altar.AltarEncounter;
import com.bich.shenron.world.altar.AltarSigil;
import com.bich.shenron.world.altar.CovenantTimeline;
import com.bich.shenron.world.altar.ShatteredVoidSigilItem;
import com.bich.shenron.world.altar.SummoningCageGeometry;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import software.bernie.geckolib.animatable.client.GeoRenderProvider;
import software.bernie.geckolib.animation.Animation;
import software.bernie.geckolib.animation.keyframe.AnimationPoint;
import software.bernie.geckolib.animation.keyframe.BoneAnimation;
import software.bernie.geckolib.animation.keyframe.Keyframe;
import software.bernie.geckolib.animation.keyframe.KeyframeStack;
import software.bernie.geckolib.cache.GeckoLibCache;
import software.bernie.geckolib.cache.object.GeoBone;
import software.bernie.geckolib.loading.math.MathValue;
import software.bernie.geckolib.model.GeoModel;
import software.bernie.geckolib.renderer.GeoEntityRenderer;
import software.bernie.geckolib.util.RenderUtil;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import com.bich.shenron.client.renderer.SkillMeshes.*;
import static com.bich.shenron.client.renderer.ShenronVfxGeometry.color;
import static com.bich.shenron.world.altar.AltarSigilPacket.Stage.*;

/** Samples the existing altar clips on the tracked cage and keeps the hand link in world space. */
@EventBusSubscriber(modid = ShenronMod.MODID, value = Dist.CLIENT)
public final class AltarSigilRenderer extends GeoEntityRenderer<ShenronSummoningCageEntity> {
    private static final Vec3 CENTER = AltarEncounter.anchor();
    private static final ResourceLocation GEOMETRY = asset("geo/block/shattered_void_altar.geo.json");
    private static final ResourceLocation ANIMATIONS = asset("animations/block/shattered_void_altar.animation.json");
    private static final ResourceLocation TEXTURE = asset("textures/block/shattered_void_altar.png");
    private static final RenderType BODY = RenderType.entityCutoutNoCull(TEXTURE);
    private static final RenderType GLOW = RenderType.entityTranslucentEmissive(asset("textures/block/shattered_void_altar_glowmask.png"), false);
    private static final Vec3 SOCKET = new Vec3(0, 1.97, 0);
    static final int VIOLET = 0xA765FF, PALE = 0xE9C5FF;
    private static final RenderType[] PASSES = {BODY, GLOW};
    private static final Map<Animation, Map<String, BoneAnimation>> TRACKS = new java.util.WeakHashMap<>();
    private static final float SCALE = ShenronSummoningCageEntity.MODEL_SCALE;

    public AltarSigilRenderer(EntityRendererProvider.Context context) {
        super(context, new CageModel());
    }

    // The link can cross the frustum with the machine itself out of view.
    @SubscribeEvent
    public static void renderLink(RenderLevelStageEvent event) {
        if (!SkillMeshes.frame(event)) return;
        var mc = Minecraft.getInstance();
        var level = mc.level;
        if (!AltarSigilResonance.available(level)) return;
        float partial = event.getPartialTick().getGameTimeDeltaPartialTick(false);
        double intensity = AltarSigilResonance.strength(partial);
        if (intensity <= .002) return;
        var cage = ShenronSummoningCageEntity.atAltar(level);
        if (cage == null || !cage.visibleMachine()) return;
        Vec3 origin = AltarSigilResonance.origin(event, partial);
        if (origin == null || !event.getFrustum().isVisible(new AABB(CENTER.add(SOCKET.scale(SCALE)), origin).inflate(2)))
            return;
        Vec3 camera = event.getCamera().getPosition();
        var model = GeckoLibCache.getBakedModels().get(GEOMETRY);
        if (model == null || !cage.shouldRenderAtSqrDistance(camera.distanceToSqr(CENTER))) return;
        var socket = CENTER.add(SOCKET.scale(SCALE));
        SkillMeshes.beam(Asset.ABSORPTION_FLOW, new Key(cage.getUUID(), 0, 1), origin, socket,
                .07 + .09 * AltarSigilResonance.flow(partial), intensity, level.getGameTime() + partial, Priority.CUE);
    }

    @Override
    public void render(ShenronSummoningCageEntity cage, float yaw, float partial, PoseStack stack,
                       MultiBufferSource buffers, int light) {
        if (!cage.visibleMachine()) return;
        var level = cage.level();
        var stage = cage.stage();
        var model = GeckoLibCache.getBakedModels().get(GEOMETRY);
        var animations = GeckoLibCache.getBakedAnimations().get(ANIMATIONS);
        if (model == null || animations == null) return;
        double intensity = cage.installed() && AltarSigilResonance.available(Minecraft.getInstance().level)
                ? AltarSigilResonance.strength(partial) : 0;

        double now = level.getGameTime() + partial;
        double age = cage.stageStart() < 0 ? 0 : Math.max(0, now - cage.stageStart());
        double charge = stage == CHARGING ? Math.min(1, age / CovenantTimeline.CHANNEL) : 0;
        double shatter = stage == SHATTERING ? Math.min(1, age / AltarSigil.SHATTER_TICKS) : 0;
        String clip = switch (stage) {
            case DORMANT -> "idle";
            case INSERTED -> "inserted";
            case CHARGING -> "charging";
            case SHATTERING -> "shattering";
            case SUMMONING -> "reset";
        };
        Animation animation = animations.getAnimation("animation.shattered_void_altar." + clip);
        if (animation == null) return;
        double animationAge = switch (stage) {
            case DORMANT -> now % animation.length();
            case CHARGING -> charge * animation.length();
            default -> age;
        };
        animationAge = Math.clamp(animationAge, 0, animation.length());
        Map<String, BoneAnimation> tracks = tracks(animation);
        double flow = AltarSigilResonance.flow(partial);
        double flash = AltarSigilResonance.flash(partial);
        Animation resonating = intensity > 0 ? animations.getAnimation("animation.shattered_void_altar.resonating") : null;
        PoseBlend pose = new PoseBlend(tracks, animationAge, resonating == null ? Map.of() : tracks(resonating),
                resonating == null ? 0 : resonating.length() * (.65 + .35 * Math.sin(flow * .085)), intensity);
        var structure = cage.structure(partial);
        stack.pushPose();
        try {
            stack.mulPose(Axis.YP.rotationDegrees(-cage.getYRot()));
            stack.scale(SCALE, SCALE, SCALE);
            for (var pass : PASSES) {
                var out = buffers.getBuffer(pass);
                for (var root : model.topLevelBones())
                    bone(stack, root, pose, structure, out, pass == GLOW, charge, shatter, now, flash);
            }
            if (stage != DORMANT) {
                var item = (ShatteredVoidSigilItem) ModItems.SHATTERED_VOID_SIGIL.get();
                var socket = model.getBone("sigil_socket").orElse(null);
                if (socket != null && GeoRenderProvider.of(item).getGeoItemRenderer() instanceof ShatteredVoidSigilRenderer renderer) {
                    stack.pushPose();
                    try {
                        attach(stack, socket, tracks, animationAge);
                        stack.translate(0, .045 * Math.sin(now * .17), 0);
                        stack.mulPose(Axis.YP.rotationDegrees((float) (now * 1.7 + charge * charge * 360 + shatter * 330)));
                        stack.scale(.5F, .5F, .5F);
                        renderer.renderSocket(stack, buffers, Math.max(0, (charge - .25) / .75), shatter, now);
                    } finally {
                        stack.popPose();
                    }
                }
            }
            var socket = CENTER.add(SOCKET.scale(SCALE));
            SkillMeshes.ground(Asset.SUMMON_SEAL, new Key(cage.getUUID(), 0, 2), CENTER.add(0, .04, 0),
                    SCALE * (2 + flow), SCALE * (2 + flow), intensity + charge, now, Priority.CUE);
            SkillMeshes.model(Asset.SUMMON_MOTES, new Key(cage.getUUID(), 0, 3), socket, SkillMeshes.FORWARD,
                    SCALE, SCALE, SCALE, intensity * .5 + charge + flash, now, Priority.DECORATION);
            if (shatter > 0) {
                double reach = SCALE * (1 + 6 * shatter);
                SkillMeshes.ground(Asset.AWAKENING_SHOCK, new Key(cage.getUUID(), 0, 4), CENTER.add(0, .08, 0),
                        reach, reach, 1 - shatter, now, Priority.BODY);
            }
        } finally {
            stack.popPose();
        }
    }

    static double animationAge(Animation animation, double phase) {
        return animation == null || animation.length() <= 0 ? 0 : animation.length() * phase;
    }

    static Map<String, BoneAnimation> tracks(Animation animation) {
        if (animation == null) return Map.of();
        return TRACKS.computeIfAbsent(animation, a -> {
            var entries = new HashMap<String, BoneAnimation>();
            for (var track : a.boneAnimations()) entries.put(track.boneName(), track);
            return entries;
        });
    }

    record PoseBlend(Map<String, BoneAnimation> base, double age, Map<String, BoneAnimation> accent,
                     double accentAge, double amount) {
        void transform(PoseStack stack, GeoBone bone, boolean initialPose) {
            AltarSigilRenderer.transform(stack, bone, base.get(bone.getName()), age,
                    accent.get(bone.getName()), accentAge, amount, false, initialPose);
        }
    }

    private void bone(PoseStack stack, GeoBone bone,
                             PoseBlend pose, SummoningCageGeometry.Pose structure, VertexConsumer out, boolean emissive,
                             double charge, double shatter, double now, double flash) {
        stack.pushPose();
        String name = bone.getName();
        if (SummoningCageGeometry.structural(name)) {
            var motion = structure.motion(name);
            applyTransform(stack, bone, motion.offset(), motion.rotation(), null, false, false);
        } else {
            pose.transform(stack, bone, false);
        }
        double alpha = .57 + .12 * Math.sin(now * .17);
        int rgb = 0xFFFFFF;
        if (emissive) {
            boolean rune = name.startsWith("rune_");
            if (rune && (charge > 0 || shatter > 0)) {
                int number = name.charAt(name.length() - 1) - '0';
                alpha = shatter > 0 ? 1 - shatter * .64 : .10 + .90 * Math.clamp(charge * 9 - number + 1, 0, 1);
            } else if (pose.amount > 0 && (rune || name.equals("core") || name.startsWith("core_glow_"))) {
                double glow = pose.amount;
                if (rune) {
                    int number = name.charAt(name.length() - 1) - '0';
                    double wake = Math.clamp(glow * 8 - number + 1, 0, 1);
                    glow = wake * wake * (3 - 2 * wake);
                    alpha = Mth.lerp(pose.amount, alpha, .14);
                }
                alpha = Mth.lerp(glow, alpha, .82 + .18 * flash);
                rgb = mixRgb(glow, 0xFFFFFF, energyTint(pose.amount));
            }
        }
        renderCubesOfBone(stack, bone, out, emissive ? LightTexture.FULL_BRIGHT : LightTexture.pack(10, 10),
                OverlayTexture.NO_OVERLAY,
                color(emissive ? alpha : 1, rgb));
        for (var child : bone.getChildBones()) bone(stack, child, pose, structure, out, emissive, charge, shatter, now, flash);
        stack.popPose();
    }

    private static void attach(PoseStack stack, GeoBone bone, Map<String, BoneAnimation> tracks, double age) {
        if (bone.getParent() != null)
            transform(stack, bone.getParent(), tracks.get(bone.getParent().getName()), age, null, 0, 0, false, false);
        // sigil_attach and sigil_socket share the authored pivot. The locator ignores inherited scale.
        transform(stack, bone, tracks.get(bone.getName()), age, null, 0, 0, true, false);
    }

    private static void transform(PoseStack stack, GeoBone bone, BoneAnimation track, double age,
                                  BoneAnimation accent, double accentAge, double amount, boolean socket, boolean initial) {
        Vec3 offset = track == null ? Vec3.ZERO : sample(track.positionKeyFrames(), age, 0);
        Vec3 rotate = track == null ? Vec3.ZERO : sample(track.rotationKeyFrames(), age, 0);
        Vec3 scale = track == null || socket ? null : sample(track.scaleKeyFrames(), age, 1);
        if (accent != null) {
            offset = offset.lerp(sample(accent.positionKeyFrames(), accentAge, 0), amount);
            rotate = rotate.lerp(sample(accent.rotationKeyFrames(), accentAge, 0), amount);
            if (!socket) {
                Vec3 extra = sample(accent.scaleKeyFrames(), accentAge, 1);
                scale = scale == null ? new Vec3(1, 1, 1).lerp(extra, amount) : scale.lerp(extra, amount);
            }
        }
        applyTransform(stack, bone, offset, rotate, scale, socket, initial);
    }

    private static void applyTransform(PoseStack stack, GeoBone bone, Vec3 offset, Vec3 rotate, Vec3 scale,
                                       boolean socket, boolean initial) {
        var rest = initial ? bone.getInitialSnapshot() : null;
        float x = rest == null ? bone.getRotX() : rest.getRotX();
        float y = rest == null ? bone.getRotY() : rest.getRotY();
        float z = rest == null ? bone.getRotZ() : rest.getRotZ();
        if (offset != Vec3.ZERO) stack.translate(-offset.x / 16, offset.y / 16, offset.z / 16);
        RenderUtil.translateToPivotPoint(stack, bone);
        if (z + rotate.z != 0) stack.mulPose(Axis.ZP.rotation((float) (z + rotate.z)));
        if (y + rotate.y != 0) stack.mulPose(Axis.YP.rotation((float) (y + rotate.y)));
        if (x + rotate.x != 0) stack.mulPose(Axis.XP.rotation((float) (x + rotate.x)));
        if (!socket) {
            if (scale != null) stack.scale((float) scale.x, (float) scale.y, (float) scale.z);
            RenderUtil.translateAwayFromPivotPoint(stack, bone);
        }
    }

    static Vec3 sample(KeyframeStack<Keyframe<MathValue>> keys, double time, double fallback) {
        return new Vec3(sample(keys.xKeyframes(), time, fallback), sample(keys.yKeyframes(), time, fallback),
                sample(keys.zKeyframes(), time, fallback));
    }

    private static double sample(List<Keyframe<MathValue>> keys, double time, double fallback) {
        for (var key : keys) {
            if (time <= key.length()) {
                if (key.length() <= 0) return key.endValue().get();
                return software.bernie.geckolib.animation.EasingType.lerpWithOverride(
                        new AnimationPoint(key, time, key.length(), key.startValue().get(), key.endValue().get()), null);
            }
            time -= key.length();
        }
        return keys.isEmpty() ? fallback : keys.getLast().endValue().get();
    }

    static int energyTint(double strength) {
        return strength < .55 ? mixRgb(strength / .55, 0x7743B8, VIOLET)
                : mixRgb((strength - .55) / .45, VIOLET, 0xF6DDFF);
    }

    static int mixRgb(double amount, int a, int b) {
        int red = (int) Mth.lerp(amount, (a >> 16) & 255, (b >> 16) & 255);
        int green = (int) Mth.lerp(amount, (a >> 8) & 255, (b >> 8) & 255);
        int blue = (int) Mth.lerp(amount, a & 255, b & 255);
        return red << 16 | green << 8 | blue;
    }

    private static ResourceLocation asset(String path) {
        return ResourceLocation.fromNamespaceAndPath(ShenronMod.MODID, path);
    }

    private static final class CageModel extends GeoModel<ShenronSummoningCageEntity> {
        @Override @Deprecated public ResourceLocation getModelResource(ShenronSummoningCageEntity cage) { return GEOMETRY; }
        @Override public ResourceLocation getAnimationResource(ShenronSummoningCageEntity cage) { return ANIMATIONS; }
        @Override @Deprecated public ResourceLocation getTextureResource(ShenronSummoningCageEntity cage) { return TEXTURE; }
    }
}
