package com.bich.shenron.client.renderer;

import com.bich.shenron.world.altar.CovenantClientConfig;
import com.bich.shenron.world.fracture.FracturePacket.Effect;
import com.bich.shenron.world.fracture.FracturePacket.Kind;
import com.bich.shenron.world.fracture.FracturePacket.Track;
import com.bich.shenron.world.fracture.PhenomenonRules;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

import static com.bich.shenron.client.renderer.CosmicMesh.*;
import static com.bich.shenron.client.renderer.CosmicMesh.Map.*;
import static com.bich.shenron.world.fracture.FractureField.*;
import static com.bich.shenron.world.fracture.FractureTimeline.smooth;

final class CosmicWorld {
    private static final int COLD = 0xc2a0ff, WHITE = 0xf5edff, STORM_BLUE = 0x9188ff;
    private static final Frame HORIZONTAL = new Frame(UP, new Vec3(1, 0, 0), new Vec3(0, 0, 1));

    private CosmicWorld() {}

    static boolean handles(Kind kind) {
        return switch (kind) {
            case RETURN, CRACK, BLACK_SUN, VOID_THUNDERSTORM, ABYSS_LIGHTNING, SKY_PULSE, DISTORTION,
                    VOID_HEARTBEAT, VOID_SINGULARITY, DRAGON_AFTERIMAGE, ABYSSAL_WATCHER, REALITY_COLLAPSE -> true;
            default -> false;
        };
    }

    record Bolt(Vec3[] main, Vec3[][] forks, Vec3[] streamer) {
        static Bolt make(Track track, long seed, int lane, int stage) {
            Vec3[] path = channel(track, seed, lane, stage);
            var frame = Frame.facing(track.to().subtract(track.from()));
            Vec3[][] forks = new Vec3[2 + stage * 2][];
            for (int i = 0; i < forks.length; i++) {
                int key = i + lane * 31;
                int node = 1 + (int)(noise(seed, key + 75) * (path.length - 3));
                Vec3 start = path[node];
                double angle = noise(seed, key + 100) * Math.TAU;
                double length = (1.9 + 4.8 * noise(~seed, key)) * (.78 + stage * .16);
                Vec3 end = frame.point(start, Math.cos(angle) * length, Math.sin(angle) * length, length * .74);
                forks[i] = channel(new Track(start, end, track.delay()), ~seed, key, stage);
            }
            var streamer = channel(new Track(track.to(), track.to().add(.4, 3 + stage * .5, -.35), track.delay()),
                    seed + 113, lane, stage);
            return new Bolt(path, forks, streamer);
        }
    }

    static void draw(PoseStack pose, ClientLevel level, Effect e, PhenomenonPresentation.State state, Vec3 eye,
                     double age, double gain, boolean detail) {
        var at = e.origin();
        int stage = PhenomenonRules.stage(e.energyMask());
        double phase = age / e.duration();
        switch (e.kind()) {
            case CRACK -> {
                if (level.dimension() == Level.NETHER) ceiling(pose, level, at, state.seed, phase, gain, stage, false);
                strikes(pose, level, e, state, eye, age, gain, detail);
            }
            case SKY_PULSE -> {
                if (level.dimension() == Level.NETHER) ceiling(pose, level, at, state.seed, phase, gain, stage, true);
                double t = (phase - .28) / .54;
                if (level.dimension() != Level.NETHER && t > 0 && t < 1) groundWave(pose, level, at, t * MAX_WAVE, gain * (1 - t) * .46, state.seed, detail);
            }
            case VOID_THUNDERSTORM -> {
                storm(pose, e, age, gain, state.seed, stage, detail);
                strikes(pose, level, e, state, eye, age, gain, detail);
            }
            case ABYSS_LIGHTNING -> strikes(pose, level, e, state, eye, age, gain, detail);
            case DISTORTION -> {
                if (CovenantClientConfig.REALITY_DISTORTION.get()) distortion(pose, at.add(0, 1, 0), age, gain, state.seed, detail);
            }
            case VOID_HEARTBEAT -> heartbeat(pose, level, e, age, gain, detail);
            case VOID_SINGULARITY -> singularity(pose, level, at, eye, age, gain, phase, state.seed, detail);
            case DRAGON_AFTERIMAGE -> dragon(pose, at, age, phase, gain, detail);
            case ABYSSAL_WATCHER -> gaze(pose, level, e, state, age, gain, detail);
            case REALITY_COLLAPSE -> {
                columns(pose, level, at, age, gain * (1 - smooth(phase, .33, .53)), state.seed, detail);
                strikes(pose, level, e, state, eye, age, gain, detail);
                double collapse = collapseGravity(phase);
                if (collapse > .01) singularity(pose, level, at.add(0, 9, 0), eye, age, gain * collapse, phase, state.seed, detail);
                heartbeat(pose, level, e, age, gain, detail);
            }
            default -> { }
        }
    }

