package com.bich.shenron.client.renderer;

import com.bich.shenron.ShenronMod;
import com.bich.shenron.client.animation.ShenronSovereignDeathPose;
import com.bich.shenron.client.model.ShenronGeoModel;
import com.bich.shenron.combat.ShenronPhase5Rules;
import com.bich.shenron.entity.ShenronBossEntity;
import com.bich.shenron.world.altar.AltarEncounter;
import com.bich.shenron.world.altar.ArenaBoundary;
import com.bich.shenron.world.altar.CovenantClientConfig;
import com.bich.shenron.world.altar.CovenantPillars;
import com.bich.shenron.world.altar.ShenronMusicPacket;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import software.bernie.geckolib.cache.GeckoLibCache;
import software.bernie.geckolib.cache.object.GeoBone;
import software.bernie.geckolib.renderer.GeoObjectRenderer;
import software.bernie.geckolib.util.RenderUtil;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import static com.bich.shenron.client.renderer.CinematicRenderPipeline.COVENANT_SILVER;
import static com.bich.shenron.client.renderer.ShenronVfxGeometry.*;
import static com.bich.shenron.entity.ShenronDeathCinematic.*;

/** World-space presentation anchored by the existing encounter snapshot. */
@EventBusSubscriber(modid = ShenronMod.MODID, value = Dist.CLIENT)
public final class ShenronSovereignDeathRenderer {
    private static final int SILVER_TINT = 0xE9E5FF, VIOLET = 0xAA77EE, CYAN = 0x71DEEE, GOLD = 0xFFDA84;
    private static final GeoObjectRenderer<ShenronBossEntity> MEMORY_RENDERER = new GeoObjectRenderer<>(new ShenronGeoModel());
    private static final Echo[] MEMORIES = {
            echo("shenron_phase1", "shenron_void_shield_00", 0xC3C9F8, 1.08F),
            echo("shenron_day19_phase2", "shenron_void_cracked_00", 0xD0BAFF, 1.15F),
            echo("shenron_day19_phase2", "shenron_void_shield_10", 0x8DEFCB, 1.25F),
            echo("lindver", "lindver", 0xD4ACFF, .72F),
            echo("shenron_sovereign", "shenron_sovereign", SILVER_TINT, 1.12F)
    };
    private static final Map<Integer, Double> FOOTPRINT_EXTENT = new HashMap<>();
    private record Echo(ResourceLocation mesh, RenderType texture, int tint, float scale) {}
    private record Core(UUID owner, Vec3 position) {}
    private static Core capturedCore;

    private ShenronSovereignDeathRenderer() { }

    public static boolean active(ShenronBossEntity boss) {
        return boss.isPhase5() && !boss.isShadowClone() && (boss.isDeathCharging() || boss.isDeathCinematic());
    }

    @SubscribeEvent public static void frame(RenderFrameEvent.Pre event) { capturedCore = null; }

    @SubscribeEvent public static void ash(ClientTickEvent.Post event) {
        var mc = Minecraft.getInstance();
        var level = mc.level;
        if (level == null || mc.player == null || mc.isPaused()) return;
        var state = ShenronMusicPacket.lastCovenant(level);
        if (state == null) return;
        int age = state.ticks(level.getGameTime());
        if (age < RELEASE || age >= END || (age - RELEASE) % (CinematicMaterials.reduced() ? 24 : 12) != 0) return;
        var at = state.packet().deathScene().body(age).add(0, 1.5, 0);
        if (at.distanceToSqr(mc.player.position()) > 52 * 52) return;
        if (CinematicMaterials.reserveParticles(level, 1) > 0)
            level.addParticle(net.minecraft.core.particles.ParticleTypes.ASH, at.x, at.y, at.z, .024, .04, -.01);
    }

    public static double radius(int layout) {
        if (ArenaBoundary.forLayout(layout) == null) return 29;
        return FOOTPRINT_EXTENT.computeIfAbsent(layout, version -> {
            var center = AltarEncounter.anchor();
            var max = new double[1];
            ArenaBoundary.forLayout(version).forEachRow((z, a, b) -> {
                double x = Math.max(Math.abs(a - center.x), Math.abs(b + 1 - center.x));
                double depth = Math.max(Math.abs(z - center.z), Math.abs(z + 1 - center.z));
                max[0] = Math.max(max[0], Math.hypot(x, depth));
            });
            return max[0];
        });
    }

