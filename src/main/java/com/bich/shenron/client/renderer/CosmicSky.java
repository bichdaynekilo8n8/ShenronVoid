package com.bich.shenron.client.renderer;

import com.bich.shenron.world.altar.CovenantClientConfig;
import com.bich.shenron.world.fracture.FracturePacket;
import com.bich.shenron.world.fracture.PhenomenonRules;
import com.bich.shenron.world.fracture.UnknownGatewayPacket;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.joml.Matrix4f;

import static com.bich.shenron.client.renderer.CosmicMesh.*;
import static com.bich.shenron.client.renderer.CosmicMesh.Map.*;
import static com.bich.shenron.world.fracture.FractureField.*;
import static com.bich.shenron.world.fracture.FractureTimeline.*;

public final class CosmicSky {
    private static final double SPHERE = 94;
    private static float[] profile = {0, .12F, -.31F, .15F, -.19F, .20F, 0};

    static void reload(net.minecraft.server.packs.resources.ResourceManager resources) {
        var id = net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("shenronvoid", "meshes/fracture/cosmic_rift.json");
        try (var reader = resources.getResourceOrThrow(id).openAsReader()) {
            float[] imported = new com.google.gson.Gson().fromJson(reader, float[].class);
            if (imported == null || imported.length < 4 || imported.length > 256)
                throw new java.io.IOException("Invalid cosmic rift mesh profile");
            for (float point : imported) if (!Float.isFinite(point) || Math.abs(point) > 2)
                throw new java.io.IOException("Invalid cosmic rift mesh coordinate");
            profile = imported;
        } catch (java.io.IOException | RuntimeException failure) {
            com.bich.shenron.ShenronMod.LOGGER.warn("Could not reload cosmic rift mesh profile", failure);
        }
    }

    private CosmicSky() {}

    record Eclipse(double separation, double cover, double scene, double age, boolean lunar, boolean ritual, int stage) {
        double darkness() {
            return scene * (lunar ? .48 : 1) * smooth(cover, .03, .997);
        }
    }

    static Eclipse eclipse(ClientLevel level, Vec3 eye, float partial) {
        if (level == null || level.dimension() != Level.OVERWORLD || !CovenantClientConfig.REALITY_EFFECTS.get()
                || UnknownGatewayPacket.suppresses(level, eye)) return null;
        Eclipse best = null;
        for (var active : FracturePacket.clientEffects(level)) {
            var event = active.effect();
            boolean ritual = event.kind() == FracturePacket.Kind.RETURN;
            if (!ritual && event.kind() != FracturePacket.Kind.BLACK_SUN || event.phenomenon() == null) continue;
            double age = active.age(level.getGameTime(), partial);
            if (ritual && (age < ECLIPSE || age >= RETURN_END - 1)) continue;
            double distance = eye.distanceTo(event.origin());
            if (!ritual && distance > PhenomenonPresentation.range()) continue;
            double time = level.getTimeOfDay(partial);
            double weather = PhenomenonRules.eclipseVisibility(time, level.getRainLevel(partial));
            double scene = ritual ? weather : weather * (event.phenomenon().preview() ? 1 : PhenomenonPresentation.fade(level, partial))
                    * (1 - smooth(distance, PhenomenonPresentation.range() * .7, PhenomenonPresentation.range()));
            if (scene < .01) continue;
            double separation = solarSeparation(age, event.duration(), ritual);
            var candidate = new Eclipse(separation, obscuration(separation), scene, age, Math.cos(time * Math.TAU) < 0,
                    ritual, PhenomenonRules.stage(event.energyMask()));
            if (ritual || best == null || candidate.darkness() > best.darkness()) best = candidate;
            if (ritual) break;
        }
        return best;
    }

    public static boolean replacesCelestial(float partial) {
        var mc = Minecraft.getInstance();
        return !ShaderPackState.shadowPass() && eclipse(mc.level, mc.gameRenderer.getMainCamera().getPosition(), partial) != null;
    }

    public static Vec3 skyColor(Vec3 vanilla, float partial) {
        var mc = Minecraft.getInstance();
        var eclipse = eclipse(mc.level, mc.gameRenderer.getMainCamera().getPosition(), partial);
        double shadow = eclipse == null ? 0 : eclipse.darkness();
        return vanilla.scale(1 - .83 * shadow).add(.036 * shadow, .021 * shadow, .079 * shadow);
    }

