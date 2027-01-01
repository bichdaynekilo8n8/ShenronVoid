package com.bich.shenron.client.renderer;

import com.bich.shenron.registry.ModItems;
import com.bich.shenron.world.fracture.GatewayGeometry;
import com.bich.shenron.world.fracture.GatewayRitualTimeline.Phase;
import com.bich.shenron.world.fracture.RelicComponents;
import com.bich.shenron.world.fracture.RelicEnergy;
import com.bich.shenron.world.fracture.UnknownGatewayPacket.Scene;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

import static com.bich.shenron.client.renderer.GatewayVfx.*;
import static com.bich.shenron.client.renderer.SkillMeshes.Asset.*;
import static com.bich.shenron.client.renderer.SkillMeshes.FORWARD;
import static com.bich.shenron.client.renderer.SkillMeshes.UP;
import static com.bich.shenron.world.fracture.GatewayRitualTimeline.*;

final class ThreeRealmsRitualRenderer {
    private static final RelicEnergy[] ENERGY = RelicEnergy.values();
    private static ItemStack projection;

    private ThreeRealmsRitualRenderer() {}

    static void preview(Scene scene, Vec3 center, double time) {
        var normal = Vec3.atLowerCornerOf(scene.facing().getNormal());
        model(scene.valid() ? GATEWAY_SIGIL : GATEWAY_INVALID, scene, 500, center.add(0,.055,0), normal,
                4.9, 1, 4.9, .85, time);
        model(GATEWAY_ARROW, scene, 501, center.add(normal.scale(4.4)).add(0,.055,0), normal,
                1.6, 1, 1.6, .89, time);
        for (int i = 0; i < scene.pads().size(); i++)
            model(SEAL[i], scene, 510 + i, pad(scene, center, i), FORWARD, 2.75, 1, 2.75, .92, time);
    }

