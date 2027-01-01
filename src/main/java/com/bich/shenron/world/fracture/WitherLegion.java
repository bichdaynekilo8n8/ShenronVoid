package com.bich.shenron.world.fracture;

import com.bich.shenron.world.ChunkAvailability;
import com.bich.shenron.ShenronMod;
import com.bich.shenron.registry.ModParticles;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.goal.GoalSelector;
import net.minecraft.world.entity.ai.goal.WrappedGoal;
import net.minecraft.world.entity.boss.wither.WitherBoss;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.*;

import static com.bich.shenron.world.fracture.WitherLegionRules.*;

/** One roster per encounter. Saved orders contain UUIDs and deadlines. */
public final class WitherLegion {
    private static final String ROLE = "WitherLegionRole", GENERATION = "WitherLegionEncounter";
    private static final String CREATED = "WitherLegionCreated", EXPIRES = "WitherLegionExpires";
    private static final String PREVIOUS = "WitherLegionPreviousTarget", PICKUP = "WitherLegionPickup";
    private static final ResourceLocation TUNING = ResourceLocation.fromNamespaceAndPath(ShenronMod.MODID, "wither_legion");
    static final String ARROW = "WitherLegionArrow";
    private static final int MIN_RECONCILE = 100, MAX_ATTEMPTS = 12, ANNOUNCE = 6;

    private static final class Entry {
        final Role role;
        final long expires;
        final int slot;
        UUID target;
        long attackAt, pathAt;
        int trainedPhase, stuck;
        Vec3 previous;
        BlockPos lastPosition;

        Entry(Role role, long expires, int slot) {
            this.role = role;
            this.expires = expires;
            this.slot = slot;
        }
    }

    private record Spawn(Role role, UUID recruit, Vec3 position) {}

    private final Set<Integer> approachSlots = new HashSet<>();
    private final WitherBoss boss;
    private final ServerLevel level;
    private final WitherFlight flight;
    private final WitherTactics tactics;
    private final WitherVolley volley;
    private final long generation, reconcileAfter;
    private final CompoundTag state;
    private final Map<UUID, Entry> roster = new LinkedHashMap<>();
    private final int[] reserved = new int[ROLES.length];
    private final Map<UUID, Integer> meleeFocus = new HashMap<>();
    private List<ServerPlayer> contacts = List.of();
    private List<UUID> recruits = List.of();
    private List<Spawn> preview = List.of();
    private boolean announced;
    private UUID commanded;
    private long commandUntil, nextRefill, nextBatch, searchAt;
    private int slotCursor, summonPhase, startCount, added, pending, cursor, batchInterval, live;

    WitherLegion(WitherBoss boss, WitherFlight flight, WitherTactics tactics, WitherVolley volley, CompoundTag state, long now) {
        this.boss = boss;
        this.level = (ServerLevel) boss.level();
        this.flight = flight;
        this.tactics = tactics;
        this.volley = volley;
        this.state = state;
        generation = GuardianAppearance.started(boss);
        reconcileAfter = now + MIN_RECONCILE;
        nextRefill = state.getLong("LegionRefill");
        for (Tag value : state.getList("LegionRoster", Tag.TAG_COMPOUND)) {
            if (!(value instanceof CompoundTag tag) || !tag.hasUUID("Id") || tag.getLong("Until") <= now
                    || roster.size() == MAX_SERVANTS) continue;
            int role = tag.getByte("Role");
            if (role < 0 || role >= ROLES.length) continue;
            int slot = Math.clamp(tag.getInt("Slot"), 0, 1000000);
            var entry = new Entry(ROLES[role], tag.getLong("Until"), slot);
            if (tag.contains("Position")) entry.lastPosition = BlockPos.of(tag.getLong("Position"));
            roster.putIfAbsent(tag.getUUID("Id"), entry);
            slotCursor = Math.max(slotCursor, slot + 1);
        }
        recount();
    }

    private void save() {
        var list = new ListTag();
        roster.forEach((id, entry) -> {
            var tag = new CompoundTag();
            tag.putUUID("Id", id);
            tag.putByte("Role", (byte)entry.role.ordinal());
            tag.putLong("Until", entry.expires);
            tag.putInt("Slot", entry.slot);
            if (entry.lastPosition != null) tag.putLong("Position", entry.lastPosition.asLong());
            list.add(tag);
        });
        state.put("LegionRoster", list);
        state.putLong("LegionRefill", nextRefill);
    }

    private void recount() {
        Arrays.fill(reserved, 0);
        live = 0;
        roster.forEach((id, entry) -> {
            reserved[entry.role.ordinal()]++;
            if (level.getEntity(id) instanceof Mob mob && owns(mob) && mob.isAlive() && !mob.isRemoved()) live++;
        });
    }

