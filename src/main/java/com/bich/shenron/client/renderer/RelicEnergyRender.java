package com.bich.shenron.client.renderer;

import com.bich.shenron.world.fracture.RelicEnergy;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;

import java.util.function.DoubleFunction;

import static com.bich.shenron.world.fracture.FractureTimeline.smooth;

/** Shared depth-tested materials, with the authored Relic flow and trail maps as their albedo. */
final class RelicEnergyRender {
    enum Profile {
        ABYSSAL("abyss", VfxMaterialRegistry.SOUL_ENERGY, 0x97f4dc, 0x076d65, 0x53d8bd),
        DESTRUCTION("ruin", VfxMaterialRegistry.PLASMA, 0xffbc72, 0x9f1214, 0xff592d),
        ETERNITY("eternity", VfxMaterialRegistry.COSMIC, 0xd8baff, 0x4c1e86, 0x9f57ee),
        SILVER("silver", VfxMaterialRegistry.MAGIC_RIBBON, 0xd1dbfb, 0x78668c, 0xb0b9df);

        final VfxMaterialRegistry material;
        final net.minecraft.resources.ResourceLocation flow, trail;
        final int hot, shadow, accent;

        Profile(String asset, VfxMaterialRegistry material, int hot, int shadow, int accent) {
            this.material = material;
            this.flow = SharedVfxArt.texture("vfx/relic/" + asset + "_flow");
            this.trail = SharedVfxArt.texture("vfx/relic/" + asset + "_trail");
            this.hot = hot;
            this.shadow = shadow;
            this.accent = accent;
        }

        static Profile of(RelicEnergy energy) {
            if (energy == null) return SILVER;
            return switch (energy) {
                case ABYSSAL -> ABYSSAL;
                case DESTRUCTION -> DESTRUCTION;
                case ETERNITY -> ETERNITY;
            };
        }

        double pulse(double age, double along) {
            return switch (this) {
                case ABYSSAL -> .72 + .28 * Math.pow(Math.max(0, Math.cos(age * .19 - along * 9)), 2);
                case DESTRUCTION -> .58 + .42 * Math.pow(Math.max(0, Math.cos(age * .46 - along * 24)), 3);
                case ETERNITY -> .76 + .24 * Math.sin(age * .15 - along * 13);
                case SILVER -> .82 + .18 * Math.sin(age * .24 - along * 12);
            };
        }
    }

    private final PoseStack pose;
    private final Vec3 eye;
    private final MultiBufferSource.BufferSource batch = CinematicMaterials.SHEETS;
    private final int detail;

    RelicEnergyRender(RenderLevelStageEvent event, int detail) {
        pose = event.getPoseStack();
        eye = event.getCamera().getPosition();
        this.detail = detail;
    }

    void finish() { batch.endBatch(); }

    double nearScale(Vec3 position) { return .24 + .76 * smooth(eye.distanceTo(position), .55, 2.5); }

    void stream(Profile profile, DoubleFunction<Vec3> path, double width, double alpha, double age, boolean tip) {
        if (alpha < .014 || width < .008) return;
        int segments = Math.clamp((int) (path.apply(0).distanceTo(path.apply(1)) * 1.4) + 12, 12,
                detail == 0 ? 24 : 48);
        strip(profile, path, width * 1.32, alpha * .62, age, tip, false, segments);
        strip(profile, path, width * .61, alpha, age, tip, true, segments);
        if (detail == 0 || width < .10) return;
        int filaments = profile == Profile.ETERNITY ? 2 : 1;
        for (int i = 0; i < filaments; i++) {
            final int lane = i;
            strip(profile, t -> filament(profile, path, t, age, width, lane),
                    width * .31, alpha * .59, age + 7 * i, tip, true, segments);
        }
    }

    private static Vec3 filament(Profile profile, DoubleFunction<Vec3> path, double t, double age,
                                 double width, int lane) {
        var center = path.apply(t);
        var tangent = path.apply(Math.min(1, t + .024)).subtract(path.apply(Math.max(0, t - .024))).normalize();
        var side = tangent.cross(SkillMeshes.UP).normalize();
        if (side.lengthSqr() < 1e-6) side = new Vec3(1, 0, 0);
        var up = side.cross(tangent).normalize();
        double angle = lane * Math.PI + switch (profile) {
            case ABYSSAL -> t * 11 - age * .14;
            case DESTRUCTION -> t * 22 - age * .32;
            case ETERNITY -> t * 17 - age * .22;
            case SILVER -> t * 10 - age * .24;
        };
        double spread = Math.sin(t * Math.PI) * width * (profile == Profile.ETERNITY ? 2.6 : 1.7);
        return center.add(side.scale(Math.cos(angle) * spread)).add(up.scale(Math.sin(angle) * spread));
    }

