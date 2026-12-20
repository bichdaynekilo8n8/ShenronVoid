package com.bich.shenron.combat;

import com.bich.shenron.ShenronMod;
import com.bich.shenron.combat.LindverDragonVolleyPacket.Cue;
import com.bich.shenron.combat.LindverDragonVolleyPacket.Shot;
import com.bich.shenron.combat.LindverDragonVolleyPacket.State;
import com.bich.shenron.entity.LindverEntity;
import com.bich.shenron.registry.ModDamageTypes;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.EntityTickEvent;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Skill 3: 60-tick windup, exactly six simultaneous Dragon's Breath orbs in
 * a random 24-degree TOTAL cone, then individual 5x5x5 non-destructive magic bursts.
 * A burst leaves a 5x5 Dragon's Breath zone for 100 ticks (five seconds).
 * Zone damage is Void every ten game ticks, once per target across overlaps.
 *
 * All projectiles and zones are server-authoritative, stored in Lindver NBT,
 * and are deliberately NOT homing. No block changes or vanilla explosions.
 */
@EventBusSubscriber(modid = ShenronMod.MODID)
public final class LindverDragonVolleySystem {
    public static final int SKILL_THREE_WEIGHT = 400;
    public static final int CHARGE_TICKS = 60;
    static final int RELEASE_ANIMATION_START = 50;
    public static final int VOLLEY_COUNT = 6;
    public static final int BREATH_ZONE_TICKS = 100;
    private static final int ZONE_HIT_INTERVAL = 10;
    private static final int PROJECTILE_LIFETIME = 40;
    public static final double SPEED = 2.15D;
    private static final double HALF_EXPLOSION = 2.5D;
    private static final double ORB_COLLISION_RADIUS = 0.48D;
    private static final double SELECTION_RANGE = 64.0D;
    private static final double CONE_HALF_ANGLE_RADIANS = Math.toRadians(12.0D);
    private static final String ORBS_KEY = "ShenronVoidLindverDragonOrbs";
    private static final String CLOUDS_KEY = "ShenronVoidLindverDragonClouds";
    private static final String VOLLEY_SEQUENCE = "ShenronVoidLindverDragonVolleySequence";
    private static final String REWARDED_VOLLEYS = "ShenronVoidLindverDragonRewardedVolleys";
    private static final String CLOUD_HITS = "ShenronVoidLindverDragonCloudLastHits";
    private static final String RAGE_REWARDED = "ShenronVoidLindverDragonRageVolley";
    private static final String X = "X";
    private static final String Y = "Y";
    private static final String Z = "Z";
    private static final String DX = "DX";
    private static final String DY = "DY";
    private static final String DZ = "DZ";
    private static final String AGE = "Age";
    private static final String DISTANCE = "Distance";
    private static final String SLOT = "Slot";
    private static final String VOLLEY = "Volley";
    private static final String START = "Start";
    private static final String END = "End";

    private LindverDragonVolleySystem() {}

    public static int selectionWeight(ServerLevel level, LindverEntity boss,
                                      LivingEntity target) {
        return LindverCombatController.canBeginEarlySkill(level, boss, 3)
                && LindverTacticalAI.isEnemy(level, boss, target)
                && boss.distanceToSqr(target) <= SELECTION_RANGE * SELECTION_RANGE
                && boss.hasLineOfSight(target)
                && !boss.getPersistentData().contains(ORBS_KEY, Tag.TAG_LIST)
                ? SKILL_THREE_WEIGHT : 0;
    }

    /** Before lock: lead slightly, but after release all six vectors are fixed. */
    public static Vec3 computeDirection(LindverEntity boss, LivingEntity target) {
        Vec3 from = CastingSockets.lindver(boss, "dragon_release", CHARGE_TICKS - RELEASE_ANIMATION_START, CastingSockets.Socket.MOUTH).point();
        Vec3 motion = target.getDeltaMovement();
        Vec3 lead = new Vec3(motion.x * 2.0D, motion.y * 1.5D, motion.z * 2.0D);
        if (lead.lengthSqr() > 1.44D) lead = lead.normalize().scale(1.2D);
        Vec3 delta = target.getBoundingBox().getCenter().add(lead).subtract(from);
        return delta.lengthSqr() < 0.01D ? boss.getLookAngle().normalize() : delta.normalize();
    }