    static void draw(PoseStack pose, Minecraft mc, Scene scene, Vec3 center, Vec3 camera,
                     double age, double clock, float partial) {
        int duration = scene.duration();
        boolean reopen = duration == 720;
        double returning = progress(duration, Phase.STABILIZATION, age);
        double awake = progress(duration, Phase.AWAKENING, age);
        double converging = progress(duration, Phase.CONVERGENCE, age);
        int hit = strike(duration);
        double afterHit = ease(age, hit, hit + 45);
        double distance = camera.distanceTo(center);
        var normal = Vec3.atLowerCornerOf(scene.facing().getNormal());
        var terrain = center.add(0, .046, 0);
        model(GATEWAY_SIGIL, scene, 10, terrain, normal, 8.5, 1, 8.5,
                (.17 + .81 * awake) * (1 - .68 * returning), age);

        var motion = motion(mc, scene, center, age, partial);
        if (distance < 102 && !scene.paused())
            project(pose, mc, scene, motion.relic(), camera, age, motion.launch(), returning);
        Vec3 sky = center.add(0, GatewayGeometry.PILLAR_HEIGHT, 0);
        double rise = 1 - afterHit * .38;
        for (int lane = 0; lane < 3; lane++) {
            Vec3 pad = pad(scene, center, lane);
            int ignition = ignition(duration, lane);
            int landed = landing(duration, lane);
            double travel = ease(age, departure(duration, lane), landed);
            double activated = ease(age, ignition - 6, ignition + 13);
            Vec3 horizontal = pad.subtract(center).multiply(1,0,1).normalize();
            double pull = ease(age, at(duration, Phase.STABILIZATION), duration - 4);
            Vec3 core = motion.core(scene, lane, pad, age, partial);
            double coreScale = (.38 + .35 * travel + .14 * Math.sin(age * (.16 + lane*.08))) * (1 - .68 * pull);
            double coreGlow = ease(age, lane * (reopen ? 8 : 36), lane * (reopen ? 8 : 36) + 32);
            model(CORE[lane], scene, 20 + lane, core,
                    new Vec3(Math.cos(age*.05+lane), .24, Math.sin(age*.05+lane)),
                    coreScale, coreScale, coreScale, coreGlow * (1 - returning), age);
            if (!scene.paused() && distance < 54 && age >= departure(duration, lane) && age < landed
                    && ((long) age + lane * 3) % (quality().arcs < 2 ? 11 : 6) == 0) {
                var path = pad.subtract(core).normalize();
                burst(mc.level, IONS[lane], scene, 24 + lane, (long)age, core, path.scale(-1));
            }
            double contact = ease(travel, .77, .999);
            double impact = ease(age, landed - 4, landed + 1)*(1-ease(age, landed + 1, landed + 25));
            if (impact > .009) {
                model(IMPACT[lane], scene, 35 + lane, pad.add(0,.033,0), FORWARD,
                        1.8+3.8*ease(age,landed,landed+25), 1, 1.8+3.8*ease(age,landed,landed+25),
                        impact, age);
                if (!scene.paused() && distance < 65 && age >= landed && age < landed + 3)
                    burst(mc.level, IONS[lane], scene, 38 + lane, (long)landed, pad, UP);
            }
            model(SEAL[lane], scene, 30 + lane, pad, FORWARD, 3.0, 1, 3.0,
                    contact * (1 - .85 * returning), age);
            double pulse = .75 + .25*Math.pow(.5 + .5*Math.sin(age * (.14 + lane*.11)), lane == 0 ? 3 : 1);
            double pillar = ease(age, ignition, ignition + (reopen ? 43 : 63));
            double gain = activated * rise * (1 - returning) * pulse;
            if (gain < .01) continue;
            var towardCenter = center.subtract(pad).multiply(1,0,1);
            double height = (sky.y - pad.y) * (.11 + .89 * pillar);
            double bend = converging * ease(age, ignition, ignition + 50);
            double radius = 1 + .07 * Math.sin(age*.09+lane);
            model(PILLAR[lane], scene, 40 + lane, pad, towardCenter, radius, height * (1-.34*bend), radius, gain * (1 - bend), age);
            model(BEND[lane], scene, 45 + lane, pad, towardCenter, radius, height,
                    Math.max(.72, towardCenter.length() / 12), gain * bend, age);
            if (distance < 115 && quality().arcs > 1)
                model(AURA[lane], scene, 50 + lane, pad, towardCenter, 1.02, height, 1.02, gain * (1 - .62*bend), age);
            model(IMPACT[lane], scene, 55 + lane, pad.add(0,.034,0), FORWARD, 5.0*radius, 1, 5.0*radius, gain*.83, age);
            if (lane == 1 && distance < 125 && age < at(duration, Phase.CONVERGENCE)
                    && (int)(age + (scene.seed() & 7)) % 13 < 5) {
                var from = pad.add(0, height*.52, 0);
                var away = pad.add(horizontal.scale(4.5)).add(0, .55, 0);
                GatewayLightningVfx.destruction(mc, scene, 59, from, away, gain*.83, age);
            }
            double priming = 1 - ease(age, prime(duration), prime(duration) + 4);
            if (age >= prime(duration) && age < hit || converging > .18 && (int) (age + lane * 3) % (19 - lane * 3) < 4) {
                var edge = pad.add(towardCenter.normalize().scale(1.2)).add(0, height*.29, 0);
                GatewayLightningVfx.bolt(mc, scene, 60 + lane, edge, age >= prime(duration) && age < hit ? pad : sky,
                        .32 + lane*.1, gain * (age >= prime(duration) && age < hit ? priming : .68), age, lane);
            }
            if (!scene.paused() && distance < 58 && lane == 0 && age < at(duration, Phase.CONVERGENCE)
                    && (long) age % 27 == 0) {
                var driftAt = pad.add(horizontal.scale(1.25)).add(0, .32, 0);
                burst(mc.level, CombatBursts.Cue.GATEWAY_ABYSS_MIST, scene, 72, (long) age, driftAt, horizontal);
            }
            if (lane == 1 && !scene.paused() && distance < 48 && age >= ignition && age < ignition + 26
                    && (long) age % 8 == 0) {
                burst(mc.level, CombatBursts.Cue.GATEWAY_DEBRIS, scene, 73, (long) age, pad.add(0, .4, 0), UP);
            }
            if (distance < 66 && !scene.paused() && (long) age % (quality().arcs == 1 ? 12 : 7) == lane * 2) {
                var emitter = pad.add(horizontal.scale(.8)).add(0,.22,0);
                burst(mc.level, IONS[lane], scene, 67 + lane, (long)age, emitter, UP);
            }
        }

        double eternity = progress(duration, Phase.ETERNITY, age);
        if (eternity > .12 && age < at(duration, Phase.CONVERGENCE) && (int)age % 17 < 4) {
            var from = pad(scene, center, 2).add(0, 6.5, 0);
            var to = pad(scene, center, Math.floorMod((int)age / 17, 2)).add(0, 9, 0);
            GatewayLightningVfx.bolt(mc, scene, 98, from, to, .32, eternity*.75, age, 0);
        }

        double gathered = ease(age, at(duration, Phase.CONVERGENCE) - 22, at(duration, Phase.STRIKE));
        double compressed = ease(age, at(duration, Phase.STRIKE), hit);
        double sphere = (1.3 + 4.5*gathered) * (1 - .61*compressed);
        double skyFade = gathered * (1 - ease(age, hit + 6, at(duration, Phase.TEAR) + 33));
        model(GATEWAY_HORIZON, scene, 100, sky, new Vec3(Math.cos(age*.04), .22, Math.sin(age*.04)),
                sphere, sphere, sphere, skyFade, age);
        model(GATEWAY_CLOUD, scene, 101, sky.add(0,-1.3,0), new Vec3(Math.cos(age*.023), .18, Math.sin(age*.023)),
                16-sphere, 4.0, 16-sphere, skyFade*.88, age);
        if (skyFade > .08 && quality().arcs > 1) {
            for (int i = 0; i < (quality().arcs > 3 ? 3 : 2); i++) {
                double angle = age*.033 + i*Math.TAU/3;
                double scl = .22 + i*.048;
                var edge = sky.add(Math.cos(angle)*(6+i), -4+i*1.65, Math.sin(angle)*(6+i));
                model(GATEWAY_RIM, scene, 103+i, edge, new Vec3(Math.cos(angle),0,Math.sin(angle)),
                        scl,scl,.50,skyFade*.59,age);
            }
        }
        if (age >= hit && age < hit + 11)
            GatewayLightningVfx.bolt(mc, scene, 110, sky, terrain, 1.72, 1 - .66*ease(age, hit, hit+11), age, 1);
        if (age >= hit && age < hit + 65) {
            double propagation = ease(age, hit, hit + 55);
            double radius = 1.5 + 38 * propagation;
            model(GATEWAY_SHOCK, scene, 111, terrain.add(0,.07,0), FORWARD, radius, 1, radius,
                    (1 - propagation) * (reduced() ? .46 : .88), age);
            if (age < hit + 10 && !scene.paused()) {
                int count = quality().arcs + 1;
                for (int i = 0; i < count; i++) {
                    double angle = Math.TAU*i/count + .7*age;
                    var offset = new Vec3(Math.cos(angle),0,Math.sin(angle)).scale(2 + 1.1*(age-hit));
                    var surface = ground(mc, center.add(offset), 4);
                    burst(mc.level, CombatBursts.Cue.GATEWAY_DEBRIS, scene, 120 + i, (long)age/3, surface, UP);
                }
            }
        }
        double drift = (.44 + .56*awake) * (1-returning);
        if (distance < 64 && !scene.paused() && (long)age % 12 == 0) {
            double angle = clock*.22;
            var dust = center.add(Math.cos(angle)*7, 1.1, Math.sin(angle)*7);
            if (drift > .1) burst(mc.level, CombatBursts.Cue.GATEWAY_MIST, scene, 135,
                    (long)age, dust, motion.rest().subtract(dust));
        }
    }

