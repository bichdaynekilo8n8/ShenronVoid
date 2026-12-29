package com.bich.shenron.command;

import com.bich.shenron.ShenronMod;
import com.bich.shenron.combat.*;
import com.bich.shenron.entity.ShenronBossEntity;
import com.bich.shenron.entity.LindverEntity;
import com.bich.shenron.entity.ai.ShenronPhase2CombatGoal;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.monster.Husk;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.LevelTickEvent;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import java.util.*;

/** OP-only, server-thread leases; autonomous AI cannot create one. */
@EventBusSubscriber(modid = ShenronMod.MODID)
public final class ForceSkillTest {
    private static final Map<UUID, Session> SESSIONS = new HashMap<>();
    private static final Map<UUID, LindverSession> LINDVER = new HashMap<>();
    private record LindverSession(LindverEntity boss, CompoundTag saved, LivingEntity oldTarget, Husk dummy,
                                  CommandSourceStack source, long expires, boolean waitForDragonVolley) { }
    private static final Set<UUID> STARTING = new HashSet<>();
    private record Session(ShenronBossEntity boss, CompoundTag saved, LivingEntity oldTarget,
                           Husk dummy, ShenronPhase2CombatGoal goal,
                           CommandSourceStack source, long expires, long keepUntil, String skill) { }
    private ForceSkillTest() { }
    private static boolean voidPulse(String name) {
        return "VOID_PULSE".equalsIgnoreCase(name) || "PULSE".equalsIgnoreCase(name);
    }

    public static void projectileFailed(ShenronBossEntity boss, String attack) {
        Session session = SESSIONS.get(boss.getUUID());
        if (session != null) session.source.sendFailure(Component.literal(
                attack + " could not launch in Phase " + (boss.isPhase1() ? 1 : boss.getCombatPhase())
                        + ". See the debug log for the cause."));
    }
    public static boolean active(Entity entity) {
        return entity != null && !entity.level().isClientSide
                && (STARTING.contains(entity.getUUID()) || SESSIONS.containsKey(entity.getUUID()) || LINDVER.containsKey(entity.getUUID()));
    }
    public static void writeSavedState(Entity entity, CompoundTag destination) {
        if (entity.level().isClientSide) return;
        Session session = SESSIONS.get(entity.getUUID());
        LindverSession lindver = LINDVER.get(entity.getUUID());
        CompoundTag saved = session != null ? session.saved : lindver != null ? lindver.saved : null;
        if (saved == null) return;
        boolean immortal = entity instanceof LivingEntity living && CommandImmortality.enabled(living);
        String entityType = destination.getString("id");
        for (String key : List.copyOf(destination.getAllKeys())) destination.remove(key);
        destination.merge(saved.copy());
        if (!entityType.isEmpty()) destination.putString("id", entityType);
        // Preserve explicitly changed debug settings across saves during the test.
        CompoundTag data = destination.getCompound("NeoForgeData");
        data.putBoolean(CommandImmortality.FLAG, immortal);
        copyDebugData(entity.getPersistentData(), data);
        destination.put("NeoForgeData", data);
    }

    private static void copyDebugData(CompoundTag from, CompoundTag to) {
        for (String key : from.getAllKeys()) {
            if (key.equals(CommandImmortality.FLAG) || key.startsWith("ShenronImmortal"))
                to.put(key, from.get(key).copy());
        }
    }
    private static void restore(LivingEntity entity, CompoundTag saved) {
        CompoundTag debug = entity.getPersistentData().copy();
        CommandImmortality.restoreState(entity, () -> entity.load(saved));
        // Chunk-load safety clears NoAI on Shenron; an explicit test snapshot must preserve it.
        if(entity instanceof Mob mob && !(entity instanceof ShenronBossEntity boss && boss.isFinalRage())){
            mob.setNoAi(saved.getBoolean("NoAI"));
            mob.setNoGravity(saved.getBoolean("NoGravity"));
        }
        copyDebugData(debug, entity.getPersistentData());
    }

