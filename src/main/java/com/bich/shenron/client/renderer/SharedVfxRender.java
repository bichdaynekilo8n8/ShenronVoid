package com.bich.shenron.client.renderer;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.LinkedHashMap;

import static com.bich.shenron.client.renderer.SharedVfxArt.*;

/** Geometry kernels submitted through the Foundation's existing sorted native batch. */
final class SharedVfxRender {
    private static final Vec3 UP = new Vec3(0, 1, 0);
    private static final Vec3 X = new Vec3(1, 0, 0);
    private static final Vec3 Z = new Vec3(0, 0, 1);

    private record Sheet(VfxMaterialRegistry material, String path) {}
    private record Face(Vec3 a, Vec3 b, Vec3 c, Vec3 d, Vec3 normal, Uv uv, int first, int second) {}

    record Frame(VfxDirector.Instance instance, VfxDefinition definition, Vec3 at, Vec3 end, Vec3 facing,
                 double age, double progress, double size, double opacity, double release, double bounds) {}

    static Frame frame(VfxDirector.Instance instance, VfxDefinition definition, RenderContext context) {
        var state = instance.shared;
        if (!state.ready) return null;
        double age = context.time() - instance.start;
        double release = instance.release(context.time());
        if (age < 0 || state.expired(definition, (long) age) || release <= 0) return null;
        double opacity = state.intensity(definition, age) * release;
        var source = instance.previous.interpolate(instance.current, context.partialTick());
        var end = state.previousEnd.lerp(state.end, context.partialTick());
        double size = state.size(definition.shared());
        double bounds = switch (definition.shared().kind()) {
            case SLASH, CROSS_SLASH, RADIAL_SLASH, AERIAL_SLASH, PORTAL_RIM, RIFT, SHOCKWAVE, AURA,
                    IMPACT, DEBRIS, SMOKE, ORB, STREAM -> size * 2.6 + 2;
            case BEAM, LIGHTNING, PORTAL_SURFACE -> size * 2 + 1;
        };
        return new Frame(instance, definition, source.position(), end,
                source.transform(new Vec3(0, 0, 1)).subtract(source.position()), age,
                state.progress(definition, age), size, opacity, release, bounds);
    }

    static int draw(MultiBufferSource batch, PoseStack pose, RenderContext context, Frame frame) {
        var render = new SharedVfxRender(batch, pose, context, frame);
        return render.draw();
    }

    static void posed(MultiBufferSource batch, PoseStack pose, Vec3 eye, int light, VfxDefinition definition,
                       SharedVfx.Profile profile, Vec3 source, Vec3 target, Vec3 facing,
                       double age, double progress, double size, double opacity, long seed) {
        var preset = definition.shared();
        var art = new SharedVfx.Preset(preset.kind(), profile, preset.size(), preset.span(), preset.terrain());
        var sampled = new VfxDefinition(definition.duration(), definition.fadeIn(), definition.fadeOut(),
                definition.portal(), null, java.util.List.of(), art);
        var instance = new VfxDirector.Instance(null, seed);
        instance.shared = new SharedVfxState(SharedVfx.Options.DEFAULT);
        var sample = new Frame(instance, sampled, source, target, facing, age, progress, size, opacity, 1, size);
        new SharedVfxRender(batch, pose, null, sample, eye, light).draw();
    }

    private final MultiBufferSource batch;
    private final PoseStack pose;
    private final RenderContext context;
    private final Frame f;
    private final SharedVfxState state;
    private final SharedVfx.Profile profile;
    private final Vec3 eye;
    private final int core, edge, light, segments;
    private final double phase;
    private final LinkedHashMap<Sheet, ArrayList<Face>> faces = new LinkedHashMap<>();
    private int quads;

    private SharedVfxRender(MultiBufferSource batch, PoseStack pose, RenderContext context, Frame frame) {
        this(batch, pose, context, frame, context.eye(), sceneLight(context, frame.at));
    }

    private static int sceneLight(RenderContext context, Vec3 at) {
        var block = BlockPos.containing(at);
        return context.level().hasChunkAt(block) ? LevelRenderer.getLightColor(context.level(), block) : 0;
    }

