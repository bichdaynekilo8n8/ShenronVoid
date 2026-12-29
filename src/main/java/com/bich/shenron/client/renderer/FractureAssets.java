package com.bich.shenron.client.renderer;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import software.bernie.geckolib.animatable.GeoAnimatable;
import software.bernie.geckolib.cache.GeckoLibCache;
import software.bernie.geckolib.cache.object.BakedGeoModel;
import software.bernie.geckolib.cache.object.GeoBone;
import software.bernie.geckolib.model.GeoModel;
import software.bernie.geckolib.renderer.GeoObjectRenderer;

import java.util.Map;

import static com.bich.shenron.client.renderer.ShenronVfxGeometry.color;

/** Render-only instances. Geometry and frame UVs are baked on resource reload by GeckoLib. */
final class FractureAssets {
    enum Film {
        CLOUD, MIST, FLASH, LIGHTNING, ECLIPSE, RAIN, SPLASH, FIRE, SMOKE, MOLTEN, PRESSURE, FISSURE,
        SCAR, LENS, CORE, ACCRETION, MOTE, NEBULA, WARNING, WISP, ASH, TRAIL, CURRENT, FLARE
    }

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
        @Override public ResourceLocation getModelResource(GeoAnimatable v) { return model; }
        @Override public ResourceLocation getTextureResource(GeoAnimatable v) { return texture; }
        @Override public ResourceLocation getAnimationResource(GeoAnimatable v) { return animation; }
    }

    static final Rig SHADE = new Rig("shade"), SOUL = new Rig("soul"), WATCHER = new Rig("watcher"),
            SHARD = new Rig("shard"), DRAGON = new Rig("better_ender_dragon"), WHISPER = new Rig("whisper");
    private static final ResourceLocation RELIEF = GuardianModels.id("geo/fracture/breach.geo.json");
    private static final ResourceLocation RELIQUARY = GuardianModels.id("geo/fracture/reliquary.geo.json");
    private static final RenderType STONE = material("reliquary",GuardianModels.id("textures/fracture/reliquary.png"),false);
    private static final RenderType VOID = material("breach",GuardianModels.id("textures/fracture/breach.png"),false);
    private static final GeoObjectRenderer<GeoAnimatable> RENDERER = new GeoObjectRenderer<>(SHADE);
    private static final ResourceLocation FRAMES = ResourceLocation.fromNamespaceAndPath("shenronvoid","geo/fracture/atmosphere.geo.json");
    private static final ResourceLocation ATLAS = ResourceLocation.fromNamespaceAndPath(
            "shenronvoid","textures/fracture/atmosphere.png");
    private static final RenderType SHEET = material("weather",ATLAS,true);
    private static final RenderType PACK_SHEET = material("weather_lit",ATLAS,false);
    private static final GeoBone[] CELLS = new GeoBone[Film.values().length * 8];
    private static final Quaternionf ROTATION = new Quaternionf();
    private static BakedGeoModel atlas;

    private static RenderType material(String key, ResourceLocation texture, boolean glow) {
        return CinematicRenderPipeline.mesh("fracture_" + key,texture, VertexFormat.Mode.QUADS,glow,false);
    }

    private FractureAssets() {}

    static void baked(PoseStack p,String name,double alpha,int rgb) {
        if (alpha<.005 || ShaderPackState.shadowPass()) return;
        boolean breach=name.equals("abyss") || name.equals("rim");
        var model=GeckoLibCache.getBakedModels().get(breach ? RELIEF : RELIQUARY);
        if(model==null) return;
        var cell=model.getBone(name).orElse(null);
        if(cell==null) return;
        int light = (breach ? CinematicMaterials.Profile.PORTAL : CinematicMaterials.Profile.SURFACE).light();
        RENDERER.renderCubesOfBone(p,cell,CinematicMaterials.SHEETS.getBuffer(breach ? VOID : STONE),
                light,OverlayTexture.NO_OVERLAY,color(Math.min(1,alpha),rgb));
    }

    static void piece(PoseStack p,String name,Vec3 at,double size,double yaw,double bank,double alpha,int rgb) {
        if(size<.001 || alpha<.005) return;
        p.pushPose();
        try {
            p.translate(at.x,at.y,at.z);
            p.mulPose(ROTATION.rotationY((float)yaw).rotateZ((float)bank));
            p.scale((float)size,(float)size,(float)size);
            baked(p,name,alpha,rgb);
        } finally {p.popPose();}
    }

    static void flush() { CinematicMaterials.SHEETS.endBatch(); }

    private static GeoBone lookup(Film film, double clock) {
        var baked = GeckoLibCache.getBakedModels().get(FRAMES);
        if (baked == null) return null;
        if (atlas != baked) {
            atlas = baked;
            for (int i=0; i<CELLS.length; i++) CELLS[i] = baked.getBone("frame_" + i).orElseThrow();
        }
        return CELLS[film.ordinal() * 8 + ((int)Math.floor(clock) & 7)];
    }

    // The vanilla emissive pass multiplies both RGB and alpha by terrain fog.
    // Limit this double attenuation to the distant part of the weather volume.
    static void weather(Runnable draw) {
        withFogRange(PhenomenonPresentation.range(), draw);
    }

    static void withFogRange(float range, Runnable draw) {
        if (ShaderPackState.active()) {
            draw.run();
            return;
        }
        float near = RenderSystem.getShaderFogStart(), far = RenderSystem.getShaderFogEnd();
        try {
            RenderSystem.setShaderFogEnd(Math.max(far,range));
            RenderSystem.setShaderFogStart(Math.max(near,range*.55f));
            draw.run();
            flush();
        } finally {
            RenderSystem.setShaderFogStart(near);
            RenderSystem.setShaderFogEnd(far);
        }
    }

    private static void frame(PoseStack pose, Film film, double clock, double width, double height, double alpha, int rgb) {
        if (alpha < .005 || width < .001 || height < .001) return;
        var cell = lookup(film,clock);
        if (cell == null) return;
        pose.scale((float)width,(float)height,1);
        // Several packs map the emissive entity pipeline to additive light. Use
        // translucent albedo and a bounded lightmap there to preserve black levels.
        boolean pack = ShaderPackState.active();
        int light = !pack ? LightTexture.FULL_BRIGHT : switch (film) {
            case CORE, CLOUD, MIST, SMOKE, RAIN, ASH -> LightTexture.pack(6,8);
            case ECLIPSE, NEBULA, LENS, WARNING, WISP -> LightTexture.pack(9,8);
            case LIGHTNING, MOTE, FLASH, FLARE -> LightTexture.pack(14,11);
            default -> LightTexture.pack(12,7);
        };
        RENDERER.renderCubesOfBone(pose,cell,CinematicMaterials.SHEETS.getBuffer(pack ? PACK_SHEET : SHEET),light,
                OverlayTexture.NO_OVERLAY,color(alpha,rgb));
    }

    static void sprite(PoseStack p, Film film, Vec3 at, double w, double h, double roll, double clock, double opacity, int rgb) {
        sprite(p,film,at.x,at.y,at.z,w,h,roll,clock,opacity,rgb);
    }

    static void sprite(PoseStack p, Film film, double x, double y, double z, double w, double h,
                       double roll, double clock, double opacity, int rgb) {
        if (opacity <= .005) return;
        p.pushPose();
        try {
            p.translate(x,y,z);
            p.mulPose(Minecraft.getInstance().gameRenderer.getMainCamera().rotation());
            if (roll != 0) p.mulPose(ROTATION.rotationZ((float)roll));
            frame(p,film,clock,w,h,opacity,rgb);
        } finally { p.popPose(); }
    }

    static void surface(PoseStack p, Film film, Vec3 at, double w, double h, double tilt, double roll,
                        double clock, double opacity, int rgb) {
        p.pushPose();
        try {
            p.translate(at.x,at.y,at.z);
            p.mulPose(ROTATION.rotationX((float)tilt).rotateZ((float)roll));
            frame(p,film,clock,w,h,opacity,rgb);
        } finally { p.popPose(); }
    }

    static void span(PoseStack p, Film film, Vec3 from, Vec3 to, Vec3 eye, double width,
                     double clock, double alpha, int rgb) {
        if (alpha < .005) return;
        var axis = from.subtract(to);
        double length = axis.length();
        if (length < .02) return;
        var center = from.lerp(to,.5);
        var across = axis.cross(eye.subtract(center)).normalize();
        if (across.lengthSqr() < .01) across = axis.cross(new Vec3(1,0,0)).normalize();
        var up = axis.normalize();
        var normal = across.cross(up);
        p.pushPose();
        try {
            p.translate(center.x,center.y,center.z);
            p.mulPose(ROTATION.identity().lookAlong((float)-normal.x,(float)-normal.y,(float)-normal.z,
                    (float)up.x,(float)up.y,(float)up.z).conjugate());
            frame(p,film,clock,width,length,alpha,rgb);
        } finally { p.popPose(); }
    }

    static void model(PoseStack p, Rig rig, Vec3 center, double scale, double yaw, double bank, double age,
                      double alpha, int rgb, double glow, int packed) {
        apparition(p, rig, center, scale, yaw, bank, age, alpha, rgb, glow, packed, "", 0);
    }

    static void apparition(PoseStack p, Rig rig, Vec3 center, double scale, double yaw, double bank, double age,
                           double alpha, int rgb, double glow, int packed, String action, double progress) {
        if (alpha < .006 || scale < .001) return;
        var model = GeckoLibCache.getBakedModels().get(rig.model);
        if (model == null) return;
        var clips = rig == SHARD ? null : GeckoLibCache.getBakedAnimations().get(rig.animation);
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