    @SubscribeEvent public static void render(RenderLevelStageEvent event) {
        if (!CinematicRenderPipeline.translucent(event)) return;
        var mc = Minecraft.getInstance();
        var level = mc.level;
        if (level == null) return;
        Vec3 camera = event.getCamera().getPosition();
        float partial = event.getPartialTick().getGameTimeDeltaPartialTick(false);
        var snapshot = ShenronMusicPacket.lastCovenant(level);
        var afterglow = ShenronMusicPacket.deathAfterglow(level);
        if (snapshot != null) {
            draw(event, level, snapshot.packet().bossId(), snapshot.packet().deathScene(),
                    snapshot.ticks(level.getGameTime()) + partial, partial);
        }
        for (var boss : level.getEntitiesOfClass(ShenronBossEntity.class,
                new AABB(camera, camera).inflate(112), ShenronBossEntity::isLastCovenant)) {
            UUID id = boss.getUUID();
            if (snapshot != null && id.equals(snapshot.packet().bossId())
                    || afterglow != null && id.equals(afterglow.packet().bossId())) continue;
            float age = boss.getDeathCinematicTicks() + partial;
            var feet = boss.getPosition(partial).subtract(0, rise(age), 0);
            draw(event, level, id, new ShenronMusicPacket.DeathScene(feet, boss.altarLayout(), boss.getYRot(),
                    feet.y, boss.deathExperiencePaid(), null), age, partial);
        }
        if (afterglow != null) draw(event, level, afterglow.packet().bossId(), afterglow.packet().deathScene(),
                END + ShenronMusicPacket.afterglowAge(level, afterglow) + partial, partial);
    }

    private static void draw(RenderLevelStageEvent event, ClientLevel level, UUID owner,
                             ShenronMusicPacket.DeathScene scene, float t, float partial) {
        if (t >= END + AFTERGLOW) return;
        Vec3 camera = event.getCamera().getPosition();
        Vec3 floor = scene.origin();
        Vec3 gate = scene.layout() == 0 ? floor : AltarEncounter.anchor();
        double radius = radius(scene.layout());
        double range = radius + 44;
        var minecraft = Minecraft.getInstance();
        var buffers = minecraft.renderBuffers().bufferSource();
        var pose = event.getPoseStack();
        if (scene.departure() != null && t < 17) {
            recall(event, camera, buffers, pose, scene.departure().add(0, 1.1, 0), t, true);
            recall(event, camera, buffers, pose, floor.add(0, 1.1, 0), t, false);
            buffers.endBatch(COVENANT_SILVER);
        }
        var bounds = new AABB(gate, floor).inflate(range, 2, range)
                .expandTowards(0, Math.max(49, radius * .78), 0);
        if (!bounds.contains(camera) && !event.getFrustum().isVisible(bounds)
                || Math.hypot(camera.x - gate.x, camera.z - gate.z) > range) return;
        boolean high = !CinematicMaterials.reduced()
                && minecraft.options.particles().get().getId() == 0 && camera.distanceToSqr(floor) < 94 * 94;
        int segments = high ? 64 : 28;
        Vec3 delta = floor.subtract(gate);
        Vec3 body = scene.body(t).subtract(gate);
        Vec3 core = capturedCore != null && owner.equals(capturedCore.owner)
                ? capturedCore.position.subtract(gate) : body.add(0, 1.65, 0);
        pose.pushPose();
        try {
            pose.translate(gate.x - camera.x, gate.y - camera.y, gate.z - camera.z);
            if (t < ECHOES) CovenantSwordRenderer.depart(pose, buffers, owner, body, Vec3.ZERO, t, scene.yaw(), partial,
                    net.minecraft.client.renderer.LevelRenderer.getLightColor(level,
                            net.minecraft.core.BlockPos.containing(gate.add(body).add(0, 2, 0))));
            drawMemories(pose, buffers, core, t, high);
            var out = buffers.getBuffer(COVENANT_SILVER);
            float stormLight = storm(t);
            CovenantStormRenderer.clouds(out, pose, t, high, stormLight * .83, Math.max(.9, radius / 50), true);
            CovenantStormRenderer.rift(out, pose, t, high ? 40 : 22, rift(t));
            double seal = smooth(t, TREMBLE, 155) * (1 - smooth(t, END-18, END+AFTERGLOW));
            if (seal > 0) {
                deathAltar(out, pose, level, scene.layout(), core, t, radius, seal, segments, high);
                if (t >= SWORD && t < ECHOES) swordWake(out, pose, delta, t, scene.yaw(), high);
            }
            if (t >= 291 && t < 326)
                wave(pose, Vec3.ZERO, (t - 291) / 35, radius, .66);
            if (t < TREMBLE) floorFractures(out, pose, radius, t, high);
            if (t >= 449 && t < END) shards(out, pose, core, t, high);
            if (t >= SILENCE && t < RELEASE) {
                compress(out, pose, core, t, segments);
                convergence(out, pose, core, radius, t, high);
            }
            if (t >= RELEASE && t < DISSOLVE) {
                column(out, pose, core, t, radius, segments);
                wave(pose, delta, (t - RELEASE) / (DISSOLVE - RELEASE), radius + delta.horizontalDistance(), .94);
            }
            if (t >= DISSOLVE && t < END) rain(out, pose, core, t, scene.experiencePaid(), high);
            if (t >= END && t < END + 11) {
                wave(pose, core, (t - END) / 11, 3.3, .58);
                double glow = 1 - smooth(t, END, END + 6);
                line(out, pose, core.add(0, -.18 * glow, 0), core.add(0, .8 * glow, 0),
                        .19 * glow, color(glow * .83, SILVER_TINT));
            }
            buffers.endBatch(COVENANT_SILVER);
        } finally {
            pose.popPose();
        }
    }

