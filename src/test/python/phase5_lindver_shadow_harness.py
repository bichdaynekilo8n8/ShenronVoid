"""Static lifecycle regression checks for the one-shot Phase-5 Lindver shadow.

The authoritative Java compile is performed by Gradle; these checks protect
the selectable-skill contract and shared combat/renderer wiring.
"""
from pathlib import Path
import re

root = Path(__file__).resolve().parents[3] / "src/main/java/com/bich/shenron"


def source(path):
    return (root / path).read_text(encoding="utf-8")


shadow = source("combat/ShenronPhase5LindverShadow.java")
goal = source("entity/ai/ShenronPhase2CombatGoal.java")
rules = source("combat/ShenronPhase5Rules.java")
boss = source("entity/ShenronBossEntity.java")
lindver = source("entity/LindverEntity.java")
combat = source("combat/LindverCombatController.java")
ai = source("combat/LindverTacticalAI.java")
render = source("client/renderer/LindverRenderer.java")
commands = source("command/ShenronVoidCommands.java")

assert re.search(r'case "LINDVER_SHADOW"\s*->\s*880', rules)
assert "LINDVER_SHADOW(40, 270" in goal
assert '"lindver_shadow"' in commands
assert "PHASE2_SKILL_COUNT = 24" in boss
assert "case LINDVER_SHADOW ->" in goal
assert "ShenronPhase5LindverShadow.summon" in goal
assert "ShenronPhase5LindverShadow.canSummon" in goal

allowed = re.search(r"OFFENSIVE_SKILLS\s*=\s*\{([^}]+)\}", shadow)
assert allowed is not None
skills = {int(s.strip()) for s in allowed.group(1).split(",")}
assert skills == {2, 3, 5, 6, 7, 8, 10, 11, 12}
assert skills.isdisjoint({1, 4, 9, 13, 14})
assert "LindverCombatController.forceSkillForCommand" in shadow
assert "LindverTacticalAI.pursue" in shadow
assert "STARTED" in shadow and "FINISHED" in shadow
assert "level.getEntity(data.getUUID(OWNER))" in shadow
assert "owner.isPhase5()" in shadow
assert "owner.isValidCombatTarget(target)" in shadow
assert "LindverCombatController.suspendLinkedBody" in shadow
assert "shade.discard()" in shadow

assert "builder.define(DATA_PHASE5_SHADOW, false)" in lindver
assert "tag.putBoolean(\"ShenronVoidP5LindverShadow\"" in lindver
assert "DATA_PHASE5_SHADOW, tag.getBoolean" in lindver
assert "isPhaseFiveShadow()" in render and "entityTranslucent" in render
assert "ShenronPhase5LindverShadow.tick" in combat
assert "if (!lindver.isPhaseFiveShadow()) updateSoloBossBar" in combat
assert "!lindver.isPhaseFiveShadow() && (lindver.tickCount % 20)" in combat
assert "!lindver.isPhaseFiveShadow()" in combat  # no Aerial Assault retarget
assert "ShenronPhase5LindverShadow.isLockedVictim" in ai
assert "lindver.isAlliedTo(this)" in boss

print("PASS: Phase-5 skill 19 weight, whitelist, one-shot lifecycle, owner/target locking, "
      "team protection, renderer and cooldown extension")
