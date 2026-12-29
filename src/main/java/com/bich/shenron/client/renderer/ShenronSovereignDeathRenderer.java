package com.bich.shenron.client.renderer;

import com.bich.shenron.client.model.ShenronGeoModel;
import com.bich.shenron.client.animation.ShenronSovereignDeathPose;
import com.bich.shenron.client.model.ShenronGiantSwordGeoModel;
import com.bich.shenron.entity.ShenronBossEntity;
import com.bich.shenron.entity.ShenronGiantSwordEntity;
import com.bich.shenron.world.altar.AltarEncounter;
import com.bich.shenron.world.altar.ArenaBoundary;
import com.bich.shenron.world.altar.ShenronMusicPacket.DeathScene;
import com.bich.shenron.ShenronMod;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import software.bernie.geckolib.cache.GeckoLibCache;
import software.bernie.geckolib.cache.object.GeoBone;
import software.bernie.geckolib.renderer.GeoObjectRenderer;
import software.bernie.geckolib.util.RenderUtil;

import java.util.HashMap;
import java.util.Map;

import static com.bich.shenron.entity.ShenronDeathCinematic.*;

/** Renders the existing GeckoLib sword and skeletal memories in the death scene. */
public final class ShenronSovereignDeathRenderer {
    private static final GeoObjectRenderer<ShenronBossEntity> MODELS = new GeoObjectRenderer<>(new ShenronGeoModel());
    private static final GeoObjectRenderer<ShenronGiantSwordEntity> BLADE = new GeoObjectRenderer<>(new ShenronGiantSwordGeoModel());
    private static final RenderType BLADE_BODY = RenderType.entityTranslucent(ShenronGiantSwordGeoModel.TEXTURE);
    private static final RenderType BLADE_MASK = RenderType.entityTranslucentEmissive(
            id("textures/vfx/cinematic/death/sword_mask.png"), false);
    private static final Echo[] MEMORIES = {
            echo("shenron_phase1", "shenron_void_shield_00", 0xBDD1FF, 1.18F),
            echo("shenron_day19_phase2", "shenron_void_cracked_00", 0xCAADFF, 1.24F),
            echo("shenron_day19_phase2", "shenron_void_shield_10", 0x96EDCC, 1.28F),
            echo("lindver", "lindver", 0xD4ACFF, .84F),
            echo("shenron_sovereign", "shenron_sovereign", 0xD9D3FF, 1.24F)
    };
    private static final Map<Integer, Double> EXTENTS = new HashMap<>();
    private record Echo(ResourceLocation mesh, RenderType body, RenderType rim, int tint, float scale) {}
    record Memory(Vec3 feet, float alpha, float scale, float age, int index) {}
    record Sword(Vec3 hilt, Vec3 edge, Vec3 tip, float alpha, Quaternionf rotation, Vector3f scale) {}

    private ShenronSovereignDeathRenderer() {}

    public static boolean active(ShenronBossEntity boss) {
        return !boss.isShadowClone() && !boss.isPhase5Mirror() && (boss.isDeathCharging() || boss.isDeathCinematic());
    }

    public static double radius(int layout) {
        var boundary = ArenaBoundary.forLayout(layout);
        if (boundary == null) return 29;
        return EXTENTS.computeIfAbsent(layout, ignored -> {
            var center = AltarEncounter.anchor();
            var max = new double[1];
            boundary.forEachRow((z, left, right) -> {
                double x = Math.max(Math.abs(left - center.x), Math.abs(right + 1 - center.x));
                double depth = Math.max(Math.abs(z - center.z), Math.abs(z + 1 - center.z));
                max[0] = Math.max(max[0], Math.hypot(x, depth));
            });
            return max[0];
        });
    }

