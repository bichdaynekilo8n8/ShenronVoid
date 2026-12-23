package com.bich.shenron.combat;

import com.bich.shenron.world.altar.ArenaResonance;
import com.bich.shenron.world.altar.ArenaResonanceProfile;

import com.bich.shenron.ShenronMod;
import com.bich.shenron.entity.LindverEntity;
import com.bich.shenron.entity.LindverShadeEntity;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.EntityTickEvent;
import org.joml.Vector3f;

import java.util.HashSet;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import static com.bich.shenron.combat.LindverShadowChainPacket.Cue;
import static com.bich.shenron.combat.LindverShadowChainPacket.Ray;

/**
 * Lindver Skill 4, 100 AI weight: a server-authoritative five-beat phantom chain.
 * Visual dashes use LindverShadeEntity with NO collisions or damage of their own.
 * Every line is locked at its stage's spawn tick and can be dodged afterward.
 * Physical hits are resolved once per shade at the corresponding impact tick;
 * the finisher additionally launches eight radial non-homing magical slashes.
 */
@EventBusSubscriber(modid = ShenronMod.MODID)
public final class LindverShadowChainSystem {
    public static final int SELECTION_WEIGHT = 100;
    public static final double FINISH_TICK = 94.0D;

    private static final String ACTIVE = "ShenronVoidLindverShadowChainActive";
    private static final String OLD_INVISIBLE = "ShenronVoidLindverShadowChainOldInvisible";
    private static final String OLD_NAME_VISIBLE = "ShenronVoidLindverShadowChainOldName";
    private static final String VISUALS = "ShenronVoidLindverShadowChainVisuals";
    private static final String IX = "ImpactX", IY = "ImpactY", IZ = "ImpactZ";
    private static final String LINES = "ShenronVoidLindverShadowChainLines";
    private static final String STAGE_AIM="ShenronVoidLindverShadowChainAim";
    private static final String BLADES = "ShenronVoidLindverShadowChainBlades";
    private static final String SEQUENCE = "ShenronVoidLindverShadowChainSequence";
    private static final String REWARDED = "ShenronVoidLindverShadowChainRewarded";
    private static final String X = "X";
    private static final String Y = "Y";
    private static final String Z = "Z";
    private static final String TX = "TX";
    private static final String TY = "TY";
    private static final String TZ = "TZ";
    private static final String DX = "DX";
    private static final String DZ = "DZ";
    private static final String DISTANCE = "Distance";
    private static final String AGE = "Age";
    private static final String HITS = "Hits";
    private static final String CAST = "Cast";
    private static final int BLADE_COUNT = 8;
    private static final int BLADE_TICKS = 8;
    // They begin 1.2 blocks from the center and travel the remaining 22.8.
    private static final double BLADE_SPEED = 2.85D;
    private static final double BLADE_WIDTH = 0.65D;
    private static final DustParticleOptions EDGE =
            new DustParticleOptions(new Vector3f(0.83F, 0.68F, 1.0F), 1.1F);

    private LindverShadowChainSystem() { }

    public static boolean isActive(LindverEntity caster) {
        return caster != null && caster.getPersistentData().getBoolean(ACTIVE);
    }

    public static int selectionWeight(ServerLevel level, LindverEntity caster,
                                      LivingEntity target) {
        return LindverCombatController.canBeginEarlySkill(level, caster, 4)
                && LindverTacticalAI.isEnemy(level, caster, target)
                && caster.distanceToSqr(target) <= 28.0D * 28.0D
                && caster.hasLineOfSight(target)
                && !caster.getPersistentData().getBoolean(ACTIVE)
                ? SELECTION_WEIGHT : 0;
    }