    public static boolean isRestorationSkill(String name) {
        if (name == null) return false;
        return switch (name.trim().replace('-', '_').toLowerCase(java.util.Locale.ROOT)) {
            case "2", "heal", "phase1_heal", "inherited_heal" -> true;
            default -> false;
        };
    }

    public static boolean start(CommandSourceStack source, ShenronBossEntity boss, String name) {
        if (!source.hasPermission(2)) return false;
        if(boss==null||!boss.isAlive()||boss.isRemoved()||boss.isCovenantSummoning()||boss.isDeathCharging()
                ||boss.isDeathLanding()||boss.isDeathCinematic())return false;
        // Skill 2 must retain the real phase, cooldown, damage, and NBT through reloads.
        // The generic temporary Phase-5 snapshot would undo all four.
        if (boss.isRestorationLocked()) {
            source.sendFailure(Component.literal("Shenron đang duy trì nghi thức hoặc bị choáng."));
            return false;
        }
        if (isRestorationSkill(name)) {
            if (boss.restoration().begin(true)) return true;
            source.sendFailure(Component.literal("Không thể mở nghi thức. Kiểm tra Phase, trạng thái, địa hình và hồi chiêu ("
                    + boss.restoration().cooldown() + " tick)."));
            return false;
        }
        if (boss.punishmentActive() || ("heavenly_punishment".equalsIgnoreCase(name)
                && (boss.isShadowClone() || boss.isFinalRage()))) {
            source.sendFailure(Component.literal("Test requires an available original Shenron."));
            return false;
        }
        if("CELESTIAL_ANNIHILATION".equalsIgnoreCase(name)&&boss.isShadowClone()) {
            source.sendFailure(Component.literal("Celestial Annihilation requires the original Shenron."));return false;
        }
        if (voidPulse(name) && boss.isPhase4()) {
            source.sendFailure(Component.literal("Void Pulse is available in Phases 1, 2, 3 and 5."));
            return false;
        }
        // Test preparation resets phase/AI/HP flags. During Rage, queue an ordinary
        // cast through the live combat goal instead of replacing the fatal-hit lifecycle.
        if (boss.isFinalRage()) return boss.forceSkillForCommand(name);
        finish(boss.getUUID());
        CompoundTag saved = boss.saveWithoutId(new CompoundTag());
        LivingEntity oldTarget = boss.getTarget();
        Husk dummy = null;
        STARTING.add(boss.getUUID());
        Session session = null;
        try {
            LivingEntity target = oldTarget;
            if (!boss.isValidCombatTarget(target)) {
                target = source.getLevel().getEntitiesOfClass(LivingEntity.class,
                        boss.getBoundingBox().inflate(32), e -> boss.isValidCombatTarget(e)
                                && !(e instanceof ShenronBossEntity))
                        .stream().min(Comparator.comparingDouble(boss::distanceToSqr)).orElse(null);
            }
            if (target == null) {
                dummy = new Husk(EntityType.HUSK, source.getLevel()) {
                    @Override public boolean shouldBeSaved() { return false; }
                };
                Vec3 forward = Vec3.directionFromRotation(0, source.getRotation().y).scale(4);
                dummy.setPos(boss.position().add(forward));
                dummy.setNoAi(true);
                dummy.setSilent(true);
                dummy.setInvisible(true);
                dummy.setNoGravity(true);
                CommandImmortality.set(dummy, true);
                if (!source.getLevel().addFreshEntity(dummy)) throw new IllegalStateException("Cannot spawn test target");
                target = dummy;
            }
            boolean phase2Judgment = "SKY_LASERS".equalsIgnoreCase(name) && boss.getCombatPhase() == 2;
            boss.prepareCommandSkillTest(target, phase2Judgment || voidPulse(name));
            ShenronPhase2CombatGoal goal = ShenronPhase2CombatGoal.commandGoal(boss);
            session = new Session(boss, saved, oldTarget, dummy, goal, source,
                    source.getLevel().getGameTime() + 13000,
                    source.getLevel().getGameTime() + effectLifetime(name),name.toUpperCase(Locale.ROOT));
            SESSIONS.put(boss.getUUID(), session);
            if ("heavenly_punishment".equalsIgnoreCase(name)) {
                boss.beginHeavenlyPunishmentTest();
                return true;
            }
            if (!boss.beginBasicCommandTest(name) && !goal.beginCommandTest(name, target)) throw new IllegalStateException("Skill implementation did not start: " + name);
            return true;
        } catch (RuntimeException failure) {
            ShenronMod.LOGGER.error("Force skill {} failed for {}", name, boss.getUUID(), failure);
            source.sendFailure(Component.literal("Force skill failed: " + failure.getMessage()));
            if (session != null) finish(boss.getUUID());
            else { if (dummy != null) dummy.discard(); boss.load(saved); }
            return false;
        } finally { STARTING.remove(boss.getUUID()); }
    }
    private static int effectLifetime(String name) {
        return switch (name.toUpperCase(Locale.ROOT)) {
            case "TEMPORAL_DOMINION" -> 260;
            case "TEMPORAL_DOMAIN" -> 300;
            case "PHASE5_MIRROR", "WARDEN_SUMMON" -> 1220;
            case "METEOR_SHOWER" -> 1260;
            case "ABYSS_VORTEX" -> 1460;
            case "ORBITAL_SHIELDS" -> 13000;
            case "LINDVER_SHADOW" -> 3020;
            case "LINDVER_SHADOW_ULTIMATE" -> 620;
            case "TORNADO_FIELD" -> 840;
            case "PHASE3_CLONES", "SHADOW_CLONES" -> 1840;
            case "BLACK_HOLE", "GIANT_SHADOW" -> 260;
            case "REALITY_INVERSION" -> 180;
            case "VOID_ORB" -> 160;
            case "INHERITED_SLASH", "ABYSS_STRIKE", "VOID_PULSE", "PULSE", "AIR_SLASH_BARRAGE",
                 "GIANT_ARROW", "RADIAL_SLASH" -> 220;
            default -> 0;
        };
    }

