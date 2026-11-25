package com.bich.shenron.combat;

import com.bich.shenron.world.altar.ArenaResonance;
import com.bich.shenron.world.altar.ArenaResonanceProfile;

import com.bich.shenron.entity.ShenronBossEntity;
import com.bich.shenron.particle.AbyssSlashOptions;
import com.bich.shenron.particle.VoidPulseOptions;
import com.bich.shenron.registry.ModParticles;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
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
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/** Server-side, collision-checked magic bolts and flying slashes shared by all phases. */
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
                entry.getValue().clear(); ACTIVE.remove(owner); continue;
            }
            entry.getValue().tickWorld(owner);
            if (entry.getValue().shots.isEmpty()) ACTIVE.remove(owner);
        }
    }
    @net.neoforged.bus.api.SubscribeEvent
    public static void ownerLeft(net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent event) {
        if (event.getEntity() instanceof ShenronBossEntity owner && !event.getLevel().isClientSide) ACTIVE.remove(owner);
    }

    private static final int MAX_ACTIVE_PROJECTILES = 32;
    private static final int MAX_FLIGHT_TICKS = 38;
    private static final double SLASH_SPEED = 3.0D;
    private static final float STONE_HARDNESS = 1.5F;
    private static final DustParticleOptions PULSE_CYAN_DUST =
            new DustParticleOptions(new Vector3f(0.17F, 0.84F, 1.0F), 0.95F);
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
        private Vec3 velocity;
        private final boolean slash;
        private final float roll;
        private boolean inherited;
        private int ownerId, visualId;
        private final Set<UUID> hitEntities = new HashSet<>();
        private int ticksLeft = MAX_FLIGHT_TICKS;

        private Shot(Vec3 position, Vec3 velocity, boolean slash, float roll) {
            this.position = position;
            this.velocity = velocity;
            this.slash = slash;
            this.roll = roll;
        }
    }

    public void clear() {
        shots.clear();
    }

    public boolean launch(ShenronBossEntity boss, LivingEntity target, boolean slash) {
        return launchInternal(boss, target, slash, Vec3.ZERO, true, 0.0D, 0.0F);
    }

    public int launchSlashVolley(ShenronBossEntity boss, LivingEntity target, int requestedCount) {
        int count = Math.max(1, Math.min(6, requestedCount));
        int launched = 0;
        for (int i = 0; i < count; i++) {
            double slot = i - (count - 1) * 0.5D;
            Vec3 spread = new Vec3(
                    (boss.getRandom().nextDouble() - 0.5D) * 1.25D,
                    (boss.getRandom().nextDouble() - 0.5D) * 0.80D,
                    (boss.getRandom().nextDouble() - 0.5D) * 1.25D);
            float roll = (float) (slot * 9.0D
                    + (boss.getRandom().nextDouble() - 0.5D) * 14.0D);
            if (launchInternal(boss, target, true, spread, i == 0,
                    slot * 0.36D, roll)) launched++;
        }
        return launched;
    }

    private boolean launchInternal(ShenronBossEntity boss, LivingEntity target,
                                   boolean slash, Vec3 aimOffset, boolean playSound,
                                   double lateralOffset, float roll) {
        if (!(boss.level() instanceof ServerLevel level)
                || (!boss.isPhase1() && !boss.isPhase2()) || boss.isCombatSuppressed()
                || target == null || !target.isAlive() || boss.isAlliedTo(target)
                || (target instanceof Player player && (player.isCreative() || player.isSpectator()))
                || shots.size() >= MAX_ACTIVE_PROJECTILES) {
            return false;
        }

        Vec3 origin = boss.getEyePosition().add(0.0D, -0.30D, 0.0D);
        Vec3 targetVelocity = target.getDeltaMovement();
        if (targetVelocity.lengthSqr() > 0.65D * 0.65D)
            targetVelocity = targetVelocity.normalize().scale(0.65D);
        double speed = slash ? SLASH_SPEED : 1.65D;
        double leadTicks = Math.min(5.0D, boss.distanceTo(target) / speed);
        Vec3 committed=boss.usesTacticalController()?boss.getPhase2CommittedAim():boss.getPhase1CommittedAim();
        Vec3 predicted = (committed==null?target.getEyePosition().add(targetVelocity.scale(leadTicks)):committed).add(aimOffset);
        // Release the blade just ahead of the torso, with a small sideways fan.
        // All 1-6 blades remain independently aimed instead of visually stacking.
        Vec3 initialAim = predicted.subtract(origin);
        if (initialAim.lengthSqr() < 0.0001D) return false;
        if (slash) {
            Vec3 forward = initialAim.normalize();
            Vec3 right = new Vec3(forward.z, 0.0D, -forward.x);
            right = right.lengthSqr() > 0.0001D ? right.normalize() : new Vec3(1.0D, 0.0D, 0.0D);
            origin = origin.add(forward.scale(0.75D)).add(right.scale(lateralOffset));
        }
        if (level.clip(new ClipContext(boss.getEyePosition().add(0, -0.30D, 0), origin,
                ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, boss)).getType()
                == HitResult.Type.BLOCK) return false;
        Vec3 direction = predicted.subtract(origin);
        if (direction.lengthSqr() < 0.0001D) return false;

        // This projectile never re-targets after launch. Keeping a LivingEntity
        // reference served no purpose and could pin an unloaded level in RAM.
        Shot shot = new Shot(origin, direction.normalize().scale(speed), slash, roll);
        // Skill 01's original Phase-1 cast and inherited casts share this launcher.
        // Selecting the mesh by phase left autonomous Phase-1 attacks on the old gold VFX.
        shot.inherited = slash;
        shot.ownerId = boss.getId();
        shot.visualId = ++nextVisualId;
        shots.add(shot);
        ACTIVE.put(boss, this);
        if (slash) {
            // Draw the release frame too; otherwise the first visible mesh is
            // already three blocks away from the caster's hands.
            emitAbyssSlashVisual(level, shot, origin, false);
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
            shots.clear();
            return;
        }

        // hurt()/destroyBlock() dispatch mod callbacks. A reflected hit can
        // transition the caster's phase and call clear() before it returns.
        for (Shot shot : List.copyOf(shots)) {
            if (!shots.contains(shot)) continue;
            if (!shot.clock.advance(boss, shot.position)) continue;
            if (--shot.ticksLeft <= 0) {
                if (shot.inherited) emitInherited(level, shot, shot.position, AbyssSlashOptions.INHERITED_END, MAX_FLIGHT_TICKS);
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
            for (int blockCheck = 0; blockCheck < 5; blockCheck++) {
                HitResult blockHit = level.clip(new ClipContext(traceStart, next,
                        ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, boss));
                if (blockHit.getType() != HitResult.Type.BLOCK) break;
                end = blockHit.getLocation();
                blocked = true;
                if (shot.slash && blockHit instanceof BlockHitResult blockResult
                        && tryBreakSoftBlock(level, boss, blockResult)) {
                    blocked = false;
                    traceStart = end.add(shot.velocity.normalize().scale(0.05D));
                    end = next;
                    continue;
                }
                break;
            }
            double radius = shot.slash ? 1.10D : 0.40D;
            if (!shots.contains(shot)) return;

            AABB corridor = new AABB(from, end).inflate(radius);
            List<LivingEntity> victims = level.getEntitiesOfClass(
                    LivingEntity.class, corridor,
                    entity -> entity.isAlive() && entity != boss
                            && com.bich.shenron.world.altar.AltarEncounter.affects(boss, entity)
                            && !boss.isAlliedTo(entity)
                            && !(entity instanceof Player player
                            && (player.isCreative() || player.isSpectator())));
            victims.sort(Comparator.comparingDouble(victim -> from.distanceToSqr(victim.position())));
            boolean removeShot = boundary;
            for (LivingEntity victim : victims) {
                if (shot.slash && shot.hitEntities.contains(victim.getUUID())) continue;
                AABB hitBox = victim.getBoundingBox().inflate(radius);
                if (!hitBox.contains(from) && hitBox.clip(from, end).isEmpty()) continue;
                // Inflated collision boxes must not extend damage through cover.
                Vec3 contact = hitBox.contains(from) ? from : hitBox.clip(from, end).orElse(end);
                Vec3 center = victim.getBoundingBox().getCenter();
                if (level.clip(new ClipContext(contact, center, ClipContext.Block.COLLIDER,
                        ClipContext.Fluid.NONE, boss)).getType() == HitResult.Type.BLOCK) continue;
                boolean landed = shot.slash
                        ? ShenronCombatDamage.hitPhase1Mixed(
                        boss, victim, 12.0D, 0.10D, 12.0D, 0.05D)
                        : ShenronCombatDamage.hitPhase1Magic(boss, victim, 4.0D, 0.02D);
                if (!shots.contains(shot)) return;
                ArenaResonance.impact(boss, shot.slash ? ArenaResonanceProfile.INHERITED_SLASH
                        : ArenaResonanceProfile.PHASE_ONE_ORBS, contact);
                if (shot.slash) shot.hitEntities.add(victim.getUUID());
                if (landed) boss.markSilverAfterglow(victim,
                        shot.slash ? 48 : 36, shot.slash ? 0.8F : 0.6F);
                if (shot.inherited) {
                    if (landed) emitInherited(level, shot, center, AbyssSlashOptions.INHERITED_HIT, victim.getId());
                } else if (shot.slash) {
                    level.sendParticles(ModParticles.ABYSS_SHARD.get(),
                            victim.getX(), victim.getY() + victim.getBbHeight() * 0.5D,
                            victim.getZ(), 8, 0.32D, 0.38D, 0.32D, 0.09D);
                    level.sendParticles(ModParticles.ABYSS_SPARK.get(),
                            victim.getX(), victim.getY() + victim.getBbHeight() * 0.5D,
                            victim.getZ(), 4, 0.24D, 0.24D, 0.24D, 0.07D);
                } else {
                    level.sendParticles(PULSE_CYAN_DUST,
                            victim.getX(), victim.getY() + victim.getBbHeight() * 0.5D,
                            victim.getZ(), 5, 0.4D, 0.4D, 0.4D, 0.08D);
                    level.sendParticles(ParticleTypes.END_ROD,
                            victim.getX(), victim.getY() + victim.getBbHeight() * 0.5D,
                            victim.getZ(), 1, 0.25D, 0.25D, 0.25D, 0.02D);
                }
                if (!shot.slash) { removeShot = true; break; }
            }
            if (removeShot) {
                shots.remove(shot);
                continue;
            }

            if (shot.slash) {
                emitAbyssSlashVisual(level, shot, end, blocked);
            } else {
                emitVoidPulseVisual(level, shot, end, blocked);
            }

            if (blocked) {
                ArenaResonance.impact(boss, shot.slash ? ArenaResonanceProfile.INHERITED_SLASH
                        : ArenaResonanceProfile.PHASE_ONE_ORBS, end);
                shots.remove(shot);
            } else shot.position = next;
        }
    }

    /** A lightweight client mesh follows the exact server-tested bolt path. */
    private static void emitVoidPulseVisual(ServerLevel level, Shot shot,
                                            Vec3 position, boolean blocked) {
        Vec3 direction = shot.velocity;
        double horizontal = Math.sqrt(direction.x * direction.x + direction.z * direction.z);
        float yaw = (float) Math.toDegrees(Math.atan2(direction.x, direction.z));
        float pitch = (float) -Math.toDegrees(Math.atan2(direction.y, horizontal));
        level.sendParticles(new VoidPulseOptions(yaw, pitch),
                position.x, position.y, position.z, 1, 0.0D, 0.0D, 0.0D, 0.0D);

        // Cyan trail with one vanilla END_ROD glint for the original sparkle.
        level.sendParticles(PULSE_CYAN_DUST,
                position.x, position.y, position.z, 2,
                0.10D, 0.10D, 0.10D, 0.0D);
        level.sendParticles(ParticleTypes.END_ROD,
                position.x, position.y, position.z, 1,
                0.06D, 0.06D, 0.06D, 0.0D);
        if (blocked) {
            // Do not reuse gold ABYSS_SPARK on a cyan VOID_PULSE impact.
            level.sendParticles(PULSE_CYAN_DUST,
                    position.x, position.y, position.z, 5,
                    0.12D, 0.12D, 0.12D, 0.045D);
        }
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