    private static void recall(RenderLevelStageEvent event, Vec3 camera, MultiBufferSource.BufferSource buffers,
                               PoseStack pose, Vec3 point, float tick, boolean inward) {
        if (point.distanceToSqr(camera) > 96 * 96 || !event.getFrustum().isVisible(new AABB(point, point).inflate(6))) return;
        var out = buffers.getBuffer(COVENANT_SILVER);
        float u = smooth(tick, 0, 16);
        double stroke = inward ? 1 - u : u;
        double glow = (1 - u) * (inward ? .62 : .85);
        pose.pushPose();
        try {
            var offset = point.subtract(camera);
            pose.translate(offset.x, offset.y, offset.z);
            for (int i = 0; i < (CovenantClientConfig.REDUCED.get() ? 2 : 3); i++) {
                pose.mulPose(Axis.XP.rotationDegrees(60));
                ring(out, pose, .16 + stroke * (1.7 + .34 * i), .12, 24, tick * .19, color(glow, i == 1 ? VIOLET : SILVER_TINT));
            }
        } finally {
            pose.popPose();
        }
    }

    private static void floorFractures(VertexConsumer out, PoseStack pose, double radius, float t, boolean high) {
        double light = smooth(t, 12, 39) * (1 - smooth(t, 50, TREMBLE));
        if (light <= 0) return;
        for (int i = 0; i < (high ? 8 : 4); i++) {
            double a = i * 2.39996;
            var tip = polar(2 + radius * .22 * smooth(t, 12, 63), a, .10);
            CovenantStormRenderer.planarBolt(out, pose, .085, polar(.5, a, 0), tip,
                    5745L + i * 67, .07, .55, color(light * .75, i % 2 == 0 ? VIOLET : SILVER_TINT));
        }
    }

    private static void convergence(VertexConsumer out, PoseStack pose, Vec3 core, double radius, float t, boolean high) {
        double light = smooth(t, SILENCE, LAST_HEARTBEAT) * (1 - smooth(t, RELEASE - 4, RELEASE));
        for (int i = 0; i < (high ? 12 : 6); i++) {
            double a = i * 2.39996;
            double u = (t - SILENCE) / (RELEASE - SILENCE);
            var start = polar(radius * (1 - u), a, .15 + (i % 3) * .15);
            var tip = start.lerp(core, .07 + u * .35);
            line(out, pose, start, tip, .095, color(light * .8, i % 2 == 0 ? VIOLET : SILVER_TINT));
        }
    }

