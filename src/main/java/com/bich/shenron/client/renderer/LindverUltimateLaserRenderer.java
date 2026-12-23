package com.bich.shenron.client.renderer;

import com.bich.shenron.combat.LindverUltimateLaserRules;
import com.bich.shenron.combat.LindverUltimateLaserSystem;
import com.bich.shenron.entity.LindverEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** Textured energy within the existing, exact attack telegraph. */
public final class LindverUltimateLaserRenderer {
    private LindverUltimateLaserRenderer() { }
    public static AABB bounds(LindverEntity entity) {
        var d = entity.getUltimateLaserDirection();
        long age = com.bich.shenron.temporal.TemporalEntityTime.time(entity) - entity.getUltimateLaserStart();
        Vec3 origin = entity.position().add(LindverUltimateLaserSystem.socketOffset(entity,
                new Vec3(d.x, d.y, d.z), age, entity.getUltimateLaserPhase() == 2));
        if (entity.getUltimateLaserPhase() == 1)
            return new AABB(origin, origin).inflate(LindverUltimateLaserRules.RANGE
                    + LindverUltimateLaserRules.RADIUS * Math.sqrt(2));
        return new AABB(origin, origin.add(new Vec3(d.x, d.y, d.z)
                .scale(entity.getUltimateLaserLength())))
                .inflate(LindverUltimateLaserRules.RADIUS * Math.sqrt(2));
    }
    public static void render(LindverEntity entity, float partialTick,
                               PoseStack stack, MultiBufferSource buffers) {
        if (!entity.isAlive() || entity.getUltimateLaserPhase() == 0 || ShaderPackState.shadowPass()) return;
        long age = com.bich.shenron.temporal.TemporalEntityTime.time(entity) - entity.getUltimateLaserStart();
        // Also retire stale visuals if a removal packet is delayed.
        if (age < 0 || age >= LindverUltimateLaserRules.TOTAL_TICKS) return;
        Vec3 forward = entity.getVisualUltimateLaserDirection(partialTick);
        Vec3 side = forward.cross(Math.abs(forward.y) > .99 ? new Vec3(1,0,0) : new Vec3(0,1,0)).normalize();
        Vec3 up = side.cross(forward).normalize();
        Vec3 origin = LindverUltimateLaserSystem.socketOffset(entity, forward, age + partialTick,
                entity.getUltimateLaserPhase() == 2);
        Vec3 feet = entity.getPosition(partialTick);
        origin = CastingSocketLayer.point(entity, com.bich.shenron.combat.CastingSockets.Socket.MOUTH,
                partialTick, feet.add(origin)).subtract(feet);
        double length = entity.getUltimateLaserLength();
        if (length <= 0) return;
        double time = age + partialTick;
        boolean fire = entity.getUltimateLaserPhase() == 2;
        if (entity.isPhaseFiveUltimateShadow()) {
            // The inherited beam uses the native locked aim and ray length at the same work step.
            var raw = entity.getUltimateLaserDirection();
            Vec3 locked = new Vec3(raw.x, raw.y, raw.z).normalize();
            Vec3 start = fire ? feet.add(LindverUltimateLaserSystem.socketOffset(entity, locked, age + partialTick, true))
                    : feet.add(origin);
            Vec3 end = start.add((fire ? locked : forward).scale(length));
            var key = new PhotonSkillVfx.Key(entity.getUUID(), entity.getUltimateLaserStart(), 0);
            double radius = LindverUltimateLaserRules.RADIUS;
            var asset = PhotonSkillVfx.Asset.LINDVER_BEAM;
            var priority = PhotonSkillVfx.Priority.CUE;
            if (fire) {
                PhotonSkillVfx.beam(asset, key, start, end, radius, .88, time, priority);
                PhotonSkillVfx.beam(PhotonSkillVfx.Asset.BEAM_CORE, key, start, end, radius * .34, .94, time, priority);
                PhotonSkillVfx.surface(PhotonSkillVfx.Asset.LINDVER_CONTACT, key, end, locked.reverse(),
                        radius * .77, radius * .77, .72, time, priority);
            } else {
                double charge = Math.clamp(time / LindverUltimateLaserRules.CHARGE_TICKS, 0, 1);
                PhotonSkillVfx.model(PhotonSkillVfx.Asset.BEAM_CHARGE, key, start, forward,
                        .18 + charge, .18 + charge, .18 + charge, .87, time, priority);
                PhotonSkillVfx.beam(asset, key, start, end, radius, .25 + charge * .35, time, priority);
            }
            return;
        }
        if (fire && LindverUltimateLaserRules.pulse(age)) {
            PhotonCombatVfx.play(PhotonCombatVfx.Cue.LINDVER_BEAM, entity.getUUID(),
                    entity.getUltimateLaserStart() + age, entity.getPosition(partialTick).add(origin), forward);
        }
        // The last pulse lands at tick 150. Release the beam over the final
        // eight visual ticks; never shrink the locked warning/hit envelope.
        float fade = fire ? ShenronVisualBudget.envelope(
                time - LindverUltimateLaserRules.CHARGE_TICKS,
                LindverUltimateLaserRules.FIRE_TICKS, 0, 8) : 1.0F;
        VertexConsumer out = buffers.getBuffer(ShenronVfxGeometry.SILVER);
        double radius = LindverUltimateLaserRules.RADIUS;
        // The OUTER four-sided prism is the exact server hit volume, including flat end caps.
        tube(out, stack, origin, forward, side, up, length, radius, 4,
                faded(fire ? 0x666D16EE : 0x20FF2948, fade), Math.PI / 4);
        // Four bright warning rails expose the entire dodging envelope even with particles disabled.
        for (int i = 0; i < 4; i++) {
            double angle = Math.PI/4 + i*Math.PI/2;
            Vec3 rail = origin.add(side.scale(Math.cos(angle)*radius*Math.sqrt(2)))
                    .add(up.scale(Math.sin(angle)*radius*Math.sqrt(2)));
            tube(out, stack, rail, forward, side, up, length, .025, 4,
                    faded(0xA0FF486B, fade), Math.PI/4);
        }
        if (fire) {
            stack.pushPose();
            try {
                stack.translate(origin.x, origin.y, origin.z);
                Phase3BeamMesh.visualBeam(stack, Phase3BeamMesh.Basis.from(forward), length, radius * .9,
                        time, CinematicMaterials.reduced() ? 8 : 12, fade, 0x9f859c, 0xeee1c6);
            } finally {
                stack.popPose();
            }
            double sincePulse = (time - LindverUltimateLaserRules.CHARGE_TICKS) % 10;
            double front = Math.clamp(sincePulse / 8, 0, 1) * length;
            double width = Math.min(2.8, length - front);
            if (width > .001 && age < LindverUltimateLaserRules.TOTAL_TICKS - 1) {
                tube(out, stack, origin.add(forward.scale(front)), forward, side, up,
                        width, radius * .74, 8, faded(0xC0FFF1FF, fade * (float) (1 - sincePulse / 10)), 0);
            }
        } else {
            double charge = Math.min(1, time / LindverUltimateLaserRules.CHARGE_TICKS);
            tube(out, stack, origin, forward, side, up, .75, .12 + .58*charge,
                    12, 0xC0E560FF, time*.06);
            tube(out, stack, origin, forward, side, up, length, .018, 4, 0xA0FF7384, 0);
            if (entity.isUltimateLaserAimLocked()) {
                var end = origin.add(forward.scale(length));
                tube(out, stack, end.subtract(forward.scale(.08)), forward, side, up, .08, radius,
                        4, 0xB0F4E5FF, Math.PI / 4);
                tube(out, stack, origin, forward, side, up, length, .035, 4, 0xE0F4E5FF, 0);
            }
        }
    }
    private static int faded(int argb, float envelope) {
        return (ShenronVisualBudget.alpha(argb >>> 24, envelope) << 24) | (argb & 0x00FFFFFF);
    }
    private static void tube(VertexConsumer out, PoseStack stack, Vec3 origin, Vec3 forward,
                              Vec3 side, Vec3 up, double length, double radius, int sides,
                              int color, double rotation) {
        double cornerRadius = sides == 4 ? radius*Math.sqrt(2) : radius;
        Vec3 end = origin.add(forward.scale(length));
        for (int i = 0; i < sides; i++) {
            double a = rotation + i*Math.PI*2/sides, b = rotation + (i+1)*Math.PI*2/sides;
            Vec3 offsetA = side.scale(Math.cos(a)*cornerRadius).add(up.scale(Math.sin(a)*cornerRadius));
            Vec3 offsetB = side.scale(Math.cos(b)*cornerRadius).add(up.scale(Math.sin(b)*cornerRadius));
            Vec3 p = origin.add(offsetA), q = origin.add(offsetB);
            Vec3 r = end.add(offsetA), s = end.add(offsetB);
            triangle(out, stack, p,q,r,color); triangle(out, stack,q,s,r,color);
            triangle(out, stack,origin,q,p,color); triangle(out, stack,end,r,s,color);
        }
    }
    private static void triangle(VertexConsumer out, PoseStack stack, Vec3 a, Vec3 b, Vec3 c, int color) {
        ShenronVfxGeometry.surface(out.addVertex(stack.last(), (float)a.x,(float)a.y,(float)a.z).setColor(color));
        ShenronVfxGeometry.surface(out.addVertex(stack.last(), (float)b.x,(float)b.y,(float)b.z).setColor(color));
        ShenronVfxGeometry.surface(out.addVertex(stack.last(), (float)c.x,(float)c.y,(float)c.z).setColor(color));
    }
}
