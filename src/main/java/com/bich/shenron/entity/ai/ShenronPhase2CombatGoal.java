package com.bich.shenron.entity.ai;

import com.bich.shenron.world.ChunkAvailability;
import com.bich.shenron.combat.InheritedSlashCut;
import com.bich.shenron.combat.InheritedHealVisual;
import com.bich.shenron.combat.Phase5MirrorVisualPacket;
import com.bich.shenron.combat.ShieldRestorationVisualPacket;

import com.bich.shenron.world.altar.ArenaResonance;
import com.bich.shenron.world.altar.ArenaResonanceProfile;

import com.bich.shenron.world.altar.AltarEffects;

import com.bich.shenron.entity.ShenronBossEntity;
import com.bich.shenron.entity.ShenronGiantSwordEntity;
import com.bich.shenron.combat.ShenronCombatDamage;
import com.bich.shenron.combat.VoidCelestialJudgment;
import com.bich.shenron.combat.ShenronThrowCollisionHandler;
import com.bich.shenron.combat.ShenronStunHandler;
import com.bich.shenron.combat.ShenronPhase3SkillSystem;
import com.bich.shenron.combat.Phase3BeamPacket;
import com.bich.shenron.combat.SkyLaserPacket;
import com.bich.shenron.combat.RealityRules;
import com.bich.shenron.particle.VoidTeleportOptions;
import com.bich.shenron.particle.AbyssNovaOptions;
import com.bich.shenron.particle.DarkMeteorOptions;
import com.bich.shenron.particle.CounterBurstOptions;
import com.bich.shenron.particle.VoidGraspOptions;
import com.bich.shenron.particle.ThroatGrabOptions;
import com.bich.shenron.combat.ThroatGrabPose;
import com.bich.shenron.combat.AreaCurseRules;
import com.bich.shenron.combat.CastingSockets;
import com.bich.shenron.combat.AreaCurseVisualPacket;
import com.bich.shenron.particle.Phase3CloneOptions;
import com.bich.shenron.registry.ModEntities;
import com.bich.shenron.registry.ModParticles;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.util.Mth;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import org.joml.Vector3f;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;

public class ShenronPhase2CombatGoal extends Goal {

    // Impact tick tinh theo remainingTicks, khop voi duration/animation.
    // Exactly three blinks per cast, even during Void Rage.
    private static final int TELEPORT_HOP_1 = 16;
    private static final int TELEPORT_HOP_2 = 10;
    private static final int TELEPORT_HOP_3 = 4;
    private static final double TELEPORT_MIN_DISTANCE = 3.5D;
    private static final double TELEPORT_MAX_DISTANCE = 6.0D;
    private static final int[] TELEPORT_HEIGHT_OFFSETS = {0, 1, -1, 2, -2, 3, -3};
    private static final int NOVA_IMPACT_TICK = 1;
    private static final int GRASP_IMPACT_TICK = 9;
    private static final int COUNTER_IMPACT_TICK = 8;
    private static final int INHERITED_SLASH_BASE_WEIGHT = 2000;
    private static final int INHERITED_HEAL_BASE_WEIGHT = 10;
    private static final int RECENT_SKILL_HISTORY = 4;

    private static final int CLONE_GROUP_SKILL_INTERVAL = 60;
    // Weak owner keys avoid keeping a despawned boss alive in this registry.
    private static final Map<ShenronBossEntity, Integer> CLONE_GROUP_NEXT_SKILL =
            new WeakHashMap<>();
    private static final Map<ShenronBossEntity, Skill> FORCED_SKILL_REQUESTS =
            new WeakHashMap<>();
    private static final Map<ShenronBossEntity, Skill> ACTIVE_SKILLS =
            new WeakHashMap<>();
    private static final Map<ShenronBossEntity, java.lang.ref.WeakReference<ShenronPhase2CombatGoal>> ACTIVE_GOALS =
            new WeakHashMap<>();
    // 5.5s: blink, catch, ascend, compress ten times, then throw.
    private static final int GRAB_DRAIN_FIRST_TICK = 110;
    private static final int GRAB_DRAIN_LAST_TICK = 20;
    private static final int GRAB_DRAIN_INTERVAL = 10;

    // =====================================
    // 1. DANH SACH KY NANG PHASE 2
    // =====================================

    private enum Skill {

        VOID_TELEPORT(20, 36, "void_teleport"),
        ABYSS_NOVA(40, 135, "abyss_nova"),
        VOID_GRASP(32, 120, "void_grasp"),
        DARK_METEOR(RealityRules.DARK_METEOR_CAST, 170, "dark_meteor"),
        COUNTER_BURST(24, 90, "counter_burst"),
        INHERITED_SLASH(InheritedSlashCut.DURATION, 42, InheritedSlashCut.CLIP),
        INHERITED_HEAL(com.bich.shenron.combat.ShenronRestorationRules.DURATION,
                com.bich.shenron.combat.ShenronRestorationRules.COOLDOWN, InheritedHealVisual.CLIP),
        SKY_LASERS(68, 125, "sky_lasers"),
        SHADOW_CLONES(30, 320, "shadow_clones"),
        GIANT_SWORD(com.bich.shenron.combat.ShenronSwordRules.END, 450, "giant_sword"),
        AREA_CURSE(32, 170, "area_curse"),
        THROAT_GRAB(ThroatGrabPose.DURATION, 225, "throat_grab"),
        PHASE3_CLONES(40, 400, "phase3_clones"),
        TORNADO_FIELD(40, 360, "tornado_field"),
        BLACK_HOLE(30, 500, "black_hole"),
        AIR_SLASH_BARRAGE(52, 190, "air_slash_barrage"),
        GIANT_ARROW(170, 420, "giant_arrow"),
        RADIAL_SLASH(42, 260, "radial_slash"),
        REFLECT_SHIELD(60, 320, "reflect_shield"),
        PHASE3_BEAM(Phase3BeamPacket.DURATION, 120, "phase3_beam"),
        ABSORPTION_PUNISH(24, 120, "absorption_punish"),
        VOID_ORB(80, 380, "void_orb"),
        INJURY_PUNCH(100, 120, "injury_punch"),
        LINDVER_SHADOW(40, 270, "lindver_shadow"),
        GIANT_SHADOW(40, 600, "giant_shadow"),
        LINDVER_SHADOW_ULTIMATE(40, 360, "lindver_shadow_ultimate"),
        ABSOLUTE_ANNIHILATION(240, 1200, "absolute_annihilation"),
        TEMPORAL_DOMINION(1, 1200, ""),
        THUNDERSTORM(com.bich.shenron.combat.ShenronPhase5Thunderstorm.CAST_TICKS,
                180, "thunderstorm"),
        PHASE5_MIRROR(36, 1450, "phase5_mirror"),
        METEOR_SHOWER(com.bich.shenron.combat.ShenronPhase5MeteorShower.CAST_TICKS,
                1450, "meteor_shower"),
        SHIELD_RESTORATION(24, 200, "shield_restoration"),
        RANDOM_TELEPORT(32, 100, "random_teleport"),
        ORBITAL_SHIELDS(40, 160, "orbital_shields"),
        TEMPORAL_DOMAIN(160, 1000, "temporal_domain"),
        WARDEN_SUMMON(40, 1200, "warden_summon"),
        ABYSS_SCYTHE(148, 240, "abyss_scythe"),
        CELESTIAL_ANNIHILATION(600, 12000, "celestial_annihilation"),
        ABSOLUTE_COMMAND(com.bich.shenron.combat.AbsoluteCommandRules.CAST_TICKS,
                com.bich.shenron.combat.AbsoluteCommandRules.COOLDOWN_TICKS, "absolute_command"),
        ABYSS_VORTEX(40, 1400, "abyss_vortex"),
        REALITY_INVERSION(40, 360, "reality_inversion");

        final int duration;
        final int cooldown;
        final String triggerName;

        Skill(int duration, int cooldown, String triggerName) {
            this.duration = duration;
            this.cooldown = cooldown;
            this.triggerName = triggerName;
        }
    }

    // =====================================
    // 2. DU LIEU AI
    // =====================================

    private static final DustParticleOptions SILVER_SKILL_DUST =
            new DustParticleOptions(
                    new Vector3f(0.78F, 0.84F, 0.92F),
                    1.5F
            );
    private static final DustParticleOptions TORNADO_CYAN_DUST =
            new DustParticleOptions(new Vector3f(0.31F, 0.82F, 0.94F), 1.3F);
    private static final DustParticleOptions VOID_TELEPORT_VIOLET_DUST =
            new DustParticleOptions(new Vector3f(0.65F, 0.37F, 0.97F), 1.15F);
    private static final DustParticleOptions NOVA_VIOLET_DUST =
            new DustParticleOptions(new Vector3f(0.48F, 0.16F, 0.85F), 1.25F);
    private static final DustParticleOptions NOVA_CYAN_DUST =
            new DustParticleOptions(new Vector3f(0.17F, 0.73F, 0.98F), 0.95F);
    private static final DustParticleOptions LASER_WARNING_DUST =
            new DustParticleOptions(new Vector3f(0.55F, 0.48F, 0.99F), 1.20F);
    private static final int LASER_WARNING_TICKS = 10;

    private static final class PendingLaser {
        private final Vec3 position;
        private final int impactTick;
        private final UUID threatenedTarget;
        private final int slot;

        private PendingLaser(Vec3 position, int impactTick, UUID threatenedTarget, int slot) {
            this.slot = slot;
            this.position = position;
            this.impactTick = impactTick;
            this.threatenedTarget = threatenedTarget;
        }
    }

    private final ShenronBossEntity boss;

    private boolean pendingCommandCast, activeCommandCast, coverageRecorded;
    private com.bich.shenron.combat.SkillCoverage castCoverage;
    private Skill pendingSkill;
    private Skill activeSkill;
    private static final String RAGE_ENGAGED = "ShenronRageEngaged";
    private static final String RAGE_CELESTIAL = "ShenronRageCelestialStarted";

    private LivingEntity target;

    private int remainingTicks;
    private int beamVisualCastId;
    private final ShenronPhase3SkillSystem.BeamVisual beamVisual = new ShenronPhase3SkillSystem.BeamVisual();
    private long mirrorVisualCast = Long.MIN_VALUE;
    private ShieldRestorationVisualPacket.Cast shieldRestorationVisual;
    private UUID areaCurseVisual;
    private int antiCheeseTicks;

    private Skill lastSkill;
    private final Deque<Skill> recentSkillHistory = new ArrayDeque<>();

    private int rangedSkillStreak;
    private int tacticalApproachUntilTick;
    private boolean pendingCounterattack;
    private boolean activeCounterattack;
    private boolean pendingAntiCheese;
    private boolean activeAntiCheese;
    private Skill queuedSynergySkill;
    private boolean activeSynergyFinisher;
    private boolean comboLanded;
    private boolean teleportLanded;
    private boolean phase1EscapeCast;
    private boolean phase2EscapeCast,pendingPhase2Finisher;
    private int nextPhase2ChoiceTick;
    private Vec3 phase2CastTargetPosition=Vec3.ZERO;
    private float phase2CommittedYaw;
    private boolean phase23AI(){return boss.usesTacticalController();}
    private boolean phase3AI(){return boss.usesBattlefieldTactics();}
    private double targetAngle(LivingEntity focus){
        return Math.abs(Mth.wrapDegrees((float)Math.toDegrees(Math.atan2(-(focus.getX()-boss.getX()),
                focus.getZ()-boss.getZ()))-boss.getYRot()));
    }
    private int castPhase;
    private long comboExpires;
    private UUID comboTarget;

    private boolean tacticalAI() {
        return ShenronTacticalRules.enabled(boss.getCombatPhase()) || boss.canUseFullPhase5Skills();
    }

    private int nextCrowdSampleTick;
    private int cachedNearbyEnemies = 1;
    private boolean cachedClearCastSpace = true;

    private ShenronTacticalRules.Situation situation(LivingEntity focus) {
        Vec3 delta = focus.position().subtract(boss.position());
        boolean sight = boss.hasLineOfSight(focus);
        Vec3 radial = delta.multiply(1, 0, 1).normalize();
        Vec3 velocity = sight ? focus.getDeltaMovement().subtract(boss.getDeltaMovement()) : Vec3.ZERO;
        var memory = boss.getCombatMemory();
        var motion = memory.observeMotion(focus.getUUID(), boss.tickCount, sight, velocity.dot(radial),
                Math.abs(velocity.x * radial.z - velocity.z * radial.x), velocity.y);
        if (boss.tickCount >= nextCrowdSampleTick) {
            nextCrowdSampleTick = boss.tickCount + 10;
            cachedNearbyEnemies = Math.min(8, boss.level().getEntitiesOfClass(
                LivingEntity.class, boss.getBoundingBox().inflate(12.0D, 6.0D, 12.0D),
                boss::isValidCombatTarget).size());
            cachedClearCastSpace = boss.level().noCollision(boss, boss.getBoundingBox().inflate(.35, 0, .35));
        }
        return new ShenronTacticalRules.Situation(delta.length(),
                delta.horizontalDistance(), delta.y, sight,
                boss.getHealth() / Math.max(1.0F, boss.getMaxHealth()),
                boss.getMaxShield() <= 0 ? 1 : boss.getShield() / boss.getMaxShield(),
                sight && focus.isBlocking(), sight && focus.getDeltaMovement().horizontalDistanceSqr() > 0.045D,
                sight && !focus.onGround() && Math.abs(delta.y) > 2.0D, cachedNearbyEnemies,
                memory.profile(focus.getUUID(), boss.tickCount), motion, sight ? targetAngle(focus) : 180,
                cachedClearCastSpace);
    }

    private void filterTacticalPool(List<Skill> skills, List<Integer> weights) {
        if (!tacticalAI()) return;
        var context = situation(boss.getTarget());
        for (int i = skills.size() - 1; i >= 0; i--) {
            if (!ShenronTacticalRules.suitable(skills.get(i).name(), context)
                    ||(phase3AI()&&!phase3Eligible(skills.get(i),context))
                    ||(phase23AI()&&!boss.getCombatBrain().eligible(skills.get(i).name(),context,
                        ShenronStunHandler.isStunned(boss.getTarget()),targetAngle(boss.getTarget()),boss.tickCount))) {
                String blockedSkill=skills.get(i).name();
                skills.remove(i);
                weights.remove(i);
                if(!boss.isShadowClone())boss.getSkillCoverage().blocked(blockedSkill,
                        "SPATIAL_OR_TACTICAL_GATE");
            }
        }
    }
    private boolean phase3Eligible(Skill skill,ShenronTacticalRules.Situation context){
        if(boss.usesPhase5Tactics()&&com.bich.shenron.combat.ShenronPhase5Mirror.conflicts(boss,skill.name()))return false;
        if(!boss.phase3GroupReady())return false;
        LivingEntity focus=boss.getTarget();
        if(skill==Skill.REFLECT_SHIELD&&(focus==null
                ||!boss.getCombatMemory().rangedPressure(focus.getUUID(),boss.tickCount)))return false;
        if(skill==Skill.ABSORPTION_PUNISH&&!targetHasAbsorption(focus))return false;
        if(!boss.isPhase5Mirror()&&(boss.isPhase3Clone()||boss.usesPhase5Tactics()&&boss.isShadowClone())){
            boolean allowed=boss.isPhase5()?com.bich.shenron.combat.ShenronPhase5Rules.cloneOffense(skill.name()):switch(skill){
                case INHERITED_SLASH,VOID_TELEPORT,SKY_LASERS,RADIAL_SLASH,
                     PHASE3_BEAM,ABSORPTION_PUNISH,REFLECT_SHIELD,TORNADO_FIELD,BLACK_HOLE -> true;
                case AIR_SLASH_BARRAGE -> true;
                default -> false;
            };
            if(!allowed)return false;
        }
        return ShenronPhase3SkillSystem.tacticalCapacity(boss,skill.name())
                &&(!ShenronPhase3SkillSystem.needsEscape(skill.name())
                    ||ShenronPhase3SkillSystem.prepareEscape(boss,boss.getTarget(),false)!=null);
    }

    /** End-of-encounter reset; ordinary Goal.stop() must retain observations. */
    public static void resetTactics(ShenronBossEntity boss) {
        var reference = ACTIVE_GOALS.get(boss);
        var goal = reference == null ? null : reference.get();
        if (goal == null) return;
        goal.recentSkillHistory.clear();

        goal.lastSkill = null;
        goal.antiCheeseTicks = goal.rangedSkillStreak = goal.tacticalApproachUntilTick = 0;
        goal.pendingCounterattack = goal.pendingAntiCheese = false;
        goal.queuedSynergySkill = null;
        goal.comboTarget = null;
        goal.comboLanded = goal.teleportLanded = false;
        goal.nextPhase2ChoiceTick=0;goal.pendingPhase2Finisher=false;
    }

    private final Vec3[] meteorPositions = new Vec3[3];
    private long meteorCast;
    private int lasersRemaining;
    private int lasersFired;
    private int nextLaserTick;
    private long skyLaserCast;
    private final List<PendingLaser> pendingLasers = new ArrayList<>();
    private VoidCelestialJudgment judgment;
    private boolean swordInterrupted;
    private Vec3 giantSwordLockedDirection = Vec3.ZERO;
    private ShenronGiantSwordEntity summonedGiantSword;
    private boolean giantArrowInterrupted;
    private boolean activeWasPhase3;
    private LivingEntity grabbedVictim;
    private Vec3 grabThrowDirection = Vec3.ZERO;
    private boolean grabbed;
    private float grabLockedYaw;

    public ShenronPhase2CombatGoal(ShenronBossEntity boss) {
        this.boss = boss;
        ACTIVE_GOALS.put(boss, new java.lang.ref.WeakReference<>(this));

        // Trong luc thi trien, chiem quyen
        // di chuyen va nhin muc tieu
        this.setFlags(EnumSet.of(
                Goal.Flag.MOVE,
                Goal.Flag.LOOK
        ));
    }

    /** Immediate, idempotent interruption for Rage, phase changes and death. */
    public static void abortForBoss(ShenronBossEntity boss) {
        FORCED_SKILL_REQUESTS.remove(boss);
        var reference = ACTIVE_GOALS.get(boss);
        ShenronPhase2CombatGoal goal = reference == null ? null : reference.get();
        if (goal != null) goal.stop();
        ACTIVE_SKILLS.remove(boss);
    }
    public static void confirmedPhase5Hit(ShenronBossEntity boss,String skill,LivingEntity victim){
        if(boss.usesPhase5Tactics()) confirmedTacticalHit(boss,skill,victim);
    }

    public static void confirmedTacticalHit(ShenronBossEntity boss,String skill,LivingEntity victim){
        if(boss.level().isClientSide()||!boss.usesTacticalController())return;
        if(boss.usesPhase5Tactics())boss.getPhase5Brain().confirmedHit(skill);
        var ref=ACTIVE_GOALS.get(boss);var goal=ref==null?null:ref.get();
        if(goal!=null&&goal.activeSkill!=null&&goal.activeSkill.name().equals(skill)&&goal.target==victim)goal.comboLanded=true;
    }

    public static ShenronPhase2CombatGoal commandGoal(ShenronBossEntity boss) {
        var reference = ACTIVE_GOALS.get(boss);
        var goal = reference == null ? null : reference.get();
        return goal == null ? new ShenronPhase2CombatGoal(boss) : goal;
    }

    /** Offensive casts survive; passive/time-lock channels must not waste the last stand. */
    public static void abortSpecialForBoss(ShenronBossEntity boss) {
        Skill queued = FORCED_SKILL_REQUESTS.get(boss);
        if (queued != null && ragePassive(queued))
            FORCED_SKILL_REQUESTS.remove(boss);
        Skill active = ACTIVE_SKILLS.get(boss);
        if (active != null && ragePassive(active))
            abortForBoss(boss);
    }

    private static boolean ragePassive(Skill skill) {
        return com.bich.shenron.combat.RealityRules.special(skill.name())
                || com.bich.shenron.combat.ShenronPhase5Rules.defense(skill.name())
                || skill==Skill.INHERITED_HEAL || skill==Skill.TEMPORAL_DOMAIN || skill==Skill.TEMPORAL_DOMINION;
    }

    public boolean beginCommandTest(String name, LivingEntity focus) {
        if (!com.bich.shenron.command.ForceSkillTest.active(boss)) return false;
        Skill requested;
        try { requested = Skill.valueOf(name.toUpperCase(java.util.Locale.ROOT)); }
        catch (IllegalArgumentException invalid) { return false; }
        target = focus;
        castPhase = boss.getCombatPhase();
        queuedSynergySkill = null;
        activateSkill(requested, false);
        if (requested == Skill.CELESTIAL_ANNIHILATION)
            return com.bich.shenron.combat.CelestialAnnihilation.scene(boss) != null;
        if (requested == Skill.TEMPORAL_DOMINION)
            return com.bich.shenron.temporal.TemporalDominion.active(boss);
        return activeSkill == requested && remainingTicks > 0;
    }
    public boolean commandTestRunning() { return activeSkill != null && remainingTicks > 0; }