    private static void deathAltar(VertexConsumer out, PoseStack pose, ClientLevel level, int layout, Vec3 core,
                                   float t, double radius, double light, int segments, boolean high) {
        pose.pushPose();
        pose.translate(0, .065, 0);
        double seal = radius * .22;
        double angle = -t * .014;
        ring(out, pose, seal, .16, segments, angle, color(.78 * light, VIOLET));
        ring(out, pose, seal * .74, .073, segments, -angle, color(.60 * light, CYAN));
        float lift = smooth(t, RELEASE, RELEASE + 18);
        if (lift > 0) for (int i = 1; i <= (high ? 3 : 2); i++) {
            pose.pushPose();
            pose.translate(0, (.35 + i * .52) * lift, 0);
            ring(out, pose, seal * (.93 + i * .33 * lift), .09, segments, angle * (i % 2 == 0 ? -i : i),
                    color(light * lift * (.72 - i * .12), i % 2 == 0 ? SILVER_TINT : VIOLET));
            pose.popPose();
        }
        for (int i = 0; i < 12; i++) {
            double a = angle + i * Math.TAU / 12;
            Vec3 start = polar(seal * .76, a - .10, .03), mark = polar(seal * .96, a, .045);
            line(out, pose, start, mark, .055, color(light * .80, SILVER_TINT));
            line(out, pose, mark, polar(seal * .76, a + .10, .03), .041, color(light * .62, CYAN));
        }
        pose.popPose();
        var pillars = CovenantPillars.forLayout(layout);
        var center = AltarEncounter.anchor();
        for (int i = 0; i < pillars.size(); ++i) {
            var pillar = pillars.get(i);
            if (!level.hasChunkAt(pillar.crown()) || level.getBlockState(pillar.crown()).isAir()) continue;
            double alpha = light * (.79 + .21 * Math.sin(t * .09 - i))
                    * (1 - smooth(t, END - 25 + i * 3, END + 4 + i * 3));
            Vec3 tip = pillar.tip().subtract(center);
            for (int edge = 0; edge < 4; edge++) {
                Vec3 foot = tip.add(polar(pillar.shaftRadius() + .09, edge * Math.TAU / 4, 0));
                line(out, pose, foot, new Vec3(foot.x, pillar.shaftBase() - center.y, foot.z),
                        .11, color(alpha * .72, edge % 2 == 0 ? CYAN : VIOLET));
            }
            pose.pushPose();
            pose.translate(tip.x, tip.y + .075, tip.z);
            ring(out, pose, pillar.shaftRadius() + .4, .095, high ? 28 : 14, angle, color(alpha, SILVER_TINT));
            pose.popPose();
            if (t < SILENCE) {
                int pieces = high ? 12 : 6;
                Vec3 last = tip;
                for (int j = 1; j <= pieces; j++) {
                    double u = (double) j / pieces;
                    Vec3 p = tip.lerp(core, u).add(0, Math.sin(Math.PI * u) * 5, 0);
                    double charge = .14 + .68 * Math.pow(.5 + .5 * Math.cos(t * .14 - u * 19 - i), 4);
                    line(out, pose, last, p, .13, color(alpha * charge, i % 2 == 0 ? CYAN : VIOLET));
                    last = p;
                }
            }
        }
        if (t < RELEASE) {
            CovenantRenderer.rubble(out, pose, t, storm(t) * .75, 0, high);
            float bolt = storm(t) * (float) Math.pow(Math.max(0, Math.sin(t * .13)), 9);
            if (bolt > .12) for (int i = 0; i < (high ? 3 : 1); i++) {
                double a = i * 2.4 + Math.floor(t / 12) * .11;
                Vec3 start = polar(seal * .90, a, 28 + i * 4);
                Vec3 end = polar(seal * .62, a + .32, 3 + i * 3);
                boundedBolt(out, pose, start, end, 431 + i * 47L + (long)t / 12,
                        high ? 7 : 4, .13, 1.8, color(bolt * .68, i % 2 == 0 ? CYAN : VIOLET));
            }
        }
    }

    private static void swordWake(VertexConsumer out, PoseStack pose, Vec3 origin, float t, float yaw, boolean high) {
        double glow = rift(t) * (1 - smooth(t, 283, ECHOES));
        Vec3 tip = CovenantSwordRenderer.departureHilt(origin, Vec3.ZERO, t, yaw);
        for (int i = 0; i < (high ? 8 : 4); i++) {
            double a = i * 2.39996 - t * .09;
            Vec3 offset = polar(.5 + (t - SWORD) * .015, a, .5 + i * .2);
            Vec3 tail = CovenantSwordRenderer.departureHilt(origin, Vec3.ZERO, t - 12 - i, yaw).add(offset);
            line(out, pose, tail, tip.add(offset.scale(.42)), .06, color(glow * .60,
                    i % 3 == 0 ? CYAN : i % 3 == 1 ? VIOLET : SILVER_TINT));
        }
    }