    private static void storm(PoseStack pose, Effect e, double age, double gain, long seed, int stage, boolean detail) {
        var at = e.origin();
        double hot = 0;
        for (int i = 0; i < e.phenomenon().tracks().size(); i++) {
            var track = e.phenomenon().tracks().get(i);
            double t = age - impact(track);
            if (e.phenomenon().fired(i) && t >= 0 && t < 5) hot = Math.max(hot, 1 - smooth(t, .25, 5));
        }
        double flash = CovenantClientConfig.REALITY_REDUCED_FLASH.get() ? .16 : .54;
        int layers = detail ? (CinematicMaterials.cinematic() ? 5 : 4) : 2;
        int n = detail ? 9 : 6;
        var out = world(pose, STORM);
        for (int l = layers - 1; l >= 0; l--) {
            var wind = wind(seed + l, age, at).scale(age * (.056 + l * .023));
            double radius = 68 + stage * 14 + l * 12;
            var center = at.add(wind.x, 37 + l * 11, wind.z);
            int tint = tint(gain * (.92 - l * .09), lerpColor(0x9b87b7, 0xf1dfff, hot * flash));
            for (int y = 0; y < n; y++) for (int x = 0; x < n; x++) {
                double u = (double)x / n, v = (double)y / n, a = (double)(x + 1) / n, b = (double)(y + 1) / n;
                quad(out, cloud(center, radius, seed + l, u, v), cloud(center, radius, seed + l, a, v),
                        cloud(center, radius, seed + l, a, b), cloud(center, radius, seed + l, u, b), u, v, a, b, tint);
            }
        }
    }

    private static Vec3 cloud(Vec3 center, double radius, long seed, double u, double v) {
        double x = u * 2 - 1, z = v * 2 - 1;
        double dome = 1 - x * x - z * z;
        return center.add(x * radius, 15 * dome + 7 * Math.sin(x * 4.3 + noise(seed, 3) * Math.PI)
                * Math.cos(z * 4.8), z * radius);
    }

    private static void ceiling(PoseStack pose, ClientLevel level, Vec3 at, long seed, double phase, double gain,
                                int stage, boolean pulse) {
        var bearing = CosmicSky.bearing(seed);
        Vec3 along = bearing.right();
        Vec3 across = along.cross(UP);
        var frame = new Frame(across, along, UP);
        double width = 9 + 4 * stage;
        double travel = smooth(phase, .14, .61);
        var out = world(pose, pulse ? FLOW : RIFT_EDGE);
        int segments = 30;
        if (pulse) {
            double radius = 1.4 + travel * (13 + stage * 6);
            for (int i = 0; i < segments * 2; i++) {
                double a = i * Math.TAU / (segments * 2), b = (i + 1) * Math.TAU / (segments * 2);
                var p = roof(level, at.add(Math.cos(a) * radius, 0, Math.sin(a) * radius));
                var q = roof(level, at.add(Math.cos(b) * radius, 0, Math.sin(b) * radius));
                var r = roof(level, at.add(Math.cos(b) * (radius + 1.1), 0, Math.sin(b) * (radius + 1.1)));
                var s = roof(level, at.add(Math.cos(a) * (radius + 1.1), 0, Math.sin(a) * (radius + 1.1)));
                if (p != null && q != null && r != null && s != null && Math.abs(p.y - r.y) < 1.1 && Math.abs(q.y - s.y) < 1.1)
                    quad(out, p, q, r, s, i * .13, 0, (i + 1) * .13, 1, tint(gain * Math.sin(travel * Math.PI), 0xffa379));
            }
            return;
        }
        for (int i = 0; i < segments; i++) {
            double u = (double)i / segments, v = (double)(i + 1) / segments;
            double size = .13 + travel * .45 * Math.sin(Math.PI * u);
            double x = (u - .5) * width, z = (v - .5) * width;
            double y0 = Math.sin(u * 21 + noise(seed, 71) * 4) * .9 + .7 * Math.cos(u * 8);
            double y1 = Math.sin(v * 21 + noise(seed, 71) * 4) * .9 + .7 * Math.cos(v * 8);
            var a = roof(level, frame.point(at, x, 0, y0 - size));
            var b = roof(level, frame.point(at, z, 0, y1 - size));
            var c = roof(level, frame.point(at, z, 0, y1 + size));
            var d = roof(level, frame.point(at, x, 0, y0 + size));
            if (a != null && b != null && c != null && d != null && Math.abs(a.y - b.y) <= 1)
                quad(out, a, b, c, d, u * 2, 0, v * 2, 1, tint(gain * .89, 0xff9d78));
        }
    }