    public static boolean requestForcedSkill(ShenronBossEntity boss, String rawName) {
        if (boss != null && com.bich.shenron.command.ForceSkillTest.isRestorationSkill(rawName))
            return boss.restoration().begin(true);
        if (boss == null || rawName == null || boss.isRestorationLocked() || boss.level().isClientSide || !boss.isAlive()
                || boss.isAwakening() || boss.isPhase4() || boss.isUltimateCasting()
                || boss.isSpecialSkillCasting() || boss.isComboAttackActive()
                || !boss.isValidCombatTarget(boss.getTarget())
                || !boss.isPhase2GlobalSkillReady()) return false;
        Skill skill;
        try {
            String requested = rawName.trim();
            if (boss.isPhase5() && requested.matches("[0-9]{1,2}")) {
                String mapped = com.bich.shenron.combat.ShenronPhase5Rules
                        .commandForId(Integer.parseInt(requested));
                if (mapped == null) return false;
                requested = mapped;
            }
            skill = Skill.valueOf(requested.replace('-', '_')
                    .toUpperCase(java.util.Locale.ROOT));
        } catch (IllegalArgumentException exception) {
            return false;
        }
        if (boss.isPhase5() && com.bich.shenron.combat.ShenronPhase5Rules.skillWeight(skill.name()) == 0
                && skill != Skill.VOID_TELEPORT) return false;
        if (boss.isPhase5() && com.bich.shenron.combat.ShenronPhase5Mirror.conflicts(boss, skill.name()))
            return false;
        if (skill == Skill.PHASE5_MIRROR
                && !com.bich.shenron.combat.ShenronPhase5Mirror.canSummon(boss)) return false;
        if (skill == Skill.METEOR_SHOWER
                && !com.bich.shenron.combat.ShenronPhase5MeteorShower.canStart(boss)) return false;
        if (skill == Skill.RANDOM_TELEPORT
                && !com.bich.shenron.combat.ShenronPhase5RandomTeleport.canCast(boss, boss.getTarget())) return false;
        if (skill == Skill.ORBITAL_SHIELDS
                && !com.bich.shenron.combat.ShenronOrbitalShields.canSummon(boss)) return false;
        if (skill == Skill.TEMPORAL_DOMAIN
                && !com.bich.shenron.temporal.TemporalDomain.canStart(boss)) return false;
        if (boss.isFinalRage() && com.bich.shenron.combat.RealityRules.special(skill.name())) return false;
        if (skill == Skill.REALITY_INVERSION && !com.bich.shenron.combat.RealityInversion.canStart(boss)) return false;
        if (skill == Skill.ABYSS_VORTEX && !com.bich.shenron.combat.ShenronAbyssVortex.canSummon(boss)) return false;
        if (skill == Skill.ABSOLUTE_COMMAND && !com.bich.shenron.combat.ShenronAbsoluteCommand.canStart(boss)) return false;
        if (skill == Skill.CELESTIAL_ANNIHILATION && !com.bich.shenron.combat.CelestialAnnihilation.canStart(boss)) return false;
        if (skill == Skill.ABYSS_SCYTHE && !boss.canUseFullPhase5Skills()) return false;
        if (skill == Skill.WARDEN_SUMMON && !boss.canUseFullPhase5Skills()) return false;
        if (skill == Skill.SHIELD_RESTORATION && !boss.canCastPhase5ShieldRestoration()) return false;
        if (skill == Skill.INJURY_PUNCH && !boss.canUseFullPhase5Skills()) return false;
        if (skill == Skill.LINDVER_SHADOW && (!boss.canUseFullPhase5Skills()
                || !com.bich.shenron.combat.ShenronPhase5LindverShadow.canSummon(boss))) return false;
        if (skill == Skill.LINDVER_SHADOW_ULTIMATE && (!boss.canUseFullPhase5Skills()
                || !com.bich.shenron.combat.ShenronPhase5LindverUltimateShadow.canSummon(boss))) return false;
        if (skill == Skill.GIANT_SHADOW && (!boss.canUseFullPhase5Skills()
                || !com.bich.shenron.combat.ShenronPhase5GiantShadow.canSummon(boss))) return false;
        if (skill == Skill.ABSOLUTE_ANNIHILATION
                && !com.bich.shenron.combat.ShenronPhase5AbsoluteAnnihilation.canStart(boss)) return false;
        if (skill == Skill.TEMPORAL_DOMINION
                && !com.bich.shenron.temporal.TemporalDominion.canStart(boss)) return false;
        int phase = boss.getCombatPhase();
        boolean phaseAllowed = boss.isPhase1() ? skill == Skill.VOID_TELEPORT
                : phase == 2 ? switch (skill) {
                    case THROAT_GRAB, PHASE3_CLONES, TORNADO_FIELD, BLACK_HOLE,
                         AIR_SLASH_BARRAGE, GIANT_ARROW, RADIAL_SLASH, REFLECT_SHIELD,
                         PHASE3_BEAM, ABSORPTION_PUNISH, VOID_ORB, INJURY_PUNCH,
                         LINDVER_SHADOW, GIANT_SHADOW, LINDVER_SHADOW_ULTIMATE,
                         ABSOLUTE_ANNIHILATION, TEMPORAL_DOMINION, THUNDERSTORM,
                         PHASE5_MIRROR, METEOR_SHOWER, SHIELD_RESTORATION, RANDOM_TELEPORT, ORBITAL_SHIELDS, TEMPORAL_DOMAIN, WARDEN_SUMMON, ABYSS_SCYTHE, CELESTIAL_ANNIHILATION, ABSOLUTE_COMMAND, ABYSS_VORTEX, REALITY_INVERSION -> false;
                    default -> true;
                }
                : phase >= 3 && skill != Skill.SHADOW_CLONES;
        if (!phaseAllowed || !boss.isPhase2SkillReady(skill.ordinal())) return false;
        FORCED_SKILL_REQUESTS.put(boss, skill);
        return true;
    }

    public static int activeCastAge(ShenronBossEntity boss, String skill) {
        var goal = commandGoal(boss);
        return goal == null || goal.activeSkill == null || !goal.activeSkill.name().equals(skill)
                ? -1 : goal.activeSkill.duration - goal.remainingTicks;
    }

    public static boolean hasQueuedForcedSkill(ShenronBossEntity boss) {
        return FORCED_SKILL_REQUESTS.containsKey(boss);
    }

    public static String getActiveSkillName(ShenronBossEntity boss) {
        if (boss.isRestoring()) return Skill.INHERITED_HEAL.name();
        Skill active = ACTIVE_SKILLS.get(boss);
        if (active != null) return active.name();
        Skill queued = FORCED_SKILL_REQUESTS.get(boss);
        return queued == null ? "IDLE" : "QUEUED_" + queued.name();
    }

    // =====================================
    // 3. KIEM TRA CO THE DUNG SKILL KHONG
    // =====================================

    @Override
    public boolean canUse() {
        if (boss.isRestorationLocked()) return false;
        if (com.bich.shenron.command.ForceSkillTest.active(boss)) return false;
        if (com.bich.shenron.combat.ShenronScythe.active(boss)) return false;
        pendingCommandCast=false;
        pendingPhase2Finisher=false;
        if (tacticalAI()) {
            pendingSkill = null;
            pendingCounterattack = pendingAntiCheese = false;
        }

        if (!boss.isAlive()
                || (!boss.isPhase1() && !boss.isPhase2())
                || boss.isAwakening()
                || (!boss.isFinalRage() && ShenronStunHandler.isStunned(boss))
                || boss.isUltimateCasting()) {
            return false;
        }

        LivingEntity currentTarget = boss.getTarget();
        if (boss.isFinalRage()) {
            pendingSkill = chooseRageUltimate(currentTarget);
            if (pendingSkill != null) return true;
            if (boss.getFinalRageTicks() <= com.bich.shenron.combat.RealityRules.RAGE_CELESTIAL_LATEST
                    || com.bich.shenron.combat.CelestialAnnihilation.casting(boss)) return false;
        }
        if (boss.isComboAttackActive()) return false;

        if (!boss.isValidCombatTarget(currentTarget)) {
            return false;
        }
        prepareSpatialOpportunity(currentTarget);
        if(phase23AI()&&boss.getCombatBrain().opportunity.positioning()&&!boss.hasCounterattackRequest()
                &&!phase5UltimateOpening()
                &&boss.getCombatBrain().opportunity.waitForMovement(boss.distanceTo(currentTarget),
                    currentTarget.getY()-boss.getY(),boss.tickCount))return false;

        Skill forced = FORCED_SKILL_REQUESTS.remove(boss);
        if (forced != null) {
            if (!boss.isPhase2GlobalSkillReady() || !isReady(forced)) return false;
            pendingCommandCast=true;
            pendingSkill = forced;
            return true;
        }

        if(boss.isPhase1()){
            if(!boss.wantsPhase1Teleport()||boss.distanceTo(currentTarget)>com.bich.shenron.entity.ai.ShenronPhase1TacticalRules.TELEPORT_RANGE
                    ||!boss.isPhase2GlobalSkillReady()||!isReady(Skill.VOID_TELEPORT))return false;
            pendingSkill=Skill.VOID_TELEPORT;
            if(!boss.isShadowClone())boss.getSkillCoverage().offered(pendingSkill.name());
            return true;
        }

        if(phase23AI()){
            if(!boss.getCombatBrain().ready(boss.tickCount)||boss.tickCount<nextPhase2ChoiceTick)return false;
            if(phase3AI()&&!boss.phase3GroupReady())return false;
            nextPhase2ChoiceTick=boss.tickCount+ShenronTacticalRules.Phase2.SAMPLE_TICKS;
        }

        if (boss.canUsePhase5Offense()) {
            if(!boss.isPhase2GlobalSkillReady())return false;
            pendingSkill = choosePhaseFiveSkill(currentTarget);
            return pendingSkill != null;
        }

        double distance = boss.distanceTo(currentTarget);
        double heightDifference = currentTarget.getY() - boss.getY();
        boolean hasLineOfSight = boss.hasLineOfSight(currentTarget);
        boolean suspectedCheese = heightDifference > 3.5D || !hasLineOfSight;

        // Phai duy tri vi tri an toan mot luc moi bi xem la cheese. Khi quay
        // lai giao chien binh thuong, bo dem giam nhanh de khong phat nham.
        antiCheeseTicks = boss.isPhase2()
                ? (suspectedCheese
                ? Math.min(antiCheeseTicks + 1, 100)
                : Math.max(0, antiCheeseTicks - 3))
                : 0;

        boolean counterOpening=boss.isPhase2()
                && (!boss.isShadowClone() || boss.isPhase3Clone())
                &&(!phase3AI()||!boss.isShadowClone())
                &&boss.hasCounterattackRequest()&&isReady(Skill.COUNTER_BURST)
                &&(!tacticalAI()||(distance<=6.5D&&Math.abs(heightDifference)<=3.5D));
        // Preserve its independent reaction channel. On ordinary decision turns it competes
        // in the director, so sustained incoming hits cannot bypass diversity forever.
        if(counterOpening&&(!tacticalAI()||!boss.isPhase2GlobalSkillReady())){
                pendingSkill = Skill.COUNTER_BURST;
                if(!boss.isShadowClone())boss.getSkillCoverage().offered(pendingSkill.name());
                pendingCounterattack = true;
                return true;
        }

        // Anti-cheese khong pha block: danh dau vi tri nguoi choi bang meteor.
        // Vi skill co canh bao, nguoi choi van co cua so de ne.
        if (boss.isPhase2()
                && (!boss.isShadowClone() || boss.isPhase3Clone())
                && antiCheeseTicks >= 35
                &&(!phase3AI()||!boss.isShadowClone())
                && (!tacticalAI() || distance <= 32.0D)
                && boss.isPhase2AntiCheeseReady()
                && isReady(Skill.DARK_METEOR)) {
            pendingSkill = Skill.DARK_METEOR;
            if(!boss.isShadowClone())boss.getSkillCoverage().offered(pendingSkill.name());
            pendingAntiCheese = true;
            antiCheeseTicks = 0;
            return true;
        }

        if (!boss.isPhase2GlobalSkillReady()) {
            return false;
        }

        if (tacticalAI() && boss.hasTacticalSlashRequest()) return false;

        // Give the melee/pursuit brain a short opportunity to close distance
        // after multiple ranged spells. Emergency reactions above still work.
        if (boss.tickCount < tacticalApproachUntilTick
                && distance > 9.5D && hasLineOfSight
                &&(!phase23AI()||boss.isShadowClone()&&!boss.isPhase5Mirror())) return false;
        if (boss.isPhase3Clone() && !isCloneGroupSkillReady()) return false;

        List<Skill> available = new ArrayList<>();
        List<Integer> weights = new ArrayList<>();
        if(counterOpening){available.add(Skill.COUNTER_BURST);weights.add(200);}

        // Phase 2 inherits the exact phase-one slash/heal, with new AI scores.
        if (boss.isPhase2() && distance <= 28.0D && hasLineOfSight
                && isReady(Skill.INHERITED_SLASH)) {
            available.add(Skill.INHERITED_SLASH);
            weights.add(boss.hasAdvancedCombatSkills() ? 3000 : INHERITED_SLASH_BASE_WEIGHT);
        }
        if (boss.isPhase2() && !boss.isPhase3Clone()
                && boss.canCastInheritedPhase2Heal()
                && isReady(Skill.INHERITED_HEAL)) {
            available.add(Skill.INHERITED_HEAL);
            weights.add(boss.hasAdvancedCombatSkills() ? 20
                    : boss.isPhase2() ? 12 : INHERITED_HEAL_BASE_WEIGHT);
        }

        // Old Phase-2 shadows keep their original restricted moveset.
        // Phase-3 copies may use the offensive skill pool below (no healing).
        if (boss.isShadowClone() && !boss.isPhase3Clone()) {
            filterTacticalPool(available,weights);
            if (available.isEmpty()) return false;
            pendingSkill = selectTacticalSkill(available, weights);
            return true;
        }

        if (boss.isPhase2() && (!boss.isShadowClone() || boss.isPhase3Clone())
                && distance <= 32.0D && isReady(Skill.SKY_LASERS)) {
            available.add(Skill.SKY_LASERS);
            weights.add(boss.hasAdvancedCombatSkills() ? 600 : 200);
        }
        if (boss.getCombatPhase() == 2 && !boss.isShadowClone()
                && distance <= 32.0D && isReady(Skill.SHADOW_CLONES)) {
            // Cap the total number of shadows owned by this boss at two.
            if (countLivingClones() < 2) {
                available.add(Skill.SHADOW_CLONES);
                weights.add(100);
            }
        }
        if (boss.isPhase2() && hasEnergyForHeavyAttack()
                && boss.getShield() >= boss.getMaxShield() * 0.45F
                && distance <= 24.0D
                && isReady(Skill.GIANT_SWORD)) {
            available.add(Skill.GIANT_SWORD);
            weights.add(boss.hasAdvancedCombatSkills() ? 100 : 80);
        }
        if (boss.isPhase2() && (!boss.isShadowClone() || boss.isPhase3Clone())
                && distance <= 30.0D && isReady(Skill.AREA_CURSE)) {
            available.add(Skill.AREA_CURSE);
            weights.add(boss.hasAdvancedCombatSkills() ? 300 : 220);
        }

        // Phase 3 adds Throat Grab but retains every inherited Phase 1/2 skill.
        if (boss.hasAdvancedCombatSkills() && (!boss.isShadowClone() || boss.isPhase3Clone())
                && distance <= 28.0D && isReady(Skill.THROAT_GRAB)) {
            available.add(Skill.THROAT_GRAB);
            weights.add(540);
        }
        if (boss.hasAdvancedCombatSkills() && !boss.isShadowClone()
                && isReady(Skill.PHASE3_CLONES) && countLivingPhase3Clones() < 4) {
            available.add(Skill.PHASE3_CLONES);
            weights.add(500);
        }
        if (boss.hasAdvancedCombatSkills() && distance <= 36.0D
                && ShenronPhase3SkillSystem.canSpawnCloneTornadoField(boss)
                && isReady(Skill.TORNADO_FIELD)) {
            available.add(Skill.TORNADO_FIELD);
            weights.add(300);
        }
        if (boss.hasAdvancedCombatSkills() && distance <= 36.0D
                && ShenronPhase3SkillSystem.canSpawnCloneBlackHole(boss)
                && isReady(Skill.BLACK_HOLE)) {
            available.add(Skill.BLACK_HOLE);
            weights.add(120);
        }
        if (boss.hasAdvancedCombatSkills() && hasLineOfSight && distance <= 42.0D
                && isReady(Skill.AIR_SLASH_BARRAGE)) {
            available.add(Skill.AIR_SLASH_BARRAGE);
            weights.add(600);
        }
        if (boss.hasAdvancedCombatSkills() && hasEnergyForHeavyAttack()
                && boss.getShield() >= boss.getMaxShield() * 0.45F
                && hasLineOfSight
                && distance <= 48.0D && isReady(Skill.GIANT_ARROW)) {
            available.add(Skill.GIANT_ARROW);
            weights.add(550);
        }
        if (boss.hasAdvancedCombatSkills() && distance <= 18.0D && isReady(Skill.RADIAL_SLASH)) {
            available.add(Skill.RADIAL_SLASH);
            weights.add(660);
        }
        if (boss.hasAdvancedCombatSkills() && isReady(Skill.REFLECT_SHIELD)) {
            available.add(Skill.REFLECT_SHIELD);
            weights.add(700);
        }
        if (boss.hasAdvancedCombatSkills() && hasLineOfSight && distance <= 36.0D
                && isReady(Skill.PHASE3_BEAM)) {
            available.add(Skill.PHASE3_BEAM);
            weights.add(100);
        }
        if (boss.hasAdvancedCombatSkills() && targetHasAbsorption(currentTarget)
                && isReady(Skill.ABSORPTION_PUNISH)) {
            available.add(Skill.ABSORPTION_PUNISH);
            weights.add(440);
        }
        if (boss.hasAdvancedCombatSkills() && hasLineOfSight && distance <= 28.0D
                && isReady(Skill.VOID_ORB)) {
            available.add(Skill.VOID_ORB);
            weights.add(500);
        }

        double teleportMinimumDistance = boss.isPhase1()
                ? (hasLineOfSight ? 8.0D : 4.0D) : 3.5D;
        if(phase23AI()&&boss.getCombatBrain().strategy()==ShenronTacticalRules.Strategy.RECOVER)
            teleportMinimumDistance=0;
        if (distance >= teleportMinimumDistance && distance <= 24.0D
                && isReady(Skill.VOID_TELEPORT)) {
            available.add(Skill.VOID_TELEPORT);
            weights.add(distance >= 9.0D || !hasLineOfSight ? 145 : 95);
        }

        // Phase 1 only gets teleport; Phase 2 unlocks these tactical attacks,
        // and Phase 3 inherits them without requiring a separate implementation.
        if (boss.isPhase2() && hasLineOfSight && distance <= 6.0D
                && isReady(Skill.ABYSS_NOVA)) {
            available.add(Skill.ABYSS_NOVA);
            weights.add(distance <= 3.5D ? 100 : 45);
        }

        if (boss.isPhase2() && hasLineOfSight
                && distance >= 3.0D && distance <= 12.0D
                && isReady(Skill.VOID_GRASP)) {
            available.add(Skill.VOID_GRASP);
            int graspWeight = distance >= 5.0D ? 90 : 40;
            if (currentTarget.getDeltaMovement().horizontalDistanceSqr() > 0.045D) {
                graspWeight += 45;
            }
            if (currentTarget instanceof Player player && player.isBlocking()) {
                graspWeight += 35;
            }
            weights.add(graspWeight);
        }

        if (boss.isPhase2() && (hasLineOfSight||phase23AI()) && distance <= (phase23AI()?32D:20D)
                && isReady(Skill.DARK_METEOR)) {
            available.add(Skill.DARK_METEOR);
            int meteorWeight = distance >= 10.0D ? 105 : 35;
            if (heightDifference > 2.0D) {
                meteorWeight += 80;
            }
            weights.add(meteorWeight);
        }

        filterTacticalPool(available, weights);
        if (available.isEmpty()) {
            return false;
        }

        pendingSkill = selectTacticalSkill(available, weights);
        pendingCounterattack=pendingSkill==Skill.COUNTER_BURST;
        pendingPhase2Finisher=phase23AI()&&pendingSkill==Skill.ABYSS_NOVA&&boss.getCombatBrain().plannedNova();

        return pendingSkill!=null;
    }

