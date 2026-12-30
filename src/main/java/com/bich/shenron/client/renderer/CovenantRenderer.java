package com.bich.shenron.client.renderer;

import com.bich.shenron.world.altar.VoidColosseum;
import com.bich.shenron.ShenronMod;
import com.bich.shenron.client.event.ShenronDeathCameraShake;
import com.bich.shenron.combat.ShenronSwordRules;
import com.bich.shenron.entity.ShenronBossEntity;
import com.bich.shenron.registry.ModItems;
import com.bich.shenron.world.altar.AltarEncounter;
import com.bich.shenron.world.altar.CovenantClientConfig;
import com.bich.shenron.world.altar.CovenantPacket;
import com.bich.shenron.world.altar.CovenantPillars;
import com.bich.shenron.world.altar.ShatteredVoidSigilItem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.client.event.RenderGuiEvent;
import net.neoforged.neoforge.client.event.ViewportEvent;
import software.bernie.geckolib.animatable.client.GeoRenderProvider;

import com.bich.shenron.client.renderer.SkillMeshes.*;
import static com.bich.shenron.client.renderer.ShenronVfxGeometry.color;
import static com.bich.shenron.world.altar.CovenantTimeline.*;

/** Client-local geometry and brief impulses, driven by the altar's server start tick. */
@EventBusSubscriber(modid = ShenronMod.MODID, value = Dist.CLIENT)
public final class CovenantRenderer {
    private static final Vec3 CENTER = AltarEncounter.anchor();
    private static final AABB VOLUME = new AABB(-108, -6, -96, 108, 66, 104).minmax(CAGE_BOUNDS);
    private static final class ExpandedVolume {
        static final AABB BOUNDS = VoidColosseum.blueprint().bounds().inflate(1).minmax(VOLUME);
    }

    private CovenantRenderer() { }

    @SubscribeEvent public static void beginFrame(RenderFrameEvent.Pre event) { CovenantSwordRenderer.beginFrame(); }

    @SubscribeEvent
    public static void render(RenderLevelStageEvent event) {
        boolean skyPass = CinematicRenderPipeline.sky(event);
        if (!skyPass && !SkillMeshes.frame(event)) return;
        var mc = Minecraft.getInstance();
        var level = mc.level;
        if (level == null) return;
        var scene = CovenantPacket.scene(level);
        if (scene == null) return;
        var camera = event.getCamera().getPosition();
        double distance = camera.distanceToSqr(CENTER);
        if (!visibleFrom(scene.altarLayout(), camera)) return;
        float partial = event.getPartialTick().getGameTimeDeltaPartialTick(false);
        double age = Math.max(0, level.getGameTime() - scene.start() + partial);
        double recovery = 1 - ShenronSwordRules.between(age, RESTORE, END);
        var buffers = mc.renderBuffers().bufferSource();
        var stack = event.getPoseStack();
        if (skyPass) {
            if (!CinematicMaterials.reduced() && CovenantStormRenderer.darkness(age) > 0
                    && event.getCamera().getFluidInCamera() == net.minecraft.world.level.material.FogType.NONE) {
                SkyfractureSceneRenderer.veil(event, CovenantStormRenderer.darkness(age) * .72, 0x786d87);
            }
            return;
        }
        var bounds = scene.altarLayout() == VoidColosseum.VERSION ? ExpandedVolume.BOUNDS : VOLUME;
        if (!bounds.contains(camera) && !event.getFrustum().isVisible(bounds)) return;
        Vec3 actor = actorOffset(level, scene, age, partial);
        stack.pushPose();
        try {
            stack.translate(CENTER.x - camera.x, CENTER.y - camera.y, CENTER.z - camera.z);
            CovenantSwordRenderer.render(stack, buffers, scene.id(), age, partial,
                    net.minecraft.client.renderer.LevelRenderer.getLightColor(level,
                            net.minecraft.core.BlockPos.containing(CENTER.add(0, 2, 0))));
            sigil(stack, buffers, age, partial);
            double reach = CAGE_SCALE * (3 + 8.4 * ShenronSwordRules.between(age, 0, SKY));
            SkillMeshes.ground(Asset.SUMMON_SEAL, new Key(scene.id(), scene.start(), 0), CENTER.add(0, .04, 0),
                    reach, reach, recovery, age, Priority.CUE);
            SkillMeshes.ground(Asset.SUMMON_RUNES, new Key(scene.id(), scene.start(), 1),
                    CENTER.add(0, sigilHeight(age) * CAGE_SCALE, 0), 1.65, 1.65, sigilOpacity(age), age, Priority.BODY);
            var pillars = CovenantPillars.forLayout(scene.altarLayout());
            for (int i = 0; i < pillars.size(); i++) {
                var pillar = pillars.get(i);
                double elapsed = age - CovenantPillars.ignitionTick(i, pillars.size());
                if (elapsed < 0 || !level.hasChunkAt(pillar.crown()) || level.getBlockState(pillar.crown()).isAir()) continue;
                double glow = ShenronSwordRules.between(elapsed, 0, 21) * recovery;
                SkillMeshes.beam(Asset.BEAM_PLASMA, new Key(scene.id(), scene.start(), 10 + i),
                        new Vec3(pillar.tip().x, pillar.shaftBase(), pillar.tip().z), pillar.tip(),
                        pillar.shaftRadius() + .03, glow, age, Priority.BODY);
                SkillMeshes.beam(Asset.STORM_BOLT, new Key(scene.id(), scene.start(), 100 + i),
                        pillar.tip(), CENTER.add(PORTAL_CENTER), .22, glow * envelope(age, SKY, RIFT, EMERGE, GRIP),
                        age, Priority.DECORATION);
            }
            CovenantStormRenderer.summon(scene.id(), CENTER, age, actor);
        } finally {
            stack.popPose();
        }
    }

