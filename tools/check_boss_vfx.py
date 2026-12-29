"""Validate the source-owned combat inventory and boss art references."""

import csv
import json
import re
from collections import Counter
from pathlib import Path


ROOT = Path(__file__).resolve().parents[1]
JAVA = ROOT / "src/main/java/com/bich/shenron"
ASSETS = ROOT / "src/main/resources/assets"


def source(name):
    return (JAVA / name).read_text(encoding="utf-8")


def names(pattern, path):
    return set(re.findall(pattern, source(path), re.MULTILINE))


def geometry_bones(path):
    geometry = json.loads(path.read_text(encoding="utf-8"))
    return {bone["name"] for model in geometry["minecraft:geometry"] for bone in model["bones"]}


def main():
    manifest = ROOT / "docs/vfx/BOSS_EFFECT_MANIFEST.tsv"
    with manifest.open(encoding="utf-8") as file:
        rows = list(csv.DictReader(file, delimiter="	"))

    seen = set()
    classes = {p.stem for p in JAVA.rglob("*.java")}
    counts = Counter()
    for entry in rows:
        assert all(entry.values()), entry
        boss, skill = entry["boss"], entry["skill_id"]
        assert (boss, skill) not in seen, (boss, skill)
        seen.add((boss, skill))
        assert set(entry["renderer"].split("+")) <= classes, entry
        assert entry["migration"] in {"shared", "hybrid", "legacy"}, entry
        counts[boss, entry["migration"]] += 1

    phase_two = source("entity/ai/ShenronPhase2CombatGoal.java").split("private enum Skill {")[1].split(";", 1)[0]
    shenron = set(re.findall(r"^\s+([A-Z][A-Z0-9_]+)\(", phase_two, re.MULTILINE))
    shenron |= names(r"(?<![A-Z])(?:VOID_SLASH|ABYSS_STRIKE|VOID_PULSE|PHASE1_HEAL)(?![A-Z])", "entity/ai/ShenronPhase1TacticalRules.java")
    numbered = source("combat/ShenronPhase5Rules.java").split("String[] NUMBERED = {")[1].split("};", 1)[0]
    shenron |= {skill.upper() for skill in re.findall(r'"([a-z_]+)"', numbered)}
    lindver_block = source("combat/LindverCombatController.java").split("String skillName(int skill)")[1].split("default", 1)[0]
    lindver = set(re.findall(r'case \d+ -> "(\w+)"', lindver_block))
    warden = names(r"^\s+set\((\w+),Anchor\.", "world/fracture/AbyssalCues.java")
    aliases = dict(zip(
        ("BEAM", "TOTEMS", "REND", "FISSURE", "BARRAGE", "ENCLOSURE", "CASCADE", "HEART", "PHASE_ROAR"),
        ("SOUL_BEAM", "SHRIEKER", "ABYSSAL_REND", "SCULK_FISSURE", "SONIC_BARRAGE", "GRAVE_ENCLOSURE",
         "RESONANCE_CASCADE", "HEART_OF_THE_ABYSS", "PHASE"),
        strict=True,
    ))
    warden = {aliases.get(key, key) for key in warden} | {"SPAWN", "STAGGER", "IDLE"}
    wither = source("world/fracture/WitherTactics.java").split("GuardianAttack[] SKILLS = {")[1].split("}", 1)[0]
    wither = {key.strip() for key in wither.split(",")} | {"IDLE", "STAGGER", "PHASE"}
    dragon = names(r'^\s+\w+\("([a-z_]+)", \d+, Lane\.', "reborn/monster/ai/Action.java")
    for boss, skills in [("Shenron", shenron), ("Lindver", lindver), ("Warden", warden),
                         ("Wither", wither), ("Dragon", dragon)]:
        missing = skills - {skill for owner, skill in seen if owner == boss}
        assert not missing, (boss, missing)
        assert (boss, "HUD" if boss != "Dragon" else "hud") in seen, boss

    dragon_assets = ASSETS / "betterenderdragon"
    bones = geometry_bones(dragon_assets / "geo/entity/better_ender_dragon.geo.json")
    dragon_renderer = source("reborn/client/render/DragonRenderer.java")
    tracked = set(re.findall(r'case "(fx_[a-z_]+)" ->', dragon_renderer))
    assert tracked and tracked <= bones, tracked - bones
    action_clips = names(r'\b\w+\("([a-z_]+)",\d+(?:\.\d+)?,false\)', "reborn/client/render/DragonMotion.java")
    dragon_animations = set()
    for path in dragon_assets.glob("animations/**/*.json"):
        dragon_animations.update(json.loads(path.read_text(encoding="utf-8")).get("animations", {}))
    for clip in sorted(action_clips):
        assert any(animation == clip or animation.endswith("." + clip) for animation in dragon_animations), clip

    mod_assets = ASSETS / "shenronvoid"
    lindver_bones = geometry_bones(mod_assets / "geo/entity/lindver.geo.json")
    assert {"Head", "LeftHandLocator", "RightHandLocator", "UpperBody"} <= lindver_bones
    warden_bones = geometry_bones(mod_assets / "geo/entity/abyssal_warden.geo.json")
    assert {"root", "jaw", "hand_l", "hand_r"} <= warden_bones
    wither_rig = json.loads((mod_assets / "guardians/wither.json").read_text(encoding="utf-8"))
    assert {"lHead", "mHead", "rHead"} <= {part[1] for part in wither_rig["parts"]}
    shenron_art = json.loads((mod_assets / "animations/entity/shenron_sockets.json").read_text(encoding="utf-8"))
    for clip in ("abyss_strike", "void_pulse", "air_slash_barrage", "giant_arrow", "phase3_beam"):
        assert f"animation.shenron.{clip}" in shenron_art["animations"], clip

    for asset in ("orbital_panel", "orbital_crack", "accretion"):
        assert (ASSETS / f"shenronvoid/textures/vfx/skills/{asset}.png").is_file(), asset
    for boss in ("Shenron", "Lindver", "Warden", "Wither", "Dragon"):
        print(boss, ", ".join(f"{counts[boss, status]} {status}" for status in ("shared", "hybrid", "legacy")))
    print(f"{len(rows)} entries, {len(tracked)} Dragon FX bones, {len(action_clips)} Dragon action clips")


if __name__ == "__main__":
    main()