    private Skill chooseRageUltimate(LivingEntity focus) {
        if (boss.isShadowClone() || !com.bich.shenron.world.altar.AltarEncounter.affects(boss, boss)) return null;
        int age = boss.getFinalRageTicks();
        var data = boss.getPersistentData();
        boolean hasTarget = boss.isValidCombatTarget(focus);
        if (hasTarget) data.putBoolean(RAGE_ENGAGED, true);
        if (!data.getBoolean(RAGE_ENGAGED)) return null;
        if (com.bich.shenron.combat.CelestialAnnihilation.casting(boss)) data.putBoolean(RAGE_CELESTIAL, true);
        if (hasTarget && boss.distanceTo(focus) <= 36 && boss.hasLineOfSight(focus)
                && com.bich.shenron.combat.RealityRules.rageLindverWindow(age)
                && com.bich.shenron.combat.ShenronPhase5LindverUltimateShadow.canSummon(boss))
            return Skill.LINDVER_SHADOW_ULTIMATE;
        if (com.bich.shenron.combat.RealityRules.rageAbsoluteWindow(age,
                com.bich.shenron.combat.ShenronPhase5AbsoluteAnnihilation.remainingCharge(boss))
                && com.bich.shenron.combat.ShenronPhase5AbsoluteAnnihilation.canStart(boss))
            return Skill.ABSOLUTE_ANNIHILATION;
        if (age >= com.bich.shenron.combat.RealityRules.RAGE_CELESTIAL_EARLIEST && !data.getBoolean(RAGE_CELESTIAL)
                && !com.bich.shenron.combat.ShenronPhase5AbsoluteAnnihilation.active(boss)
                && com.bich.shenron.combat.CelestialAnnihilation.canStart(boss)) return Skill.CELESTIAL_ANNIHILATION;
        return null;
    }

    private boolean rageUltimate(Skill skill) {
        return skill != null && boss.isFinalRage() && !com.bich.shenron.command.ForceSkillTest.active(boss)
                && com.bich.shenron.combat.ShenronPhase5Rules.ultimate(skill.name());
    }

    /** Exact numbered inheritance: no old Phase-2 shadow summon (skill 4). */
    private Skill choosePhaseFiveSkill(LivingEntity focus) {
        if (!boss.isValidCombatTarget(focus)) return null;
        List<Skill> skills = new ArrayList<>();
        List<Integer> weights = new ArrayList<>();
        double distance = boss.distanceTo(focus);
        boolean sight = boss.hasLineOfSight(focus);
        for (Skill skill : Skill.values()) {
            if (rageUltimate(skill)) continue;
            if(boss.isPhase3Clone()&&!com.bich.shenron.combat.ShenronPhase5Rules.cloneOffense(skill.name()))continue;
            int points = com.bich.shenron.combat.ShenronPhase5Rules.skillWeight(skill.name());
            if(points==0)continue;
            if(boss.usesPhase5Tactics()&&!boss.isShadowClone()&&reservingConflictWindow(skill)){
                boss.getSkillCoverage().blocked(skill.name(),"PREPARING_LEGAL_RESOURCE_WINDOW");continue;
            }
            String blocked=boss.isFinalRage()&&com.bich.shenron.combat.RealityRules.special(skill.name())?"FINAL_RAGE"
                    :!isReady(skill)?"COOLDOWN"
                    :com.bich.shenron.combat.ShenronPhase5Mirror.conflicts(boss,skill.name())?"ACTIVE_LEASE_CONFLICT":"";
            if(!blocked.isEmpty()){
                if(!boss.isShadowClone())boss.getSkillCoverage().blocked(skill.name(),blocked);
                continue;
            }
            boolean eligible = switch (skill) {
                case INHERITED_SLASH -> sight && distance <= 28.0D;
                case INHERITED_HEAL -> !boss.isFinalRage() && boss.canCastInheritedPhase2Heal();
                case SHIELD_RESTORATION -> boss.canCastPhase5ShieldRestoration();
                case ORBITAL_SHIELDS -> com.bich.shenron.combat.ShenronOrbitalShields.canSummon(boss);
                case TEMPORAL_DOMAIN -> com.bich.shenron.temporal.TemporalDomain.canStart(boss);
                case WARDEN_SUMMON -> com.bich.shenron.combat.ShenronWardenSummon.canSummon(boss);
                case ABYSS_SCYTHE -> distance <= 30 && sight;
                case REALITY_INVERSION -> com.bich.shenron.combat.RealityInversion.canStart(boss);
                case ABYSS_VORTEX -> com.bich.shenron.combat.ShenronAbyssVortex.canSummon(boss);
                case ABSOLUTE_COMMAND -> com.bich.shenron.combat.ShenronAbsoluteCommand.canStart(boss);
                case CELESTIAL_ANNIHILATION -> com.bich.shenron.combat.CelestialAnnihilation.canStart(boss);
                case RANDOM_TELEPORT -> com.bich.shenron.combat.ShenronPhase5RandomTeleport.canCast(boss, focus);
                case SKY_LASERS -> distance <= 32.0D;
                case GIANT_SWORD -> boss.getShield() >= boss.getMaxShield() * 0.45F && distance <= 24.0D;
                case AREA_CURSE -> distance <= 30.0D;
                case THROAT_GRAB -> distance <= 28.0D;
                case PHASE3_CLONES -> countLivingPhase3Clones() == 0;
                case TORNADO_FIELD -> distance <= 36.0D
                        && ShenronPhase3SkillSystem.canSpawnCloneTornadoField(boss);
                case BLACK_HOLE -> distance <= 36.0D
                        && ShenronPhase3SkillSystem.canSpawnCloneBlackHole(boss);
                case AIR_SLASH_BARRAGE -> sight && distance <= 42.0D;
                case GIANT_ARROW -> boss.getShield() >= boss.getMaxShield() * 0.45F
                        && sight && distance <= 48.0D;
                case RADIAL_SLASH -> distance <= 18.0D;
                case REFLECT_SHIELD -> true;
                case PHASE3_BEAM -> sight && distance <= 36.0D;
                case ABSORPTION_PUNISH -> targetHasAbsorption(focus);
                case INJURY_PUNCH -> boss.canUseFullPhase5Skills() && sight
                        && distance <= com.bich.shenron.combat.ShenronInjuryRules.PULL_RADIUS;
                case LINDVER_SHADOW -> boss.canUseFullPhase5Skills() && sight
                        && distance <= 32.0D
                        && com.bich.shenron.combat.ShenronPhase5LindverShadow.canSummon(boss);
                case LINDVER_SHADOW_ULTIMATE -> boss.canUseFullPhase5Skills() && sight && distance <= 36.0D
                        && com.bich.shenron.combat.ShenronPhase5LindverUltimateShadow.canSummon(boss);
                case GIANT_SHADOW -> boss.canUseFullPhase5Skills() && sight && distance <= 64.0D
                        && com.bich.shenron.combat.ShenronPhase5GiantShadow.canSummon(boss);
                case ABSOLUTE_ANNIHILATION ->
                        com.bich.shenron.combat.ShenronPhase5AbsoluteAnnihilation.canStart(boss);
                case TEMPORAL_DOMINION -> com.bich.shenron.temporal.TemporalDominion.canStart(boss);
                case THUNDERSTORM -> sight && distance <= 36.0D;
                case METEOR_SHOWER -> com.bich.shenron.combat.ShenronPhase5MeteorShower.canStart(boss);
                case PHASE5_MIRROR -> com.bich.shenron.combat.ShenronPhase5Mirror.canSummon(boss);
                case VOID_ORB -> sight && distance <= 28.0D;
                default -> false;
            };
            if (eligible) { skills.add(skill); weights.add(points); }
            else if(!boss.isShadowClone())boss.getSkillCoverage().blocked(skill.name(),switch(skill){
                case ABSORPTION_PUNISH -> "CONDITIONAL_TARGET_ABSORPTION";
                case ABSOLUTE_COMMAND -> "CONDITIONAL_ONLINE_SUBJECT_HP_OR_PENDING_ORDER";
                case ABSOLUTE_ANNIHILATION -> "HP_BELOW_HALF_OR_NATIVE_CHANNEL";
                case CELESTIAL_ANNIHILATION -> "HP_BELOW_TENTH_OR_NATIVE_CINEMATIC";
                case INHERITED_HEAL -> "MISSING_HP_OR_SAFE_HEAL_RANGE";
                case SHIELD_RESTORATION -> "SHIELD_RESOURCE_OR_NATIVE_RESTORE_GATE";
                case GIANT_SWORD,GIANT_ARROW -> "SHIELD_45_PERCENT_OR_RANGE";
                case PHASE3_CLONES,LINDVER_SHADOW,GIANT_SHADOW,LINDVER_SHADOW_ULTIMATE,WARDEN_SUMMON,
                        ORBITAL_SHIELDS,PHASE5_MIRROR -> "SUMMON_ACTIVE_OR_NATIVE_LEASE";
                default -> "NATIVE_RESOURCE_POSITION_OR_EFFECT_GATE";
            });
        }
        filterTacticalPool(skills, weights);
        // Slash is the always-ready connector; blink only when no attack can reach.
        if (skills.isEmpty()) return isReady(Skill.VOID_TELEPORT)
                && distance >= 3.5D && distance <= 24.0D
                && !com.bich.shenron.combat.ShenronPhase5Mirror.conflicts(
                        boss, Skill.VOID_TELEPORT.name()) ? Skill.VOID_TELEPORT : null;
        return selectTacticalSkill(skills, weights);
    }

    private boolean rageCanFinish(Skill skill) {
        int duration=skill.duration;
        int tail=skill==Skill.ABSOLUTE_ANNIHILATION?com.bich.shenron.combat.ShenronPhase5AbsoluteAnnihilation.WAVE_TICKS:2;
        return com.bich.shenron.combat.RealityRules.rageWindow(boss.getFinalRageTicks(),duration,
                com.bich.shenron.combat.RealityRules.ragePlayback(skill.name()),tail);
    }

    private Skill selectTacticalSkill(List<Skill> skills, List<Integer> weights) {
        if (boss.isFinalRage() && !com.bich.shenron.command.ForceSkillTest.active(boss)) {
            // Prefer powerful casts through utility, while keeping counters and
            // combo connectors available instead of looping one longest Ultimate.
            for (int i=skills.size()-1;i>=0;i--) if (!rageCanFinish(skills.get(i))) {
                skills.remove(i);weights.remove(i);
            }
            if (skills.isEmpty()) return null;
        }
        LivingEntity focus = boss.getTarget();
        ShenronTacticalRules.Situation context = tacticalAI() && focus != null ? situation(focus) : null;
        double distance = context != null ? context.distance() : focus == null ? 0 : boss.distanceTo(focus);
        boolean sight = context != null ? context.sight() : focus != null && boss.hasLineOfSight(focus);
        boolean evasive = context != null ? context.moving()
                : sight && focus.getDeltaMovement().horizontalDistanceSqr() > 0.045D;
        boolean targetBlocking = sight && focus.isBlocking();
        boolean targetAirborne = sight && !focus.onGround();
        double targetHealthRatio = sight ? focus.getHealth() / Math.max(1.0F, focus.getMaxHealth()) : 1;
        boolean lowShield = boss.getMaxShield() > 0.0F
                && boss.getShield() < boss.getMaxShield() * 0.30F;
        int totalWeight = 0;
        int bestWeight = Integer.MIN_VALUE;
        Skill bestSkill = skills.get(0);

        for (int i = 0; i < skills.size(); i++) {
            int weight = weights.get(i);
            if (boss.isFinalRage()) weight = Math.max(1, (int)Math.min(Integer.MAX_VALUE,
                    weight * (1D + .35D * com.bich.shenron.combat.RealityRules.ragePower(skills.get(i).name()))));

            if (boss.isPhase5()) {
                double utility = 1.0D;
                Skill candidate = skills.get(i);
                if (lastSkill == Skill.AREA_CURSE
                        && (candidate == Skill.BLACK_HOLE || candidate == Skill.AIR_SLASH_BARRAGE)) utility *= 1.35D;
                if (lastSkill == Skill.BLACK_HOLE
                        && (candidate == Skill.SKY_LASERS || candidate == Skill.GIANT_ARROW)) utility *= 1.35D;
                if (lastSkill == Skill.THROAT_GRAB
                        && (candidate == Skill.AIR_SLASH_BARRAGE || candidate == Skill.GIANT_ARROW)) utility *= 1.35D;
                if ((targetAirborne || lastSkill == Skill.TORNADO_FIELD)
                        && (candidate == Skill.PHASE3_BEAM || candidate == Skill.GIANT_ARROW)) utility *= 1.25D;
                if (candidate == Skill.RADIAL_SLASH && distance < 8.0D) utility *= 1.30D;
                if (candidate == Skill.INHERITED_HEAL
                        && boss.getHealth() < boss.getMaxHealth() * 0.50F) utility *= 2.0D;
                weight = Math.max(1, (int) Math.round(weight * utility));
            }

            // Raw "points" remain the designer's priorities; tactical modifiers
            // express when a skill is useful rather than guaranteeing a pick.
            if (!boss.isPhase5()) switch (skills.get(i)) {
                case SKY_LASERS -> {
                    if (evasive || distance > 13.0D || targetAirborne) weight += 95;
                    if (lowShield) weight += 45;
                }
                case SHADOW_CLONES -> {
                    if (lowShield || boss.getHealth() < boss.getMaxHealth() * 0.55F) weight += 115;
                }
                case AREA_CURSE -> {
                    if (distance < 13.0D) weight += 85;
                    if (targetBlocking) weight += 35;
                }
                case GIANT_SWORD -> {
                    if (distance <= 15.0D && !evasive) weight += 105;
                    if (targetHealthRatio <= 0.35D) weight += 45;
                }
                case THROAT_GRAB -> {
                    if (distance <= 10.0D || evasive) weight += 110;
                    if (targetBlocking) weight += 55;
                }
                case PHASE3_CLONES -> {
                    if (lowShield || boss.getHealth() < boss.getMaxHealth() * 0.60F) weight += 100;
                }
                case BLACK_HOLE -> {
                    if (evasive || targetAirborne) weight += 130;
                }
                case PHASE3_BEAM -> {
                    if (distance >= 13.0D && distance <= 32.0D) weight += 95;
                }
                case GIANT_ARROW, AIR_SLASH_BARRAGE -> {
                    if (distance > 16.0D) weight += 90;
                }
                case RADIAL_SLASH -> {
                    if (distance < 8.0D) weight += 120;
                }
                case ABSORPTION_PUNISH -> weight += 220;
                case VOID_TELEPORT -> {
                    if (distance > 12.0D || !sight) weight += 90;
                }
                case INHERITED_HEAL -> {
                    double missingHealth = 1.0D - boss.getHealth() / boss.getMaxHealth();
                    // Increase priority as missing health grows.
                    if (missingHealth >= 0.65D) weight = Math.max(weight, 3200);
                    else if (missingHealth >= 0.45D) weight = Math.max(weight, 2100);
                    else if (missingHealth >= 0.25D) weight = Math.max(weight, 950);
                    else weight = Math.max(weight, 260);
                    if (lowShield) weight += 80;
                }
                case VOID_GRASP -> {
                    if (evasive || targetBlocking) weight += 70;
                }
                case DARK_METEOR -> {
                    if (distance > 10.0D || targetAirborne) weight += 75;
                }
                case ABYSS_NOVA -> {
                    if (distance <= 4.0D) weight += 95;
                }
                case COUNTER_BURST -> {
                    weight += 200;
                }
                default -> { }
            }

            // Compress very large raw scores so the 3000-point slash is favored,
            // but does not drown out every other available Phase 3 skill.
            if (!boss.isPhase5())
                weight = 80 + (int) Math.round(14.0D * Math.sqrt(Math.max(1, weight)));

            // Phase 2 has fewer skills than Phase 3. Prevent inherited slash
            // from monopolizing its shorter available list.
            Skill candidate = skills.get(i);
            if (candidate == Skill.INHERITED_SLASH && !boss.hasAdvancedCombatSkills()) {
                weight = Math.max(1, (int) Math.round(weight * 0.80D));
            }

            if (context != null) {
                weight = Math.max(1, (int) Math.round(weight
                        * ShenronTacticalRules.utility(candidate.name(), context)));
            }
            if(phase23AI()&&context!=null)weight=Math.max(1,(int)Math.round(weight*
                    boss.getCombatBrain().weight(candidate.name(),context,boss.tickCount)));

            // Han che lap cung mot tuyet ky lien tuc.
            if (candidate == lastSkill && skills.size() > 1
                    && candidate != Skill.VOID_TELEPORT) {
                weight = Math.max(1, weight / 4);
            } else if (recentSkillHistory.contains(candidate) && skills.size() > 1) {
                weight = Math.max(1, (int) Math.round(weight * 0.60D));
            }

            // Small jitter prevents a perfectly scripted loop without replacing tactics.
            if (boss.isVoidRage()) {
                weight += 12 + boss.getRandom().nextInt(24);
            } else {
                weight += boss.getRandom().nextInt(18);
            }

            weight = Mth.clamp(weight, 1, 100_000);
            weights.set(i, weight);
            if (weight > bestWeight || (weight == bestWeight
                    && candidate.ordinal() < bestSkill.ordinal())) {
                bestWeight = weight;
                bestSkill = candidate;
            }
            totalWeight = Math.min(Integer.MAX_VALUE - weight, totalWeight) + weight;
        }

        // Combo utility still applies, but pending combos cannot suspend diversity accounting.
        if (!boss.isShadowClone()
                && !com.bich.shenron.command.ForceSkillTest.active(boss)) {
            String[] names=skills.stream().map(Skill::name).toArray(String[]::new);
            int[] scores=weights.stream().mapToInt(Integer::intValue).toArray();
            boolean[] rare=new boolean[names.length];
            for(int i=0;i<names.length;i++)rare[i]=switch(skills.get(i)){
                case INHERITED_HEAL, REFLECT_SHIELD, ABSORPTION_PUNISH, SHIELD_RESTORATION,
                     THROAT_GRAB, VOID_GRASP, ABYSS_NOVA, VOID_ORB,
                     LINDVER_SHADOW_ULTIMATE, ABSOLUTE_ANNIHILATION, CELESTIAL_ANNIHILATION -> true;
                default -> false;
            };
            String prepared=phase23AI()?(boss.getCombatBrain().next()!=null?boss.getCombatBrain().next()
                    :boss.getCombatBrain().opportunity.skill()):null;
            // A real low-HP ultimate opening has survival value beyond its designer's rarity points.
            // The pool has already checked cooldown, resources, cinematic and every active lease.
            if(boss.isPhase5()){
                if(skills.contains(Skill.CELESTIAL_ANNIHILATION))prepared=Skill.CELESTIAL_ANNIHILATION.name();
                else if(skills.contains(Skill.ABSOLUTE_ANNIHILATION))prepared=Skill.ABSOLUTE_ANNIHILATION.name();
            }
            int covered=boss.getSkillCoverage().choose(names,scores,rare,boss.getRandom().nextDouble(),prepared);
            return covered>=0?skills.get(covered):null;
        }
        // Phase 1-3 decisions are score-based. Randomness is only the tiny
        // bounded tie-break jitter above, never a roulette over bad choices.
        if (context != null) return bestSkill;
        // Weighted roulette over context-adjusted, compressed scores.
        int roll = boss.getRandom().nextInt(Math.max(1, totalWeight));
        for (int i = 0; i < skills.size(); i++) {
            roll -= weights.get(i);
            if (roll < 0) return skills.get(i);
        }
        return skills.get(skills.size() - 1);
    }

    private boolean isReady(Skill skill) {
        if (skill == Skill.INHERITED_HEAL) return boss.restoration().available();
        return (boss.canUseFullPhase5Skills() && skill == Skill.INHERITED_SLASH)
                || boss.isPhase2SkillReady(skill.ordinal());
    }

