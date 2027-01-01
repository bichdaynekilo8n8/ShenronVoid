package com.bich.shenron.combat;

import com.bich.shenron.ShenronMod;
import com.bich.shenron.entity.LindverEntity;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.EntityTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * Lindver Skill 2: a fast, straight, non-homing air slash.
 * 3000 points are an AI selection weight, NOT a cost from the 100 Rage cap.
 * One slash strikes the first enemy on its flight path for physical damage:
 * 50 + 15% of the victim's missing health at the precise impact tick.
 *
 * The server sweeps the blade volume each tick. The client draws confirmed segments.
 */
@EventBusSubscriber(modid = ShenronMod.MODID)
public final class LindverAirSlashSystem {
    public static final int SKILL_TWO_WEIGHT = 3000;
    private static final double BASE_DAMAGE = 50.0D;
    private static final double MISSING_HEALTH_RATIO = 0.15D;
    private static final double SPEED_PER_TICK = 4.0D;
    private static final int MAX_FLIGHT_TICKS = 24;
    private static final double TARGET_SELECTION_RANGE = 64.0D;
    public static final double RELEASE_TICK = 7.0D;
    public static final double BLADE_RADIUS = 0.72D;
    public static final double BLADE_CHORD = 0.31D;
    public static final double BLADE_DEPTH = 0.18D;
    private static final double VIEW_RADIUS = 96;
    private static final double CHUNK_MARGIN = 1.0D;
    private static final String SHOT_KEY = "ShenronVoidLindverAirSlash";
    private static final String X = "X";
    private static final String Y = "Y";
    private static final String Z = "Z";
    private static final String DX = "DX";
    private static final String DY = "DY";
    private static final String DZ = "DZ";
    private static final String YAW = "Yaw";
    private static final String SPAN_X = "SpanX";
    private static final String SPAN_Y = "SpanY";
    private static final String SPAN_Z = "SpanZ";
    private static final String VISUAL_CAST = "VisualCast";
    private static final String AGE = "Age";
    private LindverAirSlashSystem() {}

    public static int selectionWeight(ServerLevel level, LindverEntity lindver,
                                      LivingEntity target) {
        return LindverCombatController.canBeginEarlySkill(level, lindver, 2)
                && LindverTacticalAI.isEnemy(level, lindver, target)
                && lindver.distanceToSqr(target) <= TARGET_SELECTION_RANGE * TARGET_SELECTION_RANGE
                && lindver.hasLineOfSight(target)
                && !lindver.getPersistentData().contains(SHOT_KEY, Tag.TAG_COMPOUND)
                ? SKILL_TWO_WEIGHT : 0;
    }

    /** Reuse the authored wind-up and first forward cut, timed to the server release. */
    public static double clipTick(double elapsed) {
        if (elapsed < 4) return Mth.lerp(elapsed / 4, 1.60D, 3.20D);
        if (elapsed < RELEASE_TICK) return Mth.lerp((elapsed - 4) / 3, 3.20D, 4.36D);
        return Mth.lerp(Mth.clamp((elapsed - RELEASE_TICK) / 4, 0, 1), 4.36D, 6.0D);
    }

    private static Vec3 launchOrigin(LindverEntity lindver, float yaw) {
        return CastingSockets.lindver(lindver, "air_slash", clipTick(RELEASE_TICK),
                CastingSockets.Socket.WEAPON_EDGE, yaw, 0, 0, 0).point();
    }

    private static Vec3 modelToWorld(Vec3 vector, float yaw) {
        return vector.yRot((180.0F - yaw) * Mth.DEG_TO_RAD);
    }

    /** Aim settles during the existing wind-up and stays locked after that. */
    public record Aim(float yaw, Vec3 direction) {}

    public static Aim computeAim(LindverEntity lindver, LivingEntity target, float fallbackYaw) {
        Vec3 motion = target.getDeltaMovement();
        Vec3 lead = new Vec3(motion.x * 2.0D, motion.y, motion.z * 2.0D);
        if (lead.lengthSqr() > 1.44D) lead = lead.normalize().scale(1.2D);
        Vec3 predicted = target.getBoundingBox().getCenter().add(lead);
        Vec3 offset = predicted.subtract(lindver.position());
        double range = offset.horizontalDistance();
        double scale = lindver.getScale();
        float yaw = fallbackYaw;
        if (range > 0.05D) {
            double bearing = Math.atan2(-offset.x, offset.z);
            // Rotate the stance so the offset sword and the aim share a horizontal bearing.
            double bladeX = CastingSockets.lindverModel("air_slash", clipTick(RELEASE_TICK),
                    CastingSockets.Socket.WEAPON_EDGE).point().x;
            double correction = Math.asin(Mth.clamp(bladeX * scale / range, -.95D, .95D));
            yaw = (float) Math.toDegrees(bearing - correction);
        }
        Vec3 delta = predicted.subtract(launchOrigin(lindver, yaw));
        Vec3 forward = modelToWorld(new Vec3(0, 0, -1), yaw);
        double travel = delta.dot(forward);
        if (travel <= 0.15D) {
            // A point inside the blade's overhang must never make the cut travel backwards.
            travel = 0.5D;
        }
        return new Aim(yaw, forward.scale(travel).add(0, delta.y, 0).normalize());
    }

