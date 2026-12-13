package com.bich.shenron.combat;

import com.bich.shenron.world.altar.ArenaResonance;
import com.bich.shenron.world.altar.ArenaResonanceProfile;

import com.bich.shenron.entity.ShenronBossEntity;
import com.bich.shenron.particle.AbyssSlashOptions;
import com.bich.shenron.registry.ModParticles;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/** Server-side, collision-checked magic bolts and flying slashes. */
@net.neoforged.fml.common.EventBusSubscriber(modid = "shenronvoid")
public final class ShenronPhase1ProjectileSystem {
    private static final java.util.Map<ShenronBossEntity, ShenronPhase1ProjectileSystem> ACTIVE = new java.util.WeakHashMap<>();

    @net.neoforged.bus.api.SubscribeEvent
    public static void worldTick(net.neoforged.neoforge.event.tick.LevelTickEvent.Post event) {
        if (!(event.getLevel() instanceof ServerLevel)) return;
        for (var entry : java.util.List.copyOf(ACTIVE.entrySet())) {
            ShenronBossEntity owner = entry.getKey();
            if (owner.level() != event.getLevel()) continue;
            if (!owner.isAlive() || owner.isRemoved() || owner.isCombatSuppressed()) {
                entry.getValue().clear(owner); ACTIVE.remove(owner); continue;
            }
            entry.getValue().tickWorld(owner);
            if (entry.getValue().shots.isEmpty()) ACTIVE.remove(owner);
        }
    }
    @net.neoforged.bus.api.SubscribeEvent
    public static void ownerLeft(net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent event) {
        if (event.getEntity() instanceof ShenronBossEntity owner && !event.getLevel().isClientSide) {
            var system = ACTIVE.remove(owner);
            if (system != null) system.clear(owner);
        }
    }

    private static final int MAX_ACTIVE_PROJECTILES = 32;
    private static final int MAX_FLIGHT_TICKS = 38;
    private static final double SLASH_SPEED = 3.0D;
    private static final double BULLET_SPEED = 1.65D;
    private static final float STONE_HARDNESS = 1.5F;
    private final List<Shot> shots = new ArrayList<>();
    private int nextVisualId;
    /** Existing virtual bolts participate in the Phase-3 formation pressure budget. */
    public static int formationProjectileCount(ShenronBossEntity boss){
        UUID owner=boss.isShadowClone()?boss.getShadowOwnerUUID():boss.getUUID();int count=0;
        if(owner==null)return 0;
        for(var entry:ACTIVE.entrySet()){
            ShenronBossEntity source=entry.getKey();
            UUID sourceOwner=source.isShadowClone()?source.getShadowOwnerUUID():source.getUUID();
            if(source.level()==boss.level()&&owner.equals(sourceOwner))count+=entry.getValue().shots.size();
        }
        return count;
    }
    /** Conservative swept forecast for Phase-3 escape planning; does not redirect a shot. */
    public static boolean threatensEscape(ShenronBossEntity boss,AABB body,double ticksAhead){
        UUID owner=boss.isShadowClone()?boss.getShadowOwnerUUID():boss.getUUID();
        if(owner==null)return false;
        AABB threat=body.inflate(.75);
        for(var entry:ACTIVE.entrySet()){
            ShenronBossEntity source=entry.getKey();
            UUID sourceOwner=source.isShadowClone()?source.getShadowOwnerUUID():source.getUUID();
            if(source.level()!=boss.level()||!owner.equals(sourceOwner))continue;
            for(Shot shot:entry.getValue().shots){
                if(ticksAhead>shot.ticksLeft+1.5)continue;
                Vec3 from=shot.position.add(shot.velocity.scale(Math.max(0,ticksAhead-1.5)));
                Vec3 to=shot.position.add(shot.velocity.scale(ticksAhead+1.5));
                if(threat.contains(from)||threat.clip(from,to).isPresent())return true;
            }
        }
        return false;
    }

    private static final class Shot {
        private final com.bich.shenron.temporal.TemporalWorkClock clock = new com.bich.shenron.temporal.TemporalWorkClock();
        private Vec3 position;
        private final Vec3 velocity;
        private final boolean slash;
        private final float roll;
        private boolean inherited;
        private int ownerId, visualId, phase;
        private long lastBulletSync;
        private final Set<UUID> hitEntities = new HashSet<>();
        private int ticksLeft = MAX_FLIGHT_TICKS;