    static Vec3 bindCore(Vec3 feet, float yaw, float age) {
        var geo = GeckoLibCache.getBakedModels().get(MEMORIES[4].mesh);
        var core = geo == null ? null : geo.getBone("sovereign_core").orElse(null);
        if (core == null) return null;
        var pose = new PoseStack();
        pose.mulPose(Axis.YP.rotationDegrees(180 - yaw));
        pose.scale(1.2F, 1.2F, 1.2F);
        bindPose(pose, core, age);
        RenderUtil.translateToPivotPoint(pose, core);
        return feet.add(new Vec3(pose.last().pose().getTranslation(new Vector3f())));
    }

    private static void bindPose(PoseStack pose, GeoBone bone, float age) {
        if (bone.getParent() != null) bindPose(pose, bone.getParent(), age);
        var rest = bone.getInitialSnapshot();
        if (rest != null) pose.translate(-rest.getOffsetX()/16, rest.getOffsetY()/16, rest.getOffsetZ()/16);
        float pitch = switch (bone.getName()) {
            case "root" -> {
                pose.translate(0, ShenronSovereignDeathPose.sample(age, 0) / 16,
                        ShenronSovereignDeathPose.sample(age, 1) / 16);
                yield ShenronSovereignDeathPose.sample(age, 2);
            }
            case "pelvis" -> ShenronSovereignDeathPose.sample(age, 3);
            case "body" -> ShenronSovereignDeathPose.sample(age, 4);
            case "chest" -> ShenronSovereignDeathPose.sample(age, 5);
            default -> 0;
        };
        RenderUtil.translateToPivotPoint(pose, bone);
        pose.mulPose(Axis.XP.rotationDegrees(pitch));
        RenderUtil.translateAwayFromPivotPoint(pose, bone);
    }

    static Memory memory(int index, Vec3 core, float tick) {
        float age = tick - ECHOES - index * 18;
        if (age <= 0 || age >= 45) return null;
        float pull = smooth(age, 21, 43);
        float opacity = .78F * smooth(age, 0, 8) * (1 - smooth(age, 23, 45));
        double angle = index * Math.TAU / MEMORIES.length + .57 + .21 * pull;
        double radius = 5.4 * (1 - pull);
        Vec3 at = core.add(Math.cos(angle) * radius, -1.55 + .47 * Math.sin(age * .064) + 1.26 * pull,
                Math.sin(angle) * radius);
        return new Memory(at, opacity, MEMORIES[index].scale * (1 - .55F * pull), age, index);
    }

    static void drawMemory(PoseStack pose, MultiBufferSource.BufferSource buffers, Memory memory, Vec3 core, Vec3 camera) {
        Vec3 to = core.subtract(memory.feet);
        float yaw = (float) Math.toDegrees(Math.atan2(-to.x, to.z));
        drawEcho(pose, buffers, MEMORIES[memory.index], memory.feet, camera, yaw,
                memory.scale, memory.alpha, memory.index, memory.age);
    }

    static void drawDeparture(PoseStack pose, MultiBufferSource.BufferSource buffers, DeathScene scene, Vec3 camera, float age) {
        if (scene.departure() == null || age >= RECALL_DEPART) return;
        float opacity = 1 - smooth(age, 2, RECALL_DEPART);
        Vec3 at = scene.departure().add(0, -.34 * smooth(age, 1, RECALL_DEPART), 0);
        drawEcho(pose, buffers, MEMORIES[4], at, camera, scene.departureYaw(), 1.2F, opacity, 5, age);
    }

    private static void drawEcho(PoseStack pose, MultiBufferSource.BufferSource buffers, Echo echo, Vec3 at,
                                 Vec3 camera, float yaw, float scale, float opacity, int gesture, float age) {
        var model = GeckoLibCache.getBakedModels().get(echo.mesh);
        if (model == null || opacity <= .008F) return;
        pose.pushPose();
        try {
            pose.translate(at.x - camera.x, at.y - camera.y, at.z - camera.z);
            pose.mulPose(Axis.YP.rotationDegrees(180 - yaw));
            pose.scale(scale, scale, scale);
            var out = buffers.getBuffer(echo.body);
            for (GeoBone root : model.topLevelBones())
                memoryBone(pose, out, root, color(opacity, echo.tint), gesture, age);
            buffers.endBatch(echo.body);
            if (gesture < 5 && !CinematicMaterials.reduced()) {
                var rim = buffers.getBuffer(echo.rim);
                // The second pose uses the source model UVs and a restrained translucent edge pass.
                pose.scale(1.007F, 1.005F, 1.007F);
                for (GeoBone root : model.topLevelBones())
                    memoryBone(pose, rim, root, color(opacity * .13F, 0xA8D9FF), gesture, age);
                buffers.endBatch(echo.rim);
            }
        } finally {
            pose.popPose();
        }
    }