    record Motion(Player carrier, Vec3 center, Vec3 hand, Vec3 rest, Vec3 relic, double launch) {
        Vec3 core(Scene scene, int lane, Vec3 pad, double age, float partial) {
            int duration = scene.duration();
            double travel = ease(age, departure(duration, lane), landing(duration, lane));
            double awake = progress(duration, Phase.AWAKENING, age);
            Vec3 socket = carrier == null ? hand : RelicHand.destination(carrier, scene.offHand(), ENERGY[lane], partial);
            Vec3 shell = relic.add((lane-1)*.37*(.2+awake), .19, .18);
            Vec3 horizontal = pad.subtract(center).multiply(1,0,1).normalize();
            Vec3 vortex = new Vec3(-horizontal.z, 0, horizontal.x)
                    .scale(Math.sin(Math.PI * travel) * (lane == 1 ? -3.5 : 2.1 + lane));
            Vec3 core = socket.lerp(shell, launch).lerp(pad.add(0,.50,0), travel).add(vortex)
                    .add(0, Math.sin(Math.PI * travel) * (duration == 720 ? 2.3 : 4.7 + lane), 0);
            return core.lerp(center.add(0, 5.0 + lane * .8, 0), ease(age, at(duration, Phase.STABILIZATION), duration - 4));
        }
    }