        private Shot(Vec3 position, Vec3 velocity, boolean slash, float roll) {
            this.position = position;
            this.velocity = velocity;
            this.slash = slash;
            this.roll = roll;
        }
    }

    public void clear(ShenronBossEntity owner) {
        if (owner.level() instanceof ServerLevel level) {
            for (Shot shot : shots)
                if (!shot.slash) emitBullet(level, shot, shot.position, shot.position, VoidBulletPacket.Stage.END, null);
        }
        shots.clear();
    }

    public boolean launch(ShenronBossEntity boss, LivingEntity target, boolean slash) {
        return launchInternal(boss, target, slash, 0, true, 0);
    }

    public boolean canLaunch(ShenronBossEntity boss, LivingEntity target) {
        if (!(boss.level() instanceof ServerLevel) || !boss.isAlive()
                || (!boss.isPhase1() && !boss.isPhase2()) || boss.isCombatSuppressed())
            return launchRejected(boss, "caster is unavailable");
        if (!boss.isValidCombatTarget(target)) return launchRejected(boss, "target is unavailable");
        if (shots.size() >= MAX_ACTIVE_PROJECTILES) return launchRejected(boss, "projectile limit reached");
        return true;
    }

    private static boolean launchRejected(ShenronBossEntity boss, String reason) {
        com.bich.shenron.ShenronMod.LOGGER.debug("Shenron {} phase {} projectile release rejected: {}",
                boss.getId(), boss.isPhase1() ? 1 : boss.getCombatPhase(), reason);
        return false;
    }

    private static Vec3 bulletOrigin(ShenronBossEntity boss) {
        // Both living rigs share their chest pivot at 20 model units above the feet.
        return boss.position().add(0, 20.0D / 16 * boss.getScale(), 0);
    }

    private static Vec3 bulletMuzzle(ServerLevel level, ShenronBossEntity boss, Vec3 origin, Vec3 direction) {
        double reach = bulletReach(boss);
        Vec3 preferred = origin.add(direction.scale(reach));
        double radius = VoidBulletPacket.RADIUS;
        AABB clearance = new AABB(origin, preferred).inflate(radius);
        // Keep a point-blank target or interceptor on the first simulated segment.
        for (LivingEntity nearby : level.getEntitiesOfClass(LivingEntity.class, clearance, boss::isValidCombatTarget)) {
            AABB hitBox = nearby.getBoundingBox().inflate(radius);
            if (hitBox.contains(origin)) return origin;
            Vec3 contact = hitBox.clip(origin, preferred).orElse(null);
            if (contact != null) reach = Math.min(reach, Math.max(0, origin.distanceTo(contact) - .05));
        }
        return origin.add(direction.scale(reach));
    }

    private static double bulletReach(ShenronBossEntity boss) {
        return boss.getBbWidth() * .5 + VoidBulletPacket.RADIUS + .06;
    }

    public static Vec3 predictBulletAim(ShenronBossEntity boss, LivingEntity target, int releaseDelay) {
        Vec3 motion = target.getKnownMovement();
        double motionSquared = motion.lengthSqr();
        if (!Double.isFinite(motionSquared)) motion = Vec3.ZERO;
        else if (motionSquared > 0.65D * 0.65D) motion = motion.normalize().scale(0.65D);

        Vec3 atRelease = target.getBoundingBox().getCenter().add(motion.scale(releaseDelay));
        Vec3 offset = atRelease.subtract(bulletOrigin(boss));
        // Solve |offset + motion * t| = muzzle reach + BULLET_SPEED * t.
        double reach = bulletReach(boss);
        double speedGap = BULLET_SPEED * BULLET_SPEED - motion.lengthSqr();
        double along = offset.dot(motion) - reach * BULLET_SPEED;
        double remaining = Math.max(0, offset.lengthSqr() - reach * reach);
        double intercept = (along + Math.sqrt(along * along + speedGap * remaining)) / speedGap;
        return atRelease.add(motion.scale(Math.min(MAX_FLIGHT_TICKS - 1, intercept)));
    }

