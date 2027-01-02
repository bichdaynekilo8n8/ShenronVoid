package com.bich.shenron.client.event;

import com.bich.shenron.ShenronMod;
import com.bich.shenron.client.renderer.CinematicMaterials;
import com.bich.shenron.client.renderer.CinematicRenderPipeline;
import com.bich.shenron.client.renderer.CinematicRenderPipeline.SkyPass;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Quaternionf;


import java.util.EnumMap;
import java.util.List;

import static com.bich.shenron.client.event.CelestialSkyMesh.Layer.*;

/** Camera-relative drawing only. Its clock is shared by both sides of the vertical wrap. */
final class UnknownRealmSky {
    static final Vec3 SINGULARITY = CelestialSkyMesh.direction(.54, .30);
    private static final ResourceLocation HORIZON_TEXTURE = texture("nebula_1");
    private static final ResourceLocation NEBULA_TEXTURE = texture("nebula_2");
    private static final ResourceLocation FILAMENT_TEXTURE = texture("nebula_3");
    private static final ResourceLocation STAR_TEXTURE = texture("stars");
    private static final int METEOR_PERIOD = 1460;
    private static final int ECHO_PERIOD = 2140;
    private static final int METEOR_TICKS = 24;
    private static final int ECHO_TICKS = 44;

    private final EnumMap<CelestialSkyMesh.Layer, List<CelestialSkyMesh.Vertex>> meshes =
            new EnumMap<>(CelestialSkyMesh.Layer.class);
    private final Matrix4f view = new Matrix4f();
    private final Matrix4f layer = new Matrix4f();
    private final Matrix4f focal = new Matrix4f();
    private final Quaternionf orientation = new Quaternionf();

    private UnknownRealmAtmosphereConfig.Quality quality;
    void selectQuality(UnknownRealmAtmosphereConfig.Quality nextQuality) {
        if (quality != nextQuality) {
            close();
            quality = nextQuality;
            CelestialSkyMesh.load(meshes, quality);
        }
    }

    private void matrices(Matrix4f modelView) {
        // Uniform scaling keeps the original angular layout inside even the shortest world projection.
        view.set(modelView).m30(0).m31(0).m32(0).scale(.25F);
    }

    void render(long tick, float partial, Matrix4f modelView) {
        matrices(modelView);
        CinematicRenderPipeline.drawSky(true, pass -> {
            draw(pass, VOID, view, 1);
            float drift = wave(tick, partial, 17280);
            float intensity = (float) CinematicMaterials.atmosphere();
            drawTexture(pass, HORIZON, layer.set(view).rotateY(.043F * drift),
                    HORIZON_TEXTURE, .58F, .63F, .81F, .34F * intensity);
            drawTexture(pass, NEBULA, layer.set(view).rotateY(-.071F * drift).rotateZ(.022F * drift),
                    NEBULA_TEXTURE, .62F, .56F, .84F, .48F * intensity);
            if (quality != UnknownRealmAtmosphereConfig.Quality.LOW) {
                drawTexture(pass, FILAMENTS, layer.set(view).rotateY(.118F * drift).rotateX(-.031F * drift),
                        FILAMENT_TEXTURE, .64F, .75F, .87F, .37F * intensity);
            }
            if (CinematicMaterials.cinematic()) drawTexture(pass, FILAMENTS,
                    layer.set(view).rotateY(-.48F + .09F * drift).rotateX(.08F),
                    HORIZON_TEXTURE, .42F, .52F, .65F, .22F * intensity);
            draw(pass, DUST, layer.set(view).rotateY(-.028F * drift), .56F * intensity);
            draw(pass, STARS, layer.set(view).rotateY(.042F * drift).rotateX(.018F * drift),
                    .67F + .12F * wave(tick, partial, 141));
            drawTexture(pass, GLINTS, layer.set(view).rotateY(-.053F * drift), STAR_TEXTURE,
                    .85F, .91F, 1, .67F + .18F * wave(tick + 83, partial, 203));

            drawEvents(pass, tick, partial);
            drawSingularity(pass, tick, partial);
        });
    }

    void renderVeil(Matrix4f modelView, float opacity) {
        matrices(modelView);
        CinematicRenderPipeline.drawSky(true, pass ->
                drawBuffer(pass, FILAMENTS, view, .26F, .23F, .33F,
                        opacity * .52F, FILAMENT_TEXTURE, false));
    }

    private void drawSingularity(SkyPass pass, long tick, float partial) {
        face(focal, SINGULARITY).translate(0, 0, 54);
        float shimmer = wave(tick, partial, 187);
        draw(pass, HALO, focal, .88F + .09F * shimmer);
        draw(pass, ACCRETION, diskPose().rotateZ(phase(tick, partial, 1150)), 1);
        draw(pass, CORE, focal, 1);
        draw(pass, FOREGROUND, diskPose(), .78F + .16F * shimmer);
    }