    public static float cloudOpacity(float partial) {
        var mc = Minecraft.getInstance();
        var level = mc.level;
        if (level == null || !CovenantClientConfig.REALITY_EFFECTS.get()) return 1;
        var eye = mc.gameRenderer.getMainCamera().getPosition();
        var eclipse = eclipse(level, eye, partial);
        double coverage = eclipse == null ? 0 : smooth(eclipse.cover, .16, .86) * eclipse.scene;
        for (var active : FracturePacket.clientEffects(level)) {
            var event = active.effect();
            if (event.phenomenon() == null) continue;
            double age = active.age(level.getGameTime(), partial);
            double local = 1 - smooth(eye.distanceTo(event.origin()), 60, PhenomenonPresentation.range() + 20);
            double phase = age / event.duration();
            double obscured = switch (event.kind()) {
                case VOID_THUNDERSTORM -> envelope(age, event.duration()) * local;
                case BLACK_RAIN -> .87 * envelope(age,event.duration()) * local;
                case CRACK -> .74 * smooth(phase, .04, .23) * (1 - smooth(phase, .73, .99)) * local;
                case SKY_PULSE -> .65 * smooth(phase, .22, .46) * (1 - smooth(phase, .61, .91)) * local;
                case RETURN -> .94 * smooth(age, STILL, ECLIPSE) * (1 - smooth(age, CLOSE, RETURN_END));
                default -> 0;
            };
            coverage = Math.max(coverage, obscured);
        }
        return (float)(1 - coverage);
    }

    public static int cloudClock(int ticks) {
        var mc = Minecraft.getInstance();
        var level = mc.level;
        if (level == null || !CovenantClientConfig.REALITY_EFFECTS.get()) return ticks;
        for (var active : FracturePacket.clientEffects(level)) {
            if (active.effect().kind() != FracturePacket.Kind.RETURN) continue;
            double age = active.age(level.getGameTime(), 0);
            double slowdown = .82 * Math.clamp(age - STILL, 0, BREACH - STILL)
                    * smooth(age, STILL, STILL + 140) * (1 - smooth(age, CLOSE, RETURN_END));
            return ticks - (int)slowdown;
        }
        return ticks;
    }

    static void draw(RenderLevelStageEvent event, ClientLevel level, float partial, boolean reduced) {
        var camera = event.getCamera().getPosition();
        if (!CovenantClientConfig.REALITY_EFFECTS.get() || UnknownGatewayPacket.suppresses(level, camera)
                || level.dimension() == Level.NETHER) return;
        var view = new Matrix4f(event.getModelViewMatrix()).m30(0).m31(0).m32(0);
        var eclipse = eclipse(level, camera, partial);
        if (eclipse != null) drawEclipse(view, level, partial, eclipse, reduced);
        for (var active : FracturePacket.clientEffects(level)) {
            var e = active.effect();
            if (e.phenomenon() == null) continue;
            double age = active.age(level.getGameTime(), partial);
            double phase = age / e.duration();
            double range = PhenomenonPresentation.range();
            double gain = e.kind() == FracturePacket.Kind.RETURN ? 1 : envelope(age, e.duration())
                    * (e.phenomenon().preview() ? 1 : PhenomenonPresentation.fade(level, partial)) * (1 - smooth(camera.distanceTo(e.origin()), range * .76, range));
            if (gain <= .005) continue;
            int stage = PhenomenonRules.stage(e.energyMask());
            long seed = e.phenomenon().seed();
            var frame = bearing(seed);
            switch (e.kind()) {
                case RETURN -> {
                    var direction = celestial(level, partial, Math.cos(level.getTimeOfDay(partial) * Math.TAU) < 0);
                    drawPresence(view, Frame.facing(direction.add(0, .08, 0)), age);
                }
                case CRACK -> rift(view, frame, seed, phase, stage, gain, level.dimension() == Level.END, reduced);
                case SKY_PULSE -> pulseSky(view, frame, phase, gain, stage, reduced);
                case REALITY_COLLAPSE -> {
                    double open = smooth(phase, .12, .27) * (1 - smooth(phase, .71, .95));
                    rift(view, frame, seed, .23 + phase * .34, 3, gain * open, true, reduced);
                    rift(view, bearing(~seed), ~seed, .22 + phase * .43, 2, gain * open, true, reduced);
                }
                case ABYSSAL_WATCHER -> {
                    var track = e.phenomenon().tracks().isEmpty() ? null : e.phenomenon().tracks().getFirst();
                    var direction = track == null ? frame.forward() : track.from().subtract(track.to()).normalize();
                    rift(view, Frame.facing(direction), seed, phase, stage, gain * .88, true, reduced);
                }
                default -> { }
            }
        }
    }

