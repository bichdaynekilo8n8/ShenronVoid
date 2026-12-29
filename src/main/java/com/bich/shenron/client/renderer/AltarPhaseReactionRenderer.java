package com.bich.shenron.client.renderer;

import com.bich.shenron.ShenronMod;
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

import static com.bich.shenron.client.renderer.SkillMeshes.*;

@EventBusSubscriber(modid = ShenronMod.MODID, value = Dist.CLIENT)
public final class AltarPhaseReactionRenderer {
    private static final Vec3 ALTAR = AltarEncounter.anchor();
    private static final AABB ARENA = new AABB(ALTAR, ALTAR).inflate(128, 60, 128);
    private static ClientLevel world;
    private static ShenronBossEntity altarBoss;
    private AltarPhaseReactionRenderer() {}

    @SubscribeEvent public static void tick(ClientTickEvent.Post event) {
        var client = Minecraft.getInstance();
        reset(client.level);
        if (world == null) return;
        long tick = world.getGameTime();
        if (client.player == null || client.player.distanceToSqr(ALTAR) > 96 * 96) altarBoss = null;
        else if (tick % 10 == 0) altarBoss = world.getEntitiesOfClass(ShenronBossEntity.class, ARENA,
                boss -> boss.altarLayout() > 0 && !boss.isShadowClone() && !boss.isPhase5Mirror()).stream()
                .findFirst().orElse(null);
    }

    @SubscribeEvent public static void logout(ClientPlayerNetworkEvent.LoggingOut event) { reset(null); }

    private static void reset(ClientLevel level) {
        if (world == level) return;
        altarBoss = null;
        world = level;
    }

    @SubscribeEvent public static void render(RenderLevelStageEvent event) {
        if (!frame(event) || world == null || world != Minecraft.getInstance().level) return;
        double now = world.getGameTime() + event.getPartialTick().getGameTimeDeltaPartialTick(false);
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

    private static Vec3 axis(double age) { return new Vec3(Math.sin(age * .15), 0, Math.cos(age * .15)); }
}