    private static Vec3 roof(ClientLevel level, Vec3 sample) {
        var cell = BlockPos.containing(sample);
        if (!level.hasChunkAt(cell)) return null;
        for (int dy = 0; dy < 8; dy++) {
            var above = cell.offset(0, dy - 2, 0);
            if (level.getBlockState(above).isCollisionShapeFullBlock(level, above) && level.isEmptyBlock(above.below()))
                return new Vec3(sample.x, above.getY() - .025, sample.z);
        }
        return null;
    }

    private static void strikes(PoseStack pose, ClientLevel level, Effect e, PhenomenonPresentation.State state,
                                Vec3 eye, double age, double gain, boolean detail) {
        var kind = e.kind();
        boolean storm = kind == Kind.VOID_THUNDERSTORM, rupture = kind == Kind.CRACK;
        int lane = 0;
        for (var track : e.phenomenon().tracks()) {
            int i = lane++;
            double t = state.strikeAge(e, i, age);
            if (t < -LEAD_TICKS || t > 104 || !level.hasChunkAt(BlockPos.containing(track.to()))) continue;
            int rgb = storm ? STORM_BLUE : COLD;
            if (track.hazardous()) {
                double warning = smooth(t, -LEAD_TICKS, -34) * (1 - smooth(t, 0, 3));
                if (warning > .005) groundPatch(pose, level, track.to(), storm ? SPLASH : rupture ? RIP : com.bich.shenron.world.fracture.FractureField.BOLT,
                        WARNING, Math.max(.25, gain) * warning, rgb, .016);
            }
            boolean fired = e.phenomenon().fired(i);
            if (t < 0) {
                if (rupture || t < -6 || !track.hazardous()) continue;
                var bolt = state.bolt(i);
                tube(world(pose, CosmicMesh.Map.BOLT), bolt.streamer, .038, 4, smooth(t, -6, 0), tint(gain * .74, rgb));
                tube(world(pose, CosmicMesh.Map.BOLT), bolt.main, .032, 4, smooth(t, -4, 0) * .94, tint(gain * .53, rgb));
                continue;
            }
            if (!fired) continue;
            if (t < 11) CinematicLights.fx(track, "lightning", track.to(), rgb,
                    gain * .89 * (1 - smooth(t, 2, 11)), 23);
            if (!rupture && t < 8) {
                var bolt = state.bolt(i);
                double stroke = Math.max(1 - smooth(t, .8, 2.7), .62 * smooth(t, 3, 3.6) * (1 - smooth(t, 4.3, 7.6)));
                double contrast = CovenantClientConfig.REALITY_REDUCED_FLASH.get() ? .65 : 1;
                var plasma = frame(world(pose, BOLT_ATLAS), (int)(t * 2.4));
                tube(plasma, bolt.main, .38, 6, 1, tint(gain * stroke * contrast * .57, rgb));
                var out = world(pose, CosmicMesh.Map.BOLT);
                tube(out, bolt.main, .105, 6, 1, tint(Math.max(.40, gain) * stroke, WHITE));
                int branches = detail && eye.distanceToSqr(track.to()) <= CovenantClientConfig.REALITY_LIGHTNING.get().range
                        * CovenantClientConfig.REALITY_LIGHTNING.get().range ? bolt.forks.length : 2;
                for (int j = 0; j < branches; j++) {
                    var branch = bolt.forks[j];
                    if (visibleBranch(level, branch))
                        tube(out, branch, .06, 4, 1, tint(gain * stroke * .78, rgb));
                }
            }
            if (track.hazardous()) impactMesh(pose, level, track.to(), t, gain, rgb, state.seed + i, detail);
        }
    }