    private static Echo echo(String mesh, String texture, int tint, float scale) {
        return new Echo(id("geo/entity/" + mesh + ".geo.json"),
                RenderType.entityTranslucentEmissive(id("textures/entity/" + texture + ".png"), false), tint, scale);
    }

    private static ResourceLocation id(String name) { return ResourceLocation.fromNamespaceAndPath(ShenronMod.MODID, name); }

    private static void drawMemories(PoseStack pose, MultiBufferSource.BufferSource buffers, Vec3 core, float t, boolean high) {
        if (t < ECHOES || t >= FAREWELL) return;
        for (int i = 0; i < MEMORIES.length; i++) {
            float age = t - ECHOES - i * 19;
            if (age < 0 || age > 42) continue;
            Echo echo = MEMORIES[i];
            var model = GeckoLibCache.getBakedModels().get(echo.mesh);
            if (model == null) continue;
            float pull = smooth(age, 17, 39);
            float opacity = .64F * smooth(age, 0, 9) * (1 - smooth(age, 19, 42));
            double a = i * Math.TAU / MEMORIES.length + .57;
            Vec3 point = core.add(polar(5.6 * (1 - pull), a, -1.2 + .8 * pull));
            pose.pushPose();
            try {
                pose.translate(point.x, point.y, point.z);
                pose.mulPose(Axis.YP.rotation((float) (-a + Math.PI / 2)));
                float scale = echo.scale * (1 - .87F * pull);
                pose.scale(scale, scale, scale);
                var out = buffers.getBuffer(echo.texture);
                for (GeoBone bone : model.topLevelBones()) memoryBone(out, pose, bone, color(opacity, echo.tint));
                buffers.endBatch(echo.texture);
            } finally {
                pose.popPose();
            }
            if (age >= 18) {
                var out = buffers.getBuffer(COVENANT_SILVER);
                for (int strand = 0; strand < (high ? 5 : 2); strand++) {
                    Vec3 p = point.add(polar(.44 * (1 - pull), a + strand * 1.44, strand * .13));
                    line(out, pose, p, p.lerp(core, .35 + .42 * pull), .05,
                            color(smooth(age, 18, 24) * (1 - smooth(age, 32, 42)), echo.tint));
                }
                buffers.endBatch(COVENANT_SILVER);
            }
        }
    }

    private static void memoryBone(VertexConsumer out, PoseStack pose, GeoBone bone, int tint) {
        if (bone.getName().equals("death_soul_orb")) return;
        var rest = bone.getInitialSnapshot();
        pose.pushPose();
        try {
            if (rest != null) pose.translate(-rest.getOffsetX()/16, rest.getOffsetY()/16, rest.getOffsetZ()/16);
            RenderUtil.translateToPivotPoint(pose, bone);
            pose.mulPose(Axis.ZP.rotation(rest == null ? bone.getRotZ() : rest.getRotZ()));
            pose.mulPose(Axis.YP.rotation(rest == null ? bone.getRotY() : rest.getRotY()));
            pose.mulPose(Axis.XP.rotation(rest == null ? bone.getRotX() : rest.getRotX()));
            RenderUtil.translateAwayFromPivotPoint(pose, bone);
            for (var cube : bone.getCubes()) {
                pose.pushPose();
                try { MEMORY_RENDERER.renderCube(pose, cube, out, LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY, tint); }
                finally { pose.popPose(); }
            }
            for (var child : bone.getChildBones()) memoryBone(out, pose, child, tint);
        } finally {
            pose.popPose();
        }
    }

    private static void shards(VertexConsumer out, PoseStack pose, Vec3 core, float t, boolean high) {
        for (int i = 0; i < (high ? 24 : 10); i++) {
            double show = smooth(t, 449 + i % 8 * 5, 476 + i % 8 * 5)
                    * (1 - smooth(t, 640 + i % 8 * 6, 650 + i % 8 * 6));
            double a = i * 2.39996 + (t - 449) * .035;
            Vec3 p = core.add(polar(show * (1.8 + .3 * (i % 4)), a,
                    (i % 7 - 3) * .39 + .25 * Math.sin(a * 2)));
            int tint = color(show * .58, i % 4 == 0 ? CYAN : SILVER_TINT);
            tri(out, pose, p, p.add(polar(.21, a + 1.5, .15)), p.add(polar(.12, a - .7, -.1)), tint);
        }
    }