    private SharedVfxRender(MultiBufferSource batch, PoseStack pose, RenderContext context, Frame frame,
                            Vec3 eye, int light) {
        this.batch = batch;
        this.pose = pose;
        this.context = context;
        f = frame;
        state = f.instance.shared;
        profile = state.profile(f.definition.shared());
        this.eye = eye;
        core = rgb(state.options.rgb(), profile.core);
        edge = rgb(state.options.rgb(), profile.edge);
        this.light = light;
        double distance = new net.minecraft.world.phys.AABB(f.at, f.end).distanceToSqr(eye);
        int cap = switch (state.options.lod()) {
            case AUTO, HIGH -> 32;
            case MEDIUM -> 20;
            case LOW -> 12;
        };
        segments = Math.min(cap, Math.min(SharedVfxPreview.segments(), distance < 28 * 28 ? 32 : distance < 55 * 55 ? 20 : 12));
        phase = (f.instance.seed & 1023) / 1024.0 * Math.TAU;
    }

    private int draw() {
        var kind = f.definition.shared().kind();
        if (f.opacity > .005) {
            switch (kind) {
                case BEAM -> beam();
                case SLASH, CROSS_SLASH, RADIAL_SLASH, AERIAL_SLASH -> slash(kind);
                case SHOCKWAVE -> shockwave();
                case ORB -> orb();
                case LIGHTNING -> lightning();
                case AURA -> aura();
                case STREAM -> stream();
                case PORTAL_RIM, PORTAL_SURFACE, RIFT -> portal(kind);
                case IMPACT, DEBRIS -> impact(kind == SharedVfx.Kind.IMPACT);
                case SMOKE -> { } // Shared smoke submits from the NativeSprites pool.
            }
        }
        for (var entry : faces.entrySet()) {
            var sheet = entry.getKey();
            var out = buffer(sheet.material, sheet.path);
            int packedLight = sheet.material.light(light);
            for (var face : entry.getValue())
                CinematicMaterials.quad(out, pose, face.a, face.b, face.c, face.d, face.normal,
                        face.uv.u0(), face.uv.u1(), face.uv.v0(), face.uv.v1(), face.first, face.second, packedLight);
        }
        if (context != null && context.pass() == RenderContext.Pass.MAIN && SharedVfxPreview.markers(f.instance.key)) debug();
        return quads;
    }

    private void beam() {
        double charge = SharedVfx.Easing.EASE_OUT.apply(f.progress / .23);
        double strike = SharedVfx.Easing.SMOOTH.apply((f.progress - .20) / .065);
        double width = f.size * (.87 + .13 * Math.sin(f.age * .66 + phase));
        card(VfxMaterialRegistry.EMISSIVE_MASK, MOTION, f.at, width * (.5 + charge), width * (.5 + charge),
                core, (.56 - strike * .32) * charge, Uv.motion(14), phase + f.age * .12);
        if (strike <= 0 || f.end.distanceToSqr(f.at) < .0001) return;
        var axis = f.end.subtract(f.at).normalize();
        var side = across(axis);
        var up = axis.cross(side);
        strip(VfxMaterialRegistry.EMISSIVE_MASK, MOTION, f.at, f.end, side, side, width * .33, width * .23,
                core, strike, strike, Uv.motion(15));
        strip(VfxMaterialRegistry.EMISSIVE_MASK, MOTION, f.at, f.end, up, up, width * .33, width * .23,
                core, strike, strike, Uv.motion(15));
        var material = mantle();
        int count = segments / 2;
        var projectedSide = axis.cross(eye.subtract(f.at.lerp(f.end, .5))).normalize();
        if (projectedSide.lengthSqr() < .01) projectedSide = side;
        Vec3 start = f.at;
        double previousWidth = width * .74;
        double previousAlpha = .28 * strike;
        var uv = Uv.motion(15);
        for (int i = 1; i <= count; i++) {
            double t = i / (double) count;
            double sway = Math.sin(t * Math.PI) * width * .24;
            Vec3 next = f.at.lerp(f.end, t).add(side.scale(Math.sin(t * 21 - f.age * .35) * sway))
                    .add(up.scale(Math.cos(t * 18 - f.age * .27) * sway));
            double spread = width * (.74 + .21 * Math.sin(t * 15 - f.age * .56));
            double alpha = (.30 + .19 * Math.sin(t * 27 - f.age * .66)) * strike;
            strip(material, MOTION, start, next, projectedSide, projectedSide, previousWidth, spread,
                    edge, previousAlpha, alpha, uv);
            start = next;
            previousWidth = spread;
            previousAlpha = alpha;
        }
        strip(material, BEAM, f.at, f.end, projectedSide, projectedSide, width * .085, width * .06,
                core, .35 * strike, .26 * strike, scrolling(f.age * -.11, Math.max(1, f.at.distanceTo(f.end) * .66)));
        contactFlash(6, width * 2.0);
    }

