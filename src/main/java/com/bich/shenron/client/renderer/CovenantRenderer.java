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
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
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

import static com.bich.shenron.client.renderer.CinematicRenderPipeline.COVENANT_SILVER;
import static com.bich.shenron.client.renderer.ShenronVfxGeometry.*;
import static com.bich.shenron.world.altar.CovenantTimeline.*;

/** Client-local geometry and brief impulses, driven by the altar's server start tick. */
@EventBusSubscriber(modid = ShenronMod.MODID, value = Dist.CLIENT)
public final class CovenantRenderer {
    private static final int VIOLET = 0x8D48F4, LILAC = 0xC599FF, WHITE = 0xF2DCFF, CYAN = 0x45DFFF;
    private static final Vec3 CENTER = AltarEncounter.anchor();
    private static final AABB VOLUME = new AABB(-108, -6, -96, 108, 66, 104).minmax(CAGE_BOUNDS);
    private static final class ExpandedVolume {
        static final AABB BOUNDS = VoidColosseum.blueprint().bounds().inflate(1).minmax(VOLUME);
    }
    private static final double TAU = 2 * Math.PI;

    private CovenantRenderer() { }

    @SubscribeEvent public static void beginFrame(RenderFrameEvent.Pre event) { CovenantSwordRenderer.beginFrame(); }

