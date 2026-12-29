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

import static com.bich.shenron.client.renderer.CinematicRenderPipeline.COVENANT_SILVER;
import static com.bich.shenron.client.renderer.ShenronVfxGeometry.*;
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
        if (!CinematicRenderPipeline.translucent(event)) return;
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
        var stack = new PoseStack();
        stack.mulPose(event.getModelViewMatrix());
        stack.translate(CENTER.x - camera.x, CENTER.y - camera.y, CENTER.z - camera.z);
        stack.scale(SCALE, SCALE, SCALE);
        effects(mc.renderBuffers().bufferSource(), stack, origin.subtract(CENTER).scale(1 / SCALE), level.getGameTime() + partial,
                AltarSigilResonance.flow(partial), AltarSigilResonance.flash(partial), intensity, 0, 0,
                false, AltarSigilResonance.reduced());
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
            effects(buffers, stack, null, now, flow, flash, intensity, charge, shatter, true, AltarSigilResonance.reduced());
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

    private static void effects(MultiBufferSource buffers, PoseStack stack, Vec3 origin,
                                double now, double flow, double flash, double intensity, double charge, double shatter,
                                boolean showAltar, boolean reduced) {
        if (intensity <= .002 && charge == 0 && shatter == 0) return;
        var out = buffers.getBuffer(COVENANT_SILVER);
        if (intensity > .002) resonance(out, stack, origin, flow, flash, intensity, showAltar, reduced);
        if (charge > 0 || shatter > 0) {
            int budget = reduced ? 7 : 15;
            double energy = shatter > 0 ? 1 - shatter : charge;
            stack.pushPose();
            stack.translate(0, .16, 0);
            ring(out, stack, 1.45 + shatter * 5.75, .035 + .025 * energy, reduced ? 24 : 36, now * .076,
                    color(energy * .78, PALE));
            if (shatter > 0)
                ring(out, stack, 1 + shatter * 4.62, .043, reduced ? 20 : 32, -now * .041, color(energy * .65, VIOLET));
            stack.popPose();
            Vec3 sink = shatter > 0 ? new Vec3(0, .90, 0) : SOCKET;
            for (int i = 0; i < budget; i++) {
                double p = (now * .078 + i * .618034) % 1;
                double a = i * 2.39996 - now * .14 + p * 2.35;
                double r = (1.30 + i % 4 * .36) * (1 - p);
                Vec3 mote = new Vec3(Math.cos(a) * r, sink.y + (1 - p) * Math.sin(i * .8 + p), Math.sin(a) * r);
                line(out, stack, mote, mote.lerp(sink, .18), .022 + .019 * energy,
                        color(energy * .75 * Math.sin(Math.PI * p), i % 3 == 0 ? PALE : VIOLET));
            }
            if (shatter > .13) {
                double fractureFlash = Math.sin(Math.PI * shatter);
                for (int i = 0; i < 5; i++) {
                    double a = i * Math.TAU / 5;
                    Vec3 p = new Vec3(.28 * Math.cos(a), .9, .28 * Math.sin(a));
                    line(out, stack, p, p.add(0, 1.9 + shatter * 7, 0), .085 + .073 * fractureFlash,
                            color(fractureFlash * (i == 0 ? .83 : .32), i == 0 ? PALE : VIOLET));
                }
            }
        }
        if (buffers instanceof MultiBufferSource.BufferSource immediate) immediate.endBatch(COVENANT_SILVER);
    }

    private static void resonance(VertexConsumer out, PoseStack stack, Vec3 origin, double flow, double flash,
                                  double intensity, boolean showAltar, boolean reduced) {
        int tint = energyTint(intensity);
        double power = intensity * (.75 + .25 * flash);
        if (origin != null) {
            Vec3 side = SOCKET.subtract(origin).cross(new Vec3(0, 1, 0)).normalize();
            int limit = reduced ? 6 : 16;
            for (int i = 0; i < limit; i++) {
                double weight = Math.clamp(2 + intensity * (limit - 2) - i, 0, 1);
                if (weight == 0) break;
                boolean returning = (i & 1) != 0;
                double f = (flow * (.027 + (i % 3) * .003) + i * .618034) % 1;
                double p = returning ? 1 - f : f;
                double length = (returning ? -.017 : .017) * (1 + intensity);
                Vec3 head = linkPoint(origin, side, p, flow, i);
                Vec3 tail = linkPoint(origin, side, Math.clamp(p + length, 0, 1), flow, i);
                double width = (.010 + intensity * .017) * (.26 + .74 * Math.sin(Math.PI * p));
                line(out, stack, head, tail, width,
                        color(power * weight * Math.sin(Math.PI * f) * .83, returning ? PALE : tint));
            }
            if (intensity >= .6) {
                double lightning = Math.clamp((intensity - .6) / .25, 0, 1) * power;
                double arcLength = Math.min(.10, 1.45 / Math.max(1, origin.distanceTo(SOCKET)));
                for (int i = 0; i < (reduced ? 1 : 2); ++i) {
                    double f = (flow * .035 + i * .53) % 1;
                    Vec3 point = linkPoint(origin, side, f, flow, 3 + i);
                    Vec3 end = linkPoint(origin, side, Math.min(1, f + arcLength), flow, 4 + i);
                    double opacity = lightning * Math.pow(Math.sin(Math.PI * f), 3);
                    boundedBolt(out, stack, point, end, 598L + i, reduced ? 3 : 5, .014, .13, color(opacity, PALE));
                    if (!reduced && i == 0)
                        boundedBolt(out, stack, point.lerp(end, .45), point.lerp(end, .7).add(side.scale(.48)).add(0, .28, 0),
                                967L, 3, .012, .10, color(opacity * .66, tint));
                }
            }
        }
        if (!showAltar) return;
        int segments = reduced ? 14 : 32;
        stack.pushPose();
        stack.translate(0, .16, 0);
        ring(out, stack, 1.67, .022 + intensity * .025, segments, flow * .075, color(power * .53, tint));
        double wave = flow * .038 % 1;
        ring(out, stack, .78 + 2.45 * wave, .025, segments, -flow * .041,
                color(power * .56 * Math.sin(wave * Math.PI), PALE));
        if (!reduced) {
            stack.translate(0, 1.08, 0);
            ring(out, stack, .62 + .11 * flash, .021, 24, flow * .13, color(power * intensity * .50, PALE));
        }
        stack.popPose();
        int limit = reduced ? 3 : 8;
        for (int i = 0; i < limit; i++) {
            double weight = Math.clamp(1 + intensity * (limit - 1) - i, 0, 1);
            if (weight == 0) break;
            double p = (flow * .055 + i * .618034) % 1;
            double a = i * 2.39996 + flow * .095 + p * 1.75;
            double radius = .42 + 2.2 * (1 - p);
            Vec3 mote = new Vec3(Math.cos(a) * radius, .18 + p * p * .95, Math.sin(a) * radius);
            Vec3 tip = new Vec3(Math.cos(a + .14) * radius * .91, mote.y + .08, Math.sin(a + .14) * radius * .91);
            line(out, stack, mote, tip, .015 + intensity * .021,
                    color(power * weight * Math.sin(Math.PI * p), i % 3 == 0 ? PALE : tint));
        }
    }

    private static Vec3 linkPoint(Vec3 origin, Vec3 side, double f, double flow, int lane) {
        double envelope = Math.sin(Math.PI * f);
        double ripple = Math.sin(f * 9 - flow * .11 + lane * 2.39996);
        return origin.lerp(SOCKET, f).add(side.scale(ripple * envelope * .39))
                .add(0, (.67 + ripple * .16) * envelope, 0);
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
        @Override public ResourceLocation getModelResource(ShenronSummoningCageEntity cage) { return GEOMETRY; }
        @Override public ResourceLocation getAnimationResource(ShenronSummoningCageEntity cage) { return ANIMATIONS; }
        @Override public ResourceLocation getTextureResource(ShenronSummoningCageEntity cage) { return TEXTURE; }
    }
}