    private static void memoryBone(PoseStack pose, VertexConsumer out, GeoBone bone, int tint, int gesture, float age) {
        String name = bone.getName();
        if (name.equals("death_soul_orb") || name.startsWith("void_armor_orbit")) return;
        var rest = bone.getInitialSnapshot();
        pose.pushPose();
        try {
            if (rest != null) pose.translate(-rest.getOffsetX() / 16, rest.getOffsetY() / 16, rest.getOffsetZ() / 16);
            RenderUtil.translateToPivotPoint(pose, bone);
            pose.mulPose(Axis.ZP.rotation(rest == null ? 0 : rest.getRotZ()));
            pose.mulPose(Axis.YP.rotation(rest == null ? 0 : rest.getRotY()));
            pose.mulPose(Axis.XP.rotation(rest == null ? 0 : rest.getRotX()));
            float bow = smooth(age, 4, 24);
            float breathe = (float) Math.sin(age * .15 + gesture) * 2;
            switch (name) {
                case "root" -> pose.mulPose(Axis.ZP.rotationDegrees(gesture == 5 ? bow * 18 : breathe));
                case "head" -> pose.mulPose(Axis.XP.rotationDegrees((gesture == 4 ? -18 : 18) * bow + breathe));
                case "chest", "body" -> pose.mulPose(Axis.XP.rotationDegrees((gesture == 5 ? 33 : 8) * bow));
                case "right_arm", "right_upper_arm" -> {
                    pose.mulPose(Axis.XP.rotationDegrees((gesture == 1 ? -59 : -26) * bow));
                    pose.mulPose(Axis.ZP.rotationDegrees(-11 - 15 * bow));
                }
                case "left_arm", "left_upper_arm" -> {
                    pose.mulPose(Axis.XP.rotationDegrees((gesture == 2 || gesture == 3 ? -53 : -12) * bow));
                    pose.mulPose(Axis.ZP.rotationDegrees(11 + 17 * bow));
                }
                case "right_elbow" -> pose.mulPose(Axis.XP.rotationDegrees(-35 * bow));
                case "left_elbow" -> pose.mulPose(Axis.XP.rotationDegrees(-26 * bow));
                case "right_leg", "left_leg" -> pose.mulPose(Axis.XP.rotationDegrees(gesture == 5 ? 18 * bow : 3 * breathe));
            }
            RenderUtil.translateAwayFromPivotPoint(pose, bone);
            for (var cube : bone.getCubes()) {
                pose.pushPose();
                try {
                    MODELS.renderCube(pose, cube, out, LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY, tint);
                } finally { pose.popPose(); }
            }
            for (var child : bone.getChildBones()) memoryBone(pose, out, child, tint, gesture, age);
        } finally { pose.popPose(); }
    }

