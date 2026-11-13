"""Static wiring contracts only: not a replacement for NeoForge runtime tests."""
from pathlib import Path

SRC = Path(__file__).resolve().parents[2] / "main/java/com/bich/shenron"


def source(relative: str) -> str:
    return (SRC / relative).read_text(encoding="utf-8")


checks = {
    "AI inherited and special selection": (
        "entity/ai/ShenronPhase2CombatGoal.java",
        ["case INHERITED_SLASH", "case PHASE3_CLONES", "isReady(Skill.VOID_TELEPORT)",
         "ShenronWardenSummon.canSummon(boss)", "case REALITY_INVERSION"]),
    "Lindver shade weighted, bounded temporal lease": (
        "combat/ShenronPhase5LindverShadow.java",
        ["selectionWeight(level, shade, target, skill)", "ShenronShadowRules.weightedIndex",
         "ShenronShadowRules.leaseExpired(level.getGameTime()", "LindverCombatController.forceSkillForCommand",
         "TemporalEntityTime.time(shade)"]),
    "Ultimate shade bounded temporal lease": (
        "combat/ShenronPhase5LindverUltimateShadow.java",
        ["TemporalEntityTime.time(shade) - data.getLong(BORN)",
         "ShenronShadowRules.leaseExpired(level.getGameTime()", "LindverUltimateLaserSystem.isActive"]),
    "Warden owner and group cleanup": (
        "combat/ShenronWardenSummon.java",
        ["GROUP_LIFETIME_TICKS", "GROUP_UNTIL", "w.discard()", "TemporalValid(owner)", "!eligible(w,event.getEntity())"]),
    "AoE only once and friendly fire": (
        "combat/ShenronPhase5AbsoluteAnnihilation.java",
        ["wave.hit.add(victim.getUUID())", "!boss.isAlliedTo(entity)", "!(entity instanceof LindverEntity)"]),
    "Meteor pending cap": (
        "combat/ShenronPhase5MeteorShower.java",
        ["MAX_PENDING = 16", "boss::isValidCombatTarget", "ShenronCombatDamage.hitMeteorShower"]),
    "Celestial iframe restoration": (
        "combat/CelestialAnnihilation.java",
        ["int oldWindow=victim.invulnerableTime", "finally {if(victim.isAlive()"]),
    "Temporal unload persistence": (
        "temporal/TemporalDominion.java",
        ["Entity.RemovalReason.UNLOADED_TO_CHUNK", "boss.setTemporalEndTick(0)"]),
    "Reality attribute allowlist, sync, timer": (
        "combat/RealityInversion.java",
        ["Attributes.MOVEMENT_SPEED", "Attributes.ATTACK_SPEED", "Attributes.JUMP_STRENGTH",
         "return value;", "RealityRules.reflectedRate", "PlayerEvent.PlayerRespawnEvent",
         "if(positionNeedsSync(server,moved,now))broadcast(server,moved,true)"]),
}

for label, (relative, fragments) in checks.items():
    content = source(relative)
    for fragment in fragments:
        assert fragment in content, f"{label}: missing {fragment}"

print(f"phase5_source_contracts: PASS ({len(checks)} wiring groups; static only)")