    public static boolean startLindver(CommandSourceStack source, LindverEntity boss, int skill) {
        if (!source.hasPermission(2)) return false;
        finishLindver(boss.getUUID());
        LivingEntity previousTarget = boss.getTarget();
        CompoundTag saved = boss.saveWithoutId(new CompoundTag());
        Husk dummy = null;
        STARTING.add(boss.getUUID());
        try {
            LindverCombatController.cancelCommandTest(boss);
            LivingEntity target = boss.getTarget();
            if (!LindverTacticalAI.isEnemy(source.getLevel(), boss, target)) {
                target = source.getLevel().getEntitiesOfClass(LivingEntity.class,
                        boss.getBoundingBox().inflate(32), e -> LindverTacticalAI.isEnemy(source.getLevel(), boss, e))
                        .stream().min(Comparator.comparingDouble(boss::distanceToSqr)).orElse(null);
            }
            if (target == null) {
                dummy = new Husk(EntityType.HUSK, source.getLevel());
                dummy.setNoAi(true); dummy.setSilent(true); dummy.setInvisible(true);
                dummy.setPos(boss.position().add(Vec3.directionFromRotation(0, source.getRotation().y).scale(4)));
                CommandImmortality.set(dummy, true);
                if (!source.getLevel().addFreshEntity(dummy)) throw new IllegalStateException("Cannot create test target");
                target = dummy;
            }
            boss.setTarget(target);
            boss.setNoAi(true);
            ShenronStunHandler.release(boss);
            LINDVER.put(boss.getUUID(), new LindverSession(boss, saved, previousTarget, dummy, source,
                    source.getLevel().getGameTime() + (skill == 1 ? 240 : 3600), skill == 3));
            if (!LindverCombatController.forceSkillForCommand(source.getLevel(), boss, target, skill))
                throw new IllegalStateException("Lindver skill " + skill + " did not start");
            return true;
        } catch (RuntimeException failure) {
            ShenronMod.LOGGER.error("Lindver force skill failed", failure);
            source.sendFailure(Component.literal(failure.getMessage()));
            if (LINDVER.containsKey(boss.getUUID())) finishLindver(boss.getUUID());
            else { if (dummy != null) dummy.discard(); boss.load(saved); }
            return false;
        } finally { STARTING.remove(boss.getUUID()); }
    }
    private static void finishLindver(UUID id) {
        LindverSession session = LINDVER.remove(id);
        if (session == null) return;
        try { LindverCombatController.cancelCommandTest(session.boss); }
        finally {
            if (session.dummy != null) session.dummy.discard();
            restore(session.boss, session.saved);
            session.boss.setTarget(session.oldTarget);
        }
    }