    /** Occasional clock samples let a late-tracking client reconstruct the current charge. */
    public static void emitCharge(ServerLevel level, LindverEntity boss, double elapsed) {
        int tick = (int) elapsed;
        if (tick != 1 && tick % 8 != 0) return;
        boolean releasing = tick >= RELEASE_ANIMATION_START;
        Vec3 mouth = CastingSockets.lindver(boss, releasing ? "dragon_release" : "dragon_charge",
                releasing ? boss.earlyPoseAge(0) : boss.earlyPoseAge(0) % RELEASE_ANIMATION_START, CastingSockets.Socket.MOUTH).point();
        LindverDragonVolleyPacket.send(level, boss, boss.getPersistentData().getInt(VOLLEY_SEQUENCE) + 1,
                Cue.CHARGE, tick, mouth, Vec3.ZERO, List.of());
    }

    /** Six projectiles are created in one invocation and one server tick. */
    public static void launchVolley(ServerLevel level, LindverEntity boss, Vec3 locked) {
        if (!boss.isAlive() || boss.level() != level || ShenronStunHandler.isStunned(boss)
                || boss.getPersistentData().contains(ORBS_KEY, Tag.TAG_LIST)
                || !Double.isFinite(locked.x)
                || !Double.isFinite(locked.y) || !Double.isFinite(locked.z)
                || locked.lengthSqr() < 0.01D) return;

        CompoundTag data = boss.getPersistentData();
        int volleyId = data.getInt(VOLLEY_SEQUENCE) + 1;
        data.putInt(VOLLEY_SEQUENCE, volleyId);
        Vec3 forward = locked.normalize();
        Vec3 sideways = forward.cross(new Vec3(0.0D, 1.0D, 0.0D));
        if (sideways.lengthSqr() < 0.01D)
            sideways = forward.cross(new Vec3(1.0D, 0.0D, 0.0D));
        sideways = sideways.normalize();
        Vec3 upward = sideways.cross(forward).normalize();
        Vec3 origin = CastingSockets.lindver(boss, "dragon_release", CHARGE_TICKS - RELEASE_ANIMATION_START, CastingSockets.Socket.MOUTH).point();
        Vec3 chest = CastingSockets.lindver(boss, "dragon_release", CHARGE_TICKS - RELEASE_ANIMATION_START, CastingSockets.Socket.CHEST).point();
        ListTag orbs = new ListTag();
        for (int i = 0; i < VOLLEY_COUNT; i++) {
            double azimuth = boss.getRandom().nextDouble() * Math.PI * 2.0D;
            double cosAngle = 1.0D - boss.getRandom().nextDouble()
                    * (1.0D - Math.cos(CONE_HALF_ANGLE_RADIANS));
            double sinAngle = Math.sqrt(Math.max(0.0D, 1.0D - cosAngle * cosAngle));
            if(LindverTacticalAI.adaptive(boss)){
                double offset=(i<3?i-3:i-2)*CONE_HALF_ANGLE_RADIANS/3;
                cosAngle=Math.cos(offset);sinAngle=Math.sin(offset);azimuth=0;
            }
            Vec3 direction = forward.scale(cosAngle)
                    .add(sideways.scale(sinAngle * Math.cos(azimuth)))
                    .add(upward.scale(sinAngle * Math.sin(azimuth))).normalize();
            Vec3 start = origin;
            if (!LindverEarlySkillLifecycle.loaded(level, chest, start, ORB_COLLISION_RADIUS)) continue;
            HitResult muzzleWall = level.clip(new ClipContext(chest, start,
                    ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, boss));
            // Keep all six balls, but begin before a nearby wall instead of beyond it.
            if (muzzleWall.getType() != HitResult.Type.MISS)
                start = muzzleWall.getLocation().subtract(direction.scale(0.02D));
            CompoundTag orb = new CompoundTag();
            orb.putDouble(X, start.x);
            orb.putDouble(Y, start.y);
            orb.putDouble(Z, start.z);
            orb.putDouble(DX, direction.x);
            orb.putDouble(DY, direction.y);
            orb.putDouble(DZ, direction.z);
            orb.putInt(AGE, 0);
            orb.putInt(SLOT, i);
            orb.putInt(VOLLEY, volleyId);
            orbs.add(orb);
        }
        if (!orbs.isEmpty()) {
            data.put(ORBS_KEY, orbs);
            LindverCombatController.recordNativeRelease(boss,3);
            CastingDebug.trace(boss, origin, origin.add(forward), ORB_COLLISION_RADIUS);
            // Use a real spawn point even with a wall against the caster.
            CompoundTag muzzle = orbs.getCompound(orbs.size() / 2);
            Vec3 point = new Vec3(muzzle.getDouble(X), muzzle.getDouble(Y), muzzle.getDouble(Z));
            LindverDragonVolleyPacket.send(level, boss, volleyId, Cue.RELEASE, CHARGE_TICKS,
                    point, forward, List.of());
            level.playSound(null, point.x, point.y, point.z,
                    SoundEvents.ENDER_DRAGON_GROWL, SoundSource.HOSTILE, .57F, 1.38F);
        }
        level.playSound(null, origin.x, origin.y, origin.z,
                SoundEvents.BLAZE_SHOOT, SoundSource.HOSTILE, 1.65F, 0.62F);
    }