    private void slash(SharedVfx.Kind kind) {
        Vec3 forward = direction();
        Vec3 sideways = across(forward);
        Vec3 up = forward.cross(sideways);
        double sweep = SharedVfx.Easing.EASE_OUT.apply(f.progress * 2.5);
        var uv = Uv.cell(Math.min(7, (int) (f.progress * 8)), 8, 1, 1024, 64);
        if (kind == SharedVfx.Kind.RADIAL_SLASH) {
            arc(f.at, sideways, forward, 0, Math.TAU * sweep, uv, 1.0);
        } else {
            double roll = switch (kind) {
                case CROSS_SLASH -> .70;
                case AERIAL_SLASH -> 1.21;
                default -> .26;
            };
            var tilt = sideways.scale(Math.cos(roll)).add(up.scale(Math.sin(roll)));
            arc(f.at, tilt, forward, -1.38, 2.76 * sweep, uv, 1.0);
            if (kind == SharedVfx.Kind.CROSS_SLASH && sweep > .36) {
                var opposite = sideways.scale(-Math.cos(roll)).add(up.scale(Math.sin(roll)));
                arc(f.at.add(up.scale(f.size * .08)), opposite, forward, -1.28,
                        2.54 * (sweep - .36) / .64, uv, .92);
            }
        }
    }

    private void arc(Vec3 at, Vec3 x, Vec3 y, double start, double span, Uv uv, double scale) {
        var glow = VfxMaterialRegistry.MAGIC_RIBBON;
        for (int i = 0; i < segments; i++) {
            double a = i / (double) segments, b = (i + 1.0) / segments;
            var ra = radial(x, y, start + a * span);
            var rb = radial(x, y, start + b * span);
            double r = f.size * scale * (1 + f.progress * .08);
            double wa = r * (.022 + .27 * Math.pow(Math.sin(a * Math.PI), .8));
            double wb = r * (.022 + .27 * Math.pow(Math.sin(b * Math.PI), .8));
            double dissolveA = Math.min(1, a * 5) * Math.min(1, (1 - a) * 8) * (1 - f.progress * .45);
            double dissolveB = Math.min(1, b * 5) * Math.min(1, (1 - b) * 8) * (1 - f.progress * .45);
            strip(glow, TRAIL, at.add(ra.scale(r - wa * .6)), at.add(rb.scale(r - wb * .6)), ra, rb,
                    wa, wb, edge, dissolveA * .58, dissolveB * .58, slice(Uv.FULL, a, b));
            strip(VfxMaterialRegistry.EMISSIVE_MASK, SLASH, at.add(ra.scale(r)), at.add(rb.scale(r)), ra, rb,
                    wa * .48, wb * .48, core, dissolveA, dissolveB, slice(uv, a, b));
        }
    }

    private void shockwave() {
        double radius = state.waveRadius(f.definition.shared(), f.progress);
        double width = Math.min(f.size * .28, .36 + radius * .17);
        var uv = Uv.motion(8 + ((int) (f.age / 3) & 3));
        int step = segments >= 24 ? 1 : 2;
        for (int i = 0; i < SharedVfxState.GROUND_SEGMENTS; i += step) {
            double a = Math.TAU * i / SharedVfxState.GROUND_SEGMENTS;
            double b = Math.TAU * (i + step) / SharedVfxState.GROUND_SEGMENTS;
            var ra = radial(X, Z, a);
            var rb = radial(X, Z, b);
            Vec3 one = ground(i, ra, radius);
            Vec3 two = ground((i + step) % SharedVfxState.GROUND_SEGMENTS, rb, radius);
            if (one == null || two == null || Math.abs(one.y - two.y) > .68) continue;
            strip(VfxMaterialRegistry.GROUND_DECAL, MOTION, one, two, ra, rb, width, width,
                    edge, .66, .66, uv);
            if (segments > 12) {
                double height = width * (.62 + .22 * Math.sin(a * profile.lobes + phase));
                strip(mantle(), MOTION, one.add(0, height, 0), two.add(0, height, 0), UP, UP,
                        height, height, core, .34, .34, uv);
            }
        }
    }