    private static boolean visibleBranch(ClientLevel level, Vec3[] points) {
        if (!loaded(level, points[0], points[points.length - 1])) return false;
        for (int i = 1; i < points.length; i++)
            if (!clear(level, points[i - 1], points[i])) return false;
        return true;
    }

    private static void impactMesh(PoseStack pose, ClientLevel level, Vec3 at, double t, double gain, int rgb, long seed, boolean detail) {
        var surface = StrikeSurface.at(level, at);
        boolean water = surface == StrikeSurface.WATER;
        double scar = gain * (1 - smooth(t, 39, 104));
        if (scar > .01 && !water) groundPatch(pose, level, at, 2.07, SCORCH, scar, 0xffffff, .043);
        if (t < 18) groundWave(pose, level, at, .65 + t * .31, gain * (1 - t / 18), seed, false);
        if (t >= 29) return;
        var out = world(pose, water ? FLOW : RIFT_DEPTH);
        int count = detail ? 13 : 6;
        for (int i = 0; i < count; i++) {
            double speed = .09 + noise(seed, 51 + i) * .14;
            double yaw = i * GOLDEN + noise(seed, i);
            var point = at.add(Math.cos(yaw) * speed * t, Math.max(0, t * (.16 + .43 * noise(seed, i + 80)) - .018 * t * t),
                    Math.sin(yaw) * speed * t);
            if (point.y > at.y + .06)
                prism(out, HORIZONTAL, point, .12 + noise(seed, i + 24) * .22, yaw + t * .18,
                        tint(gain * (1 - t / 29), water ? 0x81dfff : surface.materialColor));
        }
        if (!water && t >= 1 && t < 12) {
            out = world(pose, CosmicMesh.Map.BOLT);
            for (int j = 0; j < 3; j++) {
                double a = j * GOLDEN + noise(seed, j) * 4;
                var probe = at.add(Math.cos(a) * (1 + t * .23), 1, Math.sin(a) * (1 + t * .23));
                var target = ground(level, probe, 3);
                if (target != null && clear(level, at.add(0, .11, 0), target.add(0, .11, 0)))
                    tube(out, new Vec3[]{at.add(0, .15, 0), at.lerp(target, .43).add(.14, .24, -.14),
                            target.add(0, .12, 0)}, .039, 4, 1, tint(gain * (1 - t / 12), rgb));
            }
        }
    }

    private static void gaze(PoseStack pose, ClientLevel level, Effect e, PhenomenonPresentation.State state,
                             double age, double gain, boolean detail) {
        var track = e.phenomenon().tracks().isEmpty() ? null : e.phenomenon().tracks().getFirst();
        Vec3 direction = track == null ? new Vec3(0, -.3, 1) : track.to().subtract(track.from()).normalize();
        double t = track == null ? -90 : state.strikeAge(e, 0, age);
        if (track != null && t < -LEAD_TICKS && level.getEntity(e.actorId()) instanceof net.minecraft.world.entity.LivingEntity target) {
            var tracking = target.getEyePosition((float)(age - Math.floor(age))).subtract(track.from()).normalize();
            direction = tracking.lerp(direction, smooth(t, -70, -LEAD_TICKS)).normalize();
        }
        double open = smooth(age, 0, 34) * (1 - smooth(age, e.duration() - 28, e.duration()));
        var frame = Frame.facing(direction);
        Vec3 pupil = track == null ? e.origin() : track.from();
        Vec3 eye = pupil.subtract(direction.scale(2.6));
        double charge = smooth(t, -LEAD_TICKS, -5) * (1 - smooth(t, 0, 6));
        sphere(world(pose, RIFT_DEPTH), frame, eye, 7.6 * open, .39, detail ? 28 : 16, tint(gain * .92, 0x5e2976));
        disc(world(pose, IRIS), frame, pupil, (2.7 + charge * 1.2) * open, 2.3 * open, 56,
                tint(gain, lerpColor(0xd799ff, WHITE, charge)));
        disc(horizon(pose), frame, pupil.add(direction.scale(.06)), (.76 - .31 * charge) * open,
                1.94 * open, 44, 0xff07040a);
        if (track == null || t < -LEAD_TICKS || t > 104) return;
        if (t < 3) groundPatch(pose, level, track.to(), GAZE, WARNING, Math.max(.27, gain) * charge, 0xff8be1, .019);
        if (t < 0 || !e.phenomenon().fired(0)) return;
        if (t < 13) {
            double beam = gain * (1 - smooth(t, 3, 13));
            var out = world(pose, FLOW);
            Vec3[] path = {pupil, pupil.lerp(track.to(), .54), track.to()};
            tube(out, path, .49, 9, 1, tint(beam, 0xf3afff));
            tube(world(pose, CosmicMesh.Map.BOLT), path, .16, 7, 1, tint(beam, WHITE));
        }
        impactMesh(pose, level, track.to(), t, gain, COLD, state.seed, detail);
    }