    public static void clear(LindverEntity boss) {
        CompoundTag data = boss.getPersistentData();
        if (boss.level() instanceof ServerLevel level && (data.contains(ORBS_KEY) || data.contains(CLOUDS_KEY)))
            LindverDragonVolleyPacket.send(level, boss, data.getInt(VOLLEY_SEQUENCE), Cue.CLEAR,
                    0, boss.position(), Vec3.ZERO, List.of());
        data.remove(ORBS_KEY);
        data.remove(CLOUDS_KEY);
        data.remove(CLOUD_HITS);
        data.remove(REWARDED_VOLLEYS);
        data.remove(RAGE_REWARDED);
    }

    public static boolean hasPendingEffects(LindverEntity boss) {
        CompoundTag data = boss.getPersistentData();
        return !data.getList(ORBS_KEY, Tag.TAG_COMPOUND).isEmpty()
                || !data.getList(CLOUDS_KEY, Tag.TAG_COMPOUND).isEmpty();
    }

    @SubscribeEvent
    public static void tick(EntityTickEvent.Post event) {
        if (!(event.getEntity() instanceof LindverEntity boss)
                || !(boss.level() instanceof ServerLevel level)) return;
        CompoundTag data = boss.getPersistentData();
        if (!boss.isAlive()) {
            clear(boss);
            return;
        }
        advanceOrbs(level, boss, data);
        advanceBreathClouds(level, boss, data);
        // Retain rewards only for casts with live balls/clouds (including command-driven overlaps).
        Set<String> liveVolleys = new HashSet<>();
        for (String key : new String[]{ORBS_KEY, CLOUDS_KEY}) {
            ListTag entries = data.getList(key, Tag.TAG_COMPOUND);
            for (int i = 0; i < entries.size(); i++)
                liveVolleys.add(Integer.toString(entries.getCompound(i).getInt(VOLLEY)));
        }
        CompoundTag rewards = data.getCompound(REWARDED_VOLLEYS);
        for (String key : new HashSet<>(rewards.getAllKeys()))
            if (!liveVolleys.contains(key)) rewards.remove(key);
        if (rewards.isEmpty()) data.remove(REWARDED_VOLLEYS);
        else data.put(REWARDED_VOLLEYS, rewards);
        if (!data.contains(CLOUDS_KEY)) data.remove(CLOUD_HITS);
    }

