package com.bich.shenron.world.fracture;

import com.bich.shenron.ShenronMod;
import com.bich.shenron.reborn.BetterEnderDragon;
import com.bich.shenron.reborn.monster.DragonPhase3;
import com.bich.shenron.reborn.world.EternityArena;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.*;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import java.util.*;
import static com.bich.shenron.world.fracture.DomainTimeline.State;

/** Coordinates domain construction and recovery around the existing awakening, combat and reward hooks. */
final class DomainLifecycle {
    private static final TicketType<UUID> SOURCE = TicketType.create("sovereign_origin", UUID::compareTo, 80);
    private DomainLifecycle() {}

    static void invite(FractureData data, DomainInstance d, ServerLevel level, LivingEntity boss) {
        int range = DomainConfig.joinRange.get();
        for (var p : level.players()) {
            if (!p.isAlive() || p.isSpectator() || p instanceof net.neoforged.neoforge.common.util.FakePlayer
                    || p.distanceToSqr(boss) > range * range || data.parties.containsKey(p.getUUID())
                    || data.returns.containsKey(p.getUUID())) continue;
            d.include(p);
        }
    }
    static boolean active(LivingEntity boss) {
        if (!(boss.level() instanceof ServerLevel level)) return false;
        var d = FractureData.get(level.getServer()).domains.get(boss.getUUID());
        if (d == null || !d.fighting() || level.dimension() != d.world()) return false;
        if (d.energy != RelicEnergy.ETERNITY) return true;
        var arena = EternityArena.get(level);
        return arena.belongs(d.id) && arena.committed();
    }
    static void abort(FractureData data, DomainInstance d) {
        if (d == null || d.resolved || d.failed) return;
        d.failed = true;
        data.guardians.remove(d.energy, d.trial);
        data.setDirty();
    }
    static void won(ServerLevel level, FractureData data, DomainInstance d) {
        if (!d.fighting()) return;
        d.resolved = true;
        data.guardians.remove(d.energy, d.trial);
        change(level, data, d, State.COLLAPSING, level.getGameTime());
    }

    private static void change(ServerLevel level, FractureData data, DomainInstance d, State state, long now) {
        if (d.state == state) return;
        d.state = state;
        d.since = now;
        if (state == State.FORMING) {
            d.opened = now;
            if (d.energy == RelicEnergy.ETERNITY) { d.lastBeat = -1; d.progress = 0; }
        }
        d.revision++;
        data.setDirty();
        if (level != null) {
            if (state == State.COLLAPSING || state == State.ABORTED || state == State.RESTORING) {
                var actor = d.trial.find(level);
                if (actor != null) DomainCombat.clearBoss(actor);
                for (var player : level.players()) DomainCombat.updatePlayer(data, player, false);
            }
            DomainPacket.broadcast(level, d);
        }
    }

    private static void originTicket(ServerLevel home, DomainInstance d, long now, boolean request) {
        if (home == null || d.layout == null) return;
        if (!request) {
            if (d.originTicket != null) home.getChunkSource().removeRegionTicket(SOURCE, d.originTicket, 2, d.id);
            d.originTicket = null;
        } else if (d.originTicket == null || now % 40 == 0) {
            var chunk = new ChunkPos(d.legacyTransfer ? d.originBlock() : d.trial.lastPosition);
            if (d.originTicket != null && !d.originTicket.equals(chunk))
                home.getChunkSource().removeRegionTicket(SOURCE, d.originTicket, 2, d.id);
            d.originTicket = chunk;
            home.getChunkSource().addRegionTicket(SOURCE, d.originTicket, 2, d.id);
        }
    }