    /** The original boss disappears while its full-size mirage strikes. */
    public static boolean start(ServerLevel level, LindverEntity caster,
                                LivingEntity target) {
        if (!com.bich.shenron.command.ForceSkillTest.active(caster) && selectionWeight(level, caster, target) == 0) return false;
        CompoundTag data = caster.getPersistentData();
        data.putBoolean(OLD_INVISIBLE, caster.isInvisible());
        data.putBoolean(OLD_NAME_VISIBLE, caster.isCustomNameVisible());
        data.putBoolean(ACTIVE, true);
        data.putInt(SEQUENCE, data.getInt(SEQUENCE) + 1);
        data.remove(LINES);
        for(int stage=1;stage<=5;stage++)data.remove(STAGE_AIM+stage);
        caster.getNavigation().stop();
        caster.setInvisible(true);
        caster.setCustomNameVisible(false);
        caster.setCombatAnimationActive(true);
        caster.setEarlySkillPose(LindverEarlySkillRules.POSE_SHADOW_CHAIN);
        LindverRageSystem.onSkillCast(caster);
        Vec3 palm = CastingSockets.lindver(caster, "shadow_vanish", 0, CastingSockets.Socket.PALM_R).point();
        LindverShadowChainPacket.send(level, caster, data.getInt(SEQUENCE), Cue.SUMMON, 0, palm, List.of());
        level.playSound(null, caster.getX(), caster.getY(), caster.getZ(),
                SoundEvents.ENDERMAN_TELEPORT, SoundSource.HOSTILE, 1.2F, 0.65F);
        return true;
    }

    /** Called by Lindver's single attack clock, which already scales with HP loss. */
    public static void advance(ServerLevel level, LindverEntity caster, LivingEntity target,
                               double previous, double elapsed) {
        if (!caster.getPersistentData().getBoolean(ACTIVE)) return;
        if (!caster.isAlive() || caster.isRemoved() || ShenronStunHandler.isStunned(caster)
                || !LindverTacticalAI.isEnemy(level, caster, target)
                || LindverTacticalAI.adaptive(caster)
                && (caster.distanceToSqr(target)>28.0D*28.0D || !caster.hasLineOfSight(target))) {
            cancel(level, caster);
            return;
        }
        for (int stage = 1; stage <= 5; stage++) {
            if(LindverTacticalAI.adaptive(caster)&&!caster.getPersistentData().contains(STAGE_AIM+stage)
                    &&elapsed>=Math.max(0,LindverEarlySkillRules.stageHit(stage)-LindverSkillSelectionRules.SHADOW_WARNING_TICKS*caster.getAccelerationMultiplier()))
                warnStage(level,caster,target,stage);
            if (cross(previous, elapsed, LindverEarlySkillRules.stageSpawn(stage)))
                spawnStage(level, caster, target, stage);
            if (cross(previous, elapsed, LindverEarlySkillRules.stageHit(stage))) {
                Vec3 center = stage == 5 ? finisherPosition(caster, target) : null;
                damageStage(level, caster, target, stage);
                if (center != null) launchBlades(level, caster, center);
            }
        }
    }
    private static void warnStage(ServerLevel level,LindverEntity caster,LivingEntity target,int stage){
        Vec3 point=target.position().add(LindverTacticalAI.boundedLead(target,1));
        CompoundTag aim=new CompoundTag();aim.putDouble(X,point.x);aim.putDouble(Y,point.y);aim.putDouble(Z,point.z);
        aim.putFloat("Yaw",target.getYRot());caster.getPersistentData().put(STAGE_AIM+stage,aim);
        for(int i=0;i<8;i++){
            double angle=i*Math.PI/4;
            if (!caster.isPhaseFiveShadow()) level.sendParticles(EDGE,point.x+Math.cos(angle)*1.25,point.y+.15,point.z+Math.sin(angle)*1.25,1,0,0,0,0);
        }
    }