    /** Prepare a missing spatial opening through the existing brain and movement goal.
     * Projected positions are used ONLY for planning, never to authorize a cast.
     */
    private void prepareSpatialOpportunity(LivingEntity focus) {
        // Rage pursues through the normal movement controller while casting. A diversity-only
        // positioning lease must never silence ready ranged attacks in its final seconds.
        if (boss.isFinalRage()) return;
        if(!phase23AI()||boss.isShadowClone()||!boss.getCombatBrain().ready(boss.tickCount)
                ||boss.hasTacticalSlashRequest())return;
        var brain=boss.getCombatBrain(); var coverage=boss.getSkillCoverage();
        var s=situation(focus); var plan=brain.opportunity;
        String chain=brain.next();
        if(plan.active())return;
        int most=0;
        for(Skill candidate:Skill.values())most=Math.max(most,coverage.uses(candidate.name()));
        if(boss.isPhase5()){
            Skill resourcePlan=null;
            if(isReady(Skill.CELESTIAL_ANNIHILATION)&&com.bich.shenron.combat.CelestialAnnihilation.canStart(boss))resourcePlan=Skill.CELESTIAL_ANNIHILATION;
            else if(isReady(Skill.ABSOLUTE_ANNIHILATION)&&com.bich.shenron.combat.ShenronPhase5AbsoluteAnnihilation.canStart(boss))resourcePlan=Skill.ABSOLUTE_ANNIHILATION;
            else if(isReady(Skill.ABSOLUTE_COMMAND)&&(coverage.uses("ABSOLUTE_COMMAND")==0||coverage.uses("ABSOLUTE_COMMAND")*2.0<most)
                    &&com.bich.shenron.combat.ShenronAbsoluteCommand.canStart(boss))resourcePlan=Skill.ABSOLUTE_COMMAND;
            if(resourcePlan!=null&&com.bich.shenron.combat.ShenronPhase5Mirror.conflicts(boss,resourcePlan.name())){
                plan.prepareWindow(resourcePlan.name(),boss.tickCount);return;
            }
        }
        if(most<1&&chain==null)return;
        Skill best=null;double bestPriority=0,range=0;
        for(Skill candidate:Skill.values()) {
            if(!isReady(candidate)||(chain!=null?!candidate.name().equals(chain):coverage.uses(candidate.name())*2.0>=most))continue;
            double desired=switch(candidate){
                case ABYSS_NOVA -> boss.isPhase5()?0:4;
                case VOID_GRASP -> boss.isPhase5()?0:5;
                case INHERITED_SLASH -> 3;
                case INHERITED_HEAL -> s.health()<1&&!boss.isFinalRage()?10:0;
                case THROAT_GRAB -> boss.hasAdvancedCombatSkills()?2.4:0;
                case GIANT_ARROW -> boss.hasAdvancedCombatSkills()&&hasEnergyForHeavyAttack()
                        &&s.shield()>=.45?11:0;
                case VOID_ORB -> boss.hasAdvancedCombatSkills()?15:0;
                default -> 0;
            };
            if(desired==0||!s.sight()||Math.abs(s.distance()-desired)<2&&Math.abs(s.height())<2)continue;
            double plannedHeight=desired<=6?0:Math.max(-2.6,Math.min(2.6,s.height()));
            var projected=new ShenronTacticalRules.Situation(desired,desired,plannedHeight,s.sight(),
                    s.health(),s.shield(),s.blocking(),s.moving(),s.airborne(),s.nearbyEnemies(),s.learned());
            if(!brain.eligible(candidate.name(),projected,ShenronStunHandler.isStunned(focus),
                    0,boss.tickCount))continue;
            if(boss.isPhase5()&&com.bich.shenron.combat.ShenronPhase5Mirror.conflicts(boss,candidate.name()))continue;
            double priority=(most-coverage.uses(candidate.name()))/(1+Math.abs(s.distance()-desired)*.08);
            if(priority>bestPriority){best=candidate;range=desired;bestPriority=priority;}
        }
        if(best!=null)plan.prepare(best.name(),range,s.distance(),boss.tickCount);
    }

    private boolean phase5UltimateOpening(){
        return boss.isPhase5()&&(
                isReady(Skill.CELESTIAL_ANNIHILATION)&&com.bich.shenron.combat.CelestialAnnihilation.canStart(boss)
                        &&!com.bich.shenron.combat.ShenronPhase5Mirror.conflicts(boss,"CELESTIAL_ANNIHILATION")
                ||isReady(Skill.ABSOLUTE_ANNIHILATION)&&com.bich.shenron.combat.ShenronPhase5AbsoluteAnnihilation.canStart(boss)
                        &&!com.bich.shenron.combat.ShenronPhase5Mirror.conflicts(boss,"ABSOLUTE_ANNIHILATION"));
    }

    private boolean reservingConflictWindow(Skill skill){
        var plan=boss.getCombatBrain().opportunity;
        if(!plan.window()||skill.name().equals(plan.skill()))return false;
        // Continue ordinary offense while existing leases expire. Do not renew the leases
        // that prevent the prepared action; the same bounded plan timeout still applies.
        return com.bich.shenron.combat.ShenronPhase5Rules.hardControl(skill.name())
                ||com.bich.shenron.combat.ShenronPhase5Rules.ultimate(skill.name())||switch(skill){
                    case LINDVER_SHADOW,GIANT_SHADOW,WARDEN_SUMMON,PHASE3_CLONES,PHASE5_MIRROR,
                            METEOR_SHOWER,ABYSS_VORTEX,TORNADO_FIELD,TEMPORAL_DOMINION,TEMPORAL_DOMAIN -> true;
                    default -> false;
                };
    }

    /**
     * Phase-3 copies have no Shield by design. The original must still
     * maintain its Shield to cast the giant sword / giant arrow.
     */
    private boolean hasEnergyForHeavyAttack() {
        if (com.bich.shenron.command.ForceSkillTest.active(boss)) return true;
        return boss.hasShield() || boss.isPhase3Clone();
    }

    private ShenronBossEntity getPhase3CloneOwner() {
        if (!boss.isPhase3Clone() || !(boss.level() instanceof ServerLevel level))
            return null;
        UUID ownerId = boss.getShadowOwnerUUID();
        if (ownerId == null) return null;
        return level.getEntity(ownerId) instanceof ShenronBossEntity owner
                && owner.isAlive() ? owner : null;
    }

    private boolean isCloneGroupSkillReady() {
        if (!boss.isPhase3Clone()) return true;
        ShenronBossEntity owner = getPhase3CloneOwner();
        return owner != null && owner.tickCount
                >= CLONE_GROUP_NEXT_SKILL.getOrDefault(owner, 0);
    }

    private void registerCloneGroupSkill() {
        ShenronBossEntity owner = getPhase3CloneOwner();
        if (owner != null) {
            CLONE_GROUP_NEXT_SKILL.put(owner,
                    owner.tickCount + CLONE_GROUP_SKILL_INTERVAL);
        }
    }

    public static void nativeReleased(ShenronBossEntity boss,String skill){
        var reference=ACTIVE_GOALS.get(boss);
        var goal=reference==null?null:reference.get();
        if(goal!=null&&goal.activeSkill!=null&&skill.equals(goal.activeSkill.name()))
            goal.confirmCoverage(goal.activeSkill,true);
    }

    private boolean confirmCoverage(Skill skill, boolean released) {
        if(released && !coverageRecorded){
            coverageRecorded=true;
            boss.advanceCombatCue(skill.name(), com.bich.shenron.combat.ShenronCombatCue.Stage.RELEASE, null);
            if (switch (skill) {
                case GIANT_SWORD, SKY_LASERS, THUNDERSTORM, METEOR_SHOWER, DARK_METEOR,
                        PHASE3_BEAM, GIANT_ARROW, BLACK_HOLE, VOID_ORB, TORNADO_FIELD,
                        INJURY_PUNCH, ABYSS_SCYTHE, VOID_TELEPORT, CELESTIAL_ANNIHILATION,
                        AIR_SLASH_BARRAGE, RADIAL_SLASH, INHERITED_SLASH, INHERITED_HEAL, ABSOLUTE_COMMAND,
                        ABYSS_VORTEX, RANDOM_TELEPORT, SHADOW_CLONES, PHASE3_CLONES, PHASE5_MIRROR,
                        WARDEN_SUMMON, LINDVER_SHADOW, LINDVER_SHADOW_ULTIMATE, GIANT_SHADOW -> false;
                default -> true;
            }) {
                Vec3 point = switch (skill) {
                    case ABSORPTION_PUNISH, THROAT_GRAB -> target == null ? boss.position() : target.position();
                    default -> boss.position();
                };
                resonanceImpact(skill, point);
            }
            if(phase23AI())boss.getCombatBrain().opportunity.committed(skill.name(),boss.tickCount);
            if(castCoverage!=null)castCoverage.release(skill.name(),boss.level().getGameTime());
        }
        return released;
    }

    private void rememberCast(Skill skill) {
        Vec3 focus = switch (skill) {
            case INHERITED_HEAL, SHIELD_RESTORATION, AREA_CURSE, REFLECT_SHIELD, ORBITAL_SHIELDS,
                    TEMPORAL_DOMAIN, TEMPORAL_DOMINION, RADIAL_SLASH, ABSOLUTE_COMMAND,
                    ABSOLUTE_ANNIHILATION, ABYSS_NOVA, VOID_GRASP, COUNTER_BURST,
                    SHADOW_CLONES, PHASE3_CLONES, WARDEN_SUMMON -> boss.position();
            case BLACK_HOLE -> target == null ? boss.position() : ShenronPhase3SkillSystem.blackHoleCenter(target);
            default -> target == null ? boss.position() : target.position();
        };
        if (skill != Skill.INHERITED_HEAL)
            boss.beginCombatCue(skill.name(), Math.max(skill.duration, remainingTicks), focus);
        if (skill != Skill.PHASE3_BEAM && skill != Skill.AREA_CURSE && skill != Skill.ABSOLUTE_COMMAND)
            ArenaResonance.begin(boss, ArenaResonanceProfile.shenron(skill.name()), focus);
        if(castCoverage!=null)castCoverage.begin(skill.name());
        if(skill==Skill.TEMPORAL_DOMINION||skill==Skill.SHIELD_RESTORATION||skill==Skill.ABSOLUTE_COMMAND)
            confirmCoverage(skill,true);
        recentSkillHistory.addFirst(skill);
        while (recentSkillHistory.size() > RECENT_SKILL_HISTORY) {
            recentSkillHistory.removeLast();
        }
        boolean ranged = switch (skill) {
            case SKY_LASERS, GIANT_SWORD, DARK_METEOR, TORNADO_FIELD,
                 BLACK_HOLE, AIR_SLASH_BARRAGE, GIANT_ARROW, PHASE3_BEAM, VOID_ORB -> true;
            default -> false;
        };
        rangedSkillStreak = ranged ? Math.min(3, rangedSkillStreak + 1) : 0;
        registerCloneGroupSkill();
    }

    private void resonanceImpact(Skill skill, Vec3 point) {
        ArenaResonance.impact(boss, ArenaResonanceProfile.shenron(skill.name()), point);
    }

    private void finishResonance(Skill skill, boolean completed) {
        if (skill == null) return;
        boss.advanceCombatCue(skill.name(), completed ? com.bich.shenron.combat.ShenronCombatCue.Stage.AFTERMATH
                : com.bich.shenron.combat.ShenronCombatCue.Stage.CLEANUP, null);
        int flight = switch (skill) {
            case METEOR_SHOWER, VOID_ORB, BLACK_HOLE -> 200;
            case GIANT_SHADOW -> com.bich.shenron.combat.ShenronSwordRules.END;
            case THROAT_GRAB -> 42;
            case GIANT_ARROW, AIR_SLASH_BARRAGE, RADIAL_SLASH, INHERITED_SLASH -> 70;
            default -> 0;
        };
        ArenaResonance.finish(boss, ArenaResonanceProfile.shenron(skill.name()), completed, flight);
    }

    // =====================================
    // 4. BAT DAU SKILL
    // =====================================

    @Override
    public void start() {

        if (boss.isRestorationLocked() || pendingSkill == null) {
            return;
        }

        activeCommandCast=pendingCommandCast;
        pendingCommandCast=false;
        Skill selectedSkill = pendingSkill;
        pendingSkill = null;
        if (rageUltimate(selectedSkill)) {
            target = boss.getTarget();
            boss.cancelComboAttack();
            activateSkill(selectedSkill, false);
            return;
        }
        if (tacticalAI() && (!boss.isValidCombatTarget(boss.getTarget())
                || !isReady(selectedSkill)
                || !ShenronTacticalRules.suitable(selectedSkill.name(), situation(boss.getTarget()))
                || boss.isAwakening()
                || ShenronStunHandler.isStunned(boss))) {
            rejectSelected(selectedSkill,"CONTEXT_CHANGED");
            return;
        }
        if(phase23AI()&&(!boss.getCombatBrain().ready(boss.tickCount)
                ||!boss.getCombatBrain().eligible(selectedSkill.name(),situation(boss.getTarget()),
                    ShenronStunHandler.isStunned(boss.getTarget()),targetAngle(boss.getTarget()),boss.tickCount))){
            rejectSelected(selectedSkill,"TACTICAL_WINDOW_CLOSED");return;
        }
        if(phase3AI()&&!phase3Eligible(selectedSkill,situation(boss.getTarget()))){
            rejectSelected(selectedSkill,"FORM_AT_START_INVALID");return;
        }

        activeCounterattack = pendingCounterattack;
        pendingCounterattack = false;
        activeAntiCheese = pendingAntiCheese;
        pendingAntiCheese = false;

        if (activeCounterattack) {
            boss.consumeCounterattackRequest();
        }

        target = boss.getTarget();

        if (activeAntiCheese) {
            boss.setPhase2AntiCheeseCooldown(boss.isVoidRage() ? 100 : 140);
        }

        boss.cancelComboAttack();
        boss.getNavigation().stop();

        queuedSynergySkill = null;
        activeSynergyFinisher = false;

        // Skill Synergy: Grasp giu muc tieu, Nova la finisher. Nova chi duoc
        // xep hang khi san sang, tranh bo qua cooldown rieng.
        if (selectedSkill == Skill.VOID_GRASP
                && target != null
                && boss.distanceTo(target) <= 10.0D
                && isReady(Skill.ABYSS_NOVA)
                && !activeCounterattack
                && !activeAntiCheese) {
            queuedSynergySkill = Skill.ABYSS_NOVA;
        }

        castPhase = boss.getCombatPhase();
        comboTarget = target == null ? null : target.getUUID();
        comboExpires = boss.tickCount + selectedSkill.duration + 5L;
        comboLanded = false;
        teleportLanded = false;
        boolean finisher=pendingPhase2Finisher;pendingPhase2Finisher=false;
        activateSkill(selectedSkill, finisher);
    }

    private void activateSkill(Skill skill, boolean synergyFinisher) {
        if (boss.isRestorationLocked()) return;
        if (skill == null || (boss.isFinalRage() && com.bich.shenron.combat.RealityRules.special(skill.name()))) return;
        castCoverage=!boss.isShadowClone()&&!activeCommandCast&&!com.bich.shenron.command.ForceSkillTest.active(boss)
                ?boss.getSkillCoverage():null;
        if(castCoverage!=null)castCoverage.attempted(skill.name());
        coverageRecorded=false;
        if(phase23AI() && !rageUltimate(skill)){
            if(!boss.claimPhase2ShadowAttack()||!boss.claimPhase3Attack()){rejectActivation(skill,"GROUP_LEASE");return;}
            boss.setPhase2CommittedAim(null);
            phase2EscapeCast=skill==Skill.VOID_TELEPORT&&boss.getCombatBrain().strategy()==ShenronTacticalRules.Strategy.RECOVER;
            phase2CastTargetPosition=target==null?boss.position():target.position();
        }
        if(phase3AI()){
            boss.setPhase3AimPoint(null);
            if(skill==Skill.AIR_SLASH_BARRAGE||skill==Skill.PHASE3_BEAM)commitPhase3Aim(skill);
            if(skill==Skill.BLACK_HOLE&&target!=null){
                if(ShenronPhase3SkillSystem.prepareEscape(boss,target,true)==null){rejectActivation(skill,"NO_SAFE_ESCAPE_LANE");return;}
                boss.setPhase3AimPoint(ShenronPhase3SkillSystem.blackHoleCenter(target));
            }
        }
        if(boss.isPhase1()&&skill==Skill.VOID_TELEPORT&&!com.bich.shenron.command.ForceSkillTest.active(boss)){
            phase1EscapeCast=boss.phase1EscapeTeleport();boss.phase1TeleportStarted();
        }
        // canUse() may have run before the other combatant started this skill.
        if (!rageUltimate(skill) && !com.bich.shenron.command.ForceSkillTest.active(boss) && boss.canUseFullPhase5Skills()
                && com.bich.shenron.combat.ShenronPhase5Mirror.conflicts(boss, skill.name())) {
            queuedSynergySkill = null;
            rejectActivation(skill,"ACTIVE_LEASE_CONFLICT");
            return;
        }
        if (com.bich.shenron.combat.ShenronAbsoluteCommand.casting(boss)){rejectActivation(skill,"COMMAND_CHANNEL_BUSY");return;}
        if (skill == Skill.ABSOLUTE_COMMAND
                && !com.bich.shenron.combat.ShenronAbsoluteCommand.begin(boss)){rejectActivation(skill,"COMMAND_BEGIN_REJECTED");return;}
        if (skill == Skill.INHERITED_HEAL) {
            var brain = boss.getCombatBrain();
            boolean tactical = phase23AI();
            if (!boss.canCastInheritedPhase2Heal() || !boss.restoration().begin(false)) {
                rejectActivation(skill, "RESTORATION_UNAVAILABLE");
                return;
            }
            if (tactical) {
                brain.started(skill.name(), boss.tickCount);
                brain.opportunity.committed(skill.name(), boss.tickCount);
            }
            rememberCast(skill);
            if (castCoverage != null) castCoverage.release(skill.name(), boss.level().getGameTime());
            castCoverage = null;
            lastSkill = skill;
            coverageRecorded = true;
            return;
        }
        // Instant, independent buff: never occupies the cast/flight/animation channel.
        if (skill == Skill.TEMPORAL_DOMINION) {
            if (!com.bich.shenron.temporal.TemporalDominion.begin(boss)){rejectActivation(skill,"DOMINION_BEGIN_REJECTED");return;}
            if(phase23AI())boss.getCombatBrain().started(skill.name(),boss.tickCount);
            rememberCast(skill);
            if(castCoverage!=null)castCoverage.finished(skill.name(),true,false);
            boss.setPhase2SkillCooldown(skill.ordinal(), skill.cooldown);
            boss.setPhase2GlobalSkillCooldown(4);
            if (com.bich.shenron.command.ForceSkillTest.active(boss)) return;
            if(boss.usesPhase5Tactics()){
                boss.getCombatBrain().finished(skill.name(),true,true,false,boss.tickCount);
                return;
            }
            Skill followUp = choosePhaseFiveSkill(boss.getTarget());
            activateSkill(followUp == Skill.TEMPORAL_DOMINION ? Skill.INHERITED_SLASH : followUp, false);
            return;
        }
        castPhase = boss.getCombatPhase();
        boolean phase2Judgment = skill == Skill.SKY_LASERS && castPhase == 2;
        int castDuration = phase2Judgment ? VoidCelestialJudgment.END : skill.duration;
        comboTarget = target == null ? null : target.getUUID();
        comboExpires = boss.tickCount + castDuration + 5L;
        comboLanded = false;
        teleportLanded = false;
        activeSkill = skill;
        ACTIVE_SKILLS.put(boss, skill);
        activeWasPhase3 = boss.hasAdvancedCombatSkills();
        boss.setPhase2SkillCasting(true);
        boss.setPhase2FlightMovementLocked(skill == Skill.INHERITED_SLASH
                || skill == Skill.INHERITED_HEAL || skill == Skill.SHIELD_RESTORATION
                || skill == Skill.THROAT_GRAB || skill == Skill.INJURY_PUNCH
                || skill == Skill.GIANT_SWORD || skill == Skill.ABSOLUTE_ANNIHILATION
                || skill == Skill.TEMPORAL_DOMAIN || skill == Skill.ABYSS_SCYTHE || skill == Skill.CELESTIAL_ANNIHILATION
                || skill == Skill.ABSOLUTE_COMMAND);
        activeSynergyFinisher = synergyFinisher;
        remainingTicks = castDuration;
        if (skill == Skill.PHASE3_BEAM) beamVisualCastId = boss.tickCount;
        boss.setCombatPlaybackRate(boss.isFinalRage()?com.bich.shenron.combat.RealityRules.ragePlayback(skill.name()):1F);

        if (skill != Skill.ABSOLUTE_COMMAND)
            boss.setPhase2SkillCooldown(skill.ordinal(), calculateDynamicCooldown(skill, synergyFinisher));
        // Also persist a recovery window from cast start. If the chunk unloads
        // mid-animation, the fresh Goal cannot immediately choose another skill.
        boss.setPhase2GlobalSkillCooldown(boss.isPhase5() ? 0 : castDuration + 1);

        boss.getNavigation().stop();
        if (!phase2Judgment && skill != Skill.ABSOLUTE_COMMAND) {
            boss.beginSocketCast(skill.triggerName);
            if (skill == Skill.INHERITED_SLASH) boss.setInheritedSlashPose(0, false);
            boss.triggerAnim("attack_controller", skill.triggerName);
        } else boss.endSocketCast();
        if (skill == Skill.PHASE5_MIRROR) {
            mirrorVisualCast = boss.level().getGameTime();
            Phase5MirrorVisualPacket.emit(boss, Phase5MirrorVisualPacket.Stage.CAST, mirrorVisualCast);
        }
        if (skill == Skill.ABSOLUTE_ANNIHILATION && boss.level() instanceof ServerLevel level){
            com.bich.shenron.combat.ShenronPhase5AbsoluteAnnihilation.begin(level, boss);
            if(!boss.isAnnihilationCharging()){stop();return;}
            remainingTicks = com.bich.shenron.combat.ShenronPhase5AbsoluteAnnihilation.remainingCharge(boss);
        }

        if (skill == Skill.CELESTIAL_ANNIHILATION) {
            if (!com.bich.shenron.combat.CelestialAnnihilation.begin(boss)) {stop();return;}
            if (boss.isFinalRage()) boss.getPersistentData().putBoolean(RAGE_CELESTIAL, true);
        }
        if (skill == Skill.ABYSS_SCYTHE) com.bich.shenron.combat.ShenronScythe.begin(boss);
        if (skill == Skill.TEMPORAL_DOMAIN && !com.bich.shenron.temporal.TemporalDomain.beginCharge(boss)) {stop();return;}
        if (skill == Skill.SHIELD_RESTORATION) {
            float before = boss.getShield();
            if (!boss.castPhase5ShieldRestoration()) {stop();return;}
            shieldRestorationVisual = ShieldRestorationVisualPacket.Cast.credited(castDuration, before, boss);
            shieldRestorationVisual.send(boss, ShieldRestorationVisualPacket.Stage.ASSEMBLE, 0);
        }
        if(phase23AI())boss.getCombatBrain().started(skill.name(),boss.tickCount);
        rememberCast(skill);

        if (skill == Skill.SKY_LASERS) {
            if (phase2Judgment && boss.level() instanceof ServerLevel level) {
                judgment = VoidCelestialJudgment.begin(level, boss, target);
                if (judgment == null) { stop(); return; }
            } else {
                lasersRemaining = 9 + boss.getRandom().nextInt(4);
                lasersFired = 0;
                skyLaserCast = boss.level().getGameTime();
                nextLaserTick = boss.tickCount + 6;
                pendingLasers.clear();
            }
        }
        if (skill == Skill.GIANT_SWORD) {
            // The visual sword is a real, tracked GeckoLib entity. Its lifetime
            // belongs to this cast; the hitbox/damage stays in this Goal.
            clearUnfinishedGiantSword();
            swordInterrupted = false;
            giantSwordLockedDirection = Vec3.ZERO;
            if (boss.level() instanceof ServerLevel level) {
                summonedGiantSword = ShenronGiantSwordEntity.summon(
                        level, boss, resolveGiantSwordDirection(2.5D));
            }
        }
        if (skill == Skill.GIANT_ARROW) giantArrowInterrupted = false;
        if (skill == Skill.REFLECT_SHIELD) {
            if (phase3AI()) ShenronPhase3SkillSystem.warnReflection(boss, ShenronTacticalRules.Phase3.REFLECT_TELEGRAPH);
            else ShenronPhase3SkillSystem.startReflection(boss, 60);
        }
        if (skill == Skill.THROAT_GRAB) {
            grabbedVictim = target;
            grabbed = false;
            grabThrowDirection = Vec3.ZERO;
            grabLockedYaw = boss.getYRot();
        }

        if (skill == Skill.DARK_METEOR && target != null) {
            meteorCast = boss.level().getGameTime();
            Vec3 center = predictTargetPosition(target, boss.isVoidRage() ? 7.0D : 5.0D);
            meteorPositions[0] = center;
            meteorPositions[1] = center.add(2.3D, 0, 0);
            meteorPositions[2] = center.add(-2.3D, 0, 1.4D);
        }
    }