    public static void launch(ServerLevel level, LindverEntity lindver, Vec3 lockedDirection, float yaw) {
        if (!lindver.isAlive() || lindver.level() != level || ShenronStunHandler.isStunned(lindver)
                || !LindverEarlySkillRules.validVector(lockedDirection.x, lockedDirection.y, lockedDirection.z)
                || lockedDirection.lengthSqr() < 0.01D || hasPendingEffects(lindver)) return;
        Vec3 direction = lockedDirection.normalize();
        double tick = clipTick(Math.max(RELEASE_TICK, lindver.getAirSlashTime(0)));
        var edge = CastingSockets.lindver(lindver, "air_slash", tick, CastingSockets.Socket.WEAPON_EDGE,
                yaw, 0, 0, 0);
        Vec3 span = bladeSpan(direction, edge.axis(), yaw);
        Vec3 origin = edge.point();
        Vec3 chest = CastingSockets.lindver(lindver, "air_slash", tick,
                CastingSockets.Socket.CHEST, yaw, 0, 0, 0).point();
        if (!LindverEarlySkillLifecycle.loaded(level, chest, origin, CHUNK_MARGIN)) return;
        HitResult obstruction = level.clip(new ClipContext(chest, origin, ClipContext.Block.COLLIDER,
                ClipContext.Fluid.NONE, lindver));
        if (obstruction.getType() != HitResult.Type.MISS) {
            sendSegment(level, lindver, level.getGameTime(), 0, obstruction.getLocation(), direction, span, 0, true);
            return;
        }

        CastingDebug.trace(lindver, origin, origin.add(direction), BLADE_RADIUS);
        CompoundTag shot = new CompoundTag();
        shot.putDouble(X, origin.x);
        shot.putDouble(Y, origin.y);
        shot.putDouble(Z, origin.z);
        shot.putDouble(DX, direction.x);
        shot.putDouble(DY, direction.y);
        shot.putDouble(DZ, direction.z);
        shot.putFloat(YAW, yaw);
        shot.putDouble(SPAN_X, span.x);
        shot.putDouble(SPAN_Y, span.y);
        shot.putDouble(SPAN_Z, span.z);
        shot.putLong(VISUAL_CAST, level.getGameTime());
        shot.putInt(AGE, 0);
        lindver.getPersistentData().put(SHOT_KEY, shot);
        LindverCombatController.recordNativeRelease(lindver, 2);
        level.playSound(null, lindver.getX(), lindver.getY(), lindver.getZ(),
                SoundEvents.TRIDENT_THROW, SoundSource.HOSTILE, 1.4F, 0.78F);
    }

    private static Vec3 bladeSpan(Vec3 direction, Vec3 blade, float yaw) {
        Vec3 span = blade.subtract(direction.scale(blade.dot(direction)));
        if (span.lengthSqr() < 0.01D) {
            Vec3 sideways = modelToWorld(new Vec3(1, 0, 0), yaw);
            span = sideways.subtract(direction.scale(sideways.dot(direction)));
        }
        return span.normalize();
    }

    public static boolean hasPendingEffects(LindverEntity boss) {
        return boss.getPersistentData().contains(SHOT_KEY, Tag.TAG_COMPOUND);
    }

    public static void clear(LindverEntity boss) {
        boss.getPersistentData().remove(SHOT_KEY);
    }

