package com.bich.shenron.client.renderer;

import com.bich.shenron.world.fracture.RelicEnergy;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;

import java.util.function.DoubleFunction;

import static com.bich.shenron.world.fracture.FractureTimeline.smooth;

/** Depth-tested spirit lights, with a soft halo and a tighter moving highlight. */
final class RelicEnergyRender {
    enum Profile {
        ABYSSAL(0x55e5c0, 0xb0fff0, .72, "relic/celestial/abyssal_atlas"),
        DESTRUCTION(0xff653d, 0xffdf91, 1.25, "relic/celestial/destruction_atlas"),
        ETERNITY(0xb079f7, 0xe7cdff, .86, "relic/celestial/eternity_atlas"),
        SILVER(0xc09bff, 0xfff1dd, 1, "spirit/aether_atlas");

        final int color, hot;
        final double drift;
        final RenderType material;

        Profile(int color, int hot, double drift, String atlas) {
            this.color = color;
            this.hot = hot;
            this.drift = drift;
            this.material = CinematicMaterials.sheet("relic_" + name().toLowerCase(java.util.Locale.ROOT),
                    "vfx/" + atlas, true);
        }

        static Profile of(RelicEnergy energy) {
            return energy == null ? SILVER : switch (energy) {
                case ABYSSAL -> ABYSSAL;
                case DESTRUCTION -> DESTRUCTION;
                case ETERNITY -> ETERNITY;
            };
        }

        double pulse(double age, double along) {
            return .83 + .17 * Math.sin(age * .19 * drift - along * 9);
        }
    }

    private static final int HALO = 0, SHINE = 1, SIGIL = 2, RIBBON = 3;
    private static final RenderType SMOKE = CinematicMaterials.sheet("relic_smoke", "vfx/spirit/veil", false);
    private static final RenderType LIGHTNING = CinematicMaterials.sheet("gateway_lightning", "vfx/gateway/ritual_lightning", true);
    private static final RenderType RIM = CinematicMaterials.sheet("gateway_rim", "vfx/gateway/ritual_rim", true);
    private final java.util.Set<RenderType> used = new java.util.LinkedHashSet<>();

    private final Vec3 eye, right, up;
    private final PoseStack.Pose pose;
    private final int detail;
    private final long seed;

    RelicEnergyRender(RenderLevelStageEvent event, int detail, long seed) {
        var camera = event.getCamera();
        eye = camera.getPosition();
        var left = camera.getLeftVector();
        var vertical = camera.getUpVector();
        right = new Vec3(-left.x(), -left.y(), -left.z());
        up = new Vec3(vertical.x(), vertical.y(), vertical.z());
        pose = event.getPoseStack().last();
        this.detail = detail;
        this.seed = seed;
    }

    double nearScale(Vec3 at) { return .28 + .72 * smooth(eye.distanceTo(at), .45, 2.3); }

    void stream(Profile p, DoubleFunction<Vec3> path, double width, double gain, double age, boolean tip) {
        ribbon(p, t -> path.apply(1 - t), width * .55, gain, age);
        if (tip) star(p, path.apply(1), width * .63, gain * .8, age * .033);
    }

    void ribbon(Profile p, DoubleFunction<Vec3> path, double width, double gain, double age) {
        trace(p.material, path, width, gain, age, p.color, p.hot, true);
    }

    void filament(DoubleFunction<Vec3> path, double width, double gain, double age, int color, int hot) {
        trace(LIGHTNING, path, width, gain, age, color, hot, false);
    }

    void rim(DoubleFunction<Vec3> path, double width, double gain, double age, int color, int hot) {
        trace(RIM, path, width, gain, age, color, hot, false);
    }