    private void rejectActivation(Skill skill,String reason){
        if(castCoverage!=null)castCoverage.failed(skill.name(),reason);
        if(phase23AI())boss.getCombatBrain().interrupted(boss.tickCount);
        castCoverage=null;
        target=null;
        activeCounterattack=activeAntiCheese=false;
        pendingCounterattack=pendingAntiCheese=false;
        pendingPhase2Finisher=false;
    }

    private void rejectSelected(Skill skill,String reason){
        if(!boss.isShadowClone()&&!activeCommandCast&&!com.bich.shenron.command.ForceSkillTest.active(boss)){
            castCoverage=boss.getSkillCoverage();
            castCoverage.attempted(skill.name());
        }
        rejectActivation(skill,reason);
    }

    private int calculateDynamicCooldown(Skill skill, boolean synergyFinisher) {
        if (boss.isFinalRage()) return 0;
        double factor = 0.32D;

        if (boss.isVoidRage()) {
            factor *= boss.isFinalRage() ? 0.25D : 0.55D;
        } else if (boss.getHealth() / Math.max(1.0F, boss.getMaxHealth()) <= 0.25F) {
            factor *= 0.82D;
        }

        if (target != null
                && target.getDeltaMovement().horizontalDistanceSqr() > 0.045D) {
            factor *= 0.92D;
        }
        if (synergyFinisher) {
            factor *= 0.90D;
        }

        // Jitter +/-10% lam nhip skill kho doan nhung van nam trong gioi han.
        factor *= 0.90D + boss.getRandom().nextDouble() * 0.20D;
        int cooldown = Math.max(6, (int) Math.round(skill.cooldown * factor));
        // Phase 1 only has teleport as a selectable Goal skill. Give its melee
        // combos time to appear instead of selecting blink every ~1.8 seconds.
        return skill == Skill.VOID_TELEPORT && boss.isPhase1()
                ? Math.max(64, cooldown) : cooldown;
    }

    private Vec3 predictTargetPosition(LivingEntity predictedTarget, double ticksAhead) {
        if(phase23AI()){
            boolean sight = boss.hasLineOfSight(predictedTarget);
            Vec3 motion=sight?predictedTarget.getDeltaMovement():Vec3.ZERO;
            if(!Double.isFinite(motion.lengthSqr()))motion=Vec3.ZERO;
            Vec3 lead=motion.multiply(1,0,1).scale(Math.min(ticksAhead,ShenronTacticalRules.Phase2.PREDICTION_TICKS));
            if(lead.lengthSqr()>ShenronTacticalRules.Phase2.MAX_LEAD*ShenronTacticalRules.Phase2.MAX_LEAD)
                lead=lead.normalize().scale(ShenronTacticalRules.Phase2.MAX_LEAD);
            Vec3 lastSeen = boss.getPhase2LastSeen();
            Vec3 center = sight ? predictedTarget.position()
                    : lastSeen != null ? lastSeen : boss.position().add(boss.getLookAngle().scale(8));
            return center.add(lead).add((boss.getRandom().nextDouble()-.5)*ShenronTacticalRules.Phase2.AIM_ERROR,
                    0,(boss.getRandom().nextDouble()-.5)*ShenronTacticalRules.Phase2.AIM_ERROR);
        }
        Vec3 movement = predictedTarget.getDeltaMovement();
        double horizontalSpeed = Math.sqrt(
                movement.x * movement.x + movement.z * movement.z
        );

        if (horizontalSpeed > 0.65D) {
            double scale = 0.65D / horizontalSpeed;
            movement = new Vec3(
                    movement.x * scale,
                    movement.y,
                    movement.z * scale
            );
        }

        return predictedTarget.position().add(
                movement.x * ticksAhead,
                0.0D,
                movement.z * ticksAhead
        );
    }
    private void commitPhase3Aim(Skill skill){
        if(target==null||(!boss.hasLineOfSight(target)&&!com.bich.shenron.command.ForceSkillTest.active(boss)))return;
        Vec3 point=predictTargetPosition(target,ShenronTacticalRules.Phase2.PREDICTION_TICKS).add(0,target.getEyeHeight(),0);
        if(skill==Skill.VOID_ORB){
            Vec3 escape=ShenronPhase3SkillSystem.prepareEscape(boss,target,true);
            if(escape==null){boss.setPhase3AimPoint(null);return;}
            point=point.add(new Vec3(-escape.z,0,escape.x).scale(ShenronTacticalRules.Phase3.ORB_LANE_OFFSET));
        }
        boss.setPhase3AimPoint(point);
    }

    // =====================================
    // 5. DUY TRI SKILL
    // =====================================

    @Override
    public boolean canContinueToUse() {
        if (com.bich.shenron.command.ForceSkillTest.active(boss))
            return activeSkill != null && remainingTicks > 0 && boss.isAlive();
        return activeSkill != null
                && (!boss.isFinalRage() || !com.bich.shenron.combat.RealityRules.special(activeSkill.name()))
                && remainingTicks > 0
                && boss.isAlive()
                && boss.getCombatPhase() == castPhase
                && (!phase23AI()||rageUltimate(activeSkill)||activeSkill==Skill.ABYSS_SCYTHE||boss.getTarget()==target)
                && (activeWasPhase3 == boss.hasAdvancedCombatSkills())
                && (boss.isPhase2()
                || (boss.isPhase1() && activeSkill == Skill.VOID_TELEPORT))
                && (activeSkill != Skill.ABSOLUTE_ANNIHILATION || boss.isPhase5())
                && !boss.isAwakening()
                && (rageUltimate(activeSkill) || activeSkill == Skill.ABSOLUTE_ANNIHILATION || activeSkill == Skill.ABSOLUTE_COMMAND || !ShenronStunHandler.isStunned(boss))
                && !boss.isUltimateCasting()
                && (activeSkill == Skill.ABSOLUTE_ANNIHILATION || activeSkill == Skill.CELESTIAL_ANNIHILATION
                    || activeSkill == Skill.ABSOLUTE_COMMAND || activeSkill == Skill.ABYSS_SCYTHE
                    || (activeSkill == Skill.GIANT_SWORD && summonedGiantSword != null
                        && summonedGiantSword.isImpacted()) || boss.isValidCombatTarget(target));
    }

    // Quan trong: xu ly moi tick
    @Override
    public boolean requiresUpdateEveryTick() {
        return true;
    }

    @Override
    public void tick() {
        Skill before=activeSkill;
        int steps=Math.max(1,(int)boss.getCombatPlaybackRate());
        for(int i=0;i<steps&&activeSkill==before&&remainingTicks>0;i++)tickCast();
        if (before == Skill.DARK_METEOR && activeSkill == before && boss.level() instanceof ServerLevel level)
            syncMeteorWarnings(level, steps);
        if (before == Skill.PHASE3_BEAM && boss.level() instanceof ServerLevel level) beamVisual.flush(level);
        // A completed throw relinquishes movement ownership in the same tick.
        if (before == Skill.THROAT_GRAB && activeSkill == before && remainingTicks <= 0) stop();
    }