    private static Vec3 celestial(ClientLevel level, float partial, boolean lunar) {
        double angle = level.getTimeOfDay(partial) * Math.TAU + (lunar ? Math.PI : 0);
        double tilt = ShaderPackState.eclipseTilt();
        return new Vec3(-Math.sin(angle), Math.cos(angle) * Math.cos(tilt), -Math.cos(angle) * Math.sin(tilt));
    }

    private static void drawEclipse(Matrix4f view, ClientLevel level, float partial, Eclipse e, boolean reduced) {
        Frame frame = Frame.facing(celestial(level, partial, e.lunar));
        Vec3 center = frame.forward().scale(SPHERE);
        boolean voidEclipse = e.stage == 3 && !e.ritual;
        int sections = reduced ? 32 : CinematicMaterials.cinematic() ? 68 : 48;
        double radius = e.lunar ? 10.2 : 13.4;
        double transit = smooth(e.cover, .60, .999);
        double ring = transit * e.scene;
        CinematicRenderPipeline.drawCosmicSky(pass -> {
            if (pass.terrainDepth() && e.darkness() > .025) pass.draw(texture(OPAQUE), VertexFormat.Mode.TRIANGLES,
                    false, false, out -> eclipseAtmosphere(sky(pass, view, out), e));
            var stars = tint(smooth(e.cover, .69, 1) * e.scene * .84, 0xe2d6ff);
            pass.draw(texture(STARS), VertexFormat.Mode.TRIANGLES, false, false,
                    out -> disc(sky(pass, view, out), frame, center, 118, 89, 48, stars));
            if (!e.lunar) {
                double corona = e.scene * (.25 + .68 * ring);
                pass.draw(texture(CORONA), VertexFormat.Mode.TRIANGLES, false, false, out ->
                        disc(sky(pass, view, out), frame, center, radius * 2.15, radius * 2.15, sections,
                                tint(corona, voidEclipse ? 0xbc77ff : 0xfff3dd)));
                pass.draw(texture(PHOTOSPHERE), VertexFormat.Mode.TRIANGLES, true, false, out ->
                        disc(sky(pass, view, out), frame, center, radius, radius, sections, 0xffffffff));
                pass.draw(texture(RIFT_EDGE), VertexFormat.Mode.TRIANGLES, false, false, out ->
                        prominences(sky(pass, view, out), frame, center, radius, e, voidEclipse, reduced));
                var moon = center.add(frame.right().scale(e.separation * radius));
                if (e.cover > 0 || Math.abs(e.separation) < 2.12) {
                    pass.draw(texture(OPAQUE), VertexFormat.Mode.TRIANGLES, true, false, out ->
                            disc(sky(pass, view, out), frame, moon, radius, radius, sections, 0xff05030a));
                }
                double diamond = Math.exp(-Math.pow((e.cover - .964) * 43, 2)) * e.scene;
                if (diamond > .01) {
                    Vec3 bead = center.add(frame.right().scale(-Math.copySign(radius * .96, e.separation)));
                    pass.draw(texture(CORONA), VertexFormat.Mode.TRIANGLES, false, false, out ->
                            disc(sky(pass, view, out), frame, bead, 4.6, 4.6, 30,
                                    tint(diamond * (reduced ? .34 : .85), 0xffffff)));
                }
                if (voidEclipse && ring > .62) {
                    double blink = smooth(e.cover, .976, .999) * (.65 + .24 * Math.sin(e.age * .042));
                    pass.draw(texture(IRIS), VertexFormat.Mode.TRIANGLES, false, false, out ->
                            disc(sky(pass, view, out), frame, center, radius * .3, radius * .12, 40, tint(blink, 0xd374ff)));
                    pass.draw(texture(OPAQUE), VertexFormat.Mode.TRIANGLES, true, false, out ->
                            disc(sky(pass, view, out), frame, center, radius * .041, radius * .101, 32, 0xff08040c));
                }
            } else {
                pass.draw(texture(LUNAR), VertexFormat.Mode.TRIANGLES, true, false, out ->
                        lunar(sky(pass, view, out), frame, center, radius, sections, e));
            }
        });
    }