    private Vec3 ground(int index, Vec3 radial, double radius) {
        if (state.ground == null) return f.at.add(radial.scale(radius));
        var point = state.ground[index];
        if (point == null || state.previousGround == null || state.previousGround[index] == null) return point;
        var previous = state.previousGround[index];
        return Math.abs(point.y - previous.y) > .65 || point.distanceToSqr(previous) > 16
                ? point : previous.lerp(point, context.partialTick());
    }

    private void orb() {
        var center = SharedVfxState.orbPosition(f.at, f.end, f.progress);
        double charge = .38 + .62 * SharedVfx.Easing.EASE_OUT.apply(f.progress / .18);
        double dissolve = state.continuous() ? 1 : 1 - .74 * SharedVfx.Easing.SMOOTH.apply((f.progress - .78) / .22);
        double radius = f.size * charge * dissolve;
        double rotation = phase + f.age * profile.speed;
        var up = UP;
        var side = new Vec3(Math.cos(rotation), 0, Math.sin(rotation));
        var depth = side.cross(up);
        nucleus(center, radius * .74, rotation);
        var tilted = up.scale(.8).add(side.scale(.6));
        int count = Math.max(10, segments);
        for (int i = 0; i < count; i++) {
            double a = Math.TAU * i / count, b = Math.TAU * (i + 1) / count;
            var ra = radial(depth, tilted, a);
            var rb = radial(depth, tilted, b);
            double ha = radius * (1 + .15 * Math.cos(a * profile.lobes + rotation));
            double hb = radius * (1 + .15 * Math.cos(b * profile.lobes + rotation));
            strip(mantle(), profile.texture("trail"), center.add(ra.scale(ha)), center.add(rb.scale(hb)), ra, rb,
                    radius * .22, radius * .22, edge, .69, .69,
                    slice(Uv.FULL, i / (double) count, (i + 1.0) / count));
        }
        if (profile != SharedVfx.Profile.SHADOW) {
            card(VfxMaterialRegistry.EMISSIVE_MASK, MOTION, center, radius * 1.42, radius * 1.31,
                    core, .49, Uv.motion(14), rotation);
        }
        SharedVfxState.TrailPoint prev = null;
        for (var point : state.trail) {
            if (prev != null) tail(prev, point.position(), point.tick(), radius);
            prev = point;
        }
        if (prev != null) tail(prev, center, (long) context.time(), radius);
        contactFlash(5, f.size * 1.45);
    }

    private void nucleus(Vec3 center, double radius, double rotation) {
        int longitude = Math.max(10, segments / 2);
        int latitude = segments > 12 ? 7 : 5;
        String map = profile == SharedVfx.Profile.SHADOW ? BLACK_CORE : profile.texture("core");
        var camera = eye.subtract(center).normalize();
        for (int ring = 0; ring < latitude; ring++) {
            double south = (ring / (double) latitude - .5) * Math.PI;
            double north = ((ring + 1.0) / latitude - .5) * Math.PI;
            for (int i = 0; i < longitude; i++) {
                double a = Math.TAU * i / longitude, b = Math.TAU * (i + 1) / longitude;
                var normal = ball((a + b) * .5 + rotation, (south + north) * .5, 1).normalize();
                double front = normal.dot(camera);
                if (front < -.16) continue;
                double opacity = .83 + .17 * Math.max(0, front);
                double brightness = .64 + .36 * Math.max(0, front);
                int tint = net.minecraft.util.FastColor.ARGB32.lerp((float) brightness, edge, core);
                quad(VfxMaterialRegistry.ENERGY_GLOW, map,
                        center.add(ball(a + rotation, south, radius)), center.add(ball(b + rotation, south, radius)),
                        center.add(ball(b + rotation, north, radius)), center.add(ball(a + rotation, north, radius)),
                        normal, new Uv(i / (float) longitude, (i + 1f) / longitude,
                                ring / (float) latitude, (ring + 1f) / latitude), tint, opacity, opacity);
            }
        }
    }