    public int launchSlashVolley(ShenronBossEntity boss, LivingEntity target, int requestedCount) {
        int count = Math.max(1, Math.min(6, requestedCount));
        int launched = 0;
        for (int i = 0; i < count; i++) {
            double slot = i - (count - 1) * 0.5D;
            float roll = (float) (slot * 9.0D
                    + (boss.getRandom().nextDouble() - 0.5D) * 14.0D);
            if (launchInternal(boss, target, true, slot / count, i == 0, roll)) launched++;
        }
        return launched;
    }

    private boolean launchInternal(ShenronBossEntity boss, LivingEntity target,
                                   boolean slash, double spread, boolean playSound, float roll) {
        if (!canLaunch(boss, target)) return false;
        ServerLevel level = (ServerLevel) boss.level();

        Vec3 torso = slash ? boss.getEyePosition().add(0.0D, -0.30D, 0.0D) : bulletOrigin(boss);
        Vec3 origin = slash ? slashHand(boss.position(), boss.yBodyRot, boss.getScale()) : torso;
        Vec3 committed=boss.usesTacticalController()?boss.getPhase2CommittedAim():boss.getPhase1CommittedAim();
        Vec3 predicted = committed;
        if (slash) {
            if (predicted == null) {
                Vec3 targetVelocity = target.getDeltaMovement();
                if (targetVelocity.lengthSqr() > 0.65D * 0.65D)
                    targetVelocity = targetVelocity.normalize().scale(0.65D);
                double leadTicks = Math.min(5.0D, boss.distanceTo(target) / SLASH_SPEED);
                predicted = target.getEyePosition().add(targetVelocity.scale(leadTicks));
            }
            predicted = predicted.add(0, target.getBbHeight() * .55 - target.getEyeHeight(), 0);
            Vec3 delta = predicted.subtract(origin);
            Vec3 across = new Vec3(-delta.z, 0, delta.x).normalize();
            predicted = predicted.add(across.scale(spread * Math.min(1.5, target.getBbWidth())));
        } else if (predicted == null) {
            predicted = predictBulletAim(boss, target, 0);
        }
        Vec3 direction = predicted.subtract(origin);
        if (direction.lengthSqr() < 0.0001D)
            direction = Vec3.directionFromRotation(boss.getXRot(), boss.getYRot());
        direction = direction.normalize();
        if (!slash) origin = bulletMuzzle(level, boss, origin, direction);
        if (!com.bich.shenron.world.altar.AltarEncounter.clipFlight(boss, torso, origin).equals(origin))
            return launchRejected(boss, "muzzle outside arena");
        if (!torso.equals(origin) && level.clip(new ClipContext(torso, origin,
                ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, boss)).getType() == HitResult.Type.BLOCK)
            return launchRejected(boss, "muzzle obstructed");

        // This projectile never re-targets after launch. Keeping a LivingEntity
        // reference served no purpose and could pin an unloaded level in RAM.
        Shot shot = new Shot(origin, direction.scale(slash ? SLASH_SPEED : BULLET_SPEED), slash, roll);
        // Skill 01's original Phase-1 cast and inherited casts share this launcher.
        // Selecting the mesh by phase left autonomous Phase-1 attacks on the old gold VFX.
        shot.inherited = slash;
        shot.ownerId = boss.getId();
        shot.visualId = ++nextVisualId;
        shot.phase = boss.getCombatPhase();
        shots.add(shot);
        ACTIVE.put(boss, this);
        if (slash) {
            // Draw the release frame too; otherwise the first visible mesh is
            // already three blocks away from the caster's hands.
            emitAbyssSlashVisual(level, shot, origin, false);
        } else {
            emitBullet(level, shot, origin, origin, VoidBulletPacket.Stage.FLIGHT, null);
        }
        if (playSound) {
            level.playSound(null, boss.getX(), boss.getY(), boss.getZ(),
                    SoundEvents.BLAZE_SHOOT, SoundSource.HOSTILE,
                    slash ? 1.2F : 0.8F, slash ? 0.60F : 1.35F);
        }
        return true;
    }

    public void tick(ShenronBossEntity boss) { /* world clock owns projectile simulation */ }