    private static void advanceOrbs(ServerLevel level, LindverEntity boss, CompoundTag data) {
        if (!data.contains(ORBS_KEY, Tag.TAG_LIST)) return;
        ListTag saved = data.getList(ORBS_KEY, Tag.TAG_COMPOUND);
        ListTag next = new ListTag();
        List<Shot> frame = new ArrayList<>(VOLLEY_COUNT);
        int finalContact = -1;
        for (int i = 0; i < saved.size(); i++) {
            CompoundTag orb = saved.getCompound(i);
            int age = orb.getInt(AGE);
            if (age >= PROJECTILE_LIFETIME) continue;
            Vec3 from = new Vec3(orb.getDouble(X), orb.getDouble(Y), orb.getDouble(Z));
            Vec3 direction = new Vec3(orb.getDouble(DX), orb.getDouble(DY), orb.getDouble(DZ));
            if (age < 0 || !LindverEarlySkillRules.validVector(from.x, from.y, from.z)
                    || !LindverEarlySkillRules.validDirection(direction.x, direction.y, direction.z))
                continue;
            Vec3 to = from.add(direction.scale(SPEED * boss.getAccelerationMultiplier()));
            if (!LindverEarlySkillLifecycle.loaded(level, from, to, HALF_EXPLOSION)) continue;
            BlockHitResult wall = level.clip(new ClipContext(from, to,
                    ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, boss));
            Vec3 stop = wall.getType() == HitResult.Type.MISS ? to : wall.getLocation();
            Vec3 contact = wall.getType() == HitResult.Type.MISS ? null : stop;
            Direction face = contact == null ? null : wall.getDirection();
            double nearest = from.distanceToSqr(stop) + 0.000001D;
            AABB search = new AABB(from, stop).inflate(ORB_COLLISION_RADIUS + 0.65D);
            for (LivingEntity candidate : level.getEntitiesOfClass(LivingEntity.class, search,
                    entity -> LindverTacticalAI.isEnemy(level, boss, entity))) {
                // Avoid hitting through walls with the widened orb collider.
                HitResult blocked = level.clip(new ClipContext(from,
                        candidate.getBoundingBox().getCenter(),
                        ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, boss));
                if (blocked.getType() != HitResult.Type.MISS) continue;
                AABB collider = candidate.getBoundingBox().inflate(ORB_COLLISION_RADIUS);
                Vec3 hit = collider.contains(from) ? from : collider.clip(from, stop).orElse(null);
                if (hit != null && from.distanceToSqr(hit) < nearest) {
                    nearest = from.distanceToSqr(hit);
                    contact = hit;
                    face = null;
                }
            }
            // In-flight saves from earlier versions lack slots. Retain the initial index on survivors.
            int slot = orb.contains(SLOT, Tag.TAG_INT) ? orb.getInt(SLOT) : i;
            orb.putInt(SLOT, slot);
            double distance = orb.getDouble(DISTANCE);
            if (!Double.isFinite(distance) || distance < 0) distance = 0;
            frame.add(new Shot(slot, age, contact == null ? State.FLIGHT : State.IMPACT,
                    from, contact == null ? to : contact, direction, face, distance));
            if (contact != null) {
                finalContact = frame.size() - 1;
                detonate(level, boss, data, contact.subtract(direction.scale(0.02D)), orb.getInt(VOLLEY));
                continue;
            }
            orb.putDouble(X, to.x);
            orb.putDouble(Y, to.y);
            orb.putDouble(Z, to.z);
            orb.putDouble(DISTANCE, distance + from.distanceTo(to));
            orb.putInt(AGE, age + 1);
            if (age + 1 < PROJECTILE_LIFETIME) next.add(orb);
        }
        if (next.isEmpty() && finalContact >= 0) {
            Shot last = frame.get(finalContact);
            frame.set(finalContact, new Shot(last.slot(), last.age(), State.FINAL_IMPACT,
                    last.from(), last.to(), last.aim(), last.face(), last.distance()));
        }
        if (!frame.isEmpty()) {
            LindverDragonVolleyPacket.send(level, boss, data.getInt(VOLLEY_SEQUENCE), Cue.FRAME,
                    0, frame.getFirst().from(), Vec3.ZERO, frame);
            if (finalContact >= 0) playImpacts(level, frame);
        }
        if (next.isEmpty()) data.remove(ORBS_KEY);
        else data.put(ORBS_KEY, next);
    }

    private static void playImpacts(ServerLevel level, List<Shot> frame) {
        // The final impact is sent first when multiple shots resolve at the same point.
        List<Vec3> heard = new ArrayList<>(VOLLEY_COUNT);
        for (int i = frame.size() - 1; i >= 0; i--) {
            Shot shot = frame.get(i);
            if (!shot.impact()) continue;
            Vec3 at = shot.to();
            if (isNear(heard, at, 4)) continue;
            heard.add(at);
            boolean last = shot.state() == State.FINAL_IMPACT;
            level.playSound(null, at.x, at.y, at.z, SoundEvents.GENERIC_EXPLODE, SoundSource.HOSTILE,
                    last ? 1.2F : .78F, last ? 1.04F : 1.33F);
        }
    }