    static void tick(MinecraftServer server, FractureData data, long now) {
        DomainJournal.discover(server,data);
        int builders = 0;
        for (var d : data.domains.values()) if (d.layout != null && !d.fighting()) builders++;
        int writes = Math.max(1, DomainConfig.writes.get() / Math.max(1, builders));
        int columns = Math.max(1, DomainConfig.columns.get() / Math.max(1, builders));
        for (var d : List.copyOf(data.domains.values())) {
            try {
                if (d.inPlace()) {
                    if(now>=d.retryAt) local(server,data,d,now,DomainConfig.sectionCells.get()/Math.max(1,builders));
                } else step(server, data, d, now, writes, columns);
            } catch (RuntimeException ex) {
                ShenronMod.LOGGER.error("Cannot advance domain {} at {}", d.id, d.state, ex);
                if (d.inPlace()) {
                    d.journal.retry();
                    d.retryAt = now + (d.failed ? 200 : 1);
                    d.failed = true;
                    change(server.getLevel(d.world()),data,d,State.ABORTED,now);
                } else if (d.state == State.RECOVERY && d.energy == RelicEnergy.ETERNITY
                        && server.getLevel(d.world()) != null && EternityArena.get(server.getLevel(d.world())).belongs(d.id)) {
                    d.retryAt = now + 20;
                } else if (d.state == State.RECOVERY || d.state == State.CLEANUP) {
                    queueReturns(data, d);
                    release(server, data, d);
                } else {
                    d.failed = true;
                    change(server.getLevel(d.world()), data, d, State.ABORTED, now);
                }
            }
        }
        for (var player : server.getPlayerList().getPlayers()) {
            DomainBoundary.cinematic(data,player);
            if (data.parties.containsKey(player.getUUID()) || data.returns.containsKey(player.getUUID())
                    || RelicEnergy.isolated(player.level().dimension())) DomainBoundary.reconcile(data, player, now);
            if (!data.domains.isEmpty() || now % 20 == 0 || DomainCombat.tracked(player))
                DomainCombat.updatePlayer(data, player, now % 20 == 0);
        }
    }

    private static void local(MinecraftServer server,FractureData data,DomainInstance d,long now,int budget) {
        var level=server.getLevel(d.world());
        if(level==null) return;
        DomainBoundary.register(level,d);
        var journal=d.journal;
        if(d.failed && d.state!=State.RECOVERY && d.state!=State.RESTORING && d.state!=State.CLEANUP)
            change(level,data,d,State.ABORTED,now);
        if(d.state==State.ABORTED) {
            GuardiansOfReality.cancelAwakening(level,data,d.energy,d.trial);
            data.guardians.remove(d.energy,d.trial);
            change(level,data,d,State.RECOVERY,now);
        }
        boolean recover=d.state==State.RECOVERY || d.state==State.RESTORING || d.state==State.CLEANUP;
        boolean ready=journal.prepare(level,d,now,recover);
        var boss=d.trial.find(level);
        if(recover) {
            if(!ready) return;
            if(d.state==State.RECOVERY) {
                d.trial.clearBar();
                if(boss!=null && boss.isDeadOrDying() && now-d.since<240) return;
                if(boss!=null) {
                    GuardiansOfReality.clearCombat(d.trial,boss);
                    DomainCombat.clearBoss(boss);
                }
                if(journal.committed) d.rules.clear(level);
                change(level,data,d,State.RESTORING,now);
            }
            boolean restored=journal.advance(level,1,budget,true);
            if(!restored) { DomainBoundary.guardRestoration(level,d); return; }
            if(!DomainBoundary.finish(level,d,boss)) return;
            if(boss!=null && boss.isAlive()) {
                GuardianAppearance.restore(boss,null);
                GuardianEncounter.restoreHealth(boss);
                if(boss instanceof net.minecraft.world.entity.boss.wither.WitherBoss w) GuardiansOfReality.witherBar(w,null);
            }
            change(level,data,d,State.CLEANUP,now);
            journal.release(level,d.id);
            DomainBoundary.release(level,d);
            data.remove(d);
            data.checkpoint(server);
            return;
        }
        if(!journal.valid(level)) { abort(data,d); return; }
        if(d.state==State.COLLAPSING) {
            if(now%40==0) DomainPacket.broadcast(level,d);
            if(d.view().finished(now)) change(level,data,d,State.RECOVERY,now);
            return;
        }
        if(!ready && now-d.since>2400) { abort(data,d); return; }
        if(boss==null || !d.view().owns(boss) || boss.isDeadOrDying()) {
            if(d.missingSince<0) d.missingSince=now;
            if(now-d.missingSince>400) abort(data,d);
            return;
        }
        d.missingSince=-1;
        if(now%20==0) { d.trial.lastPosition=boss.blockPosition(); data.setDirty(); }
        ServerPlayer focus=null;
        for(var id:d.members.keySet()) if(level.getEntity(id) instanceof ServerPlayer p && d.accepts(p)
                && (d.locked() || p.distanceToSqr(d.trial.origin)<128*128)) { focus=p; break; }
        if(focus==null) {
            if(d.emptySince<0) { d.emptySince=now; d.rules.suspend(now); }
            if(now-d.emptySince>=DomainConfig.emptyGrace.get() || d.members.isEmpty()) abort(data,d);
            if(d.state==State.FORMING || d.state==State.REVEALING) abort(data,d);
            DomainCombat.clearBoss(boss);
            return;
        }
        d.emptySince=-1;
        if(d.state==State.PREPARING) {
            GuardiansOfReality.preparing(level,data,d,boss,now);
            if(!ready || !d.trial.ready) return;
            if(!journal.valid(level)) { abort(data,d); return; }
            if(!DomainBoundary.clearVisitors(level,d)) { abort(data,d); return; }
            change(level,data,d,State.FORMING,now);
            data.checkpoint(server);
        }
        if(d.state==State.FORMING) {
            if(now-d.since>3600) { abort(data,d); return; }
            if(d.progress<d.duration/10 && boss instanceof Mob mob) {
                mob.lookAt(focus,12,15);
                mob.setYRot(mob.getYHeadRot());
                mob.yBodyRot=mob.getYRot();
            }
            int next=d.progress+1;
            double fraction=(next/(double)d.duration-.35)/.50;
            if(fraction<=0 || journal.advance(level,Math.min(1,fraction),budget,false)) d.progress=next;
            int beat=DomainTimeline.beat(d.progress,d.duration,d.view().canonicalTicks());
            DomainCinematic.tick(d,level,boss,beat);
            if(fraction>0 && !DomainBoundary.arrange(level,d,boss,d.progress>=d.duration*.85)) { abort(data,d); return; }
            if(now%5==0 || d.progress==d.duration-18) { d.revision++; DomainPacket.broadcast(level,d); }
            if(d.progress<d.duration) return;
            if(!arrived(server,d,level)) { abort(data,d); return; }
            change(level,data,d,State.REVEALING,now);
        }
        DomainBoundary.correct(d,boss,level,now);
        if(d.state==State.REVEALING) {
            DomainCinematic.reveal(d,level,boss,(int)(now-d.since));
            if(now-d.since==30) {
                if(boss instanceof net.minecraft.world.entity.boss.wither.WitherBoss w) GuardiansOfReality.witherBar(w,d.trial);
                else GuardiansOfReality.wardenBar(level,boss,d.trial);
            }
            if(now-d.since<50) return;
            change(level,data,d,State.ACTIVE,now);
            data.checkpoint(server);
        }
        fight(data,d,level,boss,now);
    }