    boolean canSummon(LivingEntity target, int phase, long now) {
        if (!(target instanceof ServerPlayer) || now < nextRefill || now < searchAt || pending > 0
                || state.getInt("LegionWaves" + phase) >= waveLimit()
                || missing(phase, reserved) == 0 || !eligible((ServerPlayer) target)) return false;
        var domain = DomainBoundary.forEntity(boss);
        return domain == null || domain.fighting() && domain.applies(target);
    }

    boolean prepare(LivingEntity target, int phase, long now, int windup) {
        if (!canSummon(target, phase, now)) return false;
        summonPhase = phase;
        var box = target.getBoundingBox().inflate(21, 9, 21);
        recruits = level.getEntitiesOfClass(Mob.class, box, mob -> natural(mob, now)).stream()
                .limit(24).map(Entity::getUUID).toList();
        var sample = findSite(EntityType.ZOMBIE.create(level), Role.ZOMBIE, target, cursor, List.of());
        if (sample == null && recruits.isEmpty()) {
            searchAt = now + 50;
            return false;
        }
        pending = startCount = missing(phase, reserved);
        added = 0;
        nextBatch = now + windup;
        nextRefill = nextBatch + GuardianAttack.POSSESSION.execution + reinforcement();
        boolean busy = level.getServer().getAverageTickTimeNanos() >= 46_000_000;
        int size = Math.max(1, batchSize(phase, busy, pending));
        int batches = (pending + size - 1) / size;
        batchInterval = Math.max(4, (batches <= 6 ? 45 : 62) / Math.max(1, batches - 1));
        save();
        return true;
    }

    boolean summonTick(LivingEntity target, long now, long end) {
        if (!(target instanceof ServerPlayer player) || !eligible(player) || (!announced && pending == 0)
                || now < nextBatch - ANNOUNCE || now >= end) return false;
        if (!announced) planBatch(player, now);
        if (now < nextBatch) return false;
        nextBatch = now + batchInterval;
        int before = added;
        for (Spawn spawn : preview) {
            if (roster.size() >= cap(summonPhase)) break;
            if (materialize(spawn, player, now)) { added++; pending--; }
        }
        preview = List.of();
        announced = false;
        if (added > before) {
            if (before == 0) {
                String waves = "LegionWaves" + summonPhase;
                state.putInt(waves, state.getInt(waves) + 1);
            }
            recount();
            save();
            var at = player.getBoundingBox().getCenter();
            level.sendParticles(ModParticles.WITHER_SMOKE.get(), at.x, at.y + 3, at.z, 1, 1, .5, 1, .02);
            boss.playSound(ReincarnatedSounds.boss("possess"), 1.1F, ReincarnatedSounds.pitch());
        }
        return added > before;
    }

    private void planBatch(ServerPlayer player, long now) {
        announced = true;
        boolean busy = level.getServer().getAverageTickTimeNanos() >= 46_000_000;
        int size = batchSize(summonPhase, busy, pending);
        var planned = new ArrayList<Spawn>(size);
        int[] counts = reserved.clone();
        for (int attempt = 0; attempt < size; attempt++) {
            Role role = nextRole(summonPhase, counts);
            if (role == null) break;
            var entry = chooseSite(role, player, now, cursor++, planned);
            if (entry == null) continue;
            counts[role.ordinal()]++;
            planned.add(entry);
            Vec3 point = entry.position();
            level.sendParticles(ParticleTypes.SCULK_SOUL, point.x, point.y + .18, point.z, 5, .27, .25, .27, .025);
            Vec3 origin = volley.muzzle(0);
            var stream = point.add(0, .9, 0).subtract(origin).scale(.18);
            level.sendParticles(ModParticles.WITHER_ABSORB.get(), origin.x, origin.y, origin.z, 0,
                    stream.x, stream.y, stream.z, 1);
        }
        preview = List.copyOf(planned);
    }

    private Role nextRole(int phase, int[] counts) {
        for (int i = 0; i < ROLES.length; i++) {
            Role role = ROLES[Math.floorMod(cursor + i, ROLES.length)];
            if (counts[role.ordinal()] < quota(role, phase)) return role;
        }
        return null;
    }

    void stopWave() {
        pending = 0;
        startCount = added = 0;
        recruits = List.of();
        preview = List.of();
        announced = false;
    }

    long nextBatch() { return nextBatch; }
    int live() { return live; }
    int planned() { return startCount; }
    int summoned() { return added; }

