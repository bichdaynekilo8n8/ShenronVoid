package com.bich.shenron.client.renderer;

import com.bich.shenron.ShenronMod;
import com.bich.shenron.combat.ShenronLifecycleVfxPacket;
import com.bich.shenron.entity.ShenronBossEntity;
import com.bich.shenron.world.altar.AltarEncounter;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.AABB;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;

import java.util.LinkedHashMap;
import java.util.Map;

import static com.bich.shenron.client.renderer.SkillMeshes.*;

@EventBusSubscriber(modid = ShenronMod.MODID, value = Dist.CLIENT)
public final class ShenronLifecycleVfxRenderer {
    private static final int DURATION = ShenronLifecycleVfxPacket.DURATION;
    private static final int LIMIT = 64;
    private static final Vec3 ALTAR = AltarEncounter.anchor();
    private static final AABB ARENA = new AABB(ALTAR, ALTAR).inflate(128, 60, 128);
    private static final Map<ShenronLifecycleVfxPacket.Key, ShenronLifecycleVfxPacket> ACTIVE = new LinkedHashMap<>();
    private static ClientLevel world;
    private static ShenronBossEntity altarBoss;
    private ShenronLifecycleVfxRenderer() {}

    @SubscribeEvent public static void receive(ShenronLifecycleVfxPacket.Received event) {
        var level = Minecraft.getInstance().level;
        reset(level);
        var packet = event.packet;
        if (level == null || !packet.dimension().equals(level.dimension().location())
                || !Double.isFinite(packet.origin().lengthSqr()) || !packet.liveAt(level.getGameTime())) return;
        if (ACTIVE.containsKey(packet.key())) return;
        if (ACTIVE.size() >= LIMIT) ACTIVE.remove(ACTIVE.keySet().iterator().next());
        ACTIVE.put(packet.key(), packet);
        long serial = packet.tick() << 12 | (packet.beat().ordinal() << 8) | (packet.wave() & 255);
        switch (packet.beat()) {
            case SILVER_SHOCK -> BossCombatVfx.cue(level, "shockwave", packet.boss(), serial,
                    packet.tick(), packet.origin(), DURATION, 10, null, true);
            case DEATH_LANDING -> BossCombatVfx.cue(level, "shockwave", packet.boss(), serial,
                    packet.tick(), packet.origin(), DURATION, 7.2, null, true);
            case REWARD -> BossCombatVfx.cue(level, "impact", packet.boss(), serial,
                    packet.tick(), packet.origin(), DURATION, 1.1, null, false);
            default -> { }
        }
    }

    @SubscribeEvent public static void tick(ClientTickEvent.Post event) {
        var client = Minecraft.getInstance();
        reset(client.level);
        if (world == null) return;
        long tick = world.getGameTime();
        ACTIVE.values().removeIf(packet -> !packet.liveAt(tick));
        if (client.player == null || client.player.distanceToSqr(ALTAR) > 96 * 96) altarBoss = null;
        else if (tick % 10 == 0) altarBoss = world.getEntitiesOfClass(ShenronBossEntity.class, ARENA,
                boss -> boss.altarLayout() > 0 && !boss.isShadowClone() && !boss.isPhase5Mirror()).stream()
                .findFirst().orElse(null);
    }

    @SubscribeEvent public static void logout(ClientPlayerNetworkEvent.LoggingOut event) { reset(null); }

    private static void reset(ClientLevel level) {
        if (world == level) return;
        ACTIVE.clear();
        altarBoss = null;
        world = level;
    }

    @SubscribeEvent public static void render(RenderLevelStageEvent event) {
        if (!frame(event) || world == null || world != Minecraft.getInstance().level) return;
        double now = world.getGameTime() + event.getPartialTick().getGameTimeDeltaPartialTick(false);
        ACTIVE.forEach((key, packet) -> draw(key, packet, now));
        drawAltarReaction(now);
    }

    private static void drawAltarReaction(double time) {
        var boss = altarBoss;
        if (boss == null || !boss.isAlive() || boss.isRemoved() || boss.isCovenantSummoning()
                || boss.isDeathCharging() || boss.isDeathLanding() || boss.isDeathCinematic()
                || boss.getCombatPhase() < 2) return;
        double pulse = .4 + .11 * Math.sin(time * .092);
        var key = new SkillMeshes.Key(boss.getUUID(), 0, 74);
        int phase = boss.getCombatPhase();
        if (phase == 2 || phase == 4) {
            ground(phase == 2 ? Asset.AWAKENING_SHOCK : Asset.SUMMON_SEAL, key, ALTAR.add(0, .057, 0),
                    phase == 2 ? 7 : 9, phase == 2 ? 7 : 9, pulse * .64, time * .4, Priority.DECORATION);
        } else {
            model(Asset.SUMMON_MOTES, key, ALTAR.add(0, phase == 3 ? 1.05 : 2.25, 0), axis(time * .28),
                    8.7, phase == 3 ? 1.9 : 4.7, 8.7, pulse, time, Priority.DECORATION);
        }
    }

    private static void draw(ShenronLifecycleVfxPacket.Key key, ShenronLifecycleVfxPacket packet, double now) {
        double age = Math.max(0, now - packet.tick());
        if (age >= DURATION) return;
        double p = age / DURATION;
        double fade = (1 - p) * (1 - p);
        double expand = 1 - fade;
        Vec3 point = packet.origin();
        switch (packet.beat()) {
            case ABYSS_SEED -> {
                double radius = 3.8 * (1 - expand) + .25;
                ground(Asset.SUMMON_SEAL, key, point.add(0, .05, 0), radius, radius,
                        Math.sin(p * Math.PI) * .7, age, Priority.CUE);
                model(Asset.DEATH_SHARDS, key, point.add(0, 1.2, 0), axis(age), radius, 1.8,
                        radius, Math.sin(p * Math.PI) * .6, age, Priority.BODY);
            }
            case ABYSS_RELEASE, SILVER_ROAR -> {
                double radius = .55 + expand * (packet.beat() == ShenronLifecycleVfxPacket.Beat.ABYSS_RELEASE ? 6.5 : 4.5);
                var center = point.add(0, 1.2, 0);
                ground(Asset.AWAKENING_SHOCK, key, center, radius, radius, fade * .77, age, Priority.CUE);
                model(Asset.DEATH_SHARDS, key, center, axis(age), radius, radius * .52, radius,
                        fade * .8, age, Priority.BODY);
            }
            case SILVER_SHOCK -> {
                double radius = .9 + 8.5 * expand;
                model(Asset.DEATH_SHARDS, key, point, axis(age), radius, 1 + expand * 1.7, radius,
                        fade * .52, age, Priority.BODY);
            }
            case DEATH_LANDING, REWARD -> { }

        }
    }

    private static Vec3 axis(double age) { return new Vec3(Math.sin(age * .15), 0, Math.cos(age * .15)); }
}