    /** The eight slashes radiate from the locked impact spot, never a dodging target. */
    private static Vec3 finisherPosition(LindverEntity caster, LivingEntity target) {
        ListTag lines = caster.getPersistentData().getList(LINES, Tag.TAG_COMPOUND);
        if (lines.isEmpty()) return null;
        CompoundTag line = lines.getCompound(0);
        return new Vec3(line.getDouble(IX), line.getDouble(IY), line.getDouble(IZ));
    }

    private static boolean cross(double previous, double elapsed, double moment) {
        return LindverEarlySkillRules.crossed(previous, elapsed, moment);
    }

    private static void spawnStage(ServerLevel level, LindverEntity caster,
                                   LivingEntity target, int stage) {
        CompoundTag data = caster.getPersistentData();
        Vec3 origin = target.position();
        // Use body yaw, not pitch-dependent look direction: looking straight
        // up or down must not rotate the four-sided formation unpredictably.
        double yaw = Math.toRadians(target.getYRot());
        if(LindverTacticalAI.adaptive(caster)&&data.contains(STAGE_AIM+stage)){
            CompoundTag aim=data.getCompound(STAGE_AIM+stage);
            origin=new Vec3(aim.getDouble(X),aim.getDouble(Y),aim.getDouble(Z));yaw=Math.toRadians(aim.getFloat("Yaw"));
        }
        Vec3 front = new Vec3(-Math.sin(yaw), 0.0D, Math.cos(yaw));
        Vec3 right = new Vec3(front.z, 0.0D, -front.x);
        ListTag lines = new ListTag();
        List<Ray> paths = new ArrayList<>(4);
        if (stage == 1) {
            addDash(level, caster, target, lines, paths, origin.add(front.scale(8.0D)),
                    origin.subtract(front.scale(7.0D)), false, stage);
        } else if (stage == 2) {
            addDash(level, caster, target, lines, paths, origin.subtract(front.scale(4.0D)),
                    origin.add(front.scale(6.0D)), false, stage);
        } else if (stage == 3) {
            for (int side : new int[] {-1, 1}) {
                Vec3 along = right.scale(side);
                addDash(level, caster, target, lines, paths, origin.add(along.scale(8.0D)),
                        origin.subtract(along.scale(7.0D)), true, stage);
            }
        } else if (stage == 4) {
            for (int f : new int[] {-1, 1}) {
                for (int s : new int[] {-1, 1}) {
                    Vec3 diagonal = front.scale(f).add(right.scale(s)).normalize();
                    addDash(level, caster, target, lines, paths, origin.add(diagonal.scale(8.0D)),
                            origin.subtract(diagonal.scale(7.0D)), true, stage);
                }
            }
        } else if (stage == 5) {
            // Prefer a dramatic high dive; in a lower chamber use the tallest
            // collision-free start rather than materializing inside the roof.
            for (double height : new double[] {10.0D, 7.0D, 5.0D, 3.0D}) {
                addDash(level, caster, target, lines, paths,
                        origin.add(0.0D, height, 0.0D),
                        origin.add(0.0D, 0.2D, 0.0D), false, stage);
                if (!lines.isEmpty()) break;
            }
        }
        data.put(LINES, lines);
        if (!lines.isEmpty()) {
            LindverShadowChainPacket.send(level, caster, data.getInt(SEQUENCE), Cue.DASH, stage, origin, paths);
            if (stage == 5) {
                level.playSound(null, target.getX(), target.getY(), target.getZ(),
                        SoundEvents.TRIDENT_THUNDER.value(),
                        SoundSource.HOSTILE, 1.35F, 0.72F);
            } else {
                level.playSound(null, target.getX(), target.getY(), target.getZ(),
                        SoundEvents.PLAYER_ATTACK_SWEEP,
                        SoundSource.HOSTILE, 0.95F, 1.2F + stage * 0.04F);
            }
        }
    }

