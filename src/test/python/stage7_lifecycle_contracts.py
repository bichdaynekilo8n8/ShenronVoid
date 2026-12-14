#!/usr/bin/env python3
"""Detect strong-reference cycles and missing visual-owner cleanup wiring."""
from pathlib import Path

BASE = Path(__file__).resolve().parents[3] / 'src/main/java/com/bich/shenron'
def read(relative):
    return (BASE / relative).read_text(encoding='utf-8')

projectiles = read('combat/ShenronPhase1ProjectileSystem.java')
assert 'LivingEntity trackedTarget' not in projectiles
assert 'direction = direction.normalize();' in projectiles
assert 'Shot shot = new Shot(origin, direction.scale(slash ? SLASH_SPEED : BULLET_SPEED), slash, roll)' in projectiles

waves = read('combat/ShenronPhase5AbsoluteAnnihilation.java')
assert 'WeakReference<ServerLevel> level' in waves
assert 'ServerLevel level = wave.level.get()' in waves
assert 'private final ServerLevel level;' not in waves

hazards = read('combat/ShenronPhase3SkillSystem.java')
assert 'private final UUID visualId;' in hazards
assert 'private final ShenronSilverTornadoEntity visual;' not in hazards
assert 'ownsTornadoVisual(ShenronBossEntity owner, UUID visualId)' in hazards
assert 'ShenronHazardCapacity.available(existing == null ? 0 : existing.size()' in hazards

visual = read('entity/ShenronSilverTornadoEntity.java')
assert 'tag.putUUID(OWNER_TAG, ownerId)' in visual
assert 'tag.getUUID(OWNER_TAG)' in visual
assert 'ShenronPhase3SkillSystem.ownsTornadoVisual' in visual
assert 'tickCount <= 1 || tickCount % 20 == 0' in visual

# New Stage 7 invariants: unloaded blocks never trigger a projectile chunk load;
# VFX state is coalesced, owner-keyed and fully dropped on level unload.
assert hazards.count('if (!level.hasChunkAt(BlockPos.containing(next)))') >= 2
assert 'if (!level.hasChunkAt(BlockPos.containing(px, from.y, pz))) return false' in hazards
assert '|| !level.hasChunkAt(BlockPos.containing(hole.center)))' in hazards

inversion = read('combat/RealityInversion.java')
assert 'private static final Map<Level,Map<UUID,SentField>> SENT=new WeakHashMap<>()' in inversion
assert 'private static final Map<Level,Map<UUID,StoppedField>> STOPPED=new WeakHashMap<>()' in inversion
assert 'if(positionNeedsSync(server,moved,now))broadcast(server,moved,true)' in inversion
assert 'SENT.remove(e.getLevel());STOPPED.remove(e.getLevel())' in inversion

hud = read('combat/LindverCombatController.java')
assert 'ShenronStage7SyncRules.lindverHudUpdate(' in hud
assert 'SOLO_HUD_SENT.remove(id)' in hud
assert 'context.enqueueWork(() -> LindverHudClientState.accept(payload))' in read('hud/LindverHudPackets.java')

temporal = read('temporal/TemporalDominion.java')
assert 'PASSENGER_TICKS.remove(event.getEntity())' in temporal
assert 'FRAMES.remove(event.getEntity())' in temporal
assert 'PASSENGER_TICKS.keySet().removeIf(entity -> entity.level() == event.getLevel())' in temporal

print('stage7_lifecycle_contracts: PASS (owner references, hazard caps, chunk guards, packet throttles, unload cleanup; static)')