    private Vec3 ball(double azimuth, double elevation, double radius) {
        double equator = Math.cos(elevation);
        double roughness = 1 + .10 * equator * Math.sin(azimuth * profile.lobes + phase);
        double height = switch (profile) {
            case SILVER -> 1;
            case SHADOW -> .83;
            case ABYSSAL -> 1.19;
            case DESTRUCTION -> .96;
            case ETERNITY -> 1.08;
        };
        return new Vec3(Math.cos(azimuth) * equator * roughness,
                Math.sin(elevation) * height, Math.sin(azimuth) * equator * roughness).scale(radius);
    }

    private void tail(SharedVfxState.TrailPoint from, Vec3 to, long now, double size) {
        double a = Math.clamp(1 - (context.time() - from.tick()) / 9, 0, 1);
        double b = Math.clamp(1 - (context.time() - now) / 9, 0, 1);
        strip(mantle(), profile.texture("trail"), from.position(), to, null, null,
                size * a * .68, size * b * .68, edge, a * .64, b * .64, slice(Uv.FULL, 1 - b, 1 - a));
    }

    private void lightning() {
        double strike = SharedVfx.Easing.EASE_OUT.apply(f.progress / .12);
        if (f.end.distanceToSqr(f.at) < .0001) return;
        var axis = f.end.subtract(f.at).normalize();
        var side = across(axis);
        var up = axis.cross(side);
        // Each strand hashes a fixed index, independent of view distance or random-call order.
        int count = 12;
        Vec3 previous = f.at;
        for (int i = 1; i <= count; i++) {
            double t = i / (double) count;
            double envelope = Math.sin(t * Math.PI) * Math.min(f.at.distanceTo(f.end) * .095, f.size * 2.4);
            var point = i == count ? f.end : f.at.lerp(f.end, t)
                    .add(side.scale(hash(i * 2) * envelope)).add(up.scale(hash(i * 2 + 1) * envelope));
            bolt(previous, point, f.size * strike, .89);
            if (i < count - 1 && i % 3 == 1 && (segments > 12 || i == 4)) {
                var tip = point.add(axis.scale(f.size * 1.45)).add(side.scale(hash(i + 79) * f.size * 4))
                        .add(up.scale(hash(i + 28) * f.size * 3.2));
                var elbow = point.lerp(tip, .55).add(up.scale(hash(i + 91) * f.size * .85));
                bolt(point, elbow, f.size * .40 * strike, .68);
                bolt(elbow, tip, f.size * .19 * strike, .36);
            }
            previous = point;
        }
        contactFlash(5, f.size * 2.4);
    }

    private void bolt(Vec3 from, Vec3 to, double width, double alpha) {
        strip(VfxMaterialRegistry.LIGHTNING, BOLT, from, to, null, null,
                width, width * .75, edge, alpha, alpha, Uv.FULL);
        strip(VfxMaterialRegistry.EMISSIVE_MASK, MOTION, from, to, null, null,
                width * .34, width * .24, core, alpha, alpha, Uv.motion(15));
    }

    private void aura() {
        int strands = segments > 12 ? profile.strands : 2;
        for (int i = 0; i < strands; i++) {
            double start = phase + i * Math.TAU / strands + f.age * profile.speed * .49;
            var previous = f.at;
            int count = segments / 2;
            double prior = 0;
            for (int j = 0; j <= count; j++) {
                double t = j / (double) count;
                double angle = start + t * profile.lobes * .67 + Math.sin(f.age * .14 - t * 5) * .24;
                double pulse = .82 + .18 * Math.sin(angle * 2 - f.age * .22);
                double r = f.size * (.47 + .36 * Math.sin(t * Math.PI)) * pulse;
                var next = f.at.add(Math.cos(angle) * r, t * f.size * 1.9, Math.sin(angle) * r);
                double width = f.size * (.028 + .16 * Math.sin(t * Math.PI)) * Math.min(1.35, f.opacity + .22);
                double alpha = Math.sin(t * Math.PI) * .70;
                if (j > 0) strip(mantle(), profile.texture("flow"), previous, next, null, null,
                        width, width, i == 0 ? core : edge, prior, alpha, scrolling(t - f.age * .045, .18));
                previous = next;
                prior = alpha;
            }
        }
    }

