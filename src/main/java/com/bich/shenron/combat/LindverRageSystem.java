package com.bich.shenron.combat;

import com.bich.shenron.ShenronMod;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import com.bich.shenron.entity.LindverEntity;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.EntityTickEvent;
import org.joml.Vector3f;

/**
 * Lindver's private Rage resource. There is deliberately no boss bar, action
 * bar, chat notification or HUD packet for Rage. The red electric aura is the
 * only sign of reaching 100 points.
 *
 * Each registered cast earns 2 Rage. A successful hit adds 6 more, for exactly
 * 8 Rage in total for that cast (NOT 2 + 8). Call onSkillHit only after a cast.
 */
@EventBusSubscriber(modid = ShenronMod.MODID)
public final class LindverRageSystem {
    private static final String RAGE_TAG = "ShenronVoidLindverRage";
    private static final int RAGE_LIMIT = 100;
    private static final DustParticleOptions RED_ELECTRICITY =
            new DustParticleOptions(new Vector3f(1.0F, 0.045F, 0.085F), 1.25F);

    private LindverRageSystem() {}

    public static int getRage(LindverEntity lindver) {
        if (lindver == null || !LindverCombatController.isLindver(lindver)) return 0;
        return Math.max(0, Math.min(RAGE_LIMIT,
                lindver.getPersistentData().getInt(RAGE_TAG)));
    }

    /** Ultimate only: atomically spend all 100 Rage on a valid server cast. */
    public static boolean consumeUltimate(LindverEntity lindver) {
        if (lindver == null || lindver.level().isClientSide
                || !lindver.isAlive() || getRage(lindver) != RAGE_LIMIT)
            return false;
        lindver.getPersistentData().putInt(RAGE_TAG, 0);
        return true;
    }

    /** +2 for a successfully initiated skill, even if it misses. */
    public static void onSkillCast(LindverEntity lindver) {
        increaseRage(lindver, 2);
    }

    /** +6 on confirmed impact: with +2 on cast, a hit awards exactly 8. */
    public static void onSkillHit(LindverEntity lindver) {
        increaseRage(lindver, 6);
    }

    private static void increaseRage(LindverEntity lindver, int added) {
        if (lindver == null || lindver.level().isClientSide
                || !lindver.isAlive() || !LindverCombatController.isLindver(lindver)) return;
        CompoundTag data = lindver.getPersistentData();
        data.putInt(RAGE_TAG, Math.min(RAGE_LIMIT, getRage(lindver) + added));
    }

    /** Full Rage looks like a red crackling shell, without real lightning damage. */
    @SubscribeEvent
    public static void onLindverTick(EntityTickEvent.Post event) {
        if (!(event.getEntity() instanceof LindverEntity lindver)
                || !(lindver.level() instanceof ServerLevel level)
                || !lindver.isAlive() || getRage(lindver) < RAGE_LIMIT
                || lindver.tickCount % 3 != 0) return;

        double y = lindver.getY() + lindver.getBbHeight() * 0.54D;
        double spread = Math.max(0.42D, lindver.getBbWidth() * 0.72D);
        level.sendParticles(RED_ELECTRICITY,
                lindver.getX(), y, lindver.getZ(), 7,
                spread, lindver.getBbHeight() * 0.48D, spread, 0.015D);
        level.sendParticles(ParticleTypes.ELECTRIC_SPARK,
                lindver.getX(), y, lindver.getZ(), 3,
                spread * 0.8D, lindver.getBbHeight() * 0.43D,
                spread * 0.8D, 0.01D);
    }
}
