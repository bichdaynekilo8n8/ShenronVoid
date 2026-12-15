"""Headless Phase-6 asset and renderer contracts; no Minecraft client is executed."""
import json
from pathlib import Path
import struct

SRC = Path(__file__).resolve().parents[2]
ASSETS = SRC / "main/resources/assets/shenronvoid"
JAVA = SRC / "main/java/com/bich/shenron"


def read(path):
    return (JAVA / path).read_text(encoding="utf8")

def rgba_size(path):
    with path.open("rb") as image:
        signature, length, kind, width, height, bits, color = struct.unpack(">8sI4sIIBB", image.read(26))
    assert signature == b"\x89PNG\r\n\x1a\n" and length == 13 and kind == b"IHDR", path
    assert bits == 8 and color == 6, path
    return width, height


geometry = json.loads((ASSETS / "geo/entity/void_sovereign_blade.geo.json").read_text())["minecraft:geometry"][0]
highest = max(cube["origin"][1] + cube["size"][1]
              for bone in geometry["bones"] for cube in bone.get("cubes", []))
assert abs(highest - 62) < 0.01, f"weapon height changed: {highest}"

for asset in ["geo/entity/shenron_sovereign.geo.json", "geo/entity/shenron_day19_phase2.geo.json"]:
    rig = json.loads((ASSETS / asset).read_text())["minecraft:geometry"][0]
    bones = {bone["name"]: bone for bone in rig["bones"]}
    assert bones["giant_sword_grip"]["parent"] == "right_hand", asset
    assert bones["right_hand"]["parent"] == "right_wrist", asset
    assert bones["right_wrist"]["parent"] == "right_forearm", asset

for texture in ["shenron_sovereign.png", "shenron_sovereign_fractured.png",
                "shenron_sovereign_dormant.png", "shenron_sovereign_fractured_glowmask.png"]:
    assert rgba_size(ASSETS / "textures/entity" / texture) == (128, 128), texture

for texture, expected in [
    ("textures/gui/shenron_bossbar/boss_fx.png", (2048, 2048)),
    ("textures/gui/shenron_bossbar/shenron_bossbar_background.png", (1024, 200)),
    ("textures/gui/shenron_bossbar/shenron_bossbar_fill.png", (1024, 200)),
    ("textures/gui/shenron_bossbar/shenron_bossbar_overlay.png", (1024, 200)),
    ("textures/gui/lindver/frame_original_alpha.png", (1085, 164)),
    ("textures/gui/lindver/empty_health.png", (1085, 164)),
]:
    assert rgba_size(ASSETS / texture) == expected, texture

model = read("client/model/ShenronGeoModel.java")
assert "if (entity.isPhase5()) return SOVEREIGN_MODEL;" in model
assert "? SOVEREIGN_TEXTURE : SOVEREIGN_FRACTURED" in model
assert "entity.isPhase5());" in model  # armor visible after Shield break

hud = read("hud/client/LindverGlassBossBarRenderer.java")
state = read("hud/client/LindverHudClientState.java")
assert "new LindverHudMotion(p.hp(), p.armor(), seed)" in state
assert "motion.observe(p.hp(), p.armor())" in state
for binding in ("var m = s.motion", "(int)(104*m.health)", "(int)(104*m.armor)", "shield(h,s,", "h.crop(DEPLETED,"):
    assert binding in hud, binding
assert "textures/gui/shenron_bossbar/boss_fx.png" in read("hud/client/HudBatch.java")

goal = read("entity/ai/ShenronPhase2CombatGoal.java")
laser = read("combat/SkyLaserPacket.java")
renderer = read("client/renderer/SkyLaserRenderer.java")
assert "center, impactAt, .9F, stage" in laser
for edge in ("line(out, pose, a, b", "line(out, pose, b, c", "line(out, pose, c, d", "line(out, pose, d, a"):
    assert edge in renderer
assert "x - 0.9D" in goal and "x + 0.9D" in goal
assert "boss.tickCount) % 6 == 0" in goal and "SkyLaserPacket.Stage.IMPACT" in goal

clips = json.loads((ASSETS / "animations/entity/shenron_phase1.animation.json").read_bytes())["animations"]
entity = read("entity/ShenronBossEntity.java")
for skill, ticks in {
    "void_orb": 80, "thunderstorm": 68, "orbital_shields": 40, "temporal_domain": 160,
    "reality_inversion": 40, "abyss_vortex": 40, "celestial_annihilation": 600,
    "abyss_scythe": 148, "lindver_shadow": 40, "lindver_shadow_ultimate": 40,
    "giant_shadow": 40, "phase5_mirror": 36, "warden_summon": 40,
}.items():
    name = "animation.shenron." + skill
    clip = clips[name]
    assert clip["animation_length"] * 20 == ticks, skill
    assert f'"{skill}",' in entity and f'"{name}"' in entity, skill
    assert clip["bones"].keys() <= bones.keys(), skill

music = read("client/event/ShenronMusicRules.java")
assert "elapsed >= RETRY_TICKS" in music
sound_map = json.loads((ASSETS / "sounds.json").read_text())
for event, definition in sound_map.items():
    for source in definition["sounds"]:
        if isinstance(source, str):
            source = {"name": source}
        namespace, name = source["name"].split(":", 1)
        if namespace == "minecraft":
            assert source["type"] == "event" and name, (event, source)
            continue
        assert namespace == "shenronvoid", source
        sound_file = ASSETS / "sounds" / (name + ".ogg")
        assert sound_file.is_file(), (event, sound_file)
        assert sound_file.open("rb").read(4) == b"OggS", sound_file

print("phase6_asset_contracts: PASS (rig, UV, HUD, warning, soundtrack; static only)")