    private void tickWorld(ShenronBossEntity boss) {
        if (!(boss.level() instanceof ServerLevel level)) return;
        if ((!boss.isPhase1() && !boss.isPhase2()) || boss.isCombatSuppressed()) {
            clear(boss);
            return;
        }

        // hurt()/destroyBlock() dispatch mod callbacks. A reflected hit can
        // transition the caster's phase and call clear() before it returns.
        for (Shot shot : List.copyOf(shots)) {
            if (!shots.contains(shot)) continue;
            if (shot.phase != boss.getCombatPhase()) {
                if (!shot.slash) emitBullet(level, shot, shot.position, shot.position, VoidBulletPacket.Stage.END, null);
                shots.remove(shot);
                continue;
            }
            if (!shot.clock.advance(boss, shot.position)) {
                if (!shot.slash && level.getGameTime() - shot.lastBulletSync >= VoidBulletPacket.IDLE_SYNC)
                    emitBullet(level, shot, shot.position, shot.position, VoidBulletPacket.Stage.FLIGHT, null);
                continue;
            }
            if (--shot.ticksLeft <= 0) {
                if (shot.inherited) emitInherited(level, shot, shot.position, AbyssSlashOptions.INHERITED_END, MAX_FLIGHT_TICKS);
                if (!shot.slash) emitBullet(level, shot, shot.position, shot.position, VoidBulletPacket.Stage.END, null);
                shots.remove(shot);
                continue;
            }

            // Not tagged Truy sat: keep direction fixed after launch.

            Vec3 from = shot.position;
            Vec3 next = from.add(shot.velocity);
            Vec3 clipped = com.bich.shenron.world.altar.AltarEncounter.clipFlight(boss, from, next);
            boolean boundary = !next.equals(clipped);
            next = clipped;
            Vec3 end = next;
            Vec3 traceStart = from;
            boolean blocked = false;
            Direction face = null;
            for (int blockCheck = 0; blockCheck < 5; blockCheck++) {
                BlockHitResult blockHit = level.clip(new ClipContext(traceStart, next,
                        ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, boss));
                if (blockHit.getType() != HitResult.Type.BLOCK) break;
                end = blockHit.getLocation();
                blocked = true;
                if (!shot.slash) face = blockHit.getDirection();
                if (shot.slash && tryBreakSoftBlock(level, boss, blockHit)) {
                    blocked = false;
                    traceStart = end.add(shot.velocity.normalize().scale(0.05D));
                    end = next;
                    continue;
                }
                break;
            }
            if (!shots.contains(shot)) return;
            if (!shot.slash) {
                resolveBulletStep(level, boss, shot, from, end, boundary, blocked, face);
                continue;
            }

            double radius = 1.10D;
            AABB corridor = new AABB(from, end).inflate(radius);
            List<LivingEntity> victims = level.getEntitiesOfClass(
                    LivingEntity.class, corridor,
                    entity -> entity.isAlive() && entity != boss
                            && com.bich.shenron.world.altar.AltarEncounter.affects(boss, entity)
                            && !boss.isAlliedTo(entity)
                            && !(entity instanceof Player player
                            && (player.isCreative() || player.isSpectator())));
            victims.sort(Comparator.comparingDouble(victim -> from.distanceToSqr(victim.position())));
            for (LivingEntity victim : victims) {
                if (shot.hitEntities.contains(victim.getUUID())) continue;
                Vec3 contact = visibleContact(level, boss, victim, from, end, radius);
                if (contact == null) continue;
                Vec3 center = victim.getBoundingBox().getCenter();
                boolean landed = ShenronCombatDamage.hitPhase1Mixed(boss, victim, 12.0D, 0.10D, 12.0D, 0.05D);
                if (!shots.contains(shot)) return;
                ArenaResonance.impact(boss, ArenaResonanceProfile.INHERITED_SLASH, contact);
                shot.hitEntities.add(victim.getUUID());
                if (landed) boss.markSilverAfterglow(victim, 48, 0.8F);
                if (shot.inherited) {
                    if (landed) emitInherited(level, shot, center, AbyssSlashOptions.INHERITED_HIT, victim.getId());
                } else {
                    level.sendParticles(ModParticles.ABYSS_SHARD.get(),
                            victim.getX(), victim.getY() + victim.getBbHeight() * 0.5D,
                            victim.getZ(), 8, 0.32D, 0.38D, 0.32D, 0.09D);
                    level.sendParticles(ModParticles.ABYSS_SPARK.get(),
                            victim.getX(), victim.getY() + victim.getBbHeight() * 0.5D,
                            victim.getZ(), 4, 0.24D, 0.24D, 0.24D, 0.07D);
                }
            }
            if (boundary) {
                shots.remove(shot);
                continue;
            }

            emitAbyssSlashVisual(level, shot, end, blocked);
            if (blocked) {
                ArenaResonance.impact(boss, ArenaResonanceProfile.INHERITED_SLASH, end);
                shots.remove(shot);
            } else shot.position = next;
        }
    }

