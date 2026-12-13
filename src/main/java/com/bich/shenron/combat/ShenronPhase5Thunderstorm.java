package com.bich.shenron.combat;

import com.bich.shenron.ShenronMod;
import com.bich.shenron.combat.ThunderstormVisualPacket.Stage;
import com.bich.shenron.entity.ShenronBossEntity;
import com.bich.shenron.entity.ai.ShenronPhase2CombatGoal;
import com.bich.shenron.world.altar.ArenaResonance;
import com.bich.shenron.world.altar.ArenaResonanceProfile;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import net.neoforged.neoforge.event.level.LevelEvent;
import net.neoforged.neoforge.event.tick.LevelTickEvent;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;

/** Ten world-clock strikes with an immutable damage and presentation position. */
@EventBusSubscriber(modid = ShenronMod.MODID)
public final class ShenronPhase5Thunderstorm {
    public static final int CAST_TICKS = 68;
    public static final double HIT_RADIUS = .65;
    private static final int FIRST_STRIKE_TICK = 8;
    private static final int STRIKE_INTERVAL = 6;
    private static final int STRIKE_COUNT = 10;
    private static final Map<ShenronBossEntity, Storm> STORMS = new WeakHashMap<>();

    private static final class Storm {
        final long born;
        final UUID victim;
        final Vec3[] points = new Vec3[STRIKE_COUNT];
        final boolean[] fired = new boolean[STRIKE_COUNT];

        Storm(long born, UUID victim) {
            this.born = born;
            this.victim = victim;
        }
    }

    private ShenronPhase5Thunderstorm() {}

    public static void clear(ShenronBossEntity caster) {
        if (!(caster.level() instanceof ServerLevel level)) return;
        Storm storm = STORMS.remove(caster);
        if (storm != null) send(level, caster, storm, 0, Stage.CANCEL, 0, 0, caster.position());
    }

    public static boolean active(ShenronBossEntity caster) {
        return STORMS.containsKey(caster);
    }

    @SubscribeEvent
    public static void leave(EntityLeaveLevelEvent event) {
        if (event.getEntity() instanceof ShenronBossEntity caster) clear(caster);
    }

    @SubscribeEvent
    public static void unload(LevelEvent.Unload event) {
        if (event.getLevel() instanceof ServerLevel level) STORMS.keySet().removeIf(caster -> caster.level() == level);
    }

    @SubscribeEvent
    public static void worldTick(LevelTickEvent.Post event) {
        if (!(event.getLevel() instanceof ServerLevel level)) return;
        for (var entry : List.copyOf(STORMS.entrySet())) {
            ShenronBossEntity caster = entry.getKey();
            if (caster.level() != level) continue;
            Storm storm = entry.getValue();
            long now = level.getGameTime();
            if (!caster.isAlive() || caster.isRemoved() || caster.isCombatSuppressed() || now - storm.born >= CAST_TICKS
                    || !(level.getEntity(storm.victim) instanceof LivingEntity target) || !caster.isValidCombatTarget(target)) {
                clear(caster);
                continue;
            }

            for (int i = 0; i < STRIKE_COUNT; i++) {
                long due = storm.born + FIRST_STRIKE_TICK + i * STRIKE_INTERVAL;
                if (storm.points[i] == null && now >= due - ShenronPhase5Rules.THUNDER_WARNING) {
                    storm.points[i] = target.position();
                    send(level, caster, storm, i, Stage.WARNING, now, due, storm.points[i]);
                }
                if (storm.fired[i] || storm.points[i] == null || now < due) continue;
                storm.fired[i] = true;
                Vec3 point = storm.points[i];
                ShenronPhase2CombatGoal.nativeReleased(caster, "THUNDERSTORM");
                ArenaResonance.impact(caster, ArenaResonanceProfile.THUNDERSTORM, point);
                send(level, caster, storm, i, Stage.IMPACT, now, now + ThunderstormVisualPacket.IMPACT_LIFE, point);
                level.playSound(null, point.x, point.y, point.z, SoundEvents.LIGHTNING_BOLT_IMPACT, SoundSource.HOSTILE, .72F, 1.4F);
                if (target.getBoundingBox().intersects(damageVolume(point))) ShenronCombatDamage.hitThunderstorm(caster, target);
            }
        }
    }

    static AABB damageVolume(Vec3 point) {
        return new AABB(point.x - HIT_RADIUS, point.y - .5, point.z - HIT_RADIUS,
                point.x + HIT_RADIUS, point.y + 3, point.z + HIT_RADIUS);
    }

    /** The goal starts the lease and the world clock owns the warning and impact times. */
    public static void tick(ServerLevel level, ShenronBossEntity caster, LivingEntity lockedTarget, int elapsed) {
        if (!caster.canUsePhase5Offense() || !caster.isAlive() || elapsed != 0 || lockedTarget == null) return;
        long now = level.getGameTime();
        Storm storm = new Storm(now, lockedTarget.getUUID());
        STORMS.put(caster, storm);
        send(level, caster, storm, 255, Stage.CHARGE, now, now + FIRST_STRIKE_TICK,
                caster.getEyePosition().add(0, -.2, 0));
    }

    private static void send(ServerLevel level, ShenronBossEntity caster, Storm storm, int index, Stage stage,
                             long start, long end, Vec3 point) {
        new ThunderstormVisualPacket(level.dimension().location(), caster.getId(), storm.born, index,
                stage, start, end, point).send(level);
    }
}
