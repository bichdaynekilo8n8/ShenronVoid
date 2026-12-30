package com.bich.shenron.client.renderer;

import com.bich.shenron.ShenronMod;
import com.bich.shenron.combat.LindverShadowTrapPacket;
import com.bich.shenron.combat.LindverShadowTrapSystem;
import com.bich.shenron.entity.LindverShadeEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;

import java.util.LinkedHashMap;
import java.util.UUID;


/** Depth-tested floor decal, captured-target tendrils and native detonation mesh for Skill 9. */
@EventBusSubscriber(modid = ShenronMod.MODID, value = Dist.CLIENT)
final class LindverShadowTrapRenderer {
    private static final int MAX_EFFECTS = 16, BURST_TICKS = 27, SECTORS = 32;
    private static final double HALF_WIDTH = LindverShadowTrapSystem.TRIGGER_HALF_WIDTH;
    private static final double RADIUS = LindverShadowTrapSystem.BLAST_RADIUS;
    private static final double ARMED_RANGE = 26;
    private static final Vec3[] DIRECTIONS = new Vec3[SECTORS];
    private static final LinkedHashMap<UUID, Armed> ARMED = new LinkedHashMap<>();
    private static final LinkedHashMap<UUID, Burst> BURSTS = new LinkedHashMap<>();
    private static ClientLevel level;

    static {
        for (int i = 0; i < SECTORS; i++) {
            double angle = i * Math.TAU / SECTORS;
            DIRECTIONS[i] = new Vec3(Math.cos(angle), 0, Math.sin(angle));
        }
    }

    private static final class Armed {
        final LindverShadeEntity shade;
        final Vec3 origin;
        long observed;

        Armed(LindverShadeEntity shade) {
            this.shade = shade;
            origin = shade.position();
        }
    }

    private record Burst(LindverShadowTrapPacket cue, double[] clearDistances, AABB bounds) {}

    private LindverShadowTrapRenderer() {}

    static void observe(LindverShadeEntity shade) {
        var client = Minecraft.getInstance();
        if (ShaderPackState.shadowPass() || shade.isInvisible() || shade.getTrapRemainingTicks() == 0
                || shade.distanceToSqr(client.gameRenderer.getMainCamera().getPosition()) > ARMED_RANGE * ARMED_RANGE)
            return;
        reset(client.level);
        UUID id = shade.getUUID();
        if (level != shade.level() || BURSTS.containsKey(id)) return;
        var armed = ARMED.get(id);
        if (armed == null || armed.shade != shade || armed.origin.distanceToSqr(shade.position()) > .01) {
            if (ARMED.size() >= MAX_EFFECTS) ARMED.pollFirstEntry();
            armed = new Armed(shade);
            ARMED.put(id, armed);
        }
        armed.observed = level.getGameTime();
    }

