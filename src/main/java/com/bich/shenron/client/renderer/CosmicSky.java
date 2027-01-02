package com.bich.shenron.client.renderer;

import com.bich.shenron.world.altar.CovenantClientConfig;
import com.bich.shenron.world.fracture.FracturePacket;
import com.bich.shenron.world.fracture.PhenomenonRules;
import com.bich.shenron.world.fracture.UnknownGatewayPacket;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.resources.ResourceLocation;

import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.joml.Matrix4f;

import static com.bich.shenron.client.renderer.ShenronVfxGeometry.color;
import static com.bich.shenron.world.fracture.FractureField.*;
import static com.bich.shenron.world.fracture.FractureTimeline.*;

public final class CosmicSky {
    private static final double SPHERE = 94;
    private static final String ROOT = "models/vfx/catastrophe/";
    private static final String DISC = ROOT + "sky_disc.obj", RIFT = ROOT + "rift.obj", VEIL = ROOT + "sky_veil.obj";
    static final List<String> MODELS = List.of(DISC, RIFT, VEIL);
    private static final ResourceLocation SOLAR = GuardianModels.id("textures/fracture/cosmic/photosphere.png");
    private static final ResourceLocation LUNAR = GuardianModels.id("textures/fracture/cosmic/lunar.png");
    private static final ResourceLocation DISK = atlas("disk"), CORONA = atlas("corona"), AURORA = atlas("aurora"),
            SEAM = atlas("rift"), CLOUD = atlas("fog"), EYE = atlas("eye");
    private static final ResourceLocation ABYSSAL_SKY = domainTexture("sculk_sky"),
            DESTRUCTION_SKY = domainTexture("ruin_sky"), ETERNITY_SKY = domainTexture("eternity_sky");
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
        if (UnknownGatewayPacket.suppresses(level, eye)) return 1;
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
            double fade = event.kind() == FracturePacket.Kind.RETURN || event.phenomenon().preview()
                    ? 1 : PhenomenonPresentation.fade(level, partial);
            coverage = Math.max(coverage, obscured * fade);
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
        Vec3 eye = event.getCamera().getPosition();
        if (!CovenantClientConfig.REALITY_EFFECTS.get() || UnknownGatewayPacket.suppresses(level, eye)
                || level.dimension() == Level.NETHER) return;
        var view = new Matrix4f(event.getModelViewMatrix()).m30(0).m31(0).m32(0);
        var eclipse = eclipse(level, eye, partial);
        var effects = FracturePacket.clientEffects(level);
        if (eclipse == null && !effects.iterator().hasNext()) return;
        CinematicRenderPipeline.drawCosmicSky(pass -> {
            for (var active : effects) {
                var e = active.effect();
                if (e.phenomenon() == null) continue;
                double age = active.age(level.getGameTime(), partial);
                double phase = age / e.duration();
                boolean ritual = e.kind() == FracturePacket.Kind.RETURN;
                int range = PhenomenonPresentation.range();
                double gain = ritual ? 1 : envelope(age, e.duration()) * (.55 + .15 * PhenomenonRules.stage(e.energyMask()))
                        * (e.phenomenon().preview() ? 1 : PhenomenonPresentation.fade(level, partial))
                        * (1 - smooth(eye.distanceTo(e.origin()), range * .68, range));
                if (gain < .025) continue;
                long seed = e.phenomenon().seed();
                Vec3 direction = Vec3.directionFromRotation((float)(-24 - 25 * noise(seed, 1)), (float)(360 * noise(seed, 2)));
                int frame = (int)(age / (reduced ? 18 : 9)) & 3;
                switch (e.kind()) {
                    case RETURN -> {
                        var sun = celestial(level, partial, Math.cos(level.getTimeOfDay(partial) * Math.TAU) < 0);
                        var sky = new SkyPose(sun.add(0, .18, 0), SPHERE - 1);
                        double split = smooth(age, BREACH, BREACH + 43) * (1 - smooth(age, CLOSE, TRUTH));
                        layer(pass, view, sky, RIFT, SEAM, 31, 51, frame, .82 * split, 0xeacaff, true);
                        double gaze = smooth(age, ROAR - 32, ROAR) * (1 - smooth(age, ROAR + 60, CLOSE));
                        layer(pass, view, sky, DISC, EYE, 25, 11, frame, .74 * gaze, 0xe8c9ff, true);
                        double restore = smooth(age, TRUTH, TRUTH + 12) * (1 - smooth(age, TRUTH + 16, RETURN_END));
                        layer(pass, view, sky, VEIL, AURORA, 100, 47, frame, .26 * restore, 0xe8defd, true);
                    }
                    case VOID_THUNDERSTORM, BLACK_RAIN -> layer(pass, view, new SkyPose(new Vec3(0, 1, .11), SPHERE),
                            VEIL, CLOUD, 125, 111, frame, gain * .66, 0x4f3678, false);
                    case CRACK, REALITY_COLLAPSE -> {
                        var sky = new SkyPose(direction, SPHERE);
                        double opening = smooth(phase, .04, .31) * (1 - smooth(phase, .73, 1));
                        boolean collapse = e.kind() == FracturePacket.Kind.REALITY_COLLAPSE;
                        layer(pass, view, sky, RIFT, SEAM, collapse ? 40 : 19, collapse ? 57 : 31,
                                frame, gain * opening, 0xf7ceff, true);
                        if (collapse && !reduced) layer(pass, view, new SkyPose(direction.add(.24, .11, 0), SPHERE),
                                RIFT, SEAM, 24, 43, (frame + 1) & 3, .52 * gain * opening, 0xb094f3, true);
                    }
                    case SKY_PULSE, VOID_HEARTBEAT -> {
                        double pulse = e.kind() == FracturePacket.Kind.SKY_PULSE
                                ? Math.max(pulse(age, 48), .60 * pulse(age, 100))
                                : Math.max(pulse(age, 48), .66 * pulse(age, 48 + SECOND_BEAT));
                        layer(pass, view, new SkyPose(direction, SPHERE), VEIL, AURORA, 112, 71,
                                frame, gain * pulse * (reduced ? .32 : .69), 0xe9d9ff, true);
                    }
                    default -> {}
                }
            }
            if (eclipse != null) drawEclipse(pass, view, level, partial, eclipse, reduced);
        });
    }

    static void domain(RenderLevelStageEvent event, DomainClient.View view) {
        double mix = view.reveal() * view.fade() * view.intensity() * CinematicMaterials.atmosphere();
        if (mix < .02) return;
        var matrix = new Matrix4f(event.getModelViewMatrix()).m30(0).m31(0).m32(0);
        var sky = new SkyPose(new Vec3(.14, .72, -.83), SPHERE);
        int frame = (int)(view.age() / 14) & 3;
        var map = switch (view.kind()) {
            case ABYSSAL -> ABYSSAL_SKY;
            case DESTRUCTION -> DESTRUCTION_SKY;
            case ETERNITY -> ETERNITY_SKY;
        };
        CinematicRenderPipeline.drawCosmicSky(pass ->
                layer(pass, matrix, sky, VEIL, map, 134, 109, frame, .72 * mix, 0xffffff, false));
    }

    private static Vec3 celestial(ClientLevel level, float partial, boolean lunar) {
        double angle = level.getTimeOfDay(partial) * Math.TAU + (lunar ? Math.PI : 0);
        double tilt = ShaderPackState.eclipseTilt();
        return new Vec3(-Math.sin(angle), Math.cos(angle) * Math.cos(tilt), -Math.cos(angle) * Math.sin(tilt));
    }

    private static void drawEclipse(CinematicRenderPipeline.SkyPass pass, Matrix4f view, ClientLevel level,
                                    float partial, Eclipse e, boolean reduced) {
        var sky = new SkyPose(celestial(level, partial, e.lunar), SPHERE);
        int frame = (int)(e.age / (reduced ? 21 : 13)) & 3;
        double radius = e.lunar ? 10.2 : 13.4;
        boolean violet = e.stage == 3 || e.ritual;
        double transit = smooth(e.cover, .41, .999);
        if (pass.terrainDepth()) {
            // Iris has already drawn its celestial bodies. The resolved sky pass only touches sky pixels.
            layer(pass, view, sky, VEIL, CLOUD, 135, 104, frame, e.darkness() * .80, 0x120a20, false);
        }
        layer(pass, view, sky, DISC, CORONA, radius * 1.88, radius * 1.88, frame,
                e.scene * (.18 + .68 * transit), violet ? 0xb776ff : 0xffe6c8, true);
        if (!pass.terrainDepth())
            layer(pass, view, sky, DISC, e.lunar ? LUNAR : SOLAR, radius, radius, -1, 1, 0xffffff, false);
        if (e.cover > 0 || Math.abs(e.separation) < 2.12) {
            var disk = sky.offset(e.separation * radius);
            layer(pass, view, disk, DISC, DISK, radius / .81, radius / .81, frame, e.scene, 0x100917, false);
        }
        if (violet && !reduced)
            layer(pass, view, sky, DISC, EYE, radius * .58, radius * .43, frame,
                    .46 * e.scene * smooth(e.cover, .976, .999), 0xcc82ff, true);
    }

    private record SkyPose(Vec3 center, Vec3 right, Vec3 up, Vec3 axis) {
        SkyPose(Vec3 direction, double depth) {
            this(direction.normalize().scale(depth), right(direction), direction.normalize().cross(right(direction)), direction.normalize());
        }

        private static Vec3 right(Vec3 direction) {
            var up = Math.abs(direction.normalize().y) > .99 ? new Vec3(0, 0, 1) : new Vec3(0, 1, 0);
            return up.cross(direction).normalize();
        }

        SkyPose offset(double offset) {
            return new SkyPose(center.add(right.scale(offset)), right, up, axis);
        }
    }

    private static ResourceLocation atlas(String name) {
        return GuardianModels.id("textures/fracture/catastrophe/" + name + ".png");
    }

    private static ResourceLocation domainTexture(String name) {
        return GuardianModels.id("textures/vfx/domain/" + name + ".png");
    }

    private static void layer(CinematicRenderPipeline.SkyPass pass, Matrix4f view, SkyPose pose, String mesh,
                              ResourceLocation texture, double width, double height, int frame, double gain, int rgb, boolean glow) {
        if (gain <= .008) return;
        int tint = color(gain, rgb);
        var corners = SovereignAssetRenderer.corners(mesh);
        pass.draw(texture, VertexFormat.Mode.TRIANGLES, false, glow, out -> {
            for (var p : corners) {
                float x = (float)(pose.center.x + pose.right.x * p.x() * width + pose.up.x * p.y() * height + pose.axis.x * p.z());
                float y = (float)(pose.center.y + pose.right.y * p.x() * width + pose.up.y * p.y() * height + pose.axis.y * p.z());
                float z = (float)(pose.center.z + pose.right.z * p.x() * width + pose.up.z * p.y() * height + pose.axis.z * p.z());
                float u = frame < 0 ? p.u() : (p.u() * .984375F + .0078125F + frame) * .25F;
                pass.vertex(out, view, x, y, z, u, p.v(), tint, true);
            }
        });
    }
}