    private static void eclipseAtmosphere(Surface out, Eclipse e) {
        var frame = new Frame(new Vec3(0, 0, 1), new Vec3(1, 0, 0), UP);
        int slices = 32, rows = 7;
        for (int y = 0; y < rows; y++) for (int x = 0; x < slices; x++) {
            double a = x * Math.TAU / slices, b = (x + 1) * Math.TAU / slices;
            double c = y * Math.PI / (2 * rows), d = (y + 1) * Math.PI / (2 * rows);
            int tintLow = tint(e.darkness() * smooth(c, 0, .97) * .82, 0x130c24);
            int tintHigh = tint(e.darkness() * smooth(d, 0, .97) * .82, 0x130c24);
            var low = frame.sky(a, c, SPHERE);
            var lowNext = frame.sky(b, c, SPHERE);
            var high = frame.sky(a, d, SPHERE);
            var highNext = frame.sky(b, d, SPHERE);
            out.vertex(low, 0, 0, tintLow);
            out.vertex(lowNext, 1, 0, tintLow);
            out.vertex(highNext, 1, 1, tintHigh);
            out.vertex(low, 0, 0, tintLow);
            out.vertex(highNext, 1, 1, tintHigh);
            out.vertex(high, 0, 1, tintHigh);
        }
    }

    private static void prominences(Surface out, Frame frame, Vec3 center, double r, Eclipse e, boolean abyss, boolean reduced) {
        int count = reduced ? 5 : 10;
        for (int i = 0; i < count; i++) {
            double a = i * GOLDEN + e.age * .0011;
            double span = .07 + noise(4386, i) * .15;
            double height = r * (.05 + noise(9623, i) * .083);
            int color = tint(e.scene * (.48 + .36 * e.cover), abyss ? 0xd886ff : 0xffb573);
            for (int j = 0; j < 9; j++) {
                double u = j / 9., v = (j + 1) / 9.;
                double x = a + (u - .5) * span, y = a + (v - .5) * span;
                double low = r + height * Math.sin(u * Math.PI), high = r + height * Math.sin(v * Math.PI);
                double width = .05 + Math.sin(Math.PI * u) * .29;
                quad(out, rim(frame, center, x, low - width), rim(frame, center, y, high - width),
                        rim(frame, center, y, high + width), rim(frame, center, x, low + width), u, 0, v, 1, color);
            }
        }
    }

    private static Vec3 rim(Frame frame, Vec3 center, double angle, double radius) {
        return frame.point(center, radius * Math.cos(angle), radius * Math.sin(angle), 0);
    }

    private static void lunar(Surface out, Frame frame, Vec3 center, double radius, int sections, Eclipse e) {
        int bands = sections / 4;
        for (int j = 0; j < bands; j++) for (int i = 0; i < sections; i++) {
            double u = (double) j / bands, v = (double) (j + 1) / bands;
            double a = i * Math.TAU / sections, b = (i + 1) * Math.TAU / sections;
            lunarVertex(out, frame, center, radius, u, a, e);
            lunarVertex(out, frame, center, radius, v, a, e);
            lunarVertex(out, frame, center, radius, v, b, e);
            lunarVertex(out, frame, center, radius, u, a, e);
            lunarVertex(out, frame, center, radius, v, b, e);
            lunarVertex(out, frame, center, radius, u, b, e);
        }
    }

    private static void lunarVertex(Surface out, Frame frame, Vec3 center, double radius, double r, double angle, Eclipse e) {
        double x = r * Math.cos(angle), y = r * Math.sin(angle);
        double shadow = (1 - smooth(Math.hypot(x - e.separation * 1.32, y + e.separation * .11), .91, 1.27)) * e.scene;
        int red = (int)(240 - shadow * 60), green = (int)(238 - shadow * 145), blue = (int)(255 - shadow * 202);
        out.vertex(frame.point(center, radius * x, radius * y, 0), .5 + x * .5, .5 + y * .5,
                0xff000000 | red << 16 | green << 8 | blue);
    }

