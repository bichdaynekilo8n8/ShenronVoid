package com.bich.shenron.client.renderer;

import com.bich.shenron.ShenronMod;
import com.bich.shenron.client.animation.ShenronSovereignDeathPose;
import com.bich.shenron.client.model.ShenronGeoModel;
import com.bich.shenron.combat.ShenronPhase5Rules;
import com.bich.shenron.entity.ShenronBossEntity;
import com.bich.shenron.world.altar.AltarEncounter;
import com.bich.shenron.world.altar.ArenaBoundary;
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

import com.bich.shenron.client.renderer.SkillMeshes.*;
import static com.bich.shenron.client.renderer.ShenronVfxGeometry.color;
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
        if (!SkillMeshes.frame(event)) return;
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
            recall(owner, scene.departure().add(0, 1.1, 0), t, true);
            recall(owner, floor.add(0, 1.1, 0), t, false);
        }
        var bounds = new AABB(gate, floor).inflate(range, 2, range)
                .expandTowards(0, Math.max(49, radius * .78), 0);
        if (!bounds.contains(camera) && !event.getFrustum().isVisible(bounds)
                || Math.hypot(camera.x - gate.x, camera.z - gate.z) > range) return;
        boolean high = !CinematicMaterials.reduced()
                && minecraft.options.particles().get().getId() == 0 && camera.distanceToSqr(floor) < 94 * 94;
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
            Vec3 heart = gate.add(core);
            CovenantStormRenderer.sky(owner, gate, t, storm(t) * .83, rift(t),
                    CovenantStormRenderer.DEATH_RIFT_HEIGHT, Math.max(.9, radius / 50));
            double seal = smooth(t, TREMBLE, 155) * (1 - smooth(t, END - 18, END + AFTERGLOW));
            SkillMeshes.ground(Asset.SUMMON_SEAL, new Key(owner, 2, 0), gate.add(0, .09, 0),
                    radius, radius, seal, t, Priority.BODY);
            if (t >= SWORD && t < ECHOES)
                SkillMeshes.beam(Asset.BEAM_CORE, new Key(owner, 2, 1), floor, gate.add(0, 20.1, 0),
                        .3, rift(t) * (1 - smooth(t, 283, ECHOES)), t, Priority.BODY);
            CovenantStormRenderer.wave(owner, 7, gate, t - 291, 35, radius, .66);
            if (t < TREMBLE)
                SkillMeshes.ground(Asset.SWORD_FAULT, new Key(owner, 2, 2), gate.add(0, .08, 0),
                        radius, radius, smooth(t, 0, TREMBLE), t, Priority.BODY);
            if (t >= 449 && t < END) {
                double spread = 1 - .89 * smooth(t, SILENCE, RELEASE);
                SkillMeshes.model(Asset.SILVER_SHARDS, new Key(owner, 2, 3), heart, SkillMeshes.FORWARD,
                        5 * spread, 4 * spread, 5 * spread, 1 - smooth(t, RELEASE, END), t, Priority.BODY);
            }
            if (t >= SILENCE && t < RELEASE) {
                double size = radius * (1 - smooth(t, SILENCE, RELEASE));
                SkillMeshes.ground(Asset.BLACK_COLLAPSE, new Key(owner, 2, 4), gate.add(0, .12, 0),
                        size, size, .81, t, Priority.CUE);
            }
            if (t >= RELEASE && t < DISSOLVE) {
                SkillMeshes.beam(Asset.BEAM_PLASMA, new Key(owner, 2, 5), floor, heart.add(0, 42, 0),
                        2.1, 1 - smooth(t, RELEASE, DISSOLVE), t, Priority.CUE);
                CovenantStormRenderer.wave(owner, 8, floor, t - RELEASE, DISSOLVE - RELEASE,
                        radius + delta.horizontalDistance(), .94);
            }
            if (t >= DISSOLVE && t < END)
                SkillMeshes.model(Asset.SUMMON_MOTES, new Key(owner, 2, 6), heart.add(0, 8 * (1 - smooth(t, DISSOLVE, END)), 0),
                        SkillMeshes.FORWARD, 6, 8, 6, 1 - smooth(t, END - 12, END), t, Priority.DECORATION);
            CovenantStormRenderer.wave(owner, 9, heart, t - END, 11, 3.3, .58);
        } finally {
            pose.popPose();
        }
    }

    private static void recall(UUID owner, Vec3 point, float tick, boolean inward) {
        float u = smooth(tick, 0, 16);
        double radius = 2 * (inward ? 1 - u : u);
        SkillMeshes.model(Asset.TELEPORT_DEPARTURE, new Key(owner, 2, inward ? 7 : 8), point,
                SkillMeshes.FORWARD, radius, 2, radius, (1 - u) * (inward ? .62 : .85), tick, Priority.BODY);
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
            if (age >= 18)
                SkillMeshes.beam(Asset.ABSORPTION_FLOW, new Key(echo, 2, i),
                        SkillMeshes.socket(pose, point.x, point.y, point.z), SkillMeshes.socket(pose, core.x, core.y, core.z),
                        .09, smooth(age, 18, 24) * (1 - smooth(age, 32, 42)), t, Priority.DECORATION);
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
        float glow = opacity * smooth(t, 10, 62) * (.68F + .32F * smooth(t, END - 13, END));
        double width = .23 + .13 * storm(t);
        SkillMeshes.model(Asset.RAGE_CORE, new Key(boss.getUUID(), 2, 9), capturedCore.position, SkillMeshes.FORWARD,
                width, width, width, glow, t, Priority.BODY);
    }

    public static void crown(PoseStack stack, MultiBufferSource buffers, float tick) {
        float age = tick - 30;
        double opacity = ShenronPhase5Rules.between(age, 0, 8) * (1 - ShenronPhase5Rules.between(age, 40, 60));
        Vec3 point = SkillMeshes.socket(stack, 0, 0, 0);
        SkillMeshes.model(Asset.SILVER_SHARDS, new Key(point, 2, 10), point, SkillMeshes.FORWARD,
                .42, .4, .42, opacity, age, Priority.DECORATION);
    }
}