    private boolean natural(Mob mob, long now) {
        return mob.isAlive() && !mob.isNoAi() && !mob.isBaby() && !mob.isPassenger() && !mob.isVehicle()
                && !mob.isPersistenceRequired() && !mob.hasCustomName() && !mob.isLeashed()
                && !mob.getPersistentData().hasUUID(GuardianCombat.OWNER) && !GuardianAppearance.marked(mob)
                && !mob.getType().is(WitherTactics.IMMUNE) && GuardianAppearance.started(mob) < 0
                && mob.getPersistentData().getLong("ShenronPossessionImmune") <= now
                && DomainBoundary.at(level, mob.blockPosition()) == DomainBoundary.forEntity(boss)
                && (mob.getType() == EntityType.ZOMBIE || mob.getType() == EntityType.SKELETON
                    || mob.getType() == EntityType.WITHER_SKELETON || mob.getType() == EntityType.PHANTOM);
    }

    private Spawn chooseSite(Role role, ServerPlayer target, long now, int seed, List<Spawn> planned) {
        if (role.possessed) {
            for (UUID id : recruits) {
                if (level.getEntity(id) instanceof Mob candidate && candidate.getType() == role.type()
                        && natural(candidate, now) && horizontalRange(candidate.position(), target.position())
                        && unoccupied(candidate.position(), planned)
                        && safe(candidate, candidate.position(), role.aerial(), target)) {
                    return new Spawn(role, id, candidate.position());
                }
            }
        }
        var prototype = role.type().create(level);
        if (prototype == null) return null;
        if (role.flanker() && seed % 3 == 0) {
            Vec3 reserve = DomainRules.reserveLegionSite(boss, target);
            if (reserve != null && unoccupied(reserve, planned) && safe(prototype, reserve, false, target))
                return new Spawn(role, null, reserve);
        }
        Vec3 position = findSite(prototype, role, target, seed, planned);
        return position == null ? null : new Spawn(role, null, position);
    }