    private static void compress(VertexConsumer out, PoseStack pose, Vec3 core, float t, int segments) {
        float mass = 1 - smooth(t, SILENCE, RELEASE);
        pose.pushPose();
        try {
            pose.translate(core.x, core.y, core.z);
            int detail = segments / 2;
            for (int i = 0; i < 3; i++) {
                pose.mulPose(Axis.XP.rotationDegrees(60));
                double radius = .03 + mass * (.40 + i * .21);
                double rotation = -t * .095 + i * .72;
                Vec3 last = null;
                for (int j = 0; j <= detail; j++) {
                    double angle = rotation + j * Math.TAU / detail;
                    double warp = Math.sin(angle * 3 + t * .32 + i) * (.18 + .22 * (1 - mass));
                    Vec3 point = polar(radius * (1 + warp), angle, radius * warp * .45);
                    if (last != null) line(out, pose, last, point, .017,
                            color(.46 + .25 * (1 - mass), i == 1 ? CYAN : SILVER_TINT));
                    last = point;
                }
            }
        } finally {
            pose.popPose();
        }
    }

    private static void column(VertexConsumer out, PoseStack pose, Vec3 core, float t, double reach, int segments) {
        float pulse = (1 - smooth(t, RELEASE + 6, DISSOLVE)) * smooth(t, RELEASE - 1, RELEASE + 2);
        if (pulse <= 0) return;
        double height = Math.max(35, reach * .73);
        for (int i = 0; i < segments / 2; i++) {
            double a = i * Math.TAU / (segments / 2);
            double b = (i + 1) * Math.TAU / (segments / 2);
            double width = .49 + pulse * 1.0;
            Vec3 a0 = core.add(polar(width, a, 0)), b0 = core.add(polar(width, b, 0));
            Vec3 ah = core.add(polar(width * .22, a, height)), bh = core.add(polar(width * .22, b, height));
            int tint = color(pulse * .18, i % 3 == 0 ? VIOLET : SILVER_TINT);
            tri(out, pose, a0, b0, ah, tint);
            tri(out, pose, b0, bh, ah, tint);
        }
    }

    private static void wave(PoseStack pose, Vec3 from, double progress, double reach, double power) {
        if (progress < 0 || progress >= 1) return;
        double alpha = power * (1 - progress) * (.5 + .5 * Math.sin(Math.PI * progress));
        var buffers = CinematicMaterials.SHEETS;
        var wave = CinematicRenderPipeline.COVENANT_WAVE;
        CinematicMaterials.ground(buffers.getBuffer(wave), pose, from.add(0, .13, 0),
                1.4 + reach * progress, color(alpha * .77, 0xbcb4cb), LightTexture.FULL_BRIGHT);
        buffers.endBatch(wave);
    }

    private static void rain(VertexConsumer out, PoseStack pose, Vec3 core, float t, int paid, boolean high) {
        if (paid <= 0) return;
        double alpha = .25 + .52 * dissolve(t, paid);
        for (int i = 0; i < (high ? 35 : 12); i++) {
            double p = ((t - DISSOLVE) * (.019 + .0018 * (i % 4)) + i * .618034) % 1;
            Vec3 start = core.add(polar(p * (1.2 + (i % 9) * .43), i * 2.39996, .7 - p * (4.5 + i % 3)));
            line(out, pose, start, start.add(0, .24 + .65 * p, 0), .034,
                    color(alpha * Math.sin(Math.PI * p), i % 5 == 0 ? SILVER_TINT : GOLD));
        }
    }

    private static Vec3 polar(double radius, double angle, double y) {
        return new Vec3(Math.cos(angle) * radius, y, Math.sin(angle) * radius);
    }