    private void tickCast() {

        if (!(boss.level() instanceof ServerLevel serverLevel)
                || activeSkill == null) {
            return;
        }

        if (!canContinueToUse()) {
            stop();
            return;
        }
        if (activeSkill==Skill.ABYSS_SCYTHE||!boss.isFinalRage()) boss.getNavigation().stop();
        else if (!boss.isAirborne() && boss.isValidCombatTarget(target))
            boss.getNavigation().moveTo(target, 1.65D);

        if(phase3AI()){
            if(activeSkill==Skill.GIANT_ARROW&&remainingTicks==20
                    ||activeSkill==Skill.VOID_ORB&&remainingTicks==12)commitPhase3Aim(activeSkill);
            if (activeSkill == Skill.BLACK_HOLE && remainingTicks >= 15 && boss.isValidCombatTarget(target)
                    && boss.hasLineOfSight(target)) {
                Vec3 focus = ShenronPhase3SkillSystem.blackHoleCenter(target);
                boss.setPhase3AimPoint(focus);
                ArenaResonance.aim(boss, ArenaResonanceProfile.BLACK_HOLE, focus);
            }
            Vec3 aim=boss.getPhase3AimPoint();
            if(aim!=null){
                float yaw=(float)Math.toDegrees(Math.atan2(-(aim.x-boss.getX()),aim.z-boss.getZ()));
                boss.setYRot(Mth.approachDegrees(boss.getYRot(),yaw,(float)ShenronPhase1TacticalRules.TURN_RATE));
                boss.setYHeadRot(boss.getYRot());boss.setYBodyRot(boss.getYRot());
                boss.getLookControl().setLookAt(aim.x,aim.y,aim.z,18,18);
                int elapsed = activeSkill.duration - remainingTicks;
                if (remainingTicks % 3 == 0 && activeSkill == Skill.GIANT_ARROW && elapsed < CastingSockets.ARROW_RELEASE)
                    ShenronPhase3SkillSystem.warnGiantArrow(serverLevel, boss, aim, elapsed);
            }
        }

        if (target != null && target.isAlive()
                && (!phase23AI() || boss.hasLineOfSight(target) || com.bich.shenron.command.ForceSkillTest.active(boss))
                && activeSkill != Skill.THROAT_GRAB
                && activeSkill != Skill.GIANT_SWORD
                && activeSkill != Skill.ABSOLUTE_ANNIHILATION
                &&!(phase3AI()&&boss.getPhase3AimPoint()!=null)
                &&!(phase23AI()&&activeSkill==Skill.INHERITED_SLASH&&boss.getPhase2CommittedAim()!=null)) {
            float turn=phase23AI()?(float)ShenronPhase1TacticalRules.TURN_RATE:30F;
            boss.getLookControl().setLookAt(target, turn, turn);
            Vec3 direction = target.position().subtract(boss.position());
            if (direction.horizontalDistanceSqr() > 1.0E-6D) {
                float yaw = (float) Math.toDegrees(Math.atan2(-direction.x, direction.z));
                boss.setYRot(Mth.approachDegrees(boss.getYRot(), yaw, turn));
                boss.setYBodyRot(boss.getYRot());
                boss.setYHeadRot(boss.getYRot());
            }
        }

        if(phase23AI()&&activeSkill==Skill.INHERITED_SLASH){
            if(remainingTicks == InheritedSlashCut.DURATION - InheritedSlashCut.RELEASE
                    + ShenronPhase1TacticalRules.AIM_LOCK_BEFORE_IMPACT){
                Vec3 aim = predictTargetPosition(target,ShenronTacticalRules.Phase2.PREDICTION_TICKS)
                        .add(0,target.getEyeHeight(),0);
                float desiredYaw = boss.inheritedSlashYaw(aim);
                phase2CommittedYaw = Mth.approachDegrees(boss.getYRot(), desiredYaw,
                        (float) ShenronPhase1TacticalRules.TURN_RATE);
                Vec3 offset = aim.subtract(boss.position());
                if (Math.abs(Mth.wrapDegrees(desiredYaw - phase2CommittedYaw)) > .001F)
                    aim = boss.position().add(Vec3.directionFromRotation(0, phase2CommittedYaw)
                            .scale(offset.horizontalDistance())).add(0, offset.y, 0);
                boss.setPhase2CommittedAim(aim);
                ArenaResonance.aim(boss, ArenaResonanceProfile.INHERITED_SLASH, boss.getPhase2CommittedAim());
            }
            if(boss.getPhase2CommittedAim()!=null){
                boss.setYRot(phase2CommittedYaw);boss.setYBodyRot(phase2CommittedYaw);boss.setYHeadRot(phase2CommittedYaw);
            }
        }

        // Inherited skills keep their Phase 1 colors, with no generic silver overlay.
        if (activeSkill != Skill.INHERITED_SLASH
                && activeSkill != Skill.INHERITED_HEAL
                && activeSkill != Skill.SHIELD_RESTORATION
                && activeSkill != Skill.TEMPORAL_DOMAIN
                && activeSkill != Skill.CELESTIAL_ANNIHILATION
                && activeSkill != Skill.ABYSS_SCYTHE
                && activeSkill != Skill.GIANT_SWORD
                && activeSkill != Skill.ABYSS_NOVA
                && activeSkill != Skill.THROAT_GRAB
                && activeSkill != Skill.PHASE3_CLONES
                && activeSkill != Skill.TORNADO_FIELD
                && activeSkill != Skill.AREA_CURSE
                && activeSkill != Skill.INJURY_PUNCH
                && activeSkill != Skill.ABSOLUTE_ANNIHILATION
                && activeSkill != Skill.THUNDERSTORM
                && activeSkill != Skill.METEOR_SHOWER
                && remainingTicks % 5 == 0) {
            particles(serverLevel, boss.position().add(0, 1, 0), 12);
        }

        switch (activeSkill) {

            case REALITY_INVERSION -> {
                if (remainingTicks == 20) comboLanded=confirmCoverage(activeSkill,com.bich.shenron.combat.RealityInversion.begin(boss));
            }

            case ABYSS_VORTEX -> {
                if (remainingTicks == 20)
                    comboLanded=confirmCoverage(activeSkill,com.bich.shenron.combat.ShenronAbyssVortex.summon(boss));
            }

            case ABSOLUTE_COMMAND -> remainingTicks = com.bich.shenron.combat.ShenronAbsoluteCommand.remaining(boss) + 1;

            case ABSOLUTE_ANNIHILATION ->
                    com.bich.shenron.combat.ShenronPhase5AbsoluteAnnihilation.chargeTick(
                            serverLevel, boss, Skill.ABSOLUTE_ANNIHILATION.duration - remainingTicks);

            case THUNDERSTORM ->
                    com.bich.shenron.combat.ShenronPhase5Thunderstorm.tick(
                            serverLevel, boss, target, Skill.THUNDERSTORM.duration - remainingTicks);

            case METEOR_SHOWER -> {
                com.bich.shenron.combat.ShenronPhase5MeteorShower.castTick(
                        serverLevel, boss, Skill.METEOR_SHOWER.duration - remainingTicks);
                confirmCoverage(activeSkill,com.bich.shenron.combat.ShenronPhase5MeteorShower.active(boss));
            }

            case PHASE5_MIRROR -> {
                if (remainingTicks == 16) {
                    closeMirrorVisual();
                    comboLanded=confirmCoverage(activeSkill,com.bich.shenron.combat.ShenronPhase5Mirror.summon(serverLevel, boss, target));
                }
            }

            case LINDVER_SHADOW -> {
                if (remainingTicks == Skill.LINDVER_SHADOW.duration)
                    comboLanded=confirmCoverage(activeSkill,com.bich.shenron.combat.ShenronPhase5LindverShadow.summon(serverLevel, boss,
                            boss.usesPhase5Tactics()?com.bich.shenron.combat.ShenronPhase5Mirror.supportTarget(boss,target):target));
            }

            case LINDVER_SHADOW_ULTIMATE -> {
                if (remainingTicks == Skill.LINDVER_SHADOW_ULTIMATE.duration)
                    confirmCoverage(activeSkill,com.bich.shenron.combat.ShenronPhase5LindverUltimateShadow.summon(serverLevel, boss, target));
            }

            case GIANT_SHADOW -> {
                if (remainingTicks == Skill.GIANT_SHADOW.duration)
                    confirmCoverage(activeSkill,com.bich.shenron.combat.ShenronPhase5GiantShadow.summon(serverLevel, boss, target));
            }
            case INJURY_PUNCH -> com.bich.shenron.combat.ShenronPhase5InjuryPunch.tick(
                    serverLevel, boss, target, Skill.INJURY_PUNCH.duration - remainingTicks);
            case INHERITED_SLASH -> {
                int elapsed = InheritedSlashCut.DURATION - remainingTicks;
                boss.setInheritedSlashPose(elapsed, false);
                if (elapsed == InheritedSlashCut.RELEASE)
                    confirmCoverage(activeSkill, boss.castInheritedPhase2Slash(target));
            }
            case TEMPORAL_DOMAIN -> {
                // The Goal may run 3x under skill 23, but this windup is exactly 160 world ticks.
                remainingTicks = com.bich.shenron.temporal.TemporalDomain.chargeTick(boss) + 1;
            }
            case CELESTIAL_ANNIHILATION -> {remainingTicks=com.bich.shenron.combat.CelestialAnnihilation.remaining(boss)+1;}
            case ABYSS_SCYTHE -> {remainingTicks = com.bich.shenron.combat.ShenronScythe.tick(boss,target)+1;}
            case WARDEN_SUMMON -> {
                if (remainingTicks == 20) confirmCoverage(activeSkill,com.bich.shenron.combat.ShenronWardenSummon.summon(boss));
            }
            case ORBITAL_SHIELDS -> {
                if (remainingTicks == 20)
                    comboLanded=confirmCoverage(activeSkill,com.bich.shenron.combat.ShenronOrbitalShields.summon(boss));
            }
            case RANDOM_TELEPORT -> {
                if (remainingTicks == 20)
                    comboLanded=confirmCoverage(activeSkill,com.bich.shenron.combat.ShenronPhase5RandomTeleport.cast(boss, target));
            }
            case THROAT_GRAB -> {
                tickThroatGrab(serverLevel);
            }
            case PHASE3_CLONES -> {
                if (remainingTicks == Skill.PHASE3_CLONES.duration) {
                    // Four green channels animate during the cast windup.
                    serverLevel.sendParticles(new Phase3CloneOptions(
                                    boss.getId(), Phase3CloneOptions.CHARGE),
                            boss.getX(), boss.getY(), boss.getZ(),
                            1, 0.0D, 0.0D, 0.0D, 0.0D);
                }
                if (remainingTicks == 18) confirmCoverage(activeSkill,summonPhase3Shadows(serverLevel));
            }
            case TORNADO_FIELD -> {
                if (remainingTicks > 20 && remainingTicks % 5 == 0) {
                    serverLevel.sendParticles(TORNADO_CYAN_DUST,
                            boss.getX(), boss.getY() + 1.2D, boss.getZ(),
                            8, 0.75D, 0.95D, 0.75D, 0.012D);
                }
                if (remainingTicks == 20) {
                    int before=ShenronPhase3SkillSystem.tacticalZones(boss);
                    ShenronPhase3SkillSystem.spawnTornadoField(boss);
                    confirmCoverage(activeSkill,ShenronPhase3SkillSystem.tacticalZones(boss)>before);
                    if(phase3AI())comboLanded=ShenronPhase3SkillSystem.tacticalZones(boss)>0;
                    // Cyan caster burst; the previous 18-block silver ring
                    // misleadingly suggested a much larger attack radius.
                    serverLevel.sendParticles(TORNADO_CYAN_DUST,
                            boss.getX(), boss.getY() + 0.9D, boss.getZ(),
                            25, 1.2D, 0.6D, 1.2D, 0.024D);
                }
            }
            case BLACK_HOLE -> {
                if (remainingTicks == 15) {
                    int before=ShenronPhase3SkillSystem.tacticalZones(boss);
                    ShenronPhase3SkillSystem.spawnBlackHole(boss, target);
                    comboLanded=confirmCoverage(activeSkill,ShenronPhase3SkillSystem.tacticalZones(boss)>before);
                }
            }
            case AIR_SLASH_BARRAGE -> {
                if (Skill.AIR_SLASH_BARRAGE.duration - remainingTicks == CastingSockets.barrageRelease(0)) {
                    ShenronPhase3SkillSystem.launchAirSlashBarrage(boss, target);
                }
            }
            case GIANT_ARROW -> {
                if (!hasEnergyForHeavyAttack()) {
                    giantArrowInterrupted = true;
                    remainingTicks = 1;
                } else {
                    int elapsed = Skill.GIANT_ARROW.duration - remainingTicks;
                    if (elapsed == CastingSockets.ARROW_RELEASE && !giantArrowInterrupted) {
                        ShenronPhase3SkillSystem.launchGiantArrow(boss, target);
                    }
                }
            }
            case RADIAL_SLASH -> {
                if (remainingTicks == 20) {
                    ShenronPhase3SkillSystem.launchRadialSlashes(boss);
                }
            }
            case REFLECT_SHIELD -> {
                if(phase3AI()&&remainingTicks==Skill.REFLECT_SHIELD.duration-ShenronTacticalRules.Phase3.REFLECT_TELEGRAPH)
                    ShenronPhase3SkillSystem.startReflection(boss,60);
            }
            case PHASE3_BEAM -> {
                if (remainingTicks <= Phase3BeamPacket.FIRE_TICKS) {
                    ShenronPhase3SkillSystem.fireBeam(boss, target, beamVisualCastId, remainingTicks, beamVisual);
                } else if (remainingTicks % 2 == 0) {
                    ShenronPhase3SkillSystem.chargeBeam(boss, target, beamVisualCastId, remainingTicks, beamVisual);
                }
            }
            case ABSORPTION_PUNISH -> {
                if (remainingTicks == 10) {
                    ShenronPhase3SkillSystem.punishAbsorption(boss, target);
                }
            }
            case VOID_ORB -> {
                int elapsed = Skill.VOID_ORB.duration - remainingTicks;
                if (elapsed < CastingSockets.ORB_RELEASE
                        && (remainingTicks % 4 == 0 || remainingTicks <= 16)) {
                    ShenronPhase3SkillSystem.chargeVoidOrb(boss, target, elapsed / (double) CastingSockets.ORB_RELEASE);
                }
                if (elapsed == CastingSockets.ORB_RELEASE) {
                    int before=ShenronPhase3SkillSystem.tacticalZones(boss);
                    ShenronPhase3SkillSystem.launchVoidOrb(boss, target);
                    ShenronPhase3SkillSystem.cancelVoidOrbCharge(boss);
                    comboLanded=confirmCoverage(activeSkill,ShenronPhase3SkillSystem.tacticalZones(boss)>before);
                }
            }
            case SKY_LASERS -> {
                if (judgment != null) {
                    var cast = judgment;
                    int before = cast.fired();
                    cast.tick();
                    if (judgment != cast) return;
                    if (cast.fired() > before) confirmCoverage(Skill.SKY_LASERS, true);
                    remainingTicks = Math.max(1, VoidCelestialJudgment.END - cast.age() + 1);
                } else {
                    tickPendingSkyLasers(serverLevel);
                    if (lasersRemaining > 0 && boss.tickCount >= nextLaserTick) {
                        telegraphSkyLaser(serverLevel);
                        lasersRemaining--;
                        nextLaserTick = boss.tickCount + 4; // 0.2s between lasers
                    }
                }
            }
            case SHADOW_CLONES -> {
                if (remainingTicks == 14) confirmCoverage(activeSkill,summonShadows(serverLevel));
            }
            case GIANT_SWORD -> {
                if (summonedGiantSword == null || summonedGiantSword.isRemoved()
                        || !summonedGiantSword.advanceCast(target)) {
                    swordInterrupted = true;
                    remainingTicks = 1;
                }
            }
            case AREA_CURSE -> {
                if (remainingTicks <= AreaCurseRules.CHARGE_REMAINING
                        && remainingTicks > AreaCurseRules.IMPACT_REMAINING) {
                    if (areaCurseVisual == null) {
                        areaCurseVisual = UUID.randomUUID();
                        playSound(SoundEvents.AMETHYST_BLOCK_CHIME);
                    }
                    AreaCurseVisualPacket.send(serverLevel, boss, areaCurseVisual, boss.position(),
                            AreaCurseRules.CHARGE_REMAINING - remainingTicks);
                }
                if (remainingTicks == AreaCurseRules.IMPACT_REMAINING) {
                    Vec3 center = boss.position();
                    UUID cast = areaCurseVisual == null ? UUID.randomUUID() : areaCurseVisual;
                    areaCurseVisual = null;
                    AreaCurseVisualPacket.send(serverLevel, boss, cast, center, AreaCurseVisualPacket.IMPACT);
                    confirmCoverage(activeSkill,true);
                    inflictAreaCurse(serverLevel, center);
                    if(phase23AI())comboLanded=boss.isValidCombatTarget(target)&&ShenronStunHandler.isStunned(target);
                    if (!phase3AI()&&tacticalAI() && boss.isPhase3() && boss.isValidCombatTarget(target)
                            && ShenronTacticalRules.suitable("AREA_CURSE", situation(target))
                            && ShenronStunHandler.isStunned(target) && isReady(Skill.BLACK_HOLE)
                            && ShenronPhase3SkillSystem.canSpawnCloneBlackHole(boss)) {
                        queuedSynergySkill = Skill.BLACK_HOLE;
                        comboLanded = true;
                        boss.openSpecialComboBreakWindow(boss.isVoidRage() ? 3 : 7);
                    }
                }
            }

            case VOID_TELEPORT -> {
                if (remainingTicks == TELEPORT_HOP_1
                        || remainingTicks == TELEPORT_HOP_2
                        || remainingTicks == TELEPORT_HOP_3) {
                    performVoidTeleport(serverLevel,
                            remainingTicks == TELEPORT_HOP_3);
                }
            }

            case ABYSS_NOVA -> {
                if (remainingTicks == Skill.ABYSS_NOVA.duration) {
                    // One synchronized 5.8-block warning circle throughout
                    // the existing 40-tick windup; follows flying Shenron.
                    serverLevel.sendParticles(new AbyssNovaOptions(
                                    boss.getId(), AbyssNovaOptions.CHARGE, 5.8F),
                            boss.getX(), boss.getY(), boss.getZ(),
                            1, 0.0D, 0.0D, 0.0D, 0.0D);
                }
                if (remainingTicks > NOVA_IMPACT_TICK && remainingTicks % 5 == 0) {
                    serverLevel.sendParticles(NOVA_VIOLET_DUST,
                            boss.getX(), boss.getY() + 1.2D, boss.getZ(),
                            7, 0.60D, 0.75D, 0.60D, 0.016D);
                    serverLevel.sendParticles(NOVA_CYAN_DUST,
                            boss.getX(), boss.getY() + 1.2D, boss.getZ(),
                            4, 0.45D, 0.60D, 0.45D, 0.009D);
                }
                if (remainingTicks == NOVA_IMPACT_TICK) {
                    confirmCoverage(activeSkill,true);
                    performAbyssNova(serverLevel);
                }
            }

            case VOID_GRASP -> {

                if (remainingTicks == Skill.VOID_GRASP.duration) {
                    // A single client-side 7-block warning/vortex follows Shenron
                    // until the actual impact tick. No extra gameplay entity.
                    serverLevel.sendParticles(new VoidGraspOptions(
                                    boss.getId(), -1, VoidGraspOptions.CHARGE, 7.0F),
                            boss.getX(), boss.getY(), boss.getZ(),
                            1, 0.0D, 0.0D, 0.0D, 0.0D);
                }

                if (remainingTicks >= 10
                        && remainingTicks <= 25
                        && remainingTicks % 5 == 0) {
                    serverLevel.sendParticles(new VoidGraspOptions(
                                    boss.getId(), -1, VoidGraspOptions.PULL_PULSE, 7.0F),
                            boss.getX(), boss.getY(), boss.getZ(),
                            1, 0.0D, 0.0D, 0.0D, 0.0D);
                    pullPlayers(serverLevel);
                }

                if (remainingTicks == GRASP_IMPACT_TICK) {
                    confirmCoverage(activeSkill,true);
                    performVoidGraspImpact(serverLevel);
                    if (queuedSynergySkill != null) {
                        boss.openSpecialComboBreakWindow(
                                boss.isVoidRage() ? 3 : 7
                        );
                    }
                }
            }

            case DARK_METEOR -> {
                for (int slot = 0; slot < meteorPositions.length; slot++) {
                    if (remainingTicks != RealityRules.darkMeteorImpactRemaining(slot)) continue;
                    if (slot == 0) confirmCoverage(activeSkill, true);
                    meteorImpact(serverLevel, slot);
                    meteorPositions[slot] = null;
                    break;
                }
            }

            case COUNTER_BURST -> {
                if (remainingTicks == Skill.COUNTER_BURST.duration) {
                    // One full-radius counter warning stays attached to a moving boss.
                    serverLevel.sendParticles(new CounterBurstOptions(
                                    boss.getId(), CounterBurstOptions.CHARGE, 3, 6.5F),
                            boss.getX(), boss.getY(), boss.getZ(),
                            1, 0.0D, 0.0D, 0.0D, 0.0D);
                }
                if (remainingTicks == COUNTER_IMPACT_TICK) {
                    confirmCoverage(activeSkill,true);
                    performCounterBurst(serverLevel);
                }
            }
        }

        remainingTicks--;
        if (activeSkill == Skill.SHIELD_RESTORATION && shieldRestorationVisual != null) {
            int step = shieldRestorationVisual.duration() - remainingTicks;
            if (remainingTicks <= 0) {
                shieldRestorationVisual.send(boss, ShieldRestorationVisualPacket.Stage.COMPLETE, step);
                shieldRestorationVisual = null;
            } else if (step % 3 == 0) {
                shieldRestorationVisual.send(boss, ShieldRestorationVisualPacket.Stage.ASSEMBLE, step);
            }
        }

        if (remainingTicks <= 0 && !com.bich.shenron.command.ForceSkillTest.active(boss)
                && !boss.usesPhase5Tactics()
                && boss.canUseFullPhase5Skills()
                && activeSkill != Skill.ABSOLUTE_ANNIHILATION
                && activeSkill != Skill.ABSOLUTE_COMMAND
                && !(activeSkill == Skill.GIANT_SWORD && (swordInterrupted
                    || (summonedGiantSword != null && summonedGiantSword.elapsed(0)
                        < com.bich.shenron.combat.ShenronSwordRules.END)))
                && boss.isAlive() && !boss.isAwakening() && !ShenronStunHandler.isStunned(boss)) {
            LivingEntity nextTarget = boss.getTarget();
            if (boss.isValidCombatTarget(nextTarget)) {
                Skill finished = activeSkill;
                if (finished == Skill.ABYSS_SCYTHE) com.bich.shenron.combat.ShenronScythe.stop(boss);
                // Complete cast-owned cleanup without dropping combat ownership.
                releaseGrabVictim();
                clearUnfinishedGiantSword();
                pendingLasers.clear();
                grabbedVictim = null;
                grabbed = false;
                activeCounterattack = false;
                activeAntiCheese = false;
                queuedSynergySkill = null;
                target = nextTarget;
                lastSkill = finished;
                Skill next = choosePhaseFiveSkill(nextTarget);
                if (next != null) {
                    // Repeated connector casts must restart their trigger timeline.
                    finishResonance(finished, true);
                    if(castCoverage!=null)castCoverage.finished(finished.name(),true,comboLanded||teleportLanded);
                    boss.stopTriggeredAnim("attack_controller", null);
                    activateSkill(next, false);
                    return;
                }
            }
        }

        if (remainingTicks <= 0 && queuedSynergySkill != null && !phase23AI()) {
            Skill followUp = queuedSynergySkill;
            queuedSynergySkill = null;

            // Combo Break: thoat khoi 8.5 block/mat duong nhin, hoac danh mot
            // don nang khi Shield vo trong cua so sau Grasp.
            boolean escaped = target == null
                    || !target.isAlive()
                    || boss.distanceTo(target) > 8.5D
                    || !boss.hasLineOfSight(target);
            boolean interrupted = boss.consumeSpecialComboInterrupted();

            if (!tacticalAI()) {
                if (!escaped && !interrupted) {
                    finishResonance(activeSkill, true);
                    activateSkill(followUp, true);
                }
            } else {
                boolean valid = boss.isAlive() && !boss.isAwakening()
                        && !boss.isUltimateCasting() && !ShenronStunHandler.isStunned(boss)
                        && boss.isValidCombatTarget(target);
                boolean same = valid && boss.getTarget() == target && target.getUUID().equals(comboTarget);
                boolean spatial = valid && ShenronTacticalRules.suitable(followUp.name(), situation(target));
                if (followUp == Skill.ABYSS_NOVA) spatial &= !escaped;
                boolean resource = followUp != Skill.BLACK_HOLE
                        || ShenronPhase3SkillSystem.canSpawnCloneBlackHole(boss);
                if (ShenronTacticalRules.canChain(boss.getCombatPhase(), castPhase, same,
                        isReady(followUp) && resource, valid, interrupted, comboLanded,
                        spatial, boss.tickCount, comboExpires)) {
                    releaseGrabVictim();
                    grabbedVictim = null;
                    boss.stopTriggeredAnim("attack_controller", null);
                    finishResonance(activeSkill, true);
                    activateSkill(followUp, true);
                }
            }
        }
    }

    @Override
    public void stop() {
        if (activeSkill == Skill.SKY_LASERS && boss.level() instanceof ServerLevel level)
            for (var laser : pendingLasers) sendSkyLaser(level, laser, SkyLaserPacket.Stage.CANCEL);
        if (activeSkill == Skill.DARK_METEOR && boss.level() instanceof ServerLevel level) {
            for (int slot = 0; slot < meteorPositions.length; slot++) {
                sendMeteor(level, slot, DarkMeteorOptions.CANCEL, 1, 0, 0);
                meteorPositions[slot] = null;
            }
        }
        if (shieldRestorationVisual != null) {
            shieldRestorationVisual.send(boss, ShieldRestorationVisualPacket.Stage.CANCEL,
                    Math.max(0, shieldRestorationVisual.duration() - remainingTicks));
            shieldRestorationVisual = null;
        }
        if (activeSkill == Skill.VOID_ORB) {
            ShenronPhase3SkillSystem.cancelVoidOrbCharge(boss);
            boss.stopTriggeredAnim("attack_controller", "void_orb");
        }
        if (areaCurseVisual != null) {
            if (boss.level() instanceof ServerLevel level)
                AreaCurseVisualPacket.send(level, boss, areaCurseVisual, boss.position(), AreaCurseVisualPacket.CANCELLED);
            areaCurseVisual = null;
        }
        if (judgment != null) {
            judgment.stop();
            judgment = null;
        }
        if (activeSkill == Skill.INHERITED_SLASH)
            boss.stopTriggeredAnim("attack_controller", InheritedSlashCut.CLIP);
        if (activeSkill != null) boss.endSocketCast();
        if (activeSkill == Skill.AIR_SLASH_BARRAGE)
            ShenronPhase3SkillSystem.cancelPendingBarrage(boss);
        if (activeSkill == Skill.PHASE3_BEAM && remainingTicks > 0) {
            beamVisual.clear();
            ShenronPhase3SkillSystem.cancelBeam(boss, beamVisualCastId);
        }
        if (activeSkill == Skill.PHASE5_MIRROR) closeMirrorVisual();
        if (activeSkill == Skill.REFLECT_SHIELD
                && remainingTicks > Skill.REFLECT_SHIELD.duration - ShenronTacticalRules.Phase3.REFLECT_TELEGRAPH)
            ShenronPhase3SkillSystem.stopReflectionWarning(boss);
        if(remainingTicks>0)com.bich.shenron.combat.ShenronPhase5Thunderstorm.clear(boss);
        boss.setPhase3AimPoint(null);
        if(boss.usesTacticalController())boss.setPhase2CommittedAim(null);
        boolean phase1Teleport=boss.isPhase1()&&activeSkill==Skill.VOID_TELEPORT;
        boolean completed = remainingTicks <= 0
                && boss.getCombatPhase() == castPhase && boss.isAlive() && !boss.isAwakening()
                && !boss.isUltimateCasting() && !ShenronStunHandler.isStunned(boss)
                && (activeSkill==Skill.ABSOLUTE_ANNIHILATION||activeSkill==Skill.CELESTIAL_ANNIHILATION
                    ||activeSkill==Skill.ABSOLUTE_COMMAND||boss.isValidCombatTarget(target)&&boss.getTarget()==target);
        boolean slashAfterTeleport = completed && activeSkill == Skill.VOID_TELEPORT && teleportLanded;
        finishResonance(activeSkill, remainingTicks <= 0 && boss.getCombatPhase() == castPhase
                && !(activeSkill == Skill.GIANT_SWORD && swordInterrupted)
                && !(activeSkill == Skill.GIANT_ARROW && giantArrowInterrupted));
        if(activeSkill!=null&&castCoverage!=null){
            if(castCoverage.state(activeSkill.name()).active)
                castCoverage.finished(activeSkill.name(),completed,comboLanded||teleportLanded);
            else if(!coverageRecorded)castCoverage.failed(activeSkill.name(),"NATIVE_START_REJECTED");
        }
        LivingEntity completedTarget = target;
        if(phase23AI()&&activeSkill!=null){
            boolean reacted=target!=null&&target.position().distanceToSqr(phase2CastTargetPosition)>.5;
            boss.getCombatBrain().finished(activeSkill.name(),completed&&coverageRecorded,
                    activeSkill==Skill.VOID_TELEPORT?teleportLanded:comboLanded,reacted,boss.tickCount);
        }
        if (completed && activeSkill == Skill.SKY_LASERS) {
            tacticalApproachUntilTick = boss.tickCount + 45;
            rangedSkillStreak = 0;
        }
        // Interrupting any Phase 1-3 cast must also release its triggered animation.
        if (activeSkill != null && !completed)
            boss.stopTriggeredAnim("attack_controller", null);
        if (activeSkill == Skill.ABSOLUTE_COMMAND) {
            com.bich.shenron.combat.ShenronAbsoluteCommand.abort(boss);
            boss.stopTriggeredAnim("attack_controller", null);
        }
        // Once released, the 140-tick inversion outlives the 40-tick pose;
        // a premature stop must instead revoke its field immediately.
        if (activeSkill == Skill.REALITY_INVERSION && remainingTicks > 0)
            com.bich.shenron.combat.RealityInversion.abort(boss);
        if (activeSkill == Skill.ABYSS_SCYTHE) com.bich.shenron.combat.ShenronScythe.stop(boss);
        if (activeSkill == Skill.TEMPORAL_DOMAIN) {
            com.bich.shenron.temporal.TemporalDomain.abortCharge(boss);
            boss.stopTriggeredAnim("attack_controller", null);
        }
        if (activeSkill == Skill.ABSOLUTE_ANNIHILATION) {
            com.bich.shenron.combat.ShenronPhase5AbsoluteAnnihilation.abortCharge(boss);
            boss.stopTriggeredAnim("attack_controller", null);
        }
        boolean interruptedSword = activeSkill == Skill.GIANT_SWORD && summonedGiantSword != null
                && summonedGiantSword.elapsed(0) < com.bich.shenron.combat.ShenronSwordRules.END;
        // The impact pose gets its own brief dissolve. Interrupted casts must
        // remove the sword immediately, never leave a blade stuck in the sky.
        clearUnfinishedGiantSword();

        if (activeSkill != null) {

            // Khoang nghi chung giua cac tuyet ky
            if(boss.isFinalRage()){
                boss.setPhase2GlobalSkillCooldown(0);
            } else if(completed&&(!boss.isShadowClone()||boss.isPhase5Mirror())){
                boss.setPhase2GlobalSkillCooldown(ShenronTacticalRules.recoveryAfter(activeSkill.name()));
            } else if (boss.isPhase5()) {
                boss.setPhase2GlobalSkillCooldown(0);
            } else if (activeCounterattack) {
                boss.setPhase2GlobalSkillCooldown(12);
            } else if (activeSkill == Skill.VOID_TELEPORT) {
                // Cho phep nhay lien tiep nhieu chuoi, van co nhip nghi nhe.
                boss.setPhase2GlobalSkillCooldown((boss.isVoidRage() ? 5 : 9)
                        + boss.getRandom().nextInt(9));
            } else if (boss.isVoidRage()) {
                boss.setPhase2GlobalSkillCooldown(10 + boss.getRandom().nextInt(19));
            } else {
                boss.setPhase2GlobalSkillCooldown(
                        (boss.hasAdvancedCombatSkills() ? 18 : 25) + boss.getRandom().nextInt(12));
            }

            lastSkill = activeSkill;

            // Consecutive ranged specials can hold Shenron at 20-40 blocks.
            // Give normal pursuit a movement window to re-enter close range.
            if (!boss.isPhase5() && rangedSkillStreak >= 2 && !boss.isShadowClone()
                    && target != null && target.isAlive()
                    && boss.distanceTo(target) > 9.5D) {
                tacticalApproachUntilTick = boss.tickCount + 45;
                rangedSkillStreak = 0;
            }
        }

        if (activeSkill == Skill.GIANT_SWORD) {
            boss.stopTriggeredAnim("attack_controller", null);
            if (interruptedSword) boss.setPhase2GlobalSkillCooldown(16);
        }
        if (activeSkill == Skill.INJURY_PUNCH) {
            com.bich.shenron.combat.ShenronPhase5InjuryPunch.cancel(boss);
            boss.stopTriggeredAnim("attack_controller", null);
        }
        releaseGrabVictim();
        activeSkill = null;
        castCoverage = null;
        ACTIVE_SKILLS.remove(boss);
        boss.setPhase2SkillCasting(false);
        boss.setPhase2FlightMovementLocked(false);
        pendingSkill = null;
        queuedSynergySkill = null;
        target = null;
        remainingTicks = 0;
        activeCounterattack = false;
        activeAntiCheese = false;
        pendingCounterattack = false;
        pendingAntiCheese = false;
        activeSynergyFinisher = false;
        grabbedVictim = null;
        grabbed = false;
        grabThrowDirection = Vec3.ZERO;
        swordInterrupted = false;
        giantSwordLockedDirection = Vec3.ZERO;
        giantArrowInterrupted = false;
        lasersRemaining = 0;
        lasersFired = 0;
        pendingLasers.clear();
        boss.consumeSpecialComboInterrupted();
        comboTarget = null;
        comboLanded = teleportLanded = false;
        if(phase1Teleport
                &&!com.bich.shenron.command.ForceSkillTest.active(boss))
            boss.phase1TeleportFinished(completed&&slashAfterTeleport,phase1EscapeCast);
        else if (slashAfterTeleport&&!phase23AI()) boss.queueTacticalSlash(completedTarget);
        phase1EscapeCast=false;
    }