    private static void heartbeat(PoseStack pose, ClientLevel level, Effect e, double age, double gain, boolean detail) {
        double first = age - pulse(e.kind(), e.duration());
        if (first < 0 && first >= -LEAD_TICKS) {
            groundPatch(pose, level, e.origin(), 9 + 7 * smooth(first, -LEAD_TICKS, 0), WARNING,
                    Math.max(.22, gain) * smooth(first, -LEAD_TICKS, -26), COLD, .017);
        }
        for (int i = 0; i < 2; i++) {
            double r = waveRadius(age, pulse(e.kind(), e.duration()) + i * SECOND_BEAT);
            if (r >= 0 && r <= MAX_WAVE)
                groundWave(pose, level, e.origin(), r, gain * (i == 0 ? .64 : 1), e.phenomenon().seed() + i, detail);
        }
    }

    private static void groundWave(PoseStack pose, ClientLevel level, Vec3 at, double radius, double gain, long seed, boolean detail) {
        if (gain < .004) return;
        int segments = detail ? 108 : 54;
        double width = Math.min(FRONT, .37 + radius * .12);
        var out = world(pose, FLOW);
        for (int i = 0; i < segments; i++) {
            double a = i * Math.TAU / segments, b = (i + 1) * Math.TAU / segments;
            Vec3 p = radialGround(level, at, Math.max(.02, radius - width), a);
            Vec3 q = radialGround(level, at, Math.max(.02, radius - width), b);
            Vec3 r = radialGround(level, at, radius + width, b);
            Vec3 s = radialGround(level, at, radius + width, a);
            if (p == null || q == null || r == null || s == null || Math.abs(p.y - r.y) > 3
                    || Math.abs(q.y - s.y) > 3) continue;
            double h = .4 + noise(seed, i) * 1.25;
            quad(out, p.add(0, .026, 0), q.add(0, .026, 0), r.add(0, .034, 0), s.add(0, .034, 0),
                    i * .16, 0, (i + 1) * .16, 1, tint(gain, COLD));
            quad(out, s.add(0, .03, 0), r.add(0, .03, 0), r.add(0, h, 0), s.add(0, h, 0),
                    i * .16, 0, (i + 1) * .16, 1, tint(gain * .64, WHITE));
        }
    }

    private static Vec3 radialGround(ClientLevel level, Vec3 at, double r, double a) {
        return ground(level, at.add(r * Math.cos(a), r < 9 ? 2 : 10, r * Math.sin(a)), r < 9 ? 5 : 28);
    }

    private static Vec3 ground(ClientLevel level, Vec3 probe, int depth) {
        double y = floor(level, probe, depth);
        return Double.isFinite(y) ? new Vec3(probe.x, y, probe.z) : null;
    }

    private static void groundPatch(PoseStack pose, ClientLevel level, Vec3 at, double radius, Map map, double gain,
                                    int rgb, double lift) {
        if (gain < .005) return;
        var out = world(pose, map);
        int n = radius > 7 ? 10 : radius > 3 ? 8 : 5;
        for (int x = 0; x < n; x++) for (int y = 0; y < n; y++) {
            double u = (double)x / n, v = (double)y / n, s = (double)(x + 1) / n, t = (double)(y + 1) / n;
            var p = decalPoint(level, at, radius, u, v, lift);
            var q = decalPoint(level, at, radius, s, v, lift);
            var r = decalPoint(level, at, radius, s, t, lift);
            var b = decalPoint(level, at, radius, u, t, lift);
            if (p != null && q != null && r != null && b != null && Math.abs(p.y - r.y) < 1.1
                    && Math.abs(q.y - b.y) < 1.1) quad(out, p, q, r, b, u, v, s, t, tint(gain, rgb));
        }
    }

