package com.bich.shenron.client.renderer;

import com.bich.shenron.world.ChunkAvailability;
import com.bich.shenron.ShenronMod;
import com.bich.shenron.combat.ShenronPhase5Ritual;
import com.bich.shenron.entity.ShenronBossEntity;
import com.bich.shenron.client.renderer.ShenronCinematicVfx.Track;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.joml.Quaternionf;

import static com.bich.shenron.client.renderer.ShenronCinematicVfx.Socket.*;
import static com.bich.shenron.client.renderer.ShenronCinematicVfx.point;
import static com.bich.shenron.client.renderer.ShenronPhaseProfile.ease;
import static com.bich.shenron.client.renderer.ShenronPhaseProfile.window;
import static com.bich.shenron.client.renderer.SkillMeshes.Asset.*;

/** Batches authored models. The same clock drives their poses, texture frames and the Photon cues. */
@EventBusSubscriber(modid = ShenronMod.MODID, value = Dist.CLIENT)
final class ShenronPhaseArt {
    private record Piece(long cast, int part) {}
    private static final Quaternionf FLOOR = new Quaternionf();
    private static final Vec3[] CROWN = {
            new Vec3(-1.09, .42, .69), new Vec3(-.78, 1.12, .82), new Vec3(-.28, 1.58, .75),
            new Vec3(.33, 1.47, .76), new Vec3(.78, 1.05, .80), new Vec3(1.10, .47, .72)
    };
    private static final Vec3[] ANCHORS = {
            new Vec3(-.84, 1.28, .34), new Vec3(.92, .90, -.31), new Vec3(.35, .28, .73),
            new Vec3(-.21, 1.77, .58), new Vec3(1.29, 1.11, .21), new Vec3(-1.27, .46, -.47),
            new Vec3(.58, .71, -.89), new Vec3(-.40, 1.32, -.91), new Vec3(.80, 1.71, .56),
            new Vec3(-.85, .30, .82), new Vec3(.39, 1.58, -.52), new Vec3(.66, .18, .91)
    };

    private ShenronPhaseArt() {}