    public static void finish(UUID id) {
        Session session = SESSIONS.remove(id);
        if (session == null) return;
        try {
            session.goal.stop();
            session.boss.clearCommandSkillTestEffects();
        } finally {
            if (session.dummy != null) session.dummy.discard();
            {
                restore(session.boss, session.saved);
                session.boss.setTarget(session.oldTarget);
            }
        }
    }
    @SubscribeEvent public static void tick(LevelTickEvent.Post event) {
        if (!(event.getLevel() instanceof ServerLevel level)) return;
        for (LindverSession session : List.copyOf(LINDVER.values())) {
            if (session.boss.level() != level) continue;
            boolean dragonVolleyActive = session.waitForDragonVolley
                    && com.bich.shenron.combat.LindverDragonVolleySystem.hasPendingEffects(session.boss);
            if (session.boss.isRemoved() || !session.boss.isAlive() || level.getGameTime() >= session.expires
                    || (!LindverCombatController.hasActiveAttack(session.boss)
                        && !LindverPowerBuffSystem.isActive(session.boss) && !dragonVolleyActive))
                finishLindver(session.boss.getUUID());
        }
        for (Session session : List.copyOf(SESSIONS.values())) {
            if (session.boss.level() != level) continue;
            try {
                if (session.boss.isRemoved() || !session.boss.isAlive()
                        || level.getGameTime() >= session.expires
                        || (!session.goal.commandTestRunning() && !session.boss.isComboAttackActive()
                            && (session.skill.equals("HEAVENLY_PUNISHMENT") ? !session.boss.punishmentActive()
                                // The goal ends on release. Keep the test until the independent wave
                                // finishes or is cancelled, including ticks held by Temporal Dominion.
                                : session.skill.equals("ABSOLUTE_ANNIHILATION")
                                    ? !com.bich.shenron.combat.ShenronPhase5AbsoluteAnnihilation.active(session.boss)
                                : session.skill.equals("ORBITAL_SHIELDS") ? !session.boss.hasOrbitalShields()
                                : level.getGameTime() >= session.keepUntil))) {
                    finish(session.boss.getUUID()); continue;
                }
                if (session.goal.commandTestRunning()) session.goal.tick();
            } catch (RuntimeException failure) {
                ShenronMod.LOGGER.error("Force skill tick failed", failure);
                session.source.sendFailure(Component.literal("Force skill execution failed: " + failure.getMessage()));
                finish(session.boss.getUUID());
            }
        }
    }
    @SubscribeEvent public static void stopping(net.neoforged.neoforge.event.server.ServerStoppingEvent event) {
        for (UUID id : List.copyOf(SESSIONS.keySet())) finish(id);
        for (UUID id : List.copyOf(LINDVER.keySet())) finishLindver(id);
    }
    @SubscribeEvent public static void leave(EntityLeaveLevelEvent event) {
        if (!event.getLevel().isClientSide) {
            finish(event.getEntity().getUUID());
            finishLindver(event.getEntity().getUUID());
        }
    }
}