    static Sword sword(Matrix4f grip, Vec3 core, float yaw, float age, double floor) {
        if (grip == null || age >= SWORD_BREAK + 7) return null;
        var rotation = grip.getUnnormalizedRotation(new Quaternionf()).normalize();
        var scale = grip.getScale(new Vector3f());
        Vec3 hilt = new Vec3(grip.getTranslation(new Vector3f()));
        var geo = BLADE.getGeoModel().getBakedModel(ShenronGiantSwordGeoModel.MODEL);
        var tipBone = geo.getBone("covenant_sword_tip").orElse(null);
        var edgeBone = geo.getBone("covenant_sword_edge").orElse(null);
        if (tipBone == null || edgeBone == null) return null;
        Vec3 forward = Vec3.directionFromRotation(0, yaw);
        float bladeLength = tipBone.getPivotY() / 16 * scale.y;
        var axis = rotation.transform(new Vector3f(0, 1, 0));
        float minimumY = (float) Math.clamp((floor + .05 - hilt.y) / bladeLength, -.98, .8);
        if (axis.y < minimumY) {
            var flat = new Vector3f(axis.x, 0, axis.z);
            if (flat.lengthSquared() < .005F) flat.set((float) forward.x, 0, (float) forward.z);
            flat.normalize((float) Math.sqrt(1 - minimumY * minimumY)).y = minimumY;
            rotation.premul(new Quaternionf().rotationTo(axis, flat));
        }
        float launch = smooth(age, SWORD_RELEASE, SWORD_BREAK);
        if (age >= SWORD_RELEASE) {
            hilt = hilt.lerp(core.add(forward.scale(5.1)).add(0, 2.25, 0), launch)
                    .add(0, .95 * Math.sin(launch * Math.PI), 0);
            rotation.rotateZ(launch * 2.35F).rotateX(launch * .67F);
            scale.mul(1 + launch * .47F);
        }
        Vec3 tip = bladePoint(tipBone, hilt, rotation, scale);
        Vec3 edge = bladePoint(edgeBone, hilt, rotation, scale);
        return new Sword(hilt, edge, tip,
                smooth(age, 3, 22) * (1 - smooth(age, SWORD_BREAK - 1, SWORD_BREAK + 7)), rotation, scale);
    }

    private static Vec3 bladePoint(GeoBone bone, Vec3 hilt, Quaternionf rotation, Vector3f scale) {
        var point = new Vector3f(bone.getPivotX() / 16, bone.getPivotY() / 16, bone.getPivotZ() / 16);
        return hilt.add(new Vec3(rotation.transform(point.mul(scale))));
    }

    static void drawSword(PoseStack pose, MultiBufferSource.BufferSource buffers, Sword sword, Vec3 camera,
                          float age, float partial, int light) {
        if (sword.alpha <= .008F) return;
        pose.pushPose();
        try {
            pose.translate(sword.hilt.x - camera.x, sword.hilt.y - camera.y, sword.hilt.z - camera.z);
            pose.mulPose(sword.rotation);
            pose.scale(sword.scale.x, sword.scale.y, sword.scale.z);
            drawSwordPass(pose, buffers, BLADE_BODY, partial, light, color(sword.alpha, 0xEAE5FA));
            drawSwordPass(pose, buffers, BLADE_MASK, partial, LightTexture.FULL_BRIGHT,
                    color(sword.alpha * smooth(age, SWORD + 9, SWORD_BREAK) * .88F, 0xD9D3FF));
        } finally { pose.popPose(); }
    }

    private static void drawSwordPass(PoseStack pose, MultiBufferSource.BufferSource buffers, RenderType type,
                                      float partial, int light, int color) {
        if ((color >>> 24) == 0) return;
        var vertices = buffers.getBuffer(type);
        for (var bone : BLADE.getGeoModel().getBakedModel(ShenronGiantSwordGeoModel.MODEL).topLevelBones())
            BLADE.renderRecursively(pose, null, bone, type, buffers, vertices, true, partial,
                    light, OverlayTexture.NO_OVERLAY, color);
        buffers.endBatch(type);
    }

    private static Echo echo(String mesh, String texture, int tint, float scale) {
        var skin = id("textures/entity/" + texture + ".png");
        return new Echo(id("geo/entity/" + mesh + ".geo.json"), RenderType.entityTranslucent(skin, false),
                RenderType.entityTranslucentEmissive(skin, false), tint, scale);
    }

    private static ResourceLocation id(String path) { return ResourceLocation.fromNamespaceAndPath(ShenronMod.MODID, path); }

    static int color(double alpha, int tint) {
        return (int) Math.round(Math.clamp(alpha, 0, 1) * 255) << 24 | tint;
    }
}
