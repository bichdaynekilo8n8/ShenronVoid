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
 * Each registered cast earns 2 Rage. The first successful hit of that cast
 * adds the specified 8 Rage, for 10 total on a successful cast.
 */
@EventBusSubscriber(modid = ShenronMod.MODID)
public final class LindverRageSystem {
    private static final String RAGE_TAG = "ShenronVoidLindverRage";
    private static final String CAST_SEQUENCE_TAG = "ShenronVoidLindverRageCastSequence";
    private static final String REWARDED_SEQUENCE_TAG = "ShenronVoidLindverRageRewardedSequence";
    private static final int RAGE_LIMIT = 100;
    private static final DustParticleOptions RED_ELECTRICITY =
            new DustParticleOptions(new Vector3f(1.0F, 0.045F, 0.085F), 1.25F);

    private LindverRageSystem() {}

    public static int getRage(LindverEntity lindver) {
        if (lindver == null || !LindverCombatController.isLindver(lindver)) return 0;
        return Math.max(0, Math.min(RAGE_LIMIT,
                lindver.getPersistentData().getInt(RAGE_TAG)));
    }

    /** OP command hook; normal combat still changes Rage only through cast/hit events. */
    public static boolean setRageForCommand(LindverEntity lindver, int amount) {
        if (lindver == null || lindver.level().isClientSide || !lindver.isAlive()) return false;
        lindver.getPersistentData().putInt(RAGE_TAG, Math.max(0, Math.min(RAGE_LIMIT, amount)));
        return true;
    }

    /** A one-shot inherited Ultimate owns a full charge; never touch its summoner's resource. */
    static boolean chargeInheritedUltimate(LindverEntity shade) {
        return shade != null && shade.isPhaseFiveUltimateShadow()
                && setRageForCommand(shade, RAGE_LIMIT);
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
        if (lindver == null || lindver.level().isClientSide || !lindver.isAlive()) return;
        CompoundTag data = lindver.getPersistentData();
        data.putLong(CAST_SEQUENCE_TAG, data.getLong(CAST_SEQUENCE_TAG) + 1L);
        increaseRage(lindver, 2);
    }

    /** +8 on the first confirmed impact of a cast. */
    public static void onSkillHit(LindverEntity lindver) {
        if (lindver == null || lindver.level().isClientSide || !lindver.isAlive()) return;
        CompoundTag data = lindver.getPersistentData();
        long cast = data.getLong(CAST_SEQUENCE_TAG);
        if (!LindverPassiveRules.firstHitOfCast(cast,
                data.getLong(REWARDED_SEQUENCE_TAG))) return;
        // Claim the reward first: a nested damage callback cannot pay twice.
        data.putLong(REWARDED_SEQUENCE_TAG, cast);
        increaseRage(lindver, 8);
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
                || !lindver.isAlive() || lindver.isPhaseFiveShadow() || getRage(lindver) < RAGE_LIMIT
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
