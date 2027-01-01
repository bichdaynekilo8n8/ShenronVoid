package com.bich.shenron.world.altar;

import com.bich.shenron.world.ChunkAvailability;
import com.bich.shenron.ShenronMod;
import com.bich.shenron.combat.CelestialTerrain;
import com.bich.shenron.combat.LindverCombatController;
import com.bich.shenron.entity.LindverEntity;
import com.bich.shenron.entity.ShenronBossEntity;
import com.bich.shenron.registry.ModEntities;
import com.bich.shenron.world.UnknownRealm;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.TicketType;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import net.neoforged.neoforge.event.entity.EntityTravelToDimensionEvent;
import net.neoforged.neoforge.event.entity.ProjectileImpactEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.level.ExplosionEvent;
import net.neoforged.neoforge.event.level.LevelEvent;
import net.neoforged.neoforge.event.tick.EntityTickEvent;
import net.neoforged.neoforge.event.tick.LevelTickEvent;

import java.util.ArrayList;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;

/** Owns the arena lease. Phase transitions and all combat timelines stay on the native actors. */
@EventBusSubscriber(modid = ShenronMod.MODID)
public final class AltarEncounter {
    private static final String OWNER = "ShenronVoidAltarEncounter";
    private static final Vec3 CORE = new Vec3(0, 1, 0);
    private static final int EMPTY_GRACE = 100;
    private static final TicketType<UUID> TICKET = TicketType.create("shenron_altar_encounter", UUID::compareTo);
    private static final Map<ServerLevel, Runtime> RUNNING = new WeakHashMap<>();
    private static final class Runtime {
        UUID owner;
        ChunkPos ticket;
        long emptySince = -1;
        long requestedAt;
        boolean quiet;
    }

    private AltarEncounter() { }

    public static Vec3 anchor() { return CORE; }

    public static ArenaBoundary boundary(ServerLevel level) {
        return level.dimension().equals(UnknownRealm.KEY)
                ? ArenaBoundary.forLayout(ShatteredAltarData.get(level).layoutVersion()) : null;
    }

    public static boolean contains(ServerLevel level, BlockPos pos) {
        var boundary = boundary(level);
        return boundary != null && boundary.contains(pos);
    }

    public static boolean activeFor(Entity subject, UUID id) {
        return subject.level() instanceof ServerLevel level && level.dimension().equals(UnknownRealm.KEY)
                && id.equals(ShatteredAltarData.get(level).encounter()) && inside(level, subject);
    }

    private static boolean inside(ServerLevel level, Entity entity) {
        var boundary = boundary(level);
        return boundary != null && boundary.contains(entity.getBoundingBox());
    }

    public static UUID owner(Entity entity) {
        if (entity == null || entity.level().isClientSide) return null;
        var tag = entity.getPersistentData();
        return tag.hasUUID(OWNER) ? tag.getUUID(OWNER) : null;
    }

    public static boolean bound(Entity entity) { return owner(entity) != null; }

    public static boolean ownsEncounter(ShenronBossEntity boss) {
        return boss.level() instanceof ServerLevel level && level.dimension().equals(UnknownRealm.KEY)
                && boss.getUUID().equals(owner(boss))
                && boss.getUUID().equals(ShatteredAltarData.get(level).encounter());
    }

    public static int layout(Entity entity) {
        if (entity instanceof ShenronBossEntity boss && entity.level().isClientSide) return boss.altarLayout();
        return bound(entity) && entity.level() instanceof ServerLevel level ? ShatteredAltarData.get(level).layoutVersion() : 0;
    }

    public static <T extends Entity> T inherit(Entity caster, T child) {
        UUID id = owner(caster);
        if (id != null) child.getPersistentData().putUUID(OWNER, id);
        return child;
    }

    public static boolean affects(Entity caster, Entity subject) {
        if (caster instanceof ShenronBossEntity shenron && shenron.isCovenantSummoning()) return false;
        if (caster instanceof ShenronBossEntity boss && caster.level().isClientSide && boss.altarLayout() != 0) {
            var footprint = ArenaBoundary.forLayout(boss.altarLayout());
            return subject != null && subject.level() == boss.level() && footprint != null
                    && footprint.contains(boss.getBoundingBox()) && footprint.contains(subject.getBoundingBox());
        }
        if (!bound(caster)) return true;
        if (subject == null || caster.level() != subject.level() || !(caster.level() instanceof ServerLevel level))
            return false;
        var state = RUNNING.get(level);
        return (state == null || !owner(caster).equals(state.owner) || !state.quiet)
                && inside(level, caster) && inside(level, subject);
    }