    private void stream() {
        if (f.at.distanceToSqr(f.end) < .0001) return;
        var axis = f.end.subtract(f.at).normalize();
        var side = across(axis);
        var up = axis.cross(side);
        int strands = segments > 12 ? Math.min(3, profile.strands) : 2;
        for (int k = 0; k < strands; k++) {
            var previous = f.at;
            double prior = .06;
            double previousWidth = 0;
            for (int i = 1; i <= segments; i++) {
                double t = i / (double) segments;
                var point = streamPoint(t, side, up, k);
                double width = f.size * (.04 + .22 * Math.sin(t * Math.PI)) * (k == 0 ? 1 : .44);
                double pulse = .27 + .65 * Math.pow(.5 + .5 * Math.sin(t * 21 - f.age * .56), 2);
                strip(k == 0 ? VfxMaterialRegistry.EMISSIVE_MASK : mantle(),
                        profile.texture(k == 0 ? "trail" : "flow"), previous, point, null, null,
                        previousWidth, width, k == 0 ? core : edge, prior, pulse,
                        scrolling((i - 1.0) / segments * 2 - f.age * .067, 2.0 / segments));
                previous = point;
                previousWidth = width;
                prior = pulse;
            }
        }
        for (int i = 0; i < (segments > 12 ? 6 : 3); i++) {
            double t = (f.age * .048 + i / 6.0) % 1;
            var point = streamPoint(t, side, up, 1);
            card(VfxMaterialRegistry.ENERGY_GLOW, MOTION, point, f.size * .12, f.size * .12,
                    core, Math.sin(t * Math.PI), Uv.motion(14), 0);
        }
        card(VfxMaterialRegistry.ENERGY_GLOW, MOTION, f.end, f.size * .32, f.size * .32,
                core, .7, Uv.motion(14), f.age * .17);
    }

    private Vec3 streamPoint(double t, Vec3 side, Vec3 up, int strand) {
        // Cubic Bézier with a separate converging helix around the spline.
        double inv = 1 - t;
        var p1 = f.at.lerp(f.end, .29).add(up.scale(f.size * 1.7)).add(side.scale(f.size * .7));
        var p2 = f.at.lerp(f.end, .71).add(up.scale(f.size * 1.05)).subtract(side.scale(f.size * .74));
        var point = f.at.lerp(f.end, t * t * (3 - 2 * t))
                .add(p1.subtract(f.at).scale(3 * inv * inv * t))
                .add(p2.subtract(f.end).scale(3 * inv * t * t));
        double angle = t * 12 - f.age * profile.speed + strand * 2.39 + phase;
        return point.add(radial(side, up, angle).scale(strand * .19 * f.size * Math.sin(t * Math.PI)));
    }