    private static void step(MinecraftServer server, FractureData data, DomainInstance d, long now,
                             int writes, int columns) {
        var arena = server.getLevel(d.world());
        var home = server.getLevel(d.energy.realm());
        var trial = d.trial;
        boolean closed = d.layout != null;
        if (closed) d.failed=true; // Only recovery can open a legacy vault.
        if (arena == null || home == null || now < d.since - 100) d.failed = true;
        if (d.failed && d.state != State.RECOVERY && d.state != State.CLEANUP && d.state != State.ABORTED)
            change(arena, data, d, State.ABORTED, now);
        if (d.state == State.ABORTED) {
            data.guardians.remove(d.energy, d.trial);
            change(arena, data, d, State.RECOVERY, now);
            return;
        }
        if (d.state == State.RECOVERY && now < d.retryAt) return;
        boolean ready = !closed || arena != null && d.terrain.prepare(arena, d.id, now, columns);
        if (d.state == State.CLEANUP) {
            if (!closed || arena == null || !ready && now - d.since > 6000
                    || ready && d.terrain.clear(arena, writes)) release(server, data, d);
            return;
        }
        if (d.state == State.RECOVERY) {
            // Queue the return even for an offline client, before dropping the arena tickets.
            queueReturns(data, d);
            if (closed && arena != null && !ready) {
                if (now - d.since >= 2400) {
                    ShenronMod.LOGGER.error("Vault {} cannot load for cleanup, releasing its tickets", d.id);
                    release(server, data, d);
                }
                return;
            }
            if (d.legacyTransfer && !d.resolved && !d.returnedBoss && home != null) {
                originTicket(home, d, now, true);
                if (!home.areEntitiesLoaded(ChunkPos.asLong(d.originBlock())) && now - d.since < 100) return;
            }
            if (recover(server, d, arena, home)) {
                change(arena, data, d, State.CLEANUP, now);
                data.checkpoint(server);
            } else {
                d.retryAt = now + 5;
                if (now - d.since > 6000) {
                    ShenronMod.LOGGER.error("Vault {} deferred recovery after a blocked return", d.id);
                    if (d.terrain != null) d.terrain.release(arena, d.id);
                    originTicket(home, d, now, false);
                    d.retryAt = now + 1200;
                    d.since = now;
                    data.setDirty();
                }
            }
            return;
        }
        // Keep the client's snapshot alive during long introductions and configurable exits.
        if (now % 100 == 0 && arena != null && (d.state == State.FORMING || d.state == State.COLLAPSING))
            DomainPacket.broadcast(arena, d);
        if (d.state == State.COLLAPSING) {
            if (d.view().finished(now)) change(arena, data, d, State.RECOVERY, now);
            return;
        }
        if (!ready) {
            if (++d.waiting > 2400) { abort(data, d); return; }
        } else d.waiting = 0;
        ServerLevel where = home;
        var boss = trial.find(where);
        if (boss == null || !d.view().owns(boss)) {
            if (d.missingSince < 0) d.missingSince = now;
            if (!where.areEntitiesLoaded(ChunkPos.asLong(trial.lastPosition))) {
                d.missingSince = -1;
            } else if (now - d.missingSince > 200 && ready) abort(data, d);
            return;
        }
        if (boss.isDeadOrDying()) {
            // DragonFight commits only after vanilla has created the gateway, egg and experience.
            if (d.missingSince < 0) d.missingSince = now;
            if (now - d.missingSince > 400) abort(data, d);
            return;
        }
        d.missingSince = -1;
        if (!trial.lastPosition.equals(boss.blockPosition()) && now % 20 == 0) {
            trial.lastPosition = boss.blockPosition();
            data.setDirty();
        }
        if (d.members.isEmpty() && d.state == State.PREPARING) {
            invite(data, d, where, boss);
        }
        if (now % 20 == 0) {
            for (var p : arena.players()) if (d.accepts(p) && !d.members.containsKey(p.getUUID())) {
                d.include(p);
                DomainPacket.send(p, d);
                data.setDirty();
            }
        }
        int present = 0;
        for (UUID id : d.members.keySet()) {
            var p = server.getPlayerList().getPlayer(id);
            if (p != null && p.isAlive() && !p.isSpectator() && p.level() == where
                    && d.accepts(p)) present++;
        }
        if (present == 0) {
            if (d.emptySince < 0) {
                d.emptySince = now;
                data.setDirty();
            }
            if (now - d.emptySince >= DomainConfig.emptyGrace.get()) {
                abort(data, d);
                return;
            }
            if (d.state != State.ACTIVE) {
                DomainCombat.clearBoss(boss);
                return;
            }
        } else if (d.emptySince != -1) { d.emptySince = -1; data.setDirty(); }

        if (d.state == State.PREPARING) {
            GuardiansOfReality.preparing(where, data, d, boss, now);
            if (!trial.ready || !ready) return;
            if (boss instanceof EnderDragon dragon) {
                var podium = BetterEnderDragon.podium(arena, dragon.getFightOrigin());
                if (podium == null) return;
                d.eternity(podium, d.radius);
                if (formEternity(arena, data, d, dragon, 0) == EternityArena.Result.FAILED) return;
                DomainCinematic.path(d, dragon);
            }
            change(arena, data, d, State.FORMING, now);
            data.checkpoint(server);
            return;
        }
        if (!ready) return;
        if (d.state == State.ACTIVE && boss instanceof EnderDragon dragon
                && (!EternityArena.get(arena).belongs(d.id) || !EternityArena.get(arena).committed())) {
            // Old saves decorated the vanilla ring. The same transaction migrates it before combat resumes.
            var podium = BetterEnderDragon.podium(arena, dragon.getFightOrigin());
            if (podium == null) return;
            d.eternity(podium, d.radius);
            d.eternityMigration = true;
            if (formEternity(arena, data, d, dragon, 0) == EternityArena.Result.FAILED) return;
            DomainCinematic.path(d, dragon);
            change(arena, data, d, State.FORMING, now);
            return;
        }
        if (d.state == State.FORMING) {
            long age = Math.max(0, now - d.opened);
            int beat = DomainTimeline.beat(age, d.duration, d.view().canonicalTicks());
            if (age > d.duration + 3600) { abort(data, d); return; }
            if (boss instanceof EnderDragon dragon) {
                var construction = EternityArena.get(arena);
                var result = formEternity(arena, data, d, dragon, beat);
                if (result == EternityArena.Result.FAILED) return;
                var layout = EternityArena.layout(arena);
                int progress = (int)Math.round(100 * construction.progress());
                if (d.progress != progress && (now % 10 == 0 || progress == 100)) {
                    d.progress = progress;
                    data.setDirty();
                }
                if (result != EternityArena.Result.READY) {
                    DomainCinematic.tick(d, arena, boss, Math.min(319, beat));
                    if (now % 10 == 0) DomainPacket.broadcast(arena, d);
                    return;
                }
                if (beat >= 320) {
                    int takeoff = Math.max(320, Math.min(beat, d.lastBeat + 1));
                    if (takeoff == 360 && !com.bich.shenron.reborn.monster.ai.FlightController.availableForCombat(dragon)) {
                        var landing = layout.center().add(0, layout.highest() + 19 - layout.center().y, 0);
                        com.bich.shenron.reborn.monster.ai.FlightController.forming(dragon, landing, now);
                        return;
                    }
                    DomainCinematic.tick(d, arena, boss, takeoff);
                    if (takeoff < 360) {
                        if (now % 10 == 0) DomainPacket.broadcast(arena, d);
                        return;
                    }
                } else {
                    DomainCinematic.tick(d, arena, boss, beat);
                    if (now % 10 == 0) DomainPacket.broadcast(arena, d);
                }
            } else DomainCinematic.tick(d, arena, boss, beat);
            if (age < d.duration) return;
            change(arena, data, d, State.ACTIVE, now);
            data.checkpoint(server);
        }
        fight(data,d,arena,boss,now);
    }