    @SubscribeEvent
    public static void tick(EntityTickEvent.Post event) {
        if (!(event.getEntity() instanceof LindverEntity lindver)
                || !(lindver.level() instanceof ServerLevel level)) return;
        CompoundTag data = lindver.getPersistentData();
        if (!data.contains(SHOT_KEY, Tag.TAG_COMPOUND)) return;
        if (!lindver.isAlive()) {
            data.remove(SHOT_KEY);
            return;
        }
        CompoundTag shot = data.getCompound(SHOT_KEY);
        int age = shot.getInt(AGE);
        if (age >= MAX_FLIGHT_TICKS) {
            data.remove(SHOT_KEY);
            return;
        }
        Vec3 from = new Vec3(shot.getDouble(X), shot.getDouble(Y), shot.getDouble(Z));
        Vec3 velocity = new Vec3(shot.getDouble(DX), shot.getDouble(DY), shot.getDouble(DZ));
        if (!LindverEarlySkillRules.validVector(from.x, from.y, from.z)
                || !LindverEarlySkillRules.validDirection(velocity.x, velocity.y, velocity.z)
                || age < 0) {
            data.remove(SHOT_KEY);
            return;
        }
        Vec3 to = from.add(velocity.scale(SPEED_PER_TICK * lindver.getAccelerationMultiplier()));
        Vec3 span = new Vec3(shot.getDouble(SPAN_X), shot.getDouble(SPAN_Y), shot.getDouble(SPAN_Z));
        if (!LindverEarlySkillRules.validDirection(span.x, span.y, span.z)) {
            // Existing saves contain only the locked yaw.
            float yaw = shot.contains(YAW, Tag.TAG_FLOAT) ? shot.getFloat(YAW) : lindver.yBodyRot;
            Vec3 blade = modelToWorld(CastingSockets.lindverModel("air_slash", clipTick(RELEASE_TICK),
                    CastingSockets.Socket.WEAPON_EDGE).axis(), yaw);
            span = bladeSpan(velocity, blade, yaw);
        }

        if (!LindverEarlySkillLifecycle.loaded(level, from, to, CHUNK_MARGIN)) {
            clear(lindver);
            return;
        }

        Vec3 extents = bladeExtents(velocity, span);
        AABB search = new AABB(from, to).inflate(extents.x, extents.y, extents.z);
        Vec3 stop = to;
        double wallDistance = Double.POSITIVE_INFINITY;
        for (var shape : level.getBlockCollisions(lindver, search.inflate(1e-6D))) {
            for (AABB block : shape.toAabbs()) {
                Vec3 point = contact(block, from, to, extents);
                if (point != null && from.distanceToSqr(point) < wallDistance) {
                    stop = point;
                    wallDistance = from.distanceToSqr(point);
                }
            }
        }

        LivingEntity hitEntity = null;
        Vec3 hitPoint = stop;
        double nearestSq = wallDistance;
        for (LivingEntity candidate : level.getEntitiesOfClass(LivingEntity.class, search,
                entity -> LindverTacticalAI.isEnemy(level, lindver, entity))) {
            Vec3 point = contact(candidate.getBoundingBox(), from, to, extents);
            if (point == null || from.distanceToSqr(point) >= nearestSq) continue;
            // A target beside the blade can still have cover between its body and the cut.
            HitResult cover = level.clip(new ClipContext(point, candidate.getBoundingBox().getCenter(),
                    ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, lindver));
            if (cover.getType() != HitResult.Type.MISS) continue;
            nearestSq = from.distanceToSqr(point);
            hitEntity = candidate;
            hitPoint = point;
        }

        boolean impact = hitEntity != null || wallDistance != Double.POSITIVE_INFINITY;
        sendSegment(level, lindver, shot.contains(VISUAL_CAST) ? shot.getLong(VISUAL_CAST) : level.getGameTime() - age,
                age, from, velocity, span, from.distanceTo(hitPoint), impact);
        if (impact) {
            clear(lindver);
            if (hitEntity != null) {
                double missing = Math.max(0.0D, hitEntity.getMaxHealth() - hitEntity.getHealth());
                float amount = (float) Math.min(Float.MAX_VALUE, BASE_DAMAGE + missing * MISSING_HEALTH_RATIO);
                if (Float.isFinite(amount) && amount > 0.0F
                        && LindverCombatController.dealAttributedPhysicalDamage(lindver, hitEntity, amount)) {
                    LindverRageSystem.onSkillHit(lindver);
                    level.playSound(null, hitPoint.x, hitPoint.y, hitPoint.z,
                            SoundEvents.PLAYER_ATTACK_CRIT, SoundSource.HOSTILE, 1.3F, 0.88F);
                }
            }
            return;
        }

        shot.putDouble(X, to.x);
        shot.putDouble(Y, to.y);
        shot.putDouble(Z, to.z);
        shot.putInt(AGE, age + 1);
    }

    private static Vec3 bladeExtents(Vec3 forward, Vec3 span) {
        Vec3 normal = forward.cross(span);
        return new Vec3(
                Math.abs(span.x) * BLADE_RADIUS + Math.abs(forward.x) * BLADE_CHORD + Math.abs(normal.x) * BLADE_DEPTH,
                Math.abs(span.y) * BLADE_RADIUS + Math.abs(forward.y) * BLADE_CHORD + Math.abs(normal.y) * BLADE_DEPTH,
                Math.abs(span.z) * BLADE_RADIUS + Math.abs(forward.z) * BLADE_CHORD + Math.abs(normal.z) * BLADE_DEPTH);
    }

    private static Vec3 contact(AABB box, Vec3 from, Vec3 to, Vec3 extents) {
        AABB expanded = box.inflate(extents.x, extents.y, extents.z);
        // AABB.clip finds entry surfaces; explicitly include an initial overlap.
        return expanded.contains(from) ? from : expanded.clip(from, to).orElse(null);
    }

    private static void sendSegment(ServerLevel level, LindverEntity caster, long cast, int age,
                                    Vec3 from, Vec3 forward, Vec3 span, double distance, boolean impact) {
        Vec3 middle = from.add(forward.scale(distance * 0.5D));
        PacketDistributor.sendToPlayersNear(level, null, middle.x, middle.y, middle.z, VIEW_RADIUS,
                new LindverAirSlashPacket(level.dimension().location(), caster.getId(), caster.getUUID(), cast, level.getGameTime(), age,
                        from, forward, span, (float) distance, impact));
    }
}