    static Motion motion(Minecraft mc, Scene scene, Vec3 center, double age, float partial) {
        double awakening = 1 - progress(scene.duration(), Phase.AWAKENING, age);
        Vec3 rest = center.add(.075 * awakening * Math.sin(age * .94), 4.1 + .19 * Math.sin(age * .11),
                .052 * awakening * Math.cos(age * 1.17));
        Player carrier = mc.level.getEntity(scene.carrierId()) instanceof Player player && player.isAlive() ? player : null;
        Vec3 hand = carrier == null ? center.add(0, 1.6, 0) : RelicHand.destination(carrier, scene.offHand(), null, partial);
        boolean reopen = scene.duration() == 720;
        double launch = ease(age, 0, reopen ? 39 : 91);
        Vec3 relic = hand.lerp(rest, launch).add(0, Math.sin(launch * Math.PI) * (reopen ? .8 : 2.0), 0)
                .lerp(hand, progress(scene.duration(), Phase.STABILIZATION, age));
        return new Motion(carrier, center, hand, rest, relic, launch);
    }

    static void failure(Minecraft mc, Scene scene, Vec3 center, double age) {
        double collapse = ease(age, 0, scene.duration());
        for (int lane = 0; lane < scene.pads().size(); lane++) {
            var pad = pad(scene, center, lane);
            double lit = ease(scene.carrierId(), ignition(1500, lane) - 12, ignition(1500, lane) + 32);
            var toward = center.subtract(pad).multiply(1,0,1);
            if (lit > .01) model(PILLAR[lane], scene, 164+lane, pad, toward, 1.0,
                    (1-collapse)*(12+43*lit), 1.0, lit*(1-collapse), age);
            var root = center.add(0, 4.1, 0);
            model(SEAL[lane], scene, 175 + lane, pad, FORWARD, 2.7, 1, 2.7, .65 * (1-collapse), age);
            model(CORE[lane], scene, 180 + lane, pad.lerp(root, collapse), FORWARD,
                    .78, .78, .78, 1-collapse, age);
            if (age < 35 && (int)(age+lane)%8 < 4)
                GatewayLightningVfx.bolt(mc, scene, 190 + lane, pad.add(0,.6,0), root, .36, 1-collapse, age, lane);
        }
        double singularity = ease(scene.carrierId(), 640, 940);
        model(GATEWAY_HORIZON, scene, 196, center.add(0, GatewayGeometry.PILLAR_HEIGHT, 0), FORWARD,
                3*(1-collapse), 3*(1-collapse), 3*(1-collapse), singularity*(1-collapse), age);
        model(GATEWAY_INVALID, scene, 200, center.add(0,.06,0), FORWARD,
                7*(1-collapse), 1, 7*(1-collapse), .8 * (1-collapse), age);
    }

    static Vec3 pad(Scene scene, Vec3 center, int lane) {
        if (lane < scene.pads().size()) return Vec3.atBottomCenterOf(scene.pads().get(lane)).add(0,.04,0);
        double angle = Math.toRadians(scene.facing().toYRot()) + Math.TAU * lane / 3;
        return center.add(Math.cos(angle)*7,.04,Math.sin(angle)*7);
    }

    private static void project(PoseStack pose, Minecraft mc, Scene scene, Vec3 at, Vec3 camera,
                                double age, double launch, double returning) {
        float scale = (float) (.28 + 1.27*launch*(1-returning));
        if (launch < .015 || returning > .992) return;
        if (projection == null) {
            projection = new ItemStack(ModItems.SKYFRACTURE_RELIC.get());
            projection.set(RelicComponents.ENERGY.get(), RelicEnergy.ALL);
        }
        pose.pushPose();
        try {
            var delta = at.subtract(camera);
            pose.translate(delta.x, delta.y, delta.z);
            pose.mulPose(Axis.YP.rotation((float) (age*.049)));
            pose.scale(scale, scale, scale);
            mc.getItemRenderer().renderStatic(projection, ItemDisplayContext.GROUND, LightTexture.FULL_BRIGHT,
                    OverlayTexture.NO_OVERLAY, pose, CinematicMaterials.SHEETS, mc.level, (int)scene.seed());
            CinematicMaterials.SHEETS.endBatch();
        } finally {
            pose.popPose();
        }
    }
}
