"""Headless Phase-6 asset and renderer contracts; no Minecraft client is executed."""
import json
from pathlib import Path

from PIL import Image

SRC = Path(__file__).resolve().parents[2]
ASSETS = SRC / "main/resources/assets/shenronvoid"
JAVA = SRC / "main/java/com/bich/shenron"


def read(path):
    return (JAVA / path).read_text(encoding="utf8")


geometry = json.loads((ASSETS / "geo/entity/shenron_giant_sword.geo.json").read_text())["minecraft:geometry"][0]
highest = max(cube["origin"][1] + cube["size"][1]
              for bone in geometry["bones"] for cube in bone.get("cubes", []))
assert abs(highest - 127.2) < 0.01, f"weapon height changed: {highest}"

for asset in ["geo/entity/shenron_sovereign.geo.json", "geo/entity/shenron_day19_phase2.geo.json"]:
    rig = json.loads((ASSETS / asset).read_text())["minecraft:geometry"][0]
    bones = {bone["name"]: bone for bone in rig["bones"]}
    assert bones["giant_sword_grip"]["parent"] == "right_hand", asset
    assert bones["right_hand"]["parent"] == "right_wrist", asset
    assert bones["right_wrist"]["parent"] == "right_forearm", asset

for texture in ["shenron_sovereign.png", "shenron_sovereign_fractured.png",
                "shenron_sovereign_dormant.png", "shenron_sovereign_fractured_glowmask.png"]:
    with Image.open(ASSETS / "textures/entity" / texture) as image:
        assert image.size == (128, 128) and image.mode == "RGBA", texture

for texture, expected in [
    ("textures/gui/shenron_bossbar/shenron_bossbar_background.png", (1024, 200)),
    ("textures/gui/shenron_bossbar/shenron_bossbar_fill.png", (1024, 200)),
    ("textures/gui/shenron_bossbar/shenron_bossbar_overlay.png", (1024, 200)),
    ("textures/gui/lindver/frame_original_alpha.png", (1085, 164)),
    ("textures/gui/lindver/empty_health.png", (1085, 164)),
]:
    with Image.open(ASSETS / texture) as image:
        assert image.size == expected and image.mode == "RGBA", texture

model = read("client/model/ShenronGeoModel.java")
assert "if (entity.isPhase5()) return SOVEREIGN_MODEL;" in model
assert "? SOVEREIGN_TEXTURE : SOVEREIGN_FRACTURED" in model
assert "entity.isPhase5());" in model  # armor visible after Shield break

hud = read("hud/client/LindverGlassBossBarRenderer.java")
for binding in ("state.motion.observe(hp, state.armor)", "state.motion.health", "state.motion.armor"):
    assert binding in hud, binding

goal = read("entity/ai/ShenronPhase2CombatGoal.java")
assert "double halfWidth = 0.90D" in goal
assert "case 0 -> edge;" in goal
assert "x - 0.9D" in goal and "x + 0.9D" in goal
assert "boss.tickCount) % 3 == 0" in goal

music = read("client/event/ShenronMusicRules.java")
assert "elapsed >= RETRY_TICKS" in music
sound_map = json.loads((ASSETS / "sounds.json").read_text())
for event, definition in sound_map.items():
    for source in definition["sounds"]:
        sound_file = ASSETS / "sounds" / (source["name"].split(":", 1)[1] + ".ogg")
        assert sound_file.is_file(), (event, sound_file)
        assert sound_file.open("rb").read(4) == b"OggS", sound_file

print("phase6_asset_contracts: PASS (rig, UV, HUD, warning, soundtrack; static only)")
