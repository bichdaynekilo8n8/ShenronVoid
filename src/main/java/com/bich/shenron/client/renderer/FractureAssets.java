package com.bich.shenron.client.renderer;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import software.bernie.geckolib.animatable.GeoAnimatable;
import software.bernie.geckolib.cache.GeckoLibCache;
import software.bernie.geckolib.cache.object.GeoBone;
import software.bernie.geckolib.model.GeoModel;
import software.bernie.geckolib.renderer.GeoObjectRenderer;


import static com.bich.shenron.client.renderer.ShenronVfxGeometry.color;

/** Render-only instances. Geometry and frame UVs are baked on resource reload by GeckoLib. */
final class FractureAssets {
    static final class Rig extends GeoModel<GeoAnimatable> {
        final ResourceLocation model, texture, animation;
        final String clip;
        final RenderType base, glow;
        Rig(String name) {
            boolean dragon = name.equals("better_ender_dragon");
            String folder = (dragon ? "entity/" : "fracture/") + name;
            String mod = dragon ? "betterenderdragon" : "shenronvoid";
            // The disaster uses its original silhouette and 40-tick cycle independently of the boss.
            String rig = dragon ? "entity/dragon_afterimage" : folder;
            model = ResourceLocation.fromNamespaceAndPath(mod, "geo/" + rig + ".geo.json");
            texture = ResourceLocation.fromNamespaceAndPath(mod, "textures/" + folder + ".png");
            animation = ResourceLocation.fromNamespaceAndPath(mod, "animations/" + rig + ".animation.json");
            clip = dragon ? "animation.better_ender_dragon.fly" : "animation.fracture." + name;
            base = material(name,texture,false);
            glow = material(name + "_glow",ResourceLocation.fromNamespaceAndPath(mod,"textures/" + folder + "_glowmask.png"),true);
        }
        @Override @Deprecated public ResourceLocation getModelResource(GeoAnimatable v) { return model; }
        @Override @Deprecated public ResourceLocation getTextureResource(GeoAnimatable v) { return texture; }
        @Override public ResourceLocation getAnimationResource(GeoAnimatable v) { return animation; }
    }

    static final Rig SHADE = new Rig("shade"), SOUL = new Rig("soul"), WATCHER = new Rig("watcher"),
            DRAGON = new Rig("better_ender_dragon"), WHISPER = new Rig("whisper");
    private static final GeoObjectRenderer<GeoAnimatable> RENDERER = new GeoObjectRenderer<>(SHADE);
    private static final Quaternionf ROTATION = new Quaternionf();

    private static RenderType material(String key, ResourceLocation texture, boolean glow) {
        return CinematicRenderPipeline.mesh("fracture_" + key,texture, VertexFormat.Mode.QUADS,glow,false);
    }

    private FractureAssets() {}

    static void flush() { CinematicMaterials.SHEETS.endBatch(); }

    static void apparition(PoseStack p, Rig rig, Vec3 center, double scale, double yaw, double bank, double age,
                           double alpha, int rgb, double glow, int packed, String action, double progress) {
        if (alpha < .006 || scale < .001) return;
        var model = GeckoLibCache.getBakedModels().get(rig.model);
        if (model == null) return;
        var clips = GeckoLibCache.getBakedAnimations().get(rig.animation);
        var clip = clips == null ? null : clips.getAnimation(rig.clip);
        var motionClip = clips == null || action.isEmpty() ? null : clips.getAnimation(rig.clip + "." + action);
        double sample = motionClip == null ? 0 : Math.clamp(progress, 0, .999) * motionClip.length();
        var motion = new AltarSigilRenderer.PoseBlend(AltarSigilRenderer.tracks(clip),
                clip == null ? 0 : age % clip.length(),AltarSigilRenderer.tracks(motionClip), sample,
                motionClip == null ? 0 : Math.min(1, Math.sin(progress * Math.PI) * 2.4));
        p.pushPose();
        try {
            p.translate(center.x,center.y,center.z);
            p.mulPose(ROTATION.rotationY((float)yaw).rotateZ((float)bank));
            p.scale((float)scale,(float)scale,(float)scale);
            var base = CinematicMaterials.SHEETS.getBuffer(rig.base);
            for (var root : model.topLevelBones()) bone(p,root,motion,base,packed,color(alpha,rgb));
            if (glow * alpha > .005) {
                var lit = CinematicMaterials.SHEETS.getBuffer(rig.glow);
                for (var root : model.topLevelBones()) bone(p,root,motion,lit,CinematicMaterials.emissiveLight(),
                        color(alpha * glow * CinematicMaterials.emission(), rig == SHADE ? 0xff4767 : rig == SOUL ? 0x9ce6e8 : 0xffffff));
            }
        } finally { p.popPose(); }
    }

    private static void bone(PoseStack p, GeoBone bone, AltarSigilRenderer.PoseBlend motion, VertexConsumer out,
                             int packed, int color) {
        p.pushPose();
        try {
            motion.transform(p,bone,true);
            RENDERER.renderCubesOfBone(p,bone,out,packed,OverlayTexture.NO_OVERLAY,color);
            for (var child : bone.getChildBones()) bone(p,child,motion,out,packed,color);
        } finally { p.popPose(); }
    }
}