    @SubscribeEvent
    public static void receive(LindverShadowTrapPacket.Received event) {
        reset(Minecraft.getInstance().level);
        var cue = event.cue;
        if (level == null || !level.dimension().location().equals(cue.dimension()) || BURSTS.containsKey(cue.shade())) return;
        long age = level.getGameTime() - cue.tick();
        if (age < -5 || age >= BURST_TICKS) return;
        var armed = ARMED.remove(cue.shade());
        if (BURSTS.size() >= MAX_EFFECTS) BURSTS.pollFirstEntry();
        double[] clearDistances = new double[SECTORS];
        Vec3 from = cue.center().add(0, 1.1, 0);
        for (int i = 0; i < SECTORS; i++) {
            var end = from.add(DIRECTIONS[i].scale(RADIUS));
            var obstacle = level.clip(new ClipContext(from, end, ClipContext.Block.COLLIDER,
                    ClipContext.Fluid.NONE, CollisionContext.empty()));
            clearDistances[i] = obstacle.getType() == HitResult.Type.MISS ? RADIUS :
                    Math.max(0, obstacle.getLocation().distanceTo(from) - .06);
        }
        BURSTS.put(cue.shade(), new Burst(cue, clearDistances,
                new AABB(cue.center(), cue.center()).inflate(RADIUS, 3.7, RADIUS)));
        boolean standalone = armed != null && !armed.shade.usesShenronCombatVisuals();
        if (standalone && age <= 4 && cue.center().distanceToSqr(Minecraft.getInstance().gameRenderer.getMainCamera().getPosition()) < 28 * 28) {
            var at = cue.center().add(0, .10, 0);
            BossCombatVfx.cue(level, "smoke", cue.shade(), cue.tick(), cue.tick(), at, 22, 1.18, null, false,
                    SharedVfx.Profile.SHADOW);
        }
    }

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post event) {
        reset(Minecraft.getInstance().level);
        if (level == null) return;
        long now = level.getGameTime();
        ARMED.values().removeIf(armed -> armed.shade.isRemoved() || now - armed.observed > 3);
        BURSTS.values().removeIf(burst -> now - burst.cue.tick() >= BURST_TICKS);
    }

    @SubscribeEvent
    public static void logout(ClientPlayerNetworkEvent.LoggingOut event) {
        reset(null);
    }

    private static void reset(ClientLevel current) {
        if (current == level) return;
        level = current;
        ARMED.clear();
        BURSTS.clear();
    }

    @SubscribeEvent
    public static void render(RenderLevelStageEvent event) {
        if (level == null || level != Minecraft.getInstance().level || (ARMED.isEmpty() && BURSTS.isEmpty())
                || !SkillMeshes.frame(event)) return;
        long tick = level.getGameTime();
        double partial = event.getPartialTick().getGameTimeDeltaPartialTick(false);
        var eye = event.getCamera().getPosition();
        for (Armed armed : ARMED.values()) {
            if (!visible(armed, eye, tick)) continue;
            double age = age(armed, partial);
            var key = armed.shade.getUUID();
            var point = armed.origin.add(0, .04, 0);
            SkillMeshes.ground(SkillMeshes.Asset.CURSE_SEAL, key, point, HALF_WIDTH, HALF_WIDTH,
                    .64, age, SkillMeshes.Priority.CUE);
            if (age >= LindverShadowTrapSystem.TRAP_DURATION_TICKS - 20)
                SkillMeshes.model(SkillMeshes.Asset.CURSE_EDGE, key, point, SkillMeshes.FORWARD,
                        HALF_WIDTH, .6, HALF_WIDTH, .55 + .15 * Math.sin(age * .53), age, SkillMeshes.Priority.CUE);
        }
        for (Burst burst : BURSTS.values()) {
            if (!visible(burst, event, eye)) continue;
            double age = Math.max(0, tick + partial - burst.cue.tick());
            double radius = java.util.Arrays.stream(burst.clearDistances).min().orElse(RADIUS)
                    * SharedVfx.Easing.EASE_OUT.apply(age / 12);
            SkillMeshes.ground(SkillMeshes.Asset.RADIAL_IMPACT, burst.cue.shade(), burst.cue.center().add(0, .05, 0),
                    radius, radius, 1 - age / BURST_TICKS, age, SkillMeshes.Priority.CUE);
            for (var lock : burst.cue.locks()) {
                if (age >= 18 || !(level.getEntity(lock.entityId()) instanceof LivingEntity victim)
                        || !victim.getUUID().equals(lock.uuid()) || !victim.isAlive()) continue;
                double width = .24 + victim.getBbWidth() * .55;
                SkillMeshes.model(SkillMeshes.Asset.SHADOW_COAT, lock, victim.getPosition((float) partial),
                        SkillMeshes.FORWARD, width, victim.getBbHeight(), width, 1 - age / 18, age, SkillMeshes.Priority.BODY);
            }
        }
    }

    private static boolean visible(Armed armed, Vec3 eye, long now) {
        return armed.observed == now && !armed.shade.isRemoved() && !armed.shade.isInvisible()
                && armed.origin.distanceToSqr(eye) < ARMED_RANGE * ARMED_RANGE;
    }

    private static boolean visible(Burst burst, RenderLevelStageEvent event, Vec3 eye) {
        double range = LindverShadowTrapPacket.RANGE;
        return burst.cue.center().distanceToSqr(eye) < range * range
                && (event.getFrustum() == null || event.getFrustum().isVisible(burst.bounds));
    }

    private static double age(Armed armed, double partial) {
        return Math.max(0, LindverShadowTrapSystem.TRAP_DURATION_TICKS - armed.shade.getTrapRemainingTicks() + partial);
    }

}
