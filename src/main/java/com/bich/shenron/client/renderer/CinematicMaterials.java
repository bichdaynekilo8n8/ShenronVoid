package com.bich.shenron.client.renderer;

import com.bich.shenron.ShenronMod;
import com.bich.shenron.world.altar.CovenantClientConfig;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;

/** Buffered entity materials for transient world geometry. All passes read scene depth. */
public final class CinematicMaterials extends RenderType {
    public static final RenderType MIST = VfxMaterialRegistry.SOFT_SMOKE.type();
    static final RenderType NEBULA = VfxMaterialRegistry.COSMIC.type();
    static final ResourceLocation NEBULA_MAP = texture("sky/betterend/nebula_2");
    static final RenderType PORTAL = sheet("portal", "effect/celestial_portal", false);
    static final RenderType PORTAL_SURFACE = VfxMaterialRegistry.PORTAL_SURFACE.type();
    static final RenderType RIBBON = VfxMaterialRegistry.MAGIC_RIBBON.type();
    static final RenderType FLOW = sheet("flow", "particle/void_pulse_trail", true);
    static final RenderType MORPH_DUST = sheet("guardian_morph_dust", "dynamic/guardian_mist/dust", false);
    static final RenderType MORPH_ASH = sheet("guardian_morph_ash", "dynamic/guardian_mist/ash", false);
    static final RenderType MORPH_VAPOR = sheet("guardian_morph_vapor", "dynamic/guardian_mist/vapor", false);
    static final RenderType MORPH_SCATTER = sheet("guardian_morph_scatter", "dynamic/guardian_mist/light", true);
    static final RenderType WAVE = sheet("wave", "particle/area_curse_shockwave", true);
    static final RenderType SIGIL = VfxMaterialRegistry.GROUND_DECAL.type();
    static final RenderType ACCRETION = sheet("accretion", "particle/void_pulse_trail", false);
    static final RenderType VORTEX = sheet("vortex", "entity/sandstorm_silver", false);
    static final RenderType VORTEX_RUNE = sheet("vortex_rune", "particle/shadow_clone_ring", true);
    // Separate from the caller's open telegraph batch. Render-thread use only.
    static final MultiBufferSource.BufferSource SHEETS = MultiBufferSource.immediate(new ByteBufferBuilder(8192));

    private CinematicMaterials() {
        super("shenron_cinematic", DefaultVertexFormat.NEW_ENTITY, VertexFormat.Mode.QUADS,
                1536, false, true, () -> {}, () -> {});
    }

    static RenderType sheet(String name, String texture, boolean emissive) {
        return CinematicRenderPipeline.mesh("shenron_cinematic_" + name, texture(texture),
                VertexFormat.Mode.QUADS, emissive, false);
    }

    private static ResourceLocation texture(String path) {
        return ResourceLocation.fromNamespaceAndPath(ShenronMod.MODID, "textures/" + path + ".png");
    }

    /** Lightmap values for secondary layers, independent of albedo and external pack bloom. */
    enum Profile {
        CLOUD(6, 8), SURFACE(8, 7), PORTAL(12, 7), FLOW(12, 9), SIGNAL(14, 11), MASK(14, 9);

        private final int block, sky;
        Profile(int block, int sky) {
            this.block = block;
            this.sky = sky;
        }

        int light(boolean pack, double emission) {
            if (!pack && this != SURFACE && this != CLOUD) return LightTexture.FULL_BRIGHT;
            int loss = this == MASK || this == FLOW || this == PORTAL
                    ? (int)Math.round(4 * (1 - Math.clamp(emission, 0, 1))) : 0;
            return LightTexture.pack(block - loss, sky);
        }

        int light() { return light(ShaderPackState.active(), emission()); }
    }

    /** Shader packs often treat the vanilla eyes program as an additive unlit surface. */
    public static RenderType glow(ResourceLocation texture) {
        return VfxMaterialRegistry.EMISSIVE_MASK.type(texture, VertexFormat.Mode.QUADS);
    }

    public static int emissiveLight() {
        return Profile.MASK.light();
    }

    public static boolean reduced() {
        return CovenantClientConfig.REDUCED.get() ||
                CovenantClientConfig.VISUAL_QUALITY.get() == CovenantClientConfig.VisualQuality.LOW;
    }

    public static boolean layered() {
        return !reduced() && (CovenantClientConfig.VISUAL_QUALITY.get().ordinal() >= 2);
    }

    public static boolean cinematic() {
        return !reduced() && CovenantClientConfig.VISUAL_QUALITY.get() == CovenantClientConfig.VisualQuality.CINEMATIC;
    }

    public static boolean enhancements() {
        return CovenantClientConfig.SHADER_ENHANCEMENTS.get() == CovenantClientConfig.ShaderEnhancements.AUTO;
    }

    public static double emission() {
        return CovenantClientConfig.EMISSIVE_INTENSITY.get();
    }

    public static double atmosphere() {
        return CovenantClientConfig.ATMOSPHERE_INTENSITY.get();
    }