    private static void addDash(ServerLevel level, LindverEntity caster,
                                LivingEntity target, ListTag lines, List<Ray> paths,
                                Vec3 from, Vec3 to, boolean shadow, int stage) {
        // A silhouette must not spawn inside blocks or attack through a wall.
        if (!LindverEarlySkillLifecycle.loaded(level, from, to, 1.0D)) return;
        AABB spawnBox = new AABB(from.x - 0.48D, from.y, from.z - 0.48D,
                from.x + 0.48D, from.y + 2.5D, from.z + 0.48D);
        if (!level.noCollision(caster, spawnBox)) return;
        Vec3 rayFrom = from.add(0.0D, 1.1D, 0.0D);
        HitResult wall = level.clip(new ClipContext(rayFrom, target.getEyePosition(),
                ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, caster));
        if (wall.getType() != HitResult.Type.MISS) return;
        Vec3 impactFeet = target.position().add(0.0D, stage == 5 ? 0.2D : 0.0D, 0.0D);
        if(LindverTacticalAI.adaptive(caster)&&caster.getPersistentData().contains(STAGE_AIM+stage)){
            CompoundTag aim=caster.getPersistentData().getCompound(STAGE_AIM+stage);
            impactFeet=new Vec3(aim.getDouble(X),aim.getDouble(Y)+(stage==5?.2:0),aim.getDouble(Z));
        }
        LindverShadeEntity visual = LindverShadeEntity.chainDash(level, caster, from, impactFeet, to,
                stage, shadow);
        if (visual == null) return;
        ListTag visuals = dataVisuals(caster);
        CompoundTag visualId = new CompoundTag();
        visualId.putUUID("Id", visual.getUUID());
        visuals.add(visualId);
        caster.getPersistentData().put(VISUALS, visuals);
        CompoundTag line = new CompoundTag();
        line.putDouble(X, from.x);
        line.putDouble(Y, from.y);
        line.putDouble(Z, from.z);
        line.putDouble(TX, to.x);
        line.putDouble(TY, to.y);
        line.putDouble(TZ, to.z);
        line.putDouble(IX, impactFeet.x);
        line.putDouble(IY, impactFeet.y + target.getBbHeight() * 0.48D);
        line.putDouble(IZ, impactFeet.z);
        lines.add(line);
        Vec3 locked = impactFeet.add(0, target.getBbHeight() * .48, 0);
        HitResult cover = level.clip(new ClipContext(rayFrom, locked,
                ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, caster));
        paths.add(new Ray(rayFrom, cover.getType() == HitResult.Type.MISS ? locked : cover.getLocation(), visual.getId()));
    }

