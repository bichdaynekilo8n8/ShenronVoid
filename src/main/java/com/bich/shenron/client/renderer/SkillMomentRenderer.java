package com.bich.shenron.client.renderer;

import com.bich.shenron.client.particle.ShenronAnnihilationParticle;
import com.bich.shenron.particle.ShenronDeathWaveOptions;
import com.bich.shenron.combat.ShenronPhase5AbsoluteAnnihilation;
import com.bich.shenron.ShenronMod;
import com.bich.shenron.combat.SkillMomentPacket;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;

import java.util.LinkedHashMap;
import java.util.Map;

import static com.bich.shenron.client.renderer.SkillMeshes.*;
import static com.bich.shenron.client.renderer.SkillMeshes.Asset.*;
import static com.bich.shenron.client.renderer.SkillMeshes.Priority.*;

@EventBusSubscriber(modid = ShenronMod.MODID, value = Dist.CLIENT)
public final class SkillMomentRenderer {
    private static final int LIMIT = 96;
    private static final java.util.Map<Key, Long> ENDED = new LinkedHashMap<>();
    private static final java.util.Map<Key, ShenronAnnihilationParticle> WAVES = new java.util.HashMap<>();
    private static final java.util.Map<java.util.UUID, ShenronAnnihilationParticle> CHARGES = new java.util.HashMap<>();

    private static ShenronAnnihilationParticle spawn(int id, int stage, Vec3 at) {
        boolean charge = stage == ShenronDeathWaveOptions.ANNIHILATION_CHARGE;
        var options = new ShenronDeathWaveOptions(id, stage, charge ? ShenronPhase5AbsoluteAnnihilation.CHARGE_TICKS
                : ShenronPhase5AbsoluteAnnihilation.WAVE_TICKS, 0, charge ? 6 : (float)ShenronPhase5AbsoluteAnnihilation.RADIUS);
        return (ShenronAnnihilationParticle) Minecraft.getInstance().particleEngine.createParticle(
                options, at.x, at.y, at.z, 0, 0, 0);
    }

    private record Key(SkillMomentPacket.Kind kind, int owner, long cast, Vec3 point) {}
    private record Cue(SkillMomentPacket packet, long received) {}
    private static final Map<Key, Cue> CUES = new LinkedHashMap<>();
    private static ClientLevel level;
    private SkillMomentRenderer() {}

    @SubscribeEvent public static void receive(SkillMomentPacket.Received event) {
        reset();
        var p = event.packet;
        if (level == null || !level.dimension().location().equals(p.dimension()) || !Float.isFinite(p.size())
                || p.size() <= 0 || !Double.isFinite(p.from().lengthSqr() + p.to().lengthSqr())) return;
        if (p.kind() == SkillMomentPacket.Kind.DEBUG_BOX)
            CUES.keySet().removeIf(key -> key.kind == p.kind() && key.owner == p.owner());
        if (p.kind() != SkillMomentPacket.Kind.DEBUG_BOX && p.kind() != SkillMomentPacket.Kind.CAST_TRACE
                && p.kind() != SkillMomentPacket.Kind.ANNIHILATION_WAVE) return;
        var key = new Key(p.kind(), p.owner(), p.cast(), p.from());
        if (p.kind() == SkillMomentPacket.Kind.ANNIHILATION_WAVE) {
            if (ENDED.containsKey(key)) return;
            if (p.step() < 0) {
                ENDED.put(key, level.getGameTime());
                var wave = WAVES.remove(key);
                if (wave != null) wave.remove();
            } else if (p.step() <= ShenronPhase5AbsoluteAnnihilation.WAVE_TICKS && level.getGameTime() - p.tick() <= 7) {
                var wave = WAVES.computeIfAbsent(key, k -> spawn(p.owner(), ShenronDeathWaveOptions.ANNIHILATION_WAVE, p.to()));
                if (wave != null) wave.snapshot(p.step());
                if (p.step() == ShenronPhase5AbsoluteAnnihilation.WAVE_TICKS) ENDED.put(key, level.getGameTime());
            }
            return;
        }
        Cue old = CUES.get(key);
        if (old != null && p.tick() < old.packet.tick()) return;
        if (p.step() < 0) {
            CUES.remove(key);
            return;
        }
        if (old != null) return;
        if (old == null && CUES.size() >= LIMIT) CUES.remove(CUES.keySet().iterator().next());
        CUES.put(key, new Cue(p, level.getGameTime()));
    }