    public static boolean affectsAt(Entity caster, Level level, double x, double y, double z) {
        if (caster == null) return true;
        int version = layout(caster);
        if (version == 0) return !bound(caster);
        return level == caster.level() && ArenaBoundary.forLayout(version).contains(BlockPos.containing(x, y, z));
    }

    public static boolean canBreak(Entity source, ServerLevel level, BlockPos pos) {
        return !bound(source) || source.level() == level && contains(level, pos)
                && AltarReconstruction.isBlueprintPosition(level, pos);
    }

    public static Vec3 clipFlight(Entity caster, Vec3 from, Vec3 to) {
        if (!bound(caster)) return to;
        Vec3 last = from;
        int steps = Math.max(1, (int) Math.ceil(from.distanceTo(to) * 4));
        for (int i = 1; i <= steps; i++) {
            Vec3 next = from.lerp(to, i / (double) steps);
            if (!affectsAt(caster, caster.level(), next.x, next.y, next.z)) return last;
            last = next;
        }
        return to;
    }

    public static boolean fits(Entity caster, Level level, AABB box) {
        if (!bound(caster)) return true;
        if (level != caster.level() || !(level instanceof ServerLevel server)) return false;
        var boundary = boundary(server);
        return boundary != null && boundary.contains(box);
    }

    public static boolean canTeleport(Entity entity, Level level, Vec3 destination) {
        if (!bound(entity)) return true;
        var box = entity.getBoundingBox().move(destination.subtract(entity.position()));
        return fits(entity, level, box) && ChunkAvailability.hasChunks(level, BlockPos.containing(box.minX, box.minY, box.minZ),
                BlockPos.containing(Math.nextDown(box.maxX), box.maxY, Math.nextDown(box.maxZ)))
                && level.noBlockCollision(entity, box) && !level.containsAnyLiquid(box);
    }

    public static boolean watching(Entity boss, ServerPlayer player) {
        if (boss instanceof ShenronBossEntity shenron && shenron.isCovenantSummoning()) return false;
        return !bound(boss) || player.level() == boss.level() && participant(player);
    }

    public static boolean participant(ServerPlayer player) {
        return player.isAlive() && !player.isSpectator() && !player.isCreative() && inside(player.serverLevel(), player);
    }

    public static boolean core(ServerLevel level, BlockPos pos) {
        return core(ShatteredAltarData.get(level).layoutVersion(), pos);
    }

    public static boolean core(int version, BlockPos pos) {
        if (VoidColosseum.isColosseum(version)) return VoidColosseum.core(pos);
        return version == ShatteredAltar.VERSION && pos.getY() == 0
                && ShatteredAltar.blueprint().originalAt(pos.getX(), pos.getY(), pos.getZ()).zone() == AltarGeometry.Zone.CORE;
    }

    @SubscribeEvent
    public static void interact(PlayerInteractEvent.RightClickBlock event) {
        AltarSigil.interact(event);
    }

    static boolean covenantCoreClear(ServerLevel level) {
        var floor = BlockPos.containing(CORE).below();
        var box = ModEntities.SHENRON.get().getDimensions().makeBoundingBox(CORE);
        var boundary = boundary(level);
        return core(level, floor) && boundary != null && boundary.contains(box)
                && level.getWorldBorder().isWithinBounds(box)
                && level.getBlockState(floor).isFaceSturdy(level, floor, Direction.UP)
                && level.noBlockCollision(null, box) && !level.containsAnyLiquid(box);
    }

    public static ShenronBossEntity summon(ServerLevel level, float yaw) {
        if (!level.dimension().equals(UnknownRealm.KEY)) return null;
        UnknownRealm.initialize(level);
        var data = ShatteredAltarData.get(level);
        if (AltarCovenant.reserved(level) || data.sigil() != null || !core(level, BlockPos.containing(CORE).below())
                || !UnknownRealm.safe(level, CORE)) return null;
        var boss = ModEntities.SHENRON.get().create(level);
        if (boss == null) return null;
        boss.moveTo(CORE.x, CORE.y, CORE.z, yaw, 0);
        boss.getPersistentData().putUUID(OWNER, boss.getUUID());
        if (!inside(level, boss) || !level.noCollision(boss)) return null;
        boss.setPersistenceRequired();
        data.encounter(boss.getUUID(), boss.blockPosition());
        if (level.addFreshEntity(boss)) {
            com.bich.shenron.entity.ShenronSummoningCageEntity.hideForEncounter(level);
            return boss;
        }
        data.encounter(null, null);
        return null;
    }

