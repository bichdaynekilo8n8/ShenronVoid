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
shadow_rules = source("combat/ShenronShadowRules.java")

assert re.search(r'case "LINDVER_SHADOW"\s*->\s*880', rules)
assert "LINDVER_SHADOW(40, 270" in goal
assert "ForceSkillTest.start(source, boss, name)" in commands
# Phase 5 continues adding skills: the cooldown array must cover the enum,
# not retain the 24-skill snapshot from when the shadow was first introduced.
count = re.search(r"PHASE2_SKILL_COUNT\s*=\s*(\d+)", boss)
enum = re.search(r"private enum Skill\s*\{(.*?)\n\s*final int duration", goal, re.S)
assert count is not None and enum is not None
skills_declared = re.findall(r"^\s*[A-Z][A-Z0-9_]+\s*\(", enum.group(1), re.M)
assert int(count.group(1)) == len(skills_declared), (count.group(1), len(skills_declared))
assert "case LINDVER_SHADOW ->" in goal
assert "ShenronPhase5LindverShadow.summon" in goal
assert "ShenronPhase5LindverShadow.canSummon" in goal

assert "ShenronShadowRules.isLindverAttack(skill)" in shadow
assert re.search(r"isLindverAttack\(int skill\)\s*\{\s*return skill >= 2 && skill <= 13;", shadow_rules)
for skill in range(2, 14):
    assert re.search(r"case\s+" + str(skill) + r"\s*->", shadow), skill
assert "!data.getBoolean(STARTED)" in shadow  # one native skill per shadow
assert "LindverCombatController.forceSkillForCommand" in shadow
assert "LindverTacticalAI.pursue" in shadow
assert "STARTED" in shadow and "hasPendingEffects" in shadow
assert "level.getEntity(data.getUUID(OWNER))" in shadow
assert "owner.canUseFullPhase5Skills()" in shadow
assert "owner.isValidCombatTarget(target)" in shadow
assert "LindverCombatController.suspendLinkedBody" in shadow
assert "shade.discard()" in shadow

assert "builder.define(DATA_PHASE5_SHADOW, false)" in lindver
assert "tag.putBoolean(\"ShenronVoidP5LindverShadow\"" in lindver
assert "DATA_PHASE5_SHADOW, tag.getBoolean" in lindver
assert "LindverPhantomRenderer.applies(entity)" in render
assert "entity.isPhaseFiveShadow() && !abyssalPhantom" in render and "ShadowOpacity.translucent" in render
assert "ShenronPhase5LindverShadow.tick" in combat
assert "if (!lindver.isPhaseFiveShadow()) updateSoloBossBar" in combat
assert "!lindver.isPhaseFiveShadow() && (lindver.tickCount % 20)" in combat
assert "!lindver.isPhaseFiveShadow()" in combat  # no Aerial Assault retarget
assert "ShenronPhase5LindverShadow.isLockedVictim" in ai
assert "lindver.isAlliedTo(this)" in boss

print("PASS: Phase-5 skill 19 weight, whitelist, one-shot lifecycle, owner/target locking, "
      "team protection, renderer and cooldown extension")