    private void trace(RenderType material, DoubleFunction<Vec3> path, double width, double gain, double age, int color, int hot,
                       boolean taper) {
        if (gain < .012 || width < .004) return;
        used.add(material);
        var out = CinematicMaterials.SHEETS.getBuffer(material);
        Vec3 from = path.apply(0), lastSide = null;
        int segments = eye.distanceToSqr(from) > 56 * 56 ? 7 : 8 + detail * 5;
        for (int i = 0; i < segments; i++) {
            double a = (double) i / segments, b = (double) (i + 1) / segments;
            Vec3 to = path.apply(b);
            Vec3 direction = to.subtract(from).normalize();
            if (direction.lengthSqr() < 1e-5) continue;
            Vec3 side = direction.cross(eye.subtract(from)).normalize();
            if (side.lengthSqr() < .01) side = lastSide == null ? right : lastSide;
            if (lastSide != null && lastSide.dot(side) < 0) side = side.scale(-1);
            double start = taper ? 1 - a : 1, end = taper ? 1 - b : 1;
            Vec3 l = (lastSide == null ? side : lastSide).scale(width * Math.max(.04, start));
            Vec3 r = side.scale(width * Math.max(.04, end));
            double body = gain * (.74 + .26 * Math.sin(age * .17 - a * 14));
            strip(out, from, to, l, r, color, body * start, body * end, a, b, taper);
            strip(out, from, to, l.scale(.25), r.scale(.25), hot, gain * .82 * start, gain * .82 * end, a, b, taper);
            lastSide = side;
            from = to;
        }
    }

    private void strip(VertexConsumer out, Vec3 from, Vec3 to, Vec3 left, Vec3 right, int tint,
                       double a, double b, double start, double end, boolean atlas) {
        if (atlas) {
            vertex(out, from.subtract(left), RIBBON, 0, start, tint, a);
            vertex(out, from.add(left), RIBBON, 1, start, tint, a);
            vertex(out, to.add(right), RIBBON, 1, end, tint, b);
            vertex(out, to.subtract(right), RIBBON, 0, end, tint, b);
        } else {
            paint(out, from.subtract(left), 0, start, tint, a);
            paint(out, from.add(left), 1, start, tint, a);
            paint(out, to.add(right), 1, end, tint, b);
            paint(out, to.subtract(right), 0, end, tint, b);
        }
    }

    void core(Profile p, Vec3 center, Vec3 heading, double radius, double aspect, double gain, double age) {
        if (gain < .012 || radius < .01) return;
        double tick = age * p.drift;
        double size = radius * nearScale(center);
        double rotation = Math.atan2(heading.dot(up), heading.dot(right)) - Math.PI / 2;
        billboard(p, center, size * 1.82, size * 1.82, 0, HALO, p.color, gain * .75);
        billboard(p, center, size * .83, size * Math.clamp(aspect, .8, 2.9), rotation, SHINE, p.hot,
                gain * p.pulse(tick, .23));
        billboard(p, center, size * .40, size * .62, tick * .055, SHINE, 0xfffbeb, gain * .86);
        if (detail == 0 || size < .12 || eye.distanceToSqr(center) > 46 * 46) return;
        double orbit = (p == Profile.DESTRUCTION ? 1.44 : 1.18) * size;
        int count = 3 + detail;
        for (int i = 0; i < count; i++) {
            double turn = tick * .073 + i * Math.TAU / count + GatewayLightningVfx.unit(seed + i);
            double bob = p == Profile.DESTRUCTION ? Math.sin(turn * 2) : Math.sin(turn);
            var at = center.add(Math.cos(turn) * orbit, bob * size * .79, Math.sin(turn) * orbit);
            star(p, at, size * (.26 + .11 * Math.sin(turn * 2)), gain * (.39 + .28 * Math.cos(turn)), turn);
        }
    }

    void veil(Profile p, Vec3 center, double radius, double gain, double age) {
        if (gain > .012 && radius > .01)
            billboard(p, center, radius, radius * .8, age * .012, HALO, p.color, gain * .61);
    }

    void star(Profile p, Vec3 center, double radius, double gain, double rotation) {
        if (gain < .008 || radius < .006) return;
        billboard(p, center, radius * 1.65, radius * 1.65, 0, HALO, p.color, gain * .53);
        billboard(p, center, radius, radius * 1.48, rotation, SHINE, p.hot, gain);
    }

    void sigil(Profile p, Vec3 center, double radius, double gain, double age) {
        if (gain < .01 || radius < .015) return;
        double turn = age * .019;
        Vec3 a = new Vec3(Math.cos(turn), 0, Math.sin(turn));
        Vec3 b = new Vec3(-a.z, 0, a.x);
        sheet(p.material, center, a.scale(radius), b.scale(radius), SIGIL, p.color, gain);
        if (detail > 0)
            sheet(p.material, center.add(0, .006, 0), b.scale(radius * .78), a.scale(-radius * .78), SIGIL, p.hot, gain * .53);
    }

