package com.bich.shenron.client.renderer;

import com.bich.shenron.ShenronMod;
import com.bich.shenron.entity.LindverEntity;
import com.bich.shenron.temporal.TemporalDominion;
import com.bich.shenron.temporal.TemporalEntityTime;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;

import java.util.LinkedHashMap;

import static com.bich.shenron.combat.LindverPowerBuffSystem.AURA_BURST_TICK;
import static com.bich.shenron.combat.LindverPowerBuffSystem.AURA_FADE_TICKS;

/** Power Buff uses depth-tested entity materials, with no shadow or screen-space pass. */
@EventBusSubscriber(modid = ShenronMod.MODID, value = Dist.CLIENT)
public final class LindverPowerAuraRenderer {
    private static final int MAX_BODIES = 16, WAVE_TICKS = 19;
    private static final double RANGE = 72;
    private static final LinkedHashMap<LindverEntity, Frame> BODIES = new LinkedHashMap<>();
    private static final LinkedHashMap<LindverEntity, Long> SPARKS = new LinkedHashMap<>();

    private record Frame(LindverEntity.PowerAura aura, Vec3 feet, Vec3[] wings, double age, double fade, boolean detail) {}

    private LindverPowerAuraRenderer() { }

    static LindverEntity.PowerAura visibleAura(LindverEntity entity) {
        if (ShaderPackState.shadowPass() || !entity.isAlive() || entity.isInvisible() || BODIES.size() >= MAX_BODIES) return null;
        var aura = entity.powerAura();
        if (aura == null || TemporalEntityTime.time(entity) >= aura.end() + AURA_FADE_TICKS) return null;
        Vec3 camera = Minecraft.getInstance().gameRenderer.getMainCamera().getPosition();
        return entity.distanceToSqr(camera) <= RANGE * RANGE || aura.wave() != null && aura.wave().distanceToSqr(camera) <= RANGE * RANGE
                ? aura : null;
    }

    static boolean waveVisible(LindverEntity entity, Frustum frustum, double x, double y, double z) {
        if (!entity.isAlive() || entity.isInvisible()) return false;
        var aura = entity.powerAura();
        if (aura == null || aura.wave() == null || TemporalEntityTime.time(entity) - aura.start() >= AURA_BURST_TICK + WAVE_TICKS) return false;
        Vec3 at = aura.wave();
        return at.distanceToSqr(x, y, z) <= RANGE * RANGE && frustum.isVisible(new AABB(at, at).inflate(8, 1, 8));
    }

    static void collect(LindverEntity entity, LindverEntity.PowerAura aura, float partial, Vec3[] wings) {
        double now = TemporalEntityTime.time(entity) + partial * Math.min(1, TemporalDominion.rate(entity));
        if (now < aura.start()) return;
        Vec3 feet = entity.getPosition(partial);
        Vec3 eye = Minecraft.getInstance().gameRenderer.getMainCamera().getPosition();
        BODIES.put(entity, new Frame(aura, feet, wings, now - aura.start(),
                1 - ease(now, aura.end(), aura.end() + AURA_FADE_TICKS),
                !CinematicMaterials.reduced() && feet.distanceToSqr(eye) < 32 * 32));
    }

    @SubscribeEvent public static void beginFrame(RenderFrameEvent.Pre event) {
        BODIES.clear();
        SPARKS.entrySet().removeIf(entry -> {
            var entity = entry.getKey();
            return entity.isRemoved() || entity.level() != Minecraft.getInstance().level
                    || TemporalEntityTime.time(entity) - entry.getValue() >= AURA_BURST_TICK + 5L;
        });
    }

    @SubscribeEvent public static void logout(ClientPlayerNetworkEvent.LoggingOut event) { BODIES.clear(); SPARKS.clear(); }

    @SubscribeEvent
    public static void render(RenderLevelStageEvent event) {
        if (BODIES.isEmpty() || !SkillMeshes.frame(event)) return;
        Vec3 eye = event.getCamera().getPosition();
        for (var entry : BODIES.entrySet()) {
            var body = entry.getKey();
            Frame frame = entry.getValue();
            if (!body.isAlive() || body.isInvisible()) continue;
            double power = strength(frame);
            if (frame.feet.distanceToSqr(eye) <= RANGE * RANGE && power > .01) {
                SkillMeshes.model(SkillMeshes.Asset.SHADOW_COAT, body.getUUID(), frame.feet, body.getLookAngle(),
                        .94, body.getBbHeight(), .94, power * .58, frame.age, SkillMeshes.Priority.BODY);
                if (frame.wings != null && frame.detail) {
                    for (int wing : new int[]{3, 8}) {
                        var tip = frame.wings[wing];
                        if (tip != null) PhotonSkillVfx.trail(Minecraft.getInstance().level,
                                new SkillMeshes.Key(body.getUUID(), frame.aura.start(), wing), frame.feet.add(tip),
                                6, .11f, "textures/vfx/skills/trail_barrage.png");
                    }
                }
            }
            double wave = waveAge(frame);
            if (wave < 0) continue;
            double u = wave / WAVE_TICKS;
            SkillMeshes.ground(SkillMeshes.Asset.AWAKENING_SHOCK, body.getUUID(), frame.aura.wave().add(0, .08, 0),
                    waveRadius(u), waveRadius(u), .83 * (1 - u), wave, SkillMeshes.Priority.CUE);
            if (wave < 5 && eye.distanceToSqr(frame.aura.wave()) < 32 * 32) sparks(body, frame);
        }
    }

    private static void sparks(LindverEntity entity, Frame frame) {
        Long last = SPARKS.get(entity);
        if (last != null && last == frame.aura.start()) return;
        if (last == null && SPARKS.size() >= 64) SPARKS.pollFirstEntry();
        SPARKS.put(entity, frame.aura.start());
        CombatBursts.play(CombatBursts.Cue.AURA, entity.getUUID(), frame.aura.start(), frame.aura.wave(), SkillMeshes.UP);
    }

    private static double waveAge(Frame frame) {
        double tick = frame.age - AURA_BURST_TICK;
        return frame.aura.wave() != null && tick >= 0 && tick < WAVE_TICKS ? tick : -1;
    }

    private static double ease(double value, double start, double end) {
        double t = Math.clamp((value - start) / (end - start), 0, 1);
        return t * t * (3 - 2 * t);
    }

    private static double strength(Frame frame) {
        double age = frame.age;
        double flare = age < AURA_BURST_TICK ? .54 + .46 * ease(age, 0, AURA_BURST_TICK) : 1 - .18 * ease(age, 9, 34);
        double pulse = .89 + .11 * Math.sin(age * .24);
        return frame.fade * flare * pulse;
    }

    private static double waveRadius(double u) { return 1.1 + 5.8 * (1 - (1 - u) * (1 - u)); }
}