    private static void drawPresence(Matrix4f view, Frame f, double age) {
        double reveal = smooth(age, BREACH, 1414) * (1 - smooth(age, CLOSE, TRUTH));
        if (reveal < .003) return;
        var at = f.forward().scale(SPHERE);
        CinematicRenderPipeline.drawCosmicSky(pass -> {
            pass.draw(texture(UNKNOWN_SHADOW), VertexFormat.Mode.TRIANGLES, false, false, out ->
                    disc(sky(pass, view, out), f, at, 33 * reveal, 27, 64, tint(reveal * .86, 0xe3b3ff)));
            var drift = at.add(f.up().scale(Math.sin(age * .014) * .9));
            pass.draw(texture(PRESENCE), VertexFormat.Mode.TRIANGLES, false, false, out ->
                    disc(sky(pass, view, out), f, drift, 27 * reveal, 34, 44, tint(reveal, 0xe6d4f4)));
            double eyes = smooth(age, 1452, 1467) * (1 - smooth(age, 1493, 1518));
            if (eyes > .005) pass.draw(texture(PRESENCE_EYES), VertexFormat.Mode.TRIANGLES, false, false, out ->
                    disc(sky(pass, view, out), f, drift, 27 * reveal, 34, 44, tint(eyes * reveal, 0xe6b2ff)));
        });
    }

    static Frame bearing(long seed) {
        double a = noise(seed, 17) * Math.TAU;
        return Frame.facing(new Vec3(Math.cos(a), .30 + noise(seed, 18) * .82, Math.sin(a)));
    }

    private static void rift(Matrix4f view, Frame f, long seed, double phase, int stage, double gain, boolean end, boolean reduced) {
        double spread = Math.toRadians(30 + stage * 30) * .5;
        double length = smooth(phase, .015, .28) * (1 - .25 * smooth(phase, .79, 1));
        double opening = smooth(phase, .17, .42) * (1 - smooth(phase, .72, .97));
        int segments = reduced ? 24 : CinematicMaterials.cinematic() ? 56 : 40;
        CinematicRenderPipeline.drawCosmicSky(pass -> {
            if (opening > .002) pass.draw(texture(RIFT_DEPTH), VertexFormat.Mode.TRIANGLES, false, false, out -> {
                var surface = sky(pass, view, out);
                tearStrip(surface, f, seed, spread * length, opening, phase, 0, segments, tint(gain, 0xc8a2fa));
                tearStrip(surface, f, seed, spread * length * .96, opening * .49, phase, 3, segments,
                        tint(gain * .56, 0x4c1d70));
            });
            pass.draw(texture(RIFT_EDGE), VertexFormat.Mode.TRIANGLES, false, false, out -> {
                var surface = sky(pass, view, out);
                int tint = tint(Math.min(1, gain * 1.18) * (1 - .73 * smooth(phase, .93, 1)), 0xffe3ff);
                tearStrip(surface, f, seed, spread * length, opening, phase, -1, segments, tint);
                tearStrip(surface, f, seed, spread * length, opening, phase, 1, segments, tint);
                for (int i = 0; i < stage + 1; i++) {
                    double branch = smooth(phase, .09 + i * .045, .32 + i * .05) * length;
                    var fork = Frame.facing(f.sky((i % 2 == 0 ? 1 : -1) * spread * (.21 + i * .08), .10 * (i - 1), 1));
                    tearStrip(surface, fork, seed + (i + 1) * 80, spread * .41 * branch, opening * .14,
                            phase, i % 2 == 0 ? 1 : -1, segments / 2, tint(gain * .67, 0xeaaaff));
                }
            });
            if (opening > .05 && (!reduced || end)) pass.draw(texture(RIFT_DEPTH), VertexFormat.Mode.TRIANGLES, false, false, out -> {
                var surface = sky(pass, view, out);
                int count = end ? 10 + stage * 8 : 6 + stage * 3;
                for (int i = 0; i < count; i++) {
                    double x = (noise(seed, i + 58) * 2 - 1) * spread * length;
                    double side = (i & 1) == 0 ? -1 : 1;
                    double y = ridge(seed, x, 0) + side * opening * (.08 + .30 * noise(seed, i + 122));
                    var pos = f.sky(x, y, SPHERE - (i % 5) * 4);
                    prism(surface, f, pos, (end ? 2.8 : 1.2) * (.35 + noise(seed, i)), i * GOLDEN + phase * 5,
                            tint(gain * opening, i % 3 == 0 ? 0xe7adff : 0x9a6ab8));
                }
            });
        });
    }