    /** Called in the transformed sovereign_core frame, not an estimated chest position. */
    public static void core(PoseStack stack,MultiBufferSource buffers,ShenronBossEntity boss,float partial){
        float t=ShenronSovereignDeathPose.time(boss,partial);
        float opacity=ShenronSovereignDeathPose.alpha("sovereign_core",ShenronSovereignDeathPose.progress(boss,t),0);
        if(opacity<=0)return;
        var point = stack.last().pose().getTranslation(new org.joml.Vector3f());
        capturedCore = new Core(boss.getUUID(), Minecraft.getInstance().gameRenderer.getMainCamera()
                .getPosition().add(point.x, point.y, point.z));
        var mc=Minecraft.getInstance();
        double distance=boss.distanceToSqr(mc.gameRenderer.getMainCamera().getPosition());
        if(distance>96*96)return;
        int quality=CovenantClientConfig.REDUCED.get() ? 0 : 2-mc.options.particles().get().getId();
        int segments=quality==0?12:distance<32*32?36:20;
        var out=buffers.getBuffer(COVENANT_SILVER);
        float envelope=opacity*smooth(t,10,62)*(.68F+.32F*smooth(t,END-13,END));
        float pull=storm(t)*.55F;
        float inward=smooth(t,SILENCE,RELEASE)*(1-smooth(t,RELEASE,RELEASE+9));
        double radius=(1.15+.18*Math.sin(t*.045))*(1-.75*pull)*(1-.95*inward);
        for(int seal=0;seal<3;seal++){
            stack.pushPose();try{
                stack.mulPose(Axis.ZP.rotationDegrees((seal-1)*43+(float)Math.sin(t*.03+seal)*8));
                stack.mulPose(Axis.XP.rotationDegrees(35+seal*42));
                double rotation=t*(seal==1?-.012:.009);
                // Deliberate gaps: each seal is a collection of independent lit fragments.
                for(int j=0;j<segments;j++){
                    if(j%5==0||t>240&&j%7==2)continue;
                    double a=rotation+j*Math.PI*2/segments,b=a+Math.PI*1.5/segments;
                    double r=radius*(1+seal*.18);
                    line(out,stack,new Vec3(Math.cos(a)*r,0,Math.sin(a)*r),
                            new Vec3(Math.cos(b)*r,0,Math.sin(b)*r),.012,
                            color(envelope*(seal==1?.55:.4),seal==1?SILVER_TINT:VIOLET));
                }
            }finally{stack.popPose();}
        }
        if(quality>0&&t>TREMBLE){
            int strands=quality==2?6:3;
            for(int i=0;i<strands;i++){
                Vec3 last=null;
                for(int j=0;j<=12;j++){
                    double u=j/12D;
                    // Phase travels toward the core; never an outward dragon ray burst.
                    double a=i*2.39996+t*.035+u*5;
                    double r=(1-u)*(1.2+.3*Math.sin(t*.04+i))*(1-.95*inward);
                    Vec3 p=new Vec3(Math.cos(a)*r,(u-.5)*.8*(1-inward),Math.sin(a)*r);
                    if(last!=null)line(out,stack,last,p,.008,color(envelope*(.2+.5*u),i%2==0?SILVER_TINT:VIOLET));
                    last=p;
                }
            }
        }
        stack.pushPose();try{
            stack.mulPose(Axis.XP.rotationDegrees(90));
            double pulse=.11+.02*Math.sin(t*.12)+.12*smooth(t,END-10,END);
            ring(out,stack,pulse,.012,segments,0,color(opacity*(1-.75*inward),SILVER_TINT));
        }finally{stack.popPose();}
    }

    /** A few lit crown slivers, in the real crown frame, complete the early fracture. */
    public static void crown(PoseStack stack,MultiBufferSource buffers,float tick){
        if(Minecraft.getInstance().options.particles().get().getId()==2)return;
        var out=buffers.getBuffer(COVENANT_SILVER);
        float age=tick-30;
        double opacity=ShenronPhase5Rules.between(age,0,8)*(1-ShenronPhase5Rules.between(age,40,60));
        for(int i=0;i<5;i++){
            double a=i*2.39996+age*.018;
            Vec3 p=new Vec3(Math.cos(a)*(.18+age*.005),age*.003,Math.sin(a)*(.18+age*.006));
            Vec3 top=p.add(Math.sin(a)*.035,.10,Math.cos(a)*.035);
            tri(out,stack,p.add(-.035,-.035,0),top,p.add(.035,-.035,0),color(opacity*.65,SILVER_TINT));
        }
    }

}