    private void portal(SharedVfx.Kind kind) {
        double opening = SharedVfx.Easing.EASE_OUT.apply(f.progress / .22);
        double closing = state.continuous() ? f.release : SharedVfx.Easing.SMOOTH.apply((1 - f.progress) / .22);
        double r = f.size * opening * (.24 + .76 * closing);
        var axis = direction();
        var side = across(axis);
        var up = axis.cross(side);
        if (kind == SharedVfx.Kind.PORTAL_SURFACE) {
            var right = side.scale(r);
            var top = up.scale(r);
            quad(mantle(), SURFACE, f.at.subtract(right).add(top), f.at.add(right).add(top),
                    f.at.add(right).subtract(top), f.at.subtract(right).subtract(top), axis,
                    Uv.FULL, edge, .85, .85);
            return;
        }
        boolean rift = kind == SharedVfx.Kind.RIFT;
        double yaw = rift ? .24 : 0;
        var across = side.scale(Math.cos(yaw)).add(up.scale(Math.sin(yaw))).scale(rift ? .27 : .85);
        var vertical = up.scale(Math.cos(yaw)).subtract(side.scale(Math.sin(yaw)));
        for (int i = 0; i < segments; i++) {
            double a = Math.TAU * i / segments, b = Math.TAU * (i + 1) / segments;
            var ra = radial(across, vertical, a);
            var rb = radial(across, vertical, b);
            var start = f.at.add(ra.scale(r * portalEdge(a, rift)));
            var end = f.at.add(rb.scale(r * portalEdge(b, rift)));
            double width = r * (.10 + .04 * Math.sin(a * 5 + f.age * .25));
            strip(mantle(), profile.texture("trail"), start, end, ra.normalize(), rb.normalize(),
                    width * 1.85, width * 1.85, edge, .71, .71, scrolling(a * .44 - f.age * .052, (b - a) * .44));
            strip(VfxMaterialRegistry.EMISSIVE_MASK, MOTION, start, end, ra.normalize(), rb.normalize(),
                    width * .37, width * .37, core, .81, .81, Uv.motion(15));
            if (i % 5 == 1 && segments > 12) {
                double offset = .12 + .19 * (.5 + .5 * Math.sin(f.age * .43 + a * 7));
                var spark = start.add(ra.scale(r * offset));
                card(VfxMaterialRegistry.ENERGY_GLOW, MOTION, spark, width * .67, width * .41,
                        core, .55, Uv.motion(13), a + phase);
            }
        }
        if (state.options.distortion() && CinematicMaterials.enhancements())
            card(VfxMaterialRegistry.DISTORTION, VEIL, f.at, r * .62, r, edge, .17, Uv.FULL, f.age * .025);
    }

    private double portalEdge(double angle, boolean rift) {
        return 1 + (rift ? .19 : .07) * Math.sin(angle * (profile.lobes + 3) + phase)
                + .044 * Math.cos(angle * 13 - f.age * .087);
    }

    private void impact(boolean flash) {
        var contact = state.options.contact();
        var at = contact == null ? f.at : contact.point().add(contact.normal().scale(.055));
        double force = contact == null ? 1 : contact.force();
        double width = f.size * Math.sqrt(force);
        if (flash) card(VfxMaterialRegistry.EMISSIVE_MASK, MOTION, at, width * 1.3, width * .92,
                core, kick(0, 7), Uv.motion(14), phase);
        if (contact == null || contact.surface() == null) return;
        var side = across(contact.normal());
        var up = contact.normal().cross(side);
        var x = side.scale(width * (1 + f.progress * .7));
        var y = up.scale(width * (1 + f.progress * .7));
        quad(VfxMaterialRegistry.GROUND_DECAL, profile.texture("trail"), at.subtract(x).subtract(y),
                at.add(x).subtract(y), at.add(x).add(y), at.subtract(x).add(y), contact.normal(),
                Uv.FULL, edge, .64, .64);
    }

    private void contactFlash(int lifetime, double size) {
        if (state.impactPoint == null) return;
        double age = context.time() - state.impactTick;
        double alpha = age < 0 ? 0 : Math.pow(Math.max(0, 1 - age / lifetime), 2);
        if (alpha > 0)
            card(VfxMaterialRegistry.EMISSIVE_MASK, MOTION, state.impactPoint, size, size, core, alpha, Uv.motion(14), phase);
    }

    private double kick(double moment, int lifetime) {
        double age = f.age - state.duration(f.definition) * moment;
        return age < 0 ? 0 : Math.pow(Math.max(0, 1 - age / lifetime), 2);
    }

    private Vec3 direction() {
        Vec3 delta = f.end.subtract(f.at);
        return delta.lengthSqr() < 1e-8 ? f.facing : delta.normalize();
    }

    private VfxMaterialRegistry mantle() {
        return state.options.material() == null ? profile.material : state.options.material();
    }

    private static Vec3 across(Vec3 normal) {
        return normal.cross(Math.abs(normal.y) > .92 ? X : UP).normalize();
    }

    private static Vec3 radial(Vec3 x, Vec3 y, double angle) {
        return x.scale(Math.cos(angle)).add(y.scale(Math.sin(angle)));
    }

    private double hash(int i) {
        long bits = f.instance.seed + 0x9E3779B97F4A7C15L * i;
        bits = (bits ^ bits >>> 30) * 0xBF58476D1CE4E5B9L;
        bits = (bits ^ bits >>> 27) * 0x94D049BB133111EBL;
        return ((bits ^ bits >>> 31) >>> 11) * 0x1.0p-52 - 1;
    }