    private static EternityArena.Result formEternity(ServerLevel level, FractureData data, DomainInstance d,
                                                    EnderDragon dragon, int beat) {
        var arena = EternityArena.get(level);
        var result = arena.form(level, d.id, dragon.getUUID(), BlockPos.containing(d.center), d.radius,
                DomainConfig.of(d.energy).towerRadius.get(), beat, d.eternityMigration, DragonPhase3.phase(dragon) == 3);
        if (result == EternityArena.Result.FAILED) {
            ShenronMod.LOGGER.warn("Eternity {} could not form: {}", d.id, arena.obstruction());
            abort(data, d);
        } else {
            var layout = EternityArena.layout(level);
            if (layout != null && layout.radius() != d.radius) d.eternity(layout.podium(), layout.radius());
        }
        return result;
    }

    private static void fight(FractureData data,DomainInstance d,ServerLevel arena,LivingEntity boss,long now) {
        var trial=d.trial;
        if (!d.fighting()) return;
        if (boss instanceof EnderDragon) EternityArena.get(arena).reconcileCrystals(arena);
        DomainCombat.updateBoss(d, boss);
        GuardiansOfReality.combat(arena, data, d, boss, now);
        int phase = boss instanceof EnderDragon dragon ? DragonPhase3.phase(dragon) : trial.combatPhase;
        if (d.phase != phase) {
            d.phase = phase;
            d.revision++;
            data.setDirty();
            DomainPacket.broadcast(arena, d);
            d.rules.phase(d, arena, boss, now);
        } else if (now % 100 == 0) DomainPacket.broadcast(arena, d);
        d.rules.tick(d, arena, boss, now);
        if (now % 20 == 0) data.setDirty();
    }

