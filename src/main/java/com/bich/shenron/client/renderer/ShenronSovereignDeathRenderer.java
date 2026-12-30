package com.bich.shenron.client.renderer;

import com.bich.shenron.ShenronMod;
import com.bich.shenron.client.model.ShenronGeoModel;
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
    private static final int SILVER_TINT = 0xE9E5FF;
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
            double seal = smooth(t, TREMBLE, 155) * (1 - smooth(t, END - 18, END + AFTERGLOW));
            SkillMeshes.ground(Asset.SUMMON_SEAL, new Key(owner, 2, 0), gate.add(0, .09, 0),
                    radius, radius, seal, t, Priority.BODY);
            if (t < TREMBLE)
                SkillMeshes.ground(Asset.SWORD_FAULT, new Key(owner, 2, 2), gate.add(0, .08, 0),
                        radius, radius, smooth(t, 0, TREMBLE), t, Priority.BODY);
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

    public static void captureCore(UUID boss, Vec3 point) {
        capturedCore = new Core(boss, point);
    }
}
