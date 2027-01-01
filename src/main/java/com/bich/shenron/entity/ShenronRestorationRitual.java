package com.bich.shenron.entity;

import com.bich.shenron.world.ChunkAvailability;
import com.bich.shenron.combat.*;
import com.bich.shenron.registry.ModEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.phys.Vec3;
import java.util.Arrays;
import java.util.HashSet;
import java.util.UUID;
import static com.bich.shenron.combat.ShenronRestorationRules.*;

/** Boss-owned lifecycle shared by the existing basic and inherited skill executors. */
public final class ShenronRestorationRitual {
    private static final String KEY = "ShenronRestoration";
    private final ShenronBossEntity boss;
    private final State state = new State();
    private final UUID[] ids = new UUID[SWORDS];
    private final Vec3[] points = new Vec3[SWORDS];
    private final ShenronRestorationSwordEntity[] swords = new ShenronRestorationSwordEntity[SWORDS];
    private Vec3 anchor;
    private long nextRepair, retryAt;
    private boolean starting;

    ShenronRestorationRitual(ShenronBossEntity boss) { this.boss = boss; }
    private long now() { return boss.level().getGameTime(); }
    private int phase() { return boss.isPhase1() ? 1 : boss.getCombatPhase(); }
    public long cooldown() { return Math.max(0, state.readyAt() - now()); }
    public void resetCooldownForCommand() {
        if (!boss.level().isClientSide && !boss.isRestorationLocked()) {
            state.resetCooldown();
            retryAt = 0;
        }
    }

    private boolean compatible() {
        return boss.isAlive() && !boss.isRemoved()
                && allowed(phase(), boss.isShadowClone() || boss.isPhase3Clone(), boss.isPhase5Mirror())
                && !boss.isAwakening() && !boss.isCovenantSummoning() && !boss.punishmentActive()
                && !boss.isFinalRage() && !boss.isDeathCharging() && !boss.isDeathLanding()
                && !boss.isDeathCinematic() && !boss.hasCinematicPose();
    }

    public boolean available() {
        return boss.level() instanceof ServerLevel && !starting && now() >= retryAt
                && state.ready(now()) && compatible() && !boss.isCombatSuppressed()
                && !boss.isAnnihilationCharging() && !boss.isUltimateCasting()
                && !boss.isPassenger() && !boss.isVehicle() && !boss.isSpecialSkillCasting()
                && !boss.isComboAttackActive() && !boss.hasSpecialHpProtection()
                && !com.bich.shenron.temporal.TemporalDomain.charging(boss)
                && !com.bich.shenron.temporal.TemporalDomain.ownerActive(boss)
                && !com.bich.shenron.temporal.TemporalDominion.active(boss)
                && !ShenronPhase5Thunderstorm.active(boss) && !ShenronPhase5AbsoluteAnnihilation.active(boss)
                && !CelestialAnnihilation.casting(boss) && !ShenronPhase5MeteorShower.active(boss)
                && !ShenronAbyssVortex.active(boss) && !RealityInversion.active(boss)
                && !com.bich.shenron.command.ForceSkillTest.active(boss)
                && !com.bich.shenron.entity.ai.ShenronPhase2CombatGoal.hasQueuedForcedSkill(boss);
    }

    public boolean begin(boolean test) {
        if (!available() || (!test && boss.getHealth() >= boss.getMaxHealth())
                || !(boss.level() instanceof ServerLevel level)) return false;
        starting = true;
        try {
            Vec3[] sites = ShenronRestorationSite.find(level, boss);
            if (sites == null) { retryAt = now() + 40; return false; }
            anchor = boss.position();
            if (!state.begin(now(), phase())) return false;
            boolean committed = false;
            try {
                for (int i = 0; i < SWORDS; i++) {
                    points[i] = sites[i];
                    ids[i] = UUID.randomUUID();
                    if (!spawn(level, i)) return false;
                }
                for (var sword : swords)
                    if (sword == null || sword.isRemoved() || level.getEntity(sword.getUUID()) != sword) return false;
                if (!compatible() || phase() != state.phase()) return false;
                committed = true;
            } finally {
                if (!committed) {
                    state.abort(now());
                    state.resetCooldown();
                    retryAt = now() + 40;
                    clear(false);
                }
            }
            publish();
            pin();
            com.bich.shenron.world.altar.ArenaResonance.begin(boss,
                    com.bich.shenron.world.altar.ArenaResonanceProfile.INHERITED_HEAL, anchor);
            boss.beginCombatCue(phase() <= 1 ? "PHASE1_HEAL" : "INHERITED_HEAL", ShenronRestorationRules.DURATION, anchor);
            boss.triggerAnim("attack_controller", "inherited_heal");
            com.bich.shenron.combat.InheritedHealVisual.charge(boss, ShenronRestorationRules.DURATION);
            level.playSound(null, boss.blockPosition(), SoundEvents.BEACON_ACTIVATE, SoundSource.HOSTILE, 1.5F, .72F);
            return true;
        } finally { starting = false; }
    }

