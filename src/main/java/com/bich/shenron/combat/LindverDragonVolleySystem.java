package com.bich.shenron.combat;

import com.bich.shenron.ShenronMod;
import com.bich.shenron.entity.LindverEntity;
import com.bich.shenron.registry.ModDamageTypes;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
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
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.EntityTickEvent;
import org.joml.Vector3f;

import java.util.HashSet;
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
    public static final int VOLLEY_COUNT = 6;
    public static final int BREATH_ZONE_TICKS = 100;
    private static final int ZONE_HIT_INTERVAL = 10;
    private static final int PROJECTILE_LIFETIME = 40;
    private static final double SPEED = 2.15D;
    private static final double HALF_EXPLOSION = 2.5D;
    private static final double ORB_COLLISION_RADIUS = 0.48D;
    private static final double SELECTION_RANGE = 64.0D;
    private static final double CONE_HALF_ANGLE_RADIANS = Math.toRadians(12.0D);
    private static final String ORBS_KEY = "ShenronVoidLindverDragonOrbs";
    private static final String CLOUDS_KEY = "ShenronVoidLindverDragonClouds";
    private static final String VOLLEY_SEQUENCE = "ShenronVoidLindverDragonVolleySequence";
    private static final String RAGE_REWARDED = "ShenronVoidLindverDragonRageVolley";
    private static final String X = "X";
    private static final String Y = "Y";
    private static final String Z = "Z";
    private static final String DX = "DX";
    private static final String DY = "DY";
    private static final String DZ = "DZ";
    private static final String AGE = "Age";
    private static final String VOLLEY = "Volley";
    private static final String START = "Start";
    private static final String END = "End";
    private static final DustParticleOptions VIOLET =
            new DustParticleOptions(new Vector3f(0.68F, 0.22F, 0.95F), 1.55F);
    private static final DustParticleOptions CORE =
            new DustParticleOptions(new Vector3f(0.94F, 0.55F, 1.0F), 1.1F);

    private LindverDragonVolleySystem() {}

    public static int selectionWeight(ServerLevel level, LindverEntity boss,
                                      LivingEntity target) {
        return LindverTacticalAI.isEnemy(level, boss, target)
                && boss.distanceToSqr(target) <= SELECTION_RANGE * SELECTION_RANGE
                && boss.hasLineOfSight(target)
                && !boss.getPersistentData().contains(ORBS_KEY, Tag.TAG_LIST)
                ? SKILL_THREE_WEIGHT : 0;
    }

    /** Before lock: lead slightly, but after release all six vectors are fixed. */
    public static Vec3 computeDirection(LindverEntity boss, LivingEntity target) {
        Vec3 from = new Vec3(boss.getX(),
                boss.getY() + boss.getBbHeight() * 0.65D, boss.getZ());
        Vec3 motion = target.getDeltaMovement();
        Vec3 lead = new Vec3(motion.x * 2.0D, motion.y * 1.5D, motion.z * 2.0D);
        if (lead.lengthSqr() > 1.44D) lead = lead.normalize().scale(1.2D);
        Vec3 delta = target.getBoundingBox().getCenter().add(lead).subtract(from);
        return delta.lengthSqr() < 0.01D ? boss.getLookAngle().normalize() : delta.normalize();
    }

    /** Three-second charge that keeps native Lindver grounded idle visible. */
    public static void emitCharge(ServerLevel level, LindverEntity boss, double elapsed) {
        if (boss.tickCount % 3 != 0) return;
        double progress = Math.min(1.0D, elapsed / CHARGE_TICKS);
        double y = boss.getY() + boss.getBbHeight() * 0.63D;
        double radius = 1.55D - progress * 0.9D;
        for (int i = 0; i < 7; i++) {
            double angle = elapsed * 0.19D + i * Math.PI * 2.0D / 7.0D;
            double x = boss.getX() + Math.cos(angle) * radius;
            double z = boss.getZ() + Math.sin(angle) * radius;
            level.sendParticles(ParticleTypes.DRAGON_BREATH,
                    x, y + Math.sin(angle * 2.0D) * 0.34D, z,
                    2, 0.1D, 0.1D, 0.1D, 0.01D);
            level.sendParticles(i % 2 == 0 ? VIOLET : CORE,
                    x, y, z, 1, 0.05D, 0.05D, 0.05D, 0.0D);
        }
    }

    /** Six projectiles are created in one invocation and one server tick. */
    public static void launchVolley(ServerLevel level, LindverEntity boss, Vec3 locked) {
        if (!boss.isAlive() || !Double.isFinite(locked.x)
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
        Vec3 origin = new Vec3(boss.getX(),
                boss.getY() + boss.getBbHeight() * 0.65D, boss.getZ())
                .add(forward.scale(Math.max(0.9D, boss.getBbWidth() * 0.65D)));

        ListTag orbs = new ListTag();
        for (int i = 0; i < VOLLEY_COUNT; i++) {
            double azimuth = boss.getRandom().nextDouble() * Math.PI * 2.0D;
            double cosAngle = 1.0D - boss.getRandom().nextDouble()
                    * (1.0D - Math.cos(CONE_HALF_ANGLE_RADIANS));
            double sinAngle = Math.sqrt(Math.max(0.0D, 1.0D - cosAngle * cosAngle));
            Vec3 direction = forward.scale(cosAngle)
                    .add(sideways.scale(sinAngle * Math.cos(azimuth)))
                    .add(upward.scale(sinAngle * Math.sin(azimuth))).normalize();
            Vec3 start = origin.add(sideways.scale((i - 2.5D) * 0.21D))
                    .add(upward.scale(i % 2 == 0 ? 0.14D : -0.14D));
            CompoundTag orb = new CompoundTag();
            orb.putDouble(X, start.x);
            orb.putDouble(Y, start.y);
            orb.putDouble(Z, start.z);
            orb.putDouble(DX, direction.x);
            orb.putDouble(DY, direction.y);
            orb.putDouble(DZ, direction.z);
            orb.putInt(AGE, 0);
            orb.putInt(VOLLEY, volleyId);
            orbs.add(orb);
        }
        data.put(ORBS_KEY, orbs);
        level.sendParticles(ParticleTypes.DRAGON_BREATH,
                origin.x, origin.y, origin.z, 72,
                0.75D, 0.75D, 0.75D, 0.12D);
        level.sendParticles(ParticleTypes.ELECTRIC_SPARK,
                origin.x, origin.y, origin.z, 18,
                0.55D, 0.55D, 0.55D, 0.09D);
        level.playSound(null, origin.x, origin.y, origin.z,
                SoundEvents.BLAZE_SHOOT, SoundSource.HOSTILE, 1.65F, 0.62F);
    }

    @SubscribeEvent
    public static void tick(EntityTickEvent.Post event) {
        if (!(event.getEntity() instanceof LindverEntity boss)
                || !(boss.level() instanceof ServerLevel level)) return;
        CompoundTag data = boss.getPersistentData();
        if (!boss.isAlive()) {
            data.remove(ORBS_KEY);
            data.remove(CLOUDS_KEY);
            return;
        }
        advanceOrbs(level, boss, data);
        advanceBreathClouds(level, boss, data);
    }

    private static void advanceOrbs(ServerLevel level, LindverEntity boss, CompoundTag data) {
        if (!data.contains(ORBS_KEY, Tag.TAG_LIST)) return;
        ListTag saved = data.getList(ORBS_KEY, Tag.TAG_COMPOUND);
        ListTag next = new ListTag();
        for (int i = 0; i < saved.size(); i++) {
            CompoundTag orb = saved.getCompound(i);
            int age = orb.getInt(AGE);
            if (age >= PROJECTILE_LIFETIME) continue;
            Vec3 from = new Vec3(orb.getDouble(X), orb.getDouble(Y), orb.getDouble(Z));
            Vec3 direction = new Vec3(orb.getDouble(DX), orb.getDouble(DY), orb.getDouble(DZ));
            if (!Double.isFinite(direction.x) || !Double.isFinite(direction.y)
                    || !Double.isFinite(direction.z) || direction.lengthSqr() < 0.8D)
                continue;
            Vec3 to = from.add(direction.scale(SPEED * boss.getAccelerationMultiplier()));
            HitResult wall = level.clip(new ClipContext(from, to,
                    ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, boss));
            Vec3 stop = wall.getType() == HitResult.Type.MISS ? to : wall.getLocation();
            Vec3 contact = wall.getType() == HitResult.Type.MISS ? null : stop;
            double nearest = from.distanceToSqr(stop) + 0.000001D;
            AABB search = new AABB(from, stop).inflate(ORB_COLLISION_RADIUS + 0.65D);
            for (LivingEntity candidate : level.getEntitiesOfClass(LivingEntity.class, search,
                    entity -> LindverTacticalAI.isEnemy(level, boss, entity))) {
                // Avoid hitting through walls with the widened orb collider.
                HitResult blocked = level.clip(new ClipContext(from,
                        candidate.getBoundingBox().getCenter(),
                        ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, boss));
                if (blocked.getType() != HitResult.Type.MISS) continue;
                Vec3 hit = candidate.getBoundingBox().inflate(ORB_COLLISION_RADIUS)
                        .clip(from, stop).orElse(null);
                if (hit != null && from.distanceToSqr(hit) < nearest) {
                    nearest = from.distanceToSqr(hit);
                    contact = hit;
                }
            }
            drawOrb(level, from, contact != null ? contact : to);
            if (contact != null) {
                detonate(level, boss, data, contact, orb.getInt(VOLLEY));
                continue;
            }
            orb.putDouble(X, to.x);
            orb.putDouble(Y, to.y);
            orb.putDouble(Z, to.z);
            orb.putInt(AGE, age + 1);
            if (age + 1 < PROJECTILE_LIFETIME) next.add(orb);
        }
        if (next.isEmpty()) data.remove(ORBS_KEY);
        else data.put(ORBS_KEY, next);
    }

    private static void drawOrb(ServerLevel level, Vec3 from, Vec3 to) {
        // A bright core, round violet shell and Dragon's Breath trail.
        // Send grouped counts to keep a six-projectile volley efficient.
        Vec3 tail = from.lerp(to, 0.45D);
        level.sendParticles(ParticleTypes.DRAGON_BREATH,
                tail.x, tail.y, tail.z, 3, 0.20D, 0.20D, 0.20D, 0.02D);
        level.sendParticles(ParticleTypes.DRAGON_BREATH,
                to.x, to.y, to.z, 6, 0.32D, 0.32D, 0.32D, 0.01D);
        level.sendParticles(VIOLET,
                to.x, to.y, to.z, 8, 0.35D, 0.35D, 0.35D, 0.0D);
        level.sendParticles(CORE,
                to.x, to.y, to.z, 3, 0.12D, 0.12D, 0.12D, 0.0D);
    }

    private static void detonate(ServerLevel level, LindverEntity boss, CompoundTag data,
                                 Vec3 point, int volley) {
        level.sendParticles(ParticleTypes.EXPLOSION,
                point.x, point.y, point.z, 5,
                0.9D, 0.9D, 0.9D, 0.03D);
        level.sendParticles(ParticleTypes.DRAGON_BREATH,
                point.x, point.y, point.z, 65,
                1.35D, 0.95D, 1.35D, 0.07D);
        level.sendParticles(VIOLET, point.x, point.y, point.z, 30,
                1.05D, 0.8D, 1.05D, 0.04D);
        level.playSound(null, point.x, point.y, point.z,
                SoundEvents.GENERIC_EXPLODE, SoundSource.HOSTILE, 0.9F, 1.33F);

        AABB area = new AABB(point.x - HALF_EXPLOSION, point.y - HALF_EXPLOSION,
                point.z - HALF_EXPLOSION, point.x + HALF_EXPLOSION,
                point.y + HALF_EXPLOSION, point.z + HALF_EXPLOSION);
        for (LivingEntity victim : level.getEntitiesOfClass(LivingEntity.class, area,
                target -> LindverTacticalAI.isEnemy(level, boss, target))) {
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
        cloud.putLong(START, level.getGameTime());
        cloud.putLong(END, level.getGameTime() + BREATH_ZONE_TICKS);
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
        long now = level.getGameTime();
        boolean damageTick = now % ZONE_HIT_INTERVAL == 0;
        for (int i = 0; i < saved.size(); i++) {
            CompoundTag cloud = saved.getCompound(i);
            if (now >= cloud.getLong(END)) continue;
            Vec3 at = new Vec3(cloud.getDouble(X), cloud.getDouble(Y), cloud.getDouble(Z));
            next.add(cloud);
            if (boss.tickCount % 3 == 0) {
                level.sendParticles(ParticleTypes.DRAGON_BREATH,
                        at.x, at.y + 0.32D, at.z, 10,
                        HALF_EXPLOSION * 0.85D, 0.38D,
                        HALF_EXPLOSION * 0.85D, 0.015D);
                level.sendParticles(VIOLET, at.x, at.y + 0.18D, at.z, 4,
                        HALF_EXPLOSION * 0.76D, 0.32D,
                        HALF_EXPLOSION * 0.76D, 0.01D);
            }
            // Globally aligned hits + shared UUID set: six overlapping clouds
            // can NEVER damage the same entity more often than once per 0.5s.
            if (!damageTick || now < cloud.getLong(START) + ZONE_HIT_INTERVAL)
                continue;
            AABB area = new AABB(at.x - HALF_EXPLOSION, at.y - 1.15D,
                    at.z - HALF_EXPLOSION, at.x + HALF_EXPLOSION,
                    at.y + 1.85D, at.z + HALF_EXPLOSION);
            for (LivingEntity victim : level.getEntitiesOfClass(LivingEntity.class, area,
                    entity -> LindverTacticalAI.isEnemy(level, boss, entity))) {
                if (!cloudVictims.add(victim.getUUID())) continue;
                double maxHp = Math.max(0.0D, victim.getMaxHealth());
                float amount = (float) Math.min(Float.MAX_VALUE, 2.0D + 0.01D * maxHp);
                if (dealVolleyDamage(boss, victim,
                        boss.damageSources().source(ModDamageTypes.SHENRON_VOID, boss), amount)) {
                    rewardFirstHit(boss, data, cloud.getInt(VOLLEY));
                }
            }
        }
        if (next.isEmpty()) data.remove(CLOUDS_KEY);
        else data.put(CLOUDS_KEY, next);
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
        if (volley > 0 && data.getInt(RAGE_REWARDED) != volley) {
            data.putInt(RAGE_REWARDED, volley);
            LindverRageSystem.onSkillHit(boss);
        }
    }
}