    private void closeMirrorVisual() {
        if (mirrorVisualCast == Long.MIN_VALUE) return;
        Phase5MirrorVisualPacket.emit(boss, Phase5MirrorVisualPacket.Stage.CANCEL, mirrorVisualCast);
        mirrorVisualCast = Long.MIN_VALUE;
    }

    private void performCounterBurst(ServerLevel level) {
        // A single client mesh replaces 164 scattered particle requests. The
        // visual expands; the actual damage is still one server-side AoE hit.
        level.sendParticles(new CounterBurstOptions(
                        boss.getId(), CounterBurstOptions.IMPACT, 3, 6.5F),
                boss.getX(), boss.getY(), boss.getZ(),
                1, 0.0D, 0.0D, 0.0D, 0.0D);
        playSound(SoundEvents.GENERIC_EXPLODE);
        damagePlayersInRadius(level, boss.position(), 6.5D, 1.55F, 2.8D);
        boss.grantSpecialHpProtection(8);
        level.sendParticles(new CounterBurstOptions(
                        boss.getId(), CounterBurstOptions.HP_PROTECTION, 3, 1.6F),
                boss.getX(), boss.getY(), boss.getZ(),
                1, 0.0D, 0.0D, 0.0D, 0.0D);
    }

    // =====================================
    // 6. VOID TELEPORT
    // =====================================

    private void performVoidTeleport(ServerLevel level, boolean finalHop) {
        if (target == null || !target.isAlive()
                || (target instanceof Player player
                && (player.isCreative() || player.isSpectator()))) {
            return;
        }

        Vec3 destination = findSafeTeleportDestination(level, target);
        if (destination == null) {
            // A missed hop is not allowed to clip into solid blocks. The
            // final scheduled hop still concludes the cast's protection rule.
            if (finalHop) boss.grantSpecialHpProtection(8);
            return;
        }

        Vec3 departure = boss.position();
        float visualRadius = Mth.clamp(boss.getBbWidth() * 1.45F, 0.9F, 1.8F);
        float visualHeight = Mth.clamp(boss.getBbHeight(), 1.8F, 4.5F);
        spawnVoidTeleportVfx(level, departure, VoidTeleportOptions.DEPARTURE,
                visualRadius, visualHeight);
        spawnVoidTeleportVfx(level, departure, VoidTeleportOptions.AFTERIMAGE,
                visualRadius, visualHeight);
        level.sendParticles(VOID_TELEPORT_VIOLET_DUST,
                departure.x, departure.y + visualHeight * 0.48D, departure.z,
                7, visualRadius * 0.35D, visualHeight * 0.31D,
                visualRadius * 0.35D, 0.016D);
        level.sendParticles(ParticleTypes.END_ROD,
                departure.x, departure.y + visualHeight * 0.48D, departure.z,
                2, visualRadius * 0.20D, visualHeight * 0.20D,
                visualRadius * 0.20D, 0.01D);

        boss.teleportTo(destination.x, destination.y, destination.z);
        if (boss.position().distanceToSqr(destination) < .25) resonanceImpact(Skill.VOID_TELEPORT, boss.position());
        confirmCoverage(Skill.VOID_TELEPORT,boss.position().distanceToSqr(destination)<0.25D);
        if (tacticalAI() && finalHop) teleportLanded = boss.position().distanceToSqr(destination) < 0.25D;
        boss.setDeltaMovement(Vec3.ZERO);
        boss.getNavigation().stop();
        boss.getLookControl().setLookAt(target, 60.0F, 60.0F);
        Vec3 arrival = boss.position();
        spawnVoidTeleportVfx(level, arrival, VoidTeleportOptions.ARRIVAL_RING,
                visualRadius, visualHeight);
        spawnVoidTeleportVfx(level, arrival, VoidTeleportOptions.RIBBON,
                visualRadius, visualHeight);
        level.sendParticles(VOID_TELEPORT_VIOLET_DUST,
                arrival.x, arrival.y + visualHeight * 0.49D, arrival.z,
                12, visualRadius * 0.55D, visualHeight * 0.33D,
                visualRadius * 0.55D, 0.025D);

        playSound(SoundEvents.ENDERMAN_TELEPORT);
        if (finalHop) {
            if (boss.distanceToSqr(target) <= 25.0D
                    && ShenronCombatDamage.hit(
                    boss, target, ShenronCombatDamage.Kind.PHYSICAL, 1.75F
            )) {
                spawnVoidTeleportVfx(level, target.position(),
                        VoidTeleportOptions.FINISH_FLASH,
                        visualRadius * 0.9F, visualHeight);
                target.knockback(
                        1.2D,
                        boss.getX() - target.getX(),
                        boss.getZ() - target.getZ()
                );
                boss.markSilverAfterglow(target, 36, 0.75F);
            }
            boss.grantSpecialHpProtection(8);
        }
    }

    private static void spawnVoidTeleportVfx(ServerLevel level, Vec3 origin,
                                             int style, float radius, float height) {
        level.sendParticles(new VoidTeleportOptions(style, radius, height),
                origin.x, origin.y, origin.z, 1, 0, 0, 0, 0);
    }

    private Vec3 findSafeTeleportDestination(ServerLevel level, LivingEntity victim) {
        // Chon vi tri quanh nguoi choi, thay doi moi hop; khong bam sat lung.
        boolean phase1=boss.isPhase1();boolean phase2=phase23AI();
        Vec3 look = phase1||phase2?boss.position().subtract(victim.position()):victim.getLookAngle();
        Vec3 behind = new Vec3(phase1||phase2?look.x:-look.x, 0.0D, phase1||phase2?look.z:-look.z);
        if (behind.lengthSqr() < 0.0001D) {
            behind = new Vec3(0.0D, 0.0D, 1.0D);
        }
        double baseAngle = Math.atan2(behind.z, behind.x);
        Vec3 predictedCenter = predictTargetPosition(victim, 2.0D);
        if(phase1&&!boss.hasLineOfSight(victim)&&boss.getPhase1LastSeen()!=null)
            predictedCenter=boss.getPhase1LastSeen();
        double minDistance=phase1?(phase1EscapeCast?9D:2.0D):TELEPORT_MIN_DISTANCE;
        double maxDistance=phase1?(phase1EscapeCast?12D:3.2D):TELEPORT_MAX_DISTANCE;
        if(phase2&&phase2EscapeCast){minDistance=9;maxDistance=12;}
        int targetFeetY = Mth.floor(victim.getY());

        for (int attempt = 0; attempt < 24; attempt++) {
            // Quet nhieu goc quanh muc tieu thay vi thu mot diem duy nhat.
            double angle = baseAngle + (attempt % 8) * (Math.PI / 4.0D)
                    + boss.getRandom().nextDouble() * 0.30D;
            double radius = minDistance + 0.25D
                    + boss.getRandom().nextDouble()
                    * (maxDistance - minDistance - 0.25D);
            double x = predictedCenter.x + Math.cos(angle) * radius;
            double z = predictedCenter.z + Math.sin(angle) * radius;

            double dx = x - victim.getX();
            double dz = z - victim.getZ();
            double horizontalDistanceSq = dx * dx + dz * dz;
            if (horizontalDistanceSq < minDistance * minDistance
                    || horizontalDistanceSq > maxDistance * maxDistance) {
                continue;
            }

            for (int offset : TELEPORT_HEIGHT_OFFSETS) {
                int y = targetFeetY + offset;
                if (y <= level.getMinBuildHeight()
                        || y + boss.getBbHeight() >= level.getMaxBuildHeight()
                        || boss.distanceToSqr(x, y, z) < 4.0D) {
                    continue;
                }

                BlockPos feet = BlockPos.containing(x, y, z);
                BlockPos floor = feet.below();
                if (!ChunkAvailability.hasChunk(level, feet)
                        || !level.getWorldBorder().isWithinBounds(feet)
                        // A flying boss can blink into clear air; Phase 1 still needs a floor.
                        || ((tacticalAI() ? !boss.isAirborne() : !boss.isPhase2())
                        && !level.getBlockState(floor).isFaceSturdy(level, floor, Direction.UP))
                        || !level.getFluidState(feet).isEmpty()
                        || !level.getFluidState(feet.above()).isEmpty()) {
                    continue;
                }

                AABB destinationBox = boss.getBoundingBox().move(
                        x - boss.getX(),
                        y - boss.getY(),
                        z - boss.getZ()
                );
                if (com.bich.shenron.world.altar.AltarEncounter.fits(boss, level, destinationBox)
                        && (!tacticalAI() || (level.getWorldBorder().isWithinBounds(destinationBox)
                        && ChunkAvailability.hasChunks(level, BlockPos.containing(destinationBox.minX, destinationBox.minY, destinationBox.minZ),
                            BlockPos.containing(destinationBox.maxX, destinationBox.maxY, destinationBox.maxZ))
                        && !level.containsAnyLiquid(destinationBox)))
                        && (!(phase1||phase2) || (!level.getBlockState(floor).is(net.minecraft.tags.BlockTags.FIRE)
                            && !level.getBlockState(floor).is(net.minecraft.world.level.block.Blocks.MAGMA_BLOCK)
                            && !level.getBlockState(floor).is(net.minecraft.tags.BlockTags.CAMPFIRES)
                            && level.clip(new net.minecraft.world.level.ClipContext(new Vec3(x,y+boss.getEyeHeight(),z),
                                victim.getEyePosition(),net.minecraft.world.level.ClipContext.Block.COLLIDER,
                                net.minecraft.world.level.ClipContext.Fluid.NONE,boss)).getType()==net.minecraft.world.phys.HitResult.Type.MISS))
                        && level.noCollision(boss, destinationBox)
                        && !destinationBox.intersects(
                        victim.getBoundingBox().inflate(0.75D))) {
                    return new Vec3(x, y, z);
                }
            }
        }
        return null;
    }

    // =====================================
    // 7. ABYSS NOVA
    // =====================================

    private void performAbyssNova(ServerLevel level) {

        Vec3 center = boss.position();

        int visualStyle = activeSynergyFinisher
                ? (boss.isVoidRage() ? AbyssNovaOptions.RAGE_COMBO : AbyssNovaOptions.COMBO)
                : AbyssNovaOptions.NORMAL;
        // The visual ring is synchronized once; its expansion never adds hits.
        level.sendParticles(new AbyssNovaOptions(boss.getId(), visualStyle, 5.8F),
                center.x, center.y, center.z,
                1, 0.0D, 0.0D, 0.0D, 0.0D);
        level.sendParticles(NOVA_VIOLET_DUST,
                center.x, center.y + 1.15D, center.z,
                activeSynergyFinisher ? 72 : 48, 1.5D, 0.95D, 1.5D, 0.065D);
        level.sendParticles(NOVA_CYAN_DUST,
                center.x, center.y + 1.15D, center.z,
                activeSynergyFinisher ? 52 : 32, 1.5D, 0.95D, 1.5D, 0.052D);

        playSound(SoundEvents.GENERIC_EXPLODE);

        float damageMultiplier = activeSynergyFinisher
                ? (boss.isVoidRage() ? 2.00F : 1.85F)
                : 1.65F;
        double knockback = activeSynergyFinisher
                ? (boss.isVoidRage() ? 2.8D : 2.2D)
                : 1.5D;

        damagePlayersInRadius(
                level,
                center,
                5.8D,
                damageMultiplier,
                knockback
        );

        if (activeSynergyFinisher) {
            for (Player player : level.getEntitiesOfClass(
                    Player.class,
                    boss.getBoundingBox().inflate(5.0D, 3.0D, 5.0D),
                    candidate -> candidate.isAlive()
                            && !candidate.isCreative()
                            && !candidate.isSpectator()
            )) {
                double dx = player.getX() - center.x;
                double dz = player.getZ() - center.z;
                if (dx * dx + dz * dz > 25.0D) {
                    continue;
                }
                AltarEffects.apply(boss, player, new MobEffectInstance(
                        MobEffects.MOVEMENT_SLOWDOWN,
                        boss.isVoidRage() ? 60 : 40,
                        boss.isVoidRage() ? 1 : 0,
                        false,
                        true
                ));
            }
        }
        boss.grantSpecialHpProtection(8);
        // This eight-tick aura is visual only; HP protection remains unchanged.
        level.sendParticles(new AbyssNovaOptions(
                        boss.getId(), AbyssNovaOptions.HP_PROTECTION, 5.8F),
                center.x, center.y, center.z,
                1, 0.0D, 0.0D, 0.0D, 0.0D);
    }

    // =====================================
    // 8. VOID GRASP
    // =====================================

    private void pullPlayers(ServerLevel level) {

        int tetherCount = 0;

        for (Player player : boss.level().getEntitiesOfClass(
                Player.class,
                boss.getBoundingBox().inflate(7.0D),
                p -> p.isAlive()
                        && (!tacticalAI() || boss.isValidCombatTarget(p))
                        && !p.isCreative()
                        && !p.isSpectator()
        )) {

            if (!boss.hasLineOfSight(player)) {
                continue;
            }

            Vec3 direction = boss.position()
                    .subtract(player.position());

            if (direction.lengthSqr() < 4.0D) {
                continue;
            }

            Vec3 pull = new Vec3(
                    direction.x,
                    0,
                    direction.z
            ).normalize().scale(0.38D);

            player.push(pull.x, 0.06D, pull.z);

            // Dong bo van toc len client
            player.hurtMarked = true;

            // One short-lived ribbon per pulled player, capped for crowded
            // fights. Every eligible player is still pulled regardless of cap.
            if (tetherCount++ < 8) {
                level.sendParticles(new VoidGraspOptions(
                                boss.getId(), player.getId(), VoidGraspOptions.TETHER, 7.0F),
                        boss.getX(), boss.getY(), boss.getZ(),
                        1, 0.0D, 0.0D, 0.0D, 0.0D);
            }
        }
    }

    private void performVoidGraspImpact(ServerLevel level) {

        level.sendParticles(new VoidGraspOptions(
                        boss.getId(), -1, VoidGraspOptions.IMPACT, 3.0F),
                boss.getX(), boss.getY(), boss.getZ(),
                1, 0.0D, 0.0D, 0.0D, 0.0D);

        playSound(SoundEvents.BEACON_DEACTIVATE);

        boolean hitFocus = damagePlayersInRadius(
                level, boss.position(), 3.0D, 1.25F,
                queuedSynergySkill != null ? 0.45D : 2.0D);
        if (tacticalAI()) comboLanded = hitFocus;
        boss.grantSpecialHpProtection(8);
    }

    // =====================================
    // 9. DARK METEOR
    // =====================================

    private void syncMeteorWarnings(ServerLevel level, int playback) {
        int sampled = remainingTicks + 1;
        for (int slot = 0; slot < meteorPositions.length; slot++) {
            int untilImpact = RealityRules.darkMeteorTicksToImpact(slot, sampled);
            if (untilImpact <= 0) continue;
            int warning = Skill.DARK_METEOR.duration - RealityRules.darkMeteorImpactRemaining(slot);
            sendMeteor(level, slot, DarkMeteorOptions.WARNING, warning, warning - untilImpact, playback);
            if (untilImpact <= RealityRules.DARK_METEOR_FALL)
                sendMeteor(level, slot, DarkMeteorOptions.FALLING, RealityRules.DARK_METEOR_FALL,
                        RealityRules.DARK_METEOR_FALL - untilImpact, playback);
        }
    }

    public static void syncPausedMeteor(ServerLevel level, ShenronBossEntity boss) {
        if (level.getGameTime() % 4 != 0) return;
        var reference = ACTIVE_GOALS.get(boss);
        var goal = reference == null ? null : reference.get();
        if (goal != null && goal.activeSkill == Skill.DARK_METEOR) goal.syncMeteorWarnings(level, 0);
    }

    private void sendMeteor(ServerLevel level, int slot, int stage, int duration, int elapsed, int playback) {
        Vec3 at = meteorPositions[slot];
        if (at == null) return;
        var options = new DarkMeteorOptions(stage, slot, 2.8F, -1, boss.getId(), meteorCast, duration, elapsed, playback);
        var packet = new net.minecraft.network.protocol.game.ClientboundLevelParticlesPacket(options, true,
                at.x, at.y, at.z, 0, 0, 0, 0, 1);
        for (var player : level.players())
            if (player.distanceToSqr(at) < 48 * 48) player.connection.send(packet);
    }

    private void meteorImpact(ServerLevel level, int index) {

        Vec3 position = meteorPositions[index];

        if (position == null) {
            return;
        }
        resonanceImpact(Skill.DARK_METEOR, position);

        // One batched, original impact visual replaces the old 7 layers of
        // silver dust plus 90 generic particles. No change to gameplay.
        sendMeteor(level, index, DarkMeteorOptions.IMPACT, 15, 0, 0);

        level.playSound(
                null,
                position.x,
                position.y,
                position.z,
                SoundEvents.GENERIC_EXPLODE,
                SoundSource.HOSTILE,
                1.2F,
                0.7F
        );

        damagePlayersInRadius(
                level,
                position,
                2.8D,
                2.10F,
                1.0D
        );
        if (index == 2) {
            boss.grantSpecialHpProtection(8);
        }
    }

    // =====================================
    // 10. CAC HAM DUNG CHUNG
    // =====================================