    private static void damageStage(ServerLevel level, LindverEntity caster,
                                    LivingEntity target, int stage) {
        CompoundTag data = caster.getPersistentData();
        ListTag lines = data.getList(LINES, Tag.TAG_COMPOUND);
        Ray contact = null;
        if(!lines.isEmpty()) {
            CompoundTag first = lines.getCompound(0);
            ArenaResonance.impact(caster, ArenaResonanceProfile.LINDVER_SHADOW_CHAIN,
                    new Vec3(first.getDouble(IX), first.getDouble(IY), first.getDouble(IZ)));
            LindverCombatController.recordNativeRelease(caster,4);
        }
        for (int i = 0; i < lines.size(); i++) {
            if (!LindverTacticalAI.isEnemy(level, caster, target)) break;
            CompoundTag line = lines.getCompound(i);
            Vec3 from = new Vec3(line.getDouble(X), line.getDouble(Y), line.getDouble(Z));
            Vec3 to = new Vec3(line.getDouble(TX), line.getDouble(TY), line.getDouble(TZ));
            Vec3 strikeStart = from.add(0.0D, stage == 5 ? 0.5D : 1.1D, 0.0D);
            Vec3 strikeEnd = to.add(0.0D, stage == 5 ? 0.5D : 1.1D, 0.0D);
            AABB hitbox = target.getBoundingBox().inflate(0.58D);
            if (!hitbox.contains(strikeStart) && hitbox.clip(strikeStart, strikeEnd).isEmpty()) continue;
            if (!LindverEarlySkillLifecycle.loaded(level, strikeStart, strikeEnd, 0.6D)) continue;
            HitResult wall = level.clip(new ClipContext(strikeStart,
                    target.getBoundingBox().getCenter(),
                    ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, caster));
            if (wall.getType() != HitResult.Type.MISS) continue;
            double current = Math.max(0.0D, target.getHealth());
            double missing = Math.max(0.0D, target.getMaxHealth() - current);
            double amount = switch (stage) {
                case 1 -> 28.0D + 0.02D * current;
                case 2 -> 50.0D + 0.12D * missing;
                case 3 -> 36.0D + 0.08D * current;
                case 4 -> 50.0D + 0.08D * current;
                case 5 -> 200.0D + 0.25D * missing;
                default -> 0.0D;
            };
            float hit = (float) Math.min(Float.MAX_VALUE, amount);
            if (!dealSpellHit(caster, target,
                    caster.damageSources().mobAttack(caster), hit)) continue;
            rewardFirstHit(caster, data, data.getInt(SEQUENCE));
            if (contact == null) {
                AABB body = target.getBoundingBox();
                contact = new Ray(new Vec3(body.minX, body.minY, body.minZ),
                        new Vec3(body.maxX, body.maxY, body.maxZ), 0);
            }
            if (stage == 5) {
                Vec3 push = target.position().subtract(caster.position());
                Vec3 horizontal = new Vec3(push.x, 0.0D, push.z);
                if (horizontal.lengthSqr() < 0.001D)
                    horizontal = new Vec3(1.0D, 0.0D, 0.0D);
                horizontal = horizontal.normalize().scale(2.15D);
                Vec3 old = target.getDeltaMovement();
                target.setDeltaMovement(old.x + horizontal.x,
                        Math.max(0.95D, old.y + 0.95D), old.z + horizontal.z);
                target.hurtMarked = true;
            }
        }
        if (!lines.isEmpty() && data.getBoolean(ACTIVE)) {
            LindverShadowChainPacket.send(level, caster, data.getInt(SEQUENCE), Cue.RESOLVE, stage,
                    target.position(), contact == null ? List.of() : List.of(contact));
            if (contact != null) {
                Vec3 center = contact.from().lerp(contact.to(), .5);
                level.playSound(null, center.x, center.y, center.z,
                        SoundEvents.CHAIN_PLACE, SoundSource.HOSTILE, .58F, .73F + stage * .05F);
            }
        }
        data.remove(LINES);
    }

    /** Used on normal completion, lost targets and reload-safe cancellation. */
    public static void finish(ServerLevel level, LindverEntity caster, LivingEntity target) {
        CompoundTag data = caster.getPersistentData();
        if (!data.getBoolean(ACTIVE)) return;
        LindverShadowChainPacket.send(level, caster, data.getInt(SEQUENCE), Cue.END, 0,
                caster.position().add(0, 1.1, 0), List.of());
        caster.setInvisible(data.getBoolean(OLD_INVISIBLE));
        caster.setCustomNameVisible(data.getBoolean(OLD_NAME_VISIBLE));
        data.remove(ACTIVE);
        for(int stage=1;stage<=5;stage++)data.remove(STAGE_AIM+stage);
        data.remove(OLD_INVISIBLE);
        data.remove(OLD_NAME_VISIBLE);
        data.remove(LINES);
        removeVisuals(level, caster);
        if (LindverTacticalAI.isEnemy(level, caster, target))
            LindverTacticalAI.blinkNear(level, caster, target, true);
    }

    public static void cancel(ServerLevel level, LindverEntity caster) {
        finish(level, caster, null);
        caster.getPersistentData().remove(BLADES);
        removeVisuals(level, caster);
    }

    private static ListTag dataVisuals(LindverEntity caster) {
        return caster.getPersistentData().getList(VISUALS, Tag.TAG_COMPOUND);
    }

