package com.bich.shenron.client.renderer;

import com.bich.shenron.ShenronMod;
import com.bich.shenron.client.model.GuardianRig;
import com.google.gson.JsonParser;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;

import java.io.IOException;
import java.util.EnumMap;
import java.util.Map;

import static com.bich.shenron.client.renderer.ShenronVfxGeometry.color;

/** Local, animated models baked with the same hierarchy and channels as the Wither. */
public final class GuardianAssets {
    enum Part { CROWN, STREAM, WRAITH, FURNACE, SENSORS, CHOIR, SIPHON, VORTEX, DIRGE, ROOTS, ECHO, RUIN, ASH_JET, SCULK_JET }
    private record Mesh(GuardianRig<LivingEntity> rig, RenderType[] materials) {}
    private static final Map<Part, Mesh> PARTS = new EnumMap<>(Part.class);
    private static final Map<RenderType, RenderType> LANCE = new java.util.IdentityHashMap<>();
    private static final Quaternionf AXIS = new Quaternionf();

    private GuardianAssets() {}

    static void reload(ResourceManager manager) {
        PARTS.clear();
        LANCE.clear();
        try (var in = manager.getResourceOrThrow(GuardianModels.id("guardians/manifestations.json")).openAsReader()) {
            var manifest = JsonParser.parseReader(in).getAsJsonObject();
            for (Part part : Part.values()) {
                var entry = manifest.getAsJsonObject(part.name());
                var frames = new RenderType[4];
                for (int i = 0; i < frames.length; i++) {
                    var id = GuardianModels.id("textures/guardians/" + entry.get("skin").getAsString() + i + ".png");
                    manager.getResourceOrThrow(id);
                    frames[i] = CinematicRenderPipeline.mesh("guardian_manifestation", id,
                            com.mojang.blaze3d.vertex.VertexFormat.Mode.QUADS, true, false);
                    if (part == Part.SIPHON || part == Part.CROWN)
                        LANCE.put(frames[i], RenderType.entityCutoutNoCull(id, false));
                }
                PARTS.put(part, new Mesh(GuardianRig.<LivingEntity>load(entry).base(), frames));
            }
        } catch (IOException | RuntimeException e) {
            ShenronMod.LOGGER.error("Guardian animation assets failed to load", e);
        }
    }

    static void draw(Part part, PoseStack pose, MultiBufferSource buffers, double tick, double size, double alpha) {
        draw(part, pose, buffers, tick, size, alpha, 0xffffff);
    }

    static void draw(Part part, PoseStack pose, MultiBufferSource buffers, double tick, double size, double alpha, int tint) {
        if (size < .001 || alpha < .015) return;
        Mesh mesh = PARTS.get(part);
        if (mesh == null) return;
        pose.pushPose();
        try {
            float scale = (float)size;
            pose.scale(scale, scale, scale);
            mesh.rig.reset();
            mesh.rig.sample("motion", (float)tick, 1);
            var material = mesh.materials[((int)(tick / 3)) & 3];
            mesh.rig.renderToBuffer(pose, buffers.getBuffer(material), CinematicMaterials.emissiveLight(),
                    OverlayTexture.NO_OVERLAY, color(alpha, tint));
        } finally { pose.popPose(); }
    }

    public static void link(PoseStack pose, MultiBufferSource buffers, Vec3 delta, double tick,
                            float width, double alpha, int tint) {
        project(Part.SIPHON, pose, buffers, delta, tick, width, alpha, tint);
    }

    public static void jet(PoseStack pose, MultiBufferSource buffers, Vec3 delta, double tick,
                           double radius, double alpha, boolean sculk) {
        project(sculk ? Part.SCULK_JET : Part.ASH_JET, pose, buffers, delta, tick,
                (float)(radius * 7.25), alpha, 0xffffff);
    }

    private static void project(Part part, PoseStack pose, MultiBufferSource buffers, Vec3 delta, double tick,
                                float width, double alpha, int tint) {
        float length = (float)delta.length();
        if (length < .01F || !Float.isFinite(length) || alpha < .015) return;
        pose.pushPose();
        try {
            pose.mulPose(AXIS.rotationTo(0, 0, 1, (float)delta.x / length, (float)delta.y / length, (float)delta.z / length));
            pose.scale(width, width, length);
            draw(part, pose, buffers, tick, 1, alpha, tint);
        } finally { pose.popPose(); }
    }

    public static void lance(PoseStack pose, MultiBufferSource buffers, Vec3 delta, double tick, float width, double alpha) {
        if (ShaderPackState.active()) {
            // Iris can discard the translucent beam. Keep each animated layer's own frame.
            var out = buffers;
            buffers = material -> out.getBuffer(LANCE.getOrDefault(material, material));
        }
        draw(Part.CROWN, pose, buffers, tick, width, alpha);
        if (delta.lengthSqr() > .01) {
            link(pose, buffers, delta, tick, width * 4, alpha, 0xffdbff);
            pose.pushPose();
            pose.translate(delta.x, delta.y, delta.z);
            draw(Part.CROWN, pose, buffers, tick * 1.6, width * 1.45, alpha);
            pose.popPose();
        }
    }

    public static void death(PoseStack pose, MultiBufferSource buffers, float tick) {
        draw(Part.VORTEX, pose, buffers, 116 * (1 - tick / 200), 1 + tick * .012,
                Math.min(tick / 35, (200 - tick) / 22));
    }
}
