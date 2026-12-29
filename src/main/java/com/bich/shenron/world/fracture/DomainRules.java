package com.bich.shenron.world.fracture;

import com.bich.shenron.reborn.monster.DragonPhase3;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.boss.wither.WitherBoss;
import net.minecraft.world.entity.boss.enderdragon.EndCrystal;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import java.util.*;
import static com.bich.shenron.world.fracture.DomainSignal.Kind.*;

/** One clock and one warning per arena, separate from the guardian skill controller. */
final class DomainRules {
    final DomainSenses senses = new DomainSenses();
    private final Map<BlockPos, Long> growth = new HashMap<>();
    private final Set<UUID> struck = new HashSet<>();
    private final List<ServerPlayer> targets = new ArrayList<>();
    private final Set<UUID> crystals = new HashSet<>();
    private int cycle, consumed, decay, decayingPhase;
    private long next, crystalScan;
    private boolean triggered;
    DomainSignal signal;

    // Reserve only the next telegraphed location. Materialize it at the release tick.
    private Mob reserve;
    private int flank;

    static Mob throneHost(WitherBoss boss, LivingEntity target) {
        var d = DomainBoundary.forEntity(boss);
        if (d == null || !d.owner().equals(boss.getUUID()) || d.energy != RelicEnergy.DESTRUCTION
                || d.trial.combatPhase < 2 || !d.applies(target) || !(boss.level() instanceof ServerLevel level)) return null;
        var rules = d.rules;
        if (rules.reserve == null) {
            var host = net.minecraft.world.entity.EntityType.WITHER_SKELETON.create(level);
            if (host == null) return null;
            host.setCanPickUpLoot(false);
            host.setItemSlot(net.minecraft.world.entity.EquipmentSlot.MAINHAND,
                    new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.STONE_SWORD));
            host.getPersistentData().putUUID(GuardianCombat.OWNER, boss.getUUID());
            rules.reserve = host;
        }
        var host = rules.reserve;
        double range = GuardianCombatConfig.range(GuardianAttack.POSSESSION);
        double heading = Math.atan2(boss.getZ() - target.getZ(), boss.getX() - target.getX());
        for (int i = 0; i < 24; ++i) {
            double angle = heading + ((rules.flank + i * 5) % 12) * Math.PI / 6;
            double radius = i < 12 ? 10 : 16;
            var at = new Vec3(Math.floor(target.getX() + radius * Math.cos(angle)) + .5, d.center.y,
                    Math.floor(target.getZ() + radius * Math.sin(angle)) + .5);
            if (boss.distanceToSqr(at) > range * range) continue;
            host.setPos(at);
            if (safeHost(d, host, level) && boss.hasLineOfSight(host)) {
                rules.flank = (rules.flank + i * 5 + 4) % 12;
                return host;
            }
        }
        return null;
    }

    private static boolean safeHost(DomainInstance d, Mob host, ServerLevel level) {
        var at = host.blockPosition();
        if (!level.hasChunksAt(at.offset(-2, 0, -2), at.offset(2, 0, 2))
                || !DomainBoundary.safe(d, host, level, host.position())
                || !level.getBlockState(at.below()).isFaceSturdy(level, at.below(), net.minecraft.core.Direction.UP)
                || level.getBlockState(at).is(net.minecraft.tags.BlockTags.FIRE)
                || level.getBlockState(at).is(Blocks.WITHER_ROSE)
                || !level.noCollision(host, host.getBoundingBox())) return false;
        for (var p : level.players())
            if (!p.isSpectator() && p.distanceToSqr(host) < 5 * 5) return false;
        return level.getEntitiesOfClass(Mob.class, host.getBoundingBox().inflate(1.5), Mob::isAlive).isEmpty();
    }

    static boolean bindHost(Mob mob) {
        if (mob.isAddedToLevel()) return true;
        var d = DomainBoundary.forEntity(mob);
        if (d == null || d.rules.reserve != mob || !d.fighting() || d.trial.combatPhase < 2
                || !(mob.level() instanceof ServerLevel level) || !safeHost(d, mob, level)) return false;
        d.rules.reserve = null;
        return level.addFreshEntity(mob);
    }

    static boolean releaseHost(WitherBoss boss, Mob mob) {
        if (mob.level().dimension() != RelicEnergy.DESTRUCTION.arena()
                || !mob.getPersistentData().hasUUID(GuardianCombat.OWNER)
                || !boss.getUUID().equals(mob.getPersistentData().getUUID(GuardianCombat.OWNER))) return false;
        mob.discard();
        return true;
    }

    // Only the active guardian may place short-lived fire inside its own vault.
    // Do not grant ordinary block writes, propagation or edits to the permanent shell.
    static void ignite(WitherBoss boss, BlockPos pos) {
        if (!(boss.level() instanceof ServerLevel level) || !level.hasChunkAt(pos)
                || !level.isEmptyBlock(pos) || !net.neoforged.neoforge.event.EventHooks.canEntityGrief(level, boss)
                || !net.minecraft.world.level.block.BaseFireBlock.canBePlacedAt(level, pos, boss.getDirection())) return;
        var d = DomainBoundary.forEntity(boss);
        if (d == null || d.energy != RelicEnergy.DESTRUCTION || !d.owner().equals(boss.getUUID())
                || !d.fighting() || !d.fits(new AABB(pos)) || !DomainBoundary.breakable(level, pos)
                || d.rules.growth.size() >= 128) return;
        if (DomainTerrain.write(level, pos, net.minecraft.world.level.block.BaseFireBlock.getState(level, pos)))
            d.rules.growth.put(pos.immutable(), level.getGameTime() + 100);
    }

    void phase(DomainInstance d, ServerLevel level, LivingEntity boss, long now) {
        level.playSound(null, boss.blockPosition(), SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.HOSTILE, 2, .45f + d.phase * .22f);
        if (d.energy == RelicEnergy.DESTRUCTION) {
            decayingPhase = d.phase;
            decay = 0;
        }
        next = Math.max(next, now + 40);
    }

    void tick(DomainInstance d, ServerLevel level, LivingEntity boss, long now) {
        if (d.layout != null) {
            expire(level, now);
            if (decayingPhase > 1) crumble(d, level);
        }
        if (boss instanceof EnderDragon dragon && (com.bich.shenron.reborn.monster.DragonPhase2.inTransition(dragon)
                || DragonPhase3.inTransition(dragon)
                || dragon.getPhaseManager().getCurrentPhase().getPhase() == net.minecraft.world.entity.boss.enderdragon.phases.EnderDragonPhase.DYING || dragon.isDeadOrDying())) {
            if (signal != null) publish(level, d, null);
            next = now + 50;
            return;
        }
        targets.clear();
        if (d.layout == null) {
            for (var player : level.players()) {
                if (!d.accepts(player) || player.isCreative()) continue;
                targets.add(player);
                edge(d, player, now);
            }
        } else {
            for (var id : d.members.keySet()) {
                if (!(level.getEntity(id) instanceof ServerPlayer player) || !d.accepts(player)
                        || player.isCreative() || !d.fits(player.getBoundingBox())) continue;
                targets.add(player);
                if (!d.layout.ruin() && now % 3 == 0) senses.sample(player);
            }
        }
        if (boss instanceof net.minecraft.world.entity.monster.warden.Warden warden)
            senses.listen(d, warden, now);
        if (next == 0) next = now + 55;
        if (d.layout == null && signal == null && now >= next && !targets.isEmpty() && now >= crystalScan) {
            crystalScan = now + 20;
            crystals.clear();
            for (var c : level.getEntitiesOfClass(EndCrystal.class, new AABB(d.center, d.center).inflate(96, 128, 96)))
                if (c.isAlive()) crystals.add(c.getUUID());
        }
        var attack = GuardianAppearance.combat(boss).attack();
        if (attack == GuardianAttack.PHASE || attack == GuardianAttack.STAGGER || attack == GuardianAttack.BARRAGE
                || attack == GuardianAttack.CHARGE || attack == GuardianAttack.POSSESSION || attack == GuardianAttack.SEIZE) {
            if (signal != null) publish(level, d, null);
            next = Math.max(next, now + 10);
            return;
        }
        if (signal == null && now >= next && !targets.isEmpty()) {
            var p = targets.get(Math.floorMod(cycle, targets.size()));
            DomainSignal.Kind kind;
            Vec3 at = p.position();
            boolean crystal = false;
            switch (d.energy) {
                case ABYSSAL -> {
                    var heart = boss.getHealth() < boss.getMaxHealth() * .58 && cycle % 4 == 2 ? catalyst(d, level) : null;
                    if (heart != null) { kind = RESURRECTION; at = Vec3.atCenterOf(heart); }
                    else if (d.phase >= 2 && cycle % 3 == 1 && senses.lastHeard() != null) {
                        kind = ROOTS;
                        at = senses.lastHeard();
                    } else if (cycle % 3 == 2) kind = HUNT;
                    else { kind = HEARTBEAT; at = boss.position(); }
                }
                case DESTRUCTION -> {
                    kind = switch (cycle % 5) {
                        case 0 -> THRONE;
                        case 1 -> CORRUPTION;
                        case 2 -> PILLARS;
                        case 3 -> d.phase >= 2 ? DESTRUCTION : THRONE;
                        default -> d.phase == 3 ? STORM : CORRUPTION;
                    };
                    if (kind == THRONE) at = d.center;
                    if (kind == PILLARS) at = new Vec3(at.x, d.center.y, at.z);
                }
                case ETERNITY -> {
                    crystals.removeIf(id -> !(level.getEntity(id) instanceof EndCrystal c) || !c.isAlive());
                    crystal = !crystals.isEmpty();
                    kind = switch (cycle % 4) {
                        case 0 -> GRAVITY;
                        case 1 -> RIFT;
                        case 2 -> d.phase >= 2 ? PULL : GRAVITY;
                        default -> d.phase >= 3 ? COLLAPSE : RIFT;
                    };
                    if (crystal) {
                        var c = level.getEntity(crystals.iterator().next());
                        if (c != null) level.sendParticles(ParticleTypes.END_ROD, c.getX(), c.getY(), c.getZ(), 20, 1, 2, 1, .05);
                    }
                }
                default -> throw new IllegalStateException();
            }
            cycle++;
            triggered = false;
            struck.clear();
            var warning = new DomainSignal(kind, at, now, d.phase, crystal);
            publish(level, d, warning);
            level.playSound(null, BlockPos.containing(at), switch (d.energy) {
                case ABYSSAL -> SoundEvents.WARDEN_HEARTBEAT;
                case DESTRUCTION -> SoundEvents.WITHER_AMBIENT;
                case ETERNITY -> SoundEvents.AMETHYST_BLOCK_CHIME;
            }, SoundSource.HOSTILE, 2.7f, .74f + .07f * d.phase);
            next = now + Math.max(warning.delay() + warning.lifetime() + 9,
                    DomainConfig.of(d.energy).interval.get() - 10L * (d.phase - 1));
        }
        if (signal == null) return;
        int age = (int)(now - signal.start() - signal.delay());
        if (age >= signal.lifetime()) { publish(level, d, null); return; }
        if (age < 0) return;
        if (!triggered) {
            triggered = true;
            trigger(d, level, boss, now);
        }
        for (var p : targets) apply(boss, p, age);
        if (d.layout == null && now % 5 == 0) {
            // Deflect arrows only in the local anomaly, at most three times per flight.
            var at = signal.origin();
            for (var arrow : level.getEntitiesOfClass(AbstractArrow.class, new AABB(at, at).inflate(10))) {
                if (!(arrow.getOwner() instanceof ServerPlayer player) || !d.accepts(player)
                        || arrow.getDeltaMovement().lengthSqr() < .01) continue;
                int bends = arrow.getPersistentData().getInt("ShenronVoidBends");
                if (bends >= 3) continue;
                arrow.setDeltaMovement(arrow.getDeltaMovement().yRot((arrow.getId() % 2 == 0 ? 1 : -1) * .032f));
                arrow.hasImpulse = true;
                arrow.getPersistentData().putInt("ShenronVoidBends", bends + 1);
            }
        }
    }

    private static void edge(DomainInstance d, ServerPlayer p, long now) {
        if (now % 4 != 0) return;
        var outward = p.position().subtract(d.center).multiply(1, 0, 1);
        double distance = outward.length();
        double strength = Math.clamp((distance - d.radius + 18) / 18, 0, 1);
        if (strength <= 0) return;
        var normal = outward.normalize();
        var drag = normal.scale(-Math.min(.06, .17 * Math.max(0, normal.dot(p.getDeltaMovement()))) * strength);
        double swirl = .019 * strength * Math.sin(now * .11);
        p.push(drag.x - normal.z * swirl, 0, drag.z + normal.x * swirl);
        p.hurtMarked = true;
    }

    private void apply(LivingEntity boss, ServerPlayer p, int age) {
        var kind = signal.kind();
        if (kind == HUNT || kind == ROOTS || kind == RESURRECTION) return;
        for (int i = 0; i < signal.count(); i++) {
            Vec3 v = signal.point(i).subtract(p.position());
            double radial = v.horizontalDistance();
            double radius = signal.radius(age);
            if (signal.wave()) {
                if (Math.abs(radial - radius) > 1.25 || !p.onGround() || Math.abs(v.y) > 6) continue;
            } else if (radial > radius || kind != STORM && Math.abs(v.y) > (kind == PULL ? 12 : 5)) continue;
            switch (kind) {
                case GRAVITY -> {
                    if (!p.onGround() && !p.isFallFlying() && !p.getAbilities().flying && p.getDeltaMovement().y < .5) {
                        p.push(0, signal.crystal() ? .049 : .037, 0);
                        p.hurtMarked = true;
                    }
                }
                case PULL -> {
                    if (radial > 1 && !p.isShiftKeyDown()) {
                        var force = v.normalize().scale(signal.crystal() ? .087 : .065);
                        p.push(force.x, force.y * .42, force.z);
                        p.hurtMarked = true;
                    }
                }
                case CORRUPTION -> {
                    if (age % 12 == 0) DomainCombat.afflict(p, boss, MobEffects.WITHER, 65);
                }
                case DESTRUCTION, RIFT -> {
                    if (age % 16 == 0) DomainCombat.special(boss, p, signal.crystal() ? 6 : 4);
                }
                default -> {
                    if (age > 0 && !signal.wave() || !struck.add(p.getUUID())) return;
                    if (kind == THRONE && p.isBlocking()) return;
                    float damage = switch (kind) { case COLLAPSE -> 15; case STORM -> 11; default -> 7; };
                    DomainCombat.special(boss, p, damage);
                }
            }
            return;
        }
    }

    private BlockPos catalyst(DomainInstance d, ServerLevel level) {
        int ring = d.layout.inner() / 2;
        var center = BlockPos.containing(d.center);
        for (var pos : List.of(center.east(ring), center.west(ring), center.south(ring))) {
            int bit = d.layout.catalyst(pos.getX() - center.getX(), pos.getZ() - center.getZ());
            if ((consumed & bit) == 0 && level.getBlockState(pos).is(DomainBlocks.HEART.get())) return pos;
        }
        return null;
    }
    private void trigger(DomainInstance d, ServerLevel level, LivingEntity boss, long now) {
        switch (signal.kind()) {
            case HUNT -> {
                senses.huntUntil = now + 130;
                for (var p : targets) DomainCombat.afflict(p, boss, MobEffects.DARKNESS, 110);
            }
            case RESURRECTION -> {
                var at = BlockPos.containing(signal.origin());
                int bit = d.layout.catalyst(at.getX() - d.layout.x(), at.getZ() - d.layout.z());
                if (bit != 0 && (consumed & bit) == 0 && level.getBlockState(at).is(DomainBlocks.HEART.get())
                        && DomainTerrain.write(level, at, Blocks.AIR.defaultBlockState())) {
                    consumed |= bit;
                    boss.heal(boss.getMaxHealth() * .065f);
                    level.sendParticles(com.bich.shenron.world.fracture.abyssal.WRParticles.SOUL_WISP.get(), at.getX(), at.getY(), at.getZ(), 20, 1, 1, 1, .1);
                }
            }
            case ROOTS, PILLARS -> {
                boolean root = signal.kind() == ROOTS;
                for (int i = 0; i < (root ? 9 : signal.count()); i++) {
                    Vec3 p = root ? signal.origin().add(i - 4, 0, Math.sin(i) * 2) : signal.point(i);
                    var base = BlockPos.containing(p.x, d.center.y, p.z);
                    int height = root ? 2 + (i % 3) : 7 + i;
                    for (int y = 0; y < height; y++) {
                        var at = base.above(y);
                        if (!d.fits(new AABB(at)) || !level.isEmptyBlock(at)
                                || !level.getEntitiesOfClass(LivingEntity.class, new AABB(at).inflate(.25)).isEmpty()) break;
                        var block = root ? DomainBlocks.GLOW.get() : Blocks.POLISHED_BLACKSTONE_BRICKS;
                        if (DomainTerrain.write(level, at, block.defaultBlockState())) growth.put(at, now + (root ? 89 : 160));
                    }
                }
            }
            default -> {}
        }
    }
    private void crumble(DomainInstance d, ServerLevel level) {
        // Work outwards around the sixteen authored colonnades, never touching their foundations.
        for (int i = 0; i < 12 && decay < 16 * 48; i++, decay++) {
            double angle = (decay % 16) * Math.TAU / 16;
            double r = d.layout.inner() * .72 + (decay / 16 % 3) - 1;
            var pos = BlockPos.containing(d.center.add(Math.cos(angle) * r, 3 + decay / 48, Math.sin(angle) * r));
            if (!DomainBoundary.breakable(level, pos) || level.isEmptyBlock(pos)) continue;
            DomainTerrain.write(level, pos, (decayingPhase == 2 ? Blocks.CRACKED_POLISHED_BLACKSTONE_BRICKS : Blocks.AIR).defaultBlockState());
            if (i == 0) level.sendParticles(ParticleTypes.ASH, pos.getX(), pos.getY(), pos.getZ(), 5, .4, 1, .4, .01);
        }
        if (decay >= 16 * 48) decayingPhase = 0;
    }
    private void expire(ServerLevel level, long now) {
        growth.entrySet().removeIf(entry -> {
            if (entry.getValue() > now) return false;
            var pos = entry.getKey();
            var state = level.getBlockState(pos);
            if (state.is(DomainBlocks.GLOW.get()) || state.is(Blocks.POLISHED_BLACKSTONE_BRICKS)
                    || state.is(net.minecraft.tags.BlockTags.FIRE))
                DomainTerrain.write(level, pos, Blocks.AIR.defaultBlockState());
            return true;
        });
    }
    void suspend(long now) {
        targets.clear();
        signal = null;
        next = Math.max(next, now + 40);
    }

    void clear(ServerLevel level) {
        reserve = null;
        if (!growth.isEmpty()) expire(level, Long.MAX_VALUE);
        targets.clear();
        crystals.clear();
        struck.clear();
        signal = null;
    }
    private void publish(ServerLevel level, DomainInstance d, DomainSignal warning) {
        signal = warning;
        d.revision++;
        DomainPacket.broadcast(level, d);
        FractureData.get(level.getServer()).setDirty();
    }
    CompoundTag save() {
        var tag = new CompoundTag();
        tag.putInt("Cycle", cycle);
        tag.putLong("Next", next);
        tag.putInt("Used", consumed);
        tag.putInt("Decay", decay);
        tag.putInt("DecayPhase", decayingPhase);
        tag.putLong("Hunt", senses.huntUntil);
        var blocks = new ListTag();
        growth.forEach((pos, until) -> {
            var item = new CompoundTag();
            item.putLong("At", pos.asLong());
            item.putLong("Until", until);
            blocks.add(item);
        });
        tag.put("Growth", blocks);
        return tag;
    }
    void load(DomainInstance d, CompoundTag tag) {
        cycle = tag.getInt("Cycle");
        next = tag.getLong("Next");
        consumed = tag.getInt("Used");
        decay = tag.getInt("Decay");
        decayingPhase = tag.getInt("DecayPhase");
        senses.huntUntil = tag.getLong("Hunt");
        // Disarm an interrupted telegraph. Its cooldown survives; never land an invisible hit on reconnect.
        var blocks = tag.getList("Growth", Tag.TAG_COMPOUND);
        for (int i = 0; i < Math.min(192, blocks.size()); i++) {
            var item = blocks.getCompound(i);
            var pos = BlockPos.of(item.getLong("At"));
            if (d.layout != null && d.fits(new AABB(pos))) growth.put(pos, item.getLong("Until"));
        }
    }
}