    private static Uv slice(Uv box, double a, double b) {
        return new Uv((float) (box.u0() + (box.u1() - box.u0()) * a),
                (float) (box.u0() + (box.u1() - box.u0()) * b), box.v0(), box.v1());
    }

    private static Uv scrolling(double shift, double repeat) {
        double u = shift - Math.floor(shift);
        return new Uv((float) u, (float) (u + repeat), 0, 1);
    }

    private VertexConsumer buffer(VfxMaterialRegistry material, String path) {
        return batch.getBuffer(material.type(texture(path), VertexFormat.Mode.QUADS));
    }

    private void card(VfxMaterialRegistry material, String path, Vec3 at, double width, double height,
                      int tint, double alpha, Uv uv, double roll) {
        if (alpha * f.opacity <= .005 || width <= 0 || height <= 0) return;
        var normal = eye.subtract(at).normalize();
        if (normal.lengthSqr() < .01) normal = Z;
        var right = across(normal).scale(-1);
        var up = normal.cross(right);
        var x = right.scale(Math.cos(roll) * width).add(up.scale(Math.sin(roll) * width));
        var y = up.scale(Math.cos(roll) * height).subtract(right.scale(Math.sin(roll) * height));
        quad(material, path, at.subtract(x).add(y), at.add(x).add(y), at.add(x).subtract(y), at.subtract(x).subtract(y),
                normal, uv, tint, alpha, alpha);
    }

    private void strip(VfxMaterialRegistry material, String path, Vec3 from, Vec3 to, Vec3 sideA, Vec3 sideB,
                       double widthA, double widthB, int tint, double alphaA, double alphaB, Uv uv) {
        var tangent = to.subtract(from);
        if (tangent.lengthSqr() < 1e-9) return;
        if (sideA == null) {
            sideA = tangent.cross(eye.subtract(from.lerp(to, .5))).normalize();
            if (sideA.lengthSqr() < .01) sideA = across(tangent.normalize());
            sideB = sideA;
        }
        var a = sideA.scale(widthA);
        var b = sideB.scale(widthB);
        quad(material, path, from.subtract(a), to.subtract(b), to.add(b), from.add(a),
                sideA.cross(tangent).normalize(), uv, tint, alphaA, alphaB);
    }

    private void quad(VfxMaterialRegistry material, String path, Vec3 a, Vec3 b, Vec3 c, Vec3 d,
                      Vec3 normal, Uv uv, int tint, double alphaA, double alphaB) {
        if (Math.max(alphaA, alphaB) * f.opacity <= .005) return;
        faces.computeIfAbsent(new Sheet(material, path), key -> new ArrayList<>()).add(new Face(a, b, c, d, normal,
                uv, color(tint, alphaA * f.opacity), color(tint, alphaB * f.opacity)));
        quads++;
    }

    private void debug() {
        var out = buffer(VfxMaterialRegistry.EMISSIVE_MASK, MOTION);
        var bounds = new net.minecraft.world.phys.AABB(f.at, f.end).inflate(f.bounds);
        for (int i = 0; i < 8; i++) {
            var point = corner(bounds, i);
            for (int bit = 1; bit <= 4; bit *= 2) {
                if ((i & bit) == 0) CinematicMaterials.ribbon(out, pose, point, corner(bounds, i | bit), eye,
                        .018, .018, 0, 1, 0x605bb8ff, 0x605bb8ff, CinematicMaterials.emissiveLight());
            }
        }
        CinematicMaterials.mistCard(out, pose, f.at, eye, .23, .23, 0, 0xff8ffcb2,
                CinematicMaterials.emissiveLight(), Uv.motion(14));
        CinematicMaterials.mistCard(out, pose, f.end, eye, .23, .23, 0, 0xffff997a,
                CinematicMaterials.emissiveLight(), Uv.motion(14));
        quads += 14;
    }

    private static Vec3 corner(net.minecraft.world.phys.AABB box, int i) {
        return new Vec3((i & 1) == 0 ? box.minX : box.maxX, (i & 2) == 0 ? box.minY : box.maxY,
                (i & 4) == 0 ? box.minZ : box.maxZ);
    }
}