    private boolean spawn(ServerLevel level, int i) {
        if (level.getEntity(ids[i]) != null) return false;
        var sword = ModEntities.RESTORATION_SWORD.get().create(level);
        if (sword == null) return false;
        sword.setUUID(ids[i]);
        sword.bind(boss, i, points[i], state.health(i), maximum(state.count()));
        swords[i] = sword;
        if (level.addFreshEntity(sword) && !sword.isRemoved() && level.getEntity(ids[i]) == sword) return true;
        if (!sword.isRemoved()) sword.discard();
        swords[i] = null;
        return false;
    }

    private void publish() {
        boss.syncRestoration(state.count(), state.end(), state.stunEnd() > now() ? state.stunEnd() : 0);
    }

    void pin() {
        if (anchor == null || !boss.isRestorationLocked()) return;
        boss.getNavigation().stop();
        boss.getMoveControl().setWantedPosition(anchor.x, anchor.y, anchor.z, 0);
        if (boss.isPassenger()) boss.stopRiding();
        if (boss.position().distanceToSqr(anchor) > 1.0e-10) boss.setPos(anchor);
        boss.setDeltaMovement(Vec3.ZERO);
        boss.fallDistance = 0;
    }

    boolean owns(ShenronRestorationSwordEntity sword, int slot) {
        return slot >= 0 && slot < SWORDS && swords[slot] == sword && state.health(slot) > 0
                && sword.getUUID().equals(ids[slot]) && state.end() != 0;
    }

    void syncSword(ShenronRestorationSwordEntity sword, int slot) {
        sword.syncHealth(state.health(slot), maximum(state.count()));
    }

    boolean hit(ShenronRestorationSwordEntity sword, int slot, float damage) {
        if (starting || !(boss.level() instanceof ServerLevel level) || !owns(sword, slot)) return false;
        advance();
        if (!owns(sword, slot) || !state.hit(now(), slot, damage)) return false;
        if (state.health(slot) > 0) {
            syncSword(sword, slot);
            level.broadcastEntityEvent(sword, ShenronRestorationSwordEntity.HIT);
            level.playSound(null, sword.blockPosition(), SoundEvents.AMETHYST_BLOCK_HIT, SoundSource.HOSTILE, .7F, 1.4F);
            return true;
        }
        swords[slot] = null;
        level.broadcastEntityEvent(sword, ShenronRestorationSwordEntity.SHATTER);
        level.playSound(null, sword.blockPosition(), SoundEvents.AMETHYST_BLOCK_BREAK, SoundSource.HOSTILE, 1.7F, .7F);
        sword.discard();
        if (state.count() == 0) finish(level, false);
        else {
            for (int i = 0; i < SWORDS; i++) if (swords[i] != null) syncSword(swords[i], i);
            publish();
        }
        return true;
    }

    void advance() {
        if (starting || !(boss.level() instanceof ServerLevel level) || !boss.isRestorationLocked()) return;
        if (!compatible() || phase() != state.phase()) { abort(); return; }
        if (state.end() != 0 && now() >= state.end()) {
            // Revalidate any missing proxy on a loaded site before awarding the heal.
            if (!restoreLoadedSwords(level)) return;
            if (state.complete(now())) finish(level, true);
            return;
        }
        if (state.end() == 0) {
            if (now() >= state.stunEnd()) { publish(); anchor = null; }
            return;
        }
        com.bich.shenron.combat.InheritedHealVisual.charge(boss, state.end() - now());
        if (now() < nextRepair) return;
        nextRepair = now() + 5;
        restoreLoadedSwords(level);
    }

    private boolean restoreLoadedSwords(ServerLevel level) {
        for (int i = 0; i < SWORDS; i++) {
            if (state.health(i) <= 0 || swords[i] != null && !swords[i].isRemoved()) continue;
            // Unloaded != destroyed. Only reconstruct a missing proxy in loaded terrain.
            BlockPos p = BlockPos.containing(points[i]);
            if (!level.isPositionEntityTicking(p) || !ChunkAvailability.hasChunks(level, p.offset(-2,0,-2),p.offset(2,7,2))) continue;
            if (!ShenronRestorationSite.safe(level, boss, points[i]) || !spawn(level, i)) {
                // A lost site or a rejected entity must not yield an unbreakable heal.
                abort();
                return false;
            }
        }
        return true;
    }