    private static boolean isNear(List<Vec3> points, Vec3 at, double limitSquared) {
        for (Vec3 point : points) if (point.distanceToSqr(at) < limitSquared) return true;
        return false;
    }

    private static void detonate(ServerLevel level, LindverEntity boss, CompoundTag data,
                                 Vec3 point, int volley) {
        AABB area = new AABB(point.x - HALF_EXPLOSION, point.y - HALF_EXPLOSION,
                point.z - HALF_EXPLOSION, point.x + HALF_EXPLOSION,
                point.y + HALF_EXPLOSION, point.z + HALF_EXPLOSION);
        for (LivingEntity victim : level.getEntitiesOfClass(LivingEntity.class, area,
                target -> LindverTacticalAI.isEnemy(level, boss, target))) {
            if (level.clip(new ClipContext(point, victim.getBoundingBox().getCenter(),
                    ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, boss)).getType()
                    != HitResult.Type.MISS) continue;
            // Each ball deals its own magic impact, even in one server tick.
            double currentHp = Math.max(0.0D, victim.getHealth());
            float amount = (float) Math.min(Float.MAX_VALUE, 24.0D + 0.02D * currentHp);
            if (dealVolleyDamage(boss, victim,
                    boss.damageSources().source(DamageTypes.MAGIC, boss), amount)) {
                rewardFirstHit(boss, data, volley);
            }
        }
        ListTag clouds = data.contains(CLOUDS_KEY, Tag.TAG_LIST)
                ? data.getList(CLOUDS_KEY, Tag.TAG_COMPOUND) : new ListTag();
        CompoundTag cloud = new CompoundTag();
        cloud.putDouble(X, point.x);
        cloud.putDouble(Y, point.y);
        cloud.putDouble(Z, point.z);
        cloud.putLong(START, com.bich.shenron.temporal.TemporalEntityTime.time(boss));
        cloud.putLong(END, com.bich.shenron.temporal.TemporalEntityTime.time(boss) + BREATH_ZONE_TICKS);
        cloud.putInt(VOLLEY, volley);
        clouds.add(cloud);
        data.put(CLOUDS_KEY, clouds);
    }