    private static void removeVisuals(ServerLevel level, LindverEntity caster) {
        ListTag visuals = dataVisuals(caster);
        for (int i = 0; i < visuals.size(); i++) {
            CompoundTag entry = visuals.getCompound(i);
            if (entry.hasUUID("Id") && level.getEntity(entry.getUUID("Id")) instanceof LindverShadeEntity shade
                    && shade.isChainOwnedBy(caster)) shade.discard();
        }
        caster.getPersistentData().remove(VISUALS);
    }

    /** Eight separate radial slashes, each flying up to 24 blocks from impact. */
    private static void launchBlades(ServerLevel level, LindverEntity caster, Vec3 center) {
        if (!caster.isAlive()) return;
        ListTag blades = new ListTag();
        for (int i = 0; i < BLADE_COUNT; i++) {
            double angle = i * Math.PI * 2.0D / BLADE_COUNT;
            double dx = Math.cos(angle);
            double dz = Math.sin(angle);
            // Start clear of the target struck by the downward spear slam.
            Vec3 from = center.add(dx * 1.2D, 0.0D, dz * 1.2D);
            CompoundTag blade = new CompoundTag();
            blade.putDouble(X, from.x);
            blade.putDouble(Y, from.y);
            blade.putDouble(Z, from.z);
            blade.putDouble(DX, dx);
            blade.putDouble(DZ, dz);
            blade.putDouble(DISTANCE, 1.2D);
            blade.putInt(AGE, 0);
            blade.putInt(CAST, caster.getPersistentData().getInt(SEQUENCE));
            blade.put(HITS, new ListTag());
            blades.add(blade);
        }
        caster.getPersistentData().put(BLADES, blades);
        if (!caster.isPhaseFiveShadow()) level.sendParticles(ParticleTypes.EXPLOSION,
                center.x, center.y, center.z, 3, 1.0D, 0.7D, 1.0D, 0.04D);
        if (!caster.isPhaseFiveShadow()) level.sendParticles(EDGE, center.x, center.y, center.z,
                14, 1.0D, 0.8D, 1.0D, 0.1D);
        level.playSound(null, center.x, center.y, center.z,
                SoundEvents.TRIDENT_RIPTIDE_3.value(), SoundSource.HOSTILE, 1.8F, 0.68F);
    }

    public static boolean hasPendingEffects(LindverEntity caster) {
        return !caster.getPersistentData().getList(BLADES, Tag.TAG_COMPOUND).isEmpty();
    }

