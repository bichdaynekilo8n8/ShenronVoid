package com.bich.shenron.combat;

import com.bich.shenron.entity.ShenronBossEntity;
import com.bich.shenron.entity.ShenronAbyssVortexEntity;
import com.bich.shenron.registry.ModEntities;
import com.bich.shenron.registry.ModMobEffects;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.level.LevelEvent;
import net.neoforged.neoforge.event.tick.LevelTickEvent;
import java.util.*;

/** Skill 35: bounded local queries and independent level-clock storm/status scheduling. */
@EventBusSubscriber(modid = "shenronvoid")
public final class ShenronAbyssVortex {
    private static final net.minecraft.resources.ResourceKey<net.minecraft.world.damagesource.DamageType> VORTEX_DAMAGE =
            net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.DAMAGE_TYPE,
                    net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("shenronvoid", "vortex_magic"));
    private static final String ACTIVE = "ShenronAbyssVortex", UNTIL = "ShenronAbyssVortexUntil";
    private static final String END = "ShenronVortexEnd", NEXT = "ShenronVortexNext", OWNER = "ShenronVortexOwner";
    private static final Map<ServerLevel, Set<UUID>> STORMS = new WeakHashMap<>(), VICTIMS = new WeakHashMap<>();
    private ShenronAbyssVortex() { }
    private static long clock(ServerLevel level) { return level.getServer().overworld().getGameTime(); }
    private static void track(Map<ServerLevel, Set<UUID>> map, ServerLevel level, UUID id) {
        map.computeIfAbsent(level, ignored -> new HashSet<>()).add(id);
    }
    public static boolean active(ShenronBossEntity b) {
        return b.level() instanceof ServerLevel && b.getPersistentData().getLong(UNTIL) > b.level().getGameTime();
    }
    public static boolean canSummon(ShenronBossEntity b) {
        if (com.bich.shenron.command.ForceSkillTest.active(b)) return true;
        return b.level() instanceof ServerLevel && com.bich.shenron.temporal.TemporalDominion.valid(b)
                && b.isValidCombatTarget(b.getTarget()) && !active(b)
                && !ShenronPhase5Mirror.conflicts(b, "ABYSS_VORTEX");
    }
    public static boolean summon(ShenronBossEntity b) {
        if (!canSummon(b)) return false;
        ServerLevel level = (ServerLevel)b.level(); LivingEntity focus = b.getTarget();
        for (int attempt = 0; attempt < 12; attempt++) {
            double a = b.getRandom().nextDouble() * Math.PI * 2;
            double offset = attempt == 11 ? 0 : 9;
            double x = focus.getX() + Math.cos(a) * offset, z = focus.getZ() + Math.sin(a) * offset;
            double y = ShenronAbyssVortexEntity.ground(level, x, z);
            if (!Double.isFinite(y)) continue;
            var storm = ModEntities.ABYSS_VORTEX.get().create(level); if (storm == null) return false;
            storm.setPos(x, y, z); storm.initialize(b.getUUID(), level.getGameTime());
            if (!level.addFreshEntity(storm)) return false;
            b.getPersistentData().putUUID(ACTIVE, storm.getUUID()); b.getPersistentData().putLong(UNTIL, storm.end());
            level.playSound(null, storm.blockPosition(), SoundEvents.BREEZE_WHIRL, SoundSource.HOSTILE, 3F, .55F);
            return true;
        }
        return false;
    }
    private static boolean eligible(ShenronBossEntity b, Entity e) {
        if (e instanceof ShenronAbyssVortexEntity || e instanceof ShenronBossEntity || e == b || !e.isAlive() || e.isSpectator()
                || b.isAlliedTo(e) || e.isAlliedTo(b)) return false;
        if (e instanceof Player p && p.isCreative()) return false;
        if (e instanceof Projectile p && p.getOwner() != null
                && (p.getOwner() == b || b.isAlliedTo(p.getOwner()))) return false;
        return true;
    }
    private static void step(ServerLevel level, ShenronAbyssVortexEntity storm) {
        long now = level.getGameTime();
        Entity entity = storm.ownerUUID() == null ? null : level.getEntity(storm.ownerUUID());
        if (now >= storm.end() || !(entity instanceof ShenronBossEntity b)
                || !com.bich.shenron.temporal.TemporalDominion.valid(b)) { storm.discard(); return; }
        // The stored lease also prevents duplicate summons after a save or a chunk unload.
        b.getPersistentData().putUUID(ACTIVE, storm.getUUID()); b.getPersistentData().putLong(UNTIL, storm.end());
        LivingEntity target = b.getTarget();
        double x = storm.getX(), z = storm.getZ();
        if (b.isValidCombatTarget(target)) {
            Vec3 to = target.position().subtract(storm.position()).multiply(1, 0, 1);
            double distance = to.horizontalDistance();
            if (distance > .15D) { double amount = Math.min(AbyssVortexRules.SPEED, distance); x += to.x / distance * amount; z += to.z / distance * amount; }
        }
        double y = ShenronAbyssVortexEntity.ground(level, x, z);
        if (Double.isFinite(y)) storm.setPos(x, y, z);
        else {
            // Stay on the last loaded ground instead of generating chunks or drifting over the void.
            y = ShenronAbyssVortexEntity.ground(level, storm.getX(), storm.getZ());
            if (!Double.isFinite(y)) { storm.discard(); return; }
            storm.setPos(storm.getX(), y, storm.getZ());
        }
        if (visibleThunder(storm, now)) level.playSound(null, storm.blockPosition(),
                SoundEvents.LIGHTNING_BOLT_IMPACT, SoundSource.HOSTILE, 1.2F, .8F);
        // Cache-free local broad phase at 5 Hz, smooth velocity integration every entity tick.
        if (now % 4 != 0) return;
        double visible = storm.visibility(0), radius = AbyssVortexRules.PULL_RADIUS;
        AABB area = new AABB(storm.getX() - radius, storm.getY() - 2, storm.getZ() - radius,
                storm.getX() + radius, storm.getY() + 40, storm.getZ() + radius);
        for (Entity victim : level.getEntities(storm, area, e -> eligible(b, e))) {
            AABB box = victim.getBoundingBox();
            double distanceSqr = AbyssVortexRules.horizontalDistanceSqr(storm.getX(), storm.getZ(), box.minX, box.maxX, box.minZ, box.maxZ);
            if (distanceSqr >= radius * radius) continue;
            Vec3 to = new Vec3(storm.getX() - victim.getX(), 0, storm.getZ() - victim.getZ());
            double centerDistance = to.horizontalDistance();
            double acceleration = AbyssVortexRules.pull(Math.sqrt(distanceSqr)) * visible;
            Vec3 radial = centerDistance > 1.0e-6D ? to.scale(1 / centerDistance) : Vec3.ZERO;
            Vec3 swirl = new Vec3(radial.z, 0, -radial.x).scale(acceleration * .4D);
            Vec3 old = victim.getDeltaMovement();
            Vec3 horizontal = new Vec3(old.x, 0, old.z).add(radial.scale(acceleration * 2)).add(swirl);
            double maxSpeed = Math.max(1.1D, old.horizontalDistance());
            if (horizontal.horizontalDistanceSqr() > maxSpeed * maxSpeed) horizontal = horizontal.normalize().scale(maxSpeed);
            double vertical = centerDistance < 11 ? Math.min(.7D, old.y * .7D + .42D * visible) : old.y;
            victim.setDeltaMovement(horizontal.x, vertical, horizontal.z);
            victim.hasImpulse = true; victim.hurtMarked = true;
            if (victim instanceof ServerPlayer p) p.connection.send(new ClientboundSetEntityMotionPacket(p));
            if (victim instanceof LivingEntity living && AbyssVortexRules.coreIntersects(distanceSqr,
                    box.minY - storm.getY(), box.maxY - storm.getY(), visible)) {
                living.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 24, 1, false, true, true));
                apply(level, living, b);
            }
        }
    }
    private static boolean visibleThunder(ShenronAbyssVortexEntity storm, long now) {
        return (int)storm.age(0) % 70 == 0 && storm.visibility(0) > .5D;
    }
    private static void apply(ServerLevel level, LivingEntity victim, ShenronBossEntity owner) {
        long now = clock(level); var n = victim.getPersistentData();
        boolean fresh = !victim.hasEffect(ModMobEffects.VORTEX) || n.getLong(END) <= now;
        victim.addEffect(new MobEffectInstance(ModMobEffects.VORTEX, AbyssVortexRules.EFFECT_DURATION, 0, false, true, true));
        if (!victim.hasEffect(ModMobEffects.VORTEX)) return;
        n.putLong(END, now + AbyssVortexRules.EFFECT_DURATION); n.putUUID(OWNER, owner.getUUID());
        // First pulse on application gives exactly 20 pulses during a fresh 200-tick status.
        if (fresh) n.putLong(NEXT, now);
        track(VICTIMS, level, victim.getUUID());
    }
    private static void clear(LivingEntity victim) {
        var n = victim.getPersistentData(); n.remove(END); n.remove(NEXT); n.remove(OWNER);
        victim.removeEffect(ModMobEffects.VORTEX);
    }
    /** Revoke loaded statuses immediately; unloaded victims validate the owner before pulsing. */
    public static void abort(ShenronBossEntity boss) {
        if (!(boss.level() instanceof ServerLevel level)) return;
        boss.getPersistentData().remove(ACTIVE);
        boss.getPersistentData().remove(UNTIL);
        Set<UUID> victims = VICTIMS.get(level);
        if (victims == null) return;
        for (UUID id : List.copyOf(victims)) {
            if (level.getEntity(id) instanceof LivingEntity victim
                    && victim.getPersistentData().hasUUID(OWNER)
                    && boss.getUUID().equals(victim.getPersistentData().getUUID(OWNER))) {
                clear(victim);
                victims.remove(id);
            }
        }
    }
    private static void status(ServerLevel level, LivingEntity victim) {
        var n = victim.getPersistentData(); long now = clock(level);
        if (!victim.isAlive() || !victim.hasEffect(ModMobEffects.VORTEX) || n.getLong(END) <= now) { clear(victim); return; }
        Entity owner = n.hasUUID(OWNER) ? level.getEntity(n.getUUID(OWNER)) : null;
        if (!(owner instanceof ShenronBossEntity boss) || !boss.isAlive() || boss.isRemoved()
                || boss.isCombatSuppressed() || !eligible(boss, victim)) { clear(victim); return; }
        if (now >= n.getLong(NEXT)) {
            // Refreshing the status NEVER resets this independent periodic damage deadline.
            n.putLong(NEXT, now + AbyssVortexRules.DAMAGE_INTERVAL);
            var type = level.registryAccess().registryOrThrow(net.minecraft.core.registries.Registries.DAMAGE_TYPE).getHolderOrThrow(VORTEX_DAMAGE);
            victim.hurt(new net.minecraft.world.damagesource.DamageSource(type, owner), AbyssVortexRules.DAMAGE);
        }
    }
    @SubscribeEvent public static void tick(LevelTickEvent.Post e) {
        if (!(e.getLevel() instanceof ServerLevel level)) return;
        Set<UUID> storms = STORMS.get(level);
        if (storms != null) for (UUID id : List.copyOf(storms)) {
            if (level.getEntity(id) instanceof ShenronAbyssVortexEntity storm) step(level, storm); else storms.remove(id);
        }
        Set<UUID> victims = VICTIMS.get(level);
        if (victims != null) for (UUID id : List.copyOf(victims)) {
            if (level.getEntity(id) instanceof LivingEntity victim) { status(level, victim); if (!victim.getPersistentData().contains(END)) victims.remove(id); }
            else victims.remove(id);
        }
    }
    @SubscribeEvent public static void join(EntityJoinLevelEvent e) {
        if (!(e.getLevel() instanceof ServerLevel level)) return;
        if (e.getEntity() instanceof ShenronAbyssVortexEntity storm) track(STORMS, level, storm.getUUID());
        if (e.getEntity() instanceof LivingEntity victim && victim.getPersistentData().contains(END)) {
            long remaining = victim.getPersistentData().getLong(END) - clock(level);
            if (remaining > 0 && victim.hasEffect(ModMobEffects.VORTEX))
                victim.forceAddEffect(new MobEffectInstance(ModMobEffects.VORTEX,
                        (int)Math.min(AbyssVortexRules.EFFECT_DURATION, remaining), 0, false, true, true), null);
            track(VICTIMS, level, victim.getUUID());
        }
    }
    @SubscribeEvent public static void leave(EntityLeaveLevelEvent e) {
        if (!(e.getLevel() instanceof ServerLevel level)) return;
        Set<UUID> storms = STORMS.get(level), victims = VICTIMS.get(level);
        if (storms != null) storms.remove(e.getEntity().getUUID()); if (victims != null) victims.remove(e.getEntity().getUUID());
        if (e.getEntity() instanceof ShenronAbyssVortexEntity storm
                && storm.getRemovalReason() != Entity.RemovalReason.UNLOADED_TO_CHUNK
                && storm.ownerUUID() != null && level.getEntity(storm.ownerUUID()) instanceof ShenronBossEntity b) {
            var n = b.getPersistentData();
            if (n.hasUUID(ACTIVE) && n.getUUID(ACTIVE).equals(storm.getUUID())) { n.remove(ACTIVE); n.remove(UNTIL); }
        }
    }
    @SubscribeEvent public static void clone(PlayerEvent.Clone e) { if (e.isWasDeath()) clear(e.getEntity()); }
    @SubscribeEvent public static void unload(LevelEvent.Unload e) { STORMS.remove(e.getLevel()); VICTIMS.remove(e.getLevel()); }
}