    private void resolveBulletStep(ServerLevel level, ShenronBossEntity boss, Shot shot, Vec3 from, Vec3 end,
                                   boolean boundary, boolean blocked, Direction face) {
        double radius = VoidBulletPacket.RADIUS;
        AABB corridor = new AABB(from, end).inflate(radius);
        LivingEntity victim = null;
        Vec3 firstContact = end;
        double nearest = blocked || boundary ? from.distanceToSqr(end) : Double.POSITIVE_INFINITY;
        for (LivingEntity candidate : level.getEntitiesOfClass(LivingEntity.class, corridor, boss::isValidCombatTarget)) {
            Vec3 contact = visibleContact(level, boss, candidate, from, end, radius);
            if (contact == null) continue;
            double distance = from.distanceToSqr(contact);
            if (distance >= nearest) continue;
            nearest = distance;
            firstContact = contact;
            victim = candidate;
        }

        if (victim != null) {
            // Consume the bullet before hurt() callbacks can clear other shots.
            shots.remove(shot);
            emitBullet(level, shot, from, firstContact, VoidBulletPacket.Stage.IMPACT, null);
            ShenronCombatDamage.hitVoidBullet(boss, victim);
            ArenaResonance.impact(boss, ArenaResonanceProfile.PHASE_ONE_ORBS, firstContact);
        } else if (boundary) {
            emitBullet(level, shot, from, end, VoidBulletPacket.Stage.END, null);
            shots.remove(shot);
        } else if (blocked) {
            emitBullet(level, shot, from, end, VoidBulletPacket.Stage.IMPACT, face);
            ArenaResonance.impact(boss, ArenaResonanceProfile.PHASE_ONE_ORBS, end);
            shots.remove(shot);
        } else {
            emitBullet(level, shot, from, end, VoidBulletPacket.Stage.FLIGHT, null);
            shot.position = end;
        }
    }

    private static Vec3 visibleContact(ServerLevel level, ShenronBossEntity boss, LivingEntity victim,
                                       Vec3 from, Vec3 end, double radius) {
        AABB hitBox = victim.getBoundingBox().inflate(radius);
        Vec3 contact = hitBox.contains(from) ? from : hitBox.clip(from, end).orElse(null);
        if (contact == null) return null;
        // Inflated collision boxes must not extend damage through cover.
        return level.clip(new ClipContext(contact, victim.getBoundingBox().getCenter(),
                ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, boss)).getType() == HitResult.Type.BLOCK
                ? null : contact;
    }

    private static void emitBullet(ServerLevel level, Shot shot, Vec3 from, Vec3 to,
                                   VoidBulletPacket.Stage stage, Direction face) {
        shot.lastBulletSync = level.getGameTime();
        new VoidBulletPacket(level.dimension().location(), shot.ownerId, shot.visualId,
                MAX_FLIGHT_TICKS - shot.ticksLeft, stage, from, to, shot.velocity, face).send(level);
    }