    private Matrix4f diskPose() {
        return layer.set(focal).rotateZ(.37F).rotateX(1.24F);
    }

    private void drawEvents(SkyPass pass, long tick, float partial) {
        int meteor = eventAge(tick, METEOR_PERIOD, 0x5777d0a26b9b22b2L);
        if (meteor >= 0 && meteor < METEOR_TICKS) {
            long seed = mix(Math.floorDiv(tick, METEOR_PERIOD) ^ 0x6a5b7f17395de7a1L);
            double t = (meteor + partial) / METEOR_TICKS;
            Vec3 direction = CelestialSkyMesh.direction(Math.TAU * unit(seed), (unit(mix(seed)) - .5) * 1.63);
            face(layer, direction).rotateZ((float) (unit(mix(seed + 1)) * Math.TAU))
                    .rotateY((float) (t * .30 - .15)).translate(0, 0, 68);
            draw(pass, METEOR, layer, (float) (Math.sin(Math.PI * t) * .95));
        }
        int echo = eventAge(tick, ECHO_PERIOD, 0x00b9675c43143e91L);
        if (echo >= 0 && echo < ECHO_TICKS) {
            long seed = mix(Math.floorDiv(tick, ECHO_PERIOD) ^ 0x1273d092832def19L);
            double[] fragment = CelestialSkyMesh.FRACTURES[Math.floorMod(seed, CelestialSkyMesh.FRACTURES.length)];
            double t = (echo + partial) / ECHO_TICKS;
            face(layer, CelestialSkyMesh.direction(fragment[0], fragment[1])).translate(0, 0, 70)
                    .rotateZ((float) fragment[2]).scale((float) (1 + t * 12), (float) (1 + t * 6), 1);
            draw(pass, ECHO, layer, (float) (Math.sin(Math.PI * t) * .23));
        }
    }

    static int eventAge(long tick, int period, long salt) {
        long seed = mix(Math.floorDiv(tick, period) ^ salt);
        int onset = 100 + Math.floorMod(seed, period - 220);
        return Math.floorMod(tick, period) - onset;
    }

    private Matrix4f face(Matrix4f result, Vec3 normal) {
        orientation.rotationTo(0, 0, 1, (float) normal.x, (float) normal.y, (float) normal.z);
        return result.set(view).rotate(orientation);
    }

    private void draw(SkyPass pass, CelestialSkyMesh.Layer part, Matrix4f model, float opacity) {
        drawBuffer(pass, part, model, 1, 1, 1, opacity, null, false);
    }

    private void drawTexture(SkyPass pass, CelestialSkyMesh.Layer part, Matrix4f model,
                             ResourceLocation map, float red, float green, float blue, float opacity) {
        drawBuffer(pass, part, model, red, green, blue, opacity, map, part != GLINTS);
    }

    private void drawBuffer(SkyPass pass, CelestialSkyMesh.Layer part, Matrix4f model,
                            float red, float green, float blue, float opacity, ResourceLocation map, boolean additive) {
        var mesh = meshes.get(part);
        if (mesh == null) return;
        boolean textured = part.textured();
        var mode = textured ? VertexFormat.Mode.QUADS : VertexFormat.Mode.TRIANGLES;
        pass.draw(map, mode, part == VOID, additive, out -> {
            for (var vertex : mesh) {
                int color = vertex.tint();
                int tint = (int) ((color >>> 24) * opacity) << 24
                        | (int) ((color >> 16 & 255) * red) << 16
                        | (int) ((color >> 8 & 255) * green) << 8
                        | (int) ((color & 255) * blue);
                pass.vertex(out, model, vertex.x(), vertex.y(), vertex.z(), vertex.u(), vertex.v(), tint, textured);
            }
        });
    }

    void close() {
        meshes.clear();
        quality = null;
    }

    private static ResourceLocation texture(String name) {
        return ResourceLocation.fromNamespaceAndPath(ShenronMod.MODID, "textures/sky/unknown_realm/" + name + ".png");
    }

    private static float phase(long tick, float partial, int period) {
        return (float) ((Math.floorMod(tick, period) + partial) * Math.TAU / period);
    }

    private static float wave(long tick, float partial, int period) { return (float) Math.sin(phase(tick, partial, period)); }
    private static double unit(long seed) { return (seed >>> 11) * 0x1.0p-53; }

    private static long mix(long x) {
        x = (x ^ x >>> 30) * 0xbf58476d1ce4e5b9L;
        x = (x ^ x >>> 27) * 0x94d049bb133111ebL;
        return x ^ x >>> 31;
    }

}