    private static Vec3 actorOffset(ClientLevel level, CovenantPacket scene, double age, float partial) {
        if (age < EMERGE || age > GRIP + 10) return null;
        for (var boss : level.getEntitiesOfClass(ShenronBossEntity.class, new AABB(CENTER, CENTER).inflate(3),
                b -> b.isCovenantSummoning() && b.getUUID().equals(scene.id())))
            return arrivalOffset(age, Mth.rotLerp(partial, boss.yBodyRotO, boss.yBodyRot));
        return null;
    }

    @SubscribeEvent
    public static void fog(ViewportEvent.ComputeFogColor event) {
        var level = Minecraft.getInstance().level;
        if (level == null || event.getCamera().getFluidInCamera() != net.minecraft.world.level.material.FogType.NONE) return;
        var scene = CovenantPacket.scene(level);
        if (scene == null) return;
        float weight = (float) (CovenantStormRenderer.darkness(level.getGameTime() - scene.start() + event.getPartialTick())
                * (.52 - .28 * Math.clamp(event.getCamera().getPosition().distanceTo(CENTER) / 112, 0, 1)));
        event.setRed(Mth.lerp(weight, event.getRed(), .027F));
        event.setGreen(Mth.lerp(weight, event.getGreen(), .013F));
        event.setBlue(Mth.lerp(weight, event.getBlue(), .071F));
    }

    @SubscribeEvent
    public static void flash(RenderGuiEvent.Post event) {
        var mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null || CovenantClientConfig.REDUCED.get()
                || mc.player.distanceToSqr(CENTER) > 36 * 36) return;
        var scene = CovenantPacket.scene(mc.level);
        if (scene == null) return;
        double age = mc.level.getGameTime() - scene.start() + event.getPartialTick().getGameTimeDeltaPartialTick(false);
        double flash = .32 * envelope(age, SWORD_IMPACT - .35, SWORD_IMPACT + .65, SWORD_IMPACT + 1.2, SWORD_IMPACT + 4)
                + .34 * ShenronSwordRules.between(age, END - 1.15, END - .24);
        if (flash <= 0) return;
        var gui = event.getGuiGraphics();
        gui.fill(0, 0, gui.guiWidth(), gui.guiHeight(), color(flash, 0xBFE8FF));
    }

    private static void sigil(PoseStack stack, MultiBufferSource.BufferSource buffers, double age, float partial) {
        double opacity = sigilOpacity(age);
        if (opacity <= 0) return;
        var item = (ShatteredVoidSigilItem) ModItems.SHATTERED_VOID_SIGIL.get();
        if (!(GeoRenderProvider.of(item).getGeoItemRenderer() instanceof ShatteredVoidSigilRenderer renderer)) return;
        double lift = ShenronSwordRules.between(age, 74, 164);
        float size = (float) ((2.05 + .55 * lift) * (.67 + .33 * opacity));
        stack.pushPose();
        stack.translate(0, sigilHeight(age), 0);
        stack.mulPose(Axis.YP.rotationDegrees((float) (10 + age * 1.1)));
        stack.mulPose(Axis.ZP.rotationDegrees((float) (6 * Math.sin(age * .035))));
        stack.scale(size, size, size);
        renderer.renderOnAltar(stack, item, buffers, partial, opacity);
        stack.popPose();
    }

    private static double sigilOpacity(double age) { return envelope(age, 0, 22, 150, 211); }

    private static double sigilHeight(double age) {
        return 2.65 + (PORTAL_HEIGHT - 2.65) * ShenronSwordRules.between(age, 74, 164) + .19 * Math.sin(age * .13);
    }

    @SubscribeEvent
    public static void effects(ClientTickEvent.Post event) {
        var mc = Minecraft.getInstance();
        var level = mc.level;
        if (level == null || mc.player == null || mc.isPaused()
                || CAGE_BOUNDS.distanceToSqr(mc.player.position()) > 24 * 24) return;
        var scene = CovenantPacket.scene(level);
        if (scene == null) return;
        long age = level.getGameTime() - scene.start();
        boolean reduced = CovenantClientConfig.REDUCED.get();
        boolean nearAltar = mc.player.distanceToSqr(CENTER) <= 48 * 48;
        if (nearAltar && !reduced && (age == SWORD_IMPACT || age == LAND || age == END - 1)) {
            ShenronDeathCameraShake.register(level, CENTER, age == END - 1 ? 12 : 20, 0,
                    age == SWORD_IMPACT ? 23 : 12, age == LAND ? .37F : .65F,
                    () -> Minecraft.getInstance().level == level && (age == END - 1 || CovenantPacket.scene(level) == scene));
        }
        if (nearAltar && (age == SWORD_IMPACT || age == LAND))
            CombatBursts.play(CombatBursts.Cue.CINEMATIC, scene.id(), age, CENTER, SkillMeshes.UP);
    }
}