    public static int reserveParticles(ClientLevel level, int desired) {
        return ShenronVisualBudget.reserveParticles(level, desired, false);
    }

    static void clearBudget() {
        VfxMaterialRegistry.clear();
        ShenronVisualBudget.clear();
    }

    static void ribbon(VertexConsumer out, PoseStack stack, Vec3 previous, Vec3 point, Vec3 eye,
                       double startWidth, double endWidth, float u0, float u1, int start, int end) {
        ribbon(out, stack, previous, point, eye, startWidth, endWidth, u0, u1, start, end, emissiveLight());
    }

    static void ribbon(VertexConsumer out, PoseStack stack, Vec3 previous, Vec3 point, Vec3 eye,
                       double startWidth, double endWidth, float u0, float u1, int start, int end, int light) {
        var tangent = point.subtract(previous);
        if (tangent.lengthSqr() < 1e-9) return;
        var side = tangent.cross(eye.subtract(previous.lerp(point, .5))).normalize();
        if (side.lengthSqr() < 1e-8) side = tangent.cross(Math.abs(tangent.y) > .01 ? new Vec3(1, 0, 0) : new Vec3(0, 1, 0)).normalize();
        var a = side.scale(startWidth);
        var b = side.scale(endWidth);
        var normal = side.cross(tangent).normalize();
        quad(out, stack, previous.subtract(a), point.subtract(b), point.add(b), previous.add(a),
                normal, u0, u1, 0, 1, start, end, light);
    }

    static void ground(VertexConsumer out, PoseStack stack, Vec3 center, double radius, int tint, int light) {
        quad(out, stack, center.add(-radius, 0, -radius), center.add(radius, 0, -radius),
                center.add(radius, 0, radius), center.add(-radius, 0, radius),
                new Vec3(0, 1, 0), 0, 1, 0, 1, tint, tint, light);
    }

    static void billboard(VertexConsumer out, PoseStack stack, Vec3 center, Vec3 eye, double width, double height,
                          int tint, int light) {
        mistCard(out, stack, center, eye, width, height, 0, tint, light);
    }

    static void mistCard(VertexConsumer out, PoseStack stack, Vec3 center, Vec3 eye, double width, double height,
                         double roll, int tint, int light) {
        mistCard(out, stack, center, eye, width, height, roll, tint, light, SharedVfxArt.Uv.FULL);
    }

    static void mistCard(VertexConsumer out, PoseStack stack, Vec3 center, Vec3 eye, double width, double height,
                         double roll, int tint, int light, SharedVfxArt.Uv uv) {
        var normal = eye.subtract(center).normalize();
        var across = new Vec3(normal.z, 0, -normal.x).normalize();
        if (across.lengthSqr() < 1e-8) across = new Vec3(1, 0, 0);
        var vertical = normal.cross(across);
        var right = across.scale(Math.cos(roll) * width).add(vertical.scale(Math.sin(roll) * width));
        var up = vertical.scale(Math.cos(roll) * height).subtract(across.scale(Math.sin(roll) * height));
        quad(out, stack, center.subtract(right).add(up), center.add(right).add(up),
                center.add(right).subtract(up), center.subtract(right).subtract(up),
                normal, uv.u0(), uv.u1(), uv.v0(), uv.v1(), tint, tint, light);
    }

    public static void mist(PoseStack stack, Vec3 center, Vec3 eye, double width, double height, int tint, int light) {
        billboard(SHEETS.getBuffer(MIST), stack, center, eye, width, height, tint, light);
    }

    public static void flushMist() {
        SHEETS.endBatch(MIST);
    }

    public static void energyTrail(PoseStack pose, Vec3 a, Vec3 b, Vec3 eye,
                                   double widthA, double widthB, float u0, float u1, int dyeA, int dyeB) {
        ribbon(SHEETS.getBuffer(FLOW), pose, a, b, eye, widthA, widthB, u0, u1, dyeA, dyeB);
    }

    public static void flushTrails() {
        SHEETS.endBatch(FLOW);
    }

    public static void shockwave(PoseStack pose, Vec3 center, double radius, int tint) {
        ground(SHEETS.getBuffer(WAVE), pose, center, radius, tint, emissiveLight());
        SHEETS.endBatch(WAVE);
    }

    static void quad(VertexConsumer out, PoseStack stack, Vec3 a, Vec3 b, Vec3 c, Vec3 d,
                     Vec3 normal, float u0, float u1, float v0, float v1, int first, int second, int light) {
        var pose = stack.last();
        vertex(out, pose, a, normal, u0, v0, first, light);
        vertex(out, pose, b, normal, u1, v0, second, light);
        vertex(out, pose, c, normal, u1, v1, second, light);
        vertex(out, pose, d, normal, u0, v1, first, light);
    }

    static void vertex(VertexConsumer out, PoseStack.Pose pose, Vec3 p, Vec3 normal, float u, float v, int tint, int light) {
        out.addVertex(pose, (float)p.x, (float)p.y, (float)p.z).setColor(tint).setUv(u, v)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light)
                .setNormal(pose, (float)normal.x, (float)normal.y, (float)normal.z);
    }
}
