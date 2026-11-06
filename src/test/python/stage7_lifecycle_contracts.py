#!/usr/bin/env python3
"""Detect strong-reference cycles and missing visual-owner cleanup wiring."""
from pathlib import Path

BASE = Path(__file__).resolve().parents[3] / 'src/main/java/com/bich/shenron'
def read(relative):
    return (BASE / relative).read_text(encoding='utf-8')

projectiles = read('combat/ShenronPhase1ProjectileSystem.java')
assert 'LivingEntity trackedTarget' not in projectiles
assert 'Shot shot = new Shot(origin, direction.normalize().scale(speed), slash, roll)' in projectiles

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

print('stage7_lifecycle_contracts: PASS (no strong tracked targets/levels/visuals; owner checks and caps wired; static)')