    static ShenronBossEntity spawnCovenant(ServerLevel level, AltarCovenant.Ritual ritual, float yaw) {
        var data = ShatteredAltarData.get(level);
        if (!ritual.equals(data.covenant()) || data.encounter() != null && !ritual.id().equals(data.encounter())
                || !covenantCoreClear(level)) return null;
        var boss = ModEntities.SHENRON.get().create(level);
        if (boss == null) return null;
        boss.setUUID(ritual.id());
        boss.moveTo(CORE.x, CORE.y, CORE.z, yaw, 0);
        boss.getPersistentData().putUUID(OWNER, ritual.id());
        boss.lockForCovenant(ritual.start());
        boss.faceCovenant(yaw);
        boss.setPersistenceRequired();
        data.encounter(boss.getUUID(), boss.blockPosition());
        if (level.addFreshEntity(boss)) return boss;
        data.encounter(null, null);
        return null;
    }

    static void cancelCovenant(ServerLevel level, UUID id) {
        var data = ShatteredAltarData.get(level);
        if (!id.equals(data.encounter())) return;
        clear(level, data, id);
        if (level.getEntity(id) instanceof ShenronBossEntity boss && boss.isCovenantSummoning()) boss.discard();
    }

    public static ShenronBossEntity replaceForCommand(ShenronBossEntity original, int phase, LivingEntity focus) {
        if (!(original.level() instanceof ServerLevel level)) return null;
        var data = ShatteredAltarData.get(level);
        UUID id = original.getUUID();
        if (data.covenant() != null || !id.equals(owner(original)) || !id.equals(data.encounter())) return null;
        var replacement = ModEntities.SHENRON.get().create(level);
        if (replacement == null) return null;
        Vec3 destination = phase == 1 ? CORE : original.position();
        replacement.moveTo(destination.x, destination.y, destination.z, original.getYRot(), 0);
        if (original.hasCustomName()) replacement.setCustomName(original.getCustomName());
        replacement.setPersistenceRequired();
        replacement.getPersistentData().putUUID(OWNER, replacement.getUUID());
        if (!canTeleport(replacement, level, destination)) return null;

        data.encounter(replacement.getUUID(), replacement.blockPosition());
        if (!level.addFreshEntity(replacement) || !replacement.configurePhaseForCommand(phase, focus)) {
            clear(level, data, replacement.getUUID());
            replacement.discard();
            data.encounter(id, original.blockPosition());
            return null;
        }
        discardChildren(level, id);
        original.discard();
        return replacement;
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void join(EntityJoinLevelEvent event) {
        if (!(event.getLevel() instanceof ServerLevel level)) return;
        Entity entity = event.getEntity();
        if (!level.dimension().equals(UnknownRealm.KEY)) {
            if (bound(entity)) event.setCanceled(true);
            return;
        }
        if (!bound(entity)) {
            if (entity instanceof Projectile projectile) inherit(projectile.getOwner(), entity);
            if (entity instanceof ShenronBossEntity boss && boss.getShadowOwnerUUID() != null)
                inherit(level.getEntity(boss.getShadowOwnerUUID()), entity);
            if (entity instanceof LindverEntity lindver && lindver.getInvocationOwnerUUID() != null)
                inherit(level.getEntity(lindver.getInvocationOwnerUUID()), entity);
        }
        UUID id = owner(entity);
        if (id != null) {
            var data = ShatteredAltarData.get(level);
            var ritual = data.covenant();
            if (entity instanceof ShenronBossEntity root && id.equals(root.getUUID()) && ritual != null
                    && id.equals(ritual.id()) && data.encounter() == null && inside(level, root))
                data.encounter(id, root.blockPosition());
            boolean dyingRoot = entity instanceof ShenronBossEntity boss
                    && id.equals(boss.getUUID()) && boss.isLastCovenant();
            if (!id.equals(data.encounter()) || !dyingRoot && !inside(level, entity)) event.setCanceled(true);
            else if (entity instanceof ShenronBossEntity boss) {
                boss.setAltarLayout(data.layoutVersion());
                if (id.equals(boss.getUUID()) && ritual != null && id.equals(ritual.id())) boss.lockForCovenant(ritual.start());
                else if (boss.isCovenantSummoning()) boss.releaseCovenant(null);
            }
        } else if (!event.loadedFromDisk() && (entity instanceof ShenronBossEntity || entity instanceof LindverEntity)
                && contains(level, entity.blockPosition())) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void boundaryDamage(LivingIncomingDamageEvent event) {
        Entity victim = event.getEntity();
        Entity caster = event.getSource().getEntity();
        Entity direct = event.getSource().getDirectEntity();
        if (sourceInLastCovenant(caster) || sourceInLastCovenant(direct)
                || !affects(caster, victim) || !affects(direct, victim)
                || caster != null && !affects(victim, caster) || direct != null && !affects(victim, direct))
            event.setCanceled(true);
    }

    private static boolean sourceInLastCovenant(Entity source) {
        if (source instanceof ShenronBossEntity boss && boss.isLastCovenant()) return true;
        UUID id = owner(source);
        return id != null && source.level() instanceof ServerLevel level
                && level.getEntity(id) instanceof ShenronBossEntity boss && boss.isLastCovenant();
    }

    @SubscribeEvent
    public static void projectile(ProjectileImpactEvent event) {
        var projectile = event.getProjectile();
        HitResult hit = event.getRayTraceResult();
        Entity caster = bound(projectile) ? projectile : projectile.getOwner();
        if (bound(caster) && !affectsAt(caster, projectile.level(),
                hit.getLocation().x, hit.getLocation().y, hit.getLocation().z)) {
            event.setCanceled(true);
            projectile.discard();
        }
    }

    @SubscribeEvent
    public static void explosion(ExplosionEvent.Detonate event) {
        var caster = event.getExplosion().getIndirectSourceEntity();
        var direct = event.getExplosion().getDirectSourceEntity();
        if (!(event.getLevel() instanceof ServerLevel level) || !bound(caster) && !bound(direct)) return;
        Entity source = bound(caster) ? caster : direct;
        event.getAffectedBlocks().removeIf(pos -> !canBreak(source, level, pos)
                || AltarReconstruction.protectedFromBreak(level, pos, level.getBlockState(pos)));
        event.getAffectedEntities().removeIf(entity -> !inside(level, entity));
    }

    @SubscribeEvent
    public static void travel(EntityTravelToDimensionEvent event) {
        if (bound(event.getEntity())) event.setCanceled(true);
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void beforeLevel(LevelTickEvent.Pre event) {
        if (!(event.getLevel() instanceof ServerLevel level) || !level.dimension().equals(UnknownRealm.KEY)) return;
        AltarSigil.tick(level);
        if (AltarCovenant.tick(level)) return;
        var data = ShatteredAltarData.get(level);
        UUID id = data.encounter();
        for (ServerPlayer player : level.players()) AltarEffects.reconcile(player, false);
        var running = RUNNING.computeIfAbsent(level, ignored -> new Runtime());
        if (id == null) {
            AltarCovenant.releaseFinished(level);
            release(level, running);
            return;
        }
        Entity entity = level.getEntity(id);
        if (entity instanceof ShenronBossEntity boss) data.encounter(id, boss.blockPosition());
        var position = data.encounterPosition();
        var chunk = new ChunkPos(position);
        if (!id.equals(running.owner) || !chunk.equals(running.ticket)) {
            boolean newEncounter = !id.equals(running.owner);
            release(level, running);
            addEncounterTicket(level, chunk, id);
            running.ticket = chunk;
            running.owner = id;
            running.requestedAt = level.getGameTime();
            if (newEncounter) {
                running.emptySince = -1;
                running.quiet = false;
            }
        }
        AltarCovenant.releaseFinished(level);
        if (!(entity instanceof ShenronBossEntity boss)) {
            if (level.getGameTime() - running.requestedAt >= EMPTY_GRACE && level.areEntitiesLoaded(chunk.toLong()))
                clear(level, data, id);
            return;
        }
        boss.syncAltarBossBars(level);
        if (boss.isLastCovenant()) return;
        boolean occupied = level.players().stream().anyMatch(AltarEncounter::participant);
        if (occupied) {
            running.emptySince = -1;
            running.quiet = false;
        } else if (!boss.isDeathCharging() && !boss.isDeathLanding() && !boss.isDeathCinematic()) {
            if (!running.quiet) {
                running.quiet = true;
                running.emptySince = level.getGameTime();
                boss.releaseAltarTarget();
                boss.clearCommandSkillTestEffects();
                for (Entity member : level.getAllEntities()) {
                    if (member instanceof LindverEntity body && id.equals(owner(body)))
                        LindverCombatController.suspendLinkedBody(level, body);
                }
            } else if (level.getGameTime() - running.emptySince >= EMPTY_GRACE) {
                clear(level, data, id);
                boss.discard();
                return;
            }
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void beforeActor(EntityTickEvent.Pre event) {
        Entity entity = event.getEntity();
        UUID id = owner(entity);
        if (id == null || !(entity.level() instanceof ServerLevel level)) return;
        if (!id.equals(ShatteredAltarData.get(level).encounter())) {
            entity.discard();
            event.setCanceled(true);
            return;
        }
        if (entity instanceof ShenronBossEntity boss && boss.isLastCovenant()) return;
        if (entity instanceof Mob mob) {
            if (mob.getTarget() != null && !affects(mob, mob.getTarget())) {
                if (mob instanceof ShenronBossEntity boss) boss.releaseAltarTarget();
                else {
                    mob.setTarget(null);
                    mob.getNavigation().stop();
                }
            }
        }
        if (!inside(level, entity)) recover(entity, level);
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void afterActor(EntityTickEvent.Post event) {
        Entity entity = event.getEntity();
        if (entity instanceof ShenronBossEntity boss && boss.isLastCovenant()) return;
        if (bound(entity) && entity.level() instanceof ServerLevel level && !inside(level, entity))
            recover(entity, level);
    }

    private static void recover(Entity entity, ServerLevel level) {
        if (entity instanceof Mob mob) {
            Vec3 previous = new Vec3(entity.xo, entity.yo, entity.zo);
            Vec3 destination = canTeleport(entity, level, previous) ? previous : CORE;
            mob.getNavigation().stop();
            entity.setPos(destination);
            entity.setDeltaMovement(Vec3.ZERO);
            entity.fallDistance = 0;
        } else entity.discard();
    }

    public static Vec3 limitMotion(Entity entity, Vec3 delta) {
        if (!bound(entity) || fits(entity, entity.level(), entity.getBoundingBox().move(delta))) return delta;
        if (entity instanceof Mob mob) {
            Vec3 vertical = new Vec3(0, delta.y, 0);
            if (fits(entity, entity.level(), entity.getBoundingBox().move(vertical))) return vertical;
            if (delta.y < 0) {
                mob.getNavigation().stop();
                entity.setPos(CORE);
                entity.setDeltaMovement(Vec3.ZERO);
                entity.fallDistance = 0;
            }
        } else entity.discard();
        return Vec3.ZERO;
    }

    @SubscribeEvent
    public static void leave(EntityLeaveLevelEvent event) {
        if (!(event.getLevel() instanceof ServerLevel level) || !(event.getEntity() instanceof ShenronBossEntity boss)
                || !boss.getUUID().equals(owner(boss)) || boss.getRemovalReason() == null
                || !boss.getRemovalReason().shouldDestroy()) return;
        // Never change tickets or mutate entity storage from an entity-manager callback.
        com.bich.shenron.combat.ServerWorldTasks.enqueue(level, () -> {
            var data = ShatteredAltarData.get(level);
            if (data.covenant() != null && boss.getUUID().equals(data.covenant().id())) AltarCovenant.cancel(level);
            else clear(level, data, boss.getUUID());
        });
    }

    private static void clear(ServerLevel level, ShatteredAltarData data, UUID id) {
        if (!id.equals(data.encounter())) return;
        data.encounter(null, null);
        discardChildren(level, id);
        var runtime = RUNNING.get(level);
        if (runtime != null) release(level, runtime);
    }

    private static void discardChildren(ServerLevel level, UUID id) {
        CelestialTerrain.get(level).cancel(id);
        var children = new ArrayList<Entity>();
        for (Entity entity : level.getAllEntities())
            if (!id.equals(entity.getUUID()) && id.equals(owner(entity))) children.add(entity);
        children.forEach(Entity::discard);
    }

    @SubscribeEvent
    public static void unload(LevelEvent.Unload event) {
        if (event.getLevel() instanceof ServerLevel level) {
            var runtime = RUNNING.remove(level);
            if (runtime != null) release(level, runtime);
        }
    }

    private static void release(ServerLevel level, Runtime running) {
        if (running.ticket != null) removeEncounterTicket(level, running.ticket, running.owner);
        running.ticket = null;
        running.owner = null;
    }

    static void addEncounterTicket(ServerLevel level, ChunkPos chunk, UUID id) {
        level.getChunkSource().addRegionTicket(TICKET, chunk, 2, id, true);
    }

    static void removeEncounterTicket(ServerLevel level, ChunkPos chunk, UUID id) {
        level.getChunkSource().removeRegionTicket(TICKET, chunk, 2, id, true);
    }
}