    private static void advanceBreathClouds(ServerLevel level, LindverEntity boss,
                                             CompoundTag data) {
        if (!data.contains(CLOUDS_KEY, Tag.TAG_LIST)) return;
        ListTag saved = data.getList(CLOUDS_KEY, Tag.TAG_COMPOUND);
        ListTag next = new ListTag();
        Set<UUID> cloudVictims = new HashSet<>();
        long now = com.bich.shenron.temporal.TemporalEntityTime.time(boss);
        var zones = new ArrayList<LindverDragonVolleyPacket.Zone>(saved.size());
        boolean born = false;
        CompoundTag lastHits = data.getCompound(CLOUD_HITS);
        // Expire old per-victim gates while retaining cooldowns shared across overlapping clouds.
        for (String key : new HashSet<>(lastHits.getAllKeys()))
            if (now - lastHits.getLong(key) > BREATH_ZONE_TICKS) lastHits.remove(key);
        for (int i = 0; i < saved.size(); i++) {
            CompoundTag cloud = saved.getCompound(i);
            if (now > cloud.getLong(END) || now < cloud.getLong(START)) continue;
            Vec3 at = new Vec3(cloud.getDouble(X), cloud.getDouble(Y), cloud.getDouble(Z));
            if (!LindverEarlySkillLifecycle.loaded(level, at, at, HALF_EXPLOSION)) continue;
            next.add(cloud);
            int age = (int) (now - cloud.getLong(START));
            zones.add(new LindverDragonVolleyPacket.Zone(at, age));
            born |= age == 0;
            // A five-second zone gets ten 0.5-second opportunities, including tick 100.
            if (now < cloud.getLong(START) + ZONE_HIT_INTERVAL) continue;
            AABB area = new AABB(at.x - HALF_EXPLOSION, at.y - 1.15D,
                    at.z - HALF_EXPLOSION, at.x + HALF_EXPLOSION,
                    at.y + 1.85D, at.z + HALF_EXPLOSION);
            for (LivingEntity victim : level.getEntitiesOfClass(LivingEntity.class, area,
                    entity -> LindverTacticalAI.isEnemy(level, boss, entity))) {
                String id = victim.getUUID().toString();
                if (cloudVictims.contains(victim.getUUID())
                        || !LindverEarlySkillRules.cloudHitReady(now, cloud.getLong(START), cloud.getLong(END),
                                lastHits.contains(id), lastHits.getLong(id))) continue;
                if (level.clip(new ClipContext(at.add(0, 0.1D, 0), victim.getBoundingBox().getCenter(),
                        ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, boss)).getType()
                        != HitResult.Type.MISS) continue;
                cloudVictims.add(victim.getUUID());
                lastHits.putLong(id, now);
                double maxHp = Math.max(0.0D, victim.getMaxHealth());
                float amount = (float) Math.min(Float.MAX_VALUE, 2.0D + 0.01D * maxHp);
                if (dealVolleyDamage(boss, victim,
                        boss.damageSources().source(ModDamageTypes.SHENRON_VOID, boss), amount)) {
                    rewardFirstHit(boss, data, cloud.getInt(VOLLEY));
                }
            }
        }
        if (born || next.size() != saved.size() || level.getGameTime() % 4 == 0)
            LindverDragonVolleyPacket.sendZones(level, boss, zones);
        if (next.isEmpty()) {
            data.remove(CLOUDS_KEY);
            data.remove(CLOUD_HITS);
        } else {
            data.put(CLOUDS_KEY, next);
            data.put(CLOUD_HITS, lastHits);
        }
    }

    /** The native tick is skipped under Temporal. Send a receipt without advancing any damage or timers. */
    public static void syncPausedBreath(ServerLevel level, LindverEntity boss) {
        if (level.getGameTime() % 4 != 0) return;
        var data = boss.getPersistentData();
        if (!data.contains(CLOUDS_KEY, Tag.TAG_LIST)) return;
        var saved = data.getList(CLOUDS_KEY, Tag.TAG_COMPOUND);
        long now = com.bich.shenron.temporal.TemporalEntityTime.time(boss);
        var zones = new ArrayList<LindverDragonVolleyPacket.Zone>(saved.size());
        for (int i = 0; i < saved.size(); i++) {
            var cloud = saved.getCompound(i);
            if (now < cloud.getLong(START) || now > cloud.getLong(END)) continue;
            var point = new Vec3(cloud.getDouble(X), cloud.getDouble(Y), cloud.getDouble(Z));
            if (LindverEarlySkillLifecycle.loaded(level, point, point, HALF_EXPLOSION))
                zones.add(new LindverDragonVolleyPacket.Zone(point, (int) (now - cloud.getLong(START))));
        }
        LindverDragonVolleyPacket.sendZones(level, boss, zones);
    }

    /**
     * The six impacts can arrive in the same tick. Bypass only vanilla post-hit
     * i-frames, leaving all other damage cancellations, immunity and caps intact.
     */
    private static boolean dealVolleyDamage(LindverEntity boss, LivingEntity victim,
                                            net.minecraft.world.damagesource.DamageSource source,
                                            float amount) {
        int previousFrames = victim.invulnerableTime;
        victim.invulnerableTime = 0;
        try {
            return LindverCombatController.dealAttributedDamage(boss, victim, source, amount);
        } finally {
            victim.invulnerableTime = Math.max(previousFrames, victim.invulnerableTime);
        }
    }

    private static void rewardFirstHit(LindverEntity boss, CompoundTag data, int volley) {
        CompoundTag rewarded = data.getCompound(REWARDED_VOLLEYS);
        String key = Integer.toString(volley);
        if (volley > 0 && !rewarded.contains(key)) {
            rewarded.putBoolean(key, true);
            data.put(REWARDED_VOLLEYS, rewarded);
            LindverRageSystem.onSkillHit(boss);
        }
    }
}