    @SubscribeEvent public static void tick(ClientTickEvent.Post event) {
        reset();
        if (level == null) return;
        ENDED.values().removeIf(t -> level.getGameTime() - t > 12);
        WAVES.values().removeIf(p -> !p.isAlive());
        CHARGES.values().removeIf(p -> !p.isAlive());
        for (var entity : level.entitiesForRendering()) {
            if (entity instanceof com.bich.shenron.entity.ShenronBossEntity boss && boss.isAnnihilationCharging()
                    && boss.isAlive() && !boss.isInvisible())
                CHARGES.computeIfAbsent(boss.getUUID(), id -> spawn(boss.getId(),
                        ShenronDeathWaveOptions.ANNIHILATION_CHARGE, boss.position()));
        }
        CUES.values().removeIf(cue -> !valid(cue, level.getGameTime()));
    }

    private static boolean valid(Cue cue, double now) {
        return now - cue.received <= 24;
    }

    // Reload replaces the particle engine queues without ticking their old entries.
    static void clearParticles() {
        WAVES.values().forEach(ShenronAnnihilationParticle::remove);
        CHARGES.values().forEach(ShenronAnnihilationParticle::remove);
        WAVES.clear();
        CHARGES.clear();
    }

    private static void reset() {
        ClientLevel next = Minecraft.getInstance().level;
        if (next != level) {
            CUES.clear();
            clearParticles();
            ENDED.clear();
            level = next;
        }
    }

    @SubscribeEvent public static void render(RenderLevelStageEvent event) {
        if (!frame(event) || level == null || level != Minecraft.getInstance().level) return;
        double now = level.getGameTime() + event.getPartialTick().getGameTimeDeltaPartialTick(false);
        var eye = event.getCamera().getPosition();
        var pose = new com.mojang.blaze3d.vertex.PoseStack();
        pose.mulPose(event.getPoseStack().last().pose());
        pose.pushPose();
        pose.translate(-eye.x, -eye.y, -eye.z);
        try {
            CUES.forEach((key, cue) -> {
                var p = cue.packet;
                if (!valid(cue, now)) return;
                double age = Math.max(0, now - p.tick());
                double fade = Math.clamp(1 - age / 22, 0, 1);
                Vec3 from = p.from(), to = p.to();
                switch (p.kind()) {
                    case DEBUG_BOX -> {
                        Vec3 midpoint = from.lerp(to, .5);
                        var bounds = to.subtract(from);
                        model(CURSE_EDGE, p.owner(), new Vec3(midpoint.x, from.y, midpoint.z), FORWARD,
                                bounds.x * .5, bounds.y, bounds.z * .5, fade * .54, age, CUE);
                    }
                    case CAST_TRACE -> {
                        if (!Minecraft.getInstance().getEntityRenderDispatcher().shouldRenderHitBoxes()) break;
                        model(KNUCKLE_CORE, key, from, FORWARD, .085, .085, .085, fade, age, CUE);
                        model(SILVER_SHARDS, key, to, FORWARD, .065, .065, .065, fade, age, CUE);
                        beam(GRASP_LINK, key, from, to, Math.max(.022, p.size()), fade * .62, age, CUE);
                    }
                    default -> { }
                }
            });
        } finally {
            pose.popPose();
            CinematicMaterials.SHEETS.endBatch();
        }
    }
}