    private boolean materialize(Spawn spawn, ServerPlayer target, long now) {
        Role role = spawn.role();
        boolean created = spawn.recruit() == null;
        Mob mob;
        if (created) {
            mob = role.type().create(level);
            Vec3 position = spawn.position();
            if (mob == null || !safe(mob, position, role.aerial(), target)) return false;
            mob.moveTo(position.x, position.y, position.z, target.getYRot(), 0);
            if (role.ranged) mob.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.BOW));
            else if (role.flanker()) mob.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.STONE_SWORD));
            mob.setPersistenceRequired();
        } else {
            if (!(level.getEntity(spawn.recruit()) instanceof Mob candidate) || !natural(candidate, now)
                    || candidate.position().distanceToSqr(spawn.position()) > 4
                    || !safe(candidate, candidate.position(), role.aerial(), target)) return false;
            mob = candidate;
        }
        long expires = now + lifetime();
        var data = mob.getPersistentData();
        data.putUUID(GuardianCombat.OWNER, boss.getUUID());
        data.putLong(GENERATION, generation);
        data.putByte(ROLE, (byte)role.ordinal());
        data.putLong(EXPIRES, expires);
        data.putBoolean(CREATED, created);
        data.putBoolean(PICKUP, mob.canPickUpLoot());
        if (mob.getTarget() != null) data.putUUID(PREVIOUS, mob.getTarget().getUUID());
        mob.setCanPickUpLoot(false);
        if (role.aerial()) mob.setNoAi(true);
        mob.setTarget(null);
        var entry = new Entry(role, expires, slotCursor++);
        entry.lastPosition = mob.blockPosition();
        entry.attackAt = now + 22 + entry.slot % 7;
        train(mob, entry, summonPhase);
        install(mob, role);
        if (created && !level.addFreshEntity(mob)) {
            restore(level, mob);
            return false;
        }
        roster.put(mob.getUUID(), entry);
        reserved[role.ordinal()]++;
        GuardianAppearance.heartbeat(mob);
        apparition(mob);
        return true;
    }

    private void apparition(Mob mob) {
        var at = mob.getBoundingBox().getCenter();
        level.sendParticles(ParticleTypes.SCULK_SOUL, at.x, at.y, at.z, 2, .2, .35, .2, .015);
    }

    private static boolean unoccupied(Vec3 position, List<Spawn> planned) {
        return planned.stream().noneMatch(spawn -> spawn.position().distanceToSqr(position) < 4);
    }

    static boolean loading(Entity entity) {
        return entity.getRemovalReason() == Entity.RemovalReason.UNLOADED_TO_CHUNK
                || entity.getRemovalReason() == Entity.RemovalReason.UNLOADED_WITH_PLAYER;
    }

    void departed(Mob mob) {
        if (!tracks(mob)) return;
        if (loading(mob)) roster.get(mob.getUUID()).lastPosition = mob.blockPosition();
        else roster.remove(mob.getUUID());
        recount();
        save();
    }

    private Vec3 findSite(Mob mob, Role role, LivingEntity target, int seed, List<Spawn> planned) {
        if (mob == null) return null;
        var domain = DomainBoundary.forEntity(boss);
        double referenceY = domain == null ? Math.min(target.getY(), boss.getY() + 4) : domain.center.y + 2;
        for (int i = 0; i < MAX_ATTEMPTS; i++) {
            double angle = Math.floorMod(seed * 5 + i * 7, 24) * (Math.PI / 12);
            double radius = (role.ranged ? 14 : role.aerial() ? 12 : 8) + (i % 4) * (role.ranged ? 2 : 1.6);
            double x = Math.floor(target.getX() + Math.cos(angle) * radius) + .5;
            double z = Math.floor(target.getZ() + Math.sin(angle) * radius) + .5;
            var high = BlockPos.containing(x, referenceY + (role.aerial() ? 7 : 5), z);
            if (!ChunkAvailability.hasChunk(level, high)) continue;
            Vec3 at;
            if (role.aerial()) at = new Vec3(x, referenceY + 3 + i % 3, z);
            else {
                var ground = level.clip(new ClipContext(Vec3.atCenterOf(high),
                        new Vec3(x, Math.max(level.getMinBuildHeight() + 1, referenceY - 15), z),
                        ClipContext.Block.COLLIDER, ClipContext.Fluid.ANY, mob));
                if (ground.getType() != HitResult.Type.BLOCK || ground.getDirection() != Direction.UP) continue;
                at = ground.getLocation().add(0, .015, 0);
            }
            if (unoccupied(at, planned) && safe(mob, at, role.aerial(), target)) return at;
        }
        return null;
    }

    private boolean safe(Mob mob, Vec3 at, boolean air, LivingEntity target) {
        var box = mob.getBoundingBox().move(at.subtract(mob.position()));
        var block = BlockPos.containing(at);
        var domain = DomainBoundary.forEntity(boss);
        if (box.minY < level.getMinBuildHeight() + 1 || box.maxY >= level.getMaxBuildHeight()
                || !level.getWorldBorder().isWithinBounds(box)
                || !flight.loaded(new Vec3(box.minX, box.minY, box.minZ), new Vec3(box.maxX, box.maxY, box.maxZ))
                || DomainBoundary.at(level, block) != domain
                || domain != null && (!domain.fighting() || !domain.fits(box))
                || !level.noCollision(mob, box) || level.containsAnyLiquid(box)
                || !flight.visible(boss.getEyePosition(), at.add(0, mob.getEyeHeight(), 0))
                || !flight.visible(at.add(0, mob.getEyeHeight(), 0), target.getEyePosition())
                || !level.getEntitiesOfClass(ServerPlayer.class, box.inflate(4, 14, 4),
                        p -> p.isAlive() && !p.isSpectator()).isEmpty()) return false;
        if (air) return level.noBlockCollision(mob, box.inflate(1, 1.3, 1));
        var base = level.getBlockState(block.below());
        var foot = level.getBlockState(block);
        return base.isFaceSturdy(level, block.below(), Direction.UP) && !base.is(Blocks.MAGMA_BLOCK)
                && !base.is(BlockTags.CAMPFIRES) && !base.is(Blocks.CACTUS)
                && !foot.is(Blocks.WITHER_ROSE) && !foot.is(BlockTags.FIRE) && !foot.is(Blocks.POWDER_SNOW);
    }

    private static boolean horizontalRange(Vec3 a, Vec3 b) {
        double d = a.subtract(b).horizontalDistanceSqr();
        return d >= 64 && d <= 400;
    }

    void tick(int phase, long now) {
        if (commanded != null && (now >= commandUntil
                || !(level.getEntity(commanded) instanceof ServerPlayer player) || player.hasDisconnected() || !eligible(player))) {
            commanded = null;
            GuardianAppearance.legionOrder(boss, 0);
            refreshContacts();
        }
        if (Math.floorMod(now + boss.getId(), 12) == 0) {
            refreshContacts();
            distributeApproach(now);
            var released = new ArrayList<Mob>();
            boolean changed = roster.entrySet().removeIf(record -> {
                var id = record.getKey();
                var entry = record.getValue();
                Entity entity = level.getEntity(id);
                if (entity instanceof Mob mob && owns(mob) && mob.isAlive()) {
                    if (now < entry.expires && GuardianCombatConfig.enabled(GuardianAttack.POSSESSION)
                            && mob.distanceToSqr(boss) <= 100 * 100) {
                        entry.lastPosition = mob.blockPosition();
                        return false;
                    }
                    released.add(mob);
                    return true;
                }
                return now >= entry.expires || entity != null || (now >= reconcileAfter && entry.lastPosition != null
                        && ChunkAvailability.hasChunk(level, entry.lastPosition) && level.isPositionEntityTicking(entry.lastPosition));
            });
            released.forEach(mob -> restore(level, mob));
            recount();
            if (changed || now % 120 == Math.floorMod(-boss.getId(), 12)) save();
        }
        for (var record : roster.entrySet()) {
            var entry = record.getValue();
            if (Math.floorMod(now + entry.slot, 8) != 0 || !(level.getEntity(record.getKey()) instanceof Mob mob)
                    || !mob.isAlive() || !owns(mob)) continue;
            if (entry.trainedPhase != phase) train(mob, entry, phase);
            install(mob, entry.role);
            command(mob, entry, now);
        }
    }

    private void refreshContacts() {
        contacts = tactics.legionContacts().stream().filter(this::eligible).toList();
        meleeFocus.clear();
        for (Entry entry : roster.values()) {
            if (!entry.role.ranged && entry.target != null) meleeFocus.merge(entry.target, 1, Integer::sum);
        }
    }

    private void distributeApproach(long now) {
        approachSlots.clear();
        var counts = new HashMap<UUID, Integer>();
        roster.values().stream().filter(entry -> !entry.role.ranged && entry.target != null)
                .sorted(Comparator.comparingInt(entry -> Math.floorMod(entry.slot - (int)(now / 40), MAX_SERVANTS)))
                .forEach(entry -> {
                    int limit = entry.target.equals(commanded) ? 5 : 4;
                    if (counts.merge(entry.target, 1, Integer::sum) <= limit) approachSlots.add(entry.slot);
                });
    }

    boolean eligible(ServerPlayer player) {
        return tactics.valid(player) && canDrain(player);
    }

    boolean canDrain(ServerPlayer player) {
        if (player.level() != level || player.isSpectator() || player.isCreative() || player.isRemoved()
                || boss.isAlliedTo(player) || player.distanceToSqr(boss) > 128 * 128
                || DomainBoundary.at(level, player.blockPosition()) != DomainBoundary.forEntity(boss)) return false;
        var domain = DomainBoundary.forEntity(boss);
        return domain == null || domain.applies(player);
    }

    boolean order(LivingEntity target, long now) {
        if (!(target instanceof ServerPlayer player) || !eligible(player) || live == 0) return false;
        commanded = player.getUUID();
        commandUntil = now + 120;
        GuardianAppearance.legionOrder(boss, player.getId());
        return true;
    }

    private ServerPlayer choose(Mob mob, Entry entry) {
        ServerPlayer best = null;
        double score = -Double.MAX_VALUE;
        for (ServerPlayer player : contacts) {
            if (!eligible(player)) continue;
            UUID id = player.getUUID();
            boolean ordered = id.equals(commanded);
            boolean airborne = !player.onGround() && (player.isFallFlying() || player.getY() > boss.getY() + 3);
            int assigned = meleeFocus.getOrDefault(id, 0) - (id.equals(entry.target) ? 1 : 0);
            double candidate = tactics.legionThreat(player, entry.role.flanker()) - .7 * mob.distanceTo(player)
                    + (ordered ? 44 : 0) + (id.equals(entry.target) ? 11 : 0);
            if (!entry.role.ranged) candidate -= 12 * Math.max(0, assigned);
            if (entry.role.aerial()) candidate += airborne ? 28 : -12;
            if (candidate > score) { score = candidate; best = player; }
        }
        return best;
    }

    private void command(Mob mob, Entry entry, long now) {
        var target = choose(mob, entry);
        UUID prior = entry.target;
        UUID next = target == null ? null : target.getUUID();
        if (!entry.role.ranged && !Objects.equals(prior, next)) {
            if (prior != null) meleeFocus.merge(prior, -1, Integer::sum);
            if (next != null) meleeFocus.merge(next, 1, Integer::sum);
        }
        entry.target = next;
        if (mob.getTarget() != target) mob.setTarget(target);
        boolean ordered = next != null && next.equals(commanded);
        boolean approach = entry.role.ranged || meleeFocus.getOrDefault(next, 0) <= 4 || approachSlots.contains(entry.slot);
        boolean sight = target != null && flight.visible(mob.getEyePosition(), target.getEyePosition());
        var goal = formation(mob, entry, target, approach, ordered, sight);
        if (target != null) {
            mob.getLookControl().setLookAt(target, 35, 35);
            double d2 = mob.distanceToSqr(target);
            if (now >= entry.attackAt && sight) {
                if (entry.role.ranged && d2 > 16 && d2 < 324) {
                    if (shoot(mob, target, entry)) entry.attackAt = now + 48 + entry.slot % 13;
                } else if (!entry.role.ranged && approach && d2 <= (entry.role.aerial() ? 6.25 : 5.76)) {
                    mob.swing(net.minecraft.world.InteractionHand.MAIN_HAND);
                    mob.doHurtTarget(target);
                    entry.attackAt = now + (entry.role.aerial() ? 48 : 28) + entry.slot % 9;
                }
            }
            if (entry.role.ranged && d2 < 20) entry.pathAt = Math.min(entry.pathAt, now);
        }
        if (entry.role.aerial()) {
            Vec3 step = WitherFlight.limit(goal.subtract(mob.position()).scale(.12), .43);
            var boundary = DomainBoundary.forEntity(boss);
            if (flight.loaded(mob.position(), mob.position().add(step))
                    && (boundary == null || boundary.fits(mob.getBoundingBox().move(step)))
                    && level.noBlockCollision(mob, mob.getBoundingBox().move(step))) {
                mob.setDeltaMovement(step);
                mob.hasImpulse = true;
            } else mob.setDeltaMovement(Vec3.ZERO);
        } else if (now >= entry.pathAt) {
            entry.pathAt = now + 24 + entry.slot % 9;
            if (entry.previous != null && entry.previous.distanceToSqr(mob.position()) < 1 && mob.distanceToSqr(goal) > 6)
                entry.stuck = (entry.stuck + 1) % 5;
            else entry.stuck = 0;
            entry.previous = mob.position();
            var domain = DomainBoundary.forEntity(boss);
            if (goal.distanceToSqr(mob.position()) > 2 && flight.loaded(mob.position(), goal)
                    && (domain == null || domain.fits(mob.getBoundingBox().move(goal.subtract(mob.position())))))
                mob.getNavigation().moveTo(goal.x, goal.y, goal.z, entry.role.flanker() ? 1.14 : 1);
        }
    }

    private Vec3 formation(Mob mob, Entry entry, ServerPlayer target, boolean approach, boolean ordered, boolean sight) {
        var center = target == null ? boss.position() : target.position();
        double angle = Math.floorMod(entry.slot * 5 + entry.stuck * 7, 24) * Math.PI / 12;
        if (entry.role.aerial()) {
            if (approach && target != null && !target.onGround() && mob.distanceToSqr(target) <= 144)
                return target.position().add(WitherFlight.limit(target.getDeltaMovement().scale(5), 2)).add(0, .8, 0);
            return center.add(6 * Math.cos(angle), target == null ? 1 : 3.2, 6 * Math.sin(angle));
        }
        if (entry.role == Role.POSSESSED_ZOMBIE && !ordered) {
            if (target == null || target.distanceToSqr(boss) > 100) {
                center = boss.position();
                return center.add(3.8 * Math.cos(angle), mob.getY() - center.y, 3.8 * Math.sin(angle));
            }
        }
        if (target != null && approach && !entry.role.ranged && (!entry.role.flanker() || mob.distanceToSqr(target) < 20))
            return center.add(.6 * Math.cos(angle), 0, .6 * Math.sin(angle));
        if (entry.role.ranged && !sight) angle += (entry.slot % 2 == 0 ? .7 : -.7);
        double radius = entry.role.ranged ? 10 + entry.slot % 4 : approach ? 3.4 : 6 + entry.slot % 3;
        return center.add(radius * Math.cos(angle), 0, radius * Math.sin(angle));
    }

    private boolean shoot(Mob mob, ServerPlayer target, Entry entry) {
        if (!volley.capacity()) return false;
        boolean predict = entry.role.possessed;
        var from = mob.getEyePosition().add(0, -.16, 0);
        var to = target.getBoundingBox().getCenter();
        if (predict) to = to.add(WitherFlight.limit(target.getDeltaMovement().scale(Math.min(8, mob.distanceTo(target) / 2)), 1.65));
        if (!flight.visible(from, to)) return false;
        var end = to;
        if (!level.getEntitiesOfClass(LivingEntity.class, new AABB(from, end).inflate(.35),
                ally -> ally != mob && (ally == boss || tagged(ally))
                        && ally.getBoundingBox().inflate(.25).clip(from, end).isPresent()).isEmpty()) return false;
        var arrow = new Arrow(level, mob, new ItemStack(Items.ARROW), null);
        arrow.pickup = AbstractArrow.Pickup.DISALLOWED;
        arrow.setBaseDamage((predict ? 2.8 : 2.5) * damage(entry.role, entry.trainedPhase));
        var delta = end.subtract(from);
        arrow.shoot(delta.x, delta.y + delta.horizontalDistance() * .047, delta.z, 1.55F, 1.5F);
        if (!volley.launchServant(arrow)) return false;
        mob.swing(net.minecraft.world.InteractionHand.MAIN_HAND);
        mob.playSound(net.minecraft.sounds.SoundEvents.SKELETON_SHOOT, .45F, 1);
        return true;
    }

    List<UUID> reaper(int count) {
        return roster.keySet().stream().filter(id -> level.getEntity(id) instanceof Mob mob && reaperEligible(mob))
                .sorted(Comparator.comparingDouble(id -> {
                    var mob = (Mob) level.getEntity(id);
                    return mob.getHealth() / mob.getMaxHealth();
                })).limit(count).toList();
    }

    private boolean reaperEligible(Mob mob) {
        return owns(mob) && created(mob) && mob.isAlive() && mob.distanceToSqr(boss) <= 32 * 32
                && DomainBoundary.at(level, mob.blockPosition()) == DomainBoundary.forEntity(boss)
                && flight.visible(boss.getEyePosition(), mob.getBoundingBox().getCenter());
    }

    int sacrifice(List<UUID> selected) {
        int taken = 0;
        for (UUID id : selected) {
            if (taken == 4 || !roster.containsKey(id) || !(level.getEntity(id) instanceof Mob mob) || !reaperEligible(mob)) continue;
            roster.remove(id);
            level.sendParticles(ModParticles.WITHER_ABSORB.get(), mob.getX(), mob.getY(.5), mob.getZ(), 8, .35, .5, .35, .07);
            mob.discard();
            taken++;
        }
        if (taken != 0) { recount(); save(); }
        return taken;
    }

    public static boolean tagged(Entity entity) { return entity.getPersistentData().contains(ROLE, Tag.TAG_BYTE); }
    static boolean created(Entity entity) { return tagged(entity) && entity.getPersistentData().getBoolean(CREATED); }
    static UUID owner(Entity entity) {
        return tagged(entity) && entity.getPersistentData().hasUUID(GuardianCombat.OWNER)
                ? entity.getPersistentData().getUUID(GuardianCombat.OWNER) : null;
    }

    boolean owns(Entity entity) {
        return boss.getUUID().equals(owner(entity)) && entity.getPersistentData().getLong(GENERATION) == generation;
    }

    boolean tracks(Entity entity) { return owns(entity) && roster.containsKey(entity.getUUID()); }

    static boolean validTarget(Mob mob, LivingEntity target) {
        if (!(target instanceof ServerPlayer player) || player.isCreative() || player.isSpectator() || !player.isAlive()
                || !(mob.level() instanceof ServerLevel level) || player.level() != level) return false;
        var owner = owner(mob);
        if (owner == null || !(level.getEntity(owner) instanceof WitherBoss boss) || !boss.isAlive()
                || mob.getPersistentData().getLong(GENERATION) != GuardianAppearance.started(boss)
                || boss.isAlliedTo(player) || mob.isAlliedTo(player) || boss.distanceToSqr(player) > 128 * 128) return false;
        var domain = DomainBoundary.forEntity(boss);
        return DomainBoundary.at(level, mob.blockPosition()) == domain && DomainBoundary.at(level, player.blockPosition()) == domain
                && (domain == null || domain.applies(player) && domain.fits(mob.getBoundingBox()));
    }

    static boolean reconcile(ServerLevel level, Mob mob, boolean join) {
        UUID id = owner(mob);
        var record = FractureData.get(level.getServer()).guardians.get(RelicEnergy.DESTRUCTION);
        var data = mob.getPersistentData();
        int role = data.getByte(ROLE);
        if (id != null && record != null && record.ready && id.equals(record.id) && record.started == data.getLong(GENERATION)
                && role >= 0 && role < ROLES.length && mob.getType() == ROLES[role].type()
                && data.getLong(EXPIRES) > level.getGameTime()
                && GuardianCombatConfig.enabled(GuardianAttack.POSSESSION)) {
            var domain = FractureData.get(level.getServer()).domains.get(id);
            if (domain != null && (domain.resolved || domain.failed || domain.world() != level.dimension())
                    || !join && record.combat != null && record.combat.controlsWither() && !record.combat.ownsServant(mob)) {
                restore(level, mob);
                return !mob.isRemoved();
            }
            if (level.getEntity(id) instanceof WitherBoss boss && !boss.isAlive()) {
                restore(level, mob);
                return !mob.isRemoved();
            }
            if (join) install(mob, ROLES[role]);
            return true;
        }
        restore(level, mob);
        return !mob.isRemoved();
    }

    private static void train(Mob mob, Entry entry, int phase) {
        float fraction = mob.getHealth() / mob.getMaxHealth();
        var role = entry.role;
        tune(mob, Attributes.MAX_HEALTH, health(role, phase) - 1, AttributeModifier.Operation.ADD_MULTIPLIED_BASE);
        tune(mob, Attributes.MOVEMENT_SPEED, speed(role, phase) - 1, AttributeModifier.Operation.ADD_MULTIPLIED_BASE);
        tune(mob, Attributes.ATTACK_DAMAGE, damage(role, phase) - 1, AttributeModifier.Operation.ADD_MULTIPLIED_BASE);
        tune(mob, Attributes.KNOCKBACK_RESISTANCE, role == Role.POSSESSED_ZOMBIE ? .12 : 0, AttributeModifier.Operation.ADD_VALUE);
        mob.setHealth(Math.max(1, fraction * mob.getMaxHealth()));
        entry.trainedPhase = phase;
    }

    private static void tune(Mob mob, net.minecraft.core.Holder<net.minecraft.world.entity.ai.attributes.Attribute> key,
                             double amount, AttributeModifier.Operation operation) {
        var attribute = mob.getAttribute(key);
        if (attribute == null) return;
        attribute.removeModifier(TUNING);
        if (amount != 0) attribute.addPermanentModifier(new AttributeModifier(TUNING, amount, operation));
    }

    private static void install(Mob mob, Role role) {
        replaceGoals(mob.goalSelector, EnumSet.of(Goal.Flag.MOVE, Goal.Flag.LOOK, Goal.Flag.JUMP));
        replaceGoals(mob.targetSelector, EnumSet.of(Goal.Flag.TARGET));
        if (GuardianAppearance.servantSkin(mob) != role.possessed) GuardianAppearance.servantSkin(mob, role.possessed);
    }

    private static void replaceGoals(GoalSelector selector, EnumSet<Goal.Flag> flags) {
        if (selector.getAvailableGoals().stream().anyMatch(goal -> goal.getGoal() instanceof Duty)) return;
        var original = List.copyOf(selector.getAvailableGoals());
        for (WrappedGoal goal : original) selector.removeGoal(goal.getGoal());
        selector.addGoal(0, new Duty(flags, original));
    }

    private static void restoreGoals(GoalSelector selector) {
        var duty = selector.getAvailableGoals().stream().map(WrappedGoal::getGoal)
                .filter(Duty.class::isInstance).map(Duty.class::cast).findFirst().orElse(null);
        if (duty == null) return;
        selector.removeGoal(duty);
        for (WrappedGoal goal : duty.original) selector.addGoal(goal.getPriority(), goal.getGoal());
    }

    private static final class Duty extends Goal {
        private final List<WrappedGoal> original;
        Duty(EnumSet<Flag> flags, List<WrappedGoal> original) { setFlags(flags); this.original = original; }
        @Override public boolean canUse() { return true; }
    }

    static void restore(ServerLevel level, Mob mob) {
        if (created(mob)) { mob.discard(); return; }
        var tag = mob.getPersistentData();
        Entity previous = tag.hasUUID(PREVIOUS) ? level.getEntity(tag.getUUID(PREVIOUS)) : null;
        mob.setCanPickUpLoot(tag.getBoolean(PICKUP));
        if (mob.getType() == EntityType.PHANTOM) mob.setNoAi(false);
        for (String key : List.of(ROLE, CREATED, GENERATION, EXPIRES, PICKUP, PREVIOUS, GuardianCombat.OWNER)) tag.remove(key);
        tag.putLong("ShenronPossessionImmune", level.getGameTime() + 1200);
        GuardianAppearance.servantSkin(mob, false);
        restoreGoals(mob.goalSelector);
        restoreGoals(mob.targetSelector);
        for (var key : List.of(Attributes.MAX_HEALTH, Attributes.MOVEMENT_SPEED, Attributes.ATTACK_DAMAGE, Attributes.KNOCKBACK_RESISTANCE)) {
            var attribute = mob.getAttribute(key);
            if (attribute != null) attribute.removeModifier(TUNING);
        }
        if (!mob.isAlive()) return;
        mob.setHealth(Math.min(mob.getHealth(), mob.getMaxHealth()));
        mob.getNavigation().stop();
        mob.setTarget(previous instanceof LivingEntity living && living.isAlive() ? living : null);
    }

    void clear(boolean retained) {
        stopWave();
        commanded = null;
        GuardianAppearance.legionOrder(boss, 0);
        contacts = List.of();
        meleeFocus.clear();
        approachSlots.clear();
        if (!retained) {
            var members = List.copyOf(roster.keySet());
            roster.clear();
            for (UUID id : members) if (level.getEntity(id) instanceof Mob mob && owns(mob)) restore(level, mob);
            recount();
            save();
        }
    }

    boolean reapReady() { return live >= 2 && boss.getHealth() <= .96F * boss.getMaxHealth() && reaper(2).size() == 2; }
}