    private void strip(Profile profile, DoubleFunction<Vec3> path, double width, double alpha, double age,
                       boolean tip, boolean core, int segments) {
        var type = profile.material.type(core ? profile.flow : profile.trail, com.mojang.blaze3d.vertex.VertexFormat.Mode.QUADS);
        var out = batch.getBuffer(type);
        int light = profile.material.light(net.minecraft.client.renderer.LightTexture.pack(0, 8));
        double exposure = ShaderPackState.active() ? .78 : 1;
        var previous = path.apply(0).subtract(eye);
        var point = path.apply(1d / segments).subtract(eye);
        Vec3 side = side(point.subtract(previous), previous);
        double width0 = width * widthAt(profile, 0, age, tip);
        int color0 = tint(profile, 0, age, alpha * exposure, tip, core);
        for (int i = 1; i <= segments; i++) {
            double t = (double) i / segments;
            var next = i == segments ? point : path.apply((i + 1d) / segments).subtract(eye);
            Vec3 tangent = next.subtract(previous);
            Vec3 nextSide = side(tangent, point);
            if (side.dot(nextSide) < 0) nextSide = nextSide.reverse();
            double width1 = width * widthAt(profile, t, age, tip);
            int color1 = tint(profile, t, age, alpha * exposure, tip, core);
            Vec3 a = side.scale(width0), b = nextSide.scale(width1);
            var normal = tangent.lengthSqr() < 1e-8 ? SkillMeshes.UP : side.cross(tangent).normalize();
            CinematicMaterials.quad(out, pose, previous.subtract(a), point.subtract(b), point.add(b),
                    previous.add(a), normal, (float) (i - 1) / segments, (float) t, 0, 1, color0, color1, light);
            previous = point;
            point = next;
            side = nextSide;
            width0 = width1;
            color0 = color1;
        }
    }

    private static Vec3 side(Vec3 tangent, Vec3 at) {
        var across = tangent.cross(at.reverse()).normalize();
        if (across.lengthSqr() < 1e-8) across = tangent.cross(SkillMeshes.UP).normalize();
        return across.lengthSqr() < 1e-8 ? new Vec3(1, 0, 0) : across;
    }

    private static double widthAt(Profile profile, double t, double age, boolean tip) {
        double envelope = .10 + .90 * smooth(t, 0, .28);
        double pinch = tip ? .20 + .80 * (1 - smooth(t, .82, 1)) : .35 + .65 * (1 - smooth(t, .78, 1));
        return envelope * pinch * profile.pulse(age + 3, t);
    }

    private static int tint(Profile profile, double t, double age, double alpha, boolean tip, boolean core) {
        double feather = smooth(t, 0, .17) * (tip ? 1 - .85 * smooth(t, .9, 1) : 1 - smooth(t, .89, 1));
        return SharedVfxArt.color(core ? profile.hot : profile.shadow, alpha * feather * profile.pulse(age, t));
    }

    void veil(Profile profile, Vec3 center, double radius, double gain, double age) {
        if (gain < .014 || radius < .015) return;
        double brightness = ShaderPackState.active() ? .74 : 1;
        var at = center.subtract(eye);
        int cell = switch (profile) {
            case ABYSSAL -> (int) (age * .24) & 3;
            case DESTRUCTION -> 13;
            case ETERNITY -> 8 + ((int) (age * .15) & 3);
            case SILVER -> 13;
        };
        double height = radius * switch (profile) {
            case ABYSSAL -> 1.28;
            case DESTRUCTION -> .63;
            case ETERNITY -> .55;
            case SILVER -> .83;
        };
        var sprite = profile == Profile.ABYSSAL ? VfxMaterialRegistry.SOFT_SMOKE : profile.material;
        var type = sprite.type(SharedVfxArt.texture(SharedVfxArt.MOTION), com.mojang.blaze3d.vertex.VertexFormat.Mode.QUADS);
        CinematicMaterials.mistCard(batch.getBuffer(type), pose, at, Vec3.ZERO, radius, height,
                profile == Profile.ETERNITY ? age * .019 : profile == Profile.DESTRUCTION ? -.29 : age * .027,
                SharedVfxArt.color(profile.accent, gain * brightness * profile.pulse(age, .5)),
                sprite.light(profile == Profile.ABYSSAL ? net.minecraft.client.renderer.LightTexture.pack(6, 3) : 0),
                SharedVfxArt.Uv.motion(cell));
    }
}