    @SubscribeEvent
    public static void tickBlades(EntityTickEvent.Post event) {
        if (!(event.getEntity() instanceof LindverEntity caster)
                || !(caster.level() instanceof ServerLevel level)) return;
        CompoundTag data = caster.getPersistentData();
        if (!data.contains(BLADES, Tag.TAG_LIST)) return;
        if (!caster.isAlive()) {
            data.remove(BLADES);
            return;
        }
        ListTag saved = data.getList(BLADES, Tag.TAG_COMPOUND);
        ListTag next = new ListTag();
        List<Ray> segments = new ArrayList<>(BLADE_COUNT);
        for (int i = 0; i < saved.size(); i++) {
            CompoundTag blade = saved.getCompound(i);
            int age = blade.getInt(AGE);
            if (age >= BLADE_TICKS) continue;
            Vec3 from = new Vec3(blade.getDouble(X), blade.getDouble(Y), blade.getDouble(Z));
            Vec3 direction = new Vec3(blade.getDouble(DX), 0.0D, blade.getDouble(DZ));
            if (!Double.isFinite(from.x) || !Double.isFinite(from.y)
                    || !Double.isFinite(from.z) || !Double.isFinite(direction.x)
                    || !Double.isFinite(direction.z) || direction.lengthSqr() < 0.99D)
                continue;
            double traveled = blade.getDouble(DISTANCE);
            double step = Math.min(24.0D - traveled,
                    BLADE_SPEED * caster.getAccelerationMultiplier());
            if (step <= 0.0D) continue;
            Vec3 to = from.add(direction.scale(step));
            if (!LindverEarlySkillLifecycle.loaded(level, from, to, BLADE_WIDTH + 0.55D)) continue;
            HitResult wall = level.clip(new ClipContext(from, to,
                    ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, caster));
            Vec3 stop = wall.getType() == HitResult.Type.MISS ? to : wall.getLocation();
            ListTag seenTag = blade.getList(HITS, Tag.TAG_STRING);
            Set<String> seen = new HashSet<>();
            for (int j = 0; j < seenTag.size(); j++) seen.add(seenTag.getString(j));
            AABB path = new AABB(from, stop).inflate(BLADE_WIDTH + 0.55D);
            for (LivingEntity victim : level.getEntitiesOfClass(LivingEntity.class, path,
                    entity -> LindverTacticalAI.isEnemy(level, caster, entity))) {
                String id = victim.getUUID().toString();
                AABB collider = victim.getBoundingBox().inflate(BLADE_WIDTH);
                if (seen.contains(id) || (!collider.contains(from) && collider.clip(from, stop).isEmpty())) continue;
                HitResult blocked = level.clip(new ClipContext(from,
                        victim.getBoundingBox().getCenter(),
                        ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, caster));
                if (blocked.getType() != HitResult.Type.MISS) continue;
                seen.add(id);
                seenTag.add(StringTag.valueOf(id));
                double maxHp = Math.max(0.0D, victim.getMaxHealth());
                float magic = (float) Math.min(Float.MAX_VALUE, 20.0D + 0.04D * maxHp);
                if (dealSpellHit(caster, victim,
                        caster.damageSources().source(DamageTypes.MAGIC, caster), magic)) {
                    rewardFirstHit(caster, data, blade.getInt(CAST));
                    Vec3 spot = victim.getBoundingBox().getCenter();
                    if (!caster.isPhaseFiveShadow()) level.sendParticles(ParticleTypes.ENCHANTED_HIT,
                            spot.x, spot.y, spot.z, 18, 0.4D, 0.45D, 0.4D, 0.08D);
                }
            }
            segments.add(new Ray(from, stop, 0));
            if (wall.getType() != HitResult.Type.MISS) continue;
            blade.putDouble(X, to.x);
            blade.putDouble(Y, to.y);
            blade.putDouble(Z, to.z);
            blade.putDouble(DISTANCE, traveled + step);
            blade.putInt(AGE, age + 1);
            if (age + 1 < BLADE_TICKS && traveled + step < 24.0D - 0.0001D)
                next.add(blade);
        }
        if (!segments.isEmpty()) LindverShadowChainPacket.send(level, caster, data.getInt(SEQUENCE),
                Cue.BLADES, 5, segments.getFirst().from(), segments);
        if (next.isEmpty()) data.remove(BLADES);
        else data.put(BLADES, next);
    }

    /** Each simultaneous shade and each individual blade can hit separately. */
    private static boolean dealSpellHit(LindverEntity caster, LivingEntity victim,
                                        DamageSource source, float amount) {
        if (!Float.isFinite(amount) || amount <= 0.0F || !victim.isAlive()) return false;
        int oldFrames = victim.invulnerableTime;
        victim.invulnerableTime = 0;
        try {
            return LindverCombatController.dealAttributedDamage(caster, victim, source, amount);
        } finally {
            victim.invulnerableTime = Math.max(oldFrames, victim.invulnerableTime);
        }
    }

    private static void rewardFirstHit(LindverEntity caster, CompoundTag data, int cast) {
        if (cast > 0 && data.getInt(REWARDED) != cast) {
            data.putInt(REWARDED, cast);
            LindverRageSystem.onSkillHit(caster);
        }
    }
}