    @SubscribeEvent public static void render(RenderLevelStageEvent event) {
        if (!CinematicRenderPipeline.opaque(event)) return;
        var eye = event.getCamera().getPosition();
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null) return;
        for (var tail : com.bich.shenron.combat.SilverAwakeningReceipt.tails(level)) {
            double age = level.getGameTime() - tail.tick() + CinematicRenderPipeline.context().partialTick();
            if (age < 0 || age >= 8 || tail.origin().distanceToSqr(eye) > 96 * 96) continue;
            double radius = com.bich.shenron.combat.SilverAwakeningRules.tailRadius(age);
            SovereignAssetRenderer.submitRotated(TRANSITION_SILVER_WAVE,
                    new Piece(tail.owner().getLeastSignificantBits() ^ tail.tick(), 110), tail.origin().add(0, .025, 0),
                    FLOOR, radius, 1, radius, com.bich.shenron.combat.SilverAwakeningRules.tailAlpha(age), age,
                    SkillMeshes.Priority.CUE, tail.origin().distanceTo(eye));
        }
        float partial = CinematicRenderPipeline.context().partialTick();
        for (var track : ShenronCinematicVfx.phaseTracks()) {
            var profile = ShenronPhaseProfile.of(track.id.scene());
            if (profile == null) continue;
            var center = track.terrain();
            var end = track.site == null ? track.frame.body() : track.site;
            double distance = Math.min(eye.distanceToSqr(center), eye.distanceToSqr(end));
            if (distance > 104 * 104) continue;
            double tick = track.visualAge(partial);
            double range = profile == ShenronPhaseProfile.REBIRTH && tick > 366 ? 38 : 12;
            var bounds = new AABB(center, end).inflate(range, 13, range);
            if (!bounds.contains(eye) && event.getFrustum() != null && !event.getFrustum().isVisible(bounds)) continue;
            int lod = CinematicMaterials.reduced() || distance > 58 * 58 ? 0
                    : CinematicMaterials.layered() && distance < 32 * 32 ? 2 : 1;
            switch (profile) {
                case SILVER -> silver(track, eye, tick, lod);
                case ABYSSAL -> abyss(track, eye, tick, lod);
                case INVOCATION -> invocation(track, eye, tick, lod);
                case REBIRTH -> rebirth(track, eye, tick, lod);
                case RAGE -> rage(track, eye, tick, lod);
            }
        }
    }

    private static void silver(Track s, Vec3 eye, double t, int lod) {
        var center = s.terrain();
        var heart = point(s, CHEST);
        double intake = window(t, 75, 104, 149, 164);
        double coalesce = window(t, 110, 134, 158, 164);
        double crack = window(t, 16, 50, 165, 200);
        decal(TRANSITION_SILVER_GROUND, s, 0, center, 3.8 + 1.6 * ease(t, 68, 125), crack * .75, t, eye);
        var body = s.frame.body();
        double aura = window(t, 87, 119, 190, 200);
        draw(TRANSITION_SILVER_FLOW, s, 1, body.add(0, .02, 0), new Quaternionf().rotationY(yaw(s)),
                1.28, 2.21, 1.22, .63 * aura, t, eye);
        link(TRANSITION_SILVER_FLOW, s, 2, center.add(-1.6, .08, .34), heart, .47, .64 * intake, t, eye);
        link(TRANSITION_SILVER_FLOW, s, 3, center.add(.78, .20, -1.45), heart, .36, .59 * intake, t + 2, eye);
        link(TRANSITION_SILVER_FLOW, s, 4, point(s, RIGHT_SHOULDER), point(s, RIGHT), .39, crack * .72, t, eye);
        link(TRANSITION_SILVER_FLOW, s, 5, point(s, LEFT_SHOULDER), point(s, LEFT), .31, crack * .64, t + 5, eye);
        double mantle = window(t, 115, 136, 169, 199);
        draw(TRANSITION_SILVER_FLOW, s, 6, point(s, BACK).add(0, -.65, .10), new Quaternionf().rotationY(yaw(s) + .13f),
                .81, 1.65, .5, mantle * .63, t, eye);
        debris(s, TRANSITION_SILVER_SHARD, 20, eye, t, 41, 106, 2.7, lod, false);
        debris(s, TRANSITION_SILVER_SHARD, 40, eye, t, 113, 162, 3.2, lod, true);
        debris(s, TRANSITION_SILVER_SHARD, 60, eye, t, 164, 198, 5.1, lod, false);
        for (int mark : com.bich.shenron.combat.SilverAwakeningRules.BOLTS) {
            if (t >= mark && t < mark + 4 && (lod > 0 || mark == 164))
                link(TRANSITION_SILVER_BOLT, s, 90, point(s, mark % 3 == 0 ? RIGHT : LEFT), heart.add(0, .9, 0),
                        .74, (1 - ease(t, mark, mark + 4)) * (.45 + coalesce * .42), t, eye);
        }
        wave(TRANSITION_SILVER_WAVE, s, 91, center, t, 164, 193, 10, eye);
    }

    private static void abyss(Track s, Vec3 eye, double t, int lod) {
        var center = s.terrain();
        var chest = point(s, CHEST);
        double drift = t - .85 * Math.clamp(t - 344, 0, 16);
        double corruption = window(t, 7, 147, 343, 398);
        decal(TRANSITION_ABYSS_GROUND, s, 0, center, 5.9, corruption * .75, drift, eye);
        draw(TRANSITION_ABYSS_FLOW, s, 1, point(s, BACK).add(0, -.86, 0), new Quaternionf().rotationY(yaw(s)),
                1.66, 2.25, 1.33, .81 * corruption * (1 - .81 * window(t, 330, 344, 360, 364)), drift, eye);
        link(TRANSITION_ABYSS_FLOW, s, 2, point(s, LEFT_SHOULDER), point(s, LEFT), .48, .63 * corruption, drift, eye);
        link(TRANSITION_ABYSS_FLOW, s, 3, point(s, RIGHT_SHOULDER), point(s, RIGHT), .46, .74 * corruption, drift + 4, eye);
        var back = new Vec3(.37, -.95, 1.35).yRot(-yaw(s)).add(chest);
        double split = window(t, 173, 221, 315, 361);
        double span = .35 + 2.35 * split;
        var facing = new Quaternionf().rotationY(yaw(s) + .18f).rotateZ(-.11f);
        var at = back.lerp(chest.add(0, -.53, 0), ease(t, 302, 360) * .91);
        draw(TRANSITION_ABYSS_RIFT, s, 4, at, facing, span, .35 + 2.8 * split, 1.6, split * .95, drift, eye);
        draw(TRANSITION_ABYSS_RIM, s, 5, at, facing, span, .35 + 2.8 * split, 1.7, split * .91, drift + 6, eye);
        if (t >= 300 && t < 360)
            link(TRANSITION_ABYSS_FLOW, s, 6, at.add(0, .86, 0), chest, .55, split * .79, drift, eye);
        debris(s, TRANSITION_CORRODED_PLATE, 20, eye, t, 66, 178, 3.0, lod, false);
        debris(s, TRANSITION_CORRODED_PLATE, 40, eye, t, 275, 359, 3.8, lod, true);
        for (int mark : com.bich.shenron.combat.AbyssalAwakeningRules.BOLTS) {
            if (t >= mark && t < mark + 4 && (lod > 0 || mark == 362))
                link(TRANSITION_ABYSS_BOLT, s, 90, chest, at.add(.8, 2.2, 0), .70,
                        .77 * (1 - ease(t, mark, mark + 4)), drift, eye);
        }
        wave(TRANSITION_ABYSS_WAVE, s, 91, center, t, 360, 388, 16, eye);
        wave(TRANSITION_ABYSS_WAVE, s, 92, center, t, 384, 400, 7.6, eye);
    }

    private static void invocation(Track s, Vec3 eye, double t, int lod) {
        var hand = point(s, RIGHT);
        var orientation = new Quaternionf().rotationXYZ((float)t * .034f, yaw(s) + (float)t * .04f, .28f);
        double crystal = window(t, 3, 27, 41, 49);
        draw(TRANSITION_COVENANT_CRYSTAL, s, 0, hand.add(0, .24, 0), orientation,
                .56, .77, .55, crystal, t, eye);
        if (s.site == null) return;
        var site = s.site;
        if (s.oldSite != null && s.seen - s.siteChanged < 6)
            invocationGate(s, eye, t, s.oldSite, 60, 1 - ease(s.seen - s.siteChanged, 0, 6));
        double arrives = ease(s.seen - s.siteChanged, 0, 6);
        invocationGate(s, eye, t, site, 4, arrives);
        var flight = ease(t, 42, 79);
        for (int i = 0; i < (lod == 0 ? 3 : 6); i++) {
            var delta = ANCHORS[i].scale(2.8 * Math.sin(Math.PI * flight));
            var at = hand.lerp(site.add(0, 2.2, 0), flight).add(delta);
            draw(TRANSITION_COVENANT_CRYSTAL, s, 20 + i, at, new Quaternionf().rotationXYZ(i + (float)t * .12f, i * .6f, .28f),
                    .21, .32, .21, window(t, 41, 48, 72, 87), t, eye);
        }
        if (t < 139) link(TRANSITION_ABYSS_FLOW, s, 30, hand, point(s, LINDVER), .44, .77 * window(t, 75, 99, 130, 140), t, eye);
        wave(TRANSITION_ABYSS_WAVE, s, 31, site, t, 110, 127, 4.8, eye);
        wave(TRANSITION_ABYSS_WAVE, s, 32, site, t, 140, 154, 5.7, eye);
    }

    private static void invocationGate(Track s, Vec3 eye, double t, Vec3 site, int slot, double blend) {
        double opening = window(t, 41, 79, 120, 140) * blend;
        double extent = .18 + 1.37 * opening;
        var transform = new Quaternionf().rotationY(yaw(s) + .08f).rotateZ(.06f);
        decal(TRANSITION_INVOCATION_GROUND, s, slot, site, 4.7, .89 * window(t, 11, 39, 126, 153) * blend, t, eye);
        draw(TRANSITION_INVOCATION_RIFT, s, slot + 1, site.add(0, .06, 0), transform, extent, 2.8 * opening, .87,
                .93 * opening, t, eye);
        draw(TRANSITION_INVOCATION_RIM, s, slot + 2, site.add(0, .06, 0), transform, extent, 2.8 * opening, .95,
                opening, t + 3, eye);
        var eyePose = new Quaternionf(transform).rotateX((float)Math.PI / 2);
        draw(TRANSITION_INVOCATION_EYES, s, slot + 3, site.add(0, 2.42, .26), eyePose,
                .75, 1, .36, window(t, 79, 90, 98, 100) * blend, t, eye);
        double snap = ease(t, 98, 112);
        Vec3 top = site.add(0, 2.92 + .74 * snap, .20);
        for (int i = 0; i < 2; i++) {
            double side = i == 0 ? -1 : 1;
            Vec3 offset = new Vec3(side * (1.73 + 1.6 * snap), 1.1 - .71 * snap, .16).yRot(-yaw(s));
            link(TRANSITION_CHAIN, s, slot + 10 + i, site.add(offset), top, .89,
                    opening * window(t, 61, 84, 99, 114), t, eye);
        }
    }

    private static void rebirth(Track s, Vec3 eye, double t, int lod) {
        var ground = s.terrain();
        var heart = point(s, CHEST);
        var soul = point(s, LINDVER);
        double farewell = window(t, 6, 29, 58, 78);
        double form = window(t, 59, 78, 89, 106);
        double compression = ease(t, 296, 378);
        draw(TRANSITION_SOUL, s, 0, soul.add(0, .25 + .035 * t, 0).lerp(heart, ease(t, 57, 98)),
                new Quaternionf().rotationY(yaw(s) + (float)t * .035f), .56, .72, .55,
                farewell * .74 + form * .83, t, eye);
        link(TRANSITION_SILVER_FLOW, s, 1, soul, heart, .66, form * .87, t, eye);
        decal(TRANSITION_SOVEREIGN_GROUND, s, 2, ground, 8.2 - 4.5 * compression,
                .85 * window(t, 157, 226, 378, 400), t, eye);
        draw(TRANSITION_MANTLE, s, 3, point(s, BACK).add(0, .42, 0),
                new Quaternionf().rotationY(yaw(s) + (float)(.08 * Math.sin(t * .083))),
                1.83, 2.56, 2.13, window(t, 216, 255, 377, 400) * .83, t, eye);
        double heartbeat = 0;
        for (int i = 0; i < 3; i++) {
            int key = ShenronPhase5Ritual.heartbeatTick(i);
            heartbeat = Math.max(heartbeat, window(t, key - 2, key, key + 3, key + 20) * (.65 + .14 * i));
            if (i == 1 && t >= key && t <= key + 16)
                link(TRANSITION_SILVER_FLOW, s, 10, heart, point(s, HEAD), .36, heartbeat * .79, t, eye);
        }
        double core = window(t, 103, 159, 380, 400);
        double size = .38 + .21 * core + .27 * heartbeat - .24 * compression;
        draw(TRANSITION_SOUL, s, 7, heart, new Quaternionf().rotationY((float)t * .08f),
                size, size * 1.19, size, (core + heartbeat) * .68, t, eye);
        if (lod > 0) {
            for (var item : s.armor.entrySet()) {
                int i = item.getKey();
                var mark = item.getValue();
                double key = 178 + 4 * i;
                double approach = ease(t, key - 21, key + 1);
                double gain = window(t, key - 22, key - 12, key + 1, key + 9);
                var outer = ground.add(ANCHORS[i].multiply(4.3, 1.7, 4.3));
                var shard = outer.lerp(mark.point(), approach).add(0, .74 * Math.sin(approach * Math.PI), 0);
                draw(TRANSITION_CROWN, s, 60 + i, shard, new Quaternionf().rotationXYZ((float)t * .076f, i, .68f),
                        .44, .61, .46, gain, t, eye);
            }
        }
        double crown = window(t, 213, 262, 390, 415);
        crown(s, eye, t, crown, compression);
        debris(s, TRANSITION_CROWN, 20, eye, t, 220, 351, 4.6, lod, true);
        debris(s, TRANSITION_CROWN, 40, eye, t, 380, 400, 10, lod, false);
        wave(TRANSITION_SOVEREIGN_WAVE, s, 95, ground, t, 380, 400, 32, eye);
    }

    private static void crown(Track s, Vec3 eye, double t, double opacity, double squeeze) {
        var back = point(s, BACK);
        double split = ease(t, 379, 387) * (1 - ease(t, 388, 402));
        double scale = (1.15 - .51 * squeeze + .94 * split) * s.frame.boss().getScale();
        for (int i = 0; i < CROWN.length; i++) {
            var piece = CROWN[i].scale(scale).add(0, .06 * Math.sin(t * .067 + i * 1.8), .5).yRot(-yaw(s));
            var turn = new Quaternionf().rotationY(yaw(s) + (i - 2.5f) * .19f)
                    .rotateZ((i - 2.5f) * -.29f).rotateX((float)(split * .4));
            draw(TRANSITION_CROWN, s, 80 + i, back.add(piece), turn, .35, .53, .34,
                    opacity * ease(t, 217 + 4 * i, 238 + 4 * i), t + i, eye);
        }
    }

    static void settledCrown(ShenronBossEntity boss, float partial) {
        var mc = Minecraft.getInstance();
        if (!CinematicRenderPipeline.mainView() || boss.isDeathCinematic() || boss.isDeathCharging()
                || boss.isInvisible() || boss.isShadowClone() || boss.isPhase5Mirror()
                || !boss.shouldRenderSovereign() || boss.isPhaseFiveAwakening() || boss.isFinalRage()) return;
        var eye = mc.gameRenderer.getMainCamera().getPosition();
        Vec3 center = boss.getPosition(partial).add(0, 1.38 * boss.getScale(), 0);
        if (eye.distanceToSqr(center) > 85 * 85) return;
        float yaw = (float)Math.toRadians(net.minecraft.util.Mth.rotLerp(partial, boss.yBodyRotO, boss.yBodyRot));
        for (int i = 0; i < CROWN.length; i++) {
            Vec3 at = center.add(CROWN[i].add(0, -.04, .33).scale(boss.getScale()).yRot(-yaw));
            SovereignAssetRenderer.submitRotated(TRANSITION_CROWN,
                    new Piece(boss.getUUID().getMostSignificantBits() ^ boss.getUUID().getLeastSignificantBits(), 80 + i), at,
                    new Quaternionf().rotationY(yaw + (i - 2.5f) * .19f).rotateZ((i - 2.5f) * -.29f),
                    .31, .48, .31, .71, boss.level().getGameTime() + partial,
                    SkillMeshes.Priority.BODY, eye.distanceTo(at));
        }
    }

    private static void rage(Track s, Vec3 eye, double t, int lod) {
        var heart = point(s, CHEST);
        double heat = .41 + .59 * ease(t, 30, 850);
        double flame = ease(t, 4, 32) * (1 - .37 * ease(t, 845, 900));
        double tremor = .83 + .17 * Math.sin(t * .27);
        double core = .43 + .56 * ease(t, 2, 16);
        draw(TRANSITION_CORRODED_PLATE, s, 0, heart, new Quaternionf().rotationY(yaw(s)),
                .56 * core, .69 * core, .45 * core, .64 + .28 * heat * tremor, t, eye);
        double amp = .77 + .49 * heat;
        Vec3 back = point(s, BACK);
        draw(TRANSITION_RAGE_FLAME, s, 1, back.add(0, -.45, 0), new Quaternionf().rotationY(yaw(s)).rotateZ(.24f),
                1.3 * amp, 2.48 * amp, .86 * amp, .89 * flame, t, eye);
        draw(TRANSITION_RAGE_FLAME, s, 2, point(s, LEFT_SHOULDER), new Quaternionf().rotationY(yaw(s)).rotateZ(-.53f),
                .57 * amp, 1.25 * amp, .44 * amp, flame * .81, t + 4, eye);
        if (lod > 0)
            draw(TRANSITION_RAGE_FLAME, s, 3, point(s, RIGHT).add(0, -.18, 0), new Quaternionf().rotationY(yaw(s)).rotateZ(.75f),
                    .46, .98 * amp, .42, flame * .69, t + 6, eye);
        if (t >= 192 && t % (t >= 620 ? 13 : 27) < 4) {
            link(TRANSITION_RAGE_BOLT, s, 4, point(s, LEFT), point(s, HEAD).add(.33, .70, 0), .67,
                    (.58 + heat * .24) * (1 - t % (t >= 620 ? 13 : 27) / 5), t, eye);
        }
        debris(s, TRANSITION_CROWN, 20, eye, t, 0, 27, 3.6, lod, false);
        if (lod > 0) debris(s, TRANSITION_CORRODED_PLATE, 41, eye, t % 115, 0, 41, 2.7, 0, false);
        wave(TRANSITION_ABYSS_WAVE, s, 90, s.terrain(), t, 4, 28, 8.3, eye);
        wave(TRANSITION_ABYSS_WAVE, s, 91, s.terrain(), t, 816, 855, 11.2, eye);
    }

    private static void debris(Track t, SkillMeshes.Asset asset, int slot, Vec3 eye, double age, int start, int end,
                               double range, int lod, boolean inward) {
        if (age < start || age >= end) return;
        int count = lod == 0 ? 4 : lod == 1 ? 8 : ANCHORS.length;
        var heart = point(t, CHEST);
        for (int i = 0; i < count; i++) {
            double u = ease(age, start + i * .68, end - 6);
            Vec3 origin = ANCHORS[i].yRot(-yaw(t)).add(heart.x, t.frame.body().y, heart.z);
            Vec3 outer = origin.add(ANCHORS[i].multiply(range, .57 * range, range));
            Vec3 at = inward ? outer.lerp(heart, u) : origin.lerp(outer, u);
            at = at.add(0, (.76 + .13 * i) * Math.sin(u * Math.PI), 0);
            double alpha = window(age, start + i * .68, start + 7 + i * .68, end - 11, end);
            double scale = (.38 + .17 * Math.sin(i * 1.78)) * (inward ? 1 - .71 * u : 1 - .31 * u);
            draw(asset, t, slot + i, at, new Quaternionf().rotationXYZ((float)(i + 3.4 * u), i * .77f,
                    (float)(i * .29 - 3.7 * u)), scale, scale * 1.39, scale, alpha, age + i, eye);
        }
    }

    private static void wave(SkillMeshes.Asset asset, Track s, int piece, Vec3 at, double t, double start, double end,
                             double radius, Vec3 eye) {
        double spread = ease(t, start, end);
        double alpha = window(t, start - .5, start + 3, start + 6, end);
        if (alpha <= .01) return;
        draw(asset, s, piece, at, FLOOR, Math.max(.6, radius * spread), .84 + 2.4 * spread,
                Math.max(.6, radius * spread), alpha, t * .88, eye);
    }

    private static float yaw(Track frame) {
        return (float)Math.toRadians(-frame.frame.boss().yBodyRot);
    }

    private static void decal(SkillMeshes.Asset asset, Track owner, int part, Vec3 at, double radius,
                              double alpha, double time, Vec3 eye) {
        draw(asset, owner, part, at.add(0, .037, 0), FLOOR, radius, 1, radius, alpha, time, eye);
    }

    private static void link(SkillMeshes.Asset asset, Track owner, int part, Vec3 a, Vec3 b, double width,
                             double alpha, double time, Vec3 eye) {
        if (alpha <= .01) return;
        Vec3 delta = b.subtract(a);
        if (delta.lengthSqr() <= .003) return;
        var direction = delta.normalize();
        var rotation = new Quaternionf().rotationTo(0, 1, 0, (float)direction.x, (float)direction.y, (float)direction.z);
        draw(asset, owner, part, a, rotation, width, delta.length(), width, alpha, time, eye);
    }

    private static void draw(SkillMeshes.Asset asset, Track owner, int part, Vec3 at, Quaternionf rotation,
                             double w, double h, double d, double alpha, double time, Vec3 eye) {
        if (alpha < .009 || w < .001 || h < .001 || d < .001) return;
        if (CinematicMaterials.reduced()) alpha *= .77;
        SovereignAssetRenderer.submitRotated(asset, new Piece(owner.soundOwner(), part), at, rotation, w, h, d,
                alpha, time, part >= 90 ? SkillMeshes.Priority.CUE : SkillMeshes.Priority.BODY, eye.distanceTo(at));
    }

    static Vec3 floor(ClientLevel level, Vec3 guess) {
        var mc = Minecraft.getInstance();
        if (mc.player == null || !ChunkAvailability.hasChunk(level, BlockPos.containing(guess))) return guess;
        var hit = level.clip(new ClipContext(guess.add(0, 2, 0), guess.add(0, -8, 0), ClipContext.Block.COLLIDER,
                ClipContext.Fluid.NONE, mc.player));
        return hit.getType() == HitResult.Type.BLOCK ? hit.getLocation().add(0, .015, 0) : guess;
    }
}
