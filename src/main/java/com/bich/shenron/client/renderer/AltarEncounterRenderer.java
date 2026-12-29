package com.bich.shenron.client.renderer;

import com.bich.shenron.ShenronMod;
import com.bich.shenron.entity.ShenronBossEntity;
import com.bich.shenron.world.UnknownRealm;
import com.bich.shenron.world.altar.AltarEncounter;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;

/** Post-summon phase reaction, sampled from the arena's entity index. */
@EventBusSubscriber(modid = ShenronMod.MODID, value = Dist.CLIENT)
public final class AltarEncounterRenderer {
    private static final Vec3 ANCHOR = AltarEncounter.anchor();
    private static final AABB BOUNDS = new AABB(ANCHOR, ANCHOR).inflate(23);
    private static final AABB ACTORS = BOUNDS.inflate(88, 60, 88);
    private static ClientLevel level;
    private static long sampled = Long.MIN_VALUE;
    private static ShenronBossEntity boss;

    private AltarEncounterRenderer() {}

    @SubscribeEvent
    public static void logout(ClientPlayerNetworkEvent.LoggingOut event) {
        reset(null);
    }

    private static void reset(ClientLevel current) {
        level = current;
        boss = null;
        sampled = Long.MIN_VALUE;
    }

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post event) {
        var mc = Minecraft.getInstance();
        if (mc.level != level) reset(mc.level);
        if (level == null || mc.player == null
                || !level.dimension().equals(UnknownRealm.KEY)
                || ANCHOR.distanceToSqr(mc.player.position()) > 140 * 140) return;
        long tick = level.getGameTime();
        if (sampled == Long.MIN_VALUE || tick - sampled >= 8) {
            sampled = tick;
            boss = level.getEntitiesOfClass(ShenronBossEntity.class, ACTORS,
                    root -> root.altarLayout() != 0 && !root.isShadowClone()).stream().findFirst().orElse(null);
        }
    }

    @SubscribeEvent
    public static void render(RenderLevelStageEvent event) {
        if (!SkillMeshes.frame(event) || level == null) return;
        Vec3 camera = event.getCamera().getPosition();
        if (ANCHOR.distanceToSqr(camera) > 112 * 112 || !event.getFrustum().isVisible(BOUNDS)) return;
        long tick = level.getGameTime();
        if (boss == null || boss.isRemoved() || boss.isCovenantSummoning() || boss.getCombatPhase() < 2
                || boss.isDeathCinematic()) return;
        double age = tick + (double) event.getPartialTick().getGameTimeDeltaPartialTick(false);
        Vec3 at = ANCHOR.add(0, .05, 0);
        SovereignAssetRenderer.submitRotated(SkillMeshes.Asset.SUMMON_RUNES, boss.getUUID(), at,
                new org.joml.Quaternionf().rotateY((float) (age * .017)), 8, 1, 8,
                .23 + .08 * boss.getCombatPhase(), SkillMeshes.Priority.CUE, camera.distanceTo(at));
    }
}
