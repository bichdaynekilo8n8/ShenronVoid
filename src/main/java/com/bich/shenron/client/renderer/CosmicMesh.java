package com.bich.shenron.client.renderer;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.renderer.LightTexture;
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

    static void quad(Surface out, Vec3 a, Vec3 b, Vec3 c, Vec3 d, double u, double v, double s, double t, int tint) {
        out.vertex(a, u, v, tint);
        out.vertex(b, s, v, tint);
        out.vertex(c, s, t, tint);
        out.vertex(a, u, v, tint);
        out.vertex(c, s, t, tint);
        out.vertex(d, u, t, tint);
    }

    static void disc(Surface out, Frame frame, Vec3 at, double x, double y, int segments, int tint) {
        for (int i = 0; i < segments; i++) {
            double a = i * Math.TAU / segments, b = (i + 1) * Math.TAU / segments;
            out.vertex(at, .5, .5, tint);
            diskVertex(out, frame, at, x, y, a, tint);
            diskVertex(out, frame, at, x, y, b, tint);
        }
    }

    private static void diskVertex(Surface out, Frame frame, Vec3 at, double x, double y, double a, int tint) {
        double c = Math.cos(a), s = Math.sin(a);
        out.vertex(frame.point(at, x * c, y * s, 0), .5 + .5 * c, .5 + .5 * s, tint);
    }

    static void sphere(Surface out, Frame frame, Vec3 at, double radius, double flatten, int steps, int tint) {
        int rows = steps / 2;
        for (int y = 0; y < rows; y++) {
            double v = (double) y / rows, w = (double) (y + 1) / rows;
            for (int x = 0; x < steps; x++) {
                double u = (double) x / steps, t = (double) (x + 1) / steps;
                quad(out, globe(frame, at, radius, flatten, u, v), globe(frame, at, radius, flatten, t, v),
                        globe(frame, at, radius, flatten, t, w), globe(frame, at, radius, flatten, u, w), u, v, t, w, tint);
            }
        }
    }

    private static Vec3 globe(Frame f, Vec3 at, double r, double flat, double u, double v) {
        double lon = u * Math.TAU, lat = (v - .5) * Math.PI;
        double side = r * Math.cos(lat);
        return f.point(at, side * Math.cos(lon), r * Math.sin(lat), side * Math.sin(lon) * flat);
    }

    static void prism(Surface out, Frame frame, Vec3 at, double scale, double spin, int tint) {
        var top = frame.point(at, 0, scale * .82, 0);
        var bottom = frame.point(at, scale * .24, -scale, scale * .17);
        for (int j = 0; j < 5; j++) {
            double a = j * Math.TAU / 5 + spin, b = a + Math.TAU / 5;
            var l = frame.point(at, Math.cos(a) * scale, 0, Math.sin(a) * scale);
            var r = frame.point(at, Math.cos(b) * scale, 0, Math.sin(b) * scale);
            out.vertex(top, .5, 0, tint);
            out.vertex(l, 0, .5, tint);
            out.vertex(r, 1, .5, tint);
            out.vertex(l, 0, .5, tint);
            out.vertex(bottom, .5, 1, tint);
            out.vertex(r, 1, .5, tint);
        }
    }

    static void tube(Surface out, Vec3[] path, double radius, int sides, double length, int tint) {
        int end = Math.min(path.length - 1, (int) Math.ceil(length * (path.length - 1)));
        for (int i = 0; i < end; i++) {
            double u = (double)i / (path.length - 1), v = (double)(i + 1) / (path.length - 1);
            double local = Math.clamp((length - u) / (v - u), 0, 1);
            var next = local >= 1 ? path[i + 1] : path[i].lerp(path[i + 1], local);
            var fa = Frame.facing(path[i + 1].subtract(path[Math.max(0, i - 1)]));
            var fb = Frame.facing(path[Math.min(path.length - 1, i + 2)].subtract(path[i]));
            double width = radius * (.62 + .38 * Math.sin(Math.PI * u));
            for (int j = 0; j < sides; j++) {
                double a = j * Math.TAU / sides, b = (j + 1) * Math.TAU / sides;
                double cx = Math.cos(a) * width, cy = Math.sin(a) * width;
                double dx = Math.cos(b) * width, dy = Math.sin(b) * width;
                quad(out, fa.point(path[i], cx, cy, 0), fb.point(next, cx, cy, 0), fb.point(next, dx, dy, 0),
                        fa.point(path[i], dx, dy, 0), u, (double)j / sides, v, (j + 1.) / sides, tint);
            }
        }
    }

    static int tint(double alpha, int rgb) {
        return (int)(255 * Math.clamp(alpha, 0, 1)) << 24 | (rgb & 0xffffff);
    }
}