    private static Vec3 decalPoint(ClientLevel level, Vec3 at, double radius, double u, double v, double lift) {
        var sample = ground(level, at.add((u * 2 - 1) * radius, 1.5, (v * 2 - 1) * radius), 4);
        return sample == null ? null : sample.add(0, lift, 0);
    }

    private static void distortion(PoseStack pose, Vec3 at, double age, double gain, long seed, boolean detail) {
        double oscillation = Math.sin(age * .116) + .29 * Math.sin(age * .219);
        var frame = Frame.facing(new Vec3(.3 + .19 * oscillation, .11, 1));
        var out = world(pose, FLOW);
        int layers = detail ? 4 : 2;
        for (int i = 0; i < layers; i++) {
            double tilt = i * .72 + age * .018;
            Frame fold = new Frame(frame.forward(), frame.right().yRot((float)tilt), frame.up());
            accretion(out, fold, at, 2 + i * .69, 7.8, .24 + .11 * i, tilt, age, detail ? 48 : 28,
                    tint(gain * (.64 - i * .078), COLD));
        }
        shards(pose, frame, at, age, gain * .85, seed, detail ? 17 : 8, 8);
    }

    private static void singularity(PoseStack pose, ClientLevel level, Vec3 at, Vec3 eye, double age, double gain, double phase,
                                    long seed, boolean detail) {
        double active = singularityScale(phase);
        double radius = CORE_RADIUS * active;
        if (radius < .14) return;
        Frame frame = Frame.facing(new Vec3(.30, .86, .46));
        sphere(horizon(pose), frame, at, radius, 1, detail ? 28 : 16, 0xff000000);
        var out = world(pose, ACCRETION);
        accretion(out, frame, at, radius * 1.21, 12.8 * active, .32 * active, age * .038, age,
                detail ? 76 : 38, tint(gain * active * .69, 0xe4a2ec));
        var cameraPlane = Frame.facing(eye.subtract(at));
        double apparent = radius * 1.021;
        int segments = detail ? 86 : 54;
        for (int i = 0; i < segments; i++) {
            double a = i * Math.TAU / segments, b = (i + 1) * Math.TAU / segments;
            double inner = apparent * .998, outer = apparent * 1.045;
            var p = cameraPlane.point(at, Math.cos(a) * inner, Math.sin(a) * inner, .21);
            var q = cameraPlane.point(at, Math.cos(b) * inner, Math.sin(b) * inner, .21);
            var r = cameraPlane.point(at, Math.cos(b) * outer, Math.sin(b) * outer, .21);
            var s = cameraPlane.point(at, Math.cos(a) * outer, Math.sin(a) * outer, .21);
            quad(out, p, q, r, s, a + age * .06, 0, b + age * .06, 1, tint(gain * .91, 0xffe6e8));
        }
        shards(pose, frame, at, age, active * gain, seed, detail ? 30 : 12, DRAW * .92);
        if (phase > .83 && phase < .97) groundWave(pose, level, at, 6 + (phase - .83) * 162,
                gain * (1 - smooth(phase, .87, .97)), seed, detail);
    }

    private static void accretion(Surface out, Frame plane, Vec3 at, double inner, double outer, double height,
                                  double rotation, double age, int n, int tint) {
        for (int i = 0; i < n; i++) {
            double a = i * Math.TAU / n, b = (i + 1) * Math.TAU / n;
            for (int side = -1; side <= 1; side += 2) {
                double thickness = height * side;
                var p = orbit(plane, at, a, inner, thickness, age);
                var q = orbit(plane, at, b, inner, thickness, age);
                var r = orbit(plane, at, b, outer, thickness * .19, age);
                var s = orbit(plane, at, a, outer, thickness * .19, age);
                quad(out, p, q, r, s, (a + rotation) * 1.3, 0, (b + rotation) * 1.3, 1, tint);
            }
        }
    }