    void pool(Profile p, Vec3 center, double radius, double gain) {
        if (gain > .01) sheet(p.material, center, new Vec3(radius, 0, 0), new Vec3(0, 0, radius), HALO, p.color, gain);
    }

    void sparks(Profile p, Vec3 center, double radius, double gain, double time, boolean intake) {
        if (gain < .02 || radius < .02) return;
        int count = 5 + detail * 4;
        for (int i = 0; i < count; i++) {
            long key = seed + 143L * i;
            double phase = GatewayLightningVfx.unit(key);
            double u = time / (28 + 12 * phase) + phase;
            u -= Math.floor(u);
            double distance = intake ? 1 - u * u : u * (2 - u);
            double angle = phase * Math.TAU + (intake ? 1.8 : .42) * u + time * .018;
            double r = radius * distance * (.67 + .33 * GatewayLightningVfx.unit(key + 3));
            var at = center.add(r * Math.cos(angle), radius * (.07 + .30 * u) * Math.sin(angle + phase),
                    r * Math.sin(angle));
            star(p, at, (.047 + radius * .046) * (.58 + phase), gain * Math.sin(Math.PI * u), angle);
        }
    }

    void shroud(Vec3 center, double range, double gain, double time) {
        if (gain < .018 || range < .1 || eye.distanceToSqr(center)>58*58) return;
        for (int i=0; i<3+detail*2; i++) {
            double phase=GatewayLightningVfx.unit(seed+i*71L);
            double cycle=time/(56+17*phase)+phase;
            cycle-=Math.floor(cycle);
            double angle=phase*Math.TAU+cycle*.53;
            double radius=range*(.28+phase*.68);
            Vec3 at=center.add(Math.cos(angle)*radius,range*(.05+cycle*.34),Math.sin(angle)*radius);
            if (at.distanceToSqr(eye)<1.5*1.5) continue;
            double size=range*(.22+.33*cycle);
            var a=right.scale(size*1.45);
            var b=up.scale(size*.64);
            double alpha=gain*.52*Math.sin(cycle*Math.PI);
            var out=CinematicMaterials.SHEETS.getBuffer(SMOKE);
            paint(out,at.subtract(a).subtract(b),0,1,0x342446,alpha);
            paint(out,at.add(a).subtract(b),1,1,0x342446,alpha);
            paint(out,at.add(a).add(b),1,0,0x342446,alpha);
            paint(out,at.subtract(a).add(b),0,0,0x342446,alpha);
        }
    }

    private void billboard(Profile profile, Vec3 center, double w, double h, double rotation, int tile, int tint, double gain) {
        double c = Math.cos(rotation), s = Math.sin(rotation);
        sheet(profile.material, center, right.scale(w * c).add(up.scale(w * s)), up.scale(h * c).subtract(right.scale(h * s)), tile, tint, gain);
    }

    private void sheet(RenderType material, Vec3 at, Vec3 a, Vec3 b, int tile, int tint, double gain) {
        used.add(material);
        var out = CinematicMaterials.SHEETS.getBuffer(material);
        vertex(out, at.subtract(a).subtract(b), tile, 0, 1, tint, gain);
        vertex(out, at.add(a).subtract(b), tile, 1, 1, tint, gain);
        vertex(out, at.add(a).add(b), tile, 1, 0, tint, gain);
        vertex(out, at.subtract(a).add(b), tile, 0, 0, tint, gain);
    }

    private void vertex(VertexConsumer out, Vec3 at, int tile, double u, double v, int rgb, double alpha) {
        paint(out,at,(tile*128+3+u*122)/512,(3+v*122)/128,rgb,alpha);
    }

    private void paint(VertexConsumer out, Vec3 at, double u, double v, int rgb, double alpha) {
        var p = at.subtract(eye);
        out.addVertex(pose, (float)p.x, (float)p.y, (float)p.z)
                .setColor(rgb >> 16 & 255, rgb >> 8 & 255, rgb & 255, (int) (255 * Math.clamp(alpha, 0, 1)))
                .setUv((float)u, (float)v)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(CinematicMaterials.emissiveLight()).setNormal(pose, 0, 1, 0);
    }

    void flush() {
        CinematicMaterials.SHEETS.endBatch(SMOKE);
        used.forEach(CinematicMaterials.SHEETS::endBatch);
        used.clear();
    }
}