    private static boolean arrived(MinecraftServer server, DomainInstance d, ServerLevel level) {
        boolean any = false;
        for (UUID id : d.members.keySet()) {
            var p = server.getPlayerList().getPlayer(id);
            if (p == null || !p.isAlive() || p.isSpectator()) continue;
            if (p.level() != level || !d.fits(p.getBoundingBox()) || !level.isPositionEntityTicking(p.blockPosition())) return false;
            any = true;
        }
        return any;
    }

    private static void queueReturns(FractureData data, DomainInstance d) {
        if (d.layout == null) return;
        for (var entry : d.members.entrySet()) {
            if (data.parties.remove(entry.getKey(), d) && d.legacyTransfer)
                data.returns.putIfAbsent(entry.getKey(), entry.getValue());
        }
        data.setDirty();
    }
    private static boolean recover(MinecraftServer server, DomainInstance d, ServerLevel arena, ServerLevel home) {
        if (d.energy == RelicEnergy.ETERNITY && arena != null && !EternityArena.get(arena).rollback(arena, d.id, d.resolved))
            return false;
        var origin = d.trial.origin;
        var source = d.legacyTransfer ? arena : home;
        var boss = source == null ? null : d.trial.find(source);
        d.trial.clearBar();
        // A rejected reward still leaves vanilla death, loot and the custom death animation intact.
        if (boss != null && boss.isDeadOrDying() && d.legacyTransfer && !boss.isRemoved()
                && server.overworld().getGameTime() - d.since < 240) return false;
        if (boss != null) {
            GuardiansOfReality.clearCombat(d.trial, boss);
            DomainCombat.clearBoss(boss);
            if (boss.isAlive() && !d.resolved && !d.returnedBoss) {
                GuardianAppearance.restore(boss, null);
                if (boss instanceof net.minecraft.world.entity.boss.wither.WitherBoss wither)
                    GuardiansOfReality.witherBar(wither, null);
                GuardianEncounter.restoreHealth(boss);
                if (boss instanceof EnderDragon dragon) BetterEnderDragon.restore(dragon, false);
                if (boss instanceof Mob mob) { mob.setTarget(null); mob.getNavigation().stop(); }
                if (d.legacyTransfer && home != null) {
                    if (home.getEntity(d.owner()) == null) {
                        Vec3 destination = DomainReturn.bossPoint(home, boss, origin.add(0, -.2, 0));
                        if (destination == null) {
                            var fallback = new DomainReturn(d.energy.realm(), origin, 0, 0).safe(server);
                            if (fallback.realm() != home.dimension()) return false;
                            destination = DomainReturn.bossPoint(home, boss, fallback.point());
                            if (destination == null) return false;
                        }
                        if (DomainBoundary.transfer(boss, home, destination) == null) return false;
                    } else DomainBoundary.discardDuplicate(boss);
                }
                d.returnedBoss = true;
            }
        }
        if (d.layout == null || arena == null) return true;
        if (d.legacyTransfer && !d.resolved && !d.returnedBoss && boss == null && !arena.areEntitiesLoaded(ChunkPos.asLong(d.trial.lastPosition)))
            return false;
        d.rules.clear(arena);
        // A bounded, one-time region sweep also returns uncollected drops and XP on a party wipe.
        AABB region = new AABB(d.center, d.center).inflate(d.radius + 2, d.layout.height(), d.radius + 2);
        var stranded = arena.getEntitiesOfClass(Entity.class, region, e -> e instanceof ItemEntity
                || e instanceof ExperienceOrb || e instanceof Projectile || e.getPersistentData().hasUUID(GuardianCombat.OWNER));
        int moved = 0;
        if (!stranded.isEmpty()) {
            var destination = d.members.values().stream().findFirst()
                    .orElse(new DomainReturn(d.energy.realm(), origin, 0, 0)).safe(server);
            for (var e : stranded) {
                if (moved++ >= 48) return false;
                if (e instanceof ItemEntity || e instanceof ExperienceOrb) {
                    if (DomainBoundary.transfer(e, server.getLevel(destination.realm()), destination.point().add(0, .25, 0)) == null)
                        return false;
                } else if (DomainBoundary.recoverable(e)) {
                    var arrow = (net.minecraft.world.entity.projectile.AbstractArrow)e;
                    var stack = arrow.getPickupItemStackOrigin().copy();
                    var point = destination.point();
                    var to = server.getLevel(destination.realm());
                    if (!stack.isEmpty() && !to.addFreshEntity(new ItemEntity(to, point.x, point.y + .25, point.z, stack)))
                        return false;
                    arrow.discard();
                } else e.discard();
            }
        }
        return true;
    }
    private static void release(MinecraftServer server, FractureData data, DomainInstance d) {
        var level = server.getLevel(d.world());
        var home = server.getLevel(d.energy.realm());
        if (d.terrain != null && level != null) d.terrain.release(level, d.id);
        originTicket(home, d, 0, false);
        d.trial.clearBar();
        data.remove(d);
    }
}