    private static Vec3 orbit(Frame plane, Vec3 at, double a, double radius, double thickness, double age) {
        double wobble = Math.sin(a * 5 - age * .069) * .31 + Math.cos(a * 3 + age * .038) * .24;
        return plane.point(at, Math.cos(a) * radius, Math.sin(a) * radius, thickness + wobble);
    }

    private static void shards(PoseStack pose, Frame frame, Vec3 at, double age, double gain, long seed, int count, double outer) {
        var out = world(pose, RIFT_DEPTH);
        for (int i = 0; i < count; i++) {
            double t = (noise(seed, i) + age * (.006 + .004 * noise(seed, i + 65))) % 1;
            double yaw = i * GOLDEN + t * t * 9;
            double radius = 1 + outer * (1 - t) * (1 - t);
            Vec3 point = orbit(frame, at, yaw, radius, (noise(~seed, i) - .5) * 5 * (1 - t), age);
            prism(out, frame, point, .20 + .62 * noise(seed, i + 15), yaw + age * .04,
                    tint(gain * Math.sin(t * Math.PI), i % 3 == 0 ? WHITE : COLD));
        }
    }

    private static void columns(PoseStack pose, ClientLevel level, Vec3 at, double age, double gain, long seed, boolean detail) {
        if (gain < .01) return;
        for (int i = 0; i < (detail ? 8 : 5); i++) {
            double a = i * GOLDEN, d = 7 + 27 * noise(seed, i);
            var site = ground(level, at.add(Math.cos(a) * d, 11, Math.sin(a) * d), 29);
            if (site == null) continue;
            var out = world(pose, FLOW);
            double lift = 4 + 13 * smooth(age, 20 + i * 6, 110 + i * 5);
            var point = site.add(Math.cos(age * .046 + i) * .78, lift, Math.sin(age * .046 + i) * .78);
            tube(out, new Vec3[]{site, site.lerp(point, .52).add(.8, 0, -.6), point}, .51, 6, 1, tint(gain, COLD));
            prism(world(pose, RIFT_DEPTH), HORIZONTAL, point, 1.64, age * .072 + i, tint(gain, WHITE));
        }
    }

    static Vec3 dragonPoint(Vec3 at, double phase) {
        double a = (phase - .46) * 4.4;
        return at.add(46 * Math.sin(a), 7 * Math.sin(a * 1.5) + 12 * phase * phase, 32 * Math.cos(a * 1.08));
    }

    private static void dragon(PoseStack pose, Vec3 at, double age, double phase, double gain, boolean detail) {
        double dissolve = smooth(phase, .78, .98);
        Vec3 now = dragonPoint(at, phase), next = dragonPoint(at, phase + .015);
        FractureAssets.model(pose, FractureAssets.DRAGON, now, 1.45, OverworldPhenomenaRenderer.face(now, next),
                .33 * Math.sin((phase - .46) * 4.4), age, gain * (1 - dissolve) * .86,
                0xc8b6ef, 1.28, LightTexture.FULL_BRIGHT);
        int echoes = CinematicMaterials.reduced() ? 0 : detail ? 3 : 2;
        for (int i = 1; i <= echoes; i++) {
            double f = Math.max(0, phase - i * .025);
            Vec3 tail = dragonPoint(at, f);
            FractureAssets.model(pose, FractureAssets.DRAGON, tail, 1.45,
                    OverworldPhenomenaRenderer.face(tail, dragonPoint(at, f + .015)), .33 * Math.sin((f - .46) * 4.4),
                    age - i * 4, gain * (1 - dissolve) * (.22 / i), 0x997ed9, .53, LightTexture.FULL_BRIGHT);
        }
        if (dissolve > .01) {
            var destination = dragonPoint(at, .97);
            var frame = Frame.facing(next.subtract(now));
            accretion(world(pose, RIFT_EDGE), frame, destination, 1.7 * dissolve, 6 * dissolve, .46,
                    age * .035, age, 44, tint(gain, COLD));
            shards(pose, frame, now, age, gain * dissolve, 9167, detail ? 22 : 9, 7);
        }
    }

    private static int lerpColor(int a, int b, double t) {
        int value = 0;
        for (int shift = 0; shift <= 16; shift += 8)
            value |= (int)((a >> shift & 255) * (1 - t) + (b >> shift & 255) * t) << shift;
        return value;
    }
}