    private void finish(ServerLevel level, boolean success) {
        publish();
        clear(success);
        boss.finishRestoration(success);
        level.playSound(null, boss.blockPosition(), success ? SoundEvents.BEACON_POWER_SELECT
                : SoundEvents.RESPAWN_ANCHOR_DEPLETE.value(), SoundSource.HOSTILE, 1.8F, success ? 1.34F : .62F);
        level.sendParticles(success ? ParticleTypes.END_ROD : ParticleTypes.ELECTRIC_SPARK,
                boss.getX(), boss.getY() + 1.25, boss.getZ(), 24, .55, .65, .55, .13);
        if (!boss.isRestorationLocked()) anchor = null;
    }

    /** Drop only the transient bodies on unload. No destruction callback or counter change. */
    void detach(boolean converge) {
        for (int i = 0; i < SWORDS; i++) {
            var sword = swords[i];
            swords[i] = null;
            if (sword == null || sword.isRemoved()) continue;
            if (converge) boss.level().broadcastEntityEvent(sword, ShenronRestorationSwordEntity.CONVERGE);
            sword.discard();
        }
        nextRepair = 0;
    }

    private void clear(boolean converge) {
        detach(converge);
        Arrays.fill(ids, null);
        Arrays.fill(points, null);
    }

    void abort() {
        boolean casting = state.end() != 0;
        int castPhase = state.phase();
        state.abort(now());
        publish();
        clear(false);
        anchor = null;
        if (casting && !boss.isRemoved()) boss.cancelRestorationCast(castPhase);
    }

    void save(CompoundTag root) {
        var n = new CompoundTag();
        n.putInt("Phase", state.phase());
        n.putLong("Deadline", state.end());
        n.putLong("StunEnd", state.stunEnd());
        n.putLong("ReadyAt", state.readyAt());
        if (anchor != null) putPoint(n, anchor);
        if (state.end() != 0) for (int i = 0; i < SWORDS; i++) {
            if (ids[i] == null || points[i] == null) continue;
            var sword = new CompoundTag();
            sword.putUUID("Id", ids[i]);
            putPoint(sword, points[i]);
            sword.putFloat("Hp", state.health(i));
            n.put("Sword" + i, sword);
        }
        root.put(KEY, n);
    }

    void load(CompoundTag root) {
        clear(false);
        anchor = null;
        retryAt = 0;
        var n = root.getCompound(KEY);
        float[] hp = new float[SWORDS];
        boolean valid = true;
        var unique = new HashSet<UUID>();
        if (n.getLong("Deadline") != 0 || n.getLong("StunEnd") > now()) {
            anchor = point(n);
            valid = anchor != null && anchor.distanceToSqr(boss.position()) < 4;
        }
        if (n.getLong("Deadline") != 0 && valid) for (int i = 0; i < SWORDS; i++) {
            var sword = n.getCompound("Sword" + i);
            Vec3 p = point(sword);
            if (!sword.hasUUID("Id") || !sword.contains("Hp", net.minecraft.nbt.Tag.TAG_ANY_NUMERIC) || p == null
                    || !unique.add(sword.getUUID("Id")) || Math.abs(p.y - anchor.y) > 96
                    || Math.abs(Math.hypot(p.x - anchor.x, p.z - anchor.z) - RADIUS) > .001) {
                valid = false;
                break;
            }
            double angle = Math.atan2(p.z - anchor.z, p.x - anchor.x);
            if (angle < 0) angle += Math.TAU;
            if ((int)(angle / (Math.PI / 2)) != i) { valid = false; break; }
            points[i] = p;
            ids[i] = sword.getUUID("Id");
            hp[i] = sword.getFloat("Hp");
        }
        boolean loaded = state.load(now(), n.getInt("Phase"), n.getLong("Deadline"),
                n.getLong("StunEnd"), n.getLong("ReadyAt"), valid ? hp : null);
        if (!loaded || !valid || !compatible() || phase() != state.phase()) {
            state.abort(now());
            clear(false);
            anchor = null;
        }
        publish();
    }

    private static void putPoint(CompoundTag n, Vec3 p) {
        n.putDouble("X", p.x); n.putDouble("Y", p.y); n.putDouble("Z", p.z);
    }
    private static Vec3 point(CompoundTag n) {
        if (!n.contains("X", net.minecraft.nbt.Tag.TAG_ANY_NUMERIC)
                || !n.contains("Y", net.minecraft.nbt.Tag.TAG_ANY_NUMERIC)
                || !n.contains("Z", net.minecraft.nbt.Tag.TAG_ANY_NUMERIC)) return null;
        var p = new Vec3(n.getDouble("X"), n.getDouble("Y"), n.getDouble("Z"));
        return Double.isFinite(p.lengthSqr()) ? p : null;
    }
}