    /** Skill 7: blink, catch between both palms, fly, compress, and throw. */
    private void tickThroatGrab(ServerLevel level) {
        LivingEntity victim = grabbedVictim;
        if (!boss.isValidCombatTarget(victim) || boss.isCombatSuppressed() || boss.getCombatPhase() != castPhase
                || grabbed && victim.getVehicle() != boss) {
            cancelThroatGrab();
            return;
        }

        int age = ThroatGrabPose.DURATION - remainingTicks;
        if (!grabbed) {
            if (boss.distanceTo(victim) > ShenronTacticalRules.Phase3.GRAB_RANGE || !boss.hasLineOfSight(victim)
                    || age == 0 && targetAngle(victim) > 45) {
                cancelThroatGrab();
                return;
            }
            Vec3 direction = victim.position().subtract(boss.position());
            if (direction.horizontalDistanceSqr() > .001) {
                grabThrowDirection = direction.multiply(1, 0, 1).normalize();
                grabLockedYaw = (float) Math.toDegrees(Math.atan2(-grabThrowDirection.x, grabThrowDirection.z));
            }
        }
        boss.setYRot(grabLockedYaw);
        boss.setYHeadRot(grabLockedYaw);
        boss.setYBodyRot(grabLockedYaw);
        boss.getNavigation().stop();
        if (!boss.isFinalRage()) boss.setDeltaMovement(Vec3.ZERO);
        boss.fallDistance = 0;
        boss.updateThroatGrabPose(age);

        if (age < ThroatGrabPose.CATCH) {
            if (age == 0) {
                spawnThroatGrabEffect(level, boss.position(), victim, ThroatGrabOptions.REACH);
                playSound(SoundEvents.PLAYER_ATTACK_SWEEP);
            }
            double gap = victim.position().subtract(boss.position()).horizontalDistance();
            double standOff = Math.max(.76 * boss.getScale(), (boss.getBbWidth() + victim.getBbWidth()) * .5 + .16);
            double step = Math.clamp((gap - standOff) / (ThroatGrabPose.CATCH - age), 0, .65);
            Vec3 dash = grabThrowDirection.scale(step);
            if (!com.bich.shenron.world.altar.AltarEncounter.fits(boss, level, boss.getBoundingBox().expandTowards(dash))) {
                cancelThroatGrab();
                return;
            }
            boss.move(MoverType.SELF, dash);
            return;
        }

        if (!grabbed) {
            Vec3 palm = boss.throatGrabPalm(boss.position(), grabLockedYaw, age);
            Vec3 start = victim.position();
            Vec3 neck = start.add(0, ThroatGrabPose.throatHeight(victim), 0);
            Vec3 gripDelta = neck.subtract(palm);
            if (boss.isVehicle() || victim.getVehicle() instanceof ShenronBossEntity
                    || gripDelta.horizontalDistanceSqr() > .62 * .62 || Math.abs(gripDelta.y) > 1.0
                    || !canCarryGrabbedVictim(level, victim, start.subtract(gripDelta))
                    || !victim.startRiding(boss, true)) {
                cancelThroatGrab();
                return;
            }
            // Vanilla puts a new rider in the standing pose, which changes a crouched player's neck height.
            boss.setThroatGrabOffset(start.add(0, ThroatGrabPose.throatHeight(victim), 0).subtract(palm));
            grabbed = true;
            playSound(SoundEvents.PLAYER_ATTACK_STRONG);
        }
        if (!canCarryGrabbedVictim(level, victim, boss.throatGrabFeet(victim, age))) {
            cancelThroatGrab();
            return;
        }
        boss.positionRider(victim);
        victim.fallDistance = 0;

        if (age < ThroatGrabPose.THROW) {
            // Keep the original ten damage pulses and healing rules.
            if (remainingTicks <= GRAB_DRAIN_FIRST_TICK
                    && remainingTicks >= GRAB_DRAIN_LAST_TICK
                    && (GRAB_DRAIN_FIRST_TICK - remainingTicks) % GRAB_DRAIN_INTERVAL == 0) {
                float stolenHealth = ShenronCombatDamage.hitPhase3Drain(boss, victim);
                if (stolenHealth > 0.0F) {
                    // Only a successful HP reduction creates a siphon pulse.
                    // Copies use a separate stage without the heal bloom.
                    spawnThroatGrabEffect(level, victim.position(), victim,
                            boss.isShadowClone() && !boss.isPhase5Mirror() ? ThroatGrabOptions.SIPHON_CLONE
                                    : ThroatGrabOptions.SIPHON);
                    if (!boss.isShadowClone() || boss.isPhase5Mirror()) {
                        boss.healFromDesignedMechanic(stolenHealth);
                        boss.healShield(stolenHealth);
                    }
                }
            }
        } else if (age == ThroatGrabPose.THROW) {
            confirmCoverage(Skill.THROAT_GRAB,true);
            // 18-24 blocks unless a wall, floor, or another obstacle interrupts.
            spawnThroatGrabEffect(level, boss.throatGrabPalm(boss.position(), grabLockedYaw, age), victim, ThroatGrabOptions.THROW);
            if(phase3AI())comboLanded=grabbed;
            releaseGrabVictim();
            ShenronThrowCollisionHandler.launch(boss, victim, grabThrowDirection,
                    18.0D + boss.getRandom().nextDouble() * 6.0D);
            playSound(SoundEvents.WITHER_SHOOT);
            if (!phase3AI()&&tacticalAI() && boss.isPhase3() && isReady(Skill.AIR_SLASH_BARRAGE)) {
                queuedSynergySkill = Skill.AIR_SLASH_BARRAGE;
                comboLanded = true;
                boss.openSpecialComboBreakWindow(boss.isVoidRage() ? 3 : 7);
            }
            grabbedVictim = null;
            remainingTicks = 1;
        }
    }

    private boolean canCarryGrabbedVictim(ServerLevel level, LivingEntity victim, Vec3 position) {
        BlockPos block = BlockPos.containing(position);
        if (!ChunkAvailability.hasChunk(level, block) || !level.getWorldBorder().isWithinBounds(block)
                || position.y < level.getMinBuildHeight() || position.y + victim.getBbHeight() >= level.getMaxBuildHeight())
            return false;
        Vec3 delta = position.subtract(victim.position());
        AABB box = victim.getBoundingBox();
        AABB sweptBody = box.deflate(1.0E-6);
        return com.bich.shenron.world.altar.AltarEncounter.fits(boss, level, box.expandTowards(delta))
                && !level.getBlockCollisions(victim, sweptBody.move(delta)).iterator().hasNext()
                && Entity.collideBoundingBox(victim, delta, sweptBody, level, List.of()).distanceToSqr(delta) < 1.0E-10;
    }

    private void releaseGrabVictim() {
        if (grabbedVictim != null && grabbedVictim.getVehicle() == boss) {
            grabbedVictim.stopRiding();
            grabbedVictim.fallDistance = 0;
        }
        if (activeSkill == Skill.THROAT_GRAB && boss.throatGrabAge(0) < ThroatGrabPose.THROW) boss.updateThroatGrabPose(-1);
        grabbed = false;
    }

    private void cancelThroatGrab() {
        releaseGrabVictim();
        boss.stopTriggeredAnim("attack_controller", null);
        remainingTicks = 1;
    }

    private void spawnThroatGrabEffect(ServerLevel level, Vec3 center, LivingEntity victim, int stage) {
        level.sendParticles(new ThroatGrabOptions(boss.getId(), victim.getId(), stage),
                center.x, center.y, center.z, 1, 0, 0, 0, 0);
    }

    private int countLivingClones() {
        if (!(boss.level() instanceof ServerLevel level)) return 0;
        return boss.getActivePhase2CloneCount(level);
    }

    private int countLivingPhase3Clones() {
        if (!(boss.level() instanceof ServerLevel level)) return 0;
        return boss.getActivePhase3CloneCount(level);
    }

    private boolean summonPhase3Shadows(ServerLevel level) {
        if (boss.isShadowClone() && !boss.isPhase5Mirror()) return false;
        // Phase 3 inherits the old two-shadow skill, but skill 8 must replace
        // those lesser copies rather than leaving six allied shadows active.
        for (ShenronBossEntity oldCopy : level.getEntitiesOfClass(
                ShenronBossEntity.class, boss.getBoundingBox().inflate(96.0D),
                copy -> copy.isAlive() && copy.isShadowClone()
                        && !copy.isPhase3Clone()
                        && !copy.isPhase5Mirror()
                        && boss.getUUID().equals(copy.getShadowOwnerUUID()))) {
            oldCopy.dissipateShadowClone();
        }
        boolean spawned=false;
        int slots = Math.max(0, 4 - countLivingPhase3Clones());
        for (int i = 0; i < slots; i++) {
            ShenronBossEntity shadow = ModEntities.SHENRON.get().create(level);
            if (shadow == null) continue;
            double angle = Math.PI * 2.0D * i / Math.max(1, slots);
            for (int attempt = 0; attempt < 10; attempt++) {
                double radius = 4.5D + attempt * 0.35D;
                double x = boss.getX() + Math.cos(angle + attempt * 0.31D) * radius;
                double z = boss.getZ() + Math.sin(angle + attempt * 0.31D) * radius;
                double y = boss.getY() + 1.0D + (i & 1) * 1.2D;
                BlockPos spawnPos = BlockPos.containing(x, y, z);
                if (!ChunkAvailability.hasChunk(level, spawnPos)
                        || !level.getWorldBorder().isWithinBounds(spawnPos)) continue;
                shadow.moveTo(x, y, z, boss.getYRot(), 0.0F);
                if (!level.noCollision(shadow)) continue;
                shadow.initializePhase3Clone(boss);
                if(phase3AI()){
                    shadow.getPersistentData().putInt("ShenronPhase3Role",i%3);
                    shadow.getPersistentData().putInt("ShenronPhase3Slot",i);
                }
                if (level.addFreshEntity(shadow)) {
                    spawned=true;
                    ArenaResonance.clusterImpact(boss, ArenaResonanceProfile.PHASE3_CLONES, shadow.position());
                    boss.registerPhase3Clone(shadow.getUUID());
                    // One mesh per successfully summoned clone instead of 60 rods.
                    level.sendParticles(new Phase3CloneOptions(
                                    shadow.getId(), Phase3CloneOptions.MATERIALIZE),
                            x, y, z, 1, 0.0D, 0.0D, 0.0D, 0.0D);
                    break;
                }
            }
        }
        return spawned;
    }

    private boolean targetHasAbsorption(LivingEntity candidate) {
        return candidate != null && candidate.isAlive()
                && candidate.getAbsorptionAmount() > 0.0F;
    }

    private boolean summonShadows(ServerLevel level) {
        if (boss.isShadowClone()) return false;
        boolean spawned=false;
        int slots = Math.max(0, 2 - countLivingClones());
        for (int i = 0; i < slots; i++) {
            ShenronBossEntity shadow = ModEntities.SHENRON.get().create(level);
            if (shadow == null) continue;
            for (int attempt = 0; attempt < 10; attempt++) {
                double angle = phase23AI()?i*Math.PI+attempt*.35:boss.getRandom().nextDouble() * Math.PI * 2.0D;
                double radius = 3.0D + boss.getRandom().nextDouble() * 3.0D;
                double x = boss.getX() + Math.cos(angle) * radius;
                double z = boss.getZ() + Math.sin(angle) * radius;
                double y = boss.getY() + 0.5D + boss.getRandom().nextDouble() * 2.0D;
                BlockPos spawnPos = BlockPos.containing(x, y, z);
                if (!ChunkAvailability.hasChunk(level, spawnPos)
                        || !level.getWorldBorder().isWithinBounds(spawnPos)) continue;
                shadow.moveTo(x, y, z, boss.getYRot(), 0.0F);
                if (!level.noCollision(shadow)) continue;
                shadow.initializeShadowClone(boss);
                if(phase23AI())shadow.getPersistentData().putInt("ShenronPhase2Flank",i&1);
                if (level.addFreshEntity(shadow)) {
                    spawned=true;
                    ArenaResonance.clusterImpact(boss, ArenaResonanceProfile.SHADOW_CLONES, shadow.position());
                    boss.registerPhase2Clone(shadow.getUUID());
                    // One ring + veil per successful spawn. No duplicate entities,
                    // temporary client-side visual models or copied projectiles.
                    level.sendParticles(ModParticles.SHADOW_CLONE_RING.get(),
                            x, shadow.getY() + 0.1D, z, 1, 0, 0, 0, 0);
                    level.sendParticles(ModParticles.SHADOW_CLONE_VEIL.get(),
                            x, shadow.getY() + 1.15D, z, 1, 0, 0, 0, 0);
                    level.sendParticles(ModParticles.SHADOW_CLONE_SHARD.get(),
                            x, shadow.getY() + 1.0D, z,
                            14, 0.55D, 1.0D, 0.55D, 0.035D);
                    level.playSound(null, x, y, z, SoundEvents.ILLUSIONER_CAST_SPELL,
                            SoundSource.HOSTILE, 0.8F, 0.72F + i * 0.12F);
                    break;
                }
            }
        }
        return spawned;
    }

    private void telegraphSkyLaser(ServerLevel level) {
        if (!boss.isValidCombatTarget(target)) return;
        // Lock a random point in the requested 10x10 area around the target.
        // The warning remains honest and each impact keeps the 0.2s cadence.
        Vec3 predicted = predictTargetPosition(target, LASER_WARNING_TICKS * 0.6D);
        lasersFired++;
        double x = predicted.x + (boss.getRandom().nextDouble() - 0.5D) * 10.0D;
        double z = predicted.z + (boss.getRandom().nextDouble() - 0.5D) * 10.0D;
        double groundY = target.getY();
        AABB warningBeam = new AABB(x - 0.9D, groundY - 1.5D, z - 0.9D,
                x + 0.9D, groundY + 23.0D, z + 0.9D);
        // A random warning outside the player's hitbox is not an attempted hit.
        UUID threatened = tacticalAI() && warningBeam.intersects(target.getBoundingBox())
                ? target.getUUID() : null;
        PendingLaser pending = new PendingLaser(
                new Vec3(x, groundY, z), boss.tickCount + LASER_WARNING_TICKS, threatened, lasersFired);
        pendingLasers.add(pending);
        spawnLaserWarning(level, pending, true);
    }

    private void tickPendingSkyLasers(ServerLevel level) {
        // A hit may synchronously stop this Goal and clear pendingLasers.
        for (PendingLaser pending : List.copyOf(pendingLasers)) {
            if (!pendingLasers.contains(pending)) continue;
            if (boss.tickCount >= pending.impactTick) {
                pendingLasers.remove(pending);
                var column = SkyLaserPacket.trace(level, boss, pending.position);
                resonanceImpact(Skill.SKY_LASERS, column.end());
                confirmCoverage(Skill.SKY_LASERS,true);
                if (tacticalAI() && pending.threatenedTarget != null
                        && boss.isValidCombatTarget(target)
                        && pending.threatenedTarget.equals(target.getUUID())) {
                    AABB beam = column.bounds(.9);
                    boss.getCombatMemory().resolveTelegraph(target.getUUID(), boss.tickCount,
                            !beam.intersects(target.getBoundingBox()));
                }
                SkyLaserPacket.send(level, boss.getId(), skyLaserCast, pending.slot, column,
                        level.getGameTime(), SkyLaserPacket.Stage.IMPACT);
                fireSkyLaser(level, column);
            } else if ((pending.impactTick - boss.tickCount) % 6 == 0) {
                spawnLaserWarning(level, pending, false);
            }
        }
    }

    private void spawnLaserWarning(ServerLevel level, PendingLaser pending, boolean initial) {
        sendSkyLaser(level, pending, SkyLaserPacket.Stage.WARNING);
        // Twelve lasers arrive 4 ticks apart; a 0.2-second sound for every
        // warning overlaps heavily. Keep one cue per three locked impacts.
        if (initial && lasersFired % 3 == 1) {
            level.playSound(null, pending.position.x, pending.position.y, pending.position.z,
                    SoundEvents.BEACON_DEACTIVATE, SoundSource.HOSTILE, 0.65F, 1.85F);
        }
    }

    private void sendSkyLaser(ServerLevel level, PendingLaser laser, SkyLaserPacket.Stage stage) {
        long deadline = level.getGameTime() + Math.max(0, laser.impactTick - boss.tickCount);
        SkyLaserPacket.send(level, boss.getId(), skyLaserCast, laser.slot,
                SkyLaserPacket.trace(level, boss, laser.position), deadline, stage);
    }

    private void fireSkyLaser(ServerLevel level, SkyLaserPacket.Column column) {
        double x = column.end().x;
        double z = column.end().z;
        double groundY = column.end().y;
        level.playSound(null, x, groundY, z, SoundEvents.LIGHTNING_BOLT_IMPACT,
                SoundSource.HOSTILE, 0.6F, 1.5F);
        AABB beam = column.bounds(.9);
        boolean hitSomething = false;
        for (LivingEntity hit : level.getEntitiesOfClass(LivingEntity.class, beam,
                boss::isValidCombatTarget)) {
            if (ShenronCombatDamage.hitLaser(boss, hit)) {
                boss.markSilverAfterglow(hit, 48, 0.85F);
                hitSomething = true;
            }
        }
        // Only the real Shenron recovers Shield, once per successful laser.
        if (hitSomething && (!boss.isShadowClone() || boss.isPhase5Mirror())) {
            boss.healShield(10.0F + boss.getMaxShield() * 0.02F);
            level.sendParticles(ModParticles.SKY_LASER_SPARK.get(),
                    boss.getX(), boss.getY() + 1.4D, boss.getZ(),
                    12, 0.5D, 0.7D, 0.5D, 0.04D);
        }
    }

    private void clearUnfinishedGiantSword() {
        if (summonedGiantSword != null && !summonedGiantSword.isRemoved()) {
            summonedGiantSword.beginDissolve();
        }
        summonedGiantSword = null;
    }

    private Vec3 resolveGiantSwordDirection(double predictionTicks) {
        Vec3 direction = target == null
                ? boss.getLookAngle()
                : predictTargetPosition(target, predictionTicks).subtract(boss.position());
        direction = new Vec3(direction.x, 0.0D, direction.z);
        if (direction.lengthSqr() < 0.001D) {
            Vec3 look = boss.getLookAngle();
            direction = new Vec3(look.x, 0.0D, look.z);
        }
        return direction.lengthSqr() < 0.001D
                ? new Vec3(0.0D, 0.0D, 1.0D) : direction.normalize();
    }

    private void inflictAreaCurse(ServerLevel level, Vec3 center) {
        AABB area = AreaCurseRules.bounds(center, boss.getBbHeight());
        for (LivingEntity victim : level.getEntitiesOfClass(LivingEntity.class, area,
                boss::isValidCombatTarget)) {
            AltarEffects.apply(boss, victim, new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN,
                    60, 9, false, true));
            AltarEffects.apply(boss, victim, new MobEffectInstance(MobEffects.WEAKNESS,
                    400, 9, false, true));
            ShenronStunHandler.stun(boss, victim, 60, 10);
            com.bich.shenron.combat.SkillMomentPacket.send(level, com.bich.shenron.combat.SkillMomentPacket.Kind.CONTROL_MARK,
                    boss.getId(), level.getGameTime(), victim.getId(), victim.position(), victim.position(),
                    Math.max(.35f, victim.getBbWidth() * .65f));

        }
        playSound(SoundEvents.BEACON_ACTIVATE);
    }

    private boolean damagePlayersInRadius(
            ServerLevel level,
            Vec3 center,
            double radius,
            float damageMultiplier,
            double knockback
    ) {

        boolean hitFocus = false;
        AABB area = new AABB(
                center.x - radius,
                center.y - 2.5D,
                center.z - radius,
                center.x + radius,
                center.y + 3.5D,
                center.z + radius
        );

        for (LivingEntity victim : level.getEntitiesOfClass(
                LivingEntity.class,
                area,
                boss::isValidCombatTarget
        )) {

            double dx = victim.getX() - center.x;
            double dz = victim.getZ() - center.z;

            if (dx * dx + dz * dz > radius * radius) {
                continue;
            }

            if (ShenronCombatDamage.hit(
                    boss, victim, ShenronCombatDamage.Kind.VOID_MAGIC,
                    damageMultiplier
            )) {

                if (victim == target) hitFocus = true;
                victim.knockback(
                        knockback,
                        center.x - victim.getX(),
                        center.z - victim.getZ()
                );

                victim.hurtMarked = true;
                int duration = switch (activeSkill) {
                    case ABYSS_NOVA, DARK_METEOR -> 48;
                    case VOID_GRASP, COUNTER_BURST -> 36;
                    default -> 0;
                };
                if (duration > 0) boss.markSilverAfterglow(victim, duration, 0.85F);
            }
        }
        return hitFocus;
    }

    private void spawnSilverRing(ServerLevel level, Vec3 center, double radius, int points) {
        for (int i = 0; i < points; i++) {
            double angle = 2.0D * Math.PI * i / points;
            level.sendParticles((i & 1) == 0 ? SILVER_SKILL_DUST : LASER_WARNING_DUST,
                    center.x + Math.cos(angle) * radius, center.y + 0.14D,
                    center.z + Math.sin(angle) * radius,
                    1, 0.0D, 0.02D, 0.0D, 0.0D);
        }
    }

    private void particles(
            ServerLevel level,
            Vec3 center,
            int count
    ) {

        level.sendParticles(
                SILVER_SKILL_DUST,
                center.x,
                center.y,
                center.z,
                count,
                0.8D, 0.8D, 0.8D,
                0.05D
        );

        level.sendParticles(
                ParticleTypes.END_ROD,
                center.x,
                center.y,
                center.z,
                count / 2,
                0.8D, 0.8D, 0.8D,
                0.08D
        );
    }

    /** Play the registered vanilla sound directly; avoid fragile Optional holder lookups. */
    private void playSound(SoundEvent sound) {
        boss.level().playSound(
                null,
                boss.getX(),
                boss.getY(),
                boss.getZ(),
                sound,
                SoundSource.HOSTILE,
                1.2F,
                0.8F
        );
    }

    /** Minecraft 1.21.1 exposes several SoundEvents as registered references. */
    private void playSound(Holder.Reference<SoundEvent> sound) {
        boss.level().playSound(
                null,
                boss.getX(),
                boss.getY(),
                boss.getZ(),
                sound,
                SoundSource.HOSTILE,
                1.2F,
                0.8F
        );
    }
}