    /** Render-only layers follow the same direction as the server collision ray. */
    private static void emitAbyssSlashVisual(ServerLevel level, Shot shot,
                                              Vec3 position, boolean blocked) {
        if (shot.inherited) {
            emitInherited(level, shot, position, blocked ? AbyssSlashOptions.INHERITED_END
                    : AbyssSlashOptions.INHERITED_FLIGHT, MAX_FLIGHT_TICKS - shot.ticksLeft);
            return;
        }
        Vec3 direction = shot.velocity;
        double horizontal = Math.sqrt(direction.x * direction.x + direction.z * direction.z);
        float yaw = (float) Math.toDegrees(Math.atan2(direction.x, direction.z));
        float pitch = (float) -Math.toDegrees(Math.atan2(direction.y, horizontal));
        float scale = 0.86F;
        level.sendParticles(new AbyssSlashOptions(scale, yaw, pitch, shot.roll, 0),
                position.x, position.y, position.z, 1, 0.0D, 0.0D, 0.0D, 0.0D);
        // The halo and wake must be emitted every tick: alternating layers
        // made 3-block-per-tick projectiles look like flickering billboards.
        level.sendParticles(new AbyssSlashOptions(scale, yaw, pitch, shot.roll, 1),
                position.x, position.y, position.z, 1, 0.0D, 0.0D, 0.0D, 0.0D);
        level.sendParticles(new AbyssSlashOptions(scale, yaw, pitch, shot.roll, 2),
                position.x, position.y, position.z, 1, 0.0D, 0.0D, 0.0D, 0.0D);
        if (shot.ticksLeft % 3 == 0) {
            double yawRad = Math.toRadians(yaw);
            double rollRad = Math.toRadians(shot.roll);
            Vec3 right = new Vec3(Math.cos(yawRad), 0.0D, -Math.sin(yawRad));
            Vec3 up = direction.normalize().cross(right);
            Vec3 tip = right.scale(Math.cos(rollRad)).add(up.scale(Math.sin(rollRad)))
                    .scale(1.10D);
            Vec3 leftTip = position.subtract(tip);
            Vec3 rightTip = position.add(tip);
            level.sendParticles(ModParticles.ABYSS_SPARK.get(),
                    leftTip.x, leftTip.y, leftTip.z, 1, .035D, .035D, .035D, .012D);
            level.sendParticles(ModParticles.ABYSS_SPARK.get(),
                    rightTip.x, rightTip.y, rightTip.z, 1, .035D, .035D, .035D, .012D);
            Vec3 wake = position.subtract(direction.normalize().scale(0.65D));
            level.sendParticles(ModParticles.ABYSS_MIST.get(),
                    wake.x, wake.y, wake.z, 1, .08D, .08D, .08D, .008D);
        }
        if (blocked) {
            level.sendParticles(ModParticles.ABYSS_SHARD.get(),
                    position.x, position.y, position.z, 7, .22D, .22D, .22D, .07D);
        }
    }

    private static boolean tryBreakSoftBlock(ServerLevel level, ShenronBossEntity boss,
                                             BlockHitResult hit) {
        BlockPos pos = hit.getBlockPos();
        BlockState state = level.getBlockState(pos);
        float hardness = state.getDestroySpeed(level, pos);
        return !state.isAir() && hardness >= 0.0F && hardness < STONE_HARDNESS
                && level.destroyBlock(pos, false, boss);
    }

    public static Vec3 slashHand(Vec3 feet, float bodyYaw, float scale) {
        return feet.add(new Vec3(-.45, 1.56, .70).scale(scale).yRot((float)-Math.toRadians(bodyYaw)));
    }

    private static void emitInherited(ServerLevel level, Shot shot, Vec3 position, int stage, int step) {
        Vec3 d = shot.velocity;
        float yaw = (float)Math.toDegrees(Math.atan2(d.x, d.z));
        float pitch = (float)-Math.toDegrees(Math.atan2(d.y, d.horizontalDistance()));
        level.sendParticles(new AbyssSlashOptions(.86F, yaw, pitch, shot.roll, stage,
                shot.ownerId, shot.visualId, step), position.x, position.y, position.z, 1, 0, 0, 0, 0);
    }

    /** Cosmetic clock only; the Goal still owns animation, release tick and damage. */
    public static void inheritedCastVisual(ShenronBossEntity boss, int castId, int elapsed, boolean cancel) {
        if (!(boss.level() instanceof ServerLevel level)) return;
        level.sendParticles(new AbyssSlashOptions(boss.getCombatPlaybackRate(), boss.getYRot(), boss.getXRot(), 0,
                cancel ? AbyssSlashOptions.INHERITED_CANCEL : AbyssSlashOptions.INHERITED_CAST,
                boss.getId(), castId, elapsed), boss.getX(), boss.getY(), boss.getZ(), 1, 0, 0, 0, 0);
    }
}
