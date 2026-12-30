package com.bich.shenron.client.renderer;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

import java.util.EnumMap;

final class CosmicMesh {
    enum Map {
        PHOTOSPHERE, LUNAR, CORONA, RIFT_DEPTH, RIFT_EDGE, STORM, BOLT, BOLT_ATLAS, ACCRETION, FLOW, SCORCH, IRIS,
        WARNING, PRESENCE, PRESENCE_EYES, UNKNOWN_SHADOW, STARS, OPAQUE,
        TERRAIN_CRACKS, MAGMA_CRACKS, DUST_VOLUME, FOG_VOLUME, OIL_RAIN, WET_STONE,
        BASALT_CHIP, SHADOW_CURRENT, SOUL_CURRENT, RELIC_CONDUIT, MOLTEN_ATLAS, LAVA_RETURN_ATLAS
    }

    static final Vec3 UP = new Vec3(0, 1, 0);
    static final ResourceLocation BLACK = CinematicRenderPipeline.WHITE;
    private static final EnumMap<Map, ResourceLocation> TEXTURES = new EnumMap<>(Map.class);
    private static final EnumMap<Map, RenderType> VOLUME = new EnumMap<>(Map.class);
    private static final EnumMap<Map, RenderType> PACK = new EnumMap<>(Map.class);
    private static final RenderType HORIZON = CinematicRenderPipeline.mesh("cosmic_horizon", BLACK,
            VertexFormat.Mode.TRIANGLES, false, true);
    static {
        for (var map : Map.values()) {
            var name = map.name().toLowerCase(java.util.Locale.ROOT);
            var texture = ResourceLocation.fromNamespaceAndPath("shenronvoid", "textures/fracture/cosmic/" + name + ".png");
            TEXTURES.put(map, texture);
            VOLUME.put(map, CinematicRenderPipeline.mesh("cosmic_" + name, texture, VertexFormat.Mode.TRIANGLES, true, false));
            PACK.put(map, CinematicRenderPipeline.mesh("cosmic_pack_" + name, texture, VertexFormat.Mode.TRIANGLES, false, false));
        }
    }

    private CosmicMesh() {}

    interface Surface {
        void vertex(Vec3 pos, double u, double v, int tint);
    }

    record Frame(Vec3 forward, Vec3 right, Vec3 up) {
        static Frame facing(Vec3 direction) {
            var f = direction.normalize();
            var r = (Math.abs(f.y) > .99 ? new Vec3(0, 0, 1) : UP).cross(f).normalize();
            return new Frame(f, r, f.cross(r));
        }

        Vec3 point(Vec3 origin, double x, double y, double z) {
            return origin.add(right.scale(x)).add(up.scale(y)).add(forward.scale(z));
        }

        Vec3 sky(double yaw, double pitch, double radius) {
            double horizontal = Math.cos(pitch) * radius;
            return forward.scale(Math.cos(yaw) * horizontal)
                    .add(right.scale(Math.sin(yaw) * horizontal)).add(up.scale(Math.sin(pitch) * radius));
        }
    }

    static ResourceLocation texture(Map map) { return TEXTURES.get(map); }

    static Surface sky(CinematicRenderPipeline.SkyPass pass, Matrix4f view, VertexConsumer out) {
        return (pos, u, v, tint) -> pass.vertex(out, view, (float) pos.x, (float) pos.y, (float) pos.z,
                (float) u, (float) v, tint, true);
    }

    static Surface world(PoseStack pose, Map map) {
        return vertices(pose, CinematicMaterials.SHEETS.getBuffer(material(map)), profile(map).light());
    }

    static Surface frame(Surface source, int frame) {
        double column = (frame & 7) * .125;
        return (pos, u, v, tint) -> source.vertex(pos, column + .002 + u * .121, v, tint);
    }

    static Surface horizon(PoseStack pose) {
        return vertices(pose, CinematicMaterials.SHEETS.getBuffer(HORIZON), CinematicMaterials.Profile.SURFACE.light());
    }

    static Surface item(PoseStack pose, Map map, net.minecraft.client.renderer.MultiBufferSource buffers) {
        return vertices(pose, buffers.getBuffer(material(map)), profile(map).light());
    }

    private static CinematicMaterials.Profile profile(Map map) {
        return switch (map) {
            case DUST_VOLUME, FOG_VOLUME, OIL_RAIN, STORM, SHADOW_CURRENT -> CinematicMaterials.Profile.CLOUD;
            case WET_STONE, BASALT_CHIP, SCORCH, TERRAIN_CRACKS, OPAQUE -> CinematicMaterials.Profile.SURFACE;
            case WARNING, BOLT, BOLT_ATLAS, MAGMA_CRACKS, LAVA_RETURN_ATLAS, MOLTEN_ATLAS -> CinematicMaterials.Profile.SIGNAL;
            default -> CinematicMaterials.Profile.FLOW;
        };
    }