    @SubscribeEvent
    public static void render(RenderLevelStageEvent event) {
        boolean skyPass = CinematicRenderPipeline.sky(event);
        if (!skyPass && !CinematicRenderPipeline.translucent(event)) return;
        var mc = Minecraft.getInstance();
        var level = mc.level;
        if (level == null) return;
        var scene = CovenantPacket.scene(level);
        if (scene == null) return;
        var camera = event.getCamera().getPosition();
        double distance = camera.distanceToSqr(CENTER);
        if (!visibleFrom(scene.altarLayout(), camera)) return;
        boolean detailed = !CinematicMaterials.reduced() && distance < 64 * 64;
        int segments = detailed ? Math.min(ShenronVisualBudget.segments(distance), 48) : 20;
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
            var out = buffers.getBuffer(COVENANT_SILVER);
            altar(out, stack, age, recovery, segments, detailed);
            sigilAura(out, stack, age, segments, detailed);
            pillars(out, stack, level, scene.altarLayout(), age, recovery, detailed);
            pillarLightning(out, stack, level, scene.altarLayout(), age, detailed);
            CovenantStormRenderer.clouds(out, stack, age, detailed);
            sky(out, stack, age, segments, detailed);
            CovenantStormRenderer.rift(out, stack, age, detailed ? 32 : 16);
            CovenantStormRenderer.column(out, stack, age, detailed);
            CovenantStormRenderer.impact(out, stack, age, segments, detailed);
            if (actor != null) revealLightning(out, stack, actor, age);
            swordWake(out, stack, age, segments, detailed);
            shock(out, stack, age - SWORD_IMPACT, 0, 0, 23, segments);
            if (actor != null) shock(out, stack, age - LAND, actor.x, actor.z, 9, segments);
        } finally {
            stack.popPose();
        }
        buffers.endBatch(COVENANT_SILVER);
    }

    private static Vec3 actorOffset(ClientLevel level, CovenantPacket scene, double age, float partial) {
        if (age < EMERGE || age > GRIP + 10) return null;
        for (var boss : level.getEntitiesOfClass(ShenronBossEntity.class, new AABB(CENTER, CENTER).inflate(3),
                b -> b.isCovenantSummoning() && b.getUUID().equals(scene.id())))
            return arrivalOffset(age, Mth.rotLerp(partial, boss.yBodyRotO, boss.yBodyRot));
        return null;
    }

    private static void revealLightning(VertexConsumer out, PoseStack stack, Vec3 actor, double age) {
        double power = envelope(age, EMERGE + 5, EMERGE + 30, LAND + 4, GRIP + 10);
        if (power <= 0) return;
        double toActor = ShenronSwordRules.between(age, LAND + 12, GRIP);
        long pulse = (long) age / 5;
        for (int i = 0; i < 3; i++) {
            double angle = .8 + i * TAU / 3 + pulse * .19;
            double flare = power * (.31 + .69 * Math.pow(.5 + .5 * Math.sin(age * .81 + i), 4));
            Vec3 edge = CovenantStormRenderer.columnEdge(age, angle, actor.y + .04)
                    .lerp(actor.add(polar(1.65, angle, .04)), toActor);
            boundedBolt(out, stack, edge,
                    actor.add(polar(1.05, angle + .8, 3.9)), 891 + i * 199 + pulse, 7, .064 * Math.sqrt(CAGE_SCALE), .49,
                    color(flare, i % 2 == 0 ? CYAN : LILAC));
        }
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

    private static void sigilAura(VertexConsumer out, PoseStack stack, double age, int segments, boolean detailed) {
        double opacity = sigilOpacity(age);
        if (opacity <= 0) return;
        stack.pushPose();
        stack.translate(0, sigilHeight(age) - 1.3, 0);
        ring(out, stack, 1.32, .045, segments, age * .028, color(.65 * opacity, LILAC));
        if (detailed) {
            ring(out, stack, 1.65, .027, segments, -age * .028, color(.45 * opacity, VIOLET));
            for (int i = 0; i < 4; i++) {
                double a = age * .028 + i * TAU / 4;
                line(out, stack, polar(1.27, a, 0), polar(1.69, a, .12), .048, color(.73 * opacity, WHITE));
            }
        }
        stack.popPose();
    }

    private static void altar(VertexConsumer out, PoseStack stack, double age, double recovery, int segments, boolean detailed) {
        double spread = ShenronSwordRules.between(age, 0, SKY);
        double surge = envelope(age, SWORD_IMPACT, SWORD_IMPACT + 4, SWORD_IMPACT + 12, SWORD_IMPACT + 38);
        stack.pushPose();
        stack.translate(0, .045, 0);
        stack.scale((float) CAGE_SCALE, (float) CAGE_SCALE, (float) CAGE_SCALE);
        ring(out, stack, 3 + 8.4 * spread, .11 + .12 * surge, segments, 0, color(.7 * spread * recovery, surge > .45 ? CYAN : LILAC));
        ring(out, stack, 1.8 + 5.4 * spread, .055, segments, 0, color(.54 * recovery, VIOLET));
        for (int i = 0; i < 12; i++) {
            double glow = ShenronSwordRules.between(age, i * 6 + 12, i * 6 + 29) * recovery;
            if (glow <= 0) continue;
            double angle = (i + .5) * TAU / 12;
            double radius = 2.6 + 7.9 * spread;
            var a = polar(radius - .46, angle - .031, .02);
            var b = polar(radius + .23, angle, .02);
            var c = polar(radius - .46, angle + .031, .02);
            line(out, stack, a, b, .041, color(.85 * glow, WHITE));
            line(out, stack, b, c, .041, color(.65 * glow, LILAC));
            if (detailed) line(out, stack, a, c, .026, color(.66 * glow, LILAC));
        }
        stack.popPose();
        double rubble = envelope(age, 10, 105, 360, 485);
        double kick = envelope(age, SWORD_IMPACT, SWORD_IMPACT + 12, SWORD_IMPACT + 18, SWORD_IMPACT + 60);
        if (rubble > 0) {
            stack.pushPose();
            try {
                stack.scale((float) CAGE_SCALE, (float) CAGE_SCALE, (float) CAGE_SCALE);
                rubble(out, stack, age, rubble, kick, detailed);
            } finally {
                stack.popPose();
            }
        }
    }

    static void rubble(VertexConsumer out, PoseStack stack, double age, double rubble, double kick, boolean detailed) {
        if (rubble > 0) for (int i = 0; i < (detailed ? 20 : 8); i++) {
            double a = i * 2.39996 + age * (.012 + i % 3 * .003);
            double radius = 3 + i % 7 * 1.13 - 1.7 * kick;
            Vec3 p = polar(radius, a, .2 + rubble * (1.3 + i % 7 * 1.17 + .6 * Math.sin(age * .064 + i))
                    + kick * (2.4 + i % 5 * .54));
            double s = .12 + i % 4 * .065;
            Vec3 top = p.add(0, s * 1.5, 0);
            Vec3 left = p.add(-s, 0, -.4 * s), right = p.add(s, -.4 * s, 0), tip = p.add(0, -s, s);
            tri(out, stack, top, left, tip, color(.87 * rubble, 0x392950));
            tri(out, stack, top, tip, right, color(.84 * rubble, 0x64507A));
            tri(out, stack, left, right, tip, color(.87 * rubble, 0x251D36));
        }
    }

    private static void pillarLightning(VertexConsumer out, PoseStack stack, ClientLevel level, int layout,
                                        double age, boolean detail) {
        double charge = envelope(age, SWORD_DROP - 7, SWORD_IMPACT + 3, EMERGE + 12, LAND + 13);
        if (charge <= 0) return;
        var all = CovenantPillars.forLayout(layout);
        int count = Math.min(6, all.size());
        long pulse = (long) age / 4;
        Vec3 sink = new Vec3(0, Math.clamp(swordTipHeight(age) + 2.15 * swordScale(age), 1.3, PORTAL_HEIGHT), 0);
        for (int i = 0; i < count; i++) {
            var from = all.get(i * all.size() / count);
            if (!level.hasChunkAt(from.crown()) || level.getBlockState(from.crown()).isAir()) continue;
            var crest = from.tip().subtract(CENTER);
            double glow = charge * (.27 + .72 * Math.pow(.5 + .5 * Math.sin(age * .53 + i * 1.46), 4));
            boundedBolt(out, stack, crest, sink, 1240 + i * 119L + pulse, detail ? 12 : 7, .11, 1.4,
                    color(glow, i % 2 == 0 ? CYAN : LILAC));
            if (detail && (pulse + i) % 3 == 0) {
                var next = all.get((i + 1) % count * all.size() / count);
                if (level.hasChunkAt(next.crown()) && !level.getBlockState(next.crown()).isAir())
                    boundedBolt(out, stack, crest, next.tip().subtract(CENTER), 818 + pulse * 17 + i, 8, .091, 1.6,
                            color(charge * .49, i % 2 == 0 ? LILAC : CYAN));
            }
        }
    }

    private static void pillars(VertexConsumer out, PoseStack stack, ClientLevel level, int layout,
                                double age, double recovery, boolean detailed) {
        var pillars = CovenantPillars.forLayout(layout);
        for (int i = 0; i < pillars.size(); i++) {
            var pillar = pillars.get(i);
            double elapsed = age - CovenantPillars.ignitionTick(i, pillars.size());
            if (elapsed < 0 || !level.hasChunkAt(pillar.crown()) || level.getBlockState(pillar.crown()).isAir()) continue;
            double light = ShenronSwordRules.between(elapsed, 0, 21) * recovery;
            Vec3 tip = pillar.tip().subtract(CENTER);
            double base = pillar.shaftBase() - CENTER.y;
            double face = pillar.shaftRadius() + .026;
            double crest = base + (tip.y - base) * ShenronSwordRules.between(elapsed, 0, 27);
            double pulse = light * (.72 + .18 * Math.sin(age * .082 - i * .88));
            for (int side = 0; side < 4; side++) {
                double a = side * TAU / 4;
                Vec3 normal = polar(face, a, 0);
                Vec3 center = new Vec3(tip.x + normal.x, base, tip.z + normal.z);
                Vec3 tangent = polar(face, a + TAU / 4, 0);
                Vec3 bottomLeft = center.subtract(tangent), bottomRight = center.add(tangent);
                Vec3 upperLeft = bottomLeft.add(0, crest - base, 0), upperRight = bottomRight.add(0, crest - base, 0);
                tri(out, stack, bottomLeft, bottomRight, upperLeft, color(.23 * pulse, VIOLET));
                tri(out, stack, upperLeft, bottomRight, upperRight, color(.23 * pulse, VIOLET));
                if (detailed) {
                    line(out, stack, bottomLeft, upperLeft, .055, color(.68 * pulse, LILAC));
                    line(out, stack, bottomRight, upperRight, .055, color(.68 * pulse, LILAC));
                }
                if (elapsed < 31) {
                    line(out, stack, upperLeft, upperRight, .12, color(light * (1 - elapsed / 36), WHITE));
                }
            }
            if (elapsed < 17) continue;
            stack.pushPose();
            stack.translate(tip.x, tip.y + .045, tip.z);
            ring(out, stack, .66, .105, 16, 0, color(.89 * pulse, WHITE));
            ring(out, stack, 1.65 + .3 * Math.sin(age * .076), .08, detailed ? 24 : 12,
                    age * .018, color(.68 * pulse, LILAC));
            stack.popPose();
            double flow = envelope(age, SKY + i % 4 * 4, SKY + 27, 261, SWORD_IMPACT);
            if (flow > 0) current(out, stack, tip, age, i, flow * recovery, detailed ? 16 : 9);
        }
    }

    private static void current(VertexConsumer out, PoseStack stack, Vec3 crown, double age,
                                int index, double intensity, int segments) {
        Vec3 destination = PORTAL_CENTER;
        Vec3 previous = crown;
        for (int segment = 1; segment <= segments; segment++) {
            double progress = (double) segment / segments;
            Vec3 next = crown.lerp(destination, progress).add(0, Math.sin(Math.PI * progress) * 7, 0);
            double wave = Math.pow(.5 + .5 * Math.cos(age * .19 - progress * 24 - index * 2.4), 5);
            line(out, stack, previous, next, .14, color(intensity * (.09 + wave * .65), LILAC));
            if (wave > .62) line(out, stack, previous, next, .052, color(intensity * wave * .91, WHITE));
            previous = next;
        }
    }

    private static void sky(VertexConsumer out, PoseStack stack, double age, int segments, boolean detailed) {
        double intensity = envelope(age, SKY, 153, 342, 487);
        if (intensity <= 0) return;
        double rotation = age * .015;
        stack.pushPose();
        stack.translate(PORTAL_CENTER.x, PORTAL_CENTER.y, PORTAL_CENTER.z);
        stack.scale((float) CAGE_SCALE, (float) CAGE_SCALE, (float) CAGE_SCALE);
        ring(out, stack, 6.25, .12, segments, rotation, color(.88 * intensity, LILAC));
        ring(out, stack, 5.26, .065, segments, -rotation, color(.82 * intensity, VIOLET));
        for (int i = 0; i < 6; i++) {
            double a = i * TAU / 6 + rotation;
            line(out, stack, polar(5.2, a, 0), polar(5.2, a + TAU / 3, 0), .06, color(.54 * intensity, WHITE));
            if (detailed) CovenantStormRenderer.planarBolt(out, stack, 0, polar(6.3, a, 0), polar(13.5, a + .14, 0),
                    467L + i * 41L, .068, 1.03, color(.8 * intensity, LILAC));
        }
        line(out, stack, new Vec3(-12, 0, -2), new Vec3(-3, 0, -1), .13, color(.7 * intensity, VIOLET));
        line(out, stack, new Vec3(3, 0, 1), new Vec3(12, 0, 6), .14, color(.7 * intensity, VIOLET));
        stack.popPose();
    }

    private static void swordWake(VertexConsumer out, PoseStack stack, double age, int segments, boolean detailed) {
        double intensity = envelope(age, 227, SWORD_DROP, SWORD_IMPACT - 3, SWORD_IMPACT + 19);
        if (intensity <= 0) return;
        stack.pushPose();
        stack.translate(0, Math.clamp(swordTipHeight(age) + .08, .05, PORTAL_HEIGHT), 0);
        double radius = 2.25 + 1.15 * ShenronSwordRules.between(age, SWORD_DROP, SWORD_IMPACT);
        ring(out, stack, radius, .10, segments, age * .026, color(.74 * intensity, LILAC));
        ring(out, stack, radius + .48, .046, segments, -age * .035, color(.58 * intensity, VIOLET));
        if (detailed && age > SWORD_DROP && age < SWORD_IMPACT) for (int i = 0; i < 8; i++) {
            double a = i * TAU / 8 + age * .034;
            double headroom = Math.max(0, PORTAL_HEIGHT - swordTipHeight(age) - .12);
            line(out, stack, polar(radius * .66, a, Math.min(.4, headroom)),
                    polar(radius * 1.33, a - .25, Math.min(7.5 + i % 3 * 2, headroom)),
                    .065, color(.42 * intensity, i % 3 == 0 ? WHITE : LILAC));
        }
        stack.popPose();
    }

    private static void shock(VertexConsumer out, PoseStack stack, double elapsed, double x, double z, double reach, int segments) {
        if (elapsed < 0 || elapsed > 23) return;
        stack.pushPose();
        stack.translate(x, .28 + .027 * elapsed, z);
        ring(out, stack, .4 + reach * ShenronSwordRules.between(elapsed, 0, 23), .21, segments, 0,
                color(.82 * (1 - elapsed / 23), WHITE));
        stack.popPose();
    }

    private static Vec3 polar(double radius, double angle, double y) {
        return new Vec3(radius * Math.cos(angle), y, radius * Math.sin(angle));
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
        if (nearAltar && age == SWORD_IMPACT && level.hasChunkAt(BlockPos.ZERO)) {
            var state = level.getBlockState(BlockPos.ZERO);
            for (int i = 0; i < (reduced ? 10 : 26); i++) {
                double a = i * 2.399963, stride = .17 + i % 4 * .095;
                Vec3 p = CENTER.add(polar(.25 + i % 5 * .27, a, .13));
                Vec3 velocity = polar(stride, a, .1 + i % 6 * .046);
                level.addParticle(new BlockParticleOption(ParticleTypes.BLOCK, state).setPos(BlockPos.ZERO),
                        p.x, p.y, p.z, velocity.x, velocity.y, velocity.z);
                if (i % 3 == 0) level.addParticle(ParticleTypes.POOF, p.x, p.y, p.z, velocity.x * .3, velocity.y, velocity.z * .3);
            }
        }
        int settings = mc.options.particles().get().getId();
        int count = reduced || settings == 2 ? 2 : settings == 1 ? 4 : 6;
        if (age < 0 || age > 465 || age % (count == 2 ? 10 : 5) != 0) return;
        for (int i = 0; i < count; i++) {
            Vec3 offset = polar(3 + (i * 13 + age) % 8, age * .089 + i * 2.39996,
                    age >= RIFT && age < RESTORE ? (i + age) % 12 : .25);
            Vec3 p = CENTER.add(offset.scale(CAGE_SCALE));
            if (p.distanceToSqr(mc.player.position()) > 48 * 48) continue;
            var particle = mc.particleEngine.createParticle(age < SKY ? ParticleTypes.ENCHANT : ParticleTypes.REVERSE_PORTAL,
                    p.x, p.y, p.z, 0, .05 * CAGE_SCALE, 0);
            if (particle != null) particle.scale((float) Math.sqrt(CAGE_SCALE));
        }
    }
}
