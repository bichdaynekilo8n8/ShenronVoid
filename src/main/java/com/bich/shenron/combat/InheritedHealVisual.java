package com.bich.shenron.combat;

import com.bich.shenron.ShenronMod;
import com.bich.shenron.entity.ShenronBossEntity;
import net.minecraft.server.level.ServerLevel;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.LevelTickEvent;

import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.WeakHashMap;

/** Keeps the existing heal clock and sends the source particles on the authoritative cast. */
@EventBusSubscriber(modid = ShenronMod.MODID)
public final class InheritedHealVisual {
    public static final String CLIP = "inherited_heal";
    public static final int DURATION = 24;
    public static final int RELEASE = 14;
    private static final Set<ShenronBossEntity> DIRTY = Collections.newSetFromMap(new WeakHashMap<>());

    private static final net.minecraft.core.particles.DustParticleOptions PHASE1_HEAL_EMERALD_DUST =
            new net.minecraft.core.particles.DustParticleOptions(new org.joml.Vector3f(0.24F, 0.92F, 0.47F), 1.15F);

    private InheritedHealVisual() {}

    public static void queuePose(ShenronBossEntity boss) {
        DIRTY.add(boss);
    }

    @SubscribeEvent
    public static void syncPoses(LevelTickEvent.Post event) {
        if (!(event.getLevel() instanceof ServerLevel)) return;
        for (var boss : List.copyOf(DIRTY)) {
            if (boss.level() != event.getLevel()) continue;
            DIRTY.remove(boss);
            if (!boss.isRemoved()) boss.syncInheritedHealPose();
        }
    }

    public static void healed(ShenronBossEntity boss, float restored, float maximum) {
        if (!(boss.level() instanceof ServerLevel level) || !(restored > 0) || !(maximum > 0)
                || !Float.isFinite(restored) || !Float.isFinite(maximum)) return;
        level.sendParticles(new com.bich.shenron.particle.ShenronHealOptions(boss.getId(), 1, 0),
                boss.getX(), boss.getY(), boss.getZ(), 1,
                0.0D, 0.0D, 0.0D, 0.0D);
        level.sendParticles(
                PHASE1_HEAL_EMERALD_DUST,
                boss.getX(), boss.getY() + boss.getBbHeight() * 0.55D, boss.getZ(),
                18, 0.55D, 0.65D, 0.55D, 0.045D);
        level.sendParticles(net.minecraft.core.particles.ParticleTypes.END_ROD,
                boss.getX(), boss.getY() + boss.getBbHeight() * 0.55D, boss.getZ(),
                7, 0.42D, 0.48D, 0.42D, 0.025D);
        level.playSound(null, boss.getX(), boss.getY(), boss.getZ(),
                net.minecraft.sounds.SoundEvents.BEACON_ACTIVATE, net.minecraft.sounds.SoundSource.HOSTILE, 0.9F, 1.35F);
    }

    public static void charge(ShenronBossEntity boss, long remaining) {
        if (!(boss.level() instanceof ServerLevel level)) return;
        if (remaining == com.bich.shenron.combat.ShenronRestorationRules.DURATION) {
            for (int delay = 0; delay <= 8; delay += 4) {
                level.sendParticles(new com.bich.shenron.particle.ShenronHealOptions(boss.getId(), 2, delay),
                        boss.getX(), boss.getY(), boss.getZ(), 1, 0, 0, 0, 0);
            }
        }
        if (remaining > 0 && remaining % 4 == 0) {
            level.sendParticles(PHASE1_HEAL_EMERALD_DUST, boss.getX(), boss.getY() + boss.getBbHeight() * .52D,
                    boss.getZ(), 3, .46D, .45D, .46D, .015D);
        }
    }

}