    private static double ridge(long seed, double x, double bend) {
        double drift = noise(seed, 5) * 6;
        double sample = (x * .38 + noise(seed, 95) * .33) * (profile.length - 1);
        int i = (int)Math.floor(sample);
        float a = profile[Math.floorMod(i, profile.length)];
        float b = profile[Math.floorMod(i + 1, profile.length)];
        return x * (.27 + bend) + .064 * Math.sin(9 * x + drift)
                + .034 * Math.sin(23 * x + drift) + .095 * (a + (b - a) * (sample - i));
    }

    private static void tearStrip(Surface out, Frame f, long seed, double extent, double opening, double phase,
                                  int edge, int count, int tint) {
        for (int i = 0; i < count; i++) {
            double t = (double) i / count, v = (double) (i + 1) / count;
            double a = extent * (2 * t - 1), b = extent * (2 * v - 1);
            double y = ridge(seed, a, edge == 3 ? .075 : 0), z = ridge(seed, b, edge == 3 ? .075 : 0);
            double wa = opening * width(seed, t), wb = opening * width(seed, v);
            double la = -wa, lb = -wb, ha = wa, hb = wb;
            if (Math.abs(edge) == 1) {
                double ea = .0024 + .026 * width(~seed, t) + .004 * Math.sin(i + phase * 24);
                double eb = .0024 + .026 * width(~seed, v) + .004 * Math.sin(i + 1 + phase * 24);
                la = edge * wa - ea; lb = edge * wb - eb;
                ha = edge * wa + ea; hb = edge * wb + eb;
            }
            double scroll = phase * (edge == 3 ? .91 : .31);
            double repeat = edge == 0 || edge == 3 ? 3.1 : 1;
            quad(out, f.sky(a, y + la, SPHERE), f.sky(b, z + lb, SPHERE), f.sky(b, z + hb, SPHERE),
                    f.sky(a, y + ha, SPHERE), t * repeat + scroll, 0, v * repeat + scroll, 1, tint);
        }
    }

    private static double width(long seed, double t) {
        return Math.pow(Math.sin(Math.PI * t), .69) * (.085 + .079 * Math.abs(Math.sin(t * 24 + noise(seed, 9) * 7)));
    }

    private static void pulseSky(Matrix4f view, Frame f, double phase, double gain, int stage, boolean reduced) {
        double wave = smooth(phase, .22, .84) * 2.84;
        CinematicRenderPipeline.drawCosmicSky(pass -> {
            if (phase < .31) pass.draw(texture(CORONA), VertexFormat.Mode.TRIANGLES, false, false, out -> {
                double charge = smooth(phase, 0, .19) * (1 - smooth(phase, .23, .31));
                double r = 14 - 10 * smooth(phase, .07, .22);
                disc(sky(pass, view, out), f, f.forward().scale(SPHERE), r, r, 40, tint(charge * gain, 0xccb2ff));
            });
            if (wave < .03) return;
            pass.draw(texture(FLOW), VertexFormat.Mode.TRIANGLES, false, false, out -> {
                var surface = sky(pass, view, out);
                int n = reduced ? 40 : 84;
                for (int i = 0; i < n; i++) {
                    double a = i * Math.TAU / n, b = (i + 1) * Math.TAU / n;
                    double thickness = .11 + stage * .034;
                    quad(surface, waveVertex(f, a, wave - thickness), waveVertex(f, b, wave - thickness),
                            waveVertex(f, b, wave), waveVertex(f, a, wave), i * 6. / n, 0, (i + 1) * 6. / n, 1,
                            tint(gain * (1 - smooth(phase, .66, .93)), 0xdecdff));
                }
            });
        });
    }

    private static Vec3 waveVertex(Frame f, double a, double r) {
        r += Math.sin(a * 5 + r * 2) * .036;
        return f.point(Vec3.ZERO, SPHERE * Math.sin(r) * Math.cos(a), SPHERE * Math.sin(r) * Math.sin(a), SPHERE * Math.cos(r));
    }
}