    private static RenderType material(Map map) {
        var profile = profile(map);
        return (ShaderPackState.active() || profile == CinematicMaterials.Profile.CLOUD
                || profile == CinematicMaterials.Profile.SURFACE ? PACK : VOLUME).get(map);
    }

    private static Surface vertices(PoseStack pose, VertexConsumer out, int light) {
        var matrix = pose.last().pose();
        return (pos, u, v, tint) -> out.addVertex(matrix, (float) pos.x, (float) pos.y, (float) pos.z)
                .setColor(tint).setUv((float) u, (float) v).setOverlay(OverlayTexture.NO_OVERLAY)
                .setLight(light).setNormal(pose.last(), 0, 1, 0);
    }

    static final String LUNAR_MESH = "models/vfx/skills/lunar_limb.obj";
    private static final String CHIP = "models/vfx/skills/basalt_chip.obj";
    static final java.util.List<String> MODELS = java.util.List.of(LUNAR_MESH, CHIP);

    // Terrain and weather supply the four sampled anchors. The decal OBJ owns winding and UVs.
    static void decal(Surface out, Vec3 a, Vec3 b, Vec3 c, Vec3 d, double u, double v, double s, double t, int tint) {
        decal(out, a, b, c, d, u, v, s, t, tint, tint, tint, tint);
    }

    static void decal(Surface out, Vec3 a, Vec3 b, Vec3 c, Vec3 d, double u, double v, double s, double t,
                      int ca, int cb, int cc, int cd) {
        for (var p : SovereignAssetRenderer.corners(SkillMeshes.Asset.SILVER_MARK.meshPath())) {
            boolean far = p.u() > .5, right = p.v() > .5;
            out.vertex(far ? right ? c : d : right ? b : a, right ? s : u, far ? t : v,
                    far ? right ? cc : cd : right ? cb : ca);
        }
    }

    static void celestialLayer(Surface out, Frame frame, Vec3 at, double x, double y, int tint) {
        for (var p : SovereignAssetRenderer.corners(LUNAR_MESH))
            out.vertex(frame.point(at, x * p.x(), y * p.y(), 0), p.u(), p.v(), tint);
    }

    static void shell(Surface out, Frame frame, Vec3 at, double radius, double flatten, int tint) {
        for (var p : SovereignAssetRenderer.corners(SkillMeshes.Asset.ORB_CORE.meshPath()))
            out.vertex(frame.point(at, radius * p.x(), radius * p.y(), radius * p.z() * flatten), p.u(), p.v(), tint);
    }

    static void chip(Surface out, Frame frame, Vec3 at, double scale, double spin, int tint) {
        double c = scale * Math.cos(spin), s = scale * Math.sin(spin);
        for (var p : SovereignAssetRenderer.corners(CHIP))
            out.vertex(frame.point(at, c * p.x() - s * p.z(), scale * p.y(), s * p.x() + c * p.z()), p.u(), p.v(), tint);
    }

    static void conduit(Surface out, Vec3[] path, double radius, double length, int tint) {
        int end = Math.min(path.length - 1, (int) Math.ceil(length * (path.length - 1)));
        var mesh = SovereignAssetRenderer.corners(SkillMeshes.Asset.LINDVER_BEAM.meshPath());
        for (int i = 0; i < end; i++) {
            double u = (double)i / (path.length - 1), v = (double)(i + 1) / (path.length - 1);
            double local = Math.clamp((length - u) / (v - u), 0, 1);
            var next = local >= 1 ? path[i + 1] : path[i].lerp(path[i + 1], local);
            var fa = Frame.facing(path[i + 1].subtract(path[Math.max(0, i - 1)]));
            var fb = Frame.facing(path[Math.min(path.length - 1, i + 2)].subtract(path[i]));
            for (var p : mesh) {
                boolean upper = p.z() > .5;
                double along = upper ? v : u;
                double width = .76 * radius * (.62 + .38 * Math.sin(Math.PI * along));
                out.vertex((upper ? fb : fa).point(upper ? next : path[i], p.x() * width, p.y() * width, 0),
                        along, p.u(), tint);
            }
        }
    }

    static int tint(double alpha, int rgb) {
        return (int)(255 * Math.clamp(alpha, 0, 1)) << 24 | (rgb & 0xffffff);
    